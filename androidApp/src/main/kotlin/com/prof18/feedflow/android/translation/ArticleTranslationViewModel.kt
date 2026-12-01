package com.prof18.feedflow.android.translation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import co.touchlab.kermit.Logger
import com.prof18.feedflow.android.BuildConfig
import io.github.katsuhidem.translation.ArticleBlock
import io.github.katsuhidem.translation.ArticleSession
import io.github.katsuhidem.translation.BlockState
import io.github.katsuhidem.translation.BlockUpdate
import io.github.katsuhidem.translation.ProtectedSpan
import io.github.katsuhidem.translation.TitleItem
import io.github.katsuhidem.translation.TranslationQueue.Priority
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicLong

sealed interface ArticleTranslationUi {
    /** Nothing translated yet for the shown article. */
    data object Idle : ArticleTranslationUi

    /** The page is listing its blocks. */
    data object Collecting : ArticleTranslationUi
    data class Translating(val done: Int, val total: Int) : ArticleTranslationUi

    /** A run ended. [canRetry]: some blocks failed or were cancelled. */
    data class Finished(val canRetry: Boolean, val modelMissing: Boolean) : ArticleTranslationUi
}

/**
 * fork (Phase 3 / 4h / 4l): translation state for the reader mode pages.
 *
 * Manages up to three mounted pages (previous, current, next). Offscreen mounted pages apply
 * cached body and title translations immediately with zero LLM inference, so translated titles
 * and cached translations are already visible while swiping. Active body translation and
 * on-demand title translation only run for the current article.
 */
class ArticleTranslationViewModel(private val setup: TranslationSetup) : ViewModel() {
    private val log = Logger.withTag("ArticleTranslation")

    private val _ui = MutableStateFlow<ArticleTranslationUi>(ArticleTranslationUi.Idle)
    val ui: StateFlow<ArticleTranslationUi> = _ui.asStateFlow()

    /** Debug builds: reader mode shows the built-in check article instead of the opened one. */
    val debugCheckArticle: StateFlow<Boolean> =
        if (BuildConfig.DEBUG) setup.prefs.debugCheckArticle else MutableStateFlow(false)

    private val ids = AtomicLong(0)
    private val titleOwner = Any()
    private val pages = mutableMapOf<String, PageState>()
    private var currentArticleId: String? = null

    private class PageState(
        val articleId: String,
        var title: String?,
        var languageTag: String?,
    ) {
        val commands = Channel<String>(Channel.UNLIMITED)
        val jsCommands: Flow<String> = commands.receiveAsFlow()
        var pageToken: String? = null
        var sessionId: String? = null
        var session: ArticleSession? = null
        var titleBlockId: Int? = null
        var job: Job? = null
        var titleJob: Job? = null
        var collectTimeout: Job? = null
        var active: Boolean = false
        var ui: ArticleTranslationUi = ArticleTranslationUi.Idle
        var pendingLiveTitle: PendingTitleTranslation? = null
    }

    private data class PendingTitleTranslation(
        val blockId: Int,
        val quotedSessionId: String,
        val quotedRunId: String,
    )

    /**
     * Registers a mounted reader page and returns its per-page JavaScript command stream.
     */
    fun registerPage(articleId: String, title: String?, languageTag: String?): Flow<String> {
        val page = pages.getOrPut(articleId) { PageState(articleId, title, languageTag) }
        page.title = title
        page.languageTag = languageTag
        return page.jsCommands
    }

    /** Called when a page leaves the pager's 3-slot window. */
    fun unregisterPage(articleId: String) {
        val page = pages.remove(articleId) ?: return
        stopPageJobs(page)
        page.commands.close()
        if (currentArticleId == articleId) {
            _ui.value = ArticleTranslationUi.Idle
        }
    }

    /**
     * Updates which mounted article is currently visible on screen.
     * Any running translation on the previous article is stopped so the inference worker is free
     * for the new article; already-translated DOM blocks stay in place on the previous WebView.
     */
    fun setCurrentArticle(articleId: String?) {
        if (articleId == currentArticleId) return
        currentArticleId?.let(pages::get)?.let { previous ->
            if (previous.active) {
                previous.active = false
                stopPageJobs(previous)
                if (previous.ui is ArticleTranslationUi.Translating) {
                    previous.ui = ArticleTranslationUi.Finished(canRetry = true, modelMissing = false)
                }
            } else {
                previous.titleJob?.cancel()
                previous.titleJob = null
            }
        }
        currentArticleId = articleId
        val page = articleId?.let(pages::get)
        _ui.value = page?.ui ?: ArticleTranslationUi.Idle
        if (page != null) {
            val pending = page.pendingLiveTitle
            if (pending != null) {
                page.pendingLiveTitle = null
                launchLiveTitleTranslation(page, pending)
            }
        }
    }

    /**
     * The reader left the screen. Stops all running translations and clears all mounted pages.
     */
    fun onReaderClosed() {
        val hadActive = pages.values.any { it.active }
        log.d { "reader closed: active=$hadActive" }
        pages.values.forEach { page ->
            stopPageJobs(page)
            page.commands.close()
        }
        pages.clear()
        currentArticleId = null
        _ui.value = ArticleTranslationUi.Idle
    }

    /**
     * The reader page for [articleId] reported itself after loading.
     */
    fun onPageReady(articleId: String, pageToken: String) {
        val page = pages[articleId] ?: return
        if (pageToken == page.pageToken) return
        log.d { "page ready: article=$articleId active=${page.active}" }
        page.pageToken = pageToken
        stopPageJobs(page)
        page.session = null
        page.sessionId = null
        page.titleBlockId = null
        page.pendingLiveTitle = null
        if (page.active || setup.prefs.enabled.value) {
            collect(page)
        } else {
            setPageUi(page, ArticleTranslationUi.Idle)
        }
    }

    /** The toolbar button: translate, stop a running translation, or retry what failed. */
    fun onButtonClick() {
        val id = currentArticleId ?: return
        val page = pages[id]
        if (page == null || page.pageToken == null) {
            log.d { "button ignored: the page of this article has not reported yet" }
            return
        }
        when (val state = page.ui) {
            ArticleTranslationUi.Collecting -> Unit
            is ArticleTranslationUi.Translating -> {
                page.active = false
                stopPageJobs(page)
                log.i { "run stopped by the user" }
                setPageUi(page, ArticleTranslationUi.Finished(canRetry = true, modelMissing = false))
            }
            ArticleTranslationUi.Idle -> {
                page.active = true
                if (page.session == null) collect(page) else startRun(page, retryFailed = false)
            }
            is ArticleTranslationUi.Finished -> {
                page.active = true
                if (page.session == null) collect(page) else startRun(page, retryFailed = state.canRetry)
            }
        }
    }

    /** The page for [articleId] reported its blocks (JSON from feedflowTranslation.collect). */
    fun onBlocks(articleId: String, json: String) {
        val page = pages[articleId] ?: return
        try {
            val message = JSONObject(json)
            if (message.getString("session") != page.sessionId) return
            page.collectTimeout?.cancel()
            val array = message.getJSONArray("blocks")
            val blocks = (0 until array.length()).map { i ->
                val block = array.getJSONObject(i)
                val codes = block.getJSONArray("codes")
                ArticleBlock(
                    id = block.getInt("id"),
                    text = block.getString("text"),
                    codes = (0 until codes.length()).map { k ->
                        val code = codes.getJSONObject(k)
                        ProtectedSpan(code.getInt("start"), code.getString("text"))
                    },
                )
            }
            page.session = setup.articleTranslator.open(articleId, page.title, blocks, page.languageTag)
            page.titleBlockId = blocks.firstOrNull()?.takeIf { sameText(it.text, page.title) }?.id
            val runFull = articleId == currentArticleId && page.active
            startRun(page, retryFailed = false, cachedOnly = !runFull)
        } catch (e: Exception) {
            log.w(e) { "could not read the page's blocks" }
            setPageUi(page, ArticleTranslationUi.Idle)
        }
    }

    private fun collect(page: PageState) {
        val newSession = "s${ids.incrementAndGet()}"
        page.sessionId = newSession
        page.session = null
        setPageUi(page, ArticleTranslationUi.Collecting)
        page.commands.trySend(
            "window.feedflowTranslation && window.feedflowTranslation.collect(${JSONObject.quote(newSession)});",
        )
        page.collectTimeout?.cancel()
        page.collectTimeout = viewModelScope.launch {
            delay(COLLECT_TIMEOUT_MILLIS)
            if (pages[page.articleId] === page &&
                page.sessionId == newSession &&
                page.session == null &&
                page.ui == ArticleTranslationUi.Collecting
            ) {
                log.w { "the page did not report its blocks" }
                setPageUi(page, ArticleTranslationUi.Idle)
            }
        }
    }

    private fun startRun(page: PageState, retryFailed: Boolean, cachedOnly: Boolean = false) {
        val current = page.session ?: return
        val sid = page.sessionId ?: return
        page.job?.cancel()
        page.job = null
        page.titleJob?.cancel()
        page.titleJob = null
        page.pendingLiveTitle = null
        val runId = "r${ids.incrementAndGet()}"
        val s = JSONObject.quote(sid)
        val r = JSONObject.quote(runId)
        page.commands.trySend("window.feedflowTranslation.beginRun($s, $r);")
        if (!cachedOnly) setPageUi(page, ArticleTranslationUi.Translating(0, 0))
        page.job = viewModelScope.launch {
            val progress = launch {
                current.states.collect { states ->
                    val total = states.values.count { it != BlockState.SKIPPED }
                    val done = states.values.count { it == BlockState.DONE }
                    if (page.ui is ArticleTranslationUi.Translating) {
                        setPageUi(page, ArticleTranslationUi.Translating(done, total))
                    }
                }
            }
            try {
                val summary = current.run(retryFailed, cachedOnly) { update ->
                    page.commands.trySend(
                        when (update) {
                            is BlockUpdate.Partial ->
                                "window.feedflowTranslation.apply($s, $r, ${update.blockId}, ${JSONObject.quote(update.text)}, true);"
                            is BlockUpdate.Done ->
                                "window.feedflowTranslation.apply($s, $r, ${update.blockId}, ${JSONObject.quote(update.text)}, false);"
                            is BlockUpdate.Cleared ->
                                "window.feedflowTranslation.remove($s, $r, ${update.blockId});"
                        },
                    )
                }
                log.i {
                    "run article=${page.articleId} cachedOnly=$cachedOnly done=${summary.done} " +
                        "failed=${summary.failed} interrupted=${summary.interrupted} " +
                        "skipped=${summary.skipped} modelMissing=${summary.modelMissing}"
                }
                setPageUi(
                    page,
                    if (cachedOnly) {
                        ArticleTranslationUi.Idle
                    } else {
                        ArticleTranslationUi.Finished(summary.canRetry || summary.modelMissing, summary.modelMissing)
                    },
                )
                // fork (Phase 4h / 4l): apply cached list title translation on every mounted page;
                // only run live title inference when this page is the current article.
                val titleBlock = page.titleBlockId
                if (cachedOnly && titleBlock != null && current.states.value[titleBlock] != BlockState.DONE) {
                    val allowInference = page.articleId == currentArticleId
                    showListTitleTranslation(page, PendingTitleTranslation(titleBlock, s, r), allowInference)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log.w(e) { "translation run failed" }
                setPageUi(page, ArticleTranslationUi.Finished(canRetry = true, modelMissing = false))
            } finally {
                progress.cancel()
            }
        }
    }

    private fun launchLiveTitleTranslation(page: PageState, pending: PendingTitleTranslation) {
        page.titleJob?.cancel()
        page.titleJob = viewModelScope.launch {
            showListTitleTranslation(page, pending, allowInference = true)
        }
    }

    private suspend fun showListTitleTranslation(
        page: PageState,
        pending: PendingTitleTranslation,
        allowInference: Boolean,
    ) {
        val id = page.articleId
        val text = page.title?.takeIf { it.isNotBlank() } ?: return
        if (!setup.prefs.enabled.value) return
        val feedId = setup.feedIdOf(id) ?: return
        val item = TitleItem(urlHash = id, title = text, feedId = feedId)
        var translated = setup.titleTranslator.lookup(listOf(item))[id]
        val from = if (translated != null) "cache" else "translated"
        if (translated == null) {
            if (!allowInference) {
                // Defer LLM inference until the user actually swipes onto this page.
                page.pendingLiveTitle = pending
                return
            }
            val pendingRequests = setup.titleTranslator.request(
                listOf(item),
                owner = titleOwner,
                priority = Priority.VISIBLE,
            )
            if (pendingRequests.isEmpty()) {
                log.d { "title: nothing to show (not translated for this feed or no model)" }
                return
            }
            pendingRequests.awaitAll()
            translated = setup.titleTranslator.lookup(listOf(item))[id]
        }
        if (translated == null || pages[id] !== page) return
        page.commands.trySend(
            "window.feedflowTranslation.apply(${pending.quotedSessionId}, ${pending.quotedRunId}, " +
                "${pending.blockId}, ${JSONObject.quote(translated)}, false);",
        )
        log.i { "title shown article=$id from=$from" }
    }

    private fun setPageUi(page: PageState, state: ArticleTranslationUi) {
        page.ui = state
        if (currentArticleId == page.articleId) {
            _ui.value = state
        }
    }

    private fun stopPageJobs(page: PageState) {
        page.job?.cancel()
        page.job = null
        page.titleJob?.cancel()
        page.titleJob = null
        page.collectTimeout?.cancel()
        page.collectTimeout = null
    }

    private fun sameText(a: String, b: String?): Boolean {
        fun norm(x: String) = x.trim().split(Regex("\\s+")).joinToString(" ")
        return b != null && norm(a) == norm(b)
    }

    override fun onCleared() {
        pages.values.forEach { stopPageJobs(it) }
        pages.clear()
    }

    private companion object {
        const val COLLECT_TIMEOUT_MILLIS = 5_000L
    }
}

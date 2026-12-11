package com.prof18.feedflow.shared.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import co.touchlab.kermit.Logger
import com.prof18.feedflow.core.domain.DateFormatter
import com.prof18.feedflow.core.model.ArticleOpenMode
import com.prof18.feedflow.core.model.ArticleReportMessage
import com.prof18.feedflow.core.model.ArticleReportUiState
import com.prof18.feedflow.core.model.FeedItem
import com.prof18.feedflow.core.model.FeedItemId
import com.prof18.feedflow.core.model.FeedItemUrlInfo
import com.prof18.feedflow.core.model.ReaderFontFamily
import com.prof18.feedflow.core.model.ReaderModeData
import com.prof18.feedflow.core.model.ReaderModeState
import com.prof18.feedflow.core.model.ShownContentSource
import com.prof18.feedflow.core.model.canOpenWebReaderMode
import com.prof18.feedflow.core.model.hasNoUrl
import com.prof18.feedflow.core.model.isReaderMode
import com.prof18.feedflow.core.model.resolveWith
import com.prof18.feedflow.database.DatabaseHelper
import com.prof18.feedflow.shared.data.FeedAppearanceSettingsRepository
import com.prof18.feedflow.shared.data.SettingsRepository
import com.prof18.feedflow.shared.domain.ReaderContentLanguage
import com.prof18.feedflow.shared.domain.articlereport.ArticleReporter
import com.prof18.feedflow.shared.domain.contentprefetch.ContentPrefetchGate
import com.prof18.feedflow.shared.domain.feed.ArticleNavigationRepository
import com.prof18.feedflow.shared.domain.feed.ArticlePosition
import com.prof18.feedflow.shared.domain.feed.FeedActionsRepository
import com.prof18.feedflow.shared.domain.feeditem.ArticleContentParser
import com.prof18.feedflow.shared.domain.feeditem.FeedItemContentFileHandler
import com.prof18.feedflow.shared.domain.feeditem.ReaderContentFetcher
import com.prof18.feedflow.shared.domain.readerfont.readerFontFaceCss
import com.prof18.feedflow.shared.domain.recovery.FeedRecoveryCoordinator
import com.prof18.feedflow.shared.domain.recovery.FeedRecoveryRepository
import com.prof18.feedflow.shared.domain.recovery.ReaderFetchResult
import com.prof18.feedflow.shared.domain.recovery.RecoveryTicket
import com.prof18.feedflow.shared.presentation.model.ArticleListSource
import com.prof18.feedflow.shared.presentation.model.ArticleRevealRequest
import io.ktor.http.Url
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds

class ReaderModeViewModel internal constructor(
    private val settingsRepository: SettingsRepository,
    private val feedAppearanceSettingsRepository: FeedAppearanceSettingsRepository,
    private val dateFormatter: DateFormatter,
    private val feedActionsRepository: FeedActionsRepository,
    private val articleContentParser: ArticleContentParser,
    private val readerContentFetcher: ReaderContentFetcher,
    private val feedItemContentFileHandler: FeedItemContentFileHandler,
    private val articleNavigationRepository: ArticleNavigationRepository,
    private val databaseHelper: DatabaseHelper,
    private val articleReporter: ArticleReporter,
    private val recoveryRepository: FeedRecoveryRepository,
    coordinator: FeedRecoveryCoordinator,
    private val contentPrefetchGate: ContentPrefetchGate? = null,
) : ViewModel() {

    private val logger = Logger.withTag("ReaderMode")
    val verificationAvailable: Boolean = coordinator.available
    private val verificationMutableState = MutableStateFlow(ReaderVerificationState())
    val verificationState = verificationMutableState.asStateFlow()
    private var loadTicket: RecoveryTicket? = null
    private var verifyTicket: RecoveryTicket? = null

    private val readerModeMutableState: MutableStateFlow<ReaderModeState> = MutableStateFlow(
        ReaderModeState.Loading,
    )
    val readerModeState = readerModeMutableState.asStateFlow()

    private val pagerWindowMutableState = MutableStateFlow(ReaderPagerWindow())
    val pagerWindowState = pagerWindowMutableState.asStateFlow()

    val readerFontSettingsState = settingsRepository.readerFontSettingsState

    private val canNavigateToPreviousMutableState = MutableStateFlow(false)
    val canNavigateToPreviousState = canNavigateToPreviousMutableState.asStateFlow()

    private val canNavigateToNextMutableState = MutableStateFlow(false)
    val canNavigateToNextState = canNavigateToNextMutableState.asStateFlow()

    private val articlePositionMutableState = MutableStateFlow<ArticlePosition?>(null)
    val articlePositionState = articlePositionMutableState.asStateFlow()

    private val currentArticleMutableState = MutableStateFlow<FeedItemUrlInfo?>(null)
    val currentArticleState = currentArticleMutableState.asStateFlow()

    private val articleRevealMutableState = MutableStateFlow<ArticleRevealRequest?>(null)
    val articleRevealState = articleRevealMutableState.asStateFlow()
    private val articleReportMutableState = MutableStateFlow(ArticleReportUiState())
    val articleReportState = combine(
        currentArticleState,
        readerModeState,
        articleReportMutableState,
    ) { article, state, report ->
        report.copy(
            canReport = article != null && article.url.isNotBlank() &&
                state.isForArticle(article.id) && !report.sending,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, ArticleReportUiState())

    init {
        // Reading and encoding the bundled font files is slow; do it off the main thread
        // before the reader HTML needs the cached @font-face CSS.
        viewModelScope.launch(Dispatchers.Default) {
            settingsRepository.readerFontSettingsState.collect { settings ->
                readerFontFaceCss(settings.bodyFont, settings.headlineFont)
            }
        }
    }

    fun requestArticleReport() {
        if (!articleReportState.value.canReport || articleReportMutableState.value.showDisclosure) return
        articleReportMutableState.update { it.copy(showDisclosure = true) }
    }

    fun confirmArticleReport() {
        val article = currentArticleState.value ?: return
        val state = readerModeState.value
        if (
            !articleReportMutableState.value.showDisclosure || article.url.isBlank() ||
            !state.isForArticle(article.id) || articleReportMutableState.value.sending
        ) {
            return
        }
        val source = (state as? ReaderModeState.Success)?.readerModeData?.shownContentSource?.name?.lowercase()
            ?: "unavailable"
        articleReportMutableState.update {
            it.copy(showDisclosure = false, sending = true, message = ArticleReportMessage.SENDING)
        }
        articleReporter.submit(article.url, source) { sent ->
            if (currentArticleState.value?.id == article.id) {
                val result = if (sent) ArticleReportMessage.SENT else ArticleReportMessage.FAILED
                articleReportMutableState.update { report ->
                    report.copy(
                        sending = false,
                        message = result.takeIf { report.message != null },
                    )
                }
            }
        }
    }

    fun cancelArticleReport() {
        articleReportMutableState.update { it.copy(showDisclosure = false) }
    }

    fun dismissArticleReportMessage() {
        articleReportMutableState.update { it.copy(message = null) }
    }

    private var loadReaderModeJob: Job? = null
    private var currentArticleId: String? = null
    private var currentShownSource: ShownContentSource? = null
    private var lastRequestedSource: ShownContentSource? = null

    private var isReadingSessionActive = false
    private var neighborSyncJob: Job? = null
    private var previousArticleInfo: FeedItemUrlInfo? = null
    private var nextArticleInfo: FeedItemUrlInfo? = null
    private val pageCache = mutableMapOf<String, CachedPage>()
    private val neighborJobs = mutableMapOf<String, Job>()
    private val neighborTickets = mutableMapOf<String, RecoveryTicket>()

    fun beginReadingSession() {
        if (!isReadingSessionActive) {
            isReadingSessionActive = true
            articleNavigationRepository.beginReadingSession()
            viewModelScope.launch {
                articleNavigationRepository.refreshReadingOrderTotal()
                if (isReadingSessionActive) updateNavigationFlags()
            }
        }
        updateNavigationFlags()
        refreshPagerWindow()
        syncNeighbors()
    }

    fun endReadingSession() {
        isReadingSessionActive = false
        articleNavigationRepository.endReadingSession()
        clearNeighbors()
        updateNavigationFlags()
        refreshPagerWindow()
    }

    fun setLoading() {
        loadReaderModeJob?.cancel()
        loadTicket?.revoke()
        loadTicket = null
        readerModeMutableState.value = ReaderModeState.Loading
        refreshPagerWindow()
    }

    fun loadReaderContent(urlInfo: FeedItemUrlInfo) {
        if (urlInfo.id != currentArticleId) articleRevealMutableState.value = null
        val effectiveSource = urlInfo.effectiveContentSource()
        val mobileFeedFallback = contentPrefetchGate?.preferFeedContentWhenUncached() == true
        val isSameArticle = selectArticle(urlInfo) && lastRequestedSource == effectiveSource
        if (!isSameArticle) {
            cancelNeighborJob(urlInfo.id)
            val cached = pageCache[urlInfo.id]
            val canUseCache = cached != null &&
                !cached.needsForegroundLoad &&
                cached.requestedSource == effectiveSource &&
                cached.mobileFeedFallback == mobileFeedFallback &&
                cached.state is ReaderModeState.Success
            lastRequestedSource = effectiveSource
            if (canUseCache) {
                loadReaderModeJob?.cancel()
                loadTicket?.revoke()
                loadTicket = null
                emitIfStillCurrent(urlInfo.id, cached.state)
            } else {
                loadArticleContent(urlInfo, effectiveSource)
            }
        } else {
            refreshPagerWindow()
        }
        if (isReadingSessionActive) {
            syncNeighbors()
        }
    }

    suspend fun getAudioEpisodeReaderInfo(feedItemId: FeedItemId): FeedItemUrlInfo? =
        databaseHelper.getFeedItemUrlInfo(feedItemId.id)

    suspend fun loadCachedRawWebHtml(articleId: String): String? =
        feedItemContentFileHandler.loadRawWebHtml(articleId)

    fun clearSelection() {
        articleReportMutableState.value = ArticleReportUiState()
        loadTicket?.revoke()
        loadTicket = null
        currentArticleMutableState.value = null
    }

    fun verifyWebsite() {
        val state = verificationMutableState.value
        val articleId = state.articleId ?: return
        val verificationUrl = state.verificationUrl ?: return
        val urlInfo = currentArticleMutableState.value?.takeIf { it.id == articleId } ?: return
        if ((state.blockedUntil ?: 0) > Clock.System.now().toEpochMilliseconds()) {
            verificationMutableState.value = state.copy(failed = true)
            return
        }
        verifyTicket?.revoke()
        val ticket = recoveryRepository.issueTicket()
        verifyTicket = ticket
        verificationMutableState.value = state.copy(failed = false)
        viewModelScope.launch {
            val result = try {
                readerContentFetcher.verifyForReader(
                    articleId = articleId,
                    verificationUrl = verificationUrl,
                    save = settingsRepository.isSaveItemContentOnOpenEnabled(),
                    ticket = ticket,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                ReaderFetchResult.Unavailable
            }
            if (currentArticleId != articleId) return@launch
            if (result is ReaderFetchResult.Content) {
                val data = buildReaderModeData(
                    urlInfo = urlInfo,
                    content = result.content,
                    shownContentSource = ShownContentSource.WEB,
                    canToggleContentSource = hasAvailableFeedContent(articleId),
                )
                verificationMutableState.value = ReaderVerificationState(
                    articleId = articleId,
                    saveFailed = result.saveFailed,
                )
                emitIfStillCurrent(articleId, ReaderModeState.Success(data))
            } else {
                verificationMutableState.update { it.copy(failed = true) }
            }
        }
    }

    fun cancelVerification() {
        verifyTicket?.revoke()
        verifyTicket = null
    }

    fun resetState() {
        loadReaderModeJob?.cancel()
        clearNeighbors()
        pageCache.clear()
        currentArticleId = null
        currentShownSource = null
        lastRequestedSource = null
        clearSelection()
        canNavigateToPreviousMutableState.value = false
        canNavigateToNextMutableState.value = false
        articlePositionMutableState.value = null
        readerModeMutableState.value = ReaderModeState.Loading
        pagerWindowMutableState.value = ReaderPagerWindow()
    }

    private fun updateNavigationFlags() {
        val position = currentArticleId?.let { articleNavigationRepository.getArticlePosition(it) }
        articlePositionMutableState.value = position
        canNavigateToPreviousMutableState.value = position != null && position.currentPosition > 1
        canNavigateToNextMutableState.value = position != null && position.currentPosition < position.totalArticles
    }

    private fun loadArticleContent(urlInfo: FeedItemUrlInfo, effectiveSource: ShownContentSource) {
        loadReaderModeJob?.cancel()
        val ticket = replaceLoadTicket()
        readerModeMutableState.value = ReaderModeState.Loading
        refreshPagerWindow()
        loadReaderModeJob = viewModelScope.launch {
            val requestedArticleId = urlInfo.id
            val data = if (effectiveSource == ShownContentSource.FEED) {
                // Feed content preferred; fall back to web parsing when the feed ships no content.
                loadFeedContent(urlInfo) ?: loadWebContent(urlInfo, requestedArticleId, ticket)
            } else {
                // Web content preferred:
                // 1. Reuse local cached reader HTML without network.
                // 2. fork (Phase 4q): when uncached on mobile and setting is enabled, show feed content
                //    instead of fetching over mobile data (fall back to web only if feed has no content).
                // 3. Otherwise fetch web content and fall back to feed content on failure/timeout.
                loadCachedWebContent(urlInfo, requestedArticleId)
                    ?: if (contentPrefetchGate?.preferFeedContentWhenUncached() == true) {
                        loadFeedContent(urlInfo)?.also {
                            logger.i {
                                "ReaderMobileFallback: article=$requestedArticleId source=feed (uncached on mobile)"
                            }
                        } ?: loadWebContent(urlInfo, requestedArticleId, ticket)
                    } else {
                        loadWebContent(urlInfo, requestedArticleId, ticket) ?: loadFeedContent(urlInfo)
                    }
            }

            if (currentArticleId != requestedArticleId) return@launch

            val state = if (data != null) {
                ReaderModeState.Success(data)
            } else {
                contentNotAvailableFor(urlInfo)
            }
            emitIfStillCurrent(requestedArticleId, state)
        }
    }

    private suspend fun loadCachedWebContent(
        urlInfo: FeedItemUrlInfo,
        requestedArticleId: String,
    ): ReaderModeData? {
        if (!urlInfo.canOpenWebReaderMode()) return null
        val content = feedItemContentFileHandler.loadFeedItemContent(requestedArticleId)
            ?.takeIf { it.isNotBlank() }
            ?: return null
        if (currentArticleId != requestedArticleId) return null
        return buildReaderModeData(
            urlInfo = urlInfo,
            content = content,
            shownContentSource = ShownContentSource.WEB,
            canToggleContentSource = hasAvailableFeedContent(urlInfo.id),
        )
    }

    private suspend fun loadWebContent(
        urlInfo: FeedItemUrlInfo,
        requestedArticleId: String,
        ticket: RecoveryTicket,
    ): ReaderModeData? {
        if (!urlInfo.canOpenWebReaderMode()) return null

        val content = feedItemContentFileHandler.loadFeedItemContent(requestedArticleId)
            ?.takeIf { it.isNotBlank() }
            ?: parseWebContent(urlInfo, requestedArticleId, ticket)
            ?: return null
        if (currentArticleId != requestedArticleId) return null

        return buildReaderModeData(
            urlInfo = urlInfo,
            content = content,
            shownContentSource = ShownContentSource.WEB,
            canToggleContentSource = hasAvailableFeedContent(urlInfo.id),
        )
    }

    private suspend fun parseWebContent(
        urlInfo: FeedItemUrlInfo,
        requestedArticleId: String,
        ticket: RecoveryTicket,
    ): String? {
        val result = withTimeoutOrNull(PARSE_TIMEOUT) {
            readerContentFetcher.fetchForReader(
                articleId = requestedArticleId,
                url = urlInfo.url,
                save = settingsRepository.isSaveItemContentOnOpenEnabled(),
                ticket = ticket,
            )
        }
        return when (result) {
            is ReaderFetchResult.Content -> {
                val hadState = verificationMutableState.value.articleId == requestedArticleId
                if (currentArticleId == requestedArticleId && (result.saveFailed || hadState)) {
                    // A successful load supersedes an earlier challenge for this article
                    verificationMutableState.value = ReaderVerificationState(
                        articleId = requestedArticleId,
                        saveFailed = result.saveFailed,
                    )
                }
                result.content
            }
            is ReaderFetchResult.NeedsVerification -> {
                if (currentArticleId == requestedArticleId) {
                    verificationMutableState.value = ReaderVerificationState(
                        articleId = requestedArticleId,
                        verificationUrl = result.verificationUrl,
                        blockedUntil = result.blockedUntil,
                    )
                }
                null
            }
            ReaderFetchResult.Unavailable, null -> null
        }
    }

    private fun replaceLoadTicket(): RecoveryTicket {
        loadTicket?.revoke()
        return recoveryRepository.issueTicket().also { loadTicket = it }
    }

    private suspend fun loadFeedContent(urlInfo: FeedItemUrlInfo): ReaderModeData? {
        val feedContent = databaseHelper.getFeedItemContent(urlInfo.id)
        if (feedContent.isNullOrBlank()) return null
        val storedUrlInfo = databaseHelper.getFeedItemUrlInfo(urlInfo.id)
        // Not every entry point carries the feed source base url, so fall back to the stored one:
        // without it relative links and images in feed-provided content cannot resolve.
        val feedBaseUrl = urlInfo.url.ifBlank {
            (urlInfo.feedSourceBaseUrl ?: storedUrlInfo?.feedSourceBaseUrl).orEmpty()
        }
        val prepared = articleContentParser.prepareFeedContent(html = feedContent, baseUrl = feedBaseUrl)
        if (prepared.isBlank()) return null
        return buildReaderModeData(
            urlInfo = urlInfo,
            content = prepared,
            shownContentSource = ShownContentSource.FEED,
            canToggleContentSource = urlInfo.canOpenWebReaderMode(),
            baseUrl = feedBaseUrl,
        )
    }

    private suspend fun hasAvailableFeedContent(articleId: String): Boolean {
        val feedContent = databaseHelper.getFeedItemContent(articleId)
        return !feedContent.isNullOrBlank()
    }

    private suspend fun buildReaderModeData(
        urlInfo: FeedItemUrlInfo,
        content: String,
        shownContentSource: ShownContentSource,
        canToggleContentSource: Boolean,
        baseUrl: String = urlInfo.getBaseUrl(),
    ): ReaderModeData = ReaderModeData(
        id = FeedItemId(urlInfo.id),
        title = urlInfo.title,
        content = content,
        url = urlInfo.url,
        baseUrl = baseUrl,
        fontSize = settingsRepository.getReaderModeFontSize(),
        lineHeight = settingsRepository.getReaderModeLineHeight(),
        bodyFont = settingsRepository.getReaderModeBodyFont(),
        headlineFont = settingsRepository.getReaderModeHeadlineFont(),
        isBookmarked = urlInfo.isBookmarked,
        commentsUrl = urlInfo.commentsUrl,
        imageUrl = readerImageUrl(urlInfo, shownContentSource),
        shownContentSource = shownContentSource,
        canToggleContentSource = canToggleContentSource,
        siteName = databaseHelper.getFeedItemUrlInfo(urlInfo.id)?.feedSourceTitle ?: urlInfo.feedSourceTitle,
        audioUrl = databaseHelper.getFeedItemAudioUrl(urlInfo.id),
        audioImageUrl = databaseHelper.getFeedItemAudioArtwork(urlInfo.id),
        languageTag = ReaderContentLanguage.fromCachedContent(content),
        pubDateString = databaseHelper.getFeedItemPubDate(urlInfo.id)?.let { millis ->
            dateFormatter.formatDateForReader(
                millis = millis,
                timeFormat = feedAppearanceSettingsRepository.getTimeFormat(),
            )
        },
    )

    private suspend fun readerImageUrl(urlInfo: FeedItemUrlInfo, source: ShownContentSource): String? {
        val imageUrl = urlInfo.imageUrl ?: return null
        if (source == ShownContentSource.FEED) return imageUrl
        val feedContent = databaseHelper.getFeedItemContent(urlInfo.id).orEmpty()
        // Inline feed images may be mastheads or tracking pixels rejected by extraction.
        // Let the parsed article own those images instead of adding them back as a hero.
        return imageUrl.takeUnless {
            feedContent.contains(imageUrl) || feedContent.contains(imageUrl.replace("&", "&amp;"))
        }
    }

    fun toggleContentSource() {
        val urlInfo = currentArticleMutableState.value ?: return
        val shownSource = currentShownSource ?: return
        val previousState = readerModeMutableState.value as? ReaderModeState.Success ?: return
        loadReaderModeJob?.cancel()
        val ticket = replaceLoadTicket()
        readerModeMutableState.value = ReaderModeState.Loading
        refreshPagerWindow()
        loadReaderModeJob = viewModelScope.launch {
            val requestedArticleId = urlInfo.id
            val data = when (shownSource) {
                ShownContentSource.WEB -> loadFeedContent(urlInfo)
                ShownContentSource.FEED -> loadWebContent(urlInfo, requestedArticleId, ticket)
            }
            if (currentArticleId != requestedArticleId) return@launch

            val state = when {
                data != null -> ReaderModeState.Success(data)
                // Full article parsing failed: fall back to the website, like the initial load does.
                shownSource == ShownContentSource.FEED -> contentNotAvailableFor(urlInfo)
                // The toggle is hidden when the feed ships no content, so keep what is on screen.
                else -> previousState
            }
            emitIfStillCurrent(requestedArticleId, state)
        }
    }

    fun updateFontSize(newFontSize: Int) {
        settingsRepository.setReaderModeFontSize(newFontSize)
    }

    fun updateLineHeight(newLineHeight: Int) {
        settingsRepository.setReaderModeLineHeight(newLineHeight)
    }

    fun updateBodyFont(font: ReaderFontFamily) {
        settingsRepository.setReaderModeBodyFont(font)
    }

    fun updateHeadlineFont(font: ReaderFontFamily) {
        settingsRepository.setReaderModeHeadlineFont(font)
    }

    fun updateTitleFontSize(newTitleFontSize: Int) {
        settingsRepository.setReaderModeTitleFontSize(newTitleFontSize)
    }

    fun updateBookmarkStatus(feedItemId: FeedItemId, bookmarked: Boolean) {
        val id = feedItemId.id
        pageCache[id]?.let { cached ->
            val updatedState = when (val s = cached.state) {
                is ReaderModeState.Success -> s.copy(readerModeData = s.readerModeData.copy(isBookmarked = bookmarked))
                is ReaderModeState.ContentNotAvailable -> s.copy(isBookmarked = bookmarked)
                ReaderModeState.Loading -> s
            }
            pageCache[id] = cached.copy(
                urlInfo = cached.urlInfo.copy(isBookmarked = bookmarked),
                state = updatedState,
            )
            if (currentArticleId == id) {
                currentArticleMutableState.value = currentArticleMutableState.value?.copy(isBookmarked = bookmarked)
                readerModeMutableState.value = updatedState
            }
            refreshPagerWindow()
        }
        viewModelScope.launch {
            feedActionsRepository.updateBookmarkStatus(feedItemId, bookmarked)
        }
    }

    private fun emitIfStillCurrent(articleId: String, state: ReaderModeState) {
        if (currentArticleId == articleId) {
            currentShownSource = (state as? ReaderModeState.Success)?.readerModeData?.shownContentSource
            readerModeMutableState.value = state
            val info = currentArticleMutableState.value?.takeIf { it.id == articleId }
            if (info != null) {
                val source = currentShownSource ?: lastRequestedSource ?: info.effectiveContentSource()
                pageCache[articleId] = CachedPage(
                    urlInfo = info,
                    requestedSource = source,
                    state = state,
                    needsForegroundLoad = false,
                    mobileFeedFallback = contentPrefetchGate?.preferFeedContentWhenUncached() == true,
                )
            }
            refreshPagerWindow()
        }
    }

    private fun selectArticle(urlInfo: FeedItemUrlInfo): Boolean {
        val isSameArticle = currentArticleId == urlInfo.id && readerModeMutableState.value.isForArticle(urlInfo.id)
        if (currentArticleId != urlInfo.id) articleReportMutableState.value = ArticleReportUiState()
        if (verificationMutableState.value.articleId != urlInfo.id) {
            // A Retry-After or a pending verification belongs to one article only
            cancelVerification()
            verificationMutableState.value = ReaderVerificationState()
        }
        currentArticleId = urlInfo.id
        currentArticleMutableState.value = urlInfo
        updateNavigationFlags()
        return isSameArticle
    }

    private fun showFallbackForArticle(urlInfo: FeedItemUrlInfo) {
        loadReaderModeJob?.cancel()
        loadTicket?.revoke()
        loadTicket = null
        cancelNeighborJob(urlInfo.id)
        selectArticle(urlInfo)
        currentShownSource = null
        lastRequestedSource = null
        emitIfStillCurrent(urlInfo.id, contentNotAvailableFor(urlInfo))
        if (isReadingSessionActive) {
            syncNeighbors()
        }
    }

    private fun contentNotAvailableFor(urlInfo: FeedItemUrlInfo) = ReaderModeState.ContentNotAvailable(
        url = urlInfo.url,
        id = urlInfo.id,
        isBookmarked = urlInfo.isBookmarked,
    )

    private fun FeedItemUrlInfo.getBaseUrl(): String = try {
        val url = Url(url)
        "${url.protocol.name}://${url.host}"
    } catch (_: Exception) {
        url
    }

    fun navigateToNextArticle() {
        val articleId = currentArticleId ?: run {
            canNavigateToNextMutableState.value = false
            return
        }
        val source = articleNavigationRepository.listSourceOf(articleId)
        val preloadedNext = nextArticleInfo?.takeIf { isReadingSessionActive }
        if (preloadedNext != null) {
            shiftWindowToNext(preloadedNext)
            navigateToArticle(preloadedNext, source)
            return
        }
        viewModelScope.launch {
            val nextArticle = articleNavigationRepository.getNextArticle(articleId)?.toFeedItemUrlInfo()
            if (nextArticle != null) {
                navigateToArticle(nextArticle, source)
            } else {
                canNavigateToNextMutableState.value = false
            }
        }
    }

    fun navigateToPreviousArticle() {
        val articleId = currentArticleId ?: run {
            canNavigateToPreviousMutableState.value = false
            return
        }
        val source = articleNavigationRepository.listSourceOf(articleId)
        val preloadedPrev = previousArticleInfo?.takeIf { isReadingSessionActive }
        if (preloadedPrev != null) {
            shiftWindowToPrevious(preloadedPrev)
            navigateToArticle(preloadedPrev, source)
            return
        }
        val prevArticle = articleNavigationRepository.getPreviousArticle(articleId)?.toFeedItemUrlInfo()
        if (prevArticle != null) {
            navigateToArticle(prevArticle, source)
        } else {
            canNavigateToPreviousMutableState.value = false
        }
    }

    private fun shiftWindowToNext(target: FeedItemUrlInfo) {
        val oldCurrent = currentArticleMutableState.value
        val evictedId = previousArticleInfo?.id
        if (evictedId != null && evictedId != target.id && evictedId != oldCurrent?.id) {
            cancelNeighborJob(evictedId)
            pageCache.remove(evictedId)
        }
        previousArticleInfo = oldCurrent
        nextArticleInfo = null
    }

    private fun shiftWindowToPrevious(target: FeedItemUrlInfo) {
        val oldCurrent = currentArticleMutableState.value
        val evictedId = nextArticleInfo?.id
        if (evictedId != null && evictedId != target.id && evictedId != oldCurrent?.id) {
            cancelNeighborJob(evictedId)
            pageCache.remove(evictedId)
        }
        nextArticleInfo = oldCurrent
        previousArticleInfo = null
    }

    private fun navigateToArticle(article: FeedItemUrlInfo, source: ArticleListSource) {
        viewModelScope.launch {
            feedActionsRepository.markAsRead(hashSetOf(FeedItemId(article.id)))
        }
        if (article.hasNoUrl() || article.canOpenWebReaderMode()) {
            loadReaderContent(article)
        } else {
            showFallbackForArticle(article)
        }
        requestReveal(article.id, source)
    }

    private fun syncNeighbors() {
        if (!isReadingSessionActive) return
        val anchorId = currentArticleId ?: return
        neighborSyncJob?.cancel()
        neighborSyncJob = viewModelScope.launch {
            val prevInfo = articleNavigationRepository.getPreviousArticle(anchorId)?.toFeedItemUrlInfo()
            val nextInfo = articleNavigationRepository.getNextArticle(anchorId)?.toFeedItemUrlInfo()
            if (currentArticleId != anchorId || !isReadingSessionActive) return@launch

            previousArticleInfo = prevInfo
            nextArticleInfo = nextInfo
            updateNavigationFlags()
            canNavigateToPreviousMutableState.value = prevInfo != null
            canNavigateToNextMutableState.value = nextInfo != null

            val keepIds = setOfNotNull(prevInfo?.id, anchorId, nextInfo?.id)
            pruneStalePages(keepIds)
            refreshPagerWindow()

            nextInfo?.let { startNeighborPreload(it) }
            prevInfo?.let { startNeighborPreload(it) }
        }
    }

    private fun startNeighborPreload(urlInfo: FeedItemUrlInfo) {
        val id = urlInfo.id
        if (id == currentArticleId) return
        if (!urlInfo.hasNoUrl() && !urlInfo.canOpenWebReaderMode()) {
            pageCache[id] = CachedPage(
                urlInfo = urlInfo,
                requestedSource = urlInfo.effectiveContentSource(),
                state = contentNotAvailableFor(urlInfo),
                needsForegroundLoad = false,
            )
            refreshPagerWindow()
            return
        }
        val effectiveSource = urlInfo.effectiveContentSource()
        val mobileFeedFallback = contentPrefetchGate?.preferFeedContentWhenUncached() == true
        val existing = pageCache[id]
        if (existing != null &&
            existing.requestedSource == effectiveSource &&
            existing.mobileFeedFallback == mobileFeedFallback &&
            (existing.state !is ReaderModeState.Loading || existing.needsForegroundLoad)
        ) {
            return
        }
        if (neighborJobs[id]?.isActive == true) return

        pageCache[id] = CachedPage(
            urlInfo = urlInfo,
            requestedSource = effectiveSource,
            state = ReaderModeState.Loading,
            needsForegroundLoad = false,
            mobileFeedFallback = mobileFeedFallback,
        )
        refreshPagerWindow()

        val ticket = recoveryRepository.issueTicket()
        neighborTickets.put(id, ticket)?.revoke()
        neighborJobs[id] = viewModelScope.launch {
            try {
                val result = loadNeighborContent(urlInfo, effectiveSource, ticket)
                if (!isReadingSessionActive || id == currentArticleId) return@launch
                if (id != previousArticleInfo?.id && id != nextArticleInfo?.id) return@launch
                pageCache[id] = when (result) {
                    is NeighborLoadResult.Ready -> CachedPage(
                        urlInfo = urlInfo,
                        requestedSource = effectiveSource,
                        state = result.state,
                        needsForegroundLoad = false,
                        mobileFeedFallback = mobileFeedFallback,
                    )
                    NeighborLoadResult.Deferred -> CachedPage(
                        urlInfo = urlInfo,
                        requestedSource = effectiveSource,
                        state = ReaderModeState.Loading,
                        needsForegroundLoad = true,
                        mobileFeedFallback = mobileFeedFallback,
                    )
                }
                refreshPagerWindow()
            } finally {
                neighborTickets.remove(id)?.revoke()
                neighborJobs.remove(id)
            }
        }
    }

    private suspend fun loadNeighborContent(
        urlInfo: FeedItemUrlInfo,
        effectiveSource: ShownContentSource,
        ticket: RecoveryTicket,
    ): NeighborLoadResult {
        if (effectiveSource == ShownContentSource.FEED) {
            val feedData = loadFeedContent(urlInfo)
            if (feedData != null) return NeighborLoadResult.Ready(ReaderModeState.Success(feedData))
            return loadNeighborWebOrFallback(urlInfo, ticket, allowFeedFallback = false)
        }
        return loadNeighborWebOrFallback(urlInfo, ticket, allowFeedFallback = true)
    }

    private suspend fun loadNeighborWebOrFallback(
        urlInfo: FeedItemUrlInfo,
        ticket: RecoveryTicket,
        allowFeedFallback: Boolean,
    ): NeighborLoadResult {
        if (urlInfo.canOpenWebReaderMode()) {
            val cached = feedItemContentFileHandler.loadFeedItemContent(urlInfo.id)
                ?.takeIf { it.isNotBlank() }
            if (cached != null) {
                val data = buildReaderModeData(
                    urlInfo = urlInfo,
                    content = cached,
                    shownContentSource = ShownContentSource.WEB,
                    canToggleContentSource = hasAvailableFeedContent(urlInfo.id),
                )
                return NeighborLoadResult.Ready(ReaderModeState.Success(data))
            }
            // fork (Phase 4q): uncached on mobile with setting enabled -> preload feed content without network.
            if (allowFeedFallback && contentPrefetchGate?.preferFeedContentWhenUncached() == true) {
                val feedData = loadFeedContent(urlInfo)
                if (feedData != null) {
                    logger.i {
                        "ReaderMobileFallback: neighbor article=${urlInfo.id} source=feed (uncached on mobile)"
                    }
                    return NeighborLoadResult.Ready(ReaderModeState.Success(feedData))
                }
            }
            if (contentPrefetchGate?.allowsPrefetch() == false) {
                return NeighborLoadResult.Deferred
            }
            val result = withTimeoutOrNull(PARSE_TIMEOUT) {
                readerContentFetcher.fetchForReader(
                    articleId = urlInfo.id,
                    url = urlInfo.url,
                    save = settingsRepository.isSaveItemContentOnOpenEnabled(),
                    ticket = ticket,
                )
            }
            when (result) {
                is ReaderFetchResult.Content -> {
                    val data = buildReaderModeData(
                        urlInfo = urlInfo,
                        content = result.content,
                        shownContentSource = ShownContentSource.WEB,
                        canToggleContentSource = hasAvailableFeedContent(urlInfo.id),
                    )
                    return NeighborLoadResult.Ready(ReaderModeState.Success(data))
                }
                is ReaderFetchResult.NeedsVerification -> return NeighborLoadResult.Deferred
                ReaderFetchResult.Unavailable, null -> Unit
            }
        }
        if (allowFeedFallback) {
            val feedData = loadFeedContent(urlInfo)
            if (feedData != null) return NeighborLoadResult.Ready(ReaderModeState.Success(feedData))
        }
        return NeighborLoadResult.Ready(contentNotAvailableFor(urlInfo))
    }

    private fun refreshPagerWindow() {
        val currentId = currentArticleId
        val currentSlot = currentId?.let {
            ReaderPageSlot(
                articleId = it,
                state = readerModeMutableState.value,
                isCurrent = true,
            )
        }
        val prevSlot = previousArticleInfo?.takeIf { it.id != currentId }?.let { info ->
            ReaderPageSlot(
                articleId = info.id,
                state = pageCache[info.id]?.state ?: ReaderModeState.Loading,
                isCurrent = false,
            )
        }
        val nextSlot = nextArticleInfo?.takeIf { it.id != currentId }?.let { info ->
            ReaderPageSlot(
                articleId = info.id,
                state = pageCache[info.id]?.state ?: ReaderModeState.Loading,
                isCurrent = false,
            )
        }
        pagerWindowMutableState.value = ReaderPagerWindow(
            previous = prevSlot,
            current = currentSlot,
            next = nextSlot,
        )
    }

    private fun pruneStalePages(keepIds: Set<String>) {
        neighborJobs.keys.filterNot { it in keepIds }.forEach { cancelNeighborJob(it) }
        pageCache.keys.retainAll(keepIds)
    }

    private fun cancelNeighborJob(articleId: String) {
        neighborJobs.remove(articleId)?.cancel()
        neighborTickets.remove(articleId)?.revoke()
    }

    private fun clearNeighbors() {
        neighborSyncJob?.cancel()
        neighborSyncJob = null
        neighborJobs.keys.toList().forEach { cancelNeighborJob(it) }
        previousArticleInfo = null
        nextArticleInfo = null
        val keep = currentArticleId
        if (keep != null) pageCache.keys.retainAll(setOf(keep)) else pageCache.clear()
    }

    fun onArticleRevealed(request: ArticleRevealRequest) {
        articleRevealMutableState.compareAndSet(request, null)
    }

    private fun requestReveal(articleId: String, source: ArticleListSource) {
        articleRevealMutableState.value = ArticleRevealRequest(articleId = articleId, source = source)
    }

    private fun ReaderModeState.isForArticle(articleId: String): Boolean = when (this) {
        ReaderModeState.Loading -> false
        is ReaderModeState.Success -> readerModeData.id.id == articleId
        is ReaderModeState.ContentNotAvailable -> id == articleId
    }

    private fun FeedItem.toFeedItemUrlInfo() = FeedItemUrlInfo(
        id = id,
        url = url,
        title = title,
        isBookmarked = isBookmarked,
        commentsUrl = commentsUrl,
        articleOpenMode = feedSource.articleOpenMode,
        imageUrl = imageUrl,
        feedSourceTitle = feedSource.title,
        feedSourceBaseUrl = feedSource.websiteUrlFallback(),
    )

    /**
     * Which content the reader should show first. URL-less items can only come from the feed.
     * A feed set to open in a browser says nothing about reader content, so it falls back to the
     * global default — that case is reached by paging into the article from another one.
     */
    private fun FeedItemUrlInfo.effectiveContentSource(): ShownContentSource = when {
        hasNoUrl() -> ShownContentSource.FEED
        else -> {
            val globalDefault = settingsRepository.getArticleOpenMode()
            val resolved = articleOpenMode.resolveWith(globalDefault)
            val readerMode = resolved.takeIf { it.isReaderMode() } ?: globalDefault
            if (readerMode == ArticleOpenMode.FEED_CONTENT) ShownContentSource.FEED else ShownContentSource.WEB
        }
    }

    override fun onCleared() {
        clearNeighbors()
        loadTicket?.revoke()
        verifyTicket?.revoke()
        super.onCleared()
    }

    private data class CachedPage(
        val urlInfo: FeedItemUrlInfo,
        val requestedSource: ShownContentSource,
        val state: ReaderModeState,
        val needsForegroundLoad: Boolean = false,
        val mobileFeedFallback: Boolean = false,
    )

    private sealed interface NeighborLoadResult {
        data class Ready(val state: ReaderModeState) : NeighborLoadResult
        data object Deferred : NeighborLoadResult
    }

    private companion object {
        private val PARSE_TIMEOUT = 20.seconds
    }
}

data class ReaderPageSlot(
    val articleId: String,
    val state: ReaderModeState,
    val isCurrent: Boolean,
)

data class ReaderPagerWindow(
    val previous: ReaderPageSlot? = null,
    val current: ReaderPageSlot? = null,
    val next: ReaderPageSlot? = null,
) {
    val slots: List<ReaderPageSlot>
        get() = listOfNotNull(previous, current, next)
}

data class ReaderVerificationState(
    val articleId: String? = null,
    val verificationUrl: String? = null,
    val blockedUntil: Long? = null,
    val failed: Boolean = false,
    val saveFailed: Boolean = false,
)

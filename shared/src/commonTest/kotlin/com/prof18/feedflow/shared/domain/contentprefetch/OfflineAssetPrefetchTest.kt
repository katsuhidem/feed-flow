package com.prof18.feedflow.shared.domain.contentprefetch

import co.touchlab.kermit.Logger
import com.prof18.feedflow.core.model.ArticleOpenMode
import com.prof18.feedflow.core.model.BackgroundPrefetchStatus
import com.prof18.feedflow.core.model.FeedItem
import com.prof18.feedflow.core.model.FeedSource
import com.prof18.feedflow.core.model.ParsedFeedSource
import com.prof18.feedflow.core.model.PrefetchQueueItem
import com.prof18.feedflow.core.model.SyncProgressStage
import com.prof18.feedflow.database.DatabaseHelper
import com.prof18.feedflow.shared.data.SettingsRepository
import com.prof18.feedflow.shared.domain.feeditem.ArticleContentParser
import com.prof18.feedflow.shared.domain.feeditem.ArticlePrefetchParseResult
import com.prof18.feedflow.shared.domain.feeditem.FeedItemContentFileHandler
import com.prof18.feedflow.shared.domain.feeditem.ReaderContentFetcher
import com.prof18.feedflow.shared.domain.feeditem.StagedReaderContent
import com.prof18.feedflow.shared.test.KoinTestBase
import com.prof18.feedflow.shared.test.TestDispatcherProvider.testDispatcher
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.koin.core.module.Module
import org.koin.dsl.module
import org.koin.test.get
import org.koin.test.inject
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OfflineAssetPrefetchTest : KoinTestBase() {

    private val databaseHelper: DatabaseHelper by inject()
    private val fileHandler = InMemoryFileHandler()
    private val assetCache = FakeOfflineAssetCache()
    private var prefetchAllowed = true
    private val parseResults = mutableMapOf<String, ArticlePrefetchParseResult>()

    override fun getTestModules(): List<Module> = super.getTestModules() + module {
        single<FeedItemContentFileHandler> { fileHandler }
        single<ArticleContentParser> {
            object : ArticleContentParser {
                override suspend fun parse(url: String): String? = parseResults[url]?.extractedHtml
                override suspend fun parseForPrefetch(url: String): ArticlePrefetchParseResult =
                    parseResults[url] ?: ArticlePrefetchParseResult(null, null)
                override suspend fun prepareFeedContent(html: String, baseUrl: String?): String = html
            }
        }
    }

    @BeforeTest
    fun reset() {
        fileHandler.clearSync()
        assetCache.reset()
        prefetchAllowed = true
        parseResults.clear()
    }

    @Test
    fun `extractCacheableImageUrls resolves relative urls, unescapes entities, skips data URIs, and caps count`() {
        val html = """
            <article>
              <img src="data:image/gif;base64,R0lGODlh" />
              <img src="/images/cover.png?a=1&amp;b=2" />
              <img src="//cdn.example.com/pic.webp" />
              <img data-src="sub/photo.jpg" />
              <img srcset="https://other.test/1x.jpg 1x, https://other.test/2x.jpg 2x" />
              <img src="https://example.com/images/cover.png?a=1&b=2" />
            </article>
        """.trimIndent()

        val urls = extractCacheableImageUrls(
            htmlFragments = listOf(html),
            baseUrl = "https://example.com/posts/2026/article.html",
            heroImageUrl = "https://hero.test/lead.jpg",
            maxCount = 5,
        )

        assertEquals(
            listOf(
                "https://hero.test/lead.jpg",
                "https://example.com/images/cover.png?a=1&b=2",
                "https://cdn.example.com/pic.webp",
                "https://example.com/posts/2026/sub/photo.jpg",
                "https://other.test/1x.jpg",
            ),
            urls,
        )
    }

    @Test
    fun `prefetch saves raw fallback html on extraction failure and caches images from all sources`() =
        runTest(testDispatcher) {
            seedItem(
                id = "raw-item",
                url = "https://example.com/post/1",
                feedContent = "<p><img src='/feed-img.png'></p>",
                imageUrl = "https://example.com/hero.jpg",
                contentFetched = false,
            )
            parseResults["https://example.com/post/1"] = ArticlePrefetchParseResult(
                extractedHtml = null,
                rawHtml = "<html><body><img src='/raw-img.webp'></body></html>",
            )

            val prefetcher = createPrefetcher()
            assertTrue(prefetcher.prefetch(PrefetchQueueItem("raw-item", "https://example.com/post/1")))

            assertNull(fileHandler.loadFeedItemContent("raw-item"))
            assertEquals(
                "<html><body><img src='/raw-img.webp'></body></html>",
                fileHandler.loadRawWebHtml("raw-item"),
            )
            assertEquals(
                listOf(
                    "https://example.com/hero.jpg",
                    "https://example.com/feed-img.png",
                    "https://example.com/raw-img.webp",
                ),
                assetCache.cachedByArticle["raw-item"],
            )
            assertTrue(assetCache.isBackfilled("raw-item"))
        }

    @Test
    fun `backfill caches images for already-fetched unread articles once and respects mobile gate`() =
        runTest(testDispatcher) {
            seedItem(
                id = "unread-1",
                url = "https://example.com/u1",
                feedContent = "<img src='/u1-feed.png'>",
                imageUrl = "https://example.com/u1-hero.jpg",
                contentFetched = true,
            )
            fileHandler.saveFeedItemContentToFile("unread-1", "<p><img src='/u1-body.webp'></p>")

            // When gate blocks (mobile), backfill does nothing.
            prefetchAllowed = false
            val prefetcher = createPrefetcher()
            prefetcher.backfillUnreadAssets()
            assertTrue(assetCache.cachedByArticle.isEmpty())
            assertFalse(assetCache.isBackfilled("unread-1"))

            // On Wi-Fi, backfill caches images and marks article backfilled.
            prefetchAllowed = true
            prefetcher.backfillUnreadAssets()
            assertEquals(
                listOf(
                    "https://example.com/u1-hero.jpg",
                    "https://example.com/u1-body.webp",
                    "https://example.com/u1-feed.png",
                ),
                assetCache.cachedByArticle["unread-1"],
            )
            assertTrue(assetCache.isBackfilled("unread-1"))

            // Second run skips already-backfilled article.
            val callsAfterFirst = assetCache.cacheCallCount
            prefetcher.backfillUnreadAssets()
            assertEquals(callsAfterFirst, assetCache.cacheCallCount)
        }

    private fun createPrefetcher(): ContentPrefetcher {
        val gate = object : ContentPrefetchGate {
            override fun wifiOnly(): Boolean = true
            override fun allowsPrefetch(): Boolean = prefetchAllowed
        }
        return ContentPrefetcher(
            logger = Logger.withTag("TestPrefetcher"),
            databaseHelper = databaseHelper,
            readerContentFetcher = get<ReaderContentFetcher>(),
            gate = gate,
            fileHandler = fileHandler,
            assetCache = assetCache,
        )
    }

    @Test
    fun `prefetchContent and background backfill report title, image counts, and return to Idle`() =
        runTest(testDispatcher) {
            seedItem(
                id = "p-1",
                url = "https://example.com/p1",
                feedContent = "<p><img src='/a.png'></p>",
                imageUrl = "https://example.com/hero1.jpg",
                contentFetched = false,
            )
            seedItem(
                id = "b-1",
                url = "https://example.com/b1",
                feedContent = "<p><img src='/b.png'></p>",
                imageUrl = "https://example.com/hero2.jpg",
                contentFetched = true,
            )
            parseResults["https://example.com/p1"] = ArticlePrefetchParseResult(
                extractedHtml = "<article>body</article>",
                rawHtml = null,
            )
            fileHandler.saveFeedItemContentToFile("b-1", "<article>already extracted</article>")

            val settingsRepo: SettingsRepository = get()
            settingsRepo.setPrefetchArticleContent(true)
            val prefetcher = createPrefetcher()
            val repo = ContentPrefetchRepositoryImpl(
                logger = Logger.withTag("TestPrefetchRepo"),
                settingsRepository = settingsRepo,
                databaseHelper = databaseHelper,
                contentPrefetcher = prefetcher,
                backgroundPrefetchScheduler = object : BackgroundPrefetchScheduler {
                    override fun start() = Unit
                    override suspend fun cancel() = Unit
                    override fun pause() = Unit
                },
            )

            val syncEvents = mutableListOf<SyncPrefetchProgress>()
            repo.prefetchContent { syncEvents += it }

            assertTrue(syncEvents.isNotEmpty())
            assertTrue(syncEvents.any { it.currentArticleImagesDone == 1 && it.currentArticleImagesTotal == 2 })
            assertEquals("Title p-1", syncEvents.last().currentTitle)
            assertEquals(1, syncEvents.last().completedCount)
            assertEquals(1, syncEvents.last().totalCount)
            assertEquals(2, syncEvents.last().cachedImagesCount)
            assertTrue(syncEvents.last().includesImages)

            val bgStates = mutableListOf<BackgroundPrefetchStatus>()
            val collector = launch(UnconfinedTestDispatcher(testScheduler)) {
                prefetcher.backgroundStatus.collect { bgStates += it }
            }
            prefetcher.prefetchQueuedBatch()
            collector.cancel()

            val runningBackfill = bgStates.filterIsInstance<BackgroundPrefetchStatus.Running>()
                .filter { it.stage == SyncProgressStage.BACKFILLING_ASSETS }
            assertTrue(runningBackfill.isNotEmpty())
            assertTrue(runningBackfill.any { it.currentAssetDone == 1 && it.currentAssetTotal == 2 })
            assertEquals("Title b-1", runningBackfill.last().currentItemLabel)
            assertEquals(1, runningBackfill.last().completedCount)
            assertEquals(2, runningBackfill.last().cachedImagesCount)
            assertEquals(BackgroundPrefetchStatus.Idle, prefetcher.backgroundStatus.value)
        }

    private suspend fun seedItem(
        id: String,
        url: String,
        feedContent: String?,
        imageUrl: String?,
        contentFetched: Boolean,
    ) {
        val source = FeedSource(
            id = "src-1",
            url = "https://example.com/rss",
            title = "Example",
            category = null,
            lastSyncTimestamp = null,
            logoUrl = null,
            websiteUrl = "https://example.com",
            fetchFailed = false,
            articleOpenMode = ArticleOpenMode.FULL_ARTICLE,
            isHiddenFromTimeline = false,
            isPinned = false,
            isNotificationEnabled = false,
            isHideImagesEnabled = false,
        )
        databaseHelper.insertFeedSource(
            listOf(
                ParsedFeedSource(
                    id = source.id,
                    url = source.url,
                    title = source.title,
                    category = null,
                    logoUrl = null,
                    websiteUrl = source.websiteUrl,
                ),
            ),
        )
        databaseHelper.insertFeedItems(
            listOf(
                FeedItem(
                    id = id,
                    url = url,
                    title = "Title $id",
                    subtitle = null,
                    content = feedContent,
                    imageUrl = imageUrl,
                    feedSource = source,
                    pubDateMillis = 10_000L,
                    isRead = false,
                    dateString = null,
                    commentsUrl = null,
                    isBookmarked = false,
                ),
            ),
            lastSyncTimestamp = 0,
        )
        if (contentFetched) {
            databaseHelper.updateContentFetchedStatus(id, fetched = true)
        }
    }

    private class FakeOfflineAssetCache : OfflineAssetCache {
        var enabled = true
        val cachedByArticle = mutableMapOf<String, List<String>>()
        private val backfilled = mutableSetOf<String>()
        var cacheCallCount = 0

        override fun isEnabled(): Boolean = enabled

        override suspend fun cacheArticleImages(
            articleId: String,
            imageUrls: List<String>,
            heroImageUrl: String?,
            onImageProgress: (processed: Int, total: Int, newlyFetched: Int) -> Unit,
        ): Int {
            cacheCallCount++
            cachedByArticle[articleId] = imageUrls
            if (imageUrls.isNotEmpty()) {
                onImageProgress(0, imageUrls.size, 0)
                imageUrls.forEachIndexed { idx, _ ->
                    onImageProgress(idx + 1, imageUrls.size, idx + 1)
                }
            }
            return imageUrls.size
        }

        override fun isBackfilled(articleId: String): Boolean = articleId in backfilled
        override fun markBackfilled(articleId: String) {
            backfilled += articleId
        }

        override suspend fun clearAll() {
            reset()
        }

        fun reset() {
            enabled = true
            cachedByArticle.clear()
            backfilled.clear()
            cacheCallCount = 0
        }
    }

    private class InMemoryFileHandler : FeedItemContentFileHandler {
        private val extracted = mutableMapOf<String, String>()
        private val raw = mutableMapOf<String, String>()

        fun clearSync() {
            extracted.clear()
            raw.clear()
        }

        override suspend fun saveFeedItemContentToFile(feedItemId: String, content: String) {
            extracted[feedItemId] = content
        }

        override suspend fun loadFeedItemContent(feedItemId: String): String? = extracted[feedItemId]
        override suspend fun isContentAvailable(feedItemId: String): Boolean = feedItemId in extracted
        override suspend fun deleteFeedItemContent(feedItemId: String) {
            extracted.remove(feedItemId)
            raw.remove(feedItemId)
        }

        override suspend fun clearAllContent() = clearSync()
        override suspend fun saveRawWebHtml(feedItemId: String, html: String) {
            raw[feedItemId] = html
        }

        override suspend fun loadRawWebHtml(feedItemId: String): String? = raw[feedItemId]
        override suspend fun hasRawWebHtml(feedItemId: String): Boolean = feedItemId in raw

        override suspend fun stageContent(feedItemId: String, content: String): StagedReaderContent? = null
        override suspend fun promoteStaged(staged: StagedReaderContent, commit: (() -> Unit) -> Unit): Boolean = false
        override suspend fun discardStaged(staged: StagedReaderContent) = Unit
    }
}

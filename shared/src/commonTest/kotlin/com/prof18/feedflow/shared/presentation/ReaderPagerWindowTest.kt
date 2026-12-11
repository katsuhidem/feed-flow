package com.prof18.feedflow.shared.presentation

import com.prof18.feedflow.core.model.ArticleOpenMode
import com.prof18.feedflow.core.model.FeedItem
import com.prof18.feedflow.core.model.FeedItemId
import com.prof18.feedflow.core.model.FeedItemUrlInfo
import com.prof18.feedflow.core.model.FeedSource
import com.prof18.feedflow.core.model.ParsedFeedSource
import com.prof18.feedflow.core.model.ReaderModeState
import com.prof18.feedflow.core.model.ShownContentSource
import com.prof18.feedflow.database.DatabaseHelper
import com.prof18.feedflow.shared.domain.contentprefetch.ContentPrefetchGate
import com.prof18.feedflow.shared.domain.feed.FeedStateRepository
import com.prof18.feedflow.shared.domain.feeditem.ArticleContentParser
import com.prof18.feedflow.shared.domain.feeditem.ArticleParseResult
import com.prof18.feedflow.shared.domain.feeditem.FeedItemContentFileHandler
import com.prof18.feedflow.shared.domain.recovery.FeedChallenge
import com.prof18.feedflow.shared.test.KoinTestBase
import com.prof18.feedflow.shared.test.TestDispatcherProvider.testDispatcher
import com.prof18.feedflow.shared.test.fakes.FakeWebsiteSessionHttp
import com.prof18.feedflow.shared.test.koin.RecoveryTestModules
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.koin.core.module.Module
import org.koin.dsl.module
import org.koin.test.inject
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReaderPagerWindowTest : KoinTestBase() {

    private val viewModel: ReaderModeViewModel by inject()
    private val databaseHelper: DatabaseHelper by inject()
    private val feedStateRepository: FeedStateRepository by inject()
    private val contentFileHandler: FeedItemContentFileHandler by inject()

    private val parsedUrls = mutableListOf<String>()
    private val challengedUrls = mutableSetOf<String>()
    private var prefetchAllowed = true
    private var preferFeedWhenUncached = false
    private val sessionHttp = FakeWebsiteSessionHttp()

    override fun getTestModules(): List<Module> =
        super.getTestModules() +
            RecoveryTestModules.enabled(sessionHttp, null) +
            module {
                single<ContentPrefetchGate> {
                    object : ContentPrefetchGate {
                        override fun wifiOnly(): Boolean = true
                        override fun allowsPrefetch(): Boolean = prefetchAllowed
                        override fun preferFeedContentWhenUncached(): Boolean = preferFeedWhenUncached
                    }
                }
                single<ArticleContentParser> {
                    object : ArticleContentParser {
                        override suspend fun parse(url: String): String? =
                            (parseResult(url) as? ArticleParseResult.Content)?.content

                        override suspend fun parseResult(url: String): ArticleParseResult {
                            parsedUrls += url
                            if (url in challengedUrls) {
                                return ArticleParseResult.Challenge(FeedChallenge(url, url, 403, null))
                            }
                            return ArticleParseResult.Content("<p>Body for $url</p>", url)
                        }

                        override suspend fun parseHtml(html: String, url: String): String = html

                        override suspend fun prepareFeedContent(html: String, baseUrl: String?): String = html
                    }
                }
            }

    @BeforeTest
    fun resetControls() {
        parsedUrls.clear()
        challengedUrls.clear()
        prefetchAllowed = true
        preferFeedWhenUncached = false
    }

    @Test
    fun `reading session preloads neighbors without marking them read and reuses cache on navigation`() =
        runTest(testDispatcher) {
            val items = seedArticles("a", "b", "c", "d")

            viewModel.loadReaderContent(items[1].toUrlInfo())
            viewModel.beginReadingSession()
            advanceUntilIdle()

            val window = viewModel.pagerWindowState.value
            assertEquals("a", window.previous?.articleId)
            assertEquals("b", window.current?.articleId)
            assertEquals("c", window.next?.articleId)
            assertIs<ReaderModeState.Success>(window.previous?.state)
            assertIs<ReaderModeState.Success>(window.current?.state)
            assertIs<ReaderModeState.Success>(window.next?.state)

            // Preloading neighbors must not mark them read.
            assertFalse(isRead("a"))
            assertFalse(isRead("c"))

            // Navigating to C reuses the preloaded state without re-parsing C,
            // shifts B into previous, evicts A, and preloads D.
            val parsesBeforeMove = parsedUrls.count { it == items[2].url }
            viewModel.navigateToNextArticle()
            assertEquals("c", viewModel.pagerWindowState.value.current?.articleId)
            assertIs<ReaderModeState.Success>(viewModel.readerModeState.value)
            assertEquals("b", viewModel.pagerWindowState.value.previous?.articleId)

            advanceUntilIdle()
            assertEquals(parsesBeforeMove, parsedUrls.count { it == items[2].url })
            assertTrue(isRead("c"))
            assertEquals("d", viewModel.pagerWindowState.value.next?.articleId)
            assertIs<ReaderModeState.Success>(viewModel.pagerWindowState.value.next?.state)

            // Navigating back to B reuses B from cache without re-parsing B.
            val parsesBeforeBack = parsedUrls.count { it == items[1].url }
            viewModel.navigateToPreviousArticle()
            assertEquals("b", viewModel.pagerWindowState.value.current?.articleId)
            assertIs<ReaderModeState.Success>(viewModel.readerModeState.value)
            advanceUntilIdle()
            assertEquals(parsesBeforeBack, parsedUrls.count { it == items[1].url })
        }

    @Test
    fun `mobile prefetch gate keeps uncached neighbor deferred while loading locally cached neighbor`() =
        runTest(testDispatcher) {
            val items = seedArticles("cached-prev", "current", "uncached-next")
            contentFileHandler.saveFeedItemContentToFile(items[0].id, "<p>Saved locally</p>")
            prefetchAllowed = false

            viewModel.loadReaderContent(items[1].toUrlInfo())
            viewModel.beginReadingSession()
            advanceUntilIdle()

            val window = viewModel.pagerWindowState.value
            // Locally cached previous loads without touching the parser.
            val prevSuccess = assertIs<ReaderModeState.Success>(window.previous?.state)
            assertEquals("<p>Saved locally</p>", prevSuccess.readerModeData.content)
            assertEquals(0, parsedUrls.count { it == items[0].url })

            // Uncached next is deferred (no network fetch while offscreen).
            assertEquals(ReaderModeState.Loading, window.next?.state)
            assertEquals(0, parsedUrls.count { it == items[2].url })

            // Navigating to the deferred neighbor fetches it in the foreground.
            viewModel.navigateToNextArticle()
            advanceUntilIdle()
            assertEquals(1, parsedUrls.count { it == items[2].url })
            assertIs<ReaderModeState.Success>(viewModel.readerModeState.value)
        }

    @Test
    fun `offscreen verification challenge never surfaces until the user opens that article`() =
        runTest(testDispatcher) {
            val items = seedArticles("open", "challenged")
            challengedUrls += items[1].url

            viewModel.loadReaderContent(items[0].toUrlInfo())
            viewModel.beginReadingSession()
            advanceUntilIdle()

            // No verification dialog triggered while reading "open".
            assertNull(viewModel.verificationState.value.verificationUrl)
            assertEquals(ReaderModeState.Loading, viewModel.pagerWindowState.value.next?.state)

            // Opening the challenged article triggers normal foreground verification.
            viewModel.navigateToNextArticle()
            advanceUntilIdle()
            assertEquals(items[1].url, viewModel.verificationState.value.verificationUrl)
        }

    @Test
    fun `bookmarking an article is preserved in cache across swipe navigation`() =
        runTest(testDispatcher) {
            val items = seedArticles("first", "second")

            viewModel.loadReaderContent(items[0].toUrlInfo())
            viewModel.beginReadingSession()
            advanceUntilIdle()

            viewModel.updateBookmarkStatus(FeedItemId(items[0].id), true)
            viewModel.navigateToNextArticle()
            advanceUntilIdle()
            viewModel.navigateToPreviousArticle()
            advanceUntilIdle()

            val state = assertIs<ReaderModeState.Success>(viewModel.readerModeState.value)
            assertTrue(state.readerModeData.isBookmarked)
        }

    @Test
    fun `reading session reports full filter total including opened read article and formats pub date`() =
        runTest(testDispatcher) {
            // Seed 45 items (> 40 page size) so initial readingOrder has 40 while DB has 45.
            val ids = (1..45).map { "item-$it" }.toTypedArray()
            val items = seedArticles(*ids)

            // Mark the first article read (as opening from timeline does) before beginning session.
            databaseHelper.markAsRead(listOf(FeedItemId(items[0].id)))

            viewModel.loadReaderContent(items[0].toUrlInfo())
            viewModel.beginReadingSession()
            advanceUntilIdle()

            val pos1 = viewModel.articlePositionState.value
            assertEquals(1, pos1?.currentPosition)
            assertEquals(45, pos1?.totalArticles)

            val data = assertIs<ReaderModeState.Success>(viewModel.readerModeState.value).readerModeData
            assertTrue(!data.pubDateString.isNullOrBlank())

            // Moving next increments position while keeping total fixed at 45.
            viewModel.navigateToNextArticle()
            advanceUntilIdle()
            val pos2 = viewModel.articlePositionState.value
            assertEquals(2, pos2?.currentPosition)
            assertEquals(45, pos2?.totalArticles)
        }

    @Test
    fun `mobile uncached setting shows feed content for uncached web-reader articles and preloads neighbor feed content`() =
        runTest(testDispatcher) {
            prefetchAllowed = false
            preferFeedWhenUncached = true
            val items = seedArticles(
                "uncached-1",
                "cached-2",
                "uncached-3",
                feedContentById = mapOf(
                    "uncached-1" to "<p>Feed summary 1</p>",
                    "cached-2" to "<p>Feed summary 2</p>",
                    "uncached-3" to "<p>Feed summary 3</p>",
                ),
            )
            contentFileHandler.saveFeedItemContentToFile("cached-2", "<article>Cached reader 2</article>")

            // Open uncached-1 -> shows feed content with zero web fetch, and preloads cached-2 as WEB.
            viewModel.loadReaderContent(items[0].toUrlInfo())
            viewModel.beginReadingSession()
            advanceUntilIdle()

            val state1 = assertIs<ReaderModeState.Success>(viewModel.readerModeState.value)
            assertEquals(ShownContentSource.FEED, state1.readerModeData.shownContentSource)
            assertEquals("<p>Feed summary 1</p>", state1.readerModeData.content)
            assertTrue(state1.readerModeData.canToggleContentSource)
            assertTrue(parsedUrls.isEmpty())

            val neighbor2 = assertIs<ReaderModeState.Success>(viewModel.pagerWindowState.value.next?.state)
            assertEquals(ShownContentSource.WEB, neighbor2.readerModeData.shownContentSource)
            assertEquals("<article>Cached reader 2</article>", neighbor2.readerModeData.content)

            // Move to cached-2 -> next neighbor uncached-3 is preloaded as FEED with zero web fetch.
            viewModel.navigateToNextArticle()
            advanceUntilIdle()
            val neighbor3 = assertIs<ReaderModeState.Success>(viewModel.pagerWindowState.value.next?.state)
            assertEquals(ShownContentSource.FEED, neighbor3.readerModeData.shownContentSource)
            assertEquals("<p>Feed summary 3</p>", neighbor3.readerModeData.content)
            assertTrue(parsedUrls.isEmpty())

            // Move to uncached-3 and explicitly toggle to WEB -> bypasses setting and fetches web content.
            viewModel.navigateToNextArticle()
            advanceUntilIdle()
            assertTrue(parsedUrls.isEmpty())

            viewModel.toggleContentSource()
            advanceUntilIdle()
            val toggled = assertIs<ReaderModeState.Success>(viewModel.readerModeState.value)
            assertEquals(ShownContentSource.WEB, toggled.readerModeData.shownContentSource)
            assertEquals(listOf(items[2].url), parsedUrls)
        }

    @Test
    fun `mobile uncached setting falls back to web fetch when feed has no content`() =
        runTest(testDispatcher) {
            prefetchAllowed = false
            preferFeedWhenUncached = true
            val items = seedArticles("no-feed-body")

            viewModel.loadReaderContent(items[0].toUrlInfo())
            advanceUntilIdle()

            val state = assertIs<ReaderModeState.Success>(viewModel.readerModeState.value)
            assertEquals(ShownContentSource.WEB, state.readerModeData.shownContentSource)
            assertEquals(listOf(items[0].url), parsedUrls)
        }

    private suspend fun seedArticles(
        vararg ids: String,
        feedContentById: Map<String, String?> = emptyMap(),
    ): List<FeedItem> {
        val feedSource = FeedSource(
            id = "pager-source",
            url = "https://example.com/rss.xml",
            title = "Pager Feed",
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
                    id = feedSource.id,
                    url = feedSource.url,
                    title = feedSource.title,
                    category = null,
                    logoUrl = null,
                    websiteUrl = feedSource.websiteUrl,
                ),
            ),
        )
        val baseTime = 10_000L
        val items = ids.mapIndexed { index, id ->
            FeedItem(
                id = id,
                url = "https://example.com/articles/$id",
                title = "Title $id",
                subtitle = "Subtitle $id",
                content = feedContentById[id],
                imageUrl = null,
                feedSource = feedSource,
                pubDateMillis = baseTime - index * 1_000L,
                isRead = false,
                dateString = null,
                commentsUrl = null,
                isBookmarked = false,
            )
        }
        databaseHelper.insertFeedItems(items, lastSyncTimestamp = 0)
        feedStateRepository.getFeeds()
        return items
    }

    private suspend fun isRead(id: String): Boolean =
        databaseHelper.getFeedItems(
            feedFilter = com.prof18.feedflow.core.model.FeedFilter.Timeline,
            pageSize = 50,
            showReadItems = true,
            sortOrder = com.prof18.feedflow.core.model.FeedOrder.NEWEST_FIRST,
        ).first { it.url_hash == id }.is_read

    private fun FeedItem.toUrlInfo() = FeedItemUrlInfo(
        id = id,
        url = url,
        title = title,
        isBookmarked = isBookmarked,
        commentsUrl = commentsUrl,
        articleOpenMode = feedSource.articleOpenMode,
        imageUrl = imageUrl,
        feedSourceTitle = feedSource.title,
        feedSourceBaseUrl = feedSource.websiteUrl,
    )
}

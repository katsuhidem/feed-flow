package com.prof18.feedflow.shared.domain.feed

import co.touchlab.kermit.Logger
import com.prof18.feedflow.core.model.ArticleOpenMode
import com.prof18.feedflow.core.model.FeedItem
import com.prof18.feedflow.core.model.FeedItemId
import com.prof18.feedflow.core.model.FeedSource
import com.prof18.feedflow.core.model.ParsedFeedSource
import com.prof18.feedflow.core.model.SyncAccounts
import com.prof18.feedflow.database.DatabaseHelper
import com.prof18.feedflow.shared.data.SettingsRepository
import com.prof18.feedflow.shared.domain.contentprefetch.OfflineAssetCache
import com.prof18.feedflow.shared.domain.feeditem.FeedItemContentFileHandler
import com.prof18.feedflow.shared.test.FeedItemContentFileHandlerTestImpl
import com.prof18.feedflow.shared.test.KoinTestBase
import com.prof18.feedflow.shared.test.TestDispatcherProvider.testDispatcher
import kotlinx.coroutines.test.runTest
import org.koin.core.module.Module
import org.koin.dsl.module
import org.koin.test.inject
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant

class ReadArticleCleanerTest : KoinTestBase() {

    private val mutableClock = MutableClock(Instant.fromEpochMilliseconds(BASE_TIME_MS))
    private val fileHandler = FeedItemContentFileHandlerTestImpl()
    private val assetCache = RecordingAssetCache()

    private val settingsRepository: SettingsRepository by inject()
    private val databaseHelper: DatabaseHelper by inject()

    override fun getTestModules(): List<Module> = super.getTestModules() + module {
        single<Clock> { mutableClock }
        single<FeedItemContentFileHandler> { fileHandler }
        single {
            DatabaseHelper(
                sqlDriver = get(),
                backgroundDispatcher = testDispatcher,
                logger = Logger.withTag("ReadCleanerTestDB"),
                liveQueryGate = get(),
                clock = mutableClock,
            )
        }
    }

    @BeforeTest
    fun reset() {
        mutableClock.now = Instant.fromEpochMilliseconds(BASE_TIME_MS)
        assetCache.reset()
        settingsRepository.setReadArticleCleanupDays(7)
    }

    @Test
    fun `read_at is set on mark read, preserved on read sync, and cleared when marked unread`() =
        runTest(testDispatcher) {
            seedItems("a1")
            assertNull(databaseHelper.getReadAtMillis("a1"))

            // Mark read at day 0
            databaseHelper.updateReadStatus(FeedItemId("a1"), isRead = true)
            val firstReadAt = databaseHelper.getReadAtMillis("a1")
            assertEquals(BASE_TIME_MS, firstReadAt)

            // Advance 3 days and run FreshRSS read-status sync where a1 is still not unread
            mutableClock.advanceDays(3)
            databaseHelper.updateFeedItemReadStatus(feedItemIds = emptyList())
            assertEquals(BASE_TIME_MS, databaseHelper.getReadAtMillis("a1"))

            // Mark unread -> read_at cleared
            databaseHelper.updateReadStatus(FeedItemId("a1"), isRead = false)
            assertNull(databaseHelper.getReadAtMillis("a1"))
        }

    @Test
    fun `deletes expired read articles, files, non-shared images, and orphans while keeping protected items`() =
        runTest(testDispatcher) {
            val sharedHero = "https://cdn.example.com/shared-hero.jpg"
            seedItemsWithDetails(
                listOf(
                    SeedSpec("expired-read", "https://example.com/1", "<p><img src='/inline1.png'></p>", sharedHero),
                    SeedSpec("recent-read", "https://example.com/2", "<p><img src='/recent.png'></p>", "https://cdn.example.com/r.jpg"),
                    SeedSpec("bookmarked-read", "https://example.com/3", null, "https://cdn.example.com/b.jpg"),
                    SeedSpec("pending-read", "https://example.com/4", null, "https://cdn.example.com/p.jpg"),
                    SeedSpec("unread-item", "https://example.com/5", null, sharedHero),
                ),
            )

            // Save cached reader HTML, raw HTML, and orphan files
            fileHandler.saveFeedItemContentToFile("expired-read", "<article><img src='https://cdn.example.com/extracted.webp'></article>")
            fileHandler.saveRawWebHtml("expired-read", "<html><img src='/raw.jpg'></html>")
            fileHandler.saveFeedItemContentToFile("recent-read", "<article>recent</article>")
            fileHandler.saveFeedItemContentToFile("bookmarked-read", "<article>bookmarked</article>")
            fileHandler.saveFeedItemContentToFile("orphan-id", "<article>orphan</article>")
            fileHandler.saveRawWebHtml("orphan-id", "<html>orphan raw</html>")

            // Mark items read at day 0
            databaseHelper.updateReadStatus(FeedItemId("expired-read"), isRead = true)
            databaseHelper.updateReadStatus(FeedItemId("bookmarked-read"), isRead = true)
            databaseHelper.updateBookmarkStatus(FeedItemId("bookmarked-read"), isBookmarked = true)
            databaseHelper.updateReadStatus(FeedItemId("pending-read"), isRead = true)
            databaseHelper.upsertReadStatusPendingActions(
                feedItemIds = listOf(FeedItemId("pending-read")),
                isRead = true,
                syncAccount = SyncAccounts.FRESH_RSS.name,
            )

            // Advance 5 days and mark recent-read
            mutableClock.advanceDays(5)
            databaseHelper.updateReadStatus(FeedItemId("recent-read"), isRead = true)

            // Advance 3 more days (total 8 days since day 0; recent-read is only 3 days old)
            mutableClock.advanceDays(3)

            val cleaner = createCleaner()
            val result = cleaner.cleanExpiredReadArticles()

            assertEquals(1, result.deletedArticles)
            assertEquals(2, result.deletedOrphanFiles)

            // expired-read is gone from DB and files
            val remainingIds = databaseHelper.getAllFeedItemIds()
            assertFalse("expired-read" in remainingIds)
            assertTrue("recent-read" in remainingIds)
            assertTrue("bookmarked-read" in remainingIds)
            assertTrue("pending-read" in remainingIds)
            assertTrue("unread-item" in remainingIds)

            assertFalse(fileHandler.isContentAvailable("expired-read"))
            assertFalse(fileHandler.hasRawWebHtml("expired-read"))
            assertFalse(fileHandler.isContentAvailable("orphan-id"))
            assertFalse(fileHandler.hasRawWebHtml("orphan-id"))
            assertTrue(fileHandler.isContentAvailable("recent-read"))
            assertTrue(fileHandler.isContentAvailable("bookmarked-read"))

            // Image removal excludes sharedHero because unread-item still uses it
            val removedForExpired = assertNotNull(assetCache.removedByArticle["expired-read"])
            assertFalse(sharedHero in removedForExpired.imageUrls)
            assertNull(removedForExpired.heroImageUrl)
            assertTrue("https://cdn.example.com/extracted.webp" in removedForExpired.imageUrls)
            assertTrue("https://example.com/raw.jpg" in removedForExpired.imageUrls)
            assertTrue("https://example.com/inline1.png" in removedForExpired.imageUrls)

            // Re-inserting expired-read during a later sync is blocked by deleted_feed_items tombstone
            seedItems("expired-read")
            assertFalse("expired-read" in databaseHelper.getAllFeedItemIds())
        }

    @Test
    fun `disabled setting (0 days) skips cleanup completely`() = runTest(testDispatcher) {
        seedItems("old-read")
        fileHandler.saveFeedItemContentToFile("old-read", "<article>body</article>")
        databaseHelper.updateReadStatus(FeedItemId("old-read"), isRead = true)
        mutableClock.advanceDays(30)

        settingsRepository.setReadArticleCleanupDays(0)
        val result = createCleaner().cleanExpiredReadArticles()

        assertEquals(0, result.deletedArticles)
        assertEquals(0, result.deletedOrphanFiles)
        assertEquals(0, result.deletedImages)
        assertTrue("old-read" in databaseHelper.getAllFeedItemIds())
        assertTrue(fileHandler.isContentAvailable("old-read"))
    }

    private fun createCleaner(): ReadArticleCleaner = ReadArticleCleaner(
        databaseHelper = databaseHelper,
        settingsRepository = settingsRepository,
        fileHandler = fileHandler,
        offlineAssetCache = assetCache,
        logger = Logger.withTag("ReadCleanupTest"),
        clock = mutableClock,
    )

    private suspend fun seedItems(vararg ids: String) {
        seedItemsWithDetails(ids.map { SeedSpec(it, "https://example.com/$it", null, null) })
    }

    private suspend fun seedItemsWithDetails(specs: List<SeedSpec>) {
        val source = FeedSource(
            id = "src-1",
            url = "https://example.com/feed.xml",
            title = "Example",
            category = null,
            lastSyncTimestamp = null,
            logoUrl = null,
            websiteUrl = "https://example.com",
            fetchFailed = false,
            articleOpenMode = ArticleOpenMode.DEFAULT,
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
            feedItems = specs.map { spec ->
                FeedItem(
                    id = spec.id,
                    url = spec.url,
                    title = "Title ${spec.id}",
                    subtitle = null,
                    content = spec.content,
                    imageUrl = spec.imageUrl,
                    feedSource = source,
                    pubDateMillis = BASE_TIME_MS,
                    isRead = false,
                    dateString = null,
                    commentsUrl = null,
                    isBookmarked = false,
                )
            },
            lastSyncTimestamp = mutableClock.now.toEpochMilliseconds(),
        )
    }

    private data class SeedSpec(
        val id: String,
        val url: String,
        val content: String?,
        val imageUrl: String?,
    )

    private class MutableClock(var now: Instant) : Clock {
        override fun now(): Instant = now
        fun advanceDays(days: Int) {
            now = now.plus(days.days)
        }
    }

    private class RecordingAssetCache : OfflineAssetCache {
        data class Removed(val imageUrls: Set<String>, val heroImageUrl: String?)
        val removedByArticle = mutableMapOf<String, Removed>()

        fun reset() {
            removedByArticle.clear()
        }

        override fun isEnabled(): Boolean = true
        override suspend fun cacheArticleImages(
            articleId: String,
            imageUrls: List<String>,
            heroImageUrl: String?,
            onImageProgress: (processed: Int, total: Int, newlyFetched: Int) -> Unit,
        ): Int = 0
        override fun isBackfilled(articleId: String): Boolean = false
        override fun markBackfilled(articleId: String) = Unit
        override suspend fun removeArticleAssets(
            articleId: String,
            imageUrls: Collection<String>,
            heroImageUrl: String?,
        ): Int {
            removedByArticle[articleId] = Removed(imageUrls.toSet(), heroImageUrl)
            return imageUrls.size
        }

        override suspend fun clearAll() = Unit
    }

    private companion object {
        const val BASE_TIME_MS = 1_760_000_000_000L
    }
}

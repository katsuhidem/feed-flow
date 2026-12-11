package com.prof18.feedflow.shared.presentation

import app.cash.turbine.test
import com.prof18.feedflow.core.model.AutoDeletePeriod
import com.prof18.feedflow.core.model.FeedItemId
import com.prof18.feedflow.database.DatabaseHelper
import com.prof18.feedflow.shared.domain.contentprefetch.ContentPrefetchRepository
import com.prof18.feedflow.shared.domain.feeditem.FeedItemContentFileHandler
import com.prof18.feedflow.shared.domain.model.SyncPeriod
import com.prof18.feedflow.shared.test.ContentPrefetchRepositoryFake
import com.prof18.feedflow.shared.test.KoinTestBase
import com.prof18.feedflow.shared.test.buildFeedItem
import com.prof18.feedflow.shared.test.generators.FeedSourceGenerator
import com.prof18.feedflow.shared.test.toParsedFeedSource
import kotlinx.coroutines.test.runTest
import org.koin.test.inject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SyncAndStorageSettingsViewModelTest : KoinTestBase() {

    private val viewModel: SyncAndStorageSettingsViewModel by inject()
    private val feedItemContentFileHandler: FeedItemContentFileHandler by inject()
    private val databaseHelper: DatabaseHelper by inject()
    private val contentPrefetchRepository: ContentPrefetchRepository by inject()

    @Test
    fun `state is loaded from settings repository on init`() = runTest {
        viewModel.state.test {
            val initialState = awaitItem()
            assertEquals(SyncPeriod.NEVER, initialState.syncPeriod)
            assertEquals(AutoDeletePeriod.DISABLED, initialState.autoDeletePeriod)
            assertFalse(initialState.backgroundSyncRestrictions.syncOnlyOnWifi)
            assertFalse(initialState.backgroundSyncRestrictions.syncOnlyWhenCharging)
            assertTrue(initialState.refreshFeedsOnLaunch)
        }
    }

    @Test
    fun `updateSyncPeriod updates state`() = runTest {
        viewModel.state.test {
            awaitItem()

            val newPeriod = SyncPeriod.ONE_DAY
            viewModel.updateSyncPeriod(newPeriod)

            assertEquals(newPeriod, awaitItem().syncPeriod)
        }
    }

    @Test
    fun `updateAutoDeletePeriod updates state`() = runTest {
        viewModel.state.test {
            awaitItem()

            val newPeriod = AutoDeletePeriod.ONE_WEEK
            viewModel.updateAutoDeletePeriod(newPeriod)

            assertEquals(newPeriod, awaitItem().autoDeletePeriod)
        }
    }

    @Test
    fun `updateSyncOnlyOnWifi updates state`() = runTest {
        viewModel.state.test {
            awaitItem()

            viewModel.updateSyncOnlyOnWifi(true)
            assertTrue(awaitItem().backgroundSyncRestrictions.syncOnlyOnWifi)

            viewModel.updateSyncOnlyOnWifi(false)
            assertFalse(awaitItem().backgroundSyncRestrictions.syncOnlyOnWifi)
        }
    }

    @Test
    fun `updateSyncOnlyWhenCharging updates state`() = runTest {
        viewModel.state.test {
            awaitItem()

            viewModel.updateSyncOnlyWhenCharging(true)
            assertTrue(awaitItem().backgroundSyncRestrictions.syncOnlyWhenCharging)

            viewModel.updateSyncOnlyWhenCharging(false)
            assertFalse(awaitItem().backgroundSyncRestrictions.syncOnlyWhenCharging)
        }
    }

    @Test
    fun `updateRefreshFeedsOnLaunch updates state`() = runTest {
        viewModel.state.test {
            awaitItem()

            viewModel.updateRefreshFeedsOnLaunch(false)
            assertFalse(awaitItem().refreshFeedsOnLaunch)

            viewModel.updateRefreshFeedsOnLaunch(true)
            assertTrue(awaitItem().refreshFeedsOnLaunch)
        }
    }

    @Test
    fun `clearDownloadedArticleContent clears saved content`() = runTest {
        val feedItemId = "item-id"
        feedItemContentFileHandler.saveFeedItemContentToFile(feedItemId, "content")
        assertTrue(feedItemContentFileHandler.isContentAvailable(feedItemId))

        viewModel.clearDownloadedArticleContent()

        assertFalse(feedItemContentFileHandler.isContentAvailable(feedItemId))
    }

    @Test
    fun `clearDownloadedArticleContent resets content_fetched for unread and bookmarked items only`() = runTest {
        val source = FeedSourceGenerator.feedSource(id = "src-1", url = "https://example.com/rss", title = "Src", category = null)
        databaseHelper.insertFeedSource(listOf(source.toParsedFeedSource()))
        databaseHelper.insertFeedItems(
            listOf(
                buildFeedItem(id = "unread", title = "Unread", pubDateMillis = 3, source = source),
                buildFeedItem(id = "read-plain", title = "Read", pubDateMillis = 2, source = source),
                buildFeedItem(id = "read-starred", title = "Starred", pubDateMillis = 1, source = source),
            ),
            lastSyncTimestamp = 0L,
        )
        databaseHelper.updateReadStatus(FeedItemId("read-plain"), isRead = true)
        databaseHelper.updateReadStatus(FeedItemId("read-starred"), isRead = true)
        databaseHelper.updateBookmarkStatus(FeedItemId("read-starred"), isBookmarked = true)
        listOf("unread", "read-plain", "read-starred").forEach { id ->
            databaseHelper.updateContentFetchedStatus(id, fetched = true)
            feedItemContentFileHandler.saveFeedItemContentToFile(id, "<article>$id</article>")
        }
        assertTrue(databaseHelper.getUnfetchedItems().isEmpty())

        viewModel.clearDownloadedArticleContent()

        assertTrue((contentPrefetchRepository as ContentPrefetchRepositoryFake).cancelFetchingCalled)
        assertFalse(feedItemContentFileHandler.isContentAvailable("unread"))
        val unfetchedIds = databaseHelper.getUnfetchedItems().map { it.feedItemId }.toSet()
        assertEquals(setOf("unread", "read-starred"), unfetchedIds)
    }
}

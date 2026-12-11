package com.prof18.feedflow.android.home

import com.prof18.feedflow.core.model.BackgroundPrefetchStatus
import com.prof18.feedflow.core.model.FinishedFeedUpdateStatus
import com.prof18.feedflow.core.model.InProgressFeedUpdateStatus
import com.prof18.feedflow.core.model.StartedFeedUpdateStatus
import com.prof18.feedflow.core.model.SyncProgressStage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class FeedRefreshPillTest {

    @Test
    fun `shows tailnet connecting state while started and tailnet is starting`() {
        val content = formatSyncPillContent(
            loadingState = StartedFeedUpdateStatus,
            isTailnetStarting = true,
        )

        assertEquals(SyncPillContent(primaryText = "Tailscale に接続中..."), content)
    }

    @Test
    fun `shows article count during FreshRSS sync and determinate progress when total is known`() {
        val pageBased = formatSyncPillContent(
            loadingState = InProgressFeedUpdateStatus(
                refreshedFeedCount = 500,
                totalFeedCount = 0,
                stage = SyncProgressStage.FETCHING_ARTICLES,
                fetchedItemsCount = 500,
            ),
        )
        assertEquals("記事を取得中 (500件)", pageBased?.primaryText)
        assertNull(pageBased?.progress)

        val chunkBased = formatSyncPillContent(
            loadingState = InProgressFeedUpdateStatus(
                refreshedFeedCount = 200,
                totalFeedCount = 400,
                stage = SyncProgressStage.FETCHING_ARTICLES,
                fetchedItemsCount = 200,
            ),
        )
        assertEquals("記事を取得中 200/400", chunkBased?.primaryText)
        assertEquals(0.5f, chunkBased?.progress)
    }

    @Test
    fun `shows feed name and item count during RSS fetch`() {
        val content = formatSyncPillContent(
            loadingState = InProgressFeedUpdateStatus(
                refreshedFeedCount = 5,
                totalFeedCount = 10,
                stage = SyncProgressStage.FETCHING_FEEDS,
                currentItemLabel = "Tech Blog",
                fetchedItemsCount = 42,
            ),
        )

        assertEquals("フィードを取得中 5/10", content?.primaryText)
        assertEquals("42件取得 ・ Tech Blog", content?.secondaryText)
        assertEquals(0.5f, content?.progress)
    }

    @Test
    fun `shows article title, per-article image n over total, and cumulative image count during prefetch`() {
        val midImage = formatSyncPillContent(
            loadingState = InProgressFeedUpdateStatus(
                refreshedFeedCount = 3,
                totalFeedCount = 15,
                stage = SyncProgressStage.PREFETCHING_CONTENT,
                currentItemLabel = "Kotlin 2.3 新機能まとめ",
                cachedImagesCount = 12,
                currentAssetDone = 6,
                currentAssetTotal = 12,
                includesImages = true,
            ),
        )

        assertEquals("本文・画像を先読み中 3/15", midImage?.primaryText)
        assertEquals("画像 6/12 ・ Kotlin 2.3 新機能まとめ", midImage?.secondaryText)
        assertEquals(3.5f / 15f, midImage?.progress!!, 0.001f)

        val afterArticle = formatSyncPillContent(
            loadingState = InProgressFeedUpdateStatus(
                refreshedFeedCount = 4,
                totalFeedCount = 15,
                stage = SyncProgressStage.PREFETCHING_CONTENT,
                currentItemLabel = "Kotlin 2.3 新機能まとめ",
                cachedImagesCount = 18,
                includesImages = true,
            ),
        )

        assertEquals("本文・画像を先読み中 4/15", afterArticle?.primaryText)
        assertEquals("画像 18枚取得 ・ Kotlin 2.3 新機能まとめ", afterArticle?.secondaryText)
        assertEquals(4f / 15f, afterArticle?.progress!!, 0.001f)
    }

    @Test
    fun `shows cleanup n over total and unread count during status sync`() {
        val cleaning = formatSyncPillContent(
            loadingState = InProgressFeedUpdateStatus(
                refreshedFeedCount = 10,
                totalFeedCount = 40,
                stage = SyncProgressStage.CLEANING_UP,
            ),
        )
        assertEquals("既読記事とキャッシュを掃除中 10/40", cleaning?.primaryText)
        assertEquals(0.25f, cleaning?.progress)

        val syncing = formatSyncPillContent(
            loadingState = InProgressFeedUpdateStatus(
                refreshedFeedCount = 0,
                totalFeedCount = 0,
                stage = SyncProgressStage.SYNCING_STATUS,
                fetchedItemsCount = 896,
            ),
        )
        assertEquals("既読・未読を同期中 (未読 896件)", syncing?.primaryText)
    }

    @Test
    fun `shows background prefetch progress only when foreground sync and new articles pill are inactive`() {
        val bg = BackgroundPrefetchStatus.Running(
            stage = SyncProgressStage.BACKFILLING_ASSETS,
            completedCount = 10,
            totalCount = 50,
            currentItemLabel = "Android 17 解説",
            cachedImagesCount = 34,
            includesImages = true,
        )

        val shown = formatSyncPillContent(
            loadingState = FinishedFeedUpdateStatus,
            backgroundPrefetchStatus = bg,
            isNewArticlesPillVisible = false,
        )
        assertNotNull(shown)
        assertEquals("未読の画像をキャッシュ中 10/50", shown?.primaryText)
        assertEquals("画像 34枚取得 ・ Android 17 解説", shown?.secondaryText)
        assertEquals(0.2f, shown?.progress)

        val hiddenByNewArticles = formatSyncPillContent(
            loadingState = FinishedFeedUpdateStatus,
            backgroundPrefetchStatus = bg,
            isNewArticlesPillVisible = true,
        )
        assertNull(hiddenByNewArticles)

        val idle = formatSyncPillContent(
            loadingState = FinishedFeedUpdateStatus,
            backgroundPrefetchStatus = BackgroundPrefetchStatus.Idle,
        )
        assertNull(idle)
    }
}

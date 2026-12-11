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
    fun `shows article title and cached image count during prefetch`() {
        val content = formatSyncPillContent(
            loadingState = InProgressFeedUpdateStatus(
                refreshedFeedCount = 3,
                totalFeedCount = 15,
                stage = SyncProgressStage.PREFETCHING_CONTENT,
                currentItemLabel = "Kotlin 2.3 新機能まとめ",
                cachedImagesCount = 12,
                includesImages = true,
            ),
        )

        assertEquals("本文・画像を先読み中 3/15", content?.primaryText)
        assertEquals("画像 12枚取得 ・ Kotlin 2.3 新機能まとめ", content?.secondaryText)
        assertEquals(0.2f, content?.progress)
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

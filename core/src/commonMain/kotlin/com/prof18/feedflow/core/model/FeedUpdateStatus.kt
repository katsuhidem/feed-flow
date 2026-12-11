package com.prof18.feedflow.core.model

sealed interface FeedUpdateStatus {
    val refreshedFeedCount: Int
    val totalFeedCount: Int

    fun isLoading(): Boolean {
        return this is StartedFeedUpdateStatus || this is InProgressFeedUpdateStatus
    }
}

/**
 * fork (Phase 4p): identifies which step of feed synchronization or prefetching is currently active.
 */
enum class SyncProgressStage {
    CONNECTING,
    FETCHING_SOURCES,
    FETCHING_FEEDS,
    FETCHING_ARTICLES,
    FETCHING_STARRED,
    SYNCING_STATUS,
    CHECKING_DUPLICATES,
    PREFETCHING_CONTENT,
    BACKFILLING_ASSETS,
    CLEANING_UP,
}

data object NoFeedSourcesStatus : FeedUpdateStatus {
    override val refreshedFeedCount: Int = 0
    override val totalFeedCount: Int = 0
}

data object StartedFeedUpdateStatus : FeedUpdateStatus {
    override val refreshedFeedCount: Int = 0
    override val totalFeedCount: Int = 0
}

data class InProgressFeedUpdateStatus(
    override val refreshedFeedCount: Int,
    override val totalFeedCount: Int,
    // fork (Phase 4p): detailed progress metadata for status pill
    val stage: SyncProgressStage = SyncProgressStage.FETCHING_FEEDS,
    val currentItemLabel: String? = null,
    val fetchedItemsCount: Int = 0,
    val cachedImagesCount: Int = 0,
    val currentAssetDone: Int = 0,
    val currentAssetTotal: Int = 0,
    val includesImages: Boolean = false,
) : FeedUpdateStatus

data object FinishedFeedUpdateStatus : FeedUpdateStatus {
    override val refreshedFeedCount: Int = 0
    override val totalFeedCount: Int = 0
}

/**
 * fork (Phase 4p): live progress of background content prefetch and unread image backfill,
 * kept separate from [FeedUpdateStatus] so pull-to-refresh and new-articles indicators stay unaffected.
 */
sealed interface BackgroundPrefetchStatus {
    data object Idle : BackgroundPrefetchStatus

    data class Running(
        val stage: SyncProgressStage,
        val completedCount: Int,
        val totalCount: Int,
        val currentItemLabel: String? = null,
        val cachedImagesCount: Int = 0,
        val currentAssetDone: Int = 0,
        val currentAssetTotal: Int = 0,
        val includesImages: Boolean = false,
    ) : BackgroundPrefetchStatus
}

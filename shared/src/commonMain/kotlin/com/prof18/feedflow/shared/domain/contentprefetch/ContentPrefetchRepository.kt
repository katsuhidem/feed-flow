package com.prof18.feedflow.shared.domain.contentprefetch

import com.prof18.feedflow.core.model.BackgroundPrefetchStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** fork (Phase 4p): progress reported during synchronous prefetch inside a feed refresh. */
data class SyncPrefetchProgress(
    val completedCount: Int,
    val totalCount: Int,
    val currentTitle: String?,
    val cachedImagesCount: Int,
    val currentArticleImagesDone: Int = 0,
    val currentArticleImagesTotal: Int = 0,
    val includesImages: Boolean,
)

interface ContentPrefetchRepository {
    val backgroundStatus: StateFlow<BackgroundPrefetchStatus>
        get() = MutableStateFlow(BackgroundPrefetchStatus.Idle)

    suspend fun prefetchContent()
    suspend fun prefetchContent(onProgress: (SyncPrefetchProgress) -> Unit) = prefetchContent()
    fun startBackgroundFetching()
    suspend fun cancelFetching()
    fun pauseFetching()

    companion object {
        const val FIRST_PAGE_SIZE = 15L
    }
}

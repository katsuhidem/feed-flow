package com.prof18.feedflow.shared.domain.contentprefetch

import co.touchlab.kermit.Logger
import com.prof18.feedflow.core.model.BackgroundPrefetchStatus
import com.prof18.feedflow.core.model.PrefetchQueueItem
import com.prof18.feedflow.database.DatabaseHelper
import com.prof18.feedflow.shared.data.SettingsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlin.time.Clock

internal class ContentPrefetchRepositoryImpl(
    private val logger: Logger,
    private val settingsRepository: SettingsRepository,
    private val databaseHelper: DatabaseHelper,
    private val contentPrefetcher: ContentPrefetcher,
    private val backgroundPrefetchScheduler: BackgroundPrefetchScheduler,
) : ContentPrefetchRepository {

    override val backgroundStatus: StateFlow<BackgroundPrefetchStatus> = contentPrefetcher.backgroundStatus

    private var immediateJob: Job? = null

    override suspend fun prefetchContent() = prefetchContent {}

    override suspend fun prefetchContent(onProgress: (SyncPrefetchProgress) -> Unit) = coroutineScope {
        if (!settingsRepository.isPrefetchArticleContentEnabled()) {
            logger.d { "Content prefetch is disabled" }
            return@coroutineScope
        }

        immediateJob?.cancelAndJoin()
        val job = launch {
            try {
                val immediateItems = databaseHelper.getFirstUnfetchedItemsBatch(
                    pageSize = ContentPrefetchRepository.FIRST_PAGE_SIZE,
                )
                logger.d { "Found ${immediateItems.size} items for immediate prefetch" }
                val total = immediateItems.size
                var completed = 0
                var totalImages = 0
                for (item in immediateItems) {
                    var includesImages = false
                    var currentTitle: String? = null
                    // fork (Phase 4a): allowed=false means the app holds prefetching back; the rest is queued below.
                    val outcome = contentPrefetcher.prefetchWithDetails(
                        item = PrefetchQueueItem(feedItemId = item.feedItemId, url = item.url),
                        onStart = { title, cacheImages ->
                            includesImages = cacheImages
                            currentTitle = title
                            onProgress(
                                SyncPrefetchProgress(
                                    completedCount = completed,
                                    totalCount = total,
                                    currentTitle = title,
                                    cachedImagesCount = totalImages,
                                    includesImages = cacheImages,
                                ),
                            )
                        },
                        onImageProgress = { imgDone, imgTotal, newlyFetched ->
                            onProgress(
                                SyncPrefetchProgress(
                                    completedCount = completed,
                                    totalCount = total,
                                    currentTitle = currentTitle,
                                    cachedImagesCount = totalImages + newlyFetched,
                                    currentArticleImagesDone = imgDone,
                                    currentArticleImagesTotal = imgTotal,
                                    includesImages = includesImages,
                                ),
                            )
                        },
                    )
                    if (!outcome.allowed) break
                    completed++
                    totalImages += outcome.fetchedImages
                    onProgress(
                        SyncPrefetchProgress(
                            completedCount = completed,
                            totalCount = total,
                            currentTitle = outcome.title,
                            cachedImagesCount = totalImages,
                            includesImages = includesImages,
                        ),
                    )
                }

                val queueItems = databaseHelper.getUnfetchedItems().map { item ->
                    PrefetchQueueItem(feedItemId = item.feedItemId, url = item.url)
                }
                databaseHelper.insertPrefetchQueueItems(
                    items = queueItems,
                    currentTimeMillis = Clock.System.now().toEpochMilliseconds(),
                )
                logger.d { "Queued ${queueItems.size} items for background prefetch" }
                startBackgroundFetching()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger.e(e) { "Error in prefetchContent" }
            }
        }
        immediateJob = job
        try {
            job.join()
        } finally {
            if (immediateJob === job) immediateJob = null
        }
    }

    override fun startBackgroundFetching() {
        if (!settingsRepository.isPrefetchArticleContentEnabled()) {
            logger.d { "Content prefetch is disabled" }
            return
        }
        backgroundPrefetchScheduler.start()
    }

    override suspend fun cancelFetching() {
        immediateJob?.cancelAndJoin()
        backgroundPrefetchScheduler.cancel()
        databaseHelper.clearPrefetchQueue()
    }

    override fun pauseFetching() {
        backgroundPrefetchScheduler.pause()
    }
}

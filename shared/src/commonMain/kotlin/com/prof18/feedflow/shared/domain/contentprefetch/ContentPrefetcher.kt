package com.prof18.feedflow.shared.domain.contentprefetch

import co.touchlab.kermit.Logger
import com.prof18.feedflow.core.model.BackgroundPrefetchStatus
import com.prof18.feedflow.core.model.FeedOrder
import com.prof18.feedflow.core.model.PrefetchQueueItem
import com.prof18.feedflow.core.model.SyncProgressStage
import com.prof18.feedflow.database.DatabaseHelper
import com.prof18.feedflow.shared.data.FeedAppearanceSettingsRepository
import com.prof18.feedflow.shared.domain.feeditem.FeedItemContentFileHandler
import com.prof18.feedflow.shared.domain.feeditem.ReaderContentFetcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

internal class ContentPrefetcher(
    private val logger: Logger,
    private val databaseHelper: DatabaseHelper,
    private val readerContentFetcher: ReaderContentFetcher,
    // fork (Phase 4a)
    private val gate: ContentPrefetchGate? = null,
    // fork (Phase 4n)
    private val fileHandler: FeedItemContentFileHandler? = null,
    private val assetCache: OfflineAssetCache? = null,
    private val feedAppearanceSettingsRepository: FeedAppearanceSettingsRepository? = null,
) {
    internal data class PrefetchItemOutcome(
        val allowed: Boolean,
        val title: String?,
        val fetchedImages: Int,
    )

    private val backgroundStatusMutableState =
        MutableStateFlow<BackgroundPrefetchStatus>(BackgroundPrefetchStatus.Idle)
    val backgroundStatus: StateFlow<BackgroundPrefetchStatus> = backgroundStatusMutableState.asStateFlow()

    suspend fun prefetchQueuedBatch() {
        val queuedItems = databaseHelper.getNextPrefetchBatch()
        logger.d { "Processing ${queuedItems.size} queued items" }
        val cacheAssets = assetCache?.isEnabled() == true
        var processed = 0
        var totalImages = 0
        try {
            if (queuedItems.isNotEmpty() && gate?.allowsPrefetch() != false) {
                backgroundStatusMutableState.value = BackgroundPrefetchStatus.Running(
                    stage = SyncProgressStage.PREFETCHING_CONTENT,
                    completedCount = 0,
                    totalCount = queuedItems.size,
                    cachedImagesCount = 0,
                    includesImages = cacheAssets,
                )
            }
            for (item in queuedItems) {
                var currentTitle: String? = null
                val outcome = prefetchWithDetails(
                    item = item,
                    onStart = { title, includesImages ->
                        currentTitle = title
                        backgroundStatusMutableState.value = BackgroundPrefetchStatus.Running(
                            stage = SyncProgressStage.PREFETCHING_CONTENT,
                            completedCount = processed,
                            totalCount = queuedItems.size,
                            currentItemLabel = title,
                            cachedImagesCount = totalImages,
                            includesImages = includesImages,
                        )
                    },
                    onImageProgress = { imgDone, imgTotal, newlyFetched ->
                        backgroundStatusMutableState.value = BackgroundPrefetchStatus.Running(
                            stage = SyncProgressStage.PREFETCHING_CONTENT,
                            completedCount = processed,
                            totalCount = queuedItems.size,
                            currentItemLabel = currentTitle,
                            cachedImagesCount = totalImages + newlyFetched,
                            currentAssetDone = imgDone,
                            currentAssetTotal = imgTotal,
                            includesImages = cacheAssets,
                        )
                    },
                )
                if (!outcome.allowed) return
                processed++
                totalImages += outcome.fetchedImages
                backgroundStatusMutableState.value = BackgroundPrefetchStatus.Running(
                    stage = SyncProgressStage.PREFETCHING_CONTENT,
                    completedCount = processed,
                    totalCount = queuedItems.size,
                    currentItemLabel = outcome.title,
                    cachedImagesCount = totalImages,
                    includesImages = cacheAssets,
                )
            }
            backfillUnreadAssets()
        } finally {
            backgroundStatusMutableState.value = BackgroundPrefetchStatus.Idle
        }
    }

    /**
     * @return false when the app holds prefetching back (fork, Phase 4a): nothing was fetched and
     *   the item is still queued and unfetched
     */
    suspend fun prefetch(item: PrefetchQueueItem): Boolean = prefetchWithDetails(item).allowed

    internal suspend fun prefetchWithDetails(
        item: PrefetchQueueItem,
        onStart: (title: String?, includesImages: Boolean) -> Unit = { _, _ -> },
        onImageProgress: (processed: Int, total: Int, newlyFetched: Int) -> Unit = { _, _, _ -> },
    ): PrefetchItemOutcome {
        if (gate?.allowsPrefetch() == false) {
            logger.i { "Prefetch held: not allowed on this connection" }
            return PrefetchItemOutcome(allowed = false, title = null, fetchedImages = 0)
        }
        val cacheAssets = assetCache?.isEnabled() == true
        val assetInfo = databaseHelper.getPrefetchAssetInfo(item.feedItemId)
        val title = assetInfo?.title?.takeIf { it.isNotBlank() }
        onStart(title, cacheAssets)

        logger.d { "Prefetching: ${item.feedItemId}" }
        val result = readerContentFetcher.fetchForPrefetch(
            feedItemId = item.feedItemId,
            url = item.url,
            save = true,
            saveRawOnFailure = cacheAssets,
        )
        if (result.extractedHtml != null) {
            logger.d { "Prefetched successfully: ${item.feedItemId}" }
        } else if (result.rawHtml != null) {
            logger.i { "OfflineCache: saved raw fallback HTML for ${item.feedItemId} (${result.rawHtml.length} chars)" }
        } else {
            logger.d { "Parse failed for: ${item.feedItemId}, skipping permanently" }
        }
        var fetchedImages = 0
        if (cacheAssets && assetCache != null) {
            val urls = extractCacheableImageUrls(
                htmlFragments = listOf(result.extractedHtml, assetInfo?.feedContent, result.rawHtml),
                baseUrl = item.url,
                heroImageUrl = assetInfo?.imageUrl,
            )
            fetchedImages = assetCache.cacheArticleImages(
                articleId = item.feedItemId,
                imageUrls = urls,
                heroImageUrl = assetInfo?.imageUrl,
                onImageProgress = onImageProgress,
            )
            assetCache.markBackfilled(item.feedItemId)
        }
        // Failed items are marked as fetched too: prefetch is best-effort.
        databaseHelper.updateContentFetchedStatus(item.feedItemId, fetched = true)
        databaseHelper.removePrefetchQueueItem(item.feedItemId)
        return PrefetchItemOutcome(allowed = true, title = title, fetchedImages = fetchedImages)
    }

    /**
     * fork (Phase 4n): backfills image caches (and raw fallback HTML when extracted body is absent)
     * for already-fetched unread articles while on Wi-Fi.
     */
    suspend fun backfillUnreadAssets() {
        val cache = assetCache ?: return
        if (!cache.isEnabled() || gate?.allowsPrefetch() == false) return
        val sortOrder = feedAppearanceSettingsRepository?.getFeedOrder() ?: FeedOrder.NEWEST_FIRST
        val candidates = databaseHelper.getUnreadFetchedItemsForBackfill(BACKFILL_LIMIT, sortOrder)
            .filterNot { cache.isBackfilled(it.feedItemId) }
        if (candidates.isEmpty()) return
        logger.i { "OfflineCache: backfill start count=${candidates.size}" }
        var processed = 0
        var totalImages = 0
        try {
            for (item in candidates) {
                if (gate?.allowsPrefetch() == false) {
                    logger.i { "OfflineCache: backfill paused (connection changed) processed=$processed" }
                    return
                }
                val title = item.title?.takeIf { it.isNotBlank() }
                backgroundStatusMutableState.value = BackgroundPrefetchStatus.Running(
                    stage = SyncProgressStage.BACKFILLING_ASSETS,
                    completedCount = processed,
                    totalCount = candidates.size,
                    currentItemLabel = title,
                    cachedImagesCount = totalImages,
                    includesImages = true,
                )
                val extractedHtml = fileHandler?.loadFeedItemContent(item.feedItemId)
                var rawHtml = fileHandler?.loadRawWebHtml(item.feedItemId)
                if (extractedHtml == null && rawHtml == null && item.url.isNotBlank()) {
                    rawHtml = readerContentFetcher.fetchRawWebHtml(item.feedItemId, item.url)
                    if (rawHtml != null) {
                        logger.i { "OfflineCache: backfill saved raw HTML for ${item.feedItemId}" }
                    }
                }
                val urls = extractCacheableImageUrls(
                    htmlFragments = listOf(extractedHtml, item.feedContent, rawHtml),
                    baseUrl = item.url,
                    heroImageUrl = item.imageUrl,
                )
                totalImages += cache.cacheArticleImages(
                    articleId = item.feedItemId,
                    imageUrls = urls,
                    heroImageUrl = item.imageUrl,
                    onImageProgress = { imgDone, imgTotal, newlyFetched ->
                        backgroundStatusMutableState.value = BackgroundPrefetchStatus.Running(
                            stage = SyncProgressStage.BACKFILLING_ASSETS,
                            completedCount = processed,
                            totalCount = candidates.size,
                            currentItemLabel = title,
                            cachedImagesCount = totalImages + newlyFetched,
                            currentAssetDone = imgDone,
                            currentAssetTotal = imgTotal,
                            includesImages = true,
                        )
                    },
                )
                cache.markBackfilled(item.feedItemId)
                processed++
                backgroundStatusMutableState.value = BackgroundPrefetchStatus.Running(
                    stage = SyncProgressStage.BACKFILLING_ASSETS,
                    completedCount = processed,
                    totalCount = candidates.size,
                    currentItemLabel = title,
                    cachedImagesCount = totalImages,
                    includesImages = true,
                )
            }
            logger.i { "OfflineCache: backfill done processed=$processed" }
        } finally {
            backgroundStatusMutableState.value = BackgroundPrefetchStatus.Idle
        }
    }

    private companion object {
        const val BACKFILL_LIMIT = 200L
    }
}

package com.prof18.feedflow.shared.domain.contentprefetch

import co.touchlab.kermit.Logger
import com.prof18.feedflow.core.model.FeedOrder
import com.prof18.feedflow.core.model.PrefetchQueueItem
import com.prof18.feedflow.database.DatabaseHelper
import com.prof18.feedflow.shared.data.FeedAppearanceSettingsRepository
import com.prof18.feedflow.shared.domain.feeditem.FeedItemContentFileHandler
import com.prof18.feedflow.shared.domain.feeditem.ReaderContentFetcher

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
    suspend fun prefetchQueuedBatch() {
        val queuedItems = databaseHelper.getNextPrefetchBatch()
        logger.d { "Processing ${queuedItems.size} queued items" }
        for (item in queuedItems) {
            if (!prefetch(item)) return
        }
        backfillUnreadAssets()
    }

    /**
     * @return false when the app holds prefetching back (fork, Phase 4a): nothing was fetched and
     *   the item is still queued and unfetched
     */
    suspend fun prefetch(item: PrefetchQueueItem): Boolean {
        if (gate?.allowsPrefetch() == false) {
            logger.i { "Prefetch held: not allowed on this connection" }
            return false
        }
        logger.d { "Prefetching: ${item.feedItemId}" }
        val cacheAssets = assetCache?.isEnabled() == true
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
        if (cacheAssets && assetCache != null) {
            val assetInfo = databaseHelper.getPrefetchAssetInfo(item.feedItemId)
            val urls = extractCacheableImageUrls(
                htmlFragments = listOf(result.extractedHtml, assetInfo?.feedContent, result.rawHtml),
                baseUrl = item.url,
                heroImageUrl = assetInfo?.imageUrl,
            )
            assetCache.cacheArticleImages(item.feedItemId, urls, assetInfo?.imageUrl)
            assetCache.markBackfilled(item.feedItemId)
        }
        // Failed items are marked as fetched too: prefetch is best-effort.
        databaseHelper.updateContentFetchedStatus(item.feedItemId, fetched = true)
        databaseHelper.removePrefetchQueueItem(item.feedItemId)
        return true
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
        for (item in candidates) {
            if (gate?.allowsPrefetch() == false) {
                logger.i { "OfflineCache: backfill paused (connection changed) processed=$processed" }
                return
            }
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
            cache.cacheArticleImages(item.feedItemId, urls, item.imageUrl)
            cache.markBackfilled(item.feedItemId)
            processed++
        }
        logger.i { "OfflineCache: backfill done processed=$processed" }
    }

    private companion object {
        const val BACKFILL_LIMIT = 200L
    }
}

package com.prof18.feedflow.shared.domain.feed

import co.touchlab.kermit.Logger
import com.prof18.feedflow.core.model.FeedItemId
import com.prof18.feedflow.database.DatabaseHelper
import com.prof18.feedflow.database.PrefetchAssetInfo
import com.prof18.feedflow.shared.data.SettingsRepository
import com.prof18.feedflow.shared.domain.contentprefetch.OfflineAssetCache
import com.prof18.feedflow.shared.domain.contentprefetch.extractCacheableImageUrls
import com.prof18.feedflow.shared.domain.feeditem.FeedItemContentFileHandler
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days

/**
 * fork (Phase 4o): automatically deletes read (non-bookmarked, non-pending-sync) articles
 * together with their cached reader HTML, raw web fallback HTML, and cached images once
 * [SettingsRepository.getReadArticleCleanupDays] days have elapsed since `read_at`.
 * Also prunes orphan files in `files/articles/` whose article IDs no longer exist in DB.
 */
class ReadArticleCleaner internal constructor(
    private val databaseHelper: DatabaseHelper,
    private val settingsRepository: SettingsRepository,
    private val fileHandler: FeedItemContentFileHandler,
    private val offlineAssetCache: OfflineAssetCache? = null,
    private val logger: Logger,
    private val clock: Clock = Clock.System,
) {
    data class CleanupResult(
        val deletedArticles: Int,
        val deletedOrphanFiles: Int,
        val deletedImages: Int,
    )

    suspend fun cleanExpiredReadArticles(
        onProgress: (cleaned: Int, total: Int) -> Unit = { _, _ -> },
    ): CleanupResult {
        val retentionDays = settingsRepository.getReadArticleCleanupDays()
        if (retentionDays <= 0) {
            logger.d { "ReadCleanup: skipped (disabled)" }
            return CleanupResult(deletedArticles = 0, deletedOrphanFiles = 0, deletedImages = 0)
        }

        val thresholdMillis = clock.now().minus(retentionDays.days).toEpochMilliseconds()
        val expiredItems = databaseHelper.getExpiredReadItems(readBeforeMillis = thresholdMillis)
        if (expiredItems.isNotEmpty()) {
            onProgress(0, expiredItems.size)
        }

        // Extract image URLs before deleting article HTML files.
        val imageUrlsByItem: List<Pair<PrefetchAssetInfo, List<String>>> = expiredItems.map { item ->
            val extractedHtml = fileHandler.loadFeedItemContent(item.feedItemId)
            val rawHtml = fileHandler.loadRawWebHtml(item.feedItemId)
            val urls = extractCacheableImageUrls(
                htmlFragments = listOf(extractedHtml, rawHtml, item.feedContent),
                baseUrl = item.url,
                heroImageUrl = item.imageUrl,
                maxCount = MAX_IMAGES_TO_CLEAN_PER_ARTICLE,
            )
            item to urls
        }

        if (expiredItems.isNotEmpty()) {
            databaseHelper.deleteExpiredReadItems(expiredItems.map { it.feedItemId })
        }

        val remainingIds = databaseHelper.getAllFeedItemIds()
        val remainingHeroImages = if (imageUrlsByItem.isNotEmpty()) {
            databaseHelper.getAllDistinctImageUrls()
        } else {
            emptySet()
        }

        var deletedImages = 0
        imageUrlsByItem.forEachIndexed { index, (item, imageUrls) ->
            fileHandler.deleteFeedItemContent(item.feedItemId)
            val safeImageUrls = imageUrls.filterNot { it in remainingHeroImages }
            val safeHeroImage = item.imageUrl?.takeIf { it !in remainingHeroImages }
            deletedImages += offlineAssetCache?.removeArticleAssets(
                articleId = item.feedItemId,
                imageUrls = safeImageUrls,
                heroImageUrl = safeHeroImage,
            ) ?: 0
            onProgress(index + 1, imageUrlsByItem.size)
        }

        val deletedOrphans = fileHandler.deleteOrphanContent(remainingIds)
        databaseHelper.cleanupOldDeletedItems()

        logger.i {
            "ReadCleanup: retention_days=$retentionDays deleted_articles=${expiredItems.size} " +
                "deleted_orphans=$deletedOrphans deleted_images=$deletedImages"
        }
        return CleanupResult(
            deletedArticles = expiredItems.size,
            deletedOrphanFiles = deletedOrphans,
            deletedImages = deletedImages,
        )
    }

    /** Removes cached article HTML files for items deleted by [FeedFetcherRepository.cleanOldFeeds]. */
    suspend fun deleteArticleFilesFor(ids: Collection<FeedItemId>) {
        for (id in ids) {
            fileHandler.deleteFeedItemContent(id.id)
        }
    }

    private companion object {
        const val MAX_IMAGES_TO_CLEAN_PER_ARTICLE = 100
    }
}

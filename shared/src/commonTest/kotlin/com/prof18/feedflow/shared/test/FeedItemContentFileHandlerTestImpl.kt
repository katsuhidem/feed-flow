package com.prof18.feedflow.shared.test

import com.prof18.feedflow.shared.domain.feeditem.FeedItemContentFileHandler
import com.prof18.feedflow.shared.domain.feeditem.StagedReaderContent

class FeedItemContentFileHandlerTestImpl : FeedItemContentFileHandler {
    private val contentMap = mutableMapOf<String, String>()
    private val rawContentMap = mutableMapOf<String, String>()
    val savedIds = mutableListOf<String>()
    val stagedIds = mutableListOf<String>()
    var failPromotion = false

    override suspend fun saveFeedItemContentToFile(feedItemId: String, content: String) {
        savedIds += feedItemId
        contentMap[feedItemId] = content
    }

    override suspend fun loadFeedItemContent(feedItemId: String): String? {
        return contentMap[feedItemId]
    }

    override suspend fun isContentAvailable(feedItemId: String): Boolean {
        return contentMap.containsKey(feedItemId)
    }

    override suspend fun saveRawWebHtml(feedItemId: String, html: String) {
        rawContentMap[feedItemId] = html
    }

    override suspend fun loadRawWebHtml(feedItemId: String): String? {
        return rawContentMap[feedItemId]
    }

    override suspend fun hasRawWebHtml(feedItemId: String): Boolean {
        return rawContentMap.containsKey(feedItemId)
    }

    override suspend fun deleteFeedItemContent(feedItemId: String) {
        contentMap.remove(feedItemId)
        rawContentMap.remove(feedItemId)
    }

    override suspend fun deleteOrphanContent(validFeedItemIds: Set<String>): Int {
        var deleted = 0
        val orphanContent = contentMap.keys.filter { it !in validFeedItemIds }
        orphanContent.forEach {
            contentMap.remove(it)
            deleted++
        }
        val orphanRaw = rawContentMap.keys.filter { it !in validFeedItemIds }
        orphanRaw.forEach {
            rawContentMap.remove(it)
            deleted++
        }
        return deleted
    }

    override suspend fun clearAllContent() {
        contentMap.clear()
        rawContentMap.clear()
    }

    override suspend fun stageContent(feedItemId: String, content: String): StagedReaderContent {
        stagedIds += feedItemId
        return StagedReaderContent(feedItemId, content)
    }

    override suspend fun promoteStaged(staged: StagedReaderContent, commit: (() -> Unit) -> Unit): Boolean {
        if (failPromotion) return false
        var promoted = false
        return try {
            commit {
                contentMap[staged.feedItemId] = staged.token as String
                promoted = true
            }
            promoted
        } catch (_: IllegalStateException) {
            false
        }
    }

    override suspend fun discardStaged(staged: StagedReaderContent) = Unit
}

package com.prof18.feedflow.shared.domain.contentprefetch

import io.ktor.http.URLBuilder
import io.ktor.http.Url

/**
 * fork (Phase 4n): caches article images (and warms list thumbnails) on Wi-Fi so reader mode
 * and offline fallback web views display images without network access.
 */
interface OfflineAssetCache {
    /** True when the user enabled Wi-Fi image & raw web page caching. */
    fun isEnabled(): Boolean

    /**
     * Downloads and caches [imageUrls], and warms list thumbnails for [heroImageUrl].
     * Returns the number of newly downloaded images saved into the disk cache.
     */
    suspend fun cacheArticleImages(
        articleId: String,
        imageUrls: List<String>,
        heroImageUrl: String?,
        onImageProgress: (processed: Int, total: Int, newlyFetched: Int) -> Unit = { _, _, _ -> },
    ): Int

    /** True if [articleId] has already been backfilled for offline asset caching. */
    fun isBackfilled(articleId: String): Boolean

    /** Marks [articleId] as backfilled so it is not re-processed on subsequent syncs. */
    fun markBackfilled(articleId: String)

    /**
     * fork (Phase 4o): deletes cached images and backfill state for a deleted article.
     * Returns the number of cached image files removed from the reader image store.
     */
    suspend fun removeArticleAssets(
        articleId: String,
        imageUrls: Collection<String>,
        heroImageUrl: String?,
    ): Int = 0

    /** Clears all cached images and backfill tracking. */
    suspend fun clearAll()
}

/**
 * Extracts up to [maxCount] cacheable http(s) image URLs from article HTML fragments and
 * [heroImageUrl], resolving relative URLs against [baseUrl].
 */
fun extractCacheableImageUrls(
    htmlFragments: List<String?>,
    baseUrl: String?,
    heroImageUrl: String?,
    maxCount: Int = MAX_IMAGES_PER_ARTICLE,
): List<String> {
    val result = LinkedHashSet<String>()

    fun addCandidate(raw: String?) {
        if (result.size >= maxCount || raw.isNullOrBlank()) return
        val unescaped = raw.trim()
            .replace("&amp;", "&")
            .replace("&#38;", "&")
            .replace("&#x26;", "&")
        if (unescaped.isEmpty() ||
            unescaped.startsWith("data:", ignoreCase = true) ||
            unescaped.startsWith("javascript:", ignoreCase = true) ||
            unescaped.startsWith("blob:", ignoreCase = true) ||
            unescaped.startsWith("#")
        ) {
            return
        }
        val resolved = resolveUrl(unescaped, baseUrl) ?: return
        if (resolved.startsWith("http://", ignoreCase = true) ||
            resolved.startsWith("https://", ignoreCase = true)
        ) {
            result += resolved
        }
    }

    addCandidate(heroImageUrl)

    for (html in htmlFragments) {
        if (result.size >= maxCount || html.isNullOrBlank()) continue
        for (match in IMG_TAG_REGEX.findAll(html)) {
            if (result.size >= maxCount) break
            val attrs = match.value
            var foundPrimary = false
            for (attrRegex in IMG_SRC_ATTR_REGEXES) {
                val attrMatch = attrRegex.find(attrs) ?: continue
                val value = attrMatch.groupValues[1].ifBlank { attrMatch.groupValues[2] }
                if (value.isNotBlank() && !value.startsWith("data:", ignoreCase = true)) {
                    addCandidate(value)
                    foundPrimary = true
                    break
                }
            }
            if (!foundPrimary) {
                val srcsetMatch = SRCSET_ATTR_REGEX.find(attrs)
                if (srcsetMatch != null) {
                    val srcsetValue = srcsetMatch.groupValues[1].ifBlank { srcsetMatch.groupValues[2] }
                    pickFirstSrcsetUrl(srcsetValue)?.let(::addCandidate)
                }
            }
        }
    }

    return result.toList()
}

private fun pickFirstSrcsetUrl(srcset: String): String? =
    srcset.split(',')
        .mapNotNull { entry -> entry.trim().split(WHITESPACE_REGEX).firstOrNull()?.takeIf { it.isNotBlank() } }
        .firstOrNull { !it.startsWith("data:", ignoreCase = true) }

private fun resolveUrl(candidate: String, baseUrl: String?): String? {
    if (candidate.startsWith("http://", ignoreCase = true) ||
        candidate.startsWith("https://", ignoreCase = true)
    ) {
        return candidate
    }
    val base = baseUrl?.takeIf { it.isNotBlank() }?.let { runCatching { Url(it) }.getOrNull() } ?: return null
    if (candidate.startsWith("//")) {
        return "${base.protocol.name}:$candidate"
    }
    return runCatching {
        val origin = buildString {
            append(base.protocol.name)
            append("://")
            append(base.host)
            if (base.specifiedPort != 0 && base.specifiedPort != base.protocol.defaultPort) {
                append(':')
                append(base.specifiedPort)
            }
        }
        if (candidate.startsWith("/")) {
            "$origin$candidate"
        } else {
            val basePath = base.encodedPath
            val dirPath = basePath.substringBeforeLast('/', "")
            val combined = if (dirPath.isEmpty()) "/$candidate" else "$dirPath/$candidate"
            URLBuilder("$origin$combined").buildString()
        }
    }.getOrNull()
}

private const val MAX_IMAGES_PER_ARTICLE = 20
private val WHITESPACE_REGEX = Regex("\\s+")
private val IMG_TAG_REGEX = Regex("<img\\b[^>]*>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
private val IMG_SRC_ATTR_REGEXES = listOf(
    Regex("""\bsrc\s*=\s*(?:"([^"]*)"|'([^']*)')""", RegexOption.IGNORE_CASE),
    Regex("""\bdata-src\s*=\s*(?:"([^"]*)"|'([^']*)')""", RegexOption.IGNORE_CASE),
    Regex("""\bdata-original\s*=\s*(?:"([^"]*)"|'([^']*)')""", RegexOption.IGNORE_CASE),
    Regex("""\bdata-lazy-src\s*=\s*(?:"([^"]*)"|'([^']*)')""", RegexOption.IGNORE_CASE),
)
private val SRCSET_ATTR_REGEX = Regex("""\bsrcset\s*=\s*(?:"([^"]*)"|'([^']*)')""", RegexOption.IGNORE_CASE)

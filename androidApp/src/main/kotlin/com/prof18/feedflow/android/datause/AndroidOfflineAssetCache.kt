package com.prof18.feedflow.android.datause

import android.content.Context
import co.touchlab.kermit.Logger
import coil3.SingletonImageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import com.prof18.feedflow.shared.domain.contentprefetch.OfflineAssetCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * fork (Phase 4n): Android implementation of [OfflineAssetCache].
 * Caches article images in a 300 MB disk LRU cache and warms Coil's disk cache for list
 * thumbnails while on Wi-Fi. Also serves cached images synchronously to WebView's
 * shouldInterceptRequest() when offline or when mobile media blocking is active.
 */
class AndroidOfflineAssetCache(
    private val context: Context,
    private val prefs: DataUsePrefs,
) : OfflineAssetCache {
    private val log = Logger.withTag("OfflineCache")
    private val store = DiskImageLruStore(File(context.cacheDir, CACHE_DIR_NAME))
    private val backfillPrefs = context.getSharedPreferences(BACKFILL_PREFS_NAME, Context.MODE_PRIVATE)

    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    override fun isEnabled(): Boolean = prefs.cacheMediaOnWifi.value

    override suspend fun cacheArticleImages(
        articleId: String,
        imageUrls: List<String>,
        heroImageUrl: String?,
        onImageProgress: (processed: Int, total: Int, newlyFetched: Int) -> Unit,
    ): Int = withContext(Dispatchers.IO) {
        var cachedCount = 0
        var skippedCount = 0
        val total = imageUrls.size
        if (total > 0) {
            onImageProgress(0, total, 0)
        }
        imageUrls.forEachIndexed { index, url ->
            if (store.contains(url)) {
                skippedCount++
            } else if (fetchAndStoreSync(url) != null) {
                cachedCount++
            }
            onImageProgress(index + 1, total, cachedCount)
        }
        if (!heroImageUrl.isNullOrBlank()) {
            warmCoilThumbnail(heroImageUrl)
        }
        if (cachedCount > 0 || imageUrls.isNotEmpty()) {
            log.i {
                "article=$articleId images=${imageUrls.size} fetched=$cachedCount already_cached=$skippedCount " +
                    "cache_mb=${store.totalBytes() / (1024 * 1024)}"
            }
        }
        cachedCount
    }

    override fun isBackfilled(articleId: String): Boolean =
        backfillPrefs.getBoolean(articleId, false)

    override fun markBackfilled(articleId: String) {
        if (backfillPrefs.all.size > MAX_BACKFILL_KEYS) {
            backfillPrefs.edit().clear().apply()
        }
        backfillPrefs.edit().putBoolean(articleId, true).apply()
    }

    override suspend fun removeArticleAssets(
        articleId: String,
        imageUrls: Collection<String>,
        heroImageUrl: String?,
    ): Int = withContext(Dispatchers.IO) {
        val deleted = store.deleteAll(imageUrls)
        backfillPrefs.edit().remove(articleId).apply()
        if (!heroImageUrl.isNullOrBlank()) {
            runCatching {
                SingletonImageLoader.get(context).diskCache?.remove(heroImageUrl)
            }
        }
        deleted
    }

    override suspend fun clearAll() = withContext(Dispatchers.IO) {
        store.clearAll()
        backfillPrefs.edit().clear().apply()
        log.i { "cleared reader image cache and backfill state" }
    }

    /** Fast local disk lookup for WebView shouldInterceptRequest(). Safe to call on IO/WebView threads. */
    internal fun lookupSync(url: String): DiskImageLruStore.Entry? = store.lookup(url)

    /**
     * Fetches an image over OkHttp and stores it into the disk LRU cache (up to [MAX_IMAGE_BYTES]).
     * Safe to call from WebView's background shouldInterceptRequest thread or IO dispatcher.
     */
    internal fun fetchAndStoreSync(url: String, headers: Map<String, String> = emptyMap()): DiskImageLruStore.Entry? {
        if (!url.startsWith("http://", ignoreCase = true) && !url.startsWith("https://", ignoreCase = true)) {
            return null
        }
        val requestBuilder = Request.Builder()
            .url(url)
            .header("Accept", "image/avif,image/webp,image/apng,image/*,*/*;q=0.8")
        headers["User-Agent"]?.let { requestBuilder.header("User-Agent", it) }
        headers["Referer"]?.let { requestBuilder.header("Referer", it) }
        return try {
            httpClient.newCall(requestBuilder.build()).execute().use { response ->
                if (!response.isSuccessful) return null
                val contentType = response.header("Content-Type").orEmpty()
                if (contentType.isNotBlank() &&
                    !contentType.startsWith("image/", ignoreCase = true) &&
                    !contentType.startsWith("application/octet-stream", ignoreCase = true)
                ) {
                    return null
                }
                val contentLength = response.body.contentLength()
                if (contentLength > MAX_IMAGE_BYTES) return null
                val bytes = readBounded(response.body.byteStream(), MAX_IMAGE_BYTES) ?: return null
                val mime = if (contentType.startsWith("image/", ignoreCase = true)) {
                    contentType
                } else {
                    DiskImageLruStore.guessMimeFromUrl(url)
                }
                store.put(url, bytes, mime)
            }
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun warmCoilThumbnail(url: String) {
        runCatching {
            val loader = SingletonImageLoader.get(context)
            val request = ImageRequest.Builder(context)
                .data(url)
                .memoryCachePolicy(CachePolicy.DISABLED)
                .diskCachePolicy(CachePolicy.ENABLED)
                .networkCachePolicy(CachePolicy.ENABLED)
                .build()
            loader.execute(request)
        }
    }

    private fun readBounded(stream: java.io.InputStream, maxBytes: Long): ByteArray? {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0L
        while (true) {
            val read = stream.read(buf)
            if (read == -1) break
            total += read
            if (total > maxBytes) return null
            out.write(buf, 0, read)
        }
        return out.toByteArray()
    }

    private companion object {
        const val CACHE_DIR_NAME = "reader_images"
        const val BACKFILL_PREFS_NAME = "offline_cache_backfill"
        const val TIMEOUT_SECONDS = 10L
        const val MAX_IMAGE_BYTES = 5L * 1024L * 1024L // 5 MB
        const val MAX_BACKFILL_KEYS = 5_000
    }
}

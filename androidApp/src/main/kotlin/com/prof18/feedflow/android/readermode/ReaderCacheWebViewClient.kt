package com.prof18.feedflow.android.readermode

import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import co.touchlab.kermit.Logger
import com.multiplatform.webview.web.AccompanistWebViewClient
import com.prof18.feedflow.android.datause.AndroidOfflineAssetCache
import java.io.ByteArrayInputStream
import java.util.concurrent.atomic.AtomicBoolean

/**
 * fork (Phase 4n): intercepts WebView sub-resource requests so cached article images are served
 * from disk even offline or when mobile media blocking is active, uncached media is blocked on
 * mobile connections, and images fetched on Wi-Fi are stored into the LRU cache on the fly.
 */
internal class ReaderCacheWebViewClient(
    private val cache: AndroidOfflineAssetCache,
    private val localPage: Boolean,
    private val isMediaBlocked: () -> Boolean,
    private val isOffline: () -> Boolean,
) : AccompanistWebViewClient() {
    private val log = Logger.withTag("OfflineCache")
    private val loggedFirstHit = AtomicBoolean(false)
    private val loggedFirstBlock = AtomicBoolean(false)

    override fun shouldInterceptRequest(
        view: WebView?,
        request: WebResourceRequest?,
    ): WebResourceResponse? {
        val req = request ?: return null
        val url = req.url?.toString() ?: return super.shouldInterceptRequest(view, req)
        if (!url.startsWith("http://", ignoreCase = true) && !url.startsWith("https://", ignoreCase = true)) {
            return super.shouldInterceptRequest(view, req)
        }
        // On a live fallback website, let the main document load normally when online.
        if (!localPage && req.isForMainFrame) {
            return super.shouldInterceptRequest(view, req)
        }

        // 1. Always serve from local disk cache first (works offline and when mobile blocking is ON).
        cache.lookupSync(url)?.let { entry ->
            if (loggedFirstHit.compareAndSet(false, true)) {
                log.i { "webview served image from disk cache: $url" }
            }
            return runCatching {
                WebResourceResponse(entry.mimeType, null, entry.file.inputStream())
            }.getOrNull()
        }

        val blocked = isMediaBlocked()
        val offline = isOffline()
        val likelyImage = isLikelyImageRequest(req, url)

        // 2. Block uncached requests when mobile media block is active or device is offline.
        if (localPage && (blocked || offline)) {
            if (loggedFirstBlock.compareAndSet(false, true)) {
                log.i { "webview blocked uncached resource (blocked=$blocked offline=$offline): $url" }
            }
            return emptyBlockedResponse()
        }
        if (!localPage && likelyImage && (blocked || offline)) {
            return emptyBlockedResponse()
        }

        // 3. Online & allowed: cache images on the fly so subsequent offline views succeed.
        if (cache.isEnabled() && likelyImage) {
            cache.fetchAndStoreSync(url, req.requestHeaders.orEmpty())?.let { entry ->
                return runCatching {
                    WebResourceResponse(entry.mimeType, null, entry.file.inputStream())
                }.getOrNull()
            }
        }

        return super.shouldInterceptRequest(view, req)
    }

    private fun isLikelyImageRequest(request: WebResourceRequest, url: String): Boolean {
        val accept = request.requestHeaders?.entries
            ?.firstOrNull { it.key.equals("Accept", ignoreCase = true) }
            ?.value
            .orEmpty()
        if (accept.contains("image/", ignoreCase = true) && !accept.contains("text/html", ignoreCase = true)) {
            return true
        }
        val path = url.substringBefore('?').substringBefore('#').lowercase()
        return IMAGE_EXTENSIONS.any { path.endsWith(it) }
    }

    private fun emptyBlockedResponse(): WebResourceResponse = WebResourceResponse(
        "text/plain",
        "utf-8",
        204,
        "Blocked",
        emptyMap(),
        ByteArrayInputStream(ByteArray(0)),
    )

    private companion object {
        val IMAGE_EXTENSIONS = listOf(".jpg", ".jpeg", ".png", ".webp", ".gif", ".avif", ".svg", ".ico", ".bmp")
    }
}

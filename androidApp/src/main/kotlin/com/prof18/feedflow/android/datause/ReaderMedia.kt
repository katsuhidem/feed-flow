package com.prof18.feedflow.android.datause

import android.webkit.WebView
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import co.touchlab.kermit.Logger

/**
 * fork (Phase 4a / 4l): tracks whether reader articles may load images and video on mobile
 * connections. Kept per reader session as a set of allowed article keys so each mounted page
 * in the swipe pager respects the setting independently and keeps loaded images when swiping back.
 */
@Stable
class ReaderMediaBlockState(
    private val globalBlocked: Boolean,
    private val allowedKeys: Set<String>,
    private val onAllow: (String) -> Unit,
) {
    /** True while [articleKey] must not load images or video from the network. */
    fun isBlocked(articleKey: String?): Boolean =
        globalBlocked && articleKey != null && articleKey !in allowedKeys

    /** The user asks for the images of [articleKey]. */
    fun allow(articleKey: String) {
        Logger.withTag("DataUse").i { "reader media: load requested" }
        onAllow(articleKey)
    }
}

@Composable
internal fun rememberReaderMediaBlock(setup: DataUseSetup): ReaderMediaBlockState {
    val mediaBlocked by setup.mediaBlocked.collectAsStateWithLifecycle()
    var allowedKeys by rememberSaveable { mutableStateOf(emptyList<String>()) }
    return ReaderMediaBlockState(
        globalBlocked = mediaBlocked,
        allowedKeys = allowedKeys.toSet(),
        onAllow = { key ->
            if (key !in allowedKeys) allowedKeys = allowedKeys + key
        },
    )
}

/** The toolbar button shown while the article's images are held back. */
@Composable
internal fun LoadImagesButton(onClick: () -> Unit) {
    TextButton(onClick = onClick) { Text("画像を読み込む") }
}

/**
 * Applies the block to a reader WebView. Safe to call on every recomposition: it only acts on a change.
 *
 * @param localPage true for reader mode, whose page is handed to the WebView as text: everything
 *   it would fetch is an image, a video or an embed, so all network loads are blocked. False for
 *   the original website, which has to come from the network: only its images are blocked.
 */
internal fun WebView.applyMediaBlock(blocked: Boolean, localPage: Boolean) {
    val settings = settings
    val wasBlocked = settings.blockNetworkImage
    if (wasBlocked == blocked && (!localPage || settings.blockNetworkLoads == blocked)) return
    settings.blockNetworkImage = blocked
    if (localPage) settings.blockNetworkLoads = blocked
    Logger.withTag("DataUse").i { "reader media: blocked=$blocked local_page=$localPage" }
    // Images that were only held back start by themselves; what already failed is asked for again.
    if (wasBlocked && !blocked && localPage) evaluateJavascript(RELOAD_MEDIA_JS, null)
}

private const val RELOAD_MEDIA_JS = """
(function () {
  var images = document.querySelectorAll('img');
  for (var i = 0; i < images.length; i++) {
    var img = images[i];
    if (img.complete && img.naturalWidth > 0) continue;
    var srcset = img.getAttribute('srcset');
    var src = img.getAttribute('src');
    if (srcset) img.setAttribute('srcset', srcset);
    if (src) img.setAttribute('src', src);
  }
  var frames = document.querySelectorAll('iframe[src]');
  for (var k = 0; k < frames.length; k++) frames[k].setAttribute('src', frames[k].getAttribute('src'));
  var videos = document.querySelectorAll('video, audio');
  for (var v = 0; v < videos.length; v++) { try { videos[v].load(); } catch (e) {} }
})();
"""

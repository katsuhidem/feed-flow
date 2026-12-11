package com.prof18.feedflow.android.home

import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.prof18.feedflow.android.ui.style.Spacing
import com.prof18.feedflow.android.ui.utils.ConditionalAnimatedVisibility
import com.prof18.feedflow.core.model.BackgroundPrefetchStatus
import com.prof18.feedflow.core.model.FeedUpdateStatus
import com.prof18.feedflow.core.model.InProgressFeedUpdateStatus
import com.prof18.feedflow.core.model.StartedFeedUpdateStatus
import com.prof18.feedflow.core.model.SyncProgressStage

internal data class SyncPillContent(
    val primaryText: String,
    val secondaryText: String? = null,
    val progress: Float? = null,
)

/**
 * fork (Phase 4p): formats human-readable Japanese progress for the floating status pill
 * during foreground feed sync and background content/image prefetch.
 */
internal fun formatSyncPillContent(
    loadingState: FeedUpdateStatus,
    backgroundPrefetchStatus: BackgroundPrefetchStatus = BackgroundPrefetchStatus.Idle,
    isTailnetStarting: Boolean = false,
    isNewArticlesPillVisible: Boolean = false,
): SyncPillContent? {
    if (loadingState.isLoading()) {
        return when (loadingState) {
            StartedFeedUpdateStatus -> SyncPillContent(
                primaryText = if (isTailnetStarting) "Tailscale に接続中..." else "同期を開始しています...",
            )

            is InProgressFeedUpdateStatus -> formatInProgressSync(
                status = loadingState,
                isTailnetStarting = isTailnetStarting,
            )

            else -> null
        }
    }

    if (!isNewArticlesPillVisible && backgroundPrefetchStatus is BackgroundPrefetchStatus.Running) {
        val total = backgroundPrefetchStatus.totalCount
        val done = backgroundPrefetchStatus.completedCount
        val prefix = when (backgroundPrefetchStatus.stage) {
            SyncProgressStage.BACKFILLING_ASSETS -> "未読の画像をキャッシュ中"
            else -> if (backgroundPrefetchStatus.includesImages) {
                "残り記事・画像を先読み中"
            } else {
                "残り記事を先読み中"
            }
        }
        val primary = if (total > 0) "$prefix $done/$total" else "$prefix..."
        val secondary = buildDetailLine(
            assetDone = backgroundPrefetchStatus.currentAssetDone,
            assetTotal = backgroundPrefetchStatus.currentAssetTotal,
            imagesCount = backgroundPrefetchStatus.cachedImagesCount,
            itemsCount = 0,
            label = backgroundPrefetchStatus.currentItemLabel,
        )
        return SyncPillContent(
            primaryText = primary,
            secondaryText = secondary,
            progress = determinateFraction(
                done = done,
                total = total,
                subDone = backgroundPrefetchStatus.currentAssetDone,
                subTotal = backgroundPrefetchStatus.currentAssetTotal,
            ),
        )
    }

    return null
}

private fun formatInProgressSync(
    status: InProgressFeedUpdateStatus,
    isTailnetStarting: Boolean,
): SyncPillContent {
    if (isTailnetStarting &&
        (status.stage == SyncProgressStage.CONNECTING || status.stage == SyncProgressStage.FETCHING_SOURCES)
    ) {
        return SyncPillContent(primaryText = "Tailscale に接続中...")
    }

    val done = status.refreshedFeedCount
    val total = status.totalFeedCount
    val progress = determinateFraction(
        done = done,
        total = total,
        subDone = status.currentAssetDone,
        subTotal = status.currentAssetTotal,
    )

    return when (status.stage) {
        SyncProgressStage.CONNECTING -> SyncPillContent(
            primaryText = "Tailscale に接続中...",
        )

        SyncProgressStage.FETCHING_SOURCES -> SyncPillContent(
            primaryText = "フィード一覧を取得中...",
        )

        SyncProgressStage.FETCHING_FEEDS -> SyncPillContent(
            primaryText = if (total > 0) "フィードを取得中 $done/$total" else "フィードを取得中...",
            secondaryText = buildDetailLine(
                assetDone = 0,
                assetTotal = 0,
                imagesCount = 0,
                itemsCount = status.fetchedItemsCount,
                label = status.currentItemLabel,
            ),
            progress = progress,
        )

        SyncProgressStage.FETCHING_ARTICLES -> SyncPillContent(
            primaryText = when {
                total > 0 -> "記事を取得中 $done/$total"
                status.fetchedItemsCount > 0 -> "記事を取得中 (${status.fetchedItemsCount}件)"
                else -> "記事を取得中..."
            },
            progress = progress,
        )

        SyncProgressStage.FETCHING_STARRED -> SyncPillContent(
            primaryText = when {
                total > 0 -> "ブックマークを取得中 $done/$total"
                status.fetchedItemsCount > 0 -> "ブックマークを取得中 (${status.fetchedItemsCount}件)"
                else -> "ブックマークを取得中..."
            },
            progress = progress,
        )

        SyncProgressStage.SYNCING_STATUS -> SyncPillContent(
            primaryText = if (status.fetchedItemsCount > 0) {
                "既読・未読を同期中 (未読 ${status.fetchedItemsCount}件)"
            } else {
                "既読・未読を同期中..."
            },
        )

        SyncProgressStage.CHECKING_DUPLICATES -> SyncPillContent(
            primaryText = "重複記事を確認中...",
        )

        SyncProgressStage.PREFETCHING_CONTENT -> {
            val prefix = if (status.includesImages) "本文・画像を先読み中" else "本文を先読み中"
            SyncPillContent(
                primaryText = if (total > 0) "$prefix $done/$total" else "$prefix...",
                secondaryText = buildDetailLine(
                    assetDone = status.currentAssetDone,
                    assetTotal = status.currentAssetTotal,
                    imagesCount = status.cachedImagesCount,
                    itemsCount = 0,
                    label = status.currentItemLabel,
                ),
                progress = progress,
            )
        }

        SyncProgressStage.BACKFILLING_ASSETS -> SyncPillContent(
            primaryText = if (total > 0) "未読の画像をキャッシュ中 $done/$total" else "未読の画像をキャッシュ中...",
            secondaryText = buildDetailLine(
                assetDone = status.currentAssetDone,
                assetTotal = status.currentAssetTotal,
                imagesCount = status.cachedImagesCount,
                itemsCount = 0,
                label = status.currentItemLabel,
            ),
            progress = progress,
        )

        SyncProgressStage.CLEANING_UP -> SyncPillContent(
            primaryText = if (total > 0) "既読記事とキャッシュを掃除中 $done/$total" else "既読記事とキャッシュを掃除中...",
            progress = progress,
        )
    }
}

private fun determinateFraction(
    done: Int,
    total: Int,
    subDone: Int = 0,
    subTotal: Int = 0,
): Float? {
    if (total <= 0) return null
    val subFraction = if (subTotal > 0 && subDone > 0) {
        (subDone.toFloat() / subTotal.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    val combined = done.toFloat() + subFraction
    return if (combined > 0f) (combined / total.toFloat()).coerceIn(0f, 1f) else null
}

private fun buildDetailLine(
    assetDone: Int,
    assetTotal: Int,
    imagesCount: Int,
    itemsCount: Int,
    label: String?,
): String? {
    val parts = buildList {
        when {
            assetTotal > 0 -> add("画像 $assetDone/$assetTotal")
            imagesCount > 0 -> add("画像 ${imagesCount}枚取得")
        }
        if (itemsCount > 0) add("${itemsCount}件取得")
        label?.trim()?.takeIf { it.isNotEmpty() }?.let { add(it) }
    }
    return parts.takeIf { it.isNotEmpty() }?.joinToString(" ・ ")
}

@Composable
internal fun FeedRefreshPill(
    loadingState: FeedUpdateStatus,
    modifier: Modifier = Modifier,
    backgroundPrefetchStatus: BackgroundPrefetchStatus = BackgroundPrefetchStatus.Idle,
    isTailnetStarting: Boolean = false,
    isNewArticlesPillVisible: Boolean = false,
) {
    val liveContent = formatSyncPillContent(
        loadingState = loadingState,
        backgroundPrefetchStatus = backgroundPrefetchStatus,
        isTailnetStarting = isTailnetStarting,
        isNewArticlesPillVisible = isNewArticlesPillVisible,
    )
    // Keep the last visible content during exit animation so the pill never fades out blank.
    var shownContent by remember { mutableStateOf(liveContent) }
    if (liveContent != null) {
        shownContent = liveContent
    }

    ConditionalAnimatedVisibility(
        modifier = modifier,
        visible = liveContent != null,
        enter = fadeIn(animationSpec = tween(durationMillis = ANIMATION_DURATION)) +
            slideInVertically(
                animationSpec = tween(durationMillis = ANIMATION_DURATION, easing = FastOutSlowInEasing),
            ) { -it / 2 },
        exit = fadeOut(animationSpec = tween(durationMillis = ANIMATION_DURATION)) +
            slideOutVertically(
                animationSpec = tween(durationMillis = ANIMATION_DURATION, easing = FastOutSlowInEasing),
            ) { -it / 2 },
    ) {
        val content = shownContent ?: return@ConditionalAnimatedVisibility
        // The elevation shadow is drawn against the layer's rectangular bounds while the
        // enter/exit alpha is below 1, which shows up as a square behind the pill in light
        // theme (dark theme hides it, the shadow is invisible there). Only cast it once the
        // transition has settled.
        val isTransitionSettled = transition.currentState == transition.targetState &&
            transition.currentState == EnterExitState.Visible

        val targetProgress = content.progress
        val animatedProgress by animateFloatAsState(
            targetValue = targetProgress ?: 0f,
            animationSpec = tween(durationMillis = 200),
            label = "sync_pill_progress",
        )

        Surface(
            modifier = Modifier.widthIn(max = MAX_PILL_WIDTH),
            shape = PILL_SHAPE,
            color = homeFloatingToolbarContainerColor(),
            contentColor = MaterialTheme.colorScheme.onSurface,
            shadowElevation = if (isTransitionSettled) PILL_ELEVATION else 0.dp,
            border = homeFloatingToolbarBorder(),
        ) {
            Row(
                modifier = Modifier.padding(
                    start = Spacing.regular - Spacing.xsmall,
                    end = Spacing.regular,
                    top = Spacing.small,
                    bottom = Spacing.small,
                ),
                horizontalArrangement = Arrangement.spacedBy(Spacing.small),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (targetProgress != null) {
                    CircularProgressIndicator(
                        progress = { animatedProgress },
                        modifier = Modifier.size(INDICATOR_SIZE),
                        strokeWidth = INDICATOR_STROKE,
                    )
                } else {
                    CircularProgressIndicator(
                        modifier = Modifier.size(INDICATOR_SIZE),
                        strokeWidth = INDICATOR_STROKE,
                    )
                }

                Column(
                    modifier = Modifier.weight(1f, fill = false),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = content.primaryText,
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (content.secondaryText != null) {
                        Text(
                            text = content.secondaryText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

private val PILL_SHAPE = RoundedCornerShape(20.dp)
private val PILL_ELEVATION = 6.dp
private val INDICATOR_SIZE = 18.dp
private val INDICATOR_STROKE = 2.dp
private val MAX_PILL_WIDTH = 640.dp

private const val ANIMATION_DURATION = 350

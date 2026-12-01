package com.prof18.feedflow.android.readermode

import co.touchlab.kermit.Logger
import com.prof18.feedflow.android.translation.ArticleTranslationViewModel
import com.prof18.feedflow.android.datause.DataUseSetup
import com.prof18.feedflow.android.notion.canShareToNotion
import com.prof18.feedflow.android.notion.shareToNotion
import com.prof18.feedflow.android.datause.LoadImagesButton
import com.prof18.feedflow.android.datause.applyMediaBlock
import com.prof18.feedflow.android.datause.rememberReaderMediaBlock
import com.prof18.feedflow.android.translation.ArticleTranslationButton
import com.prof18.feedflow.android.translation.TranslationDebug
import android.webkit.CookieManager
import android.webkit.WebSettings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingToolbarDefaults.ScreenOffset
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onSizeChanged
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.multiplatform.webview.jsbridge.IJsMessageHandler
import com.multiplatform.webview.jsbridge.JsMessage
import com.multiplatform.webview.jsbridge.rememberWebViewJsBridge
import com.multiplatform.webview.web.LoadingState
import com.multiplatform.webview.web.PlatformWebViewParams
import com.multiplatform.webview.web.WebView
import com.multiplatform.webview.web.WebViewNavigator
import com.multiplatform.webview.web.rememberWebViewNavigator
import com.multiplatform.webview.web.rememberWebViewState
import com.multiplatform.webview.web.rememberWebViewStateWithHTMLData
import com.prof18.feedflow.android.AudioUrlOpener
import com.prof18.feedflow.android.BrowserManager
import com.prof18.feedflow.android.audio.AndroidAudioPlayer
import com.prof18.feedflow.android.audio.AudioEpisode
import com.prof18.feedflow.android.audio.AudioPlaybackState
import com.prof18.feedflow.android.audio.isPlayingItem
import com.prof18.feedflow.android.audio.readerAudioDockContent
import com.prof18.feedflow.android.feedverification.WebsiteVerificationExplanationDialog
import com.prof18.feedflow.android.openShareSheet
import com.prof18.feedflow.android.ui.readermode.ArticleReportDisclosure
import com.prof18.feedflow.android.ui.utils.LocalFeedFlowStrings
import com.prof18.feedflow.core.model.AudioEnclosure
import com.prof18.feedflow.core.model.FeedItemId
import com.prof18.feedflow.core.model.ReaderFontFamily
import com.prof18.feedflow.core.model.ReaderModeState
import com.prof18.feedflow.core.model.ThemeMode
import com.prof18.feedflow.shared.domain.ReaderAudioBanner
import com.prof18.feedflow.shared.domain.ReaderColors
import com.prof18.feedflow.shared.domain.getReaderModeStyledHtml
import com.prof18.feedflow.shared.domain.readerCodeBlockColors
import com.prof18.feedflow.shared.domain.readerFontFamilyJs
import com.prof18.feedflow.shared.domain.readerFontSizeJs
import com.prof18.feedflow.shared.domain.readerLineHeightJs
import com.prof18.feedflow.shared.domain.readerTitleFontSizeJs
import com.prof18.feedflow.shared.presentation.ReaderModeViewModel
import com.prof18.feedflow.shared.presentation.ReaderVerificationState
import com.prof18.feedflow.shared.utils.getArchiveISUrl
import com.prof18.feedflow.shared.utils.isValidUrl
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds

@Composable
internal fun ReaderModeScreen(
    readerModeState: ReaderModeState,
    fontSize: Int,
    themeMode: ThemeMode,
    onUpdateFontSize: (Int) -> Unit,
    lineHeight: Int,
    onUpdateLineHeight: (Int) -> Unit,
    titleFontSize: Int,
    onUpdateTitleFontSize: (Int) -> Unit,
    headlineFont: ReaderFontFamily,
    bodyFont: ReaderFontFamily,
    onUpdateHeadlineFont: (ReaderFontFamily) -> Unit,
    onUpdateBodyFont: (ReaderFontFamily) -> Unit,
    onBookmarkClick: (FeedItemId, Boolean) -> Unit,
    navigateBack: () -> Unit,
    canNavigatePrevious: Boolean,
    canNavigateNext: Boolean,
    onNavigateToPrevious: () -> Unit,
    onNavigateToNext: () -> Unit,
    onToggleContentSource: () -> Unit,
    verificationState: ReaderVerificationState = ReaderVerificationState(),
    verificationAvailable: Boolean = false,
    onVerifyWebsite: () -> Unit = {},
    isDetailFullscreen: Boolean = false,
    onToggleDetailFullscreen: (() -> Unit)? = null,
    onOpenAudioEpisode: ((AudioEpisode) -> Unit)? = null,
) {
    val readerModeViewModel = koinViewModel<ReaderModeViewModel>()
    // fork (Phase 3): translation state lives in its own view model
    val translationViewModel = koinViewModel<ArticleTranslationViewModel>()
    val translationUi by translationViewModel.ui.collectAsStateWithLifecycle()
    val articleReportState by readerModeViewModel.articleReportState.collectAsStateWithLifecycle()
    val browserManager = koinInject<BrowserManager>()
    val audioPlayer = koinInject<AndroidAudioPlayer>()
    val audioState by audioPlayer.state.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val strings = LocalFeedFlowStrings.current
    val audioUrlOpener = remember(context) { AudioUrlOpener(context::startActivity) }
    // fork (Phase 4d): the "save to Notion" button appears only with the Notion app installed
    val canShareToNotion = remember(context) { context.canShareToNotion() }
    val openAudioExternal: (String) -> Unit = { audioUrl ->
        audioPlayer.openExternal(context, audioUrlOpener, audioUrl, strings.audioOpenFailed)
    }
    val fallbackNavigator = rememberWebViewNavigator()
    val showingFallbackWebsite = readerModeState.showsFallbackWebsite(verificationState)
    // fork (Phase 4l): up to three real reader pages side by side while swiping
    val pagerWindow by readerModeViewModel.pagerWindowState.collectAsStateWithLifecycle()
    val articlePosition by readerModeViewModel.articlePositionState.collectAsStateWithLifecycle()
    val swipeState = remember { ReaderSwipeState() }
    val activity = LocalActivity.current
    DisposableEffect(readerModeViewModel, translationViewModel) {
        readerModeViewModel.beginReadingSession()
        onDispose {
            // Not when the activity is only being recreated (dark mode / fold): the session stays open.
            if (activity?.isChangingConfigurations != true) {
                readerModeViewModel.endReadingSession()
                translationViewModel.onReaderClosed()
            }
        }
    }
    val checkArticle by translationViewModel.debugCheckArticle.collectAsStateWithLifecycle()
    val currentArticleId = pagerWindow.current?.articleId
    val currentTranslationId = when {
        readerModeState !is ReaderModeState.Success || showingFallbackWebsite -> null
        checkArticle -> TranslationDebug.ARTICLE_ID
        else -> readerModeState.readerModeData.id.id
    }
    LaunchedEffect(translationViewModel, currentTranslationId) {
        translationViewModel.setCurrentArticle(currentTranslationId)
    }
    // fork (Phase 4a / 4l / 4n): images and video are held back per article on mobile connections
    val dataUse = koinInject<DataUseSetup>()
    val isOffline by dataUse.isOffline.collectAsStateWithLifecycle()
    val mediaBlock = rememberReaderMediaBlock(setup = dataUse)
    val currentMediaKey = when (readerModeState) {
        is ReaderModeState.Success -> readerModeState.readerModeData.id.id
        is ReaderModeState.ContentNotAvailable -> readerModeState.url.takeIf { showingFallbackWebsite }
        else -> null
    }
    var fullscreenImageUrl by rememberSaveable { mutableStateOf<String?>(null) }
    var toolbarExpanded by rememberSaveable { mutableStateOf(true) }
    LaunchedEffect(currentArticleId) {
        toolbarExpanded = true
    }
    val toolbarHeightPx = remember { MutableStateFlow(0) }
    var verificationDialogUrl by remember { mutableStateOf<String?>(null) }
    SideEffect(verificationState.verificationUrl, verificationAvailable) {
        verificationDialogUrl = verificationState.verificationUrl.takeIf { verificationAvailable }
    }

    Box(
        modifier = Modifier.fillMaxSize(),
    ) {
        Scaffold(
            topBar = {
                ReaderModeToolbar(
                    navigateBack = {
                        navigateReaderBack(
                            state = readerModeState,
                            // A pending verification replaces the fallback website, so Back leaves the reader.
                            canGoBack = fallbackNavigator.canGoBack && verificationState.verificationUrl == null,
                            navigateHistory = fallbackNavigator::navigateBack,
                            leaveReader = navigateBack,
                        )
                    },
                    articlePosition = articlePosition,
                    isDetailFullscreen = isDetailFullscreen,
                    onToggleDetailFullscreen = onToggleDetailFullscreen,
                    actions = {
                        if (mediaBlock.isBlocked(currentMediaKey)) {
                            LoadImagesButton { currentMediaKey?.let(mediaBlock::allow) }
                        }
                        if (readerModeState is ReaderModeState.Success && !showingFallbackWebsite) {
                            ArticleTranslationButton(translationUi, translationViewModel::onButtonClick)
                        }
                    },
                )
            },

        ) { scaffoldPadding ->
            val hasVerificationMessage = verificationState.hasMessage
            var verificationMessageHeightPx by remember { mutableIntStateOf(0) }
            val contentPadding = readerContentPadding(
                scaffoldPadding = scaffoldPadding,
                messageHeightPx = verificationMessageHeightPx,
                messageVisible = hasVerificationMessage,
            )
            Box(
                modifier = Modifier,
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(readerScrimHeight(audioState))
                        .zIndex(zIndex = 0.5f)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    MaterialTheme.colorScheme.surface.copy(alpha = 0.8f),
                                    MaterialTheme.colorScheme.surface,
                                ),
                            ),
                        ),
                )

                if (readerModeState !is ReaderModeState.Loading || audioState.episode != null) {
                    ReaderModeFloatingToolbar(
                        modifier = Modifier.align(Alignment.BottomCenter)
                            .offset(y = -ScreenOffset)
                            .zIndex(1f)
                            .padding(
                                start = 24.dp,
                                end = 24.dp,
                                bottom = contentPadding.calculateBottomPadding(),
                            )
                            .onSizeChanged { toolbarHeightPx.value = it.height },
                        expanded = toolbarExpanded || audioState.episode != null,
                        audioContent = readerAudioDockContent(
                            audioState,
                            audioPlayer,
                            openAudioExternal,
                            onOpenEpisode = onOpenAudioEpisode.takeIf {
                                readerModeState.getId != audioState.episode?.itemId
                            },
                        ),
                        readerModeState = readerModeState,
                        fontSize = fontSize,
                        openInBrowser = { url ->
                            if (isValidUrl(url)) {
                                browserManager.openUrlWithFavoriteBrowser(url, context, preferAppHandler = false)
                            }
                        },
                        onShareClick = { url, title ->
                            context.openShareSheet(
                                title = title,
                                url = url,
                            )
                        },
                        // fork (Phase 4d)
                        onShareToNotion = if (canShareToNotion) {
                            { url, title -> context.shareToNotion(title, url) }
                        } else {
                            null
                        },
                        onArchiveClick = { articleUrl ->
                            val archiveUrl = getArchiveISUrl(articleUrl)
                            if (isValidUrl(archiveUrl)) {
                                browserManager.openUrlWithFavoriteBrowser(archiveUrl, context)
                            }
                        },
                        onCommentsClick = { commentsUrl ->
                            if (isValidUrl(commentsUrl)) {
                                browserManager.openUrlWithFavoriteBrowser(commentsUrl, context)
                            }
                        },
                        onFontSizeChange = onUpdateFontSize,
                        lineHeight = lineHeight,
                        onLineHeightChange = onUpdateLineHeight,
                        titleFontSize = titleFontSize,
                        onTitleFontSizeChange = onUpdateTitleFontSize,
                        headlineFont = headlineFont,
                        bodyFont = bodyFont,
                        onFontFamiliesChange = { headline, body ->
                            onUpdateHeadlineFont(headline)
                            onUpdateBodyFont(body)
                        },
                        onBookmarkClick = onBookmarkClick,
                        onToggleContentSource = onToggleContentSource,
                        onListenClick = {
                            playReaderSpeech(readerModeState, audioPlayer, strings.audioEpisodeUntitled)
                        },
                        isPreparingSpeech = audioPlayer.isPreparingSpeechFor(readerModeState, audioState),
                        isSpeechPlaying = audioPlayer.isSpeechPlayingFor(readerModeState, audioState),
                        canNavigatePrevious = canNavigatePrevious,
                        canNavigateNext = canNavigateNext,
                        onNavigateToPrevious = onNavigateToPrevious,
                        onNavigateToNext = onNavigateToNext,
                        articleReportState = articleReportState,
                        onReportArticle = { readerModeViewModel.requestArticleReport() },
                    )
                }

                // fork (Phase 4l): up to three real reader views side by side while swiping
                ReaderSwipePager(
                    window = pagerWindow,
                    enabled = !showingFallbackWebsite,
                    waitForPageVerdict = readerModeState is ReaderModeState.Success,
                    swipeState = swipeState,
                    onNavigate = { next -> if (next) onNavigateToNext() else onNavigateToPrevious() },
                    emptyContent = { ReaderLoadingPage(contentPadding) },
                ) { slot ->
                    when (val slotState = slot.state) {
                        is ReaderModeState.ContentNotAvailable -> {
                            if (slot.isCurrent) {
                                ReaderFallbackContent(
                                    articleId = slotState.id,
                                    url = slotState.url,
                                    showingFallbackWebsite = showingFallbackWebsite,
                                    mediaBlocked = mediaBlock.isBlocked(slotState.url.takeIf { showingFallbackWebsite }),
                                    isOffline = isOffline,
                                    dataUse = dataUse,
                                    loadCachedRawHtml = readerModeViewModel::loadCachedRawWebHtml,
                                    hasAudioPlayer = audioState.episode != null,
                                    toolbarHeightPx = toolbarHeightPx,
                                    contentPadding = contentPadding,
                                    navigator = fallbackNavigator,
                                    openInBrowser = { url ->
                                        browserManager.openUrlWithFavoriteBrowser(url, context, preferAppHandler = false)
                                    },
                                    openDownload = { url -> browserManager.openUrlWithFavoriteBrowser(url, context) },
                                )
                            } else {
                                // Defer external website WebView until this page becomes current.
                                ReaderLoadingPage(contentPadding)
                            }
                        }

                        ReaderModeState.Loading -> {
                            ReaderLoadingPage(contentPadding)
                        }

                        is ReaderModeState.Success -> {
                            ReaderMode(
                                isCurrent = slot.isCurrent,
                                fontSize = fontSize,
                                lineHeight = lineHeight,
                                titleFontSize = titleFontSize,
                                headlineFont = headlineFont,
                                bodyFont = bodyFont,
                                readerModeState = slotState,
                                translation = translationViewModel,
                                mediaBlocked = mediaBlock.isBlocked(slot.articleId),
                                isOffline = isOffline,
                                dataUse = dataUse,
                                onSwipeTouch = { blocked ->
                                    if (slot.isCurrent) swipeState.onPageTouch(blocked)
                                },
                                openInBrowser = { url ->
                                    if (isValidUrl(url)) {
                                        browserManager.openUrlWithFavoriteBrowser(url, context)
                                    }
                                },
                                onImageClick = { imageUrl ->
                                    if (imageUrl.isNotBlank()) {
                                        // fork (Phase 4a): an image opened by hand loads on any connection
                                        dataUse.allowImage(imageUrl)
                                        fullscreenImageUrl = imageUrl
                                    }
                                },
                                onOpenAudio = openAudioExternal,
                                isAudioPlaying = audioState.isPlayingItem(slotState.readerModeData.id.id),
                                toolbarHeightPx = toolbarHeightPx,
                                onPlayAudio = {
                                    audioPlayer.playReaderEpisode(
                                        slotState.readerModeData,
                                        strings.audioEpisodeUntitled,
                                    )
                                },
                                contentPadding = contentPadding,
                                themeMode = themeMode,
                                onExpandToolbar = { if (slot.isCurrent) toolbarExpanded = true },
                                onCollapseToolbar = { if (slot.isCurrent) toolbarExpanded = false },
                                modifier = Modifier.testTag(
                                    ReaderModeE2eIds.article(slotState.readerModeData.id.id),
                                ),
                            )
                        }
                    }
                }
                if (hasVerificationMessage) {
                    ReaderVerificationMessage(
                        verificationFailed = !verificationState.saveFailed,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = scaffoldPadding.calculateTopPadding())
                            .onSizeChanged { verificationMessageHeightPx = it.height },
                    )
                }
            }

            val measuredToolbarHeightPx by toolbarHeightPx.collectAsStateWithLifecycle()
            ArticleReportDisclosure(
                state = articleReportState,
                onConfirm = { readerModeViewModel.confirmArticleReport() },
                onCancel = { readerModeViewModel.cancelArticleReport() },
                onDismissMessage = { readerModeViewModel.dismissArticleReportMessage() },
                messageBottomPadding = (measuredToolbarHeightPx / LocalDensity.current.density).dp +
                    contentPadding.calculateBottomPadding() + ScreenOffset,
            )
        }

        ReaderVerificationExplanation(
            url = verificationDialogUrl,
            onDismiss = { verificationDialogUrl = null },
            onConfirm = {
                verificationDialogUrl = null
                onVerifyWebsite()
            },
        )
        fullscreenImageUrl?.let { imageUrl ->
            FullScreenImageOverlay(
                imageUrl = imageUrl,
                onDismiss = { fullscreenImageUrl = null },
            )
        }
    }
}

/** Keeps every scaffold inset and adds the height of the verification or save message above the content. */
@Composable
@ReadOnlyComposable
private fun readerContentPadding(
    scaffoldPadding: PaddingValues,
    messageHeightPx: Int,
    messageVisible: Boolean,
): PaddingValues {
    val layoutDirection = LocalLayoutDirection.current
    val messageHeight = if (messageVisible) with(LocalDensity.current) { messageHeightPx.toDp() } else 0.dp
    return PaddingValues(
        start = scaffoldPadding.calculateStartPadding(layoutDirection),
        end = scaffoldPadding.calculateEndPadding(layoutDirection),
        top = scaffoldPadding.calculateTopPadding() + messageHeight,
        bottom = scaffoldPadding.calculateBottomPadding(),
    )
}

private fun playReaderSpeech(
    state: ReaderModeState,
    player: AndroidAudioPlayer,
    untitledTitle: String,
) {
    val article = (state as? ReaderModeState.Success)?.readerModeData ?: return
    player.playReaderSpeech(article, untitledTitle)
}

private fun AndroidAudioPlayer.isSpeechFor(state: ReaderModeState): Boolean =
    (state as? ReaderModeState.Success)?.readerModeData?.let(::isSpeechFor) == true

private fun AndroidAudioPlayer.isPreparingSpeechFor(state: ReaderModeState, playback: AudioPlaybackState): Boolean =
    playback.isPreparingSpeech && isSpeechFor(state)

private fun AndroidAudioPlayer.isSpeechPlayingFor(state: ReaderModeState, playback: AudioPlaybackState): Boolean =
    playback.isPlaying && isSpeechFor(state)

@Composable
private fun ReaderVerificationExplanation(url: String?, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    url?.let {
        WebsiteVerificationExplanationDialog(
            websiteUrl = it,
            onDismiss = onDismiss,
            onConfirm = onConfirm,
            readerOptionsHint = LocalFeedFlowStrings.current.readerVerificationContentOptions,
        )
    }
}

private fun ReaderModeState.showsFallbackWebsite(verificationState: ReaderVerificationState): Boolean =
    this is ReaderModeState.ContentNotAvailable && url.isNotBlank() && verificationState.verificationUrl == null

@Composable
private fun ReaderContentUnavailable(modifier: Modifier = Modifier) {
    val strings = LocalFeedFlowStrings.current
    Column(
        modifier = modifier.padding(horizontal = 24.dp),
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = strings.readerModeNoContentTitle,
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
        )
        Text(
            text = strings.readerModeNoContentMessage,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

@Composable
private fun ReaderFallbackContent(
    articleId: String,
    url: String,
    showingFallbackWebsite: Boolean,
    mediaBlocked: Boolean,
    isOffline: Boolean,
    dataUse: DataUseSetup,
    loadCachedRawHtml: suspend (String) -> String?,
    hasAudioPlayer: Boolean,
    toolbarHeightPx: StateFlow<Int>,
    contentPadding: PaddingValues,
    navigator: WebViewNavigator,
    openInBrowser: (String) -> Unit,
    openDownload: (String) -> Unit,
) {
    // The fallback WebView can't render files such as PDFs; it reports them as downloads instead.
    var externallyOpenedUrl by remember(url) { mutableStateOf<String?>(null) }
    val openedUrl = externallyOpenedUrl
    when {
        !showingFallbackWebsite -> ReaderContentUnavailable(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding),
        )
        openedUrl != null -> ReaderOpenedExternally(
            onOpenInBrowser = { openInBrowser(openedUrl) },
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding),
        )
        else -> FallbackWebView(
            articleId = articleId,
            url = url,
            mediaBlocked = mediaBlocked,
            isOffline = isOffline,
            dataUse = dataUse,
            loadCachedRawHtml = loadCachedRawHtml,
            hasAudioPlayer = hasAudioPlayer,
            toolbarHeightPx = toolbarHeightPx,
            contentPadding = contentPadding,
            navigator = navigator,
            onDownloadRequested = { downloadUrl ->
                externallyOpenedUrl = downloadUrl
                openDownload(downloadUrl)
            },
        )
    }
}

@Composable
private fun ReaderOpenedExternally(
    onOpenInBrowser: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalFeedFlowStrings.current
    Column(
        modifier = modifier.padding(horizontal = 24.dp),
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = strings.readerModeOpenedExternallyTitle,
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
        )
        Text(
            text = strings.readerModeOpenedExternallyMessage,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp),
        )
        FilledTonalButton(
            onClick = onOpenInBrowser,
            modifier = Modifier.padding(top = 16.dp),
        ) {
            Text(text = strings.readerModeOpenAgainInBrowser)
        }
    }
}

@Composable
private fun FallbackWebView(
    articleId: String,
    url: String,
    mediaBlocked: Boolean,
    isOffline: Boolean,
    dataUse: DataUseSetup,
    loadCachedRawHtml: suspend (String) -> String?,
    hasAudioPlayer: Boolean,
    toolbarHeightPx: StateFlow<Int>,
    contentPadding: PaddingValues,
    navigator: WebViewNavigator,
    onDownloadRequested: (String) -> Unit,
) {
    val cachedRawHtml by produceState<String?>(null, articleId) {
        value = loadCachedRawHtml(articleId)
    }
    val useCachedRaw = isOffline && !cachedRawHtml.isNullOrBlank()
    val state = if (useCachedRaw) {
        rememberWebViewStateWithHTMLData(data = cachedRawHtml.orEmpty(), baseUrl = url)
    } else {
        rememberWebViewState(url)
    }
    LaunchedEffect(useCachedRaw, articleId) {
        if (useCachedRaw) {
            Logger.withTag("OfflineCache").i { "fallback serving cached raw HTML for $articleId" }
        }
    }
    val latestOnDownloadRequested by rememberUpdatedState(onDownloadRequested)
    val measuredToolbarHeightPx by toolbarHeightPx.collectAsStateWithLifecycle()
    val density = LocalDensity.current
    val dockInset = if (hasAudioPlayer) {
        with(density) { measuredToolbarHeightPx.toDp() } + ScreenOffset + READER_DOCK_BOTTOM_GAP
    } else {
        0.dp
    }
    var showPageLoader by remember { mutableStateOf(true) }
    var nativeWebView by remember { mutableStateOf<android.webkit.WebView?>(null) }
    val latestMediaBlocked by rememberUpdatedState(mediaBlocked)
    val latestIsOffline by rememberUpdatedState(isOffline)
    val cacheClient = remember(dataUse, useCachedRaw) {
        ReaderCacheWebViewClient(
            cache = dataUse.offlineAssetCache,
            localPage = useCachedRaw,
            isMediaBlocked = { latestMediaBlocked },
            isOffline = { latestIsOffline },
        )
    }
    SideEffect {
        nativeWebView?.apply {
            applyMediaBlock(mediaBlocked, localPage = useCachedRaw)
            settings.cacheMode = if (isOffline) WebSettings.LOAD_CACHE_ELSE_NETWORK else WebSettings.LOAD_DEFAULT
        }
    }

    SideEffect(url, useCachedRaw) {
        showPageLoader = true
    }
    SideEffect(state.loadingState) {
        showPageLoader = state.loadingState !is LoadingState.Finished
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(contentPadding),
    ) {
        WebView(
            modifier = Modifier.fillMaxSize().padding(bottom = dockInset),
            state = state,
            navigator = navigator,
            platformWebViewParams = PlatformWebViewParams(
                client = cacheClient,
                chromeClient = rememberFullscreenVideoChromeClient(),
            ),
            onCreated = { webView ->
                webView.applyMediaBlock(latestMediaBlocked, localPage = useCachedRaw)
                webView.settings.cacheMode =
                    if (latestIsOffline) WebSettings.LOAD_CACHE_ELSE_NETWORK else WebSettings.LOAD_DEFAULT
                nativeWebView = webView
                webView.setDownloadListener { downloadUrl, _, _, _, _ ->
                    latestOnDownloadRequested(downloadUrl)
                }
            },
        )

        if (showPageLoader) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surface),
            ) {
                CircularProgressIndicator()
            }
        }
    }
}

@Composable
private fun ReaderLoadingPage(contentPadding: PaddingValues) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(contentPadding),
    ) {
        CircularProgressIndicator()
    }
}

@Composable
private fun ReaderMode(
    isCurrent: Boolean,
    readerModeState: ReaderModeState.Success,
    themeMode: ThemeMode,
    fontSize: Int,
    lineHeight: Int,
    titleFontSize: Int,
    headlineFont: ReaderFontFamily,
    bodyFont: ReaderFontFamily,
    openInBrowser: (String) -> Unit,
    onImageClick: (String) -> Unit,
    onOpenAudio: (String) -> Unit,
    onPlayAudio: () -> Unit,
    isAudioPlaying: Boolean,
    toolbarHeightPx: StateFlow<Int>,
    contentPadding: PaddingValues,
    onExpandToolbar: () -> Unit,
    onCollapseToolbar: () -> Unit,
    modifier: Modifier = Modifier,
    // fork (Phase 3 / 4l)
    translation: ArticleTranslationViewModel? = null,
    // fork (Phase 4a / 4l / 4n)
    mediaBlocked: Boolean = false,
    isOffline: Boolean = false,
    dataUse: DataUseSetup? = null,
    // fork (Phase 4i / 4l): whether a sideways drag from the touched place belongs to the page
    onSwipeTouch: (blocked: Boolean) -> Unit = {},
) {
    val navigator = rememberWebViewNavigator()
    val backgroundColorArgb = MaterialTheme.colorScheme.background.toArgb()
    val bodyColor = MaterialTheme.colorScheme.onSurface.toArgb().toHexString().substring(2)
    val linkColor = MaterialTheme.colorScheme.primary.toArgb().toHexString().substring(2)

    val systemDarkTheme = isSystemInDarkTheme()
    val isDarkMode by remember {
        derivedStateOf {
            when (themeMode) {
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
                ThemeMode.SYSTEM -> systemDarkTheme
                ThemeMode.OLED -> true
            }
        }
    }
    val codeBlockColors = readerCodeBlockColors(isDarkMode)

    val colors = ReaderColors(
        textColor = "#$bodyColor",
        linkColor = "#$linkColor",
        backgroundColor = codeBlockColors.backgroundColor,
        borderColor = codeBlockColors.borderColor,
    )

    val latestOpenInBrowser by rememberUpdatedState(openInBrowser)
    val latestOpenAudio by rememberUpdatedState(onOpenAudio)
    val latestPlayAudio by rememberUpdatedState(onPlayAudio)
    val latestAudioUrl by rememberUpdatedState(readerModeState.readerModeData.audioUrl)
    val latestOpenImage by rememberUpdatedState(onImageClick)
    val latestSwipeTouch by rememberUpdatedState(onSwipeTouch)
    val latestExpand by rememberUpdatedState(onExpandToolbar)
    val latestCollapse by rememberUpdatedState(onCollapseToolbar)
    val latestIsCurrent by rememberUpdatedState(isCurrent)

    @Suppress("MagicNumber")
    val spacerHeightDp = (contentPadding.calculateTopPadding().value - 40f).toInt().coerceAtLeast(0)

    val strings = LocalFeedFlowStrings.current
    val readerModeData = readerModeState.readerModeData
    // The HTML embeds the chosen fonts and is several MB, so build it only when its inputs change.
    // The text settings and bookmark flag are deliberately not keys: typography changes restyle
    // the page through JavaScript without a reload, and toggling bookmark does not affect HTML.
    // fork (Phase 3): a debug build can show a built-in check article instead (see TranslationDebug).
    val checkArticle = isCurrent && translation?.debugCheckArticle?.collectAsStateWithLifecycle()?.value == true
    val shownTitle = if (checkArticle) TranslationDebug.TITLE else readerModeData.title
    val shownArticleId = if (checkArticle) TranslationDebug.ARTICLE_ID else readerModeData.id.id
    val latestShownArticleId by rememberUpdatedState(shownArticleId)
    val content = remember(
        readerModeData.id,
        readerModeData.title,
        readerModeData.content,
        readerModeData.imageUrl,
        readerModeData.siteName,
        readerModeData.languageTag,
        readerModeData.pubDateString,
        readerModeData.audioUrl,
        readerModeData.audioImageUrl,
        colors,
        spacerHeightDp,
        strings,
        checkArticle,
    ) {
        getReaderModeStyledHtml(
            colors = colors,
            content = if (checkArticle) TranslationDebug.ARTICLE_HTML else readerModeData.content,
            fontSize = fontSize,
            lineHeight = lineHeight,
            bodyFont = bodyFont,
            headlineFont = headlineFont,
            titleFontSize = titleFontSize,
            title = shownTitle,
            imageUrl = readerModeData.imageUrl,
            leadingContent = "<div id=\"__feedflow_top_spacer\" style=\"height: ${spacerHeightDp}px;\"></div>",
            siteName = readerModeData.siteName,
            languageTag = readerModeData.languageTag,
            pubDateString = readerModeData.pubDateString,
            audioBanner = AudioEnclosure.validatedUrl(readerModeData.audioUrl)?.let {
                ReaderAudioBanner(
                    title = readerModeData.title,
                    audioLabel = strings.audioEpisodeLabel,
                    openAudioLabel = strings.audioOpenExternal,
                    enablePlayback = true,
                    subtitle = readerModeData.siteName,
                    imageUrl = readerModeData.audioImageUrl,
                    playAudioLabel = strings.audioPlay,
                    pauseAudioLabel = strings.audioPause,
                    untitledAudioLabel = strings.audioEpisodeUntitled,
                )
            },
        )
    }

    val jsBridge = rememberWebViewJsBridge()
    val bridgeScope = rememberCoroutineScope()
    SideEffect(jsBridge) {
        jsBridge.register(
            object : IJsMessageHandler {
                override fun handle(
                    message: JsMessage,
                    navigator: WebViewNavigator?,
                    callback: (String) -> Unit,
                ) {
                    bridgeScope.launch(Dispatchers.Main.immediate) {
                        if (message.params == AudioEnclosure.PLAY_ACTION_URL) {
                            latestPlayAudio()
                        } else if (message.params == AudioEnclosure.ACTION_URL) {
                            AudioEnclosure.validatedUrl(latestAudioUrl)?.let(latestOpenAudio)
                        } else if (message.params.isNotBlank()) {
                            latestOpenInBrowser(message.params)
                        }
                    }
                }

                override fun methodName(): String = "urlInterceptor"
            },
        )
        jsBridge.register(
            object : IJsMessageHandler {
                override fun handle(
                    message: JsMessage,
                    navigator: WebViewNavigator?,
                    callback: (String) -> Unit,
                ) {
                    bridgeScope.launch(Dispatchers.Main.immediate) {
                        val imageUrl = message.params
                        if (imageUrl.isNotBlank() && isValidImageUrl(imageUrl)) {
                            latestOpenImage(imageUrl)
                        }
                    }
                }

                override fun methodName(): String = "imageInterceptor"
            },
        )
        // fork (Phase 3 / 4l): each mounted page reports its translation blocks under its own id
        jsBridge.register(
            object : IJsMessageHandler {
                override fun handle(
                    message: JsMessage,
                    navigator: WebViewNavigator?,
                    callback: (String) -> Unit,
                ) {
                    bridgeScope.launch(Dispatchers.Main.immediate) {
                        translation?.onBlocks(latestShownArticleId, message.params)
                    }
                }

                override fun methodName(): String = "translationBlocks"
            },
        )
        jsBridge.register(
            object : IJsMessageHandler {
                override fun handle(
                    message: JsMessage,
                    navigator: WebViewNavigator?,
                    callback: (String) -> Unit,
                ) {
                    bridgeScope.launch(Dispatchers.Main.immediate) {
                        translation?.onPageReady(latestShownArticleId, pageToken = message.params)
                    }
                }

                override fun methodName(): String = "translationPage"
            },
        )
        // fork (Phase 4i / 4l): at every touch, the page says whether a sideways drag there is its own
        jsBridge.register(
            object : IJsMessageHandler {
                override fun handle(
                    message: JsMessage,
                    navigator: WebViewNavigator?,
                    callback: (String) -> Unit,
                ) {
                    latestSwipeTouch(message.params == "blocked")
                }

                override fun methodName(): String = "swipeTouch"
            },
        )
    }

    // fork (Phase 4a / 4n): serve cached images from disk even offline or on mobile; block uncached media when blocked.
    var nativeWebView by remember { mutableStateOf<android.webkit.WebView?>(null) }
    val latestMediaBlocked by rememberUpdatedState(mediaBlocked)
    val latestIsOffline by rememberUpdatedState(isOffline)
    val cacheClient = remember(dataUse) {
        dataUse?.let { setup ->
            ReaderCacheWebViewClient(
                cache = setup.offlineAssetCache,
                localPage = true,
                isMediaBlocked = { latestMediaBlocked },
                isOffline = { latestIsOffline },
            )
        }
    }
    SideEffect {
        nativeWebView?.apply {
            applyMediaBlock(mediaBlocked, localPage = true)
            setBackgroundColor(backgroundColorArgb)
            isFocusable = isCurrent
            isFocusableInTouchMode = isCurrent
        }
    }

    val state = rememberWebViewStateWithHTMLData(
        data = content,
        baseUrl = readerModeState.readerModeData.baseUrl,
    )

    // fork (Phase 3 / 4l): register this mounted page so cached body & title translations apply
    // even while offscreen, and active commands route directly to this page's WebView.
    val pageCommands = remember(translation, shownArticleId) {
        translation?.registerPage(
            articleId = shownArticleId,
            title = shownTitle,
            languageTag = if (checkArticle) null else readerModeData.languageTag,
        )
    }
    DisposableEffect(translation, shownArticleId) {
        onDispose { translation?.unregisterPage(shownArticleId) }
    }
    val pageLoaded = state.loadingState is LoadingState.Finished
    LaunchedEffect(translation, pageLoaded, shownArticleId) {
        // The page answers through the "translationPage" handler with a token for the loaded document.
        if (pageLoaded && translation != null) {
            navigator.evaluateJavaScript("window.feedflowTranslation && window.feedflowTranslation.ping();")
        }
    }
    // fork (Phase 4l): live typography updates apply to every mounted page (prev, current, next).
    var appliedFontSize by remember(content) { mutableIntStateOf(fontSize) }
    LaunchedEffect(pageLoaded, fontSize) {
        if (pageLoaded && fontSize != appliedFontSize) {
            navigator.evaluateJavaScript(readerFontSizeJs(fontSize))
            appliedFontSize = fontSize
        }
    }
    var appliedLineHeight by remember(content) { mutableIntStateOf(lineHeight) }
    LaunchedEffect(pageLoaded, lineHeight) {
        if (pageLoaded && lineHeight != appliedLineHeight) {
            navigator.evaluateJavaScript(readerLineHeightJs(lineHeight))
            appliedLineHeight = lineHeight
        }
    }
    var appliedTitleFontSize by remember(content) { mutableIntStateOf(titleFontSize) }
    LaunchedEffect(pageLoaded, titleFontSize) {
        if (pageLoaded && titleFontSize != appliedTitleFontSize) {
            navigator.evaluateJavaScript(readerTitleFontSizeJs(titleFontSize))
            appliedTitleFontSize = titleFontSize
        }
    }
    var appliedBodyFont by remember(content) { mutableStateOf(bodyFont) }
    var appliedHeadlineFont by remember(content) { mutableStateOf(headlineFont) }
    LaunchedEffect(pageLoaded, bodyFont, headlineFont) {
        if (pageLoaded && (bodyFont != appliedBodyFont || headlineFont != appliedHeadlineFont)) {
            val script = withContext(Dispatchers.Default) {
                readerFontFamilyJs(bodyFont = bodyFont, headlineFont = headlineFont)
            }
            navigator.evaluateJavaScript(script)
            appliedBodyFont = bodyFont
            appliedHeadlineFont = headlineFont
        }
    }
    // fork (Phase 4i): whether the page found the phone's own font (CSS local()).
    LaunchedEffect(isCurrent, pageLoaded, shownArticleId, bodyFont, headlineFont) {
        val deviceFont = listOf(headlineFont, bodyFont).firstOrNull { it.isDeviceFont }
        if (isCurrent && pageLoaded && deviceFont != null) {
            delay(DEVICE_FONT_CHECK_DELAY_MS)
            navigator.evaluateJavaScript(
                "document.fonts.check('800 16px \"${deviceFont.cssFamilyName}\"', '\u3042')",
            ) { loaded -> Logger.d { "ReaderFont: page device font loaded=$loaded" } }
        }
    }
    LaunchedEffect(pageCommands) {
        pageCommands?.collect { script -> navigator.evaluateJavaScript(script) }
    }

    SideEffect(isAudioPlaying, state.loadingState) {
        if (state.loadingState is LoadingState.Finished) {
            navigator.evaluateJavaScript("window.feedflowUpdateAudioState?.($isAudioPlaying);")
        }
    }

    val density = LocalDensity.current
    val bottomSafeArea = contentPadding.calculateBottomPadding()
    LaunchedEffect(toolbarHeightPx, density, bottomSafeArea, state.loadingState) {
        if (state.loadingState is LoadingState.Finished) {
            toolbarHeightPx
                .map { height -> readerBottomInsetCssPx(height, density, bottomSafeArea) }
                .distinctUntilChanged()
                .collect { inset ->
                    navigator.evaluateJavaScript("document.body.style.paddingBottom = '${inset}px';")
                }
        }
    }
    val thresholdPx = with(density) { 6.dp.toPx() }

    var scrollY by remember { mutableIntStateOf(0) }
    var scrollRange by remember { mutableIntStateOf(0) }
    var scrollExtent by remember { mutableIntStateOf(0) }
    var scrollEventCount by remember { mutableIntStateOf(0) }

    val layoutDir = LocalLayoutDirection.current
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        WebView(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = contentPadding.calculateLeftPadding(layoutDir))
                .padding(end = contentPadding.calculateRightPadding(layoutDir)),
            state = state,
            navigator = navigator,
            webViewJsBridge = jsBridge,
            // Replacing reader HTML must not turn Back into browser-history navigation.
            captureBackPresses = false,
            platformWebViewParams = PlatformWebViewParams(
                client = cacheClient,
                chromeClient = rememberFullscreenVideoChromeClient(),
            ),
            onCreated = { webView ->
                // fork (Phase 4a): set before the article is handed to the WebView
                webView.applyMediaBlock(latestMediaBlocked, localPage = true)
                webView.setBackgroundColor(backgroundColorArgb)
                webView.isFocusable = latestIsCurrent
                webView.isFocusableInTouchMode = latestIsCurrent
                nativeWebView = webView
                CookieManager.getInstance().setAcceptCookie(true)
                CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true)
                webView.isVerticalScrollBarEnabled = false
                webView.setOnScrollChangeListener { _, _, newScrollY, _, oldScrollY ->
                    if (latestIsCurrent) {
                        val delta = newScrollY - oldScrollY
                        when {
                            delta.toFloat() > thresholdPx -> latestCollapse()
                            delta.toFloat() < -thresholdPx -> latestExpand()
                        }
                        if (!webView.canScrollVertically(1)) {
                            latestExpand()
                        }
                    }
                    scrollY = newScrollY
                    @Suppress("DEPRECATION")
                    val contentHeightPx = (webView.contentHeight * webView.scale).toInt()
                    val viewportHeightPx = webView.height
                    scrollRange = contentHeightPx
                    scrollExtent = viewportHeightPx
                    scrollEventCount++
                }
            },
        )

        if (isCurrent && scrollRange > scrollExtent) {
            ScrollbarOverlay(
                scrollY = scrollY,
                scrollRange = scrollRange,
                scrollExtent = scrollExtent,
                scrollEventCount = scrollEventCount,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .fillMaxHeight()
                    .width(8.dp)
                    .padding(end = 2.dp),
            )
        }
    }
}

@Suppress("MagicNumber")
@Composable
private fun ScrollbarOverlay(
    scrollY: Int,
    scrollRange: Int,
    scrollExtent: Int,
    scrollEventCount: Int,
    modifier: Modifier = Modifier,
) {
    val thumbAlpha = remember { Animatable(0f) }
    LaunchedEffect(scrollEventCount) {
        if (scrollEventCount == 0) return@LaunchedEffect
        thumbAlpha.snapTo(1f)
        delay(1500.milliseconds)
        thumbAlpha.animateTo(0f, tween(durationMillis = 300))
    }

    BoxWithConstraints(modifier = modifier) {
        val containerHeightPx = with(LocalDensity.current) { maxHeight.toPx() }
        val scrollableRange = (scrollRange - scrollExtent).toFloat().coerceAtLeast(1f)
        val thumbHeightPx = (scrollExtent.toFloat() / scrollRange.toFloat()) * containerHeightPx
        val thumbMaxOffset = containerHeightPx - thumbHeightPx
        val thumbOffsetPx = (scrollY.toFloat() / scrollableRange) * thumbMaxOffset

        val thumbHeightDp = with(LocalDensity.current) { thumbHeightPx.toDp() }
        val thumbOffsetDp = with(LocalDensity.current) { thumbOffsetPx.toDp() }

        Box(
            modifier = Modifier
                .offset(y = thumbOffsetDp)
                .fillMaxWidth()
                .height(thumbHeightDp)
                .clip(RoundedCornerShape(3.dp))
                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f * thumbAlpha.value)),
        )
    }
}

private fun isValidImageUrl(url: String): Boolean {
    val isHttpUrl = url.startsWith("http://") || url.startsWith("https://")
    val isLocalhost = url.contains("localhost", ignoreCase = true) ||
        url.contains("127.0.0.1") ||
        url.contains("0.0.0.0") ||
        url.contains("::1")
    return isHttpUrl && !isLocalhost
}

private fun readerScrimHeight(state: AudioPlaybackState) = if (state.episode == null) 120.dp else 280.dp

private fun readerBottomInsetCssPx(toolbarHeightPx: Int, density: Density, bottomSafeArea: Dp): Int {
    val toolbarHeightDp = with(density) { toolbarHeightPx.toDp() }
    return maxOf(
        DEFAULT_READER_BOTTOM_PADDING_CSS_PX,
        (toolbarHeightDp + bottomSafeArea + ScreenOffset + READER_DOCK_BOTTOM_GAP).value.roundToInt(),
    )
}

private const val DEFAULT_READER_BOTTOM_PADDING_CSS_PX = 112
private val READER_DOCK_BOTTOM_GAP = 16.dp

private val ReaderVerificationState.hasMessage: Boolean get() = saveFailed || failed

@Composable
private fun ReaderVerificationMessage(verificationFailed: Boolean, modifier: Modifier = Modifier) {
    val strings = LocalFeedFlowStrings.current
    Text(
        text = if (verificationFailed) strings.feedVerificationFailed else strings.readerContentSaveFailed,
        modifier = modifier
            .semantics { liveRegion = LiveRegionMode.Polite }
            .background(MaterialTheme.colorScheme.surface)
            .padding(horizontal = 16.dp),
    )
}

private const val DEVICE_FONT_CHECK_DELAY_MS = 800L

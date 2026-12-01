package com.prof18.feedflow.android.settings.syncstorage

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import coil3.imageLoader
import com.prof18.feedflow.android.settings.SettingsE2eIds
import com.prof18.feedflow.android.settings.components.BackgroundSyncRestrictionsSection
import com.prof18.feedflow.android.ui.settings.CompactSettingDropdownRow
import com.prof18.feedflow.android.ui.settings.ConfirmationSettingItem
import com.prof18.feedflow.android.ui.settings.SettingDropdownOption
import com.prof18.feedflow.android.ui.settings.SettingSwitchItem
import com.prof18.feedflow.android.ui.style.Spacing
import com.prof18.feedflow.android.ui.theme.FeedFlowTheme
import com.prof18.feedflow.android.ui.utils.LocalFeedFlowStrings
import com.prof18.feedflow.core.model.AutoDeletePeriod
import com.prof18.feedflow.core.model.BackgroundSyncRestrictions
import com.prof18.feedflow.shared.domain.model.SyncPeriod
import kotlinx.collections.immutable.persistentListOf

@Composable
internal fun SyncAndStorageScreenContent(
    syncPeriod: SyncPeriod,
    backgroundSyncRestrictions: BackgroundSyncRestrictions,
    autoDeletePeriod: AutoDeletePeriod,
    readArticleCleanupDays: Int,
    refreshFeedsOnLaunch: Boolean,
    navigateBack: () -> Unit,
    onSyncPeriodSelected: (SyncPeriod) -> Unit,
    onAutoDeletePeriodSelected: (AutoDeletePeriod) -> Unit,
    onReadArticleCleanupDaysChanged: (Int) -> Unit,
    onSyncOnlyOnWifiToggle: (Boolean) -> Unit,
    onSyncOnlyWhenChargingToggle: (Boolean) -> Unit,
    onRefreshFeedsOnLaunchToggle: (Boolean) -> Unit,
    onClearDownloadedArticles: () -> Unit,
    onClearOfflineImageCache: () -> Unit,
) {
    val context = LocalContext.current

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(LocalFeedFlowStrings.current.settingsSyncAndStorage) },
                navigationIcon = {
                    IconButton(onClick = navigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Default.ArrowBack,
                            contentDescription = null,
                        )
                    }
                },
            )
        },
    ) { paddingValues ->
        val layoutDir = LocalLayoutDirection.current
        LazyColumn(
            modifier = Modifier
                .padding(top = paddingValues.calculateTopPadding())
                .padding(start = paddingValues.calculateLeftPadding(layoutDir))
                .padding(end = paddingValues.calculateRightPadding(layoutDir)),
        ) {
            item {
                SettingSwitchItem(
                    modifier = Modifier.testTag(SettingsE2eIds.SYNC_REFRESH_ON_LAUNCH),
                    title = LocalFeedFlowStrings.current.settingsRefreshFeedsOnLaunch,
                    isChecked = refreshFeedsOnLaunch,
                    onCheckedChange = onRefreshFeedsOnLaunchToggle,
                )
            }

            item {
                val strings = LocalFeedFlowStrings.current
                CompactSettingDropdownRow(
                    modifier = Modifier.testTag(SettingsE2eIds.SYNC_PERIOD),
                    title = strings.settingsSyncPeriod,
                    currentValue = syncPeriod,
                    options = persistentListOf(
                        SettingDropdownOption(SyncPeriod.NEVER, strings.settingsSyncPeriodNever),
                        SettingDropdownOption(SyncPeriod.FIFTEEN_MINUTES, strings.settingsSyncPeriodFifteenMinutes),
                        SettingDropdownOption(SyncPeriod.THIRTY_MINUTES, strings.settingsSyncPeriodThirtyMinutes),
                        SettingDropdownOption(SyncPeriod.ONE_HOUR, strings.settingsSyncPeriodOneHour),
                        SettingDropdownOption(SyncPeriod.TWO_HOURS, strings.settingsSyncPeriodTwoHours),
                        SettingDropdownOption(SyncPeriod.SIX_HOURS, strings.settingsSyncPeriodSixHours),
                        SettingDropdownOption(SyncPeriod.TWELVE_HOURS, strings.settingsSyncPeriodTwelveHours),
                        SettingDropdownOption(SyncPeriod.ONE_DAY, strings.settingsSyncPeriodOneDay),
                    ),
                    onOptionSelected = onSyncPeriodSelected,
                )
            }

            item {
                BackgroundSyncRestrictionsSection(
                    syncOnlyOnWifi = backgroundSyncRestrictions.syncOnlyOnWifi,
                    syncOnlyWhenCharging = backgroundSyncRestrictions.syncOnlyWhenCharging,
                    onSyncOnlyOnWifiChange = onSyncOnlyOnWifiToggle,
                    onSyncOnlyWhenChargingChange = onSyncOnlyWhenChargingToggle,
                    enabled = syncPeriod != SyncPeriod.NEVER,
                    showHeader = false,
                )
            }

            item {
                val strings = LocalFeedFlowStrings.current
                CompactSettingDropdownRow(
                    modifier = Modifier.testTag(SettingsE2eIds.SYNC_AUTO_DELETE),
                    title = strings.settingsAutoDelete,
                    currentValue = autoDeletePeriod,
                    options = persistentListOf(
                        SettingDropdownOption(AutoDeletePeriod.DISABLED, strings.settingsAutoDeletePeriodDisabled),
                        SettingDropdownOption(AutoDeletePeriod.ONE_DAY, strings.settingsAutoDeletePeriodOneDay),
                        SettingDropdownOption(AutoDeletePeriod.ONE_WEEK, strings.settingsAutoDeletePeriodOneWeek),
                        SettingDropdownOption(AutoDeletePeriod.TWO_WEEKS, strings.settingsAutoDeletePeriodTwoWeeks),
                        SettingDropdownOption(AutoDeletePeriod.ONE_MONTH, strings.settingsAutoDeletePeriodOneMonth),
                    ),
                    onOptionSelected = onAutoDeletePeriodSelected,
                )
            }

            item {
                ReadArticleCleanupSettingRow(
                    days = readArticleCleanupDays,
                    onDaysChanged = onReadArticleCleanupDaysChanged,
                )
            }

            item {
                Text(
                    text = LocalFeedFlowStrings.current.settingsDangerTitle,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.error.copy(alpha = 0.8f),
                    modifier = Modifier.padding(Spacing.regular),
                )
            }

            item {
                ConfirmationSettingItem(
                    modifier = Modifier.testTag(SettingsE2eIds.SYNC_CLEAR_DOWNLOADED),
                    title = LocalFeedFlowStrings.current.settingsClearDownloadedArticles,
                    dialogTitle = LocalFeedFlowStrings.current.settingsClearDownloadedArticlesDialogTitle,
                    dialogMessage = LocalFeedFlowStrings.current.settingsClearDownloadedArticlesDialogMessage,
                    onConfirm = onClearDownloadedArticles,
                )
            }

            item {
                ConfirmationSettingItem(
                    title = LocalFeedFlowStrings.current.settingsClearImageCache,
                    dialogTitle = LocalFeedFlowStrings.current.settingsClearImageCacheDialogTitle,
                    dialogMessage = LocalFeedFlowStrings.current.settingsClearImageCacheDialogMessage,
                    onConfirm = {
                        val imageLoader = context.applicationContext.imageLoader
                        imageLoader.memoryCache?.clear()
                        imageLoader.diskCache?.clear()
                        onClearOfflineImageCache()
                    },
                )
            }

            item {
                Spacer(modifier = Modifier.height(paddingValues.calculateBottomPadding()))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReadArticleCleanupSettingRow(
    days: Int,
    onDaysChanged: (Int) -> Unit,
) {
    var showDialog by remember { mutableStateOf(false) }
    val currentLabel = if (days <= 0) "オフ" else "${days}日"

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { showDialog = true }
            .padding(horizontal = Spacing.regular, vertical = Spacing.small),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.regular),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "既読記事とキャッシュの自動削除",
                style = MaterialTheme.typography.bodyLarge,
            )
            Text(
                text = "既読から指定日数が経過した記事・本文・画像キャッシュを同期時に削除します（ブックマーク済みは対象外）",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable { showDialog = true },
        ) {
            Text(
                text = currentLabel,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }
    }

    if (showDialog) {
        var textValue by remember(days) { mutableStateOf(days.toString()) }
        val parsed = textValue.toIntOrNull()
        val isValid = parsed != null && parsed in 0..365
        val presets = listOf(0, 1, 3, 7, 14, 30)

        AlertDialog(
            onDismissRequest = { showDialog = false },
            title = { Text("既読記事とキャッシュの自動削除") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "既読になってから指定した日数が経過した記事本体と、本文・画像のキャッシュを同期時に自動削除します。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        for (preset in presets) {
                            FilterChip(
                                selected = parsed == preset,
                                onClick = { textValue = preset.toString() },
                                label = { Text(if (preset == 0) "オフ" else "${preset}日") },
                            )
                        }
                    }
                    OutlinedTextField(
                        value = textValue,
                        onValueChange = { input ->
                            val digits = input.filter { it.isDigit() }.take(3)
                            textValue = digits
                        },
                        label = { Text("保持日数") },
                        suffix = { Text("日") },
                        supportingText = { Text("0〜365日（0 で自動削除オフ）") },
                        isError = !isValid,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = isValid,
                    onClick = {
                        parsed?.let { onDaysChanged(it) }
                        showDialog = false
                    },
                ) {
                    Text("保存")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDialog = false }) {
                    Text("キャンセル")
                }
            },
        )
    }
}

@Preview
@Composable
private fun SyncAndStorageScreenContentPreview() {
    FeedFlowTheme {
        SyncAndStorageScreenContent(
            navigateBack = {},
            syncPeriod = SyncPeriod.ONE_HOUR,
            backgroundSyncRestrictions = BackgroundSyncRestrictions(),
            autoDeletePeriod = AutoDeletePeriod.ONE_WEEK,
            readArticleCleanupDays = 7,
            refreshFeedsOnLaunch = true,
            onSyncPeriodSelected = {},
            onAutoDeletePeriodSelected = {},
            onReadArticleCleanupDaysChanged = {},
            onSyncOnlyOnWifiToggle = {},
            onSyncOnlyWhenChargingToggle = {},
            onRefreshFeedsOnLaunchToggle = {},
            onClearDownloadedArticles = {},
            onClearOfflineImageCache = {},
        )
    }
}

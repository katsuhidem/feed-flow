package com.prof18.feedflow.shared.presentation.model

import com.prof18.feedflow.core.model.AutoDeletePeriod
import com.prof18.feedflow.core.model.BackgroundSyncRestrictions
import com.prof18.feedflow.shared.data.SettingsRepository
import com.prof18.feedflow.shared.domain.model.SyncPeriod

data class SyncAndStorageState(
    val syncPeriod: SyncPeriod = SyncPeriod.ONE_HOUR,
    val backgroundSyncRestrictions: BackgroundSyncRestrictions = BackgroundSyncRestrictions(),
    val autoDeletePeriod: AutoDeletePeriod = AutoDeletePeriod.DISABLED,
    val refreshFeedsOnLaunch: Boolean = true,
    // fork (Phase 4o): 0 = disabled, 1..365 = days after read_at before auto-deleting article + cache
    val readArticleCleanupDays: Int = SettingsRepository.DEFAULT_READ_ARTICLE_CLEANUP_DAYS,
)

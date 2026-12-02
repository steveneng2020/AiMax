package com.nox.feature.settings.presentation.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nox.R
import com.nox.core.ui.AppSwitch
import com.nox.feature.settings.domain.migration.LegacyMigrationContract
import com.nox.feature.settings.presentation.LegacyMigrationUiState
import androidx.compose.ui.res.stringResource

/**
 * 旧包 `com.aigo` 数据迁移页。
 *
 * 只做两件事：把「旧包有什么」讲清楚，然后执行迁移。迁移会停掉两个包、改数据目录属主、
 * 改名宿主工作目录，因此必须先点「重新检查」看到明细，再点「开始迁移」。
 */
@Composable
internal fun LegacyMigrationSection(
    state: LegacyMigrationUiState,
    onInspect: () -> Unit,
    onMigrate: () -> Unit,
    onDismissResult: () -> Unit,
    onToggleRootfs: (Boolean) -> Unit = {},
    onToggleRenameWorkDir: (Boolean) -> Unit = {},
    onRepairWorkDir: () -> Unit = {}
) {
    val snapshot = state.snapshot
    val running = state.running
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = stringResource(R.string.legacy_migration_desc),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = stringResource(R.string.legacy_migration_skip_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        state.lastResult?.let { result ->
            SettingsGroup {
                Column(Modifier.padding(16.dp)) {
                    Text(
                        text = result,
                        style = MaterialTheme.typography.bodySmall
                    )
                    TextButton(onClick = onDismissResult) {
                        Text(stringResource(R.string.common_close))
                    }
                }
            }
        }
        SettingsGroup {
            SettingsRow(
                title = stringResource(R.string.legacy_migration_legacy_package),
                subtitle = LegacyMigrationContract.LEGACY_PACKAGE,
                trailing = {
                    Text(
                        text = if (snapshot.installed) {
                            stringResource(R.string.legacy_migration_installed)
                        } else {
                            stringResource(R.string.legacy_migration_missing)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            )
            SettingsDivider()
            SettingsRow(
                title = stringResource(R.string.legacy_migration_sessions),
                subtitle = if (snapshot.sessionCount >= 0) snapshot.sessionCount.toString() else "—"
            )
            SettingsDivider()
            SettingsRow(
                title = stringResource(R.string.legacy_migration_providers),
                subtitle = if (snapshot.providerCount >= 0) snapshot.providerCount.toString() else "—"
            )
            SettingsDivider()
            SettingsRow(
                title = stringResource(R.string.legacy_migration_size),
                subtitle = formatLegacyBytes(snapshot.dataBytes)
            )
            if (snapshot.sizeBreakdown.isNotEmpty()) {
                SettingsDivider()
                SettingsRow(
                    title = stringResource(R.string.legacy_migration_breakdown),
                    subtitle = snapshot.sizeBreakdown.entries
                        .sortedByDescending { it.value }
                        .take(4)
                        .joinToString("  ") { "${it.key} ${formatLegacyBytes(it.value * 1024)}" }
                )
            }
            if (snapshot.targetFreeBytes > 0) {
                SettingsDivider()
                SettingsRow(
                    title = stringResource(R.string.legacy_migration_free_space),
                    subtitle = formatLegacyBytes(snapshot.targetFreeBytes)
                )
            }
            SettingsDivider()
            SettingsRow(
                title = stringResource(R.string.legacy_migration_workdir),
                subtitle = if (snapshot.workDirExists) {
                    LegacyMigrationContract.LEGACY_WORK_DIR
                } else {
                    stringResource(R.string.legacy_migration_workdir_missing)
                }
            )
            if (snapshot.channel.isNotEmpty()) {
                SettingsDivider()
                SettingsRow(
                    title = stringResource(R.string.legacy_migration_channel),
                    subtitle = snapshot.channel
                )
            }
            SettingsDivider()
            SettingsRow(
                title = stringResource(R.string.legacy_migration_rename_workdir),
                subtitle = if (state.renameBlocked) {
                    stringResource(R.string.legacy_migration_rename_workdir_blocked)
                } else {
                    stringResource(R.string.legacy_migration_rename_workdir_hint)
                },
                trailing = {
                    AppSwitch(
                        checked = state.renameWorkDir && !state.renameBlocked,
                        onCheckedChange = onToggleRenameWorkDir,
                        enabled = !state.renameBlocked
                    )
                }
            )
            SettingsDivider()
            SettingsRow(
                title = stringResource(R.string.legacy_migration_include_rootfs),
                subtitle = stringResource(R.string.legacy_migration_include_rootfs_hint),
                trailing = {
                    AppSwitch(
                        checked = state.includeRootfs,
                        onCheckedChange = onToggleRootfs
                    )
                }
            )
        }

        // 看不到旧包目录时，把每条通道的观察结果列出来——只显示「未检测到」时
        // 用户和开发者都无法判断是没装、没 root，还是 root 命名空间被隔离。
        if (!snapshot.installed && snapshot.diagnostics.isNotEmpty()) {
            SettingsGroup {
                Column(Modifier.padding(16.dp)) {
                    Text(
                        text = stringResource(R.string.legacy_migration_diagnostics),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    snapshot.diagnostics.forEach { line ->
                        Text(
                            text = "• $line",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }

        state.error?.let { error ->
            Text(
                text = error,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }
        state.message?.let { message ->
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
        // 旧包已经因为工作目录被改走而打不开时，给一条明确的救急入口。
        if (snapshot.needsWorkDirRepair) {
            SettingsGroup {
                Column(Modifier.padding(16.dp)) {
                    Text(
                        text = stringResource(R.string.legacy_migration_workdir_broken),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                    TextButton(onClick = onRepairWorkDir, enabled = !running) {
                        Text(stringResource(R.string.legacy_migration_workdir_repair))
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = onInspect, enabled = !running) {
                Text(stringResource(R.string.legacy_migration_recheck))
            }
            TextButton(onClick = onMigrate, enabled = !running && snapshot.installed) {
                Text(
                    text = stringResource(R.string.legacy_migration_start),
                    fontWeight = FontWeight.SemiBold
                )
            }
            if (running) {
                Spacer(Modifier.width(4.dp))
                CircularProgressIndicator(modifier = Modifier.height(18.dp).width(18.dp))
            }
        }
    }
}

/** 确认弹窗：迁移不可静默执行，必须显式确认。 */
@Composable
internal fun LegacyMigrationConfirmDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.legacy_migration_confirm_title)) },
        text = { Text(stringResource(R.string.legacy_migration_confirm_body)) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(stringResource(R.string.legacy_migration_confirm_action))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.common_cancel))
            }
        }
    )
}

private fun formatLegacyBytes(bytes: Long): String = when {
    bytes <= 0 -> "—"
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "${bytes / 1024} KB"
    bytes < 1024L * 1024 * 1024 -> "${bytes / (1024 * 1024)} MB"
    else -> String.format("%.1f GB", bytes.toDouble() / (1024 * 1024 * 1024))
}

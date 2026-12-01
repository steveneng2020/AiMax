package com.nox.feature.settings.presentation.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nox.R
import com.nox.core.ui.AppSwitch
import com.nox.feature.settings.presentation.RootAccessState

@Composable
internal fun RootAccessDialog(
    state: RootAccessState,
    onRefresh: () -> Unit,
    onSetEnabled: (Boolean) -> Unit,
    onSetAllowOtherAppData: (Boolean) -> Unit,
    onSetSkipCommandConfirmation: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val options = state.options
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.root_access_title)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 500.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = when {
                        state.checking -> stringResource(R.string.root_access_checking)
                        state.available -> stringResource(R.string.root_access_su_available, state.suPath.orEmpty())
                        !options.enabled && !state.probed -> stringResource(R.string.root_access_disabled_probe_hint)
                        else -> stringResource(R.string.root_access_su_unavailable)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (!state.checking && !state.available) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(4.dp))
                RootToggle(
                    title = stringResource(R.string.root_access_enable_title),
                    description = stringResource(R.string.root_access_enable_desc),
                    checked = options.enabled,
                    enabled = !state.checking,
                    onCheckedChange = onSetEnabled
                )
                RootToggle(
                    title = stringResource(R.string.root_access_other_data_title),
                    description = stringResource(R.string.root_access_other_data_desc),
                    checked = options.allowOtherAppData,
                    enabled = state.available && options.enabled,
                    onCheckedChange = onSetAllowOtherAppData
                )
                RootToggle(
                    title = stringResource(R.string.root_access_skip_confirm_title),
                    description = stringResource(R.string.root_access_skip_confirm_desc),
                    checked = options.skipCommandConfirmation,
                    enabled = state.available && options.enabled,
                    onCheckedChange = onSetSkipCommandConfirmation
                )
                Text(
                    text = stringResource(R.string.root_access_hard_denies),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_close)) } },
        dismissButton = { TextButton(onClick = onRefresh) { Text(stringResource(R.string.root_access_recheck)) } }
    )
}

@Composable
private fun RootToggle(
    title: String,
    description: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold))
            Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        AppSwitch(checked = checked, enabled = enabled, onCheckedChange = onCheckedChange)
    }
}

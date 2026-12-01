package com.nox.feature.agent.presentation.component

// ui-tokens-exempt: 存量文件，字号尚未迁移到 PanelTokens。

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nox.feature.agent.domain.root.PendingRootApproval
import com.nox.feature.agent.domain.root.RootApprovalChoice

/** Root 调用逐次确认：明确展示命令与 realpath 后的目标，只提供本次允许或拒绝。 */
@Composable
internal fun RootApprovalPanel(
    request: PendingRootApproval,
    onChoose: (RootApprovalChoice) -> Unit
) {
    AlertDialog(
        onDismissRequest = { onChoose(RootApprovalChoice.DENY) },
        title = { Text("确认本次 Root 命令") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = request.reason,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text("命令", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold))
                Text(
                    text = request.argv.joinToString(" "),
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                )
                if (request.targets.isNotEmpty()) {
                    Text("Root 实际目标", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold))
                    request.targets.forEach { target ->
                        Text(
                            text = "${target.op.label}  ${target.realPath}",
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 11.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Text(
                    text = "本次同意只执行这条命令；后续命令仍会再次确认。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = { onChoose(RootApprovalChoice.ONCE) }) {
                    Text("仅本次允许", fontWeight = FontWeight.SemiBold)
                }
                TextButton(onClick = { onChoose(RootApprovalChoice.DENY) }) {
                    Text("拒绝", color = MaterialTheme.colorScheme.error)
                }
            }
        },
        dismissButton = {}
    )
}

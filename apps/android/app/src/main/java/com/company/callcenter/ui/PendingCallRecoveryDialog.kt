package com.company.callcenter.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
fun PendingCallRecoveryDialog(
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(22.dp),
        containerColor = TechPalette.Surface,
        icon = {
            TechIconBadge(
                icon = Icons.Outlined.RestartAlt,
                tint = TechPalette.Amber,
                containerColor = TechPalette.AmberTint,
                size = 44.dp,
            )
        },
        title = { Text("强制恢复拨号", fontWeight = FontWeight.Bold) },
        text = {
            Text(
                "仅在确认上一通电话已经结束后使用。系统仍无法读取到的通话会记为“未知”，" +
                    "尚未完成上传的录音可能被放弃。联系人、任务和已有通话记录不会被删除。",
                color = TechPalette.InkSecondary,
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = TechPalette.Primary),
            ) {
                Text("确认恢复")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消", color = TechPalette.InkSecondary)
            }
        },
    )
}

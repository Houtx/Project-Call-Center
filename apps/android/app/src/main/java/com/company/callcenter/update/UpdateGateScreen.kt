package com.company.callcenter.update

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.SystemUpdateAlt
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.company.callcenter.ui.TechAppCanvas
import com.company.callcenter.ui.TechBrandEmblem
import com.company.callcenter.ui.TechCard
import com.company.callcenter.ui.TechGradientButton
import com.company.callcenter.ui.TechIconBadge
import com.company.callcenter.ui.TechPalette
import com.company.callcenter.ui.TechPillBadge
import com.company.callcenter.ui.TechSoftButton

sealed interface StartupUpdateState {
    data object Checking : StartupUpdateState
    data object Ready : StartupUpdateState
    data class Downloading(val release: AppRelease, val percent: Int) : StartupUpdateState
    data class PermissionRequired(val verifiedApk: VerifiedApk) : StartupUpdateState
    data class InstallationPending(val verifiedApk: VerifiedApk) : StartupUpdateState
    data class Failed(val message: String) : StartupUpdateState
}

@Composable
fun UpdateGateScreen(
    state: StartupUpdateState,
    onRetry: () -> Unit,
    onContinueInstallation: (VerifiedApk) -> Unit,
) {
    TechAppCanvas {
        Box(
            modifier = Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            TechCard(
                modifier = Modifier.widthIn(max = 420.dp),
                cornerRadius = 24.dp,
                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 30.dp),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    when (state) {
                        StartupUpdateState.Checking -> CheckingContent()
                        is StartupUpdateState.Downloading -> DownloadingContent(state)
                        is StartupUpdateState.PermissionRequired -> InstallationContent(
                            badgeText = "需要安装授权",
                            title = "允许安装更新",
                            message = "请允许本应用安装内部发布的 APK，授权后返回将自动继续安装。",
                            buttonLabel = "继续安装",
                            onContinue = { onContinueInstallation(state.verifiedApk) },
                        )
                        is StartupUpdateState.InstallationPending -> InstallationContent(
                            badgeText = "等待完成安装",
                            title = "必须完成更新",
                            message = "系统安装界面已打开。完成安装并重新启动后才能继续使用。",
                            buttonLabel = "重新打开安装器",
                            onContinue = { onContinueInstallation(state.verifiedApk) },
                        )
                        is StartupUpdateState.Failed -> FailureContent(state.message, onRetry)
                        StartupUpdateState.Ready -> Unit
                    }
                }
            }
        }
    }
}

@Composable
private fun CheckingContent() {
    TechBrandEmblem(icon = Icons.Outlined.SystemUpdateAlt, size = 56.dp)
    Spacer(Modifier.height(4.dp))
    Text("正在检查更新", style = MaterialTheme.typography.headlineSmall, color = TechPalette.InkPrimary)
    Text(
        "正在核验最新版本与安全配置，确认后即可进入",
        style = MaterialTheme.typography.bodyMedium,
        color = TechPalette.InkSecondary,
        textAlign = TextAlign.Center,
    )
    Spacer(Modifier.height(10.dp))
    CircularProgressIndicator(
        modifier = Modifier.size(32.dp),
        strokeWidth = 3.dp,
        color = TechPalette.Primary,
        trackColor = TechPalette.PrimaryTint,
    )
}

@Composable
private fun DownloadingContent(state: StartupUpdateState.Downloading) {
    TechBrandEmblem(icon = Icons.Outlined.CloudDownload, size = 56.dp)
    TechPillBadge(
        text = "新版本 v${state.release.versionName}",
        textColor = TechPalette.Primary,
        containerColor = TechPalette.PrimaryTint,
        dotColor = TechPalette.Cyan,
    )
    Text("正在下载安装包", style = MaterialTheme.typography.headlineSmall, color = TechPalette.InkPrimary)
    Text(
        "更新完成并校验签名后自动唤起系统安装",
        style = MaterialTheme.typography.bodySmall,
        color = TechPalette.InkSecondary,
        textAlign = TextAlign.Center,
    )
    Spacer(Modifier.height(8.dp))
    LinearProgressIndicator(
        progress = { state.percent / 100f },
        modifier = Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(999.dp)),
        color = TechPalette.Primary,
        trackColor = TechPalette.PrimaryTint,
        strokeCap = StrokeCap.Round,
    )
    Text(
        "${state.percent}%",
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        color = TechPalette.Primary,
    )
}

@Composable
private fun InstallationContent(
    badgeText: String,
    title: String,
    message: String,
    buttonLabel: String,
    onContinue: () -> Unit,
) {
    TechBrandEmblem(icon = Icons.Outlined.SystemUpdateAlt, size = 56.dp)
    TechPillBadge(
        text = badgeText,
        textColor = TechPalette.Amber,
        containerColor = TechPalette.AmberTint,
        borderColor = TechPalette.AmberBorder,
    )
    Text(title, style = MaterialTheme.typography.headlineSmall, color = TechPalette.InkPrimary)
    Text(
        message,
        style = MaterialTheme.typography.bodyMedium,
        color = TechPalette.InkSecondary,
        textAlign = TextAlign.Center,
    )
    Spacer(Modifier.height(8.dp))
    TechGradientButton(
        onClick = onContinue,
        height = 48.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(buttonLabel, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun FailureContent(message: String, onRetry: () -> Unit) {
    TechIconBadge(
        icon = Icons.Outlined.ErrorOutline,
        tint = TechPalette.Rose,
        containerColor = TechPalette.RoseTint,
        size = 56.dp,
        iconSize = 28.dp,
    )
    Text("暂时无法进入", style = MaterialTheme.typography.headlineSmall, color = TechPalette.InkPrimary)
    Text(
        message,
        style = MaterialTheme.typography.bodyMedium,
        color = TechPalette.Rose,
        textAlign = TextAlign.Center,
    )
    Spacer(Modifier.height(8.dp))
    TechSoftButton(
        onClick = onRetry,
        height = 48.dp,
        containerColor = TechPalette.PrimaryTint,
        contentColor = TechPalette.Primary,
        borderColor = TechPalette.PrimaryBorder,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text("重试检查", style = MaterialTheme.typography.labelLarge)
    }
}

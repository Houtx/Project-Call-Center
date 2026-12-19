package com.company.callcenter.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlin.math.roundToInt

@Composable
fun BlockingLoadingOverlay(
    message: String = "正在处理，请稍候…",
    progress: Float? = null,
) {
    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(TechPalette.HeroStart.copy(alpha = 0.45f))
                .padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth().widthIn(max = 340.dp),
                shape = RoundedCornerShape(22.dp),
                color = TechPalette.Surface,
                border = BorderStroke(1.dp, TechPalette.BorderSubtle),
                shadowElevation = 16.dp,
            ) {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 26.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    if (progress == null) {
                        Box(
                            modifier = Modifier
                                .size(54.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(TechPalette.PrimaryTint),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(28.dp),
                                strokeWidth = 3.dp,
                                color = TechPalette.Primary,
                                trackColor = TechPalette.PrimaryBorder,
                            )
                        }
                        Text(
                            text = message,
                            style = MaterialTheme.typography.titleMedium,
                            color = TechPalette.InkPrimary,
                        )
                    } else {
                        val normalized = progress.coerceIn(0f, 1f)
                        Text(
                            text = message,
                            style = MaterialTheme.typography.titleMedium,
                            color = TechPalette.InkPrimary,
                        )
                        LinearProgressIndicator(
                            progress = { normalized },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(999.dp)),
                            color = TechPalette.Primary,
                            trackColor = TechPalette.PrimaryTint,
                            strokeCap = StrokeCap.Round,
                        )
                        TechPillBadge(
                            text = "约 ${(normalized * 100).roundToInt()}%",
                            textColor = TechPalette.Primary,
                            containerColor = TechPalette.PrimaryTint,
                        )
                    }
                    Text(
                        "操作完成前请勿退出 APP",
                        style = MaterialTheme.typography.bodySmall,
                        color = TechPalette.InkTertiary,
                    )
                }
            }
        }
    }
}

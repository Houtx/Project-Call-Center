package com.company.callcenter.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Autorenew
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.StopCircle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.company.callcenter.data.AutoDialSettingsStore

@Composable
internal fun AutoDialBanner(
    state: AutoDialUiState,
    canEnable: Boolean,
    onEnabledChange: (Boolean) -> Unit,
) {
    val active = state.enabled
    Box(modifier = Modifier.fillMaxWidth().animateContentSize()) {
        if (!active) {
            TechCard(
                cornerRadius = 18.dp,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TechIconBadge(
                        icon = Icons.Outlined.Autorenew,
                        tint = TechPalette.Primary,
                        containerColor = TechPalette.PrimaryTint,
                        size = 42.dp,
                        iconSize = 22.dp,
                    )
                    Column(
                        modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = "自动拨号",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = TechPalette.InkPrimary,
                        )
                        Text(
                            text = "开启后按任务顺序自动倒计时外呼",
                            style = MaterialTheme.typography.bodySmall,
                            color = TechPalette.InkSecondary,
                        )
                    }
                    Switch(
                        checked = false,
                        onCheckedChange = onEnabledChange,
                        enabled = canEnable,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = TechPalette.Primary,
                            uncheckedThumbColor = Color.White,
                            uncheckedTrackColor = TechPalette.SurfaceTrack,
                            uncheckedBorderColor = TechPalette.BorderStrong,
                        ),
                    )
                }
            }
        } else {
            val pulseTransition = rememberInfiniteTransition(label = "autoDialPulse")
            val pulseAlpha by pulseTransition.animateFloat(
                initialValue = 1f,
                targetValue = 0.28f,
                animationSpec = infiniteRepeatable(
                    animation = tween(900),
                    repeatMode = RepeatMode.Reverse,
                ),
                label = "pulseAlpha",
            )
            val statusColor = when (state.phase) {
                AutoDialPhase.PAUSED -> TechPalette.AmberBright
                AutoDialPhase.DIALING -> TechPalette.CyanBright
                else -> TechPalette.EmeraldBright
            }
            val statusLabel = when (state.phase) {
                AutoDialPhase.PAUSED -> "已暂停"
                AutoDialPhase.DIALING -> "拨号中"
                AutoDialPhase.WAITING -> "倒计时"
                else -> "运行中"
            }

            TechHeroCard(
                cornerRadius = 20.dp,
                contentPadding = PaddingValues(18.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(RoundedCornerShape(13.dp))
                            .background(Color.White.copy(alpha = 0.15f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Outlined.Autorenew,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = when (state.phase) {
                                    AutoDialPhase.PAUSED -> "自动拨号已暂停"
                                    AutoDialPhase.DIALING -> "正在自动拨号"
                                    else -> "自动拨号运行中"
                                },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                            )
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(Color.White.copy(alpha = 0.15f))
                                    .padding(horizontal = 8.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .alpha(if (state.phase == AutoDialPhase.PAUSED) 1f else pulseAlpha)
                                        .clip(CircleShape)
                                        .background(statusColor),
                                )
                                Text(
                                    text = statusLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White,
                                )
                            }
                        }
                        Text(
                            text = state.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.82f),
                        )
                    }
                    Switch(
                        checked = true,
                        onCheckedChange = onEnabledChange,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = TechPalette.Primary,
                            checkedTrackColor = Color.White,
                        ),
                    )
                }

                state.remainingSeconds?.let { remaining ->
                    val progress = (remaining.toFloat() / state.delaySeconds.coerceAtLeast(1).toFloat())
                        .coerceIn(0f, 1f)
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = Color.White.copy(alpha = 0.1f),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.Bottom,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = remaining.toString(),
                                    style = MaterialTheme.typography.displaySmall,
                                    fontWeight = FontWeight.Bold,
                                    color = TechPalette.CyanBright,
                                )
                                Text(
                                    text = "秒后自动拨打下一条",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = Color.White.copy(alpha = 0.9f),
                                    modifier = Modifier.padding(bottom = 5.dp),
                                )
                            }
                            LinearProgressIndicator(
                                progress = { progress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(999.dp)),
                                color = TechPalette.CyanBright,
                                trackColor = Color.White.copy(alpha = 0.16f),
                                strokeCap = StrokeCap.Round,
                            )
                        }
                    }
                }

                Button(
                    onClick = { onEnabledChange(false) },
                    modifier = Modifier.fillMaxWidth().height(44.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.White.copy(alpha = 0.16f),
                        contentColor = Color.White,
                    ),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.24f)),
                    elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp, 0.dp, 0.dp),
                ) {
                    Icon(Icons.Outlined.StopCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("停止自动拨号", modifier = Modifier.padding(start = 8.dp), fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
internal fun AutoDialDelaySetting(
    delaySeconds: Int,
    enabled: Boolean,
    onDelayChange: (Int) -> Unit,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("挂断后等待时间", style = MaterialTheme.typography.titleSmall, color = TechPalette.InkPrimary)
        Text(
            "上一通结束并完成结果核验后，倒计时再拨下一条。",
            style = MaterialTheme.typography.bodySmall,
            color = TechPalette.InkSecondary,
        )
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = TechPalette.SurfaceSoft,
            border = BorderStroke(1.dp, TechPalette.BorderSubtle),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                IconButton(
                    onClick = { onDelayChange(delaySeconds - 1) },
                    enabled = enabled && delaySeconds > AutoDialSettingsStore.MIN_DELAY_SECONDS,
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = TechPalette.Surface,
                        contentColor = TechPalette.Primary,
                    ),
                ) {
                    Icon(Icons.Outlined.Remove, contentDescription = "减少等待时间")
                }
                Text(
                    "$delaySeconds 秒",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = TechPalette.InkPrimary,
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
                IconButton(
                    onClick = { onDelayChange(delaySeconds + 1) },
                    enabled = enabled && delaySeconds < AutoDialSettingsStore.MAX_DELAY_SECONDS,
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = TechPalette.Surface,
                        contentColor = TechPalette.Primary,
                    ),
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = "增加等待时间")
                }
            }
        }
        Text(
            "可设置 ${AutoDialSettingsStore.MIN_DELAY_SECONDS}–${AutoDialSettingsStore.MAX_DELAY_SECONDS} 秒，默认 10 秒。",
            style = MaterialTheme.typography.bodySmall,
            color = TechPalette.InkTertiary,
        )
    }
}

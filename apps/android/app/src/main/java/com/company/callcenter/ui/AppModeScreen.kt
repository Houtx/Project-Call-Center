package com.company.callcenter.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.HeadsetMic
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppModeScreen(
    onOnline: () -> Unit,
    onOffline: () -> Unit,
) {
    TechAppCanvas {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 32.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            TechBrandEmblem(icon = Icons.Outlined.HeadsetMic, size = 60.dp)
            Spacer(Modifier.height(20.dp))
            Text(
                text = "坐席外呼",
                style = MaterialTheme.typography.headlineMedium,
                color = TechPalette.InkPrimary,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "选择工作模式。在线与离线数据完全隔离，之后可在“我的”中随时切换。",
                style = MaterialTheme.typography.bodyMedium,
                color = TechPalette.InkSecondary,
            )
            Spacer(Modifier.height(28.dp))

            TechHeroCard(
                modifier = Modifier
                    .clip(RoundedCornerShape(22.dp))
                    .clickable(onClick = onOnline),
                contentPadding = PaddingValues(20.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.White.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Cloud,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = "连接公司服务器",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                modifier = Modifier.align(Alignment.CenterVertically),
                            )
                            TechPillBadge(
                                text = "在线协同",
                                textColor = Color.White,
                                containerColor = Color.White.copy(alpha = 0.18f),
                                dotColor = TechPalette.CyanBright,
                                modifier = Modifier.align(Alignment.CenterVertically),
                            )
                        }
                        Text(
                            text = "实时同步分配任务、自动拨号队列与外呼统计",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.82f),
                        )
                    }
                    Icon(
                        imageVector = Icons.Outlined.ChevronRight,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.85f),
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .clickable(onClick = onOffline),
                shape = RoundedCornerShape(22.dp),
                color = TechPalette.Surface,
                border = BorderStroke(1.dp, TechPalette.BorderSubtle),
                shadowElevation = 3.dp,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    TechIconBadge(
                        icon = Icons.Outlined.PhoneAndroid,
                        tint = TechPalette.Emerald,
                        containerColor = TechPalette.EmeraldTint,
                        size = 46.dp,
                        iconSize = 24.dp,
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = "只在本机离线使用",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = TechPalette.InkPrimary,
                                modifier = Modifier.align(Alignment.CenterVertically),
                            )
                            TechPillBadge(
                                text = "本地加密",
                                textColor = TechPalette.Emerald,
                                containerColor = TechPalette.EmeraldTint,
                                borderColor = TechPalette.EmeraldBorder,
                                modifier = Modifier.align(Alignment.CenterVertically),
                            )
                        }
                        Text(
                            text = "支持表格与粘贴导入，客户与通话仅保存在本机",
                            style = MaterialTheme.typography.bodySmall,
                            color = TechPalette.InkSecondary,
                        )
                    }
                    Icon(
                        imageVector = Icons.Outlined.ChevronRight,
                        contentDescription = null,
                        tint = TechPalette.InkTertiary,
                    )
                }
            }

            Spacer(Modifier.height(20.dp))
            Text(
                text = "离线模式不连接 CRM 服务器；APP 更新检查仍可能使用互联网。",
                style = MaterialTheme.typography.bodySmall,
                color = TechPalette.InkTertiary,
            )
        }
    }
}

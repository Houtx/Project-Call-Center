package com.company.callcenter.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.automirrored.outlined.PhoneMissed
import androidx.compose.material.icons.outlined.AccessTime
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.company.callcenter.data.CallStatistics
import com.company.callcenter.data.CallStatisticsRange
import java.util.Locale

@Composable
fun CallStatisticsScreen(
    statistics: CallStatistics,
    range: CallStatisticsRange,
    onRangeChange: (CallStatisticsRange) -> Unit,
) {
    val ranges = listOf(
        CallStatisticsRange.TODAY to "今天",
        CallStatisticsRange.LAST_7_DAYS to "近7天",
        CallStatisticsRange.ALL to "全部",
    )
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            TechSegmentedControl(
                options = ranges,
                selected = range,
                onSelect = onRangeChange,
            )
        }
        item {
            ConnectionHeroCard(statistics)
        }
        item {
            Row(
                Modifier.fillMaxWidth().height(IntrinsicSize.Max),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                MetricBentoCard(
                    label = "已接通",
                    value = statistics.connectedCount.toString(),
                    icon = Icons.Outlined.CheckCircle,
                    tint = TechPalette.Emerald,
                    badgeBg = TechPalette.EmeraldTint,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
                MetricBentoCard(
                    label = "未接通",
                    value = statistics.notConnectedCount.toString(),
                    icon = Icons.AutoMirrored.Outlined.PhoneMissed,
                    tint = TechPalette.Amber,
                    badgeBg = TechPalette.AmberTint,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
            }
        }
        item {
            Row(
                Modifier.fillMaxWidth().height(IntrinsicSize.Max),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                MetricBentoCard(
                    label = "未知结果",
                    value = statistics.unknownCount.toString(),
                    icon = Icons.AutoMirrored.Outlined.HelpOutline,
                    tint = TechPalette.Slate,
                    badgeBg = TechPalette.SlateTint,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
                MetricBentoCard(
                    label = "平均通话",
                    value = formatDuration(statistics.averageDurationSeconds.toLong()),
                    icon = Icons.Outlined.AccessTime,
                    tint = TechPalette.Primary,
                    badgeBg = TechPalette.PrimaryTint,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
            }
        }
        item {
            TechCard(
                cornerRadius = 18.dp,
                contentPadding = PaddingValues(16.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    TechIconBadge(
                        icon = Icons.Outlined.Timer,
                        tint = TechPalette.Cyan,
                        containerColor = TechPalette.CyanTint,
                        size = 44.dp,
                        iconSize = 22.dp,
                    )
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            "最长单次通话",
                            style = MaterialTheme.typography.bodySmall,
                            color = TechPalette.InkSecondary,
                        )
                        Text(
                            formatDuration(statistics.maximumDurationSeconds.toLong()),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = TechPalette.InkPrimary,
                        )
                    }
                    TechPillBadge(
                        text = "峰值时长",
                        textColor = Color(0xFF0369A1),
                        containerColor = TechPalette.CyanTint,
                    )
                }
            }
        }
        item {
            Text(
                "未知结果计入外呼次数，但不进入接通率分母。统计来自本机已完成采集的记录。",
                style = MaterialTheme.typography.bodySmall,
                color = TechPalette.InkTertiary,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
            )
        }
        item { Spacer(Modifier.height(8.dp)) }
    }
}

@Composable
private fun ConnectionHeroCard(statistics: CallStatistics) {
    val targetRate = statistics.connectionRate.toFloat().coerceIn(0f, 1f)
    val animatedRate by animateFloatAsState(
        targetValue = targetRate,
        animationSpec = tween(durationMillis = 650, easing = FastOutSlowInEasing),
        label = "connectionRateArc",
    )
    val effectiveTotal = statistics.connectedCount + statistics.notConnectedCount
    TechHeroCard(contentPadding = PaddingValues(20.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                TechPillBadge(
                    text = "有效接通率",
                    textColor = Color.White,
                    containerColor = Color.White.copy(alpha = 0.14f),
                    dotColor = TechPalette.EmeraldBright,
                )
                Text(
                    text = String.format(Locale.CHINA, "%.1f%%", statistics.connectionRate * 100),
                    style = MaterialTheme.typography.displaySmall.copy(fontSize = 36.sp),
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                )
                Text(
                    text = if (effectiveTotal > 0) {
                        "接通 ${statistics.connectedCount} / 有效 $effectiveTotal 通"
                    } else {
                        "暂无有效通话样本"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.78f),
                )
            }
            Box(
                modifier = Modifier.size(88.dp),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val strokeWidth = 9.dp.toPx()
                    val inset = strokeWidth / 2f
                    val arcSize = Size(size.width - strokeWidth, size.height - strokeWidth)
                    val topLeft = Offset(inset, inset)
                    drawArc(
                        color = Color.White.copy(alpha = 0.14f),
                        startAngle = -90f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
                    )
                    if (animatedRate > 0.001f) {
                        drawArc(
                            brush = Brush.sweepGradient(
                                colors = listOf(
                                    TechPalette.CyanBright,
                                    TechPalette.EmeraldBright,
                                    TechPalette.CyanBright,
                                ),
                            ),
                            startAngle = -90f,
                            sweepAngle = 360f * animatedRate,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
                        )
                    }
                }
                Text(
                    text = "${(statistics.connectionRate * 100).toInt()}%",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                )
            }
        }

        if (statistics.callCount > 0) {
            OutcomeBreakdownBar(statistics)
        }

        HorizontalDivider(color = Color.White.copy(alpha = 0.14f))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            HeroStatItem(label = "外呼次数", value = statistics.callCount.toString(), modifier = Modifier.weight(1f))
            HeroStatItem(label = "去重客户", value = statistics.customerCount.toString(), modifier = Modifier.weight(1f))
            HeroStatItem(
                label = "总通话时长",
                value = formatDuration(statistics.totalDurationSeconds),
                modifier = Modifier.weight(1.25f),
            )
        }
    }
}

@Composable
private fun OutcomeBreakdownBar(statistics: CallStatistics) {
    val total = statistics.callCount.coerceAtLeast(1L).toFloat()
    val connectedWeight = (statistics.connectedCount / total).coerceAtLeast(0f)
    val notConnectedWeight = (statistics.notConnectedCount / total).coerceAtLeast(0f)
    val unknownWeight = (statistics.unknownCount / total).coerceAtLeast(0f)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(Color.White.copy(alpha = 0.14f)),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        if (connectedWeight > 0f) {
            Box(
                modifier = Modifier
                    .weight(connectedWeight)
                    .fillMaxSize()
                    .background(TechPalette.EmeraldBright),
            )
        }
        if (notConnectedWeight > 0f) {
            Box(
                modifier = Modifier
                    .weight(notConnectedWeight)
                    .fillMaxSize()
                    .background(TechPalette.AmberBright),
            )
        }
        if (unknownWeight > 0f) {
            Box(
                modifier = Modifier
                    .weight(unknownWeight)
                    .fillMaxSize()
                    .background(Color.White.copy(alpha = 0.45f)),
            )
        }
    }
}

@Composable
private fun HeroStatItem(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = Color.White.copy(alpha = 0.7f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = Color.White,
        )
    }
}

@Composable
private fun MetricBentoCard(
    label: String,
    value: String,
    icon: ImageVector,
    tint: Color,
    badgeBg: Color,
    modifier: Modifier = Modifier,
) {
    TechCard(
        modifier = modifier,
        cornerRadius = 18.dp,
        contentPadding = PaddingValues(16.dp),
    ) {
        TechIconBadge(
            icon = icon,
            tint = tint,
            containerColor = badgeBg,
            size = 40.dp,
            iconSize = 20.dp,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = TechPalette.InkPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = TechPalette.InkSecondary,
        )
    }
}

private fun formatDuration(seconds: Long): String {
    if (seconds <= 0) return "0秒"
    val hours = seconds / 3_600
    val minutes = (seconds % 3_600) / 60
    val remainingSeconds = seconds % 60
    return buildString {
        if (hours > 0) append("${hours}小时")
        if (minutes > 0) append("${minutes}分")
        if (remainingSeconds > 0 || isEmpty()) append("${remainingSeconds}秒")
    }
}

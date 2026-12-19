package com.company.callcenter.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.SimCard
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun TechAppCanvas(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(TechPalette.Canvas)
            .drawBehind {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(TechPalette.CanvasGlow, Color.Transparent),
                        center = Offset(size.width * 0.85f, size.height * 0.06f),
                        radius = size.width * 0.9f,
                    ),
                    radius = size.width * 0.9f,
                    center = Offset(size.width * 0.85f, size.height * 0.06f),
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0x0E0EA5E9), Color.Transparent),
                        center = Offset(size.width * 0.1f, size.height * 0.14f),
                        radius = size.width * 0.7f,
                    ),
                    radius = size.width * 0.7f,
                    center = Offset(size.width * 0.1f, size.height * 0.14f),
                )
            },
        content = content,
    )
}

@Composable
internal fun TechCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 18.dp,
    containerColor: Color = TechPalette.Surface,
    borderColor: Color = TechPalette.BorderSubtle,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(cornerRadius),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        shadowElevation = 2.dp,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(contentPadding),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = content,
        )
    }
}

@Composable
internal fun TechHeroCard(
    modifier: Modifier = Modifier,
    brush: Brush = TechPalette.HeroGradient,
    cornerRadius: Dp = 22.dp,
    contentPadding: PaddingValues = PaddingValues(20.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(cornerRadius)
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = shape,
        color = Color.Transparent,
        shadowElevation = 6.dp,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(brush)
                .drawBehind {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(Color(0x3D38BDF8), Color.Transparent),
                            center = Offset(size.width * 0.92f, size.height * 0.12f),
                            radius = size.width * 0.65f,
                        ),
                        radius = size.width * 0.65f,
                        center = Offset(size.width * 0.92f, size.height * 0.12f),
                    )
                }
                .border(1.dp, Color.White.copy(alpha = 0.14f), shape),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(contentPadding),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                content = content,
            )
        }
    }
}

@Composable
internal fun TechBrandEmblem(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    size: Dp = 56.dp,
    brush: Brush = TechPalette.PrimaryGradient,
) {
    Surface(
        modifier = modifier.size(size),
        shape = RoundedCornerShape(16.dp),
        color = Color.Transparent,
        shadowElevation = 6.dp,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(16.dp))
                .background(brush)
                .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(16.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(size * 0.5f),
            )
        }
    }
}

@Composable
internal fun TechIconBadge(
    icon: ImageVector,
    tint: Color,
    containerColor: Color,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    iconSize: Dp = 20.dp,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(12.dp))
            .background(containerColor),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(iconSize),
        )
    }
}

@Composable
internal fun TechPillBadge(
    text: String,
    textColor: Color,
    containerColor: Color,
    modifier: Modifier = Modifier,
    borderColor: Color = Color.Transparent,
    dotColor: Color? = null,
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(containerColor)
            .then(
                if (borderColor != Color.Transparent) {
                    Modifier.border(1.dp, borderColor, RoundedCornerShape(999.dp))
                } else {
                    Modifier
                },
            )
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        if (dotColor != null) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(dotColor),
            )
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun TechGradientButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    height: Dp = 46.dp,
    brush: Brush = TechPalette.PrimaryGradient,
    content: @Composable RowScope.() -> Unit,
) {
    val shape = RoundedCornerShape(12.dp)
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = shape,
        colors = ButtonDefaults.buttonColors(
            containerColor = Color.Transparent,
            contentColor = Color.White,
            disabledContainerColor = Color.Transparent,
            disabledContentColor = Color.White.copy(alpha = 0.85f),
        ),
        contentPadding = PaddingValues(0.dp),
        elevation = ButtonDefaults.buttonElevation(
            defaultElevation = 0.dp,
            pressedElevation = 0.dp,
            disabledElevation = 0.dp,
        ),
        modifier = modifier.height(height),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(shape)
                .background(if (enabled) brush else TechPalette.DisabledGradient)
                .padding(horizontal = 16.dp),
            contentAlignment = Alignment.Center,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                content = content,
            )
        }
    }
}

@Composable
internal fun TechSoftButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    height: Dp = 46.dp,
    containerColor: Color = TechPalette.SurfaceSoft,
    contentColor: Color = TechPalette.InkPrimary,
    borderColor: Color = TechPalette.BorderSubtle,
    content: @Composable RowScope.() -> Unit,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = containerColor,
            contentColor = contentColor,
            disabledContainerColor = TechPalette.SurfaceMuted.copy(alpha = 0.7f),
            disabledContentColor = TechPalette.InkTertiary,
        ),
        border = BorderStroke(1.dp, if (enabled) borderColor else TechPalette.BorderSubtle),
        elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp, 0.dp, 0.dp),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
        modifier = modifier.height(height),
        content = content,
    )
}

@Composable
internal fun <T> TechSegmentedControl(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = TechPalette.SurfaceTrack,
        border = BorderStroke(1.dp, TechPalette.BorderSubtle),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            options.forEach { (value, label) ->
                val isSelected = value == selected
                val bgColor by animateColorAsState(
                    targetValue = if (isSelected) TechPalette.Surface else Color.Transparent,
                    animationSpec = tween(180),
                    label = "segmentBg",
                )
                val textColor by animateColorAsState(
                    targetValue = when {
                        !enabled -> TechPalette.InkTertiary
                        isSelected -> TechPalette.Primary
                        else -> TechPalette.InkSecondary
                    },
                    animationSpec = tween(180),
                    label = "segmentText",
                )
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .height(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(enabled = enabled && !isSelected) { onSelect(value) },
                    shape = RoundedCornerShape(10.dp),
                    color = bgColor,
                    shadowElevation = if (isSelected) 2.dp else 0.dp,
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp)) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelLarge,
                            color = textColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

internal data class TechNavItem(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val index: Int,
)

@Composable
internal fun TechBottomNavBar(
    items: List<TechNavItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = TechPalette.Surface.copy(alpha = 0.98f),
        shadowElevation = 10.dp,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            HorizontalDivider(color = TechPalette.BorderSubtle)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
            items.forEach { item ->
                val selected = item.index == selectedIndex
                val pillBg by animateColorAsState(
                    targetValue = if (selected) TechPalette.PrimaryTint else Color.Transparent,
                    animationSpec = tween(180),
                    label = "navPill",
                )
                val tint by animateColorAsState(
                    targetValue = if (selected) TechPalette.Primary else TechPalette.InkTertiary,
                    animationSpec = tween(180),
                    label = "navTint",
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onSelect(item.index) }
                        .padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(pillBg)
                            .padding(horizontal = 16.dp, vertical = 5.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                            contentDescription = item.label,
                            tint = tint,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    Text(
                        text = item.label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = tint,
                        maxLines = 1,
                    )
                }
            }
        }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TechTopBar(
    title: String,
    modeBadge: String? = null,
    modeBadgeColor: Color = TechPalette.Primary,
    modeBadgeContainer: Color = TechPalette.PrimaryTint,
    actions: @Composable RowScope.() -> Unit = {},
) {
    TopAppBar(
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = TechPalette.InkPrimary,
                )
                if (modeBadge != null) {
                    TechPillBadge(
                        text = modeBadge,
                        textColor = modeBadgeColor,
                        containerColor = modeBadgeContainer,
                        dotColor = modeBadgeColor,
                    )
                }
            }
        },
        actions = actions,
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = TechPalette.Canvas.copy(alpha = 0.96f),
            titleContentColor = TechPalette.InkPrimary,
            actionIconContentColor = TechPalette.InkPrimary,
        ),
    )
}

@Composable
internal fun TechPermissionBanner(
    detail: String,
    onGrant: () -> Unit,
) {
    TechCard(
        containerColor = TechPalette.RoseTint,
        borderColor = TechPalette.RoseBorder,
        contentPadding = PaddingValues(14.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TechIconBadge(
                icon = Icons.Outlined.ErrorOutline,
                tint = TechPalette.Rose,
                containerColor = Color.White,
                size = 38.dp,
            )
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text("外呼权限未就绪", style = MaterialTheme.typography.titleSmall, color = Color(0xFF991B1B))
                Text(detail, style = MaterialTheme.typography.bodySmall, color = Color(0xFFB91C1C))
            }
            TechSoftButton(
                onClick = onGrant,
                height = 36.dp,
                containerColor = Color.White,
                contentColor = TechPalette.Rose,
                borderColor = TechPalette.RoseBorder,
            ) {
                Text("去授权", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
internal fun TechMissingSimBanner() {
    TechCard(
        containerColor = TechPalette.RoseTint,
        borderColor = TechPalette.RoseBorder,
        contentPadding = PaddingValues(14.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TechIconBadge(
                icon = Icons.Outlined.SimCard,
                tint = TechPalette.Rose,
                containerColor = Color.White,
                size = 38.dp,
            )
            Column(Modifier.padding(start = 12.dp)) {
                Text("未检测到可用 SIM", style = MaterialTheme.typography.titleSmall, color = Color(0xFF991B1B))
                Text("请插入并启用可拨号的 SIM 卡", style = MaterialTheme.typography.bodySmall, color = Color(0xFFB91C1C))
            }
        }
    }
}

@Composable
internal fun TechSystemManagedSimBanner() {
    TechCard(
        containerColor = TechPalette.PrimaryTint,
        borderColor = TechPalette.PrimaryBorder,
        contentPadding = PaddingValues(14.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TechIconBadge(
                icon = Icons.Outlined.SimCard,
                tint = TechPalette.Primary,
                containerColor = Color.White,
                size = 38.dp,
            )
            Column(Modifier.padding(start = 12.dp)) {
                Text("SIM 由系统电话托管", style = MaterialTheme.typography.titleSmall, color = TechPalette.PrimaryDark)
                Text(
                    "拨号时由系统电话服务自动选择默认可用卡",
                    style = MaterialTheme.typography.bodySmall,
                    color = TechPalette.InkSecondary,
                )
            }
        }
    }
}

@Composable
internal fun TechEmptyState(
    icon: ImageVector,
    title: String,
    detail: String,
) {
    TechCard(
        containerColor = TechPalette.Surface,
        borderColor = TechPalette.BorderSubtle,
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 40.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            TechIconBadge(
                icon = icon,
                tint = TechPalette.Primary,
                containerColor = TechPalette.PrimaryTint,
                size = 56.dp,
                iconSize = 28.dp,
            )
            Spacer(Modifier.height(2.dp))
            Text(title, style = MaterialTheme.typography.titleMedium, color = TechPalette.InkPrimary)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = TechPalette.InkTertiary)
        }
    }
}

@Composable
internal fun TechRevealedPhoneDialog(
    phone: String,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(22.dp),
        containerColor = TechPalette.Surface,
        icon = {
            TechIconBadge(
                icon = Icons.Outlined.Visibility,
                tint = TechPalette.Primary,
                containerColor = TechPalette.PrimaryTint,
                size = 44.dp,
            )
        },
        title = { Text("完整号码", fontWeight = FontWeight.Bold) },
        text = {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = TechPalette.SurfaceSoft,
                border = BorderStroke(1.dp, TechPalette.BorderSubtle),
            ) {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp, horizontal = 16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = phone,
                        style = MaterialTheme.typography.headlineSmall.copy(
                            letterSpacing = 1.sp,
                            fontFeatureSettings = "tnum",
                        ),
                        fontWeight = FontWeight.Bold,
                        color = TechPalette.InkPrimary,
                    )
                }
            }
        },
        confirmButton = {
            TechGradientButton(
                onClick = onDismiss,
                height = 42.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("关闭", fontWeight = FontWeight.SemiBold)
            }
        },
    )
}

@Composable
internal fun techOutlinedTextFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = TechPalette.Primary,
    unfocusedBorderColor = TechPalette.BorderStrong,
    focusedContainerColor = TechPalette.Surface,
    unfocusedContainerColor = TechPalette.SurfaceSoft,
    disabledContainerColor = TechPalette.SurfaceMuted.copy(alpha = 0.6f),
    focusedLabelColor = TechPalette.Primary,
    cursorColor = TechPalette.Primary,
)

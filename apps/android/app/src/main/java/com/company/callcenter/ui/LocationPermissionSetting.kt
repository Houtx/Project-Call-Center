package com.company.callcenter.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.LocationOff
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

enum class LocationPermissionStatus {
    PRECISE,
    APPROXIMATE,
    APPROXIMATE_SETTINGS_REQUIRED,
    REQUESTABLE,
    SETTINGS_REQUIRED,
}

@Composable
internal fun LocationPermissionSetting(
    status: LocationPermissionStatus,
    onRequestPermission: () -> Unit,
) {
    val granted = status == LocationPermissionStatus.PRECISE ||
        status == LocationPermissionStatus.APPROXIMATE ||
        status == LocationPermissionStatus.APPROXIMATE_SETTINGS_REQUIRED
    val statusText = when (status) {
        LocationPermissionStatus.PRECISE -> "精确定位已开启"
        LocationPermissionStatus.APPROXIMATE -> "大致位置已开启"
        LocationPermissionStatus.APPROXIMATE_SETTINGS_REQUIRED -> "大致位置已开启，可在系统设置提升精度"
        LocationPermissionStatus.REQUESTABLE -> "位置权限尚未开启"
        LocationPermissionStatus.SETTINGS_REQUIRED -> "需要在系统设置中开启位置权限"
    }

    HorizontalDivider(color = TechPalette.BorderSubtle)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TechIconBadge(
                icon = if (granted) Icons.Outlined.LocationOn else Icons.Outlined.LocationOff,
                tint = if (granted) TechPalette.Emerald else TechPalette.Amber,
                containerColor = if (granted) TechPalette.EmeraldTint else TechPalette.AmberTint,
                size = 38.dp,
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("位置权限", style = MaterialTheme.typography.titleSmall, color = TechPalette.InkPrimary)
                Text(
                    statusText,
                    style = MaterialTheme.typography.bodySmall,
                    color = TechPalette.InkSecondary,
                )
            }
            if (status == LocationPermissionStatus.PRECISE) {
                TechPillBadge(
                    text = "已精确",
                    textColor = TechPalette.Emerald,
                    containerColor = TechPalette.EmeraldTint,
                    borderColor = TechPalette.EmeraldBorder,
                )
            }
        }
        when (status) {
            LocationPermissionStatus.PRECISE -> Unit
            LocationPermissionStatus.APPROXIMATE -> TechSoftButton(
                onClick = onRequestPermission,
                height = 42.dp,
                containerColor = TechPalette.PrimaryTint,
                contentColor = TechPalette.Primary,
                borderColor = TechPalette.PrimaryBorder,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Outlined.MyLocation, contentDescription = null, modifier = Modifier.size(18.dp))
                Text("开启精确定位", modifier = Modifier.padding(start = 6.dp))
            }
            LocationPermissionStatus.APPROXIMATE_SETTINGS_REQUIRED -> TechSoftButton(
                onClick = onRequestPermission,
                height = 42.dp,
                containerColor = TechPalette.SurfaceSoft,
                contentColor = TechPalette.Primary,
                borderColor = TechPalette.BorderStrong,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Outlined.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
                Text("前往系统设置提升精度", modifier = Modifier.padding(start = 6.dp))
            }
            LocationPermissionStatus.REQUESTABLE -> TechSoftButton(
                onClick = onRequestPermission,
                height = 42.dp,
                containerColor = TechPalette.PrimaryTint,
                contentColor = TechPalette.Primary,
                borderColor = TechPalette.PrimaryBorder,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Outlined.MyLocation, contentDescription = null, modifier = Modifier.size(18.dp))
                Text("开启位置权限", modifier = Modifier.padding(start = 6.dp))
            }
            LocationPermissionStatus.SETTINGS_REQUIRED -> TechSoftButton(
                onClick = onRequestPermission,
                height = 42.dp,
                containerColor = TechPalette.AmberTint,
                contentColor = TechPalette.Amber,
                borderColor = TechPalette.AmberBorder,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Outlined.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
                Text("前往系统设置", modifier = Modifier.padding(start = 6.dp))
            }
        }
    }
}

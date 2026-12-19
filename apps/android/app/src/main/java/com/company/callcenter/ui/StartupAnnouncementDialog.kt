package com.company.callcenter.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.company.callcenter.announcement.AppAnnouncement
import kotlinx.coroutines.delay

@Composable
internal fun StartupAnnouncementGate(checking: Boolean) {
    TechAppCanvas {
        Box(
            modifier = Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (checking) {
                TechCard(
                    modifier = Modifier.widthIn(max = 280.dp),
                    cornerRadius = 22.dp,
                    contentPadding = PaddingValues(horizontal = 24.dp, vertical = 26.dp),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(30.dp),
                            strokeWidth = 3.dp,
                            color = TechPalette.Primary,
                            trackColor = TechPalette.PrimaryTint,
                        )
                        Text(
                            "正在读取公司公告",
                            style = MaterialTheme.typography.titleSmall,
                            color = TechPalette.InkPrimary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun StartupAnnouncementDialog(
    announcement: AppAnnouncement,
    onRead: () -> Unit,
) {
    var remainingSeconds by remember(announcement.id, announcement.revision) {
        mutableIntStateOf(MINIMUM_READING_SECONDS)
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(announcement.id, announcement.revision, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (remainingSeconds > 0) {
                delay(1_000)
                remainingSeconds -= 1
            }
        }
    }

    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false,
        ),
    ) {
        BoxWithConstraints(
            modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 28.dp),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 520.dp)
                    .heightIn(max = maxHeight),
                shape = RoundedCornerShape(24.dp),
                color = TechPalette.Surface,
                border = BorderStroke(1.dp, TechPalette.BorderSubtle),
                shadowElevation = 16.dp,
            ) {
                Column {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .background(TechPalette.PrimaryGradient),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TechBrandEmblem(icon = Icons.Outlined.Campaign, size = 44.dp)
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            TechPillBadge(
                                text = "系统公告",
                                textColor = TechPalette.Primary,
                                containerColor = TechPalette.PrimaryTint,
                                dotColor = TechPalette.Cyan,
                            )
                            Text(
                                announcement.title,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = TechPalette.InkPrimary,
                            )
                        }
                    }
                    HorizontalDivider(color = TechPalette.BorderSubtle)
                    Text(
                        announcement.content,
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .heightIn(min = 120.dp, max = 360.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 22.dp, vertical = 20.dp),
                        style = MaterialTheme.typography.bodyLarge,
                        color = TechPalette.InkSecondary,
                    )
                    HorizontalDivider(color = TechPalette.BorderSubtle)
                    Box(modifier = Modifier.fillMaxWidth().padding(18.dp)) {
                        TechGradientButton(
                            enabled = remainingSeconds == 0,
                            onClick = onRead,
                            height = 48.dp,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                if (remainingSeconds == 0) {
                                    "已读并关闭"
                                } else {
                                    "已读并关闭（${remainingSeconds} 秒）"
                                },
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }
            }
        }
    }
}

private const val MINIMUM_READING_SECONDS = 10

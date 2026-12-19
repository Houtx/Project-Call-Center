package com.company.callcenter.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.company.callcenter.data.offline.OfflineImportBatch
import com.company.callcenter.data.offline.OfflineImportSource
import com.company.callcenter.offline.importing.SpreadsheetColumnPreview
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun OfflineImportScreen(
    state: OfflineImportUiState,
    importBatches: List<OfflineImportBatch>,
    onOpenSpreadsheet: (android.net.Uri) -> Unit,
    onSelectSheet: (String) -> Unit,
    onSelectPhoneColumn: (Int) -> Unit,
    onSkipHeaderChange: (Boolean) -> Unit,
    onRangeModeChange: (OfflineImportRangeMode) -> Unit,
    onStartRowChange: (String) -> Unit,
    onEndRowChange: (String) -> Unit,
    onConfirmSpreadsheet: () -> Unit,
    onPreviewPaste: (String) -> Unit,
    onConfirmPaste: () -> Unit,
    onReset: () -> Unit,
    onDeleteImport: (OfflineImportBatch) -> Unit,
) {
    var mode by remember {
        mutableIntStateOf(if (state is OfflineImportUiState.PastePreview) 1 else 0)
    }
    var pasteText by remember(state) {
        mutableStateOf((state as? OfflineImportUiState.PastePreview)?.source.orEmpty())
    }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(onOpenSpreadsheet)
    }
    val modeLocked = state !is OfflineImportUiState.Idle

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        TechSegmentedControl(
            options = listOf(0 to "Excel / CSV", 1 to "复制粘贴"),
            selected = mode,
            onSelect = { mode = it },
            enabled = !modeLocked,
        )
        if (modeLocked) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = TechPalette.PrimaryTint,
                border = BorderStroke(1.dp, TechPalette.PrimaryBorder),
            ) {
                Text(
                    when (state) {
                        is OfflineImportUiState.Spreadsheet,
                        OfflineImportUiState.Loading -> "正在处理已选择的表格；请先点击下方“重新选择”，再切换导入方式。"
                        is OfflineImportUiState.PastePreview ->
                            "正在预览粘贴内容；请先点击下方“重新选择”，再切换导入方式。"
                        is OfflineImportUiState.Completed -> "本次导入已完成；点击“继续导入”后可重新选择导入方式。"
                        OfflineImportUiState.Idle -> ""
                    },
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = TechPalette.PrimaryDark,
                )
            }
        }

        when (val importState = state) {
            OfflineImportUiState.Idle -> if (mode == 0) {
                SpreadsheetPicker {
                    // Android vendors assign inconsistent MIME types to CSV and spreadsheet files.
                    // The parser validates the actual file signature after selection.
                    filePicker.launch(arrayOf("*/*"))
                }
            } else {
                PasteEditor(pasteText, { pasteText = it }, { onPreviewPaste(pasteText) })
            }
            OfflineImportUiState.Loading -> {
                TechCard(
                    cornerRadius = 20.dp,
                    contentPadding = PaddingValues(horizontal = 24.dp, vertical = 32.dp),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(36.dp),
                            strokeWidth = 3.dp,
                            color = TechPalette.Primary,
                            trackColor = TechPalette.PrimaryTint,
                        )
                        Text(
                            "正在检查文件结构和生成预览…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TechPalette.InkSecondary,
                        )
                    }
                }
            }
            is OfflineImportUiState.Spreadsheet -> SpreadsheetSelection(
                state = importState,
                onSelectSheet = onSelectSheet,
                onSelectPhoneColumn = onSelectPhoneColumn,
                onSkipHeaderChange = onSkipHeaderChange,
                onRangeModeChange = onRangeModeChange,
                onStartRowChange = onStartRowChange,
                onEndRowChange = onEndRowChange,
                onConfirm = onConfirmSpreadsheet,
                onCancel = onReset,
            )
            is OfflineImportUiState.PastePreview -> {
                PasteEditor(pasteText, { pasteText = it }, { onPreviewPaste(pasteText) })
                ImportSummary(
                    valid = importState.parsed.validCount,
                    invalid = importState.parsed.invalidCount + importState.parsed.blankCount,
                    duplicates = importState.parsed.duplicateCount,
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TechSoftButton(
                        onClick = onReset,
                        height = 46.dp,
                        modifier = Modifier.weight(0.95f),
                    ) {
                        Text("重新选择", style = MaterialTheme.typography.labelLarge)
                    }
                    TechGradientButton(
                        onClick = onConfirmPaste,
                        enabled = pasteText == importState.source && importState.parsed.validCount > 0,
                        height = 46.dp,
                        modifier = Modifier.weight(1.25f),
                    ) {
                        Text("导入 ${importState.parsed.validCount} 个", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
            is OfflineImportUiState.Completed -> {
                TechCard(
                    cornerRadius = 22.dp,
                    contentPadding = PaddingValues(22.dp),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        TechIconBadge(
                            icon = Icons.Outlined.CheckCircle,
                            tint = TechPalette.Emerald,
                            containerColor = TechPalette.EmeraldTint,
                            size = 56.dp,
                            iconSize = 30.dp,
                        )
                        Text(
                            "导入完成",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = TechPalette.InkPrimary,
                        )
                        ImportSummary(
                            valid = importState.result.addedCount,
                            invalid = importState.result.invalidCount,
                            duplicates = importState.result.duplicateCount,
                            validLabel = "新增",
                        )
                        Spacer(Modifier.height(2.dp))
                        TechGradientButton(
                            onClick = onReset,
                            height = 48.dp,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("继续导入", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }
        ImportHistory(importBatches, onDeleteImport)
        Spacer(Modifier.height(4.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SpreadsheetPicker(onPick: () -> Unit) {
    TechCard(
        cornerRadius = 22.dp,
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 26.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TechBrandEmblem(icon = Icons.Outlined.Description, size = 56.dp)
            Text(
                "从手机选择表格",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = TechPalette.InkPrimary,
            )
            Text(
                "有无标题都可以，支持多工作表与任意列结构，选择后只需指定号码列。",
                style = MaterialTheme.typography.bodySmall,
                color = TechPalette.InkSecondary,
                textAlign = TextAlign.Center,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                listOf(".xlsx", ".xlsm", ".xls", ".csv", ".tsv").forEach { ext ->
                    TechPillBadge(
                        text = ext,
                        textColor = TechPalette.PrimaryDark,
                        containerColor = TechPalette.PrimaryTint,
                        borderColor = TechPalette.PrimaryBorder,
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            TechGradientButton(
                onClick = onPick,
                height = 48.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Outlined.FileOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("选择文件", style = MaterialTheme.typography.labelLarge)
            }
            Text(
                "不会执行文件中的宏 · 单文件最多 25 MiB、100,000 行",
                style = MaterialTheme.typography.labelSmall,
                color = TechPalette.InkTertiary,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun SpreadsheetSelection(
    state: OfflineImportUiState.Spreadsheet,
    onSelectSheet: (String) -> Unit,
    onSelectPhoneColumn: (Int) -> Unit,
    onSkipHeaderChange: (Boolean) -> Unit,
    onRangeModeChange: (OfflineImportRangeMode) -> Unit,
    onStartRowChange: (String) -> Unit,
    onEndRowChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    val phoneColumn = state.selectedSheet.columns.first { it.index == state.phoneColumnIndex }

    TechCard(
        cornerRadius = 20.dp,
        contentPadding = PaddingValues(18.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TechIconBadge(
                icon = Icons.Outlined.Description,
                tint = TechPalette.Primary,
                containerColor = TechPalette.PrimaryTint,
                size = 42.dp,
                iconSize = 22.dp,
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    state.session.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = TechPalette.InkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TechPillBadge(
                        text = state.session.preview.format.name,
                        textColor = TechPalette.PrimaryDark,
                        containerColor = TechPalette.PrimaryTint,
                    )
                    TechPillBadge(
                        text = "${state.session.preview.sheets.size} 个工作表",
                        textColor = TechPalette.InkSecondary,
                        containerColor = TechPalette.SurfaceSoft,
                        borderColor = TechPalette.BorderSubtle,
                    )
                }
            }
        }

        HorizontalDivider(color = TechPalette.BorderSubtle)

        if (state.session.preview.sheets.size > 1) {
            SelectorField(
                label = "工作表",
                value = state.selectedSheet.name,
                options = state.session.preview.sheets.map { it.id to it.name },
                onSelect = onSelectSheet,
            )
        }
        SelectorField(
            label = "手机号所在列",
            value = phoneColumn.displayLabel(),
            options = state.selectedSheet.columns.map { it.index to it.displayLabel() },
            onSelect = onSelectPhoneColumn,
        )

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            color = TechPalette.SurfaceSoft,
            border = BorderStroke(1.dp, TechPalette.BorderSubtle),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("第一行是标题", style = MaterialTheme.typography.titleSmall, color = TechPalette.InkPrimary)
                    Text(
                        "开启后，导入时会跳过第一行",
                        style = MaterialTheme.typography.bodySmall,
                        color = TechPalette.InkTertiary,
                    )
                }
                Switch(
                    checked = state.skipHeader,
                    onCheckedChange = onSkipHeaderChange,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = TechPalette.Primary,
                        uncheckedThumbColor = Color.White,
                        uncheckedTrackColor = TechPalette.BorderStrong,
                        uncheckedBorderColor = Color.Transparent,
                    ),
                )
            }
        }

        Text("导入范围", style = MaterialTheme.typography.titleSmall, color = TechPalette.InkPrimary)
        TechSegmentedControl(
            options = listOf(
                OfflineImportRangeMode.ALL to "全部数据",
                OfflineImportRangeMode.CUSTOM to "自定义范围",
            ),
            selected = state.rangeMode,
            onSelect = onRangeModeChange,
        )
        if (state.rangeMode == OfflineImportRangeMode.CUSTOM) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = state.startRowText,
                    onValueChange = onStartRowChange,
                    label = { Text("起始行") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = techOutlinedTextFieldColors(),
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = state.endRowText,
                    onValueChange = onEndRowChange,
                    label = { Text("结束行") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = techOutlinedTextFieldColors(),
                    modifier = Modifier.weight(1f),
                )
            }
            Text(
                "按表格中可见的实际行号计算，包含起始行和结束行；本表最后一行是 ${state.selectedSheet.lastRowNumber}。",
                style = MaterialTheme.typography.bodySmall,
                color = TechPalette.InkTertiary,
            )
        }
        state.rangeError?.let { error ->
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = TechPalette.RoseTint,
                border = BorderStroke(1.dp, TechPalette.RoseBorder),
            ) {
                Text(
                    error,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFF991B1B),
                )
            }
        }
    }

    SpreadsheetPreviewList(state, phoneColumn)

    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        TechSoftButton(
            onClick = onCancel,
            height = 46.dp,
            modifier = Modifier.weight(0.95f),
        ) { Text("重新选择", style = MaterialTheme.typography.labelLarge) }
        TechGradientButton(
            onClick = onConfirm,
            enabled = state.rangeError == null && !state.previewLoading,
            height = 46.dp,
            modifier = Modifier.weight(1.25f),
        ) { Text("确认导入", style = MaterialTheme.typography.labelLarge) }
    }
}

@Composable
private fun SpreadsheetPreviewList(
    state: OfflineImportUiState.Spreadsheet,
    phoneColumn: SpreadsheetColumnPreview,
) {
    TechCard(
        cornerRadius = 18.dp,
        contentPadding = PaddingValues(16.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("所选范围前 20 行预览", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(
                "只保留标准化后 11 位的号码，其余内容会过滤",
                style = MaterialTheme.typography.bodySmall,
                color = TechPalette.InkTertiary,
            )
        }
        if (state.previewLoading) {
            Row(
                Modifier.padding(vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(22.dp),
                    strokeWidth = 2.5.dp,
                    color = TechPalette.Primary,
                )
                Text("正在刷新范围预览…", style = MaterialTheme.typography.bodySmall, color = TechPalette.InkSecondary)
            }
        } else if (state.previewRows.isEmpty()) {
            Text(
                "所选范围没有可预览内容",
                modifier = Modifier.padding(vertical = 12.dp),
                style = MaterialTheme.typography.bodySmall,
                color = TechPalette.InkTertiary,
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
                state.previewRows.forEachIndexed { index, sample ->
                    val firstPhysicalRow = phoneColumn.previewRows.firstOrNull()?.rowNumber
                    val skippedAsHeader = state.skipHeader && sample.rowNumber == firstPhysicalRow
                    val valid = sample.normalizedPhone != null
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .width(42.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(TechPalette.SurfaceSoft)
                                .padding(vertical = 4.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                "#${sample.rowNumber}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                color = TechPalette.InkTertiary,
                            )
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                sample.rawValue.ifBlank { "（空白）" },
                                style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                                fontWeight = FontWeight.Medium,
                                color = TechPalette.InkPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                when {
                                    skippedAsHeader -> "跳过标题"
                                    valid -> "将导入 ${sample.normalizedPhone}"
                                    else -> "将过滤"
                                },
                                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                color = when {
                                    skippedAsHeader -> TechPalette.Slate
                                    valid -> TechPalette.Emerald
                                    else -> TechPalette.InkTertiary
                                },
                            )
                        }
                        when {
                            skippedAsHeader -> TechPillBadge("标题", TechPalette.Slate, TechPalette.SlateTint)
                            valid -> Icon(
                                Icons.Outlined.CheckCircle,
                                contentDescription = null,
                                tint = TechPalette.Emerald,
                                modifier = Modifier.size(20.dp),
                            )
                            else -> Icon(
                                Icons.Outlined.ErrorOutline,
                                contentDescription = null,
                                tint = TechPalette.Amber,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                    if (index != state.previewRows.lastIndex) {
                        HorizontalDivider(color = TechPalette.BorderSubtle)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ImportHistory(
    batches: List<OfflineImportBatch>,
    onDelete: (OfflineImportBatch) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp, start = 2.dp, end = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .width(3.5.dp)
                        .height(16.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(TechPalette.PrimaryGradient),
                )
                Text(
                    "导入历史",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = TechPalette.InkPrimary,
                )
            }
            if (batches.isNotEmpty()) {
                TechPillBadge(
                    text = "${batches.size} 批",
                    textColor = TechPalette.InkSecondary,
                    containerColor = TechPalette.Surface,
                    borderColor = TechPalette.BorderSubtle,
                )
            }
        }
        if (batches.isEmpty()) {
            TechEmptyState(
                icon = Icons.Outlined.Description,
                title = "暂无导入记录",
                detail = "通过表格或粘贴导入的批次会显示在这里",
            )
            return
        }
        batches.forEach { batch ->
            val isSpreadsheet = batch.source == OfflineImportSource.SPREADSHEET
            TechCard(
                cornerRadius = 16.dp,
                contentPadding = PaddingValues(14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    TechIconBadge(
                        icon = if (isSpreadsheet) Icons.Outlined.Description else Icons.Outlined.ContentPaste,
                        tint = if (isSpreadsheet) TechPalette.Primary else TechPalette.Cyan,
                        containerColor = if (isSpreadsheet) TechPalette.PrimaryTint else TechPalette.CyanTint,
                        size = 40.dp,
                        iconSize = 20.dp,
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            batch.displayName,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = TechPalette.InkPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            importBatchMetadata(batch),
                            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                            color = TechPalette.InkTertiary,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            TechPillBadge("新增 ${batch.addedCount}", TechPalette.Emerald, TechPalette.EmeraldTint)
                            if (batch.duplicateCount > 0) {
                                TechPillBadge("重复 ${batch.duplicateCount}", TechPalette.Amber, TechPalette.AmberTint)
                            }
                            if (batch.invalidCount > 0) {
                                TechPillBadge("无效 ${batch.invalidCount}", TechPalette.Rose, TechPalette.RoseTint)
                            }
                        }
                    }
                    Surface(
                        shape = CircleShape,
                        color = TechPalette.RoseTint,
                        border = BorderStroke(1.dp, TechPalette.RoseBorder),
                    ) {
                        IconButton(
                            onClick = { onDelete(batch) },
                            modifier = Modifier.size(34.dp),
                        ) {
                            Icon(
                                Icons.Outlined.DeleteOutline,
                                contentDescription = "删除本次导入",
                                tint = TechPalette.Rose,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun importBatchMetadata(batch: OfflineImportBatch): String {
    val source = if (batch.source == OfflineImportSource.SPREADSHEET) {
        listOfNotNull(batch.sheetName, batch.columnLetter?.let { "$it 列" }).joinToString(" · ")
    } else {
        "手动粘贴"
    }
    val range = if (batch.requestedStartRow != null && batch.requestedEndRow != null) {
        "第 ${batch.requestedStartRow}-${batch.requestedEndRow} 行"
    } else {
        "全部数据"
    }
    return "${importHistoryTimeFormatter.format(Instant.ofEpochMilli(batch.createdAt))} · $source · $range"
}

private val importHistoryTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
    .withZone(ZoneId.of("Asia/Shanghai"))

@Composable
private fun PasteEditor(
    value: String,
    onValueChange: (String) -> Unit,
    onPreview: () -> Unit,
) {
    TechCard(
        cornerRadius = 20.dp,
        contentPadding = PaddingValues(18.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            TechIconBadge(
                icon = Icons.Outlined.ContentPaste,
                tint = TechPalette.Primary,
                containerColor = TechPalette.PrimaryTint,
                size = 38.dp,
                iconSize = 20.dp,
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("粘贴手机号", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    "号码之间可用换行、Tab、逗号、分号或顿号分隔",
                    style = MaterialTheme.typography.bodySmall,
                    color = TechPalette.InkTertiary,
                )
            }
        }
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            label = { Text("号码列表") },
            placeholder = { Text("13800138000\n13900139000") },
            minLines = 7,
            maxLines = 14,
            shape = RoundedCornerShape(14.dp),
            colors = techOutlinedTextFieldColors(),
            modifier = Modifier.fillMaxWidth(),
        )
        TechGradientButton(
            onClick = onPreview,
            enabled = value.isNotBlank(),
            height = 46.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("检查并预览", style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun ImportSummary(
    valid: Int,
    invalid: Int,
    duplicates: Int,
    validLabel: String = "有效",
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SummaryMetricTile(
            label = validLabel,
            value = valid,
            accentColor = TechPalette.Emerald,
            containerColor = TechPalette.EmeraldTint,
            borderColor = TechPalette.EmeraldBorder,
            modifier = Modifier.weight(1f),
        )
        SummaryMetricTile(
            label = "无效/空白",
            value = invalid,
            accentColor = TechPalette.Rose,
            containerColor = TechPalette.RoseTint,
            borderColor = TechPalette.RoseBorder,
            modifier = Modifier.weight(1f),
        )
        SummaryMetricTile(
            label = "重复",
            value = duplicates,
            accentColor = TechPalette.Amber,
            containerColor = TechPalette.AmberTint,
            borderColor = TechPalette.AmberBorder,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun SummaryMetricTile(
    label: String,
    value: Int,
    accentColor: Color,
    containerColor: Color,
    borderColor: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                value.toString(),
                style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.Bold,
                color = accentColor,
            )
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                color = TechPalette.InkSecondary,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> SelectorField(
    label: String,
    value: String,
    options: List<Pair<T, String>>,
    onSelect: (T) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
        OutlinedTextField(
            value = value,
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            shape = RoundedCornerShape(12.dp),
            colors = techOutlinedTextFieldColors(),
            modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { (key, optionLabel) ->
                DropdownMenuItem(
                    text = { Text(optionLabel) },
                    onClick = {
                        expanded = false
                        onSelect(key)
                    },
                )
            }
        }
    }
}

private fun SpreadsheetColumnPreview.displayLabel(): String =
    listOfNotNull(letter, header?.takeIf(String::isNotBlank)).joinToString(" · ")

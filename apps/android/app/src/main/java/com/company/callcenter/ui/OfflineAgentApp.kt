package com.company.callcenter.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.company.callcenter.BuildConfig
import com.company.callcenter.data.offline.OfflineAllCallStatus
import com.company.callcenter.data.offline.OfflineCallRecord
import com.company.callcenter.data.offline.OfflineCallResult
import com.company.callcenter.data.offline.OfflineContact
import com.company.callcenter.data.offline.OfflineContactState
import com.company.callcenter.data.offline.OfflineMissedDateFilter
import com.company.callcenter.data.offline.OfflineMissedDatePreset
import com.company.callcenter.data.offline.OfflineTaskFilter
import com.company.callcenter.telephony.SimDialMode
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun OfflineAgentApp(
    viewModel: OfflineViewModel,
    permissionsGranted: Boolean,
    requestPermissions: () -> Unit,
    locationPermissionStatus: LocationPermissionStatus,
    requestLocationPermission: () -> Unit,
    telemetryAvailable: Boolean,
    telemetryEnabled: Boolean,
    onTelemetryEnabledChange: (Boolean) -> Unit,
    onCheckForUpdate: () -> Unit,
    onUseOnline: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    TechAppCanvas {
        when {
            !state.configured -> OfflinePasswordSetupScreen(
                loading = state.loading,
                error = state.error,
                onCreate = viewModel::createPassword,
                onUseOnline = onUseOnline,
            )
            !state.unlocked -> OfflineUnlockScreen(
                loading = state.loading,
                error = state.error,
                retryAfterSeconds = state.unlockRetryAfterSeconds,
                onUnlock = viewModel::unlock,
                onUseOnline = onUseOnline,
            )
            else -> OfflineMainScreen(
                state = state,
                permissionsGranted = permissionsGranted,
                requestPermissions = requestPermissions,
                locationPermissionStatus = locationPermissionStatus,
                requestLocationPermission = requestLocationPermission,
                telemetryAvailable = telemetryAvailable,
                telemetryEnabled = telemetryEnabled,
                onTelemetryEnabledChange = onTelemetryEnabledChange,
                viewModel = viewModel,
                onCheckForUpdate = onCheckForUpdate,
                onUseOnline = onUseOnline,
            )
        }
        if (state.loading) BlockingLoadingOverlay(state.loadingMessage, state.loadingProgress)
    }
}

@Composable
private fun OfflinePasswordSetupScreen(
    loading: Boolean,
    error: String?,
    onCreate: (String, String) -> Unit,
    onUseOnline: () -> Unit,
) {
    var password by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    val canCreate = password.length >= 6 && confirmation.isNotEmpty() && !loading

    AccessScreenContainer(
        title = "设置离线数据密码",
        subtitle = "密码用于每次打开离线模式时解锁本机客户与通话数据。",
        onUseOnline = onUseOnline,
        onlineSwitchEnabled = !loading,
    ) {
        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text("离线密码") },
            leadingIcon = { Icon(Icons.Outlined.Lock, contentDescription = null, tint = TechPalette.InkSecondary) },
            supportingText = { Text("至少 6 位；忘记后只能清空 APP 数据", color = TechPalette.InkTertiary) },
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Next),
            singleLine = true,
            enabled = !loading,
            shape = RoundedCornerShape(12.dp),
            colors = techOutlinedTextFieldColors(),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = confirmation,
            onValueChange = { confirmation = it },
            label = { Text("再次输入密码") },
            leadingIcon = { Icon(Icons.Outlined.Lock, contentDescription = null, tint = TechPalette.InkSecondary) },
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = {
                if (canCreate) onCreate(password, confirmation)
            }),
            singleLine = true,
            enabled = !loading,
            shape = RoundedCornerShape(12.dp),
            colors = techOutlinedTextFieldColors(),
            modifier = Modifier.fillMaxWidth(),
        )
        error?.let { AccessErrorNotice(it) }
        Spacer(Modifier.height(2.dp))
        TechGradientButton(
            onClick = { onCreate(password, confirmation) },
            enabled = canCreate,
            height = 50.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("创建密码并进入", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun OfflineUnlockScreen(
    loading: Boolean,
    error: String?,
    retryAfterSeconds: Long,
    onUnlock: (String) -> Unit,
    onUseOnline: () -> Unit,
) {
    var password by remember { mutableStateOf("") }
    val canUnlock = password.isNotEmpty() && retryAfterSeconds == 0L && !loading

    AccessScreenContainer(
        title = "解锁离线数据",
        subtitle = "离线客户、完整号码和通话记录仅加密保存在这台手机。",
        onUseOnline = onUseOnline,
        onlineSwitchEnabled = !loading,
    ) {
        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text("离线密码") },
            leadingIcon = { Icon(Icons.Outlined.Lock, contentDescription = null, tint = TechPalette.InkSecondary) },
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = {
                if (canUnlock) onUnlock(password)
            }),
            singleLine = true,
            enabled = !loading,
            shape = RoundedCornerShape(12.dp),
            colors = techOutlinedTextFieldColors(),
            modifier = Modifier.fillMaxWidth(),
        )
        error?.let { AccessErrorNotice(it) }
        Spacer(Modifier.height(2.dp))
        TechGradientButton(
            onClick = { onUnlock(password) },
            enabled = canUnlock,
            height = 50.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                if (retryAfterSeconds > 0L) "请稍候 (${retryAfterSeconds}s)" else "解锁",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun AccessErrorNotice(message: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = TechPalette.RoseTint,
        border = BorderStroke(1.dp, TechPalette.RoseBorder),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                Icons.Outlined.ErrorOutline,
                contentDescription = null,
                tint = TechPalette.Rose,
                modifier = Modifier.size(18.dp),
            )
            Text(message, style = MaterialTheme.typography.bodySmall, color = Color(0xFF991B1B))
        }
    }
}

@Composable
private fun AccessScreenContainer(
    title: String,
    subtitle: String,
    onUseOnline: () -> Unit,
    onlineSwitchEnabled: Boolean,
    content: @Composable ColumnScope.() -> Unit,
) {
    Box(
        Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 20.dp, vertical = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    TechBrandEmblem(
                        icon = Icons.Outlined.Lock,
                        size = 54.dp,
                        brush = TechPalette.OfflineHeroGradient,
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        TechPillBadge(
                            text = "本地加密",
                            textColor = TechPalette.Emerald,
                            containerColor = TechPalette.EmeraldTint,
                            dotColor = TechPalette.Emerald,
                        )
                        Text(
                            title,
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                            color = TechPalette.InkPrimary,
                        )
                    }
                }
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = TechPalette.InkSecondary)
            }

            TechCard(
                cornerRadius = 22.dp,
                contentPadding = PaddingValues(20.dp),
                content = content,
            )

            TechSoftButton(
                onClick = onUseOnline,
                enabled = onlineSwitchEnabled,
                height = 48.dp,
                containerColor = TechPalette.Surface,
                contentColor = TechPalette.InkPrimary,
                borderColor = TechPalette.BorderStrong,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("改用在线模式", fontWeight = FontWeight.Medium)
            }
        }
    }
}

@Composable
private fun OfflineMainScreen(
    state: OfflineUiState,
    permissionsGranted: Boolean,
    requestPermissions: () -> Unit,
    locationPermissionStatus: LocationPermissionStatus,
    requestLocationPermission: () -> Unit,
    telemetryAvailable: Boolean,
    telemetryEnabled: Boolean,
    onTelemetryEnabledChange: (Boolean) -> Unit,
    viewModel: OfflineViewModel,
    onCheckForUpdate: () -> Unit,
    onUseOnline: () -> Unit,
) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var showRecoveryConfirmation by remember { mutableStateOf(false) }
    val snackbars = remember { SnackbarHostState() }
    var showPasswordDialog by remember { mutableStateOf(false) }

    LaunchedEffect(tab) {
        viewModel.setAutoDialTaskScreenVisible(tab == 0)
    }
    DisposableEffect(viewModel) {
        onDispose { viewModel.setAutoDialTaskScreenVisible(false) }
    }

    LaunchedEffect(state.error, state.message) {
        (state.error ?: state.message)?.let {
            snackbars.showSnackbar(it)
            viewModel.clearError()
            viewModel.clearMessage()
        }
    }
    if (showRecoveryConfirmation) {
        PendingCallRecoveryDialog(
            onDismiss = { showRecoveryConfirmation = false },
            onConfirm = {
                showRecoveryConfirmation = false
                viewModel.forceRecoverPendingCalls()
            },
        )
    }
    state.revealedPhone?.let { phone ->
        TechRevealedPhoneDialog(
            phone = phone,
            onDismiss = viewModel::dismissPhone,
        )
    }
    state.cleanupConfirmation?.let { cleanup ->
        AlertDialog(
            onDismissRequest = viewModel::cancelCleanup,
            shape = RoundedCornerShape(22.dp),
            containerColor = TechPalette.Surface,
            icon = {
                TechIconBadge(
                    icon = Icons.Outlined.DeleteOutline,
                    tint = TechPalette.Rose,
                    containerColor = TechPalette.RoseTint,
                    size = 44.dp,
                )
            },
            title = { Text("清理 ${cleanup.days} 天前数据", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "将删除 ${cleanup.contactCount} 条已完成联系人及其通话明细。此操作无法恢复。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TechPalette.InkSecondary,
                )
            },
            confirmButton = {
                Button(
                    onClick = viewModel::confirmCleanup,
                    enabled = cleanup.contactCount > 0,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = TechPalette.Rose,
                        contentColor = Color.White,
                    ),
                ) { Text("确认清理") }
            },
            dismissButton = {
                TextButton(onClick = viewModel::cancelCleanup) { Text("取消") }
            },
        )
    }
    state.importDeleteConfirmation?.let { deletion ->
        AlertDialog(
            onDismissRequest = viewModel::cancelDeleteImport,
            shape = RoundedCornerShape(22.dp),
            containerColor = TechPalette.Surface,
            icon = {
                TechIconBadge(
                    icon = Icons.Outlined.DeleteOutline,
                    tint = TechPalette.Rose,
                    containerColor = TechPalette.RoseTint,
                    size = 44.dp,
                )
            },
            title = { Text("删除导入记录", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "将删除“${deletion.displayName}”本次导入的 ${deletion.contactCount} 条现存客户及关联通话记录。" +
                        "重复或无效数据不会影响其他导入。此操作无法恢复。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TechPalette.InkSecondary,
                )
            },
            confirmButton = {
                Button(
                    onClick = viewModel::confirmDeleteImport,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = TechPalette.Rose,
                        contentColor = Color.White,
                    ),
                ) { Text("确认删除") }
            },
            dismissButton = {
                TextButton(onClick = viewModel::cancelDeleteImport) { Text("取消") }
            },
        )
    }
    if (showPasswordDialog) {
        ChangePasswordDialog(
            loading = state.loading,
            onDismiss = { showPasswordDialog = false },
            onConfirm = { current, next, confirmation, onError ->
                viewModel.changePassword(
                    currentPassword = current,
                    newPassword = next,
                    confirmation = confirmation,
                    onError = onError,
                    onSuccess = { showPasswordDialog = false },
                )
            },
        )
    }

    val titles = listOf("离线待呼", "导入数据", "通话记录", "外呼统计", "我的")
    val navItems = remember {
        listOf(
            TechNavItem("任务", Icons.Filled.Call, Icons.Outlined.Call, 0),
            TechNavItem("导入", Icons.Filled.FileUpload, Icons.Outlined.FileUpload, 1),
            TechNavItem("记录", Icons.Filled.History, Icons.Outlined.History, 2),
            TechNavItem("统计", Icons.Filled.BarChart, Icons.Outlined.BarChart, 3),
            TechNavItem("我的", Icons.Filled.AccountCircle, Icons.Outlined.AccountCircle, 4),
        )
    }

    Scaffold(
        containerColor = Color.Transparent,
        snackbarHost = { SnackbarHost(snackbars) },
        topBar = {
            TechTopBar(
                title = titles[tab],
                modeBadge = "本地加密",
                modeBadgeColor = TechPalette.Emerald,
                modeBadgeContainer = TechPalette.EmeraldTint,
                actions = {
                    if (tab == 0) {
                        val recoverEnabled = state.hasPendingCall && !state.loading
                        TechSoftButton(
                            onClick = { showRecoveryConfirmation = true },
                            enabled = recoverEnabled,
                            height = 34.dp,
                            containerColor = if (recoverEnabled) TechPalette.AmberTint else TechPalette.SurfaceSoft,
                            contentColor = if (recoverEnabled) TechPalette.Amber else TechPalette.InkTertiary,
                            borderColor = if (recoverEnabled) TechPalette.AmberBorder else TechPalette.BorderSubtle,
                        ) {
                            Icon(
                                Icons.Outlined.RestartAlt,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text("强制恢复", style = MaterialTheme.typography.labelMedium)
                        }
                        Spacer(Modifier.width(4.dp))
                        IconButton(
                            onClick = viewModel::refresh,
                            enabled = !state.loading && !state.autoDial.enabled,
                        ) {
                            Icon(Icons.Outlined.Refresh, contentDescription = "刷新")
                        }
                    }
                },
            )
        },
        bottomBar = {
            TechBottomNavBar(
                items = navItems,
                selectedIndex = tab,
                onSelect = { index ->
                    if (tab == 1 && index != 1) viewModel.resetImport()
                    tab = index
                },
            )
        },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when (tab) {
                0 -> OfflineTaskList(state, permissionsGranted, requestPermissions, viewModel)
                1 -> OfflineImportScreen(
                    state = state.importState,
                    importBatches = state.importBatches,
                    onOpenSpreadsheet = viewModel::openSpreadsheet,
                    onSelectSheet = viewModel::selectImportSheet,
                    onSelectPhoneColumn = viewModel::selectPhoneColumn,
                    onSkipHeaderChange = viewModel::setImportSkipsHeader,
                    onRangeModeChange = viewModel::setImportRangeMode,
                    onStartRowChange = viewModel::setImportStartRow,
                    onEndRowChange = viewModel::setImportEndRow,
                    onConfirmSpreadsheet = viewModel::confirmSpreadsheetImport,
                    onPreviewPaste = viewModel::previewPaste,
                    onConfirmPaste = viewModel::confirmPasteImport,
                    onReset = viewModel::resetImport,
                    onDeleteImport = viewModel::requestDeleteImport,
                )
                2 -> OfflineHistoryList(state.history, viewModel::revealHistoryPhone)
                3 -> CallStatisticsScreen(state.statistics, state.statisticsRange, viewModel::setStatisticsRange)
                else -> OfflineAccountScreen(
                    state = state,
                    permissionsGranted = permissionsGranted,
                    requestPermissions = requestPermissions,
                    locationPermissionStatus = locationPermissionStatus,
                    requestLocationPermission = requestLocationPermission,
                    onSimModeChange = viewModel::setSimDialMode,
                    onMaximumAttemptsChange = viewModel::setMaximumAttempts,
                    onAutoDialDelayChange = viewModel::setAutoDialDelaySeconds,
                    onCleanup = viewModel::requestCleanup,
                    onChangePassword = { showPasswordDialog = true },
                    onLock = viewModel::lock,
                    telemetryAvailable = telemetryAvailable,
                    telemetryEnabled = telemetryEnabled,
                    onTelemetryEnabledChange = onTelemetryEnabledChange,
                    onCheckForUpdate = onCheckForUpdate,
                    onUseOnline = onUseOnline,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OfflineTaskList(
    state: OfflineUiState,
    permissionsGranted: Boolean,
    requestPermissions: () -> Unit,
    viewModel: OfflineViewModel,
) {
    var customDateTarget by remember { mutableStateOf<OfflineTaskFilter?>(null) }
    var customDateField by remember { mutableStateOf<CustomDateField?>(null) }
    var customStartDateMillis by remember { mutableStateOf<Long?>(null) }
    var customEndDateMillis by remember { mutableStateOf<Long?>(null) }
    var phoneQuery by remember(state.allTaskFilter.phoneQuery) { mutableStateOf(state.allTaskFilter.phoneQuery) }

    fun openCustomDateRange(target: OfflineTaskFilter) {
        customDateTarget = target
        customStartDateMillis = null
        customEndDateMillis = null
        customDateField = CustomDateField.START
    }

    customDateField?.let { field ->
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = when (field) {
                CustomDateField.START -> customStartDateMillis
                CustomDateField.END -> customEndDateMillis ?: customStartDateMillis
            },
        )
        DatePickerDialog(
            onDismissRequest = {
                customDateField = null
                if (customStartDateMillis == null) customDateTarget = null
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val selected = pickerState.selectedDateMillis ?: return@TextButton
                        if (field == CustomDateField.START) {
                            customStartDateMillis = selected
                            if (customEndDateMillis?.let { it < selected } == true) {
                                customEndDateMillis = null
                            }
                            customDateField = CustomDateField.END
                        } else {
                            customEndDateMillis = selected
                            customDateField = null
                        }
                    },
                    enabled = pickerState.selectedDateMillis != null,
                ) { Text(if (field == CustomDateField.START) "下一步" else "确定") }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        customDateField = null
                        if (customStartDateMillis == null) customDateTarget = null
                    },
                ) { Text("取消") }
            },
        ) {
            DatePicker(
                state = pickerState,
                title = {
                    Text(
                        if (field == CustomDateField.START) "选择开始日期" else "选择结束日期",
                        modifier = Modifier.padding(start = 24.dp, top = 16.dp),
                    )
                },
                showModeToggle = false,
            )
        }
    }
    if (customDateTarget != null && customDateField == null) {
        val start = customStartDateMillis
        val end = customEndDateMillis
        val rangeValid = start != null && end != null && end >= start
        AlertDialog(
            onDismissRequest = { customDateTarget = null },
            shape = RoundedCornerShape(22.dp),
            containerColor = TechPalette.Surface,
            icon = {
                TechIconBadge(
                    icon = Icons.Outlined.CalendarMonth,
                    tint = TechPalette.Primary,
                    containerColor = TechPalette.PrimaryTint,
                    size = 44.dp,
                )
            },
            title = {
                Text(
                    if (customDateTarget == OfflineTaskFilter.ALL) "选择创建日期" else "选择未接通日期",
                    fontWeight = FontWeight.Bold,
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    CustomDateButton("开始日期", start) { customDateField = CustomDateField.START }
                    CustomDateButton("结束日期", end) { customDateField = CustomDateField.END }
                    if (start != null && end != null && end < start) {
                        Text(
                            "结束日期不能早于开始日期",
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val selectedStart = start ?: return@Button
                        val selectedEnd = end ?: return@Button
                        if (customDateTarget == OfflineTaskFilter.ALL) {
                            viewModel.setCustomAllCreatedDateRange(selectedStart, selectedEnd)
                        } else {
                            viewModel.setCustomMissedDateRange(selectedStart, selectedEnd)
                        }
                        customDateTarget = null
                    },
                    enabled = rangeValid,
                    shape = RoundedCornerShape(10.dp),
                ) { Text("应用") }
            },
            dismissButton = { TextButton(onClick = { customDateTarget = null }) { Text("取消") } },
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            AutoDialBanner(
                state = state.autoDial,
                canEnable = permissionsGranted && state.simDial.canDial && !state.loading,
                onEnabledChange = viewModel::setAutoDialEnabled,
            )
        }
        item {
            val label = when (state.taskFilter) {
                OfflineTaskFilter.PENDING -> "待呼"
                OfflineTaskFilter.NOT_CONNECTED -> "未接通"
                OfflineTaskFilter.ALL -> "全部"
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        "${label}列表",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = TechPalette.InkPrimary,
                    )
                    Text(
                        "当前滚动显示前 ${minOf(state.taskContacts.size, 100)} 条，完成一条后自动补充",
                        style = MaterialTheme.typography.bodySmall,
                        color = TechPalette.InkTertiary,
                    )
                }
                Spacer(Modifier.width(8.dp))
                TechPillBadge(
                    text = "共 ${state.taskTotalCount} 条",
                    textColor = TechPalette.PrimaryDark,
                    containerColor = TechPalette.PrimaryTint,
                    borderColor = TechPalette.PrimaryBorder,
                )
            }
        }
        item {
            TechSegmentedControl(
                options = listOf(
                    OfflineTaskFilter.PENDING to "待呼",
                    OfflineTaskFilter.NOT_CONNECTED to "未接通",
                    OfflineTaskFilter.ALL to "全部",
                ),
                selected = state.taskFilter,
                onSelect = viewModel::setTaskFilter,
            )
        }
        if (state.taskFilter == OfflineTaskFilter.NOT_CONNECTED) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            OfflineMissedDatePreset.ALL to "全部时间",
                            OfflineMissedDatePreset.THIS_WEEK to "本周",
                            OfflineMissedDatePreset.CUSTOM to "自定义",
                        ).forEach { (preset, label) ->
                            val selected = state.missedDateFilter.preset == preset
                            TechSoftButton(
                                onClick = {
                                    if (preset == OfflineMissedDatePreset.CUSTOM) {
                                        openCustomDateRange(OfflineTaskFilter.NOT_CONNECTED)
                                    } else {
                                        viewModel.setMissedDatePreset(preset)
                                    }
                                },
                                height = 38.dp,
                                containerColor = if (selected) TechPalette.PrimaryTint else TechPalette.Surface,
                                contentColor = if (selected) TechPalette.PrimaryDark else TechPalette.InkSecondary,
                                borderColor = if (selected) TechPalette.PrimaryBorder else TechPalette.BorderSubtle,
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(
                                    label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                )
                            }
                        }
                    }
                    if (state.missedDateFilter.preset != OfflineMissedDatePreset.ALL) {
                        TechPillBadge(
                            text = missedDateFilterLabel(state.missedDateFilter),
                            textColor = TechPalette.PrimaryDark,
                            containerColor = TechPalette.PrimaryTint,
                            borderColor = TechPalette.PrimaryBorder,
                        )
                    }
                }
            }
        }
        if (state.taskFilter == OfflineTaskFilter.ALL) {
            item {
                AllTaskFilters(
                    state = state,
                    phoneQuery = phoneQuery,
                    onPhoneQueryChange = { phoneQuery = it.filter(Char::isDigit).take(11) },
                    onSearch = { viewModel.applyAllPhoneQuery(phoneQuery) },
                    onStatusChange = viewModel::setAllCallStatus,
                    onImportBatchChange = viewModel::setAllImportBatch,
                    onDatePresetChange = { preset ->
                        if (preset == OfflineMissedDatePreset.CUSTOM) {
                            openCustomDateRange(OfflineTaskFilter.ALL)
                        } else {
                            viewModel.setAllCreatedDatePreset(preset)
                        }
                    },
                    onReset = {
                        phoneQuery = ""
                        viewModel.resetAllTaskFilters()
                    },
                )
            }
        }
        if (!permissionsGranted) {
            item {
                TechPermissionBanner(
                    detail = "外呼与通话记录权限未就绪，授权后才能拨号并采集时长",
                    onGrant = requestPermissions,
                )
            }
        } else if (!state.simDial.canDial) {
            item { TechMissingSimBanner() }
        } else if (state.simDial.systemManagedRouting) {
            item { TechSystemManagedSimBanner() }
        }
        if (state.taskContacts.isEmpty()) {
            item {
                TechEmptyState(
                    icon = Icons.Outlined.Call,
                    title = "暂无符合条件的数据",
                    detail = "可在“导入”中添加手机号",
                )
            }
        }
        items(state.taskContacts, key = OfflineContact::id) { contact ->
            OfflineContactCard(
                contact = contact,
                maximumAttempts = state.maximumAttempts,
                interactionEnabled = !state.autoDial.enabled,
                callEnabled = !state.autoDial.enabled && !state.loading && permissionsGranted &&
                    state.simDial.canDial &&
                    !state.hasPendingCall && contact.state != OfflineContactState.CONNECTED &&
                    contact.state != OfflineContactState.COLLECTING && contact.attemptCount < state.maximumAttempts,
                onReveal = { viewModel.revealPhone(contact.id) },
                onCall = { viewModel.call(contact.id) },
            )
        }
    }
}

@Composable
private fun AllTaskFilters(
    state: OfflineUiState,
    phoneQuery: String,
    onPhoneQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    onStatusChange: (OfflineAllCallStatus) -> Unit,
    onImportBatchChange: (String?) -> Unit,
    onDatePresetChange: (OfflineMissedDatePreset) -> Unit,
    onReset: () -> Unit,
) {
    var statusMenuOpen by remember { mutableStateOf(false) }
    var batchMenuOpen by remember { mutableStateOf(false) }
    TechCard(
        cornerRadius = 18.dp,
        contentPadding = PaddingValues(16.dp),
    ) {
        Text("筛选全部任务", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        OutlinedTextField(
            value = phoneQuery,
            onValueChange = onPhoneQueryChange,
            label = { Text("号码搜索") },
            supportingText = { Text("完整 11 位号码，或输入前 3 位/后 4 位", color = TechPalette.InkTertiary) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSearch() }),
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            colors = techOutlinedTextFieldColors(),
            trailingIcon = {
                IconButton(onClick = onSearch) {
                    Icon(Icons.Outlined.Search, contentDescription = "查询号码", tint = TechPalette.Primary)
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )
        Box {
            TechSoftButton(
                onClick = { statusMenuOpen = true },
                height = 44.dp,
                containerColor = TechPalette.SurfaceSoft,
                borderColor = TechPalette.BorderStrong,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "呼叫状态：${allCallStatusLabel(state.allTaskFilter.callStatus)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TechPalette.InkPrimary,
                    )
                    Icon(
                        Icons.Outlined.KeyboardArrowDown,
                        contentDescription = null,
                        tint = TechPalette.InkSecondary,
                    )
                }
            }
            DropdownMenu(expanded = statusMenuOpen, onDismissRequest = { statusMenuOpen = false }) {
                OfflineAllCallStatus.entries.forEach { status ->
                    DropdownMenuItem(
                        text = { Text(allCallStatusLabel(status)) },
                        onClick = {
                            statusMenuOpen = false
                            onStatusChange(status)
                        },
                    )
                }
            }
        }
        Box {
            val selectedBatch = state.importBatches.firstOrNull { it.id == state.allTaskFilter.importBatchId }
            TechSoftButton(
                onClick = { batchMenuOpen = true },
                height = 44.dp,
                containerColor = TechPalette.SurfaceSoft,
                borderColor = TechPalette.BorderStrong,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "导入记录：${selectedBatch?.displayName ?: "全部记录"}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TechPalette.InkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        Icons.Outlined.KeyboardArrowDown,
                        contentDescription = null,
                        tint = TechPalette.InkSecondary,
                    )
                }
            }
            DropdownMenu(expanded = batchMenuOpen, onDismissRequest = { batchMenuOpen = false }) {
                DropdownMenuItem(
                    text = { Text("全部导入记录") },
                    onClick = {
                        batchMenuOpen = false
                        onImportBatchChange(null)
                    },
                )
                state.importBatches.forEach { batch ->
                    DropdownMenuItem(
                        text = { Text("${offlineFormatTime(batch.createdAt)} · ${batch.displayName}") },
                        onClick = {
                            batchMenuOpen = false
                            onImportBatchChange(batch.id)
                        },
                    )
                }
            }
        }
        Text("创建日期", style = MaterialTheme.typography.labelMedium, color = TechPalette.InkSecondary)
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf(
                OfflineMissedDatePreset.ALL to "全部时间",
                OfflineMissedDatePreset.THIS_WEEK to "本周导入",
                OfflineMissedDatePreset.CUSTOM to "自定义",
            ).forEach { (preset, label) ->
                val selected = state.allTaskFilter.createdDateFilter.preset == preset
                TechSoftButton(
                    onClick = { onDatePresetChange(preset) },
                    height = 38.dp,
                    containerColor = if (selected) TechPalette.PrimaryTint else TechPalette.SurfaceSoft,
                    contentColor = if (selected) TechPalette.PrimaryDark else TechPalette.InkSecondary,
                    borderColor = if (selected) TechPalette.PrimaryBorder else TechPalette.BorderSubtle,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                    )
                }
            }
        }
        if (state.allTaskFilter.createdDateFilter.preset != OfflineMissedDatePreset.ALL) {
            SelectedDateRange(
                title = if (state.allTaskFilter.createdDateFilter.preset == OfflineMissedDatePreset.THIS_WEEK) {
                    "本周导入"
                } else {
                    "已选创建日期"
                },
                filter = state.allTaskFilter.createdDateFilter,
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TechSoftButton(
                onClick = onReset,
                height = 42.dp,
                modifier = Modifier.weight(1f),
            ) { Text("重置", style = MaterialTheme.typography.labelLarge) }
            TechGradientButton(
                onClick = onSearch,
                height = 42.dp,
                modifier = Modifier.weight(1.2f),
            ) { Text("查询", style = MaterialTheme.typography.labelLarge) }
        }
    }
}

private enum class CustomDateField { START, END }

@Composable
private fun CustomDateButton(label: String, value: Long?, onClick: () -> Unit) {
    TechSoftButton(
        onClick = onClick,
        height = 56.dp,
        containerColor = TechPalette.SurfaceSoft,
        borderColor = TechPalette.BorderStrong,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Icon(Icons.Outlined.CalendarMonth, contentDescription = null, tint = TechPalette.Primary)
        Column(
            modifier = Modifier.weight(1f).padding(start = 12.dp),
            horizontalAlignment = Alignment.Start,
        ) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = TechPalette.InkTertiary)
            Text(
                value?.let(::offlineFormatDate) ?: "请选择日期",
                style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.SemiBold,
                color = if (value != null) TechPalette.InkPrimary else TechPalette.InkTertiary,
            )
        }
    }
}

@Composable
private fun SelectedDateRange(
    title: String,
    filter: OfflineMissedDateFilter,
) {
    val start = filter.startMillis?.let(::offlineFormatDate).orEmpty()
    val end = filter.endExclusiveMillis?.minus(1)?.let(::offlineFormatDate).orEmpty()
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = TechPalette.PrimaryTint,
        border = BorderStroke(1.dp, TechPalette.PrimaryBorder),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(title, style = MaterialTheme.typography.labelMedium, color = TechPalette.PrimaryDark)
            Text(
                "$start 至 $end",
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.Medium,
                color = TechPalette.InkPrimary,
            )
        }
    }
}

@Composable
private fun OfflineContactCard(
    contact: OfflineContact,
    maximumAttempts: Int,
    interactionEnabled: Boolean,
    callEnabled: Boolean,
    onReveal: () -> Unit,
    onCall: () -> Unit,
) {
    val (badgeLabel, badgeTextColor, badgeBg, badgeBorder) = when (contact.state) {
        OfflineContactState.READY -> Quad("未外呼", TechPalette.Primary, TechPalette.PrimaryTint, TechPalette.PrimaryBorder)
        OfflineContactState.COLLECTING -> Quad("采集中", TechPalette.Cyan, TechPalette.CyanTint, TechPalette.PrimaryBorder)
        OfflineContactState.RETRY -> Quad("可重拨", TechPalette.Amber, TechPalette.AmberTint, TechPalette.AmberBorder)
        OfflineContactState.CONNECTED -> Quad("已接通", TechPalette.Emerald, TechPalette.EmeraldTint, TechPalette.EmeraldBorder)
        OfflineContactState.EXHAUSTED -> Quad("已达上限", TechPalette.Slate, TechPalette.SlateTint, TechPalette.SlateBorder)
    }

    TechCard(
        cornerRadius = 18.dp,
        contentPadding = PaddingValues(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = contact.name,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = TechPalette.InkPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(end = 8.dp),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                TechPillBadge(
                    text = badgeLabel,
                    textColor = badgeTextColor,
                    containerColor = badgeBg,
                    borderColor = badgeBorder,
                    dotColor = badgeTextColor,
                )
                TechPillBadge(
                    text = "${contact.attemptCount}/$maximumAttempts 次",
                    textColor = TechPalette.InkSecondary,
                    containerColor = TechPalette.SurfaceSoft,
                    borderColor = TechPalette.BorderSubtle,
                )
            }
        }

        Text(
            text = contact.phoneMasked,
            style = MaterialTheme.typography.headlineSmall.copy(
                letterSpacing = 0.6.sp,
                fontFeatureSettings = "tnum",
            ),
            fontWeight = FontWeight.Bold,
            color = TechPalette.InkPrimary,
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = offlineStateLabel(contact),
                style = MaterialTheme.typography.bodySmall,
                color = TechPalette.InkSecondary,
            )
            Text(
                text = "导入 ${offlineFormatTime(contact.importedAt)}",
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                color = TechPalette.InkTertiary,
            )
        }

        HorizontalDivider(color = TechPalette.BorderSubtle)

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TechSoftButton(
                onClick = onReveal,
                enabled = interactionEnabled,
                height = 44.dp,
                containerColor = TechPalette.SurfaceSoft,
                contentColor = TechPalette.InkPrimary,
                borderColor = TechPalette.BorderStrong,
                modifier = Modifier.weight(0.95f),
            ) {
                Icon(Icons.Outlined.Visibility, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("查看", style = MaterialTheme.typography.labelLarge)
            }
            TechGradientButton(
                onClick = onCall,
                enabled = callEnabled,
                height = 44.dp,
                modifier = Modifier.weight(1.25f),
            ) {
                Icon(Icons.Outlined.Call, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("拨号", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

@Composable
private fun OfflineHistoryList(
    history: List<OfflineCallRecord>,
    onReveal: (String) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (history.isEmpty()) {
            item {
                TechEmptyState(
                    icon = Icons.Outlined.History,
                    title = "暂无通话记录",
                    detail = "完成外呼后记录会在本机生成",
                )
            }
        }
        items(history, key = OfflineCallRecord::attemptId) { call ->
            val connected = call.result == OfflineCallResult.CONNECTED
            val statusColor = when (call.result) {
                OfflineCallResult.CONNECTED -> TechPalette.Emerald
                OfflineCallResult.NOT_CONNECTED -> TechPalette.Amber
                OfflineCallResult.UNKNOWN -> TechPalette.Slate
            }
            val statusTint = when (call.result) {
                OfflineCallResult.CONNECTED -> TechPalette.EmeraldTint
                OfflineCallResult.NOT_CONNECTED -> TechPalette.AmberTint
                OfflineCallResult.UNKNOWN -> TechPalette.SlateTint
            }
            val statusBorder = when (call.result) {
                OfflineCallResult.CONNECTED -> TechPalette.EmeraldBorder
                OfflineCallResult.NOT_CONNECTED -> TechPalette.AmberBorder
                OfflineCallResult.UNKNOWN -> TechPalette.SlateBorder
            }

            TechCard(
                cornerRadius = 16.dp,
                contentPadding = PaddingValues(14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    TechIconBadge(
                        icon = if (connected) Icons.Outlined.CheckCircle else Icons.Outlined.ErrorOutline,
                        tint = statusColor,
                        containerColor = statusTint,
                        size = 42.dp,
                        iconSize = 20.dp,
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = call.customerName,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = TechPalette.InkPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = call.phoneMasked,
                            style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.Medium,
                            color = TechPalette.InkSecondary,
                        )
                        Text(
                            text = offlineFormatTime(call.startedAt),
                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                            color = TechPalette.InkTertiary,
                        )
                    }
                    Column(
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        TechPillBadge(
                            text = offlineResultLabel(call),
                            textColor = statusColor,
                            containerColor = statusTint,
                            borderColor = statusBorder,
                        )
                        Surface(
                            shape = CircleShape,
                            color = TechPalette.SurfaceSoft,
                            border = BorderStroke(1.dp, TechPalette.BorderSubtle),
                        ) {
                            IconButton(
                                onClick = { onReveal(call.attemptId) },
                                modifier = Modifier.size(34.dp),
                            ) {
                                Icon(
                                    Icons.Outlined.Visibility,
                                    contentDescription = "查看完整号码",
                                    tint = TechPalette.InkSecondary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OfflineAccountScreen(
    state: OfflineUiState,
    permissionsGranted: Boolean,
    requestPermissions: () -> Unit,
    locationPermissionStatus: LocationPermissionStatus,
    requestLocationPermission: () -> Unit,
    onSimModeChange: (SimDialMode) -> Unit,
    onMaximumAttemptsChange: (Int) -> Unit,
    onAutoDialDelayChange: (Int) -> Unit,
    onCleanup: (Int) -> Unit,
    onChangePassword: () -> Unit,
    onLock: () -> Unit,
    telemetryAvailable: Boolean,
    telemetryEnabled: Boolean,
    onTelemetryEnabledChange: (Boolean) -> Unit,
    onCheckForUpdate: () -> Unit,
    onUseOnline: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        TechHeroCard(
            brush = TechPalette.OfflineHeroGradient,
            cornerRadius = 22.dp,
            contentPadding = PaddingValues(20.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TechIconBadge(
                    icon = Icons.Outlined.PhoneAndroid,
                    tint = Color.White,
                    containerColor = Color.White.copy(alpha = 0.16f),
                    size = 48.dp,
                    iconSize = 26.dp,
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        "本机离线账户",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                    )
                    Text(
                        "客户和通话数据仅加密保存在本机，不同步至服务器",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.78f),
                    )
                }
                TechPillBadge(
                    text = "已解锁",
                    textColor = Color.White,
                    containerColor = Color.White.copy(alpha = 0.16f),
                    dotColor = TechPalette.EmeraldBright,
                )
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = onChangePassword,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.White.copy(alpha = 0.16f),
                        contentColor = Color.White,
                    ),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Text("修改密码", style = MaterialTheme.typography.labelLarge)
                }
                Button(
                    onClick = onLock,
                    enabled = !state.loading,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.White,
                        contentColor = Color(0xFF0B1F2A),
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Outlined.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("立即锁定", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        SettingsSection("外呼权限与设备") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TechIconBadge(
                    icon = if (permissionsGranted) Icons.Outlined.CheckCircle else Icons.Outlined.ErrorOutline,
                    tint = if (permissionsGranted) TechPalette.Emerald else TechPalette.Rose,
                    containerColor = if (permissionsGranted) TechPalette.EmeraldTint else TechPalette.RoseTint,
                    size = 38.dp,
                    iconSize = 20.dp,
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        if (permissionsGranted) "拨号与通话记录权限正常" else "外呼权限未就绪",
                        style = MaterialTheme.typography.titleSmall,
                        color = TechPalette.InkPrimary,
                    )
                    Text(
                        if (permissionsGranted) "可正常发起外呼并自动采集通话时长" else "授权后方可发起拨号并记录接通结果",
                        style = MaterialTheme.typography.bodySmall,
                        color = TechPalette.InkTertiary,
                    )
                }
                TechPillBadge(
                    text = if (permissionsGranted) "正常" else "待授权",
                    textColor = if (permissionsGranted) TechPalette.Emerald else TechPalette.Rose,
                    containerColor = if (permissionsGranted) TechPalette.EmeraldTint else TechPalette.RoseTint,
                )
            }
            if (!permissionsGranted) {
                TechGradientButton(
                    onClick = requestPermissions,
                    height = 44.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Outlined.LockOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("重新授权外呼权限", style = MaterialTheme.typography.labelLarge)
                }
            }
            if (telemetryAvailable) {
                LocationPermissionSetting(locationPermissionStatus, requestLocationPermission)
            }
        }

        SettingsSection("SIM 拨号") { SimDialSettings(state.simDial, onSimModeChange) }

        SettingsSection("自动拨号") {
            AutoDialDelaySetting(
                delaySeconds = state.autoDial.delaySeconds,
                enabled = !state.loading,
                onDelayChange = onAutoDialDelayChange,
            )
        }

        SettingsSection("外呼限制") {
            Text("单个号码最大外呼次数", style = MaterialTheme.typography.titleSmall, color = TechPalette.InkPrimary)
            Text(
                "用于防止误操作反复呼叫；未接通任务仍可按日期筛选。",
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
                        onClick = { onMaximumAttemptsChange(state.maximumAttempts - 1) },
                        enabled = !state.loading && state.maximumAttempts > 1,
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = TechPalette.Surface,
                            contentColor = TechPalette.Primary,
                        ),
                    ) {
                        Icon(Icons.Outlined.Remove, contentDescription = "减少")
                    }
                    Text(
                        text = "${state.maximumAttempts} 次",
                        style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.Bold,
                        color = TechPalette.InkPrimary,
                        modifier = Modifier.padding(horizontal = 12.dp),
                    )
                    IconButton(
                        onClick = { onMaximumAttemptsChange(state.maximumAttempts + 1) },
                        enabled = !state.loading && state.maximumAttempts < 10,
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = TechPalette.Surface,
                            contentColor = TechPalette.Primary,
                        ),
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = "增加")
                    }
                }
            }
            Text(
                "可设置 1–10 次。",
                style = MaterialTheme.typography.bodySmall,
                color = TechPalette.InkTertiary,
            )
        }

        SettingsSection("本机数据") {
            Text("清理已完成数据", style = MaterialTheme.typography.titleSmall, color = TechPalette.InkPrimary)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(10, 15, 30).forEach { days ->
                    TechSoftButton(
                        onClick = { onCleanup(days) },
                        height = 40.dp,
                        containerColor = TechPalette.RoseTint,
                        contentColor = TechPalette.Rose,
                        borderColor = TechPalette.RoseBorder,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("$days 天前", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            Text(
                "清理会同时删除联系人和关联通话明细；采集中的号码不会被删除。",
                style = MaterialTheme.typography.bodySmall,
                color = TechPalette.InkTertiary,
            )
        }

        if (telemetryAvailable) {
            SettingsSection("使用统计") { UsageTelemetrySetting(telemetryEnabled, onTelemetryEnabledChange) }
        }

        SettingsSection("关于与更新") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        "APP 版本 ${BuildConfig.VERSION_NAME}",
                        style = MaterialTheme.typography.titleSmall,
                        color = TechPalette.InkPrimary,
                    )
                    Text(
                        "正式签名发布通道",
                        style = MaterialTheme.typography.bodySmall,
                        color = TechPalette.InkTertiary,
                    )
                }
                TechPillBadge(
                    text = "Build ${BuildConfig.VERSION_CODE}",
                    textColor = TechPalette.PrimaryDark,
                    containerColor = TechPalette.PrimaryTint,
                    borderColor = TechPalette.PrimaryBorder,
                )
            }
            TechSoftButton(
                onClick = onCheckForUpdate,
                enabled = !state.loading,
                height = 44.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("检查版本更新", style = MaterialTheme.typography.labelLarge)
            }
        }

        SettingsSection("模式切换") {
            TechSoftButton(
                onClick = onUseOnline,
                enabled = !state.loading && !state.hasPendingCall,
                height = 44.dp,
                containerColor = TechPalette.PrimaryTint,
                contentColor = TechPalette.PrimaryDark,
                borderColor = TechPalette.PrimaryBorder,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("切换到在线模式", style = MaterialTheme.typography.labelLarge)
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun ChangePasswordDialog(
    loading: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (String, String, String, (String) -> Unit) -> Unit,
) {
    var current by remember { mutableStateOf("") }
    var next by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    var submitError by remember { mutableStateOf<String?>(null) }
    val mismatch = confirmation.isNotEmpty() && next != confirmation
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(22.dp),
        containerColor = TechPalette.Surface,
        icon = {
            TechIconBadge(
                icon = Icons.Outlined.Lock,
                tint = TechPalette.Primary,
                containerColor = TechPalette.PrimaryTint,
                size = 44.dp,
            )
        },
        confirmButton = {
            Button(
                onClick = {
                    submitError = null
                    onConfirm(current, next, confirmation) { message -> submitError = message }
                },
                enabled = !loading && current.isNotBlank() && next.length >= 6 &&
                    confirmation.isNotBlank() && !mismatch,
                shape = RoundedCornerShape(10.dp),
            ) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !loading) { Text("取消") } },
        title = { Text("修改离线密码", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = current,
                    onValueChange = {
                        current = it
                        submitError = null
                    },
                    label = { Text("当前密码") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Next),
                    singleLine = true,
                    enabled = !loading,
                    shape = RoundedCornerShape(12.dp),
                    colors = techOutlinedTextFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = next,
                    onValueChange = {
                        next = it
                        submitError = null
                    },
                    label = { Text("新密码") },
                    supportingText = { Text("至少 6 位", color = TechPalette.InkTertiary) },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Next),
                    singleLine = true,
                    enabled = !loading,
                    shape = RoundedCornerShape(12.dp),
                    colors = techOutlinedTextFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = confirmation,
                    onValueChange = {
                        confirmation = it
                        submitError = null
                    },
                    label = { Text("再次输入新密码") },
                    isError = mismatch,
                    supportingText = if (mismatch) {
                        { Text("两次输入的新密码不一致") }
                    } else {
                        null
                    },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                    singleLine = true,
                    enabled = !loading,
                    shape = RoundedCornerShape(12.dp),
                    colors = techOutlinedTextFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                submitError?.let { message ->
                    AccessErrorNotice(message)
                }
            }
        },
    )
}

private fun offlineStateLabel(contact: OfflineContact): String = when (contact.state) {
    OfflineContactState.READY -> "未外呼"
    OfflineContactState.COLLECTING -> "正在采集通话结果"
    OfflineContactState.RETRY -> "上次未接通，可再次尝试"
    OfflineContactState.CONNECTED -> "已接通"
    OfflineContactState.EXHAUSTED -> "未接通，已达到次数上限"
}

private fun offlineResultLabel(call: OfflineCallRecord): String = when (call.result) {
    OfflineCallResult.CONNECTED -> "${call.durationSeconds ?: 0} 秒"
    OfflineCallResult.NOT_CONNECTED -> "未接通"
    OfflineCallResult.UNKNOWN -> "未知"
}

private val offlineTimeFormatter = DateTimeFormatter.ofPattern("MM-dd HH:mm")
    .withZone(ZoneId.of("Asia/Shanghai"))

private fun offlineFormatTime(value: Long): String = offlineTimeFormatter.format(Instant.ofEpochMilli(value))

private fun missedDateFilterLabel(filter: OfflineMissedDateFilter): String {
    val start = filter.startMillis?.let(::offlineFormatDate).orEmpty()
    val end = filter.endExclusiveMillis?.minus(1)?.let(::offlineFormatDate).orEmpty()
    return when (filter.preset) {
        OfflineMissedDatePreset.THIS_WEEK -> "本周未接通：$start 至 $end"
        OfflineMissedDatePreset.CUSTOM -> "筛选范围：$start 至 $end"
        OfflineMissedDatePreset.ALL -> ""
    }
}

private fun allCallStatusLabel(status: OfflineAllCallStatus): String = when (status) {
    OfflineAllCallStatus.ALL -> "全部状态"
    OfflineAllCallStatus.NOT_CALLED -> "从未外呼"
    OfflineAllCallStatus.PENDING -> "当前待呼"
    OfflineAllCallStatus.CONNECTED -> "已接通"
    OfflineAllCallStatus.NOT_CONNECTED -> "未接通"
    OfflineAllCallStatus.UNKNOWN -> "结果未知"
    OfflineAllCallStatus.COLLECTING -> "采集中"
}

private val offlineDateFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd").withZone(ZoneId.of("Asia/Shanghai"))
private fun offlineFormatDate(value: Long): String = offlineDateFormatter.format(Instant.ofEpochMilli(value))

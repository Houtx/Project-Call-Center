package com.company.callcenter.ui

import android.os.Build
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
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.PeopleAlt
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.SimCard
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import com.company.callcenter.data.ServerConnectionStatus
import com.company.callcenter.data.local.AssignedCustomerEntity
import com.company.callcenter.data.local.CallHistoryEntity
import com.company.callcenter.telephony.SimDialMode
import com.company.callcenter.telephony.SimDialState
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun AgentApp(
    viewModel: AgentViewModel,
    permissionsGranted: Boolean,
    requestPermissions: () -> Unit,
    locationPermissionStatus: LocationPermissionStatus,
    requestLocationPermission: () -> Unit,
    telemetryAvailable: Boolean,
    telemetryEnabled: Boolean,
    onTelemetryEnabledChange: (Boolean) -> Unit,
    onCheckForUpdate: () -> Unit,
    onUseOffline: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    TechAppCanvas {
        if (!state.loggedIn) {
            LoginScreen(state, viewModel::signIn, onUseOffline)
        } else {
            MainScreen(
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
                onUseOffline = onUseOffline,
            )
        }
        if (state.loading) BlockingLoadingOverlay()
    }
}

@Composable
private fun LoginScreen(
    state: AgentUiState,
    onLogin: (String, String, String) -> Unit,
    onUseOffline: () -> Unit,
) {
    var serverAddress by remember(state.serverConnection.suggestedUrl) {
        mutableStateOf(state.serverConnection.suggestedUrl.orEmpty())
    }
    var username by remember { mutableStateOf(BuildConfig.DEBUG_AGENT_USERNAME) }
    var password by remember { mutableStateOf(BuildConfig.DEBUG_AGENT_PASSWORD) }
    val serverError = state.serverConnection.error
    val canSubmit = serverAddress.isNotBlank() && username.isNotBlank() &&
        password.isNotBlank() && !state.loading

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
                    TechBrandEmblem(icon = Icons.Outlined.PeopleAlt, size = 54.dp)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        TechPillBadge(
                            text = "在线协同",
                            textColor = TechPalette.Primary,
                            containerColor = TechPalette.PrimaryTint,
                            dotColor = TechPalette.Primary,
                        )
                        Text(
                            "坐席外呼",
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                            color = TechPalette.InkPrimary,
                        )
                    }
                }
                Text(
                    "连接 CRM 服务器后登录坐席账号",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TechPalette.InkSecondary,
                )
            }

            TechCard(
                cornerRadius = 22.dp,
                contentPadding = PaddingValues(20.dp),
            ) {
                OutlinedTextField(
                    value = serverAddress,
                    onValueChange = { serverAddress = it },
                    label = { Text("服务器地址") },
                    placeholder = { Text("https://crm.example.com") },
                    leadingIcon = {
                        Icon(
                            Icons.Outlined.Public,
                            contentDescription = null,
                            tint = if (serverError != null) TechPalette.Rose else TechPalette.Primary,
                        )
                    },
                    supportingText = {
                        if (serverError != null) {
                            Text(serverError, color = MaterialTheme.colorScheme.error)
                        } else {
                            Text("支持填写域名或完整地址", color = TechPalette.InkTertiary)
                        }
                    },
                    isError = serverError != null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
                    singleLine = true,
                    enabled = !state.loading,
                    shape = RoundedCornerShape(12.dp),
                    colors = techOutlinedTextFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("坐席账号") },
                    leadingIcon = {
                        Icon(Icons.Outlined.PersonOutline, contentDescription = null, tint = TechPalette.InkSecondary)
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    singleLine = true,
                    enabled = !state.loading,
                    shape = RoundedCornerShape(12.dp),
                    colors = techOutlinedTextFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("密码") },
                    leadingIcon = {
                        Icon(Icons.Outlined.Lock, contentDescription = null, tint = TechPalette.InkSecondary)
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = {
                        if (canSubmit) onLogin(serverAddress, username, password)
                    }),
                    singleLine = true,
                    enabled = !state.loading,
                    visualTransformation = PasswordVisualTransformation(),
                    shape = RoundedCornerShape(12.dp),
                    colors = techOutlinedTextFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )

                state.error?.takeUnless { it == serverError }?.let { message ->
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

                Spacer(Modifier.height(2.dp))
                TechGradientButton(
                    onClick = { onLogin(serverAddress, username, password) },
                    enabled = canSubmit,
                    height = 50.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        if (state.serverConnection.status == ServerConnectionStatus.INVALID) {
                            "重新连接并登录"
                        } else {
                            "连接并登录"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            TechCard(
                cornerRadius = 16.dp,
                containerColor = TechPalette.SurfaceSoft,
                borderColor = TechPalette.BorderSubtle,
                contentPadding = PaddingValues(14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    TechIconBadge(
                        icon = Icons.Outlined.PhoneAndroid,
                        tint = TechPalette.InkSecondary,
                        containerColor = TechPalette.Surface,
                        size = 36.dp,
                        iconSize = 18.dp,
                    )
                    SelectionContainer(modifier = Modifier.weight(1f)) {
                        Text(
                            "登录设备 · 品牌：${Build.MANUFACTURER} · 型号：${Build.MODEL} · Android API：${Build.VERSION.SDK_INT}",
                            style = MaterialTheme.typography.bodySmall,
                            color = TechPalette.InkSecondary,
                        )
                    }
                }
            }

            TechSoftButton(
                onClick = onUseOffline,
                enabled = !state.loading,
                height = 48.dp,
                containerColor = TechPalette.Surface,
                contentColor = TechPalette.InkPrimary,
                borderColor = TechPalette.BorderStrong,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("不连接服务器，使用离线模式", fontWeight = FontWeight.Medium)
            }
        }
    }
}

@Composable
private fun MainScreen(
    state: AgentUiState,
    permissionsGranted: Boolean,
    requestPermissions: () -> Unit,
    locationPermissionStatus: LocationPermissionStatus,
    requestLocationPermission: () -> Unit,
    telemetryAvailable: Boolean,
    telemetryEnabled: Boolean,
    onTelemetryEnabledChange: (Boolean) -> Unit,
    viewModel: AgentViewModel,
    onCheckForUpdate: () -> Unit,
    onUseOffline: () -> Unit,
) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var showRecoveryConfirmation by remember { mutableStateOf(false) }
    val snackbars = remember { SnackbarHostState() }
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

    val navItems = remember {
        listOf(
            TechNavItem("任务", Icons.Filled.Call, Icons.Outlined.Call, 0),
            TechNavItem("记录", Icons.Filled.History, Icons.Outlined.History, 1),
            TechNavItem("统计", Icons.Filled.BarChart, Icons.Outlined.BarChart, 2),
            TechNavItem("我的", Icons.Filled.AccountCircle, Icons.Outlined.AccountCircle, 3),
        )
    }

    Scaffold(
        containerColor = Color.Transparent,
        snackbarHost = { SnackbarHost(snackbars) },
        topBar = {
            TechTopBar(
                title = listOf("待呼任务", "通话记录", "外呼统计", "我的")[tab],
                modeBadge = "在线协同",
                modeBadgeColor = TechPalette.Primary,
                modeBadgeContainer = TechPalette.PrimaryTint,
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
                onSelect = { tab = it },
            )
        },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when (tab) {
                0 -> TaskList(state, permissionsGranted, requestPermissions, viewModel)
                1 -> HistoryList(state.history, viewModel::revealHistoryPhone)
                2 -> CallStatisticsScreen(state.statistics, state.statisticsRange, viewModel::setStatisticsRange)
                else -> AccountScreen(
                    state,
                    permissionsGranted,
                    requestPermissions,
                    locationPermissionStatus,
                    requestLocationPermission,
                    viewModel::logout,
                    viewModel::changeServer,
                    viewModel::setSimDialMode,
                    viewModel::setAutoDialDelaySeconds,
                    telemetryAvailable,
                    telemetryEnabled,
                    onTelemetryEnabledChange,
                    onCheckForUpdate,
                    onUseOffline,
                )
            }
        }
    }
}

@Composable
private fun TaskList(
    state: AgentUiState,
    permissionsGranted: Boolean,
    requestPermissions: () -> Unit,
    viewModel: AgentViewModel,
) {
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
        if (!permissionsGranted) {
            item {
                TechPermissionBanner(
                    detail = "授权前系统不会下发拨号号码",
                    onGrant = requestPermissions,
                )
            }
        } else if (!state.simDial.canDial) {
            item { TechMissingSimBanner() }
        } else if (state.simDial.systemManagedRouting) {
            item { TechSystemManagedSimBanner() }
        }
        if (state.assignments.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "待呼队列",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = TechPalette.InkPrimary,
                    )
                    TechPillBadge(
                        text = "共 ${state.assignments.size} 条",
                        textColor = TechPalette.PrimaryDark,
                        containerColor = TechPalette.PrimaryTint,
                        borderColor = TechPalette.PrimaryBorder,
                    )
                }
            }
        }
        if (state.assignments.isEmpty()) {
            item {
                TechEmptyState(
                    icon = Icons.Outlined.Call,
                    title = "暂无待呼任务",
                    detail = "回到前台或点击右上角刷新",
                )
            }
        }
        items(state.assignments, key = { it.assignmentId }) { assignment ->
            TaskCard(
                assignment = assignment,
                maxCallAttempts = state.maxCallAttempts,
                interactionEnabled = !state.autoDial.enabled,
                callEnabled = !state.autoDial.enabled && permissionsGranted && state.simDial.canDial &&
                    !state.hasPendingCall,
                onReveal = { viewModel.revealPhone(assignment.assignmentId) },
                onCall = { viewModel.call(assignment.assignmentId) },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TaskCard(
    assignment: AssignedCustomerEntity,
    maxCallAttempts: Int,
    interactionEnabled: Boolean,
    callEnabled: Boolean,
    onReveal: () -> Unit,
    onCall: () -> Unit,
) {
    val hasAttempts = assignment.attemptCount > 0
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
                text = assignment.name,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = TechPalette.InkPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(end = 8.dp),
            )
            TechPillBadge(
                text = "${assignment.attemptCount}/$maxCallAttempts 次",
                textColor = if (hasAttempts) TechPalette.Amber else TechPalette.Primary,
                containerColor = if (hasAttempts) TechPalette.AmberTint else TechPalette.PrimaryTint,
                borderColor = if (hasAttempts) TechPalette.AmberBorder else TechPalette.PrimaryBorder,
            )
        }

        Text(
            text = assignment.phoneMasked,
            style = MaterialTheme.typography.headlineSmall.copy(
                letterSpacing = 0.6.sp,
                fontFeatureSettings = "tnum",
            ),
            fontWeight = FontWeight.Bold,
            color = TechPalette.InkPrimary,
        )

        val location = listOfNotNull(assignment.province, assignment.city, assignment.carrier).joinToString(" · ")
        if (location.isNotBlank() || assignment.batchName != null) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (location.isNotBlank()) {
                    TechPillBadge(
                        text = location,
                        textColor = TechPalette.InkSecondary,
                        containerColor = TechPalette.SurfaceSoft,
                        borderColor = TechPalette.BorderSubtle,
                    )
                }
                assignment.batchName?.let { batch ->
                    TechPillBadge(
                        text = "批次：$batch",
                        textColor = TechPalette.InkTertiary,
                        containerColor = TechPalette.SurfaceSoft,
                        borderColor = TechPalette.BorderSubtle,
                    )
                }
            }
        }

        HorizontalDivider(color = TechPalette.BorderSubtle)

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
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
                Text("查看号码", style = MaterialTheme.typography.labelLarge)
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

@Composable
private fun HistoryList(
    history: List<CallHistoryEntity>,
    onRevealPhone: (String) -> Unit,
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
                    detail = "完成外呼后记录会自动同步",
                )
            }
        }
        items(history, key = { it.attemptId }) { call ->
            val connected = call.status == "CONNECTED"
            val notConnected = call.status == "NOT_CONNECTED"
            val statusColor = when {
                connected -> TechPalette.Emerald
                notConnected -> TechPalette.Amber
                call.status == "UNKNOWN" -> TechPalette.Slate
                else -> TechPalette.Primary
            }
            val statusTint = when {
                connected -> TechPalette.EmeraldTint
                notConnected -> TechPalette.AmberTint
                call.status == "UNKNOWN" -> TechPalette.SlateTint
                else -> TechPalette.PrimaryTint
            }
            val statusBorder = when {
                connected -> TechPalette.EmeraldBorder
                notConnected -> TechPalette.AmberBorder
                call.status == "UNKNOWN" -> TechPalette.SlateBorder
                else -> TechPalette.PrimaryBorder
            }
            val statusText = when (call.status) {
                "CONNECTED" -> "${call.durationSeconds ?: 0} 秒"
                "NOT_CONNECTED" -> "未接通"
                "UNKNOWN" -> "未知"
                else -> if (call.durationSeconds != null) "${call.durationSeconds} 秒" else "待核验"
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
                            text = formatTime(call.startedAt),
                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                            color = TechPalette.InkTertiary,
                        )
                    }
                    Column(
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        TechPillBadge(
                            text = statusText,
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
                                onClick = { onRevealPhone(call.attemptId) },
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
private fun AccountScreen(
    state: AgentUiState,
    permissionsGranted: Boolean,
    requestPermissions: () -> Unit,
    locationPermissionStatus: LocationPermissionStatus,
    requestLocationPermission: () -> Unit,
    onLogout: () -> Unit,
    onChangeServer: () -> Unit,
    onSimModeChange: (SimDialMode) -> Unit,
    onAutoDialDelayChange: (Int) -> Unit,
    telemetryAvailable: Boolean,
    telemetryEnabled: Boolean,
    onTelemetryEnabledChange: (Boolean) -> Unit,
    onCheckForUpdate: () -> Unit,
    onUseOffline: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        TechHeroCard(
            brush = TechPalette.HeroGradient,
            cornerRadius = 22.dp,
            contentPadding = PaddingValues(20.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TechIconBadge(
                    icon = Icons.Outlined.AccountCircle,
                    tint = Color.White,
                    containerColor = Color.White.copy(alpha = 0.16f),
                    size = 48.dp,
                    iconSize = 28.dp,
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = state.displayName,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "在线坐席 · 已连接 CRM 服务器",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.78f),
                    )
                }
                TechPillBadge(
                    text = "在线",
                    textColor = Color.White,
                    containerColor = Color.White.copy(alpha = 0.16f),
                    dotColor = TechPalette.EmeraldBright,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                HeroAccountMetric("待呼客户", "${state.assignments.size}", Modifier.weight(1f))
                HeroAccountMetric("本机记录", "${state.history.size}", Modifier.weight(1f))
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
                        if (permissionsGranted) "可正常拉取外呼号码并核验通话时长" else "请先授予拨号与通话记录读取权限",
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
                    Text("重新授权", style = MaterialTheme.typography.labelLarge)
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

        if (telemetryAvailable) {
            SettingsSection("使用统计") { UsageTelemetrySetting(telemetryEnabled, onTelemetryEnabledChange) }
        }

        SettingsSection("服务器与登录") {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = TechPalette.SurfaceSoft,
                border = BorderStroke(1.dp, TechPalette.BorderSubtle),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text("当前服务器", style = MaterialTheme.typography.labelMedium, color = TechPalette.InkTertiary)
                    Text(
                        state.serverConnection.configuredUrl ?: state.serverConnection.suggestedUrl ?: "未配置",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = TechPalette.InkPrimary,
                    )
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TechSoftButton(
                    onClick = onChangeServer,
                    height = 44.dp,
                    modifier = Modifier.weight(1f),
                ) {
                    Text("切换服务器", style = MaterialTheme.typography.labelLarge)
                }
                TechSoftButton(
                    onClick = onUseOffline,
                    enabled = !state.hasPendingCall && !state.loading,
                    height = 44.dp,
                    containerColor = TechPalette.PrimaryTint,
                    contentColor = TechPalette.PrimaryDark,
                    borderColor = TechPalette.PrimaryBorder,
                    modifier = Modifier.weight(1f),
                ) {
                    Text("切换到离线模式", style = MaterialTheme.typography.labelLarge)
                }
            }
            TechSoftButton(
                onClick = onLogout,
                height = 44.dp,
                containerColor = TechPalette.RoseTint,
                contentColor = TechPalette.Rose,
                borderColor = TechPalette.RoseBorder,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("退出登录", style = MaterialTheme.typography.labelLarge)
            }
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
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun HeroAccountMetric(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = 0.12f))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = Color.White.copy(alpha = 0.72f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
            fontWeight = FontWeight.Bold,
            color = Color.White,
        )
    }
}

@Composable
fun SimDialSettings(
    state: SimDialState,
    onModeChange: (SimDialMode) -> Unit,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            TechIconBadge(
                icon = Icons.Outlined.SimCard,
                tint = TechPalette.Primary,
                containerColor = TechPalette.PrimaryTint,
                size = 36.dp,
                iconSize = 18.dp,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text("拨号 SIM 卡", style = MaterialTheme.typography.titleSmall, color = TechPalette.InkPrimary)
                Text(
                    when {
                        state.systemManagedRouting -> "系统电话服务托管"
                        state.availableSims.isEmpty() -> "未检测到可用 SIM"
                        state.availableSims.size == 1 -> "单卡自动拨号"
                        else -> "支持固定卡槽或双卡轮循"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = TechPalette.InkTertiary,
                )
            }
        }

        if (state.availableSims.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                state.availableSims.forEach { sim ->
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = TechPalette.SurfaceSoft,
                        border = BorderStroke(1.dp, TechPalette.BorderSubtle),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            TechPillBadge(
                                text = sim.slotLabel,
                                textColor = TechPalette.PrimaryDark,
                                containerColor = TechPalette.PrimaryTint,
                            )
                            Text(
                                text = sim.displayName,
                                style = MaterialTheme.typography.bodyMedium,
                                color = TechPalette.InkPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }

        when {
            state.systemManagedRouting -> {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = TechPalette.PrimaryTint,
                    border = BorderStroke(1.dp, TechPalette.PrimaryBorder),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            "兼容模式 · SIM 选择由系统电话服务管理",
                            style = MaterialTheme.typography.titleSmall,
                            color = TechPalette.PrimaryDark,
                        )
                        Text(
                            "固定卡和循环设置不可用；可在系统电话设置中指定默认拨号卡。",
                            style = MaterialTheme.typography.bodySmall,
                            color = TechPalette.InkSecondary,
                        )
                    }
                }
            }
            state.availableSims.isEmpty() -> {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = TechPalette.RoseTint,
                    border = BorderStroke(1.dp, TechPalette.RoseBorder),
                ) {
                    Text(
                        "未检测到可用于拨号的 SIM 卡",
                        modifier = Modifier.padding(12.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF991B1B),
                    )
                }
            }
            state.availableSims.size == 1 -> {
                Text(
                    "单卡模式 · 自动使用${state.availableSims.single().slotLabel}",
                    style = MaterialTheme.typography.bodySmall,
                    color = TechPalette.InkSecondary,
                )
            }
            else -> {
                TechSegmentedControl(
                    options = listOf(
                        SimDialMode.SIM_1 to "卡1",
                        SimDialMode.SIM_2 to "卡2",
                        SimDialMode.ALTERNATE to "循环",
                    ),
                    selected = state.mode,
                    onSelect = onModeChange,
                )
            }
        }
    }
}

private val onlineTimeFormatter = DateTimeFormatter.ofPattern("MM-dd HH:mm")
    .withZone(ZoneId.of("Asia/Shanghai"))

private fun formatTime(epochMillis: Long): String =
    onlineTimeFormatter.format(Instant.ofEpochMilli(epochMillis))

package com.company.callcenter

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.company.callcenter.data.AppMode
import com.company.callcenter.data.DialAuthorization
import com.company.callcenter.data.DialSource
import com.company.callcenter.data.offline.OfflineDialAccessPolicy
import com.company.callcenter.telephony.CallLaunchRoute
import com.company.callcenter.telemetry.UsageTelemetryLocationPermissionPolicy
import com.company.callcenter.ui.AgentApp
import com.company.callcenter.ui.AgentViewModel
import com.company.callcenter.ui.AgentViewModelFactory
import com.company.callcenter.ui.AppModeScreen
import com.company.callcenter.ui.BlockingLoadingOverlay
import com.company.callcenter.ui.CallCenterTheme
import com.company.callcenter.ui.LocationPermissionStatus
import com.company.callcenter.ui.OfflineAgentApp
import com.company.callcenter.ui.OfflineViewModel
import com.company.callcenter.ui.OfflineViewModelFactory
import com.company.callcenter.ui.StartupAnnouncementDialog
import com.company.callcenter.ui.StartupAnnouncementGate
import com.company.callcenter.update.InstallLaunchResult
import com.company.callcenter.update.StartupUpdateState
import com.company.callcenter.update.UpdateGateScreen
import com.company.callcenter.update.VerifiedApk
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val permissionsReady = mutableStateOf(false)
    private val locationPermissionStatus = mutableStateOf(LocationPermissionStatus.REQUESTABLE)
    private val appContainer by lazy { (application as CallCenterApplication).container }
    private val startupViewModel: MainStartupViewModel by viewModels {
        MainStartupViewModelFactory(
            appContainer::updateManager,
            appContainer.announcementManager,
        )
    }
    private val viewModel: AgentViewModel by viewModels {
        AgentViewModelFactory(
            appContainer.repository,
            appContainer.simCallManager,
            appContainer.appModeStore,
            appContainer.autoDialSettings,
        )
    }
    private val offlineViewModel: OfflineViewModel by viewModels {
        OfflineViewModelFactory(
            appContainer.offlineRepository,
            appContainer.simCallManager,
            appContainer.offlineImportService,
            appContainer.autoDialSettings,
        )
    }
    private var applicationOperationsStarted = false
    private var dialCollectorStarted = false
    private var foregroundSyncHandled = false
    private var recreatedFromConfigurationChange = false
    private var backgroundLockJob: Job? = null

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        permissionsReady.value = requiredPermissionsGranted()
        viewModel.refreshSimConfiguration()
        offlineViewModel.refreshSimConfiguration()
        if (permissionsReady.value && applicationOperationsStarted) {
            when (appContainer.appModeStore.mode.value) {
                AppMode.ONLINE -> viewModel.refresh()
                AppMode.OFFLINE -> offlineViewModel.refresh()
                null -> Unit
            }
        }
    }

    private val unknownSourcesLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) {
        val current = startupViewModel.updateState.value
        if (current is StartupUpdateState.PermissionRequired && packageManager.canRequestPackageInstalls()) {
            openInstaller(current.verifiedApk)
        }
    }

    private val recordingPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val authorization = startupViewModel.pendingRecordingAuthorization ?: return@registerForActivityResult
        startupViewModel.pendingRecordingAuthorization = null
        lifecycleScope.launch {
            continueDial(authorization, granted)
        }
    }

    private val locationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        refreshLocationPermissionStatus()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        recreatedFromConfigurationChange = savedInstanceState != null
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        permissionsReady.value = requiredPermissionsGranted()
        refreshLocationPermissionStatus()
        setContent {
            val startupState = startupViewModel.updateState.collectAsStateWithLifecycle().value
            val manualUpdateChecking = startupViewModel.manualUpdateChecking.collectAsStateWithLifecycle().value
            val currentAnnouncement = startupViewModel.announcement.collectAsStateWithLifecycle().value
            val announcementCheckFinished =
                startupViewModel.announcementCheckFinished.collectAsStateWithLifecycle().value
            val appMode = appContainer.appModeStore.mode.collectAsStateWithLifecycle().value
            val telemetryEnabled = appContainer.usageTelemetry.enabled.collectAsStateWithLifecycle().value
            CallCenterTheme {
                Box(Modifier.fillMaxSize()) {
                    if (
                        startupState == StartupUpdateState.Ready &&
                        announcementCheckFinished &&
                        currentAnnouncement == null
                    ) {
                        val requestCallPermissions = {
                            permissionLauncher.launch(
                                arrayOf(
                                    Manifest.permission.CALL_PHONE,
                                    Manifest.permission.READ_CALL_LOG,
                                    Manifest.permission.READ_PHONE_STATE,
                                ),
                            )
                        }
                        when (appMode) {
                            null -> AppModeScreen(
                                onOnline = { appContainer.appModeStore.select(AppMode.ONLINE) },
                                onOffline = { appContainer.appModeStore.select(AppMode.OFFLINE) },
                            )
                            AppMode.ONLINE -> AgentApp(
                                viewModel = viewModel,
                                permissionsGranted = permissionsReady.value,
                                requestPermissions = requestCallPermissions,
                                locationPermissionStatus = locationPermissionStatus.value,
                                requestLocationPermission = ::requestLocationPermissionFromSettings,
                                telemetryAvailable = appContainer.usageTelemetry.isAvailable,
                                telemetryEnabled = telemetryEnabled,
                                onTelemetryEnabledChange = ::setTelemetryEnabled,
                                onCheckForUpdate = startupViewModel::checkForUpdateFromSettings,
                                onUseOffline = {
                                    if (!viewModel.state.value.loading && !viewModel.state.value.hasPendingCall) {
                                        appContainer.appModeStore.select(AppMode.OFFLINE)
                                    }
                                },
                            )
                            AppMode.OFFLINE -> OfflineAgentApp(
                                viewModel = offlineViewModel,
                                permissionsGranted = permissionsReady.value,
                                requestPermissions = requestCallPermissions,
                                locationPermissionStatus = locationPermissionStatus.value,
                                requestLocationPermission = ::requestLocationPermissionFromSettings,
                                telemetryAvailable = appContainer.usageTelemetry.isAvailable,
                                telemetryEnabled = telemetryEnabled,
                                onTelemetryEnabledChange = ::setTelemetryEnabled,
                                onCheckForUpdate = startupViewModel::checkForUpdateFromSettings,
                                onUseOnline = {
                                    if (!offlineViewModel.state.value.loading && !offlineViewModel.state.value.hasPendingCall) {
                                        offlineViewModel.lock()
                                        appContainer.appModeStore.select(AppMode.ONLINE)
                                    }
                                },
                            )
                        }
                        if (manualUpdateChecking) {
                            BlockingLoadingOverlay("正在检查版本更新…")
                        }
                    } else if (startupState != StartupUpdateState.Ready) {
                        UpdateGateScreen(
                            state = startupState,
                            onRetry = startupViewModel::retryUpdateCheck,
                            onContinueInstallation = ::openInstaller,
                        )
                    } else {
                        StartupAnnouncementGate(checking = !announcementCheckFinished)
                    }
                    if (startupState == StartupUpdateState.Ready) {
                        currentAnnouncement?.let { current ->
                            StartupAnnouncementDialog(
                                announcement = current,
                                onRead = {
                                    if (startupViewModel.markAnnouncementRead(current)) {
                                        startApplicationOperationsIfAllowed()
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
        lifecycleScope.launch {
            appContainer.appModeStore.mode.collect { mode ->
                if (mode == AppMode.OFFLINE && !BuildConfig.DEBUG) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                combine(
                    startupViewModel.updateState,
                    startupViewModel.announcementCheckFinished,
                    startupViewModel.announcement,
                ) { state, finished, current ->
                    state == StartupUpdateState.Ready && finished && current == null
                }.collect { ready ->
                    if (ready) startApplicationOperationsIfAllowed()
                }
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                startupViewModel.installRequests.collect(::openInstaller)
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                startupViewModel.toastMessages.collect { message ->
                    Toast.makeText(this@MainActivity, message, Toast.LENGTH_LONG).show()
                }
            }
        }
        startupViewModel.beginStartupChecksIfNeeded()
    }

    override fun onResume() {
        super.onResume()
        backgroundLockJob?.cancel()
        backgroundLockJob = null
        permissionsReady.value = requiredPermissionsGranted()
        refreshLocationPermissionStatus()
        if (applicationOperationsStarted && !foregroundSyncHandled) {
            handleForegroundEntry(isConfigurationRecreation = false)
        }
    }

    override fun onStop() {
        if (startupViewModel.pendingSystemManagedAuthorization != null && !isChangingConfigurations) {
            startupViewModel.systemManagedCallWentToBackground = true
        }
        if (!isChangingConfigurations) {
            foregroundSyncHandled = false
            if (applicationOperationsStarted) {
                viewModel.onMovedToBackground()
                offlineViewModel.onMovedToBackground()
            }
            if (appContainer.appModeStore.mode.value == AppMode.OFFLINE) {
                appContainer.offlineRepository.markBackgrounded()
                backgroundLockJob?.cancel()
                backgroundLockJob = lifecycleScope.launch {
                    delay(OFFLINE_AUTO_LOCK_MILLIS)
                    if (appContainer.appModeStore.mode.value == AppMode.OFFLINE) {
                        offlineViewModel.lock()
                    }
                }
            }
        }
        super.onStop()
    }

    override fun onDestroy() {
        backgroundLockJob?.cancel()
        super.onDestroy()
    }

    private fun openInstaller(verifiedApk: VerifiedApk) {
        runCatching { appContainer.updateManager.launchInstaller(verifiedApk) }
            .onSuccess { result ->
                when (result) {
                    InstallLaunchResult.InstallerOpened -> {
                        startupViewModel.onInstallerOpened(verifiedApk)
                    }
                    is InstallLaunchResult.PermissionRequired -> {
                        startupViewModel.onInstallerPermissionRequired(verifiedApk)
                        runCatching { unknownSourcesLauncher.launch(result.settingsIntent) }
                            .onFailure(startupViewModel::onUpdateFailure)
                    }
                }
            }
            .onFailure(startupViewModel::onUpdateFailure)
    }

    private fun startApplicationOperationsIfAllowed() {
        if (
            applicationOperationsStarted ||
            startupViewModel.updateState.value != StartupUpdateState.Ready ||
            !startupViewModel.announcementCheckFinished.value ||
            startupViewModel.announcement.value != null
        ) {
            return
        }
        applicationOperationsStarted = true
        startDialCollector()
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                appContainer.appModeStore.mode.collect { mode ->
                    if (mode == AppMode.ONLINE) {
                        viewModel.setHostForeground(true)
                    }
                }
            }
        }
        val isConfigRecreation = recreatedFromConfigurationChange
        recreatedFromConfigurationChange = false
        handleForegroundEntry(isConfigurationRecreation = isConfigRecreation)
    }

    private fun handleForegroundEntry(isConfigurationRecreation: Boolean) {
        foregroundSyncHandled = true
        viewModel.refreshSimConfiguration()
        offlineViewModel.refreshSimConfiguration()
        if (appContainer.appModeStore.mode.value == AppMode.OFFLINE) {
            appContainer.offlineRepository.lockIfBackgroundTimeout(OFFLINE_AUTO_LOCK_MILLIS)
        }
        if (!isConfigurationRecreation) {
            when (appContainer.appModeStore.mode.value) {
                AppMode.ONLINE -> viewModel.onReturnedToForeground()
                AppMode.OFFLINE -> offlineViewModel.onReturnedToForeground()
                null -> Unit
            }
            appContainer.usageTelemetry.flushIfDue()
        } else if (appContainer.appModeStore.mode.value == AppMode.ONLINE) {
            viewModel.setHostForeground(true)
        }
        settleReturnedSystemManagedCall()
        requestLocationPermissionIfNeeded()
    }

    private fun startDialCollector() {
        if (dialCollectorStarted) return
        dialCollectorStarted = true
        lifecycleScope.launch {
            viewModel.dialEvents.collect(::consumeDialAuthorization)
        }
        lifecycleScope.launch {
            offlineViewModel.dialEvents.collect(::consumeDialAuthorization)
        }
    }

    private suspend fun consumeDialAuthorization(authorization: DialAuthorization) {
        if (!lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) || !isAuthorizationUsable(authorization)) {
            cancelAuthorization(authorization)
            return
        }
        handleDialAuthorization(authorization)
    }

    private suspend fun handleDialAuthorization(authorization: DialAuthorization) {
        if (
            authorization.recordingRequested &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED
        ) {
            startupViewModel.pendingRecordingAuthorization = authorization
            recordingPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        } else {
            continueDial(authorization, granted = true)
        }
    }

    private suspend fun continueDial(
        authorization: DialAuthorization,
        granted: Boolean,
    ) {
        if (!isAuthorizationUsable(authorization)) {
            cancelAuthorization(authorization)
            return
        }
        if (
            authorization.source == DialSource.ONLINE &&
            authorization.recordingRequested &&
            (!granted || !appContainer.repository.startRecording(authorization.attemptId))
        ) {
            appContainer.repository.markRecordingUnsupported(
                authorization.attemptId,
                if (granted) "VOICE_CALL_SOURCE_REJECTED" else "RECORD_AUDIO_PERMISSION_DENIED",
            )
        }
        if (!isAuthorizationUsable(authorization)) {
            if (authorization.source == DialSource.ONLINE) appContainer.repository.discardRecording()
            cancelAuthorization(authorization)
            return
        }
        if (authorization.systemManagedRouting) {
            startupViewModel.pendingSystemManagedAuthorization = authorization
            startupViewModel.systemManagedCallWentToBackground = false
        }
        appContainer.usageTelemetry.captureLocationOnFirstCall()
        runCatching { appContainer.simCallManager.placeCall(authorization.phone) }
            .onSuccess { route ->
                if (route == CallLaunchRoute.SYSTEM_MANAGED) {
                    // The SIM state may change between authorization and launch.
                    // Trust the actual launch route for result-collection fallback.
                    startupViewModel.pendingSystemManagedAuthorization = authorization
                } else {
                    startupViewModel.pendingSystemManagedAuthorization = null
                    startupViewModel.systemManagedCallWentToBackground = false
                }
            }
            .onFailure { failure ->
                startupViewModel.pendingSystemManagedAuthorization = null
                startupViewModel.systemManagedCallWentToBackground = false
                if (authorization.source == DialSource.ONLINE) {
                    appContainer.repository.discardRecording()
                    viewModel.reportDialLaunchFailure(authorization.attemptId, failure)
                } else {
                    offlineViewModel.reportDialLaunchFailure(authorization.attemptId, failure)
                }
            }
    }

    private fun settleReturnedSystemManagedCall() {
        val authorization = startupViewModel.pendingSystemManagedAuthorization ?: return
        if (!startupViewModel.systemManagedCallWentToBackground) return
        startupViewModel.pendingSystemManagedAuthorization = null
        startupViewModel.systemManagedCallWentToBackground = false
        lifecycleScope.launch {
            // System-managed dialers often update CallLog shortly after returning.
            delay(SYSTEM_MANAGED_RESULT_GRACE_MILLIS)
            when (authorization.source) {
                DialSource.ONLINE -> {
                    runCatching { appContainer.repository.reconcilePending() }
                    runCatching { appContainer.repository.settleUnobservedCallAttempt(authorization.attemptId) }
                }
                DialSource.OFFLINE -> {
                    offlineViewModel.onReturnedToForeground()
                    runCatching { appContainer.offlineRepository.reconcilePending() }
                    runCatching { appContainer.offlineRepository.settleUnobservedCallAttempt(authorization.attemptId) }
                }
            }
        }
    }

    private fun isAuthorizationUsable(authorization: DialAuthorization): Boolean =
        when (authorization.source) {
            DialSource.ONLINE -> appContainer.appModeStore.mode.value == AppMode.ONLINE &&
                appContainer.repository.isLoggedIn
            DialSource.OFFLINE -> OfflineDialAccessPolicy.canAuthorize(
                appContainer.appModeStore.mode.value,
                appContainer.offlineRepository.unlocked.value,
            )
        }

    private suspend fun cancelAuthorization(authorization: DialAuthorization) {
        if (authorization.source == DialSource.ONLINE) {
            appContainer.repository.discardRecording()
            runCatching { appContainer.repository.cancelFailedCallAttempt(authorization.attemptId) }
        } else {
            appContainer.offlineRepository.cancelFailedCallAttempt(authorization.attemptId)
        }
    }

    private fun requiredPermissionsGranted(): Boolean {
        val missingPermissions = listOf(
            Manifest.permission.CALL_PHONE,
            Manifest.permission.READ_CALL_LOG,
            Manifest.permission.READ_PHONE_STATE,
        ).filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        if (BuildConfig.DEBUG) {
            Log.d(LOG_TAG, "Missing call permissions: ${missingPermissions.joinToString()}")
        }
        return missingPermissions.isEmpty()
    }

    private fun setTelemetryEnabled(enabled: Boolean) {
        appContainer.usageTelemetry.setEnabled(enabled)
        if (enabled) requestLocationPermissionIfNeeded()
    }

    private fun requestLocationPermissionIfNeeded() {
        refreshLocationPermissionStatus()
        val canRequestFromSystem = canRequestLocationPermissionFromSystem()
        if (
            !applicationOperationsStarted ||
            !appContainer.usageTelemetry.shouldAutoRequestLocationPermission(canRequestFromSystem)
        ) {
            return
        }
        launchLocationPermissionRequest()
    }

    private fun requestLocationPermissionFromSettings() {
        refreshLocationPermissionStatus()
        if (locationPermissionStatus.value == LocationPermissionStatus.PRECISE) return
        if (canRequestLocationPermissionFromSystem()) {
            launchLocationPermissionRequest()
        } else {
            startActivity(
                Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", packageName, null),
                ),
            )
        }
    }

    private fun launchLocationPermissionRequest() {
        appContainer.usageTelemetry.markLocationPermissionRequested()
        locationPermissionLauncher.launch(
            arrayOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION,
            ),
        )
    }

    private fun refreshLocationPermissionStatus() {
        val fineGranted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        val coarseGranted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        val canRequestFromSystem = canRequestLocationPermissionFromSystem()
        locationPermissionStatus.value = when {
            fineGranted -> LocationPermissionStatus.PRECISE
            coarseGranted && canRequestFromSystem -> LocationPermissionStatus.APPROXIMATE
            coarseGranted -> LocationPermissionStatus.APPROXIMATE_SETTINGS_REQUIRED
            canRequestFromSystem -> LocationPermissionStatus.REQUESTABLE
            else -> LocationPermissionStatus.SETTINGS_REQUIRED
        }
    }

    private fun canRequestLocationPermissionFromSystem(): Boolean {
        val shouldShowRationale = shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_FINE_LOCATION) ||
            shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_COARSE_LOCATION)
        val hasApproximateLocation = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        return UsageTelemetryLocationPermissionPolicy.canRequestFromSystem(
            promptCount = appContainer.usageTelemetry.locationPermissionPromptCount(),
            shouldShowRationale = shouldShowRationale,
            hasApproximateLocation = hasApproximateLocation,
        )
    }

    private companion object {
        const val LOG_TAG = "CallCenterActivity"
        const val OFFLINE_AUTO_LOCK_MILLIS = 60L * 60L * 1_000L
        const val SYSTEM_MANAGED_RESULT_GRACE_MILLIS = 5_000L
    }
}

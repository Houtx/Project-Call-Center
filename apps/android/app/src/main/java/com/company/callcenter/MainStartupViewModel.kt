package com.company.callcenter

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.company.callcenter.announcement.AppAnnouncement
import com.company.callcenter.announcement.AppAnnouncementManager
import com.company.callcenter.data.DialAuthorization
import com.company.callcenter.update.AppRelease
import com.company.callcenter.update.AppUpdateException
import com.company.callcenter.update.AppUpdateManager
import com.company.callcenter.update.StartupUpdateState
import com.company.callcenter.update.UpdateCheckResult
import com.company.callcenter.update.UpdateFailureReason
import com.company.callcenter.update.UpdatePolicy
import com.company.callcenter.update.VerifiedApk
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

internal class MainStartupViewModel(
    private val updateManagerProvider: () -> AppUpdateManager,
    private val announcementManager: AppAnnouncementManager,
    private val isUpdateCheckDisabled: () -> Boolean = {
        UpdatePolicy.isCheckDisabled(BuildConfig.DEBUG, BuildConfig.UPDATE_MANIFEST_URL)
    },
) : ViewModel() {
    private val _updateState = MutableStateFlow<StartupUpdateState>(StartupUpdateState.Checking)
    val updateState: StateFlow<StartupUpdateState> = _updateState.asStateFlow()

    private val _manualUpdateChecking = MutableStateFlow(false)
    val manualUpdateChecking: StateFlow<Boolean> = _manualUpdateChecking.asStateFlow()

    private val _announcement = MutableStateFlow<AppAnnouncement?>(null)
    val announcement: StateFlow<AppAnnouncement?> = _announcement.asStateFlow()

    private val _announcementCheckFinished = MutableStateFlow(false)
    val announcementCheckFinished: StateFlow<Boolean> = _announcementCheckFinished.asStateFlow()

    private val installRequestChannel = Channel<VerifiedApk>(capacity = Channel.BUFFERED)
    val installRequests = installRequestChannel.receiveAsFlow()

    private val toastChannel = Channel<String>(capacity = Channel.BUFFERED)
    val toastMessages = toastChannel.receiveAsFlow()

    var pendingRecordingAuthorization: DialAuthorization? = null
    var pendingSystemManagedAuthorization: DialAuthorization? = null
    var systemManagedCallWentToBackground: Boolean = false

    private var updateJob: Job? = null
    private var startupUpdateTriggered = false
    private var announcementCheckStarted = false

    fun beginStartupChecksIfNeeded() {
        beginAnnouncementCheckIfNeeded()
        if (!startupUpdateTriggered) {
            startupUpdateTriggered = true
            beginUpdateCheck()
        }
    }

    fun retryUpdateCheck() {
        beginUpdateCheck()
    }

    fun checkForUpdateFromSettings() {
        if (updateJob?.isActive == true || _manualUpdateChecking.value) return
        if (isUpdateCheckDisabled()) {
            viewModelScope.launch {
                toastChannel.send("当前调试版本未配置更新地址")
            }
            return
        }
        updateJob = viewModelScope.launch {
            _manualUpdateChecking.value = true
            try {
                when (val result = updateManagerProvider().checkForUpdate()) {
                    UpdateCheckResult.UpToDate -> {
                        toastChannel.send("当前已是最新版本 ${BuildConfig.VERSION_NAME}")
                    }
                    is UpdateCheckResult.UpdateRequired -> {
                        _manualUpdateChecking.value = false
                        downloadAndInstall(result.release)
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Throwable) {
                toastChannel.send(failure.toUpdateMessage())
            } finally {
                _manualUpdateChecking.value = false
            }
        }
    }

    fun markAnnouncementRead(current: AppAnnouncement): Boolean {
        if (!announcementManager.markRead(current)) return false
        _announcement.value = null
        return true
    }

    fun onInstallerOpened(verifiedApk: VerifiedApk) {
        _updateState.value = StartupUpdateState.InstallationPending(verifiedApk)
    }

    fun onInstallerPermissionRequired(verifiedApk: VerifiedApk) {
        _updateState.value = StartupUpdateState.PermissionRequired(verifiedApk)
    }

    fun onUpdateFailure(failure: Throwable) {
        _updateState.value = StartupUpdateState.Failed(failure.toUpdateMessage())
    }

    private fun beginUpdateCheck() {
        if (updateJob?.isActive == true) return
        if (isUpdateCheckDisabled()) {
            // Open-source Debug builds have no organization-specific release feed.
            // A Release build is rejected by Gradle unless the feed is configured.
            _updateState.value = StartupUpdateState.Ready
            return
        }
        _updateState.value = StartupUpdateState.Checking
        updateJob = viewModelScope.launch {
            try {
                when (val result = updateManagerProvider().checkForUpdate()) {
                    UpdateCheckResult.UpToDate -> _updateState.value = StartupUpdateState.Ready
                    is UpdateCheckResult.UpdateRequired -> downloadAndInstall(result.release)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Throwable) {
                _updateState.value = StartupUpdateState.Failed(failure.toUpdateMessage())
            }
        }
    }

    private fun beginAnnouncementCheckIfNeeded() {
        if (announcementCheckStarted) return
        announcementCheckStarted = true
        viewModelScope.launch {
            try {
                _announcement.value = announcementManager.fetchUnread()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // The announcement service is best-effort and must not block calling when unavailable.
            } finally {
                _announcementCheckFinished.value = true
            }
        }
    }

    private suspend fun downloadAndInstall(release: AppRelease) {
        _updateState.value = StartupUpdateState.Downloading(release, 0)
        var lastReportedBytes = 0L
        val verifiedApk = try {
            updateManagerProvider().downloadAndVerify(release) { downloaded, total ->
                if (downloaded == total || downloaded - lastReportedBytes >= PROGRESS_STEP_BYTES) {
                    lastReportedBytes = downloaded
                    val percent = ((downloaded * 100) / total).toInt().coerceIn(0, 100)
                    _updateState.value = StartupUpdateState.Downloading(release, percent)
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            _updateState.value = StartupUpdateState.Failed(failure.toUpdateMessage())
            return
        }
        installRequestChannel.send(verifiedApk)
    }

    private fun Throwable.toUpdateMessage(): String = when ((this as? AppUpdateException)?.reason) {
        UpdateFailureReason.NETWORK -> "无法连接更新服务器，请检查网络后重试"
        UpdateFailureReason.INVALID_METADATA -> "更新信息无效，请联系管理员"
        UpdateFailureReason.DOWNLOAD_FAILED -> "安装包下载失败，请重试"
        UpdateFailureReason.INTEGRITY_FAILED -> "安装包校验失败，请联系管理员"
        UpdateFailureReason.INVALID_APK -> "安装包签名或版本不正确，请联系管理员"
        UpdateFailureReason.INSTALLER_UNAVAILABLE -> "手机未找到可用的系统安装器"
        null -> "更新检查失败，请重试"
    }

    private companion object {
        const val PROGRESS_STEP_BYTES = 256L * 1024L
    }
}

internal class MainStartupViewModelFactory(
    private val updateManagerProvider: () -> AppUpdateManager,
    private val announcementManager: AppAnnouncementManager,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
        MainStartupViewModel(updateManagerProvider, announcementManager) as T
}

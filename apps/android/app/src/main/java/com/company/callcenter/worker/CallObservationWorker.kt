package com.company.callcenter.worker

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.company.callcenter.BuildConfig
import com.company.callcenter.CallCenterApplication
import com.company.callcenter.data.AppMode
import com.company.callcenter.data.remote.ApiRequestException
import com.company.callcenter.update.UpdateCheckResult
import com.company.callcenter.update.UpdatePolicy
import kotlinx.coroutines.CancellationException

class CallObservationWorker(
    appContext: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {
    override suspend fun doWork(): Result {
        return try {
            val container = (applicationContext as CallCenterApplication).container
            if (container.appModeStore.mode.value != AppMode.ONLINE) return Result.success()
            val updateCheckDisabled = UpdatePolicy.isCheckDisabled(
                BuildConfig.DEBUG,
                BuildConfig.UPDATE_MANIFEST_URL,
            )
            if (!updateCheckDisabled &&
                container.updateManager.checkForUpdate() != UpdateCheckResult.UpToDate
            ) {
                return Result.success()
            }
            if (container.appModeStore.mode.value != AppMode.ONLINE) return Result.success()
            val repository = container.repository
            if (!repository.isLoggedIn) return Result.success()
            repository.refreshSession()
            if (container.appModeStore.mode.value != AppMode.ONLINE) return Result.success()
            repository.reconcilePending()
            container.usageTelemetry.uploadIfDueNow(AppMode.ONLINE)
            if (container.appModeStore.mode.value != AppMode.ONLINE) return Result.success()
            repository.heartbeat()
            Result.success()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: ApiRequestException) {
            Log.w(LOG_TAG, "Online observation worker rejected (HTTP ${failure.statusCode})")
            if (failure.statusCode in 400..499 && failure.statusCode != 408 && failure.statusCode != 429) {
                Result.success()
            } else {
                Result.retry()
            }
        } catch (failure: Exception) {
            Log.w(LOG_TAG, "Online observation worker failed: ${failure.javaClass.simpleName}")
            Result.retry()
        }
    }

    private companion object {
        const val LOG_TAG = "CallObservationWorker"
    }
}

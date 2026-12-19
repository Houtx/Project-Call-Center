package com.company.callcenter.telephony

import android.Manifest
import android.content.ContentResolver
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.CallLog
import android.telephony.PhoneNumberUtils
import android.util.Log
import androidx.core.content.ContextCompat

data class MatchedCallLog(
    val id: Long,
    val startedAt: Long,
    val endedAt: Long,
    val durationSeconds: Int,
)

class CallLogReader(private val context: Context) {
    private val resolver: ContentResolver = context.contentResolver

    fun hasPermission(): Boolean = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.READ_CALL_LOG,
    ) == PackageManager.PERMISSION_GRANTED

    fun latestOutgoingId(): Long {
        if (!hasPermission()) return -1
        val projection = arrayOf(CallLog.Calls._ID)
        val selection = "${CallLog.Calls.TYPE} = ?"
        val selectionArgs = arrayOf(CallLog.Calls.OUTGOING_TYPE.toString())
        val sortOrder = "${CallLog.Calls._ID} DESC"
        try {
            val cursor = try {
                val queryArgs = Bundle().apply {
                    putString(ContentResolver.QUERY_ARG_SQL_SELECTION, selection)
                    putStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, selectionArgs)
                    putString(ContentResolver.QUERY_ARG_SQL_SORT_ORDER, sortOrder)
                    putInt(ContentResolver.QUERY_ARG_LIMIT, 1)
                }
                resolver.query(CallLog.Calls.CONTENT_URI, projection, queryArgs, null)
            } catch (_: IllegalArgumentException) {
                resolver.query(CallLog.Calls.CONTENT_URI, projection, selection, selectionArgs, sortOrder)
            } catch (_: UnsupportedOperationException) {
                resolver.query(CallLog.Calls.CONTENT_URI, projection, selection, selectionArgs, sortOrder)
            }
            cursor?.use {
                if (it.moveToFirst()) return it.getLong(0)
            }
        } catch (failure: RuntimeException) {
            Log.w(LOG_TAG, "CallLog baseline unavailable: ${failure.javaClass.simpleName}")
            return -1
        }
        return 0
    }

    fun findOutgoing(phone: String, baselineId: Long, initiatedAt: Long): MatchedCallLog? {
        if (!hasPermission()) return null
        val projection = arrayOf(
            CallLog.Calls._ID,
            CallLog.Calls.NUMBER,
            CallLog.Calls.DATE,
            CallLog.Calls.DURATION,
            CallLog.Calls.LAST_MODIFIED,
        )
        val selection = "${CallLog.Calls.TYPE} = ? AND ${CallLog.Calls._ID} > ? " +
            "AND ${CallLog.Calls.DATE} >= ? AND ${CallLog.Calls.DATE} <= ?"
        val args = arrayOf(
            CallLog.Calls.OUTGOING_TYPE.toString(),
            baselineId.toString(),
            (initiatedAt - MATCH_CLOCK_TOLERANCE_MS).toString(),
            (initiatedAt + DIAL_START_MATCH_WINDOW_MS).toString(),
        )
        try {
            resolver.query(
                CallLog.Calls.CONTENT_URI,
                projection,
                selection,
                args,
                "${CallLog.Calls.DATE} ASC",
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    val candidate = cursor.getString(1) ?: continue
                    if (!areSamePhoneNumber(phone, candidate)) continue
                    val startedAt = cursor.getLong(2)
                    val duration = cursor.getInt(3).coerceAtLeast(0)
                    val modifiedAt = cursor.getLong(4)
                    return MatchedCallLog(
                        id = cursor.getLong(0),
                        startedAt = startedAt,
                        endedAt = modifiedAt.coerceAtLeast(startedAt + duration * 1_000L),
                        durationSeconds = duration,
                    )
                }
            }
        } catch (failure: RuntimeException) {
            Log.w(LOG_TAG, "CallLog query unavailable: ${failure.javaClass.simpleName}")
        }
        return null
    }

    @Suppress("DEPRECATION")
    private fun areSamePhoneNumber(expected: String, candidate: String): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PhoneNumberUtils.areSamePhoneNumber(expected, candidate, "CN")
        } else {
            PhoneNumberUtils.compare(expected, candidate)
        }

    private companion object {
        const val LOG_TAG = "CallCenterCallLog"
        const val MATCH_CLOCK_TOLERANCE_MS = 10_000L
        const val DIAL_START_MATCH_WINDOW_MS = 2L * 60L * 1_000L
    }
}

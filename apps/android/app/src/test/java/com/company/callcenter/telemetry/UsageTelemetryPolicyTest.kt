package com.company.callcenter.telemetry

import com.company.callcenter.data.AppMode
import com.google.gson.Gson
import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class UsageTelemetryPolicyTest {
    @Test
    fun `disable password matches the local calendar date`() {
        val date = LocalDate.of(2026, 9, 6)

        assertTrue(UsageTelemetryDisablePolicy.isValid("20260906", date))
        assertFalse(UsageTelemetryDisablePolicy.isValid("20260905", date))
        assertFalse(UsageTelemetryDisablePolicy.isValid("2026-09-06", date))
    }

    @Test
    fun `accepts only well formed HTTPS endpoints without credentials or fragments`() {
        assertTrue(UsageTelemetryPolicy.isValidEndpoint("https://metrics.example.com/v1/events"))
        assertFalse(UsageTelemetryPolicy.isValidEndpoint(""))
        assertFalse(UsageTelemetryPolicy.isValidEndpoint("http://metrics.example.com/v1/events"))
        assertFalse(UsageTelemetryPolicy.isValidEndpoint("https://user:pass@metrics.example.com/events"))
        assertFalse(UsageTelemetryPolicy.isValidEndpoint("https://metrics.example.com/events#secret"))
        assertFalse(UsageTelemetryPolicy.isValidEndpoint("https://metrics.example.com:99999/events"))
        assertFalse(UsageTelemetryPolicy.isValidEndpoint("https://"))
    }

    @Test
    fun `requires telemetry to be enabled and a mode to be selected`() {
        assertFalse(
            UsageTelemetryPolicy.shouldAttempt(ENDPOINT, false, AppMode.ONLINE, TODAY, null),
        )
        assertFalse(
            UsageTelemetryPolicy.shouldAttempt(ENDPOINT, true, null, TODAY, null),
        )
        assertTrue(
            UsageTelemetryPolicy.shouldAttempt(ENDPOINT, true, AppMode.OFFLINE, TODAY, null),
        )
    }

    @Test
    fun `defaults to enabled only when an endpoint is available and no preference exists`() {
        assertTrue(UsageTelemetryPolicy.initialEnabled(true, false, false, false))
        assertFalse(UsageTelemetryPolicy.initialEnabled(false, false, false, false))
    }

    @Test
    fun `preserves stored opt out and receiver boundary`() {
        assertFalse(UsageTelemetryPolicy.initialEnabled(true, true, false, false))
        assertTrue(UsageTelemetryPolicy.initialEnabled(true, true, true, true))
        assertFalse(UsageTelemetryPolicy.initialEnabled(true, true, true, false))
    }

    @Test
    fun `new policy re-enables telemetry once for existing installations`() {
        assertTrue(
            UsageTelemetryPolicy.initialEnabled(
                endpointAvailable = true,
                hasStoredPreference = true,
                storedEnabled = false,
                endpointMatches = false,
                storedPolicyVersion = 0,
                currentPolicyVersion = 1,
            ),
        )
        assertTrue(
            UsageTelemetryPolicy.initialEnabled(
                endpointAvailable = true,
                hasStoredPreference = true,
                storedEnabled = true,
                endpointMatches = false,
                storedPolicyVersion = 1,
                currentPolicyVersion = UsageTelemetryPolicy.CURRENT_POLICY_VERSION,
            ),
        )
        assertFalse(
            UsageTelemetryPolicy.initialEnabled(
                endpointAvailable = true,
                hasStoredPreference = true,
                storedEnabled = false,
                endpointMatches = false,
                storedPolicyVersion = UsageTelemetryPolicy.CURRENT_POLICY_VERSION,
                currentPolicyVersion = UsageTelemetryPolicy.CURRENT_POLICY_VERSION,
            ),
        )
        assertFalse(
            UsageTelemetryPolicy.initialEnabled(
                endpointAvailable = false,
                hasStoredPreference = true,
                storedEnabled = false,
                endpointMatches = false,
                storedPolicyVersion = 0,
                currentPolicyVersion = UsageTelemetryPolicy.CURRENT_POLICY_VERSION,
            ),
        )
    }

    @Test
    fun `allows at most one attempt per local calendar date`() {
        assertFalse(
            UsageTelemetryPolicy.shouldAttempt(ENDPOINT, true, AppMode.ONLINE, TODAY, TODAY),
        )
        assertTrue(
            UsageTelemetryPolicy.shouldAttempt(ENDPOINT, true, AppMode.ONLINE, "2026-08-20", TODAY),
        )
    }

    @Test
    fun `disabled endpoint never schedules an attempt`() {
        assertFalse(
            UsageTelemetryPolicy.shouldAttempt("", true, AppMode.ONLINE, TODAY, null),
        )
    }

    @Test
    fun `metrics upload throttle coalesces initial uploads and enforces cooldown`() {
        val now = 1_000_000L
        assertEquals(
            UsageTelemetryUploadThrottlePolicy.DEFAULT_COALESCE_MILLIS,
            UsageTelemetryUploadThrottlePolicy.delayBeforeUploadMillis(0L, now),
        )
        assertEquals(
            UsageTelemetryUploadThrottlePolicy.DEFAULT_COALESCE_MILLIS,
            UsageTelemetryUploadThrottlePolicy.delayBeforeUploadMillis(
                now - UsageTelemetryUploadThrottlePolicy.DEFAULT_COOLDOWN_MILLIS,
                now,
            ),
        )
        assertEquals(
            120_000L,
            UsageTelemetryUploadThrottlePolicy.delayBeforeUploadMillis(now - 60_000L, now),
        )
        assertEquals(
            UsageTelemetryUploadThrottlePolicy.DEFAULT_COALESCE_MILLIS,
            UsageTelemetryUploadThrottlePolicy.delayBeforeUploadMillis(now - 178_000L, now),
        )
        assertEquals(
            UsageTelemetryUploadThrottlePolicy.DEFAULT_COALESCE_MILLIS,
            UsageTelemetryUploadThrottlePolicy.delayBeforeUploadMillis(now + 10_000L, now),
        )
    }

    @Test
    fun `payload contains only the approved aggregate fields`() {
        val payload = UsageTelemetryPayload(
            anonymousId = "anonymous-id",
            date = TODAY,
            appVersion = "1.0.0",
            androidApi = 35,
            mode = "offline",
            locale = "zh-CN",
            timezone = "Asia/Shanghai",
            dailyMetrics = listOf(
                UsageTelemetryDailyMetric(
                    date = TODAY,
                    mode = "offline",
                    callCount = 3,
                    connectedCount = 1,
                    notConnectedCount = 1,
                    unknownCount = 1,
                    totalDurationSeconds = 60,
                ),
            ),
        )

        val keys = JsonParser.parseString(Gson().toJson(payload)).asJsonObject.keySet()

        assertEquals(
            setOf(
                "anonymousId",
                "date",
                "appVersion",
                "androidApi",
                "mode",
                "locale",
                "timezone",
                "dailyMetrics",
                "locations",
            ),
            keys,
        )
        val serialized = JsonParser.parseString(Gson().toJson(payload)).asJsonObject
        assertEquals(
            setOf(
                "date",
                "mode",
                "callCount",
                "connectedCount",
                "notConnectedCount",
                "unknownCount",
                "totalDurationSeconds",
            ),
            serialized.getAsJsonArray("dailyMetrics")[0].asJsonObject.keySet(),
        )
    }

    @Test
    fun `location payload field names are stable`() {
        val location = UsageTelemetryDailyLocation(
            date = TODAY,
            latitudeE7 = 312_304_160,
            longitudeE7 = 1_214_737_010,
            accuracyMeters = 32.5f,
            capturedAt = "2026-08-19T01:18:36Z",
        )

        assertEquals(
            setOf("date", "latitudeE7", "longitudeE7", "accuracyMeters", "capturedAt"),
            JsonParser.parseString(Gson().toJson(location)).asJsonObject.keySet(),
        )
    }

    @Test
    fun `location capture runs once per local date and retries with a limit`() {
        val now = 10_000_000L
        assertTrue(
            UsageTelemetryLocationPolicy.shouldAttempt(TODAY, null, null, 0, 0, now),
        )
        assertFalse(
            UsageTelemetryLocationPolicy.shouldAttempt(TODAY, TODAY, null, 0, 0, now),
        )
        assertFalse(
            UsageTelemetryLocationPolicy.shouldAttempt(TODAY, null, TODAY, 1, now - 60_000L, now),
        )
        assertTrue(
            UsageTelemetryLocationPolicy.shouldAttempt(TODAY, null, TODAY, 1, now - 300_000L, now),
        )
        assertFalse(
            UsageTelemetryLocationPolicy.shouldAttempt(TODAY, null, TODAY, 3, now - 300_000L, now),
        )
        assertTrue(
            UsageTelemetryLocationPolicy.shouldAttempt("2026-08-20", TODAY, TODAY, 3, now, now),
        )
    }

    @Test
    fun `fresh fixes received after acquisition started are accepted`() {
        val requestStarted = 100_000L
        val capturedAt = requestStarted + 1_000
        val callbackAt = requestStarted + 1_100
        assertTrue(UsageTelemetryLocationPolicy.isFresh(capturedAt, callbackAt, 120_000))
        assertFalse(UsageTelemetryLocationPolicy.isFresh(callbackAt - 120_001, callbackAt, 120_000))
        assertFalse(UsageTelemetryLocationPolicy.isFresh(callbackAt + 1, callbackAt, 120_000))
    }

    @Test
    fun `location permission can be requested twice before settings are required`() {
        assertTrue(UsageTelemetryLocationPermissionPolicy.canRequestFromSystem(0, false))
        assertTrue(UsageTelemetryLocationPermissionPolicy.canRequestFromSystem(1, true))
        assertTrue(
            UsageTelemetryLocationPermissionPolicy.canRequestFromSystem(
                promptCount = 1,
                shouldShowRationale = false,
                hasApproximateLocation = true,
            ),
        )
        assertFalse(UsageTelemetryLocationPermissionPolicy.canRequestFromSystem(1, false))
        assertFalse(UsageTelemetryLocationPermissionPolicy.canRequestFromSystem(2, true))
    }

    @Test
    fun `automatic location permission prompt runs at most once per local date`() {
        assertTrue(
            UsageTelemetryLocationPermissionPolicy.shouldAutoRequest(
                promptCount = 0,
                lastPromptDate = null,
                localDate = TODAY,
                canRequestFromSystem = true,
            ),
        )
        assertFalse(
            UsageTelemetryLocationPermissionPolicy.shouldAutoRequest(
                promptCount = 1,
                lastPromptDate = TODAY,
                localDate = TODAY,
                canRequestFromSystem = true,
            ),
        )
        assertTrue(
            UsageTelemetryLocationPermissionPolicy.shouldAutoRequest(
                promptCount = 1,
                lastPromptDate = TODAY,
                localDate = "2026-08-20",
                canRequestFromSystem = true,
            ),
        )
        assertFalse(
            UsageTelemetryLocationPermissionPolicy.shouldAutoRequest(
                promptCount = 2,
                lastPromptDate = TODAY,
                localDate = "2026-08-20",
                canRequestFromSystem = true,
            ),
        )
        assertFalse(
            UsageTelemetryLocationPermissionPolicy.shouldAutoRequest(
                promptCount = 1,
                lastPromptDate = TODAY,
                localDate = "2026-08-20",
                canRequestFromSystem = false,
            ),
        )
    }

    private companion object {
        const val ENDPOINT = "https://metrics.example.com/v1/events"
        const val TODAY = "2026-08-19"
    }
}

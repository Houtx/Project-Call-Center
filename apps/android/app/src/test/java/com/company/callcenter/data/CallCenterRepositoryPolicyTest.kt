package com.company.callcenter.data

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response
import java.io.IOException
import java.net.SocketTimeoutException

class CallCenterRepositoryPolicyTest {
    @Test
    fun `treats connectivity errors and server 5xx as transient during server validation`() {
        assertTrue(CallCenterRepository.isTransientServerValidationFailure(IOException("offline")))
        assertTrue(CallCenterRepository.isTransientServerValidationFailure(SocketTimeoutException("timeout")))
        assertTrue(CallCenterRepository.isTransientServerValidationFailure(httpException(502)))
        assertTrue(CallCenterRepository.isTransientServerValidationFailure(httpException(503)))

        assertFalse(CallCenterRepository.isTransientServerValidationFailure(httpException(404)))
        assertFalse(CallCenterRepository.isTransientServerValidationFailure(httpException(400)))
        assertFalse(CallCenterRepository.isTransientServerValidationFailure(ServerVerificationException("not crm")))
        assertFalse(CallCenterRepository.isTransientServerValidationFailure(IllegalArgumentException("bad url")))
    }

    @Test
    fun `classifies permanent recording upload rejections without abandoning retryable failures`() {
        assertTrue(CallCenterRepository.isPermanentRecordingRejection(400))
        assertTrue(CallCenterRepository.isPermanentRecordingRejection(403))
        assertTrue(CallCenterRepository.isPermanentRecordingRejection(404))
        assertTrue(CallCenterRepository.isPermanentRecordingRejection(409))
        assertTrue(CallCenterRepository.isPermanentRecordingRejection(413))
        assertTrue(CallCenterRepository.isPermanentRecordingRejection(422))

        assertFalse(CallCenterRepository.isPermanentRecordingRejection(401))
        assertFalse(CallCenterRepository.isPermanentRecordingRejection(408))
        assertFalse(CallCenterRepository.isPermanentRecordingRejection(429))
        assertFalse(CallCenterRepository.isPermanentRecordingRejection(500))
        assertFalse(CallCenterRepository.isPermanentRecordingRejection(503))
    }

    private fun httpException(code: Int): HttpException = HttpException(
        Response.error<Any>(code, "{}".toResponseBody("application/json".toMediaType())),
    )
}

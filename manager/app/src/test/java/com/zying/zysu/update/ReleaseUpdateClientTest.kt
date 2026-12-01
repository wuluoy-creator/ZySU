package com.zying.zysu.update

import com.zying.zysu.ui.util.module.LatestVersionInfo
import okhttp3.MediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody
import okio.Buffer
import okio.ForwardingSource
import okio.buffer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

class ReleaseUpdateClientTest {
    @Test
    fun fetchesReleaseThenMetadataAndClosesBothResponses() {
        val release = TrackedBody(releaseJson())
        val metadata = TrackedBody(
            """{"schema_version":1,"version_code":12000,"version_name":"v1.8.2",
                "apk":{"name":"modern.apk","size":100,"sha256":"${"ab".repeat(32)}"}}""",
        )
        val requests = mutableListOf<String>()
        val client = client { request ->
            val url = request.url.toString()
            requests += url
            response(request, if (url == releaseUrl) release else metadata)
        }
        val warnings = mutableListOf<String>()

        val result = checkLatestRelease({ client }) { message, _ -> warnings += message }

        assertEquals(12000, result.versionCode)
        assertEquals("1.8.2", result.versionName)
        assertEquals("${assetUrl}modern.apk", result.downloadUrl)
        assertEquals(listOf(releaseUrl, metadataUrl), requests)
        assertTrue(release.closed && metadata.closed)
        assertTrue(warnings.isEmpty())
    }

    @Test
    fun metadataHttpFailureFallsBackAndClosesTheErrorResponse() {
        val unavailable = TrackedBody("{}")
        val client = client { request ->
            if (request.url.toString() == releaseUrl) {
                response(request, TrackedBody(releaseJson()))
            } else {
                response(request, unavailable, code = 503)
            }
        }
        val warnings = mutableListOf<Pair<String, String?>>()

        val result = checkLatestRelease({ client }) { message, error -> warnings += message to error.message }

        assertEquals(11000, result.versionCode)
        assertEquals("${assetUrl}$legacyApk", result.downloadUrl)
        assertEquals<List<Pair<String, String?>>>(
            listOf("Release metadata unavailable; checking APK name" to "HTTP 503 for release metadata"),
            warnings,
        )
        assertTrue(unavailable.closed)
    }

    @Test
    fun missingClientReturnsDefaultAndPreservesTheOriginalFailure() {
        val missing = IllegalStateException("Client is not ready")
        val warnings = mutableListOf<Pair<String, Throwable>>()

        val result = checkLatestRelease({ throw missing }) { message, error -> warnings += message to error }

        assertEquals(LatestVersionInfo(), result)
        val warning = warnings.single()
        assertEquals("Failed to check release update", warning.first)
        assertSame(missing, warning.second)
    }

    @Test
    fun unrecognizedReleaseReturnsDefaultWithoutFurtherRequestsOrWarnings() {
        val requests = mutableListOf<String>()
        val client = client { request ->
            requests += request.url.toString()
            response(request, TrackedBody("{}"))
        }
        val warnings = mutableListOf<String>()

        val result = checkLatestRelease({ client }) { message, _ -> warnings += message }

        assertEquals(LatestVersionInfo(), result)
        assertEquals(listOf(releaseUrl), requests)
        assertTrue(warnings.isEmpty())
    }

    @Test
    fun unknownLengthMetadataAboveLimitFallsBackAndClosesTheResponse() {
        val oversized = TrackedBody(" ".repeat(256 * 1024 + 1), length = -1)
        val client = client { request ->
            val body = if (request.url.toString() == releaseUrl) TrackedBody(releaseJson()) else oversized
            response(request, body)
        }
        val warnings = mutableListOf<Pair<String, String?>>()

        val result = checkLatestRelease({ client }) { message, error -> warnings += message to error.message }

        assertEquals(11000, result.versionCode)
        assertEquals<List<Pair<String, String?>>>(
            listOf("Release metadata unavailable; checking APK name" to "Release metadata exceeds the size limit"),
            warnings,
        )
        assertTrue(oversized.closed)
    }

    @Test
    fun rejectsAnInsecureFinalReleaseUrlAndClosesTheResponse() {
        val release = TrackedBody(releaseJson())
        val client = client { request ->
            response(request.newBuilder().url("http://example.test/release").build(), release)
        }
        val warnings = mutableListOf<Pair<String, String?>>()

        val result = checkLatestRelease({ client }) { message, error -> warnings += message to error.message }

        assertEquals(LatestVersionInfo(), result)
        assertEquals<List<Pair<String, String?>>>(
            listOf("Failed to check release update" to "Release metadata redirected to an insecure URL"),
            warnings,
        )
        assertTrue(release.closed)
    }

    private fun releaseJson() = """
        {"tag_name":"v1.8.0","assets":[
            {"name":"modern.apk","browser_download_url":"${assetUrl}modern.apk","size":100},
            {"name":"$legacyApk","browser_download_url":"${assetUrl}$legacyApk","size":100},
            {"name":"update.json","browser_download_url":"$metadataUrl"}
        ]}
    """.trimIndent()

    private fun client(respond: (Request) -> Response): OkHttpClient =
        OkHttpClient.Builder().addInterceptor { respond(it.request()) }.build()

    private fun response(request: Request, body: ResponseBody, code: Int = 200) = Response.Builder()
        .request(request)
        .protocol(Protocol.HTTP_1_1)
        .code(code)
        .message("Test response")
        .body(body)
        .build()

    private class TrackedBody(content: String, private val length: Long = content.toByteArray().size.toLong()) :
        ResponseBody() {
        var closed = false
            private set

        private val bufferedSource = object : ForwardingSource(Buffer().writeUtf8(content)) {
            override fun close() {
                closed = true
                super.close()
            }
        }.buffer()

        override fun contentType(): MediaType? = null
        override fun contentLength(): Long = length
        override fun source() = bufferedSource
    }

    private companion object {
        const val releaseUrl = "https://api.github.com/repos/wuluoy-creator/ZySU/releases/latest"
        const val assetUrl = "https://github.com/wuluoy-creator/ZySU/releases/download/v1.8.0/"
        const val metadataUrl = "${assetUrl}update.json"
        const val legacyApk = "ZySU_v1.8.0_11000-arm64-v8a-release.apk"
    }
}

package com.zying.zysu.update

import com.zying.zysu.ui.util.module.LatestVersionInfo
import okhttp3.OkHttpClient
import okhttp3.Request

private const val LATEST_RELEASE_URL = "https://api.github.com/repos/wuluoy-creator/ZySU/releases/latest"
private const val MAX_RELEASE_BYTES = 1024L * 1024
private const val MAX_METADATA_BYTES = 256L * 1024

internal fun checkLatestRelease(
    clientProvider: () -> OkHttpClient,
    onWarning: (String, Throwable) -> Unit,
): LatestVersionInfo {
    val defaultValue = LatestVersionInfo()
    return runCatching {
        val release = ReleaseUpdateParser.parseRelease(
            requestReleaseJson(clientProvider, LATEST_RELEASE_URL, MAX_RELEASE_BYTES),
        ) ?: return defaultValue
        val metadata = release.metadataUrl?.let { url ->
            runCatching { requestReleaseJson(clientProvider, url, MAX_METADATA_BYTES) }
                .onFailure { onWarning("Release metadata unavailable; checking APK name", it) }
                .getOrNull()
        }
        release.latestVersion(metadata) ?: defaultValue
    }.onFailure { onWarning("Failed to check release update", it) }
        .getOrDefault(defaultValue)
}

private fun requestReleaseJson(
    clientProvider: () -> OkHttpClient,
    url: String,
    maxBytes: Long,
): String {
    val request = Request.Builder().url(url).build()
    return clientProvider().newCall(request).execute().use { response ->
        check(response.isSuccessful) { "HTTP ${response.code} for release metadata" }
        check(response.request.url.isHttps) { "Release metadata redirected to an insecure URL" }
        val body = checkNotNull(response.body) { "Empty release metadata response" }
        check(body.contentLength() <= maxBytes) { "Release metadata exceeds the size limit" }
        val source = body.source()
        source.request(maxBytes + 1)
        check(source.buffer.size <= maxBytes) { "Release metadata exceeds the size limit" }
        source.readUtf8()
    }
}

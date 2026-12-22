// SPDX-License-Identifier: MIT — Copyright (c) 2026 Musa Su
package io.github.pringless01.ailesaglik.update

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.net.toUri
import io.github.pringless01.ailesaglik.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

data class ReleaseUpdateInfo(
    val tagName: String,
    val versionLabel: String,
    val title: String,
    val notes: String,
    val apkDownloadUrl: String,
    val apkSizeBytes: Long,
    val htmlUrl: String
)

sealed interface UpdateUiState {
    data object Idle : UpdateUiState
    data object Checking : UpdateUiState
    data class UpToDate(val currentVersion: String) : UpdateUiState
    data class Available(val info: ReleaseUpdateInfo) : UpdateUiState
    data class Error(val message: String, val fallbackUrl: String? = null) : UpdateUiState
}

/**
 * Checks GitHub Releases metadata over HTTPS and hands off verified release links to the user's
 * system browser so the app itself never downloads or installs APKs.
 */
class AppUpdateManager(
    private val context: Context,
    private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()
) {
    private val json = Json { ignoreUnknownKeys = true }

    private val _state = MutableStateFlow<UpdateUiState>(UpdateUiState.Idle)
    val state: StateFlow<UpdateUiState> = _state.asStateFlow()

    suspend fun checkForUpdates(manual: Boolean) = withContext(Dispatchers.IO) {
        if (manual || _state.value is UpdateUiState.Idle || _state.value is UpdateUiState.Error) {
            _state.value = UpdateUiState.Checking
        }

        val releaseObj = fetchLatestReleaseObject()
        if (releaseObj == null) {
            if (manual) {
                _state.value = UpdateUiState.Error(
                    message = "Güncelleme bilgisi alınamadı",
                    fallbackUrl = RELEASES_PAGE_URL
                )
            } else {
                _state.value = UpdateUiState.Idle
            }
            return@withContext
        }

        val info = parseReleaseInfo(releaseObj)
        if (info == null) {
            if (manual) {
                _state.value = UpdateUiState.Error(
                    message = "Uygun APK sürümü bulunamadı",
                    fallbackUrl = RELEASES_PAGE_URL
                )
            } else {
                _state.value = UpdateUiState.Idle
            }
            return@withContext
        }

        if (SemanticVersion.isRemoteNewer(BuildConfig.VERSION_NAME, info.tagName)) {
            _state.value = UpdateUiState.Available(info)
        } else {
            _state.value = if (manual) {
                UpdateUiState.UpToDate(BuildConfig.VERSION_NAME)
            } else {
                UpdateUiState.Idle
            }
        }
    }

    fun openUpdateInBrowser(info: ReleaseUpdateInfo): Boolean {
        val targetUrl = SemanticVersion.resolveSafeBrowserUpdateUrl(
            apkDownloadUrl = info.apkDownloadUrl,
            htmlUrl = info.htmlUrl,
            fallbackUrl = RELEASES_PAGE_URL
        )
        return runCatching {
            val intent = Intent(Intent.ACTION_VIEW, targetUrl.toUri()).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }.onFailure {
            _state.value = UpdateUiState.Error(
                message = "Tarayıcı açılamadı",
                fallbackUrl = RELEASES_PAGE_URL
            )
        }.isSuccess
    }

    private fun fetchLatestReleaseObject(): JsonObject? {
        val latestReq = Request.Builder()
            .url(LATEST_RELEASE_API)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "AileSaglik-Android/${BuildConfig.VERSION_NAME}")
            .build()

        runCatching {
            okHttpClient.newCall(latestReq).execute().use { resp ->
                if (resp.isSuccessful) {
                    val body = resp.body?.string().orEmpty()
                    return json.parseToJsonElement(body).jsonObject
                }
                if (resp.code != 404) {
                    return null
                }
            }
        }.onFailure { return null }

        // Fallback when no stable release exists yet
        val listReq = Request.Builder()
            .url(LIST_RELEASES_API)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "AileSaglik-Android/${BuildConfig.VERSION_NAME}")
            .build()

        return runCatching {
            okHttpClient.newCall(listReq).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val arr: JsonArray = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonArray
                arr.map { it.jsonObject }
                    .firstOrNull { it["draft"]?.jsonPrimitive?.booleanOrNull != true }
            }
        }.getOrNull()
    }

    private fun parseReleaseInfo(obj: JsonObject): ReleaseUpdateInfo? {
        val tagName = obj["tag_name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        if (tagName.isEmpty()) return null
        val assets = obj["assets"]?.jsonArray ?: return null
        val apkAssets = assets
            .map { it.jsonObject }
            .filter { asset ->
                val url = asset["browser_download_url"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val name = asset["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
                name.endsWith(".apk", ignoreCase = true) &&
                    SemanticVersion.isAllowedGitHubApkUrl(url)
            }
        val chosenName = ReleaseAssetSelector.selectApk(
            assetNames = apkAssets.map { it["name"]?.jsonPrimitive?.contentOrNull.orEmpty() },
            supportedAbis = Build.SUPPORTED_ABIS.toList()
        ) ?: return null
        val apkAsset = apkAssets.first {
            it["name"]?.jsonPrimitive?.contentOrNull == chosenName
        }

        val downloadUrl = apkAsset["browser_download_url"]?.jsonPrimitive?.contentOrNull ?: return null
        val sizeBytes = apkAsset["size"]?.jsonPrimitive?.longOrNull ?: 0L
        val versionLabel = tagName.removePrefix("v").removePrefix("V")
        val title = obj["name"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: tagName
        val notes = obj["body"]?.jsonPrimitive?.contentOrNull.orEmpty().trim()
        val htmlUrl = obj["html_url"]?.jsonPrimitive?.contentOrNull.orEmpty().ifBlank { RELEASES_PAGE_URL }

        return ReleaseUpdateInfo(
            tagName = tagName,
            versionLabel = versionLabel,
            title = title,
            notes = notes,
            apkDownloadUrl = downloadUrl,
            apkSizeBytes = sizeBytes,
            htmlUrl = htmlUrl
        )
    }

    companion object {
        private const val LATEST_RELEASE_API =
            "https://api.github.com/repos/pringless01/aile-saglik/releases/latest"
        private const val LIST_RELEASES_API =
            "https://api.github.com/repos/pringless01/aile-saglik/releases?per_page=5"
        const val RELEASES_PAGE_URL =
            "https://github.com/pringless01/aile-saglik/releases"
    }
}

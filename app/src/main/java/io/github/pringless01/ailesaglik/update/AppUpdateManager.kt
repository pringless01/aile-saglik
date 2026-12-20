// SPDX-License-Identifier: MIT — Copyright (c) 2026 Musa Su
package io.github.pringless01.ailesaglik.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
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
import java.io.File
import java.io.FileOutputStream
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
    data class Downloading(val info: ReleaseUpdateInfo, val progressPercent: Int) : UpdateUiState
    data class NeedsInstallPermission(val info: ReleaseUpdateInfo, val apkFile: File) : UpdateUiState
    data class ReadyToInstall(val info: ReleaseUpdateInfo, val apkFile: File) : UpdateUiState
    data class Error(val message: String, val fallbackUrl: String? = null) : UpdateUiState
}

/**
 * Serverless GitHub Releases self-updater that downloads verified APKs into cacheDir/updates,
 * checks package ID and versionCode >= current version, and launches the system installer so
 * Room database and DataStore data stay intact across updates.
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

    suspend fun downloadAndInstall(info: ReleaseUpdateInfo) = withContext(Dispatchers.IO) {
        if (!SemanticVersion.isAllowedGitHubApkUrl(info.apkDownloadUrl)) {
            _state.value = UpdateUiState.Error(
                message = "Güvenilmeyen indirme adresi reddedildi",
                fallbackUrl = info.htmlUrl.ifBlank { RELEASES_PAGE_URL }
            )
            return@withContext
        }

        val updatesDir = File(context.cacheDir, UPDATES_DIR_NAME).apply {
            if (exists()) listFiles()?.forEach { it.delete() }
            mkdirs()
        }
        val safeName = info.versionLabel.replace(Regex("""[^0-9A-Za-z._-]"""), "_")
        val partFile = File(updatesDir, "aile-saglik-$safeName.apk.part")
        val apkFile = File(updatesDir, "aile-saglik-$safeName.apk")

        _state.value = UpdateUiState.Downloading(info, progressPercent = 0)

        try {
            val request = Request.Builder()
                .url(info.apkDownloadUrl)
                .header("Accept", "application/octet-stream")
                .build()

            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    _state.value = UpdateUiState.Error(
                        message = "İndirme başarısız (HTTP ${response.code})",
                        fallbackUrl = info.htmlUrl.ifBlank { RELEASES_PAGE_URL }
                    )
                    return@withContext
                }
                val body = response.body ?: run {
                    _state.value = UpdateUiState.Error(
                        message = "Boş yanıt alındı",
                        fallbackUrl = info.htmlUrl.ifBlank { RELEASES_PAGE_URL }
                    )
                    return@withContext
                }

                val totalBytes = body.contentLength().takeIf { it > 0L } ?: info.apkSizeBytes
                var downloadedBytes = 0L
                var lastReportedPercent = -1

                body.byteStream().use { input ->
                    FileOutputStream(partFile).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            downloadedBytes += read
                            if (totalBytes > 0L) {
                                val percent = ((downloadedBytes * 100L) / totalBytes)
                                    .toInt()
                                    .coerceIn(0, 99)
                                if (percent != lastReportedPercent) {
                                    lastReportedPercent = percent
                                    _state.value = UpdateUiState.Downloading(info, percent)
                                }
                            }
                        }
                        output.flush()
                    }
                }
            }

            if (apkFile.exists()) apkFile.delete()
            if (!partFile.renameTo(apkFile)) {
                partFile.copyTo(apkFile, overwrite = true)
                partFile.delete()
            }

            val archiveInfo = context.packageManager.getPackageArchiveInfo(apkFile.absolutePath, 0)
            if (archiveInfo == null || archiveInfo.packageName != context.packageName) {
                apkFile.delete()
                _state.value = UpdateUiState.Error(
                    message = "İndirilen APK doğrulanamadı",
                    fallbackUrl = info.htmlUrl.ifBlank { RELEASES_PAGE_URL }
                )
                return@withContext
            }

            val remoteCode = PackageInfoCompat.getLongVersionCode(archiveInfo)
            if (remoteCode < BuildConfig.VERSION_CODE.toLong()) {
                apkFile.delete()
                _state.value = UpdateUiState.Error(
                    message = "İndirilen sürüm mevcut sürümden eski",
                    fallbackUrl = info.htmlUrl.ifBlank { RELEASES_PAGE_URL }
                )
                return@withContext
            }

            if (hasSignatureMismatch(apkFile.absolutePath)) {
                apkFile.delete()
                _state.value = UpdateUiState.Error(
                    message = "Cihazdaki uygulama farklı bir geliştirici (debug) imzasıyla kurulmuş. Tek seferlik mevcut uygulamayı kaldırıp GitHub APK'sını kurun; sonraki güncellemeler verileriniz silinmeden otomatik kurulacaktır.",
                    fallbackUrl = info.htmlUrl.ifBlank { RELEASES_PAGE_URL }
                )
                return@withContext
            }

            withContext(Dispatchers.Main) {
                promptInstall(info, apkFile)
            }
        } catch (err: Exception) {
            partFile.delete()
            _state.value = UpdateUiState.Error(
                message = err.message ?: "Güncelleme indirilemedi",
                fallbackUrl = info.htmlUrl.ifBlank { RELEASES_PAGE_URL }
            )
        }
    }

    fun promptInstall(info: ReleaseUpdateInfo, apkFile: File) {
        if (!apkFile.isFile) {
            _state.value = UpdateUiState.Error(
                message = "Güncelleme dosyası bulunamadı",
                fallbackUrl = info.htmlUrl.ifBlank { RELEASES_PAGE_URL }
            )
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()
        ) {
            _state.value = UpdateUiState.NeedsInstallPermission(info, apkFile)
            return
        }

        runCatching {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            _state.value = UpdateUiState.ReadyToInstall(info, apkFile)
        }.onFailure { err ->
            _state.value = UpdateUiState.Error(
                message = err.message ?: "Kurulum başlatılamadı",
                fallbackUrl = info.htmlUrl.ifBlank { RELEASES_PAGE_URL }
            )
        }
    }

    fun openUnknownSourcesSettings() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        runCatching {
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                "package:${context.packageName}".toUri()
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }

    fun onAppResumed() {
        val current = _state.value
        if (current is UpdateUiState.NeedsInstallPermission &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            context.packageManager.canRequestPackageInstalls()
        ) {
            promptInstall(current.info, current.apkFile)
        }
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
        val apkAsset = assets
            .map { it.jsonObject }
            .firstOrNull { asset ->
                val url = asset["browser_download_url"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val name = asset["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
                name.endsWith(".apk", ignoreCase = true) &&
                    SemanticVersion.isAllowedGitHubApkUrl(url)
            } ?: return null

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

    @Suppress("DEPRECATION")
    private fun hasSignatureMismatch(apkPath: String): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false
        return runCatching {
            val pm = context.packageManager
            val flags = PackageManager.GET_SIGNING_CERTIFICATES
            val installedInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(
                    context.packageName,
                    PackageManager.PackageInfoFlags.of(flags.toLong())
                )
            } else {
                pm.getPackageInfo(context.packageName, flags)
            }
            val archiveInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(
                    apkPath,
                    PackageManager.PackageInfoFlags.of(flags.toLong())
                )
            } else {
                pm.getPackageArchiveInfo(apkPath, flags)
            }

            val installedSigning = installedInfo.signingInfo ?: return false
            val archiveSigning = archiveInfo?.signingInfo ?: return false

            val installedSigners = if (installedSigning.hasMultipleSigners()) {
                installedSigning.apkContentsSigners
            } else {
                installedSigning.signingCertificateHistory
            }?.map { it.toCharsString() }?.toSet().orEmpty()

            val archiveSigners = if (archiveSigning.hasMultipleSigners()) {
                archiveSigning.apkContentsSigners
            } else {
                archiveSigning.signingCertificateHistory
            }?.map { it.toCharsString() }?.toSet().orEmpty()

            if (installedSigners.isEmpty() || archiveSigners.isEmpty()) {
                false
            } else {
                installedSigners.intersect(archiveSigners).isEmpty()
            }
        }.getOrDefault(false)
    }

    companion object {
        private const val UPDATES_DIR_NAME = "updates"
        private const val LATEST_RELEASE_API =
            "https://api.github.com/repos/pringless01/aile-saglik/releases/latest"
        private const val LIST_RELEASES_API =
            "https://api.github.com/repos/pringless01/aile-saglik/releases?per_page=5"
        const val RELEASES_PAGE_URL =
            "https://github.com/pringless01/aile-saglik/releases"
    }
}

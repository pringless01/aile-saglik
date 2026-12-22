// SPDX-License-Identifier: MIT — Copyright (c) 2026 Musa Su
package io.github.pringless01.ailesaglik.update

/**
 * Pure-Kotlin semantic version parser/comparator and download URL allowlist
 * for GitHub Releases self-updates.
 */
data class SemanticVersion(
    val major: Int,
    val minor: Int,
    val patch: Int,
    val preRelease: String? = null
) : Comparable<SemanticVersion> {

    override fun compareTo(other: SemanticVersion): Int {
        if (major != other.major) return major.compareTo(other.major)
        if (minor != other.minor) return minor.compareTo(other.minor)
        if (patch != other.patch) return patch.compareTo(other.patch)
        return when {
            preRelease == null && other.preRelease == null -> 0
            preRelease == null -> 1 // stable > pre-release
            other.preRelease == null -> -1 // pre-release < stable
            else -> preRelease.compareTo(other.preRelease, ignoreCase = true)
        }
    }

    companion object {
        private const val ALLOWED_DOWNLOAD_PREFIX =
            "https://github.com/pringless01/aile-saglik/releases/download/"
        private const val ALLOWED_RELEASES_PREFIX =
            "https://github.com/pringless01/aile-saglik/releases"

        fun parse(raw: String): SemanticVersion? {
            val cleaned = raw.trim().removePrefix("v").removePrefix("V")
            if (cleaned.isEmpty()) return null
            val parts = cleaned.split("-", limit = 2)
            val preRelease = parts.getOrNull(1)?.takeIf { it.isNotBlank() }
            val numericParts = parts[0].split(".")
            if (numericParts.isEmpty() || numericParts.size > 3) return null
            val major = numericParts.getOrNull(0)?.toIntOrNull() ?: return null
            val minor = numericParts.getOrNull(1)?.toIntOrNull() ?: 0
            val patch = numericParts.getOrNull(2)?.toIntOrNull() ?: 0
            if (major < 0 || minor < 0 || patch < 0) return null
            return SemanticVersion(major, minor, patch, preRelease)
        }

        fun isRemoteNewer(currentVersion: String, remoteTag: String): Boolean {
            val current = parse(currentVersion) ?: return false
            val remote = parse(remoteTag) ?: return false
            return remote > current
        }

        fun isAllowedGitHubApkUrl(url: String): Boolean {
            val trimmed = url.trim()
            val lower = trimmed.lowercase()
            return lower.startsWith(ALLOWED_DOWNLOAD_PREFIX) &&
                lower.endsWith(".apk") &&
                !trimmed.contains("..") &&
                !trimmed.contains("\\")
        }

        fun resolveSafeBrowserUpdateUrl(
            apkDownloadUrl: String,
            htmlUrl: String,
            fallbackUrl: String
        ): String {
            if (isAllowedGitHubApkUrl(apkDownloadUrl)) {
                return apkDownloadUrl.trim()
            }
            val trimmedHtml = htmlUrl.trim()
            val lowerHtml = trimmedHtml.lowercase()
            if (lowerHtml.startsWith(ALLOWED_RELEASES_PREFIX) &&
                !trimmedHtml.contains("..") &&
                !trimmedHtml.contains("\\")
            ) {
                return trimmedHtml
            }
            return fallbackUrl
        }
    }
}

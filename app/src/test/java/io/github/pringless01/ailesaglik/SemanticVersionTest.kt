// SPDX-License-Identifier: MIT — Copyright (c) 2026 Musa Su
package io.github.pringless01.ailesaglik

import com.google.common.truth.Truth.assertThat
import io.github.pringless01.ailesaglik.update.SemanticVersion
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.JUnit4

@RunWith(JUnit4::class)
class SemanticVersionTest {

    @Test
    fun parseAndCompare_handlesPrefixesMultiDigitsAndPreReleases() {
        assertThat(SemanticVersion.isRemoteNewer("0.21.0", "v0.22.0")).isTrue()
        assertThat(SemanticVersion.isRemoteNewer("0.21.0", "v0.21.0")).isFalse()
        assertThat(SemanticVersion.isRemoteNewer("0.22.0", "v0.21.0")).isFalse()
        assertThat(SemanticVersion.isRemoteNewer("0.9.9", "v0.10.0")).isTrue()
        assertThat(SemanticVersion.isRemoteNewer("0.22.0-alpha", "v0.22.0")).isTrue()
        assertThat(SemanticVersion.isRemoteNewer("0.22.0", "v0.22.0-alpha")).isFalse()
        assertThat(SemanticVersion.isRemoteNewer("0.21.0", "invalid-tag")).isFalse()
    }

    @Test
    fun isAllowedGitHubApkUrl_allowsOnlyRepoReleaseApks() {
        assertThat(
            SemanticVersion.isAllowedGitHubApkUrl(
                "https://github.com/pringless01/aile-saglik/releases/download/v0.22.0/aile-saglik-v0.22.0.apk"
            )
        ).isTrue()

        assertThat(
            SemanticVersion.isAllowedGitHubApkUrl(
                "http://github.com/pringless01/aile-saglik/releases/download/v0.22.0/app.apk"
            )
        ).isFalse()

        assertThat(
            SemanticVersion.isAllowedGitHubApkUrl(
                "https://evil.example.com/pringless01/aile-saglik/releases/download/v0.22.0/app.apk"
            )
        ).isFalse()

        assertThat(
            SemanticVersion.isAllowedGitHubApkUrl(
                "https://github.com/pringless01/aile-saglik/releases/download/v0.22.0/notes.txt"
            )
        ).isFalse()

        assertThat(
            SemanticVersion.isAllowedGitHubApkUrl(
                "https://github.com/pringless01/aile-saglik/releases/download/v0.22.0/../evil.apk"
            )
        ).isFalse()
    }

    @Test
    fun resolveSafeBrowserUpdateUrl_prefersVerifiedApkAndRejectsUntrustedHosts() {
        val fallback = "https://github.com/pringless01/aile-saglik/releases"
        val validApk = "https://github.com/pringless01/aile-saglik/releases/download/v0.24.0/aile-saglik-v0.24.0.apk"
        val validHtml = "https://github.com/pringless01/aile-saglik/releases/tag/v0.24.0"

        assertThat(
            SemanticVersion.resolveSafeBrowserUpdateUrl(validApk, validHtml, fallback)
        ).isEqualTo(validApk)

        assertThat(
            SemanticVersion.resolveSafeBrowserUpdateUrl(
                "https://evil.example.com/aile-saglik-v0.24.0.apk",
                validHtml,
                fallback
            )
        ).isEqualTo(validHtml)

        assertThat(
            SemanticVersion.resolveSafeBrowserUpdateUrl(
                "https://evil.example.com/aile-saglik-v0.24.0.apk",
                "https://evil.example.com/releases",
                fallback
            )
        ).isEqualTo(fallback)

        assertThat(
            SemanticVersion.resolveSafeBrowserUpdateUrl(
                "http://github.com/pringless01/aile-saglik/releases/download/v0.24.0/app.apk",
                "https://github.com/pringless01/aile-saglik/releases/../evil",
                fallback
            )
        ).isEqualTo(fallback)
    }
}

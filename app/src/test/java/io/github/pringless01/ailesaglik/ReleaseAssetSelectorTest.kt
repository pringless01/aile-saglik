package io.github.pringless01.ailesaglik

import com.google.common.truth.Truth.assertThat
import io.github.pringless01.ailesaglik.update.ReleaseAssetSelector
import org.junit.Test

class ReleaseAssetSelectorTest {

    private val split = listOf(
        "aile-saglik-v0.26.0.apk",
        "aile-saglik-v0.26.0-arm64-v8a.apk",
        "aile-saglik-v0.26.0-armeabi-v7a.apk"
    )

    @Test
    fun prefersPrimaryAbi() {
        assertThat(ReleaseAssetSelector.selectApk(split, listOf("arm64-v8a", "armeabi-v7a", "armeabi")))
            .isEqualTo("aile-saglik-v0.26.0-arm64-v8a.apk")
    }

    @Test
    fun picksArmv7OnOld32BitPhone() {
        assertThat(ReleaseAssetSelector.selectApk(split, listOf("armeabi-v7a", "armeabi")))
            .isEqualTo("aile-saglik-v0.26.0-armeabi-v7a.apk")
    }

    @Test
    fun fallsBackToUniversalForEmulator() {
        assertThat(ReleaseAssetSelector.selectApk(split, listOf("x86_64", "x86")))
            .isEqualTo("aile-saglik-v0.26.0.apk")
    }

    @Test
    fun handlesOldSingleApkReleases() {
        assertThat(ReleaseAssetSelector.selectApk(listOf("aile-saglik-v0.25.0.apk"), listOf("arm64-v8a")))
            .isEqualTo("aile-saglik-v0.25.0.apk")
    }

    @Test
    fun ignoresNonApkAssets() {
        assertThat(ReleaseAssetSelector.selectApk(listOf("notes.txt", "app.aab"), listOf("arm64-v8a"))).isNull()
    }
}

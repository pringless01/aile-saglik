// SPDX-License-Identifier: MIT — Copyright (c) 2026 Musa Su
package io.github.pringless01.ailesaglik.update

/**
 * Picks the smallest compatible APK from a GitHub release.
 *
 * Releases ship `aile-saglik-v<ver>-<abi>.apk` per ABI plus a universal `aile-saglik-v<ver>.apk`.
 * The device's ABIs are tried in preference order; otherwise the universal APK is used.
 */
object ReleaseAssetSelector {
    private val KNOWN_ABIS = listOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86")

    fun selectApk(assetNames: List<String>, supportedAbis: List<String>): String? {
        val apks = assetNames.filter { it.endsWith(".apk", ignoreCase = true) }
        if (apks.isEmpty()) return null

        for (abi in supportedAbis) {
            apks.firstOrNull { abiOf(it) == abi }?.let { return it }
        }
        return apks.firstOrNull { abiOf(it) == null }
    }

    private fun abiOf(name: String): String? {
        val base = name.removeSuffix(".apk").removeSuffix(".APK")
        return KNOWN_ABIS.firstOrNull { base.endsWith("-$it", ignoreCase = true) }
    }
}

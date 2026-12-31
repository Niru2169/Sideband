package com.sideband.app.domain.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppVersionTest {

    @Test
    fun parsesValidVersionsAndRejectsInvalid() {
        val v1 = AppVersion.parse("v1.2.3")
        assertNotNull(v1)
        assertEquals(1, v1!!.major)
        assertEquals(2, v1.minor)
        assertEquals(3, v1.patch)
        assertNull(v1.preRelease)

        val v2 = AppVersion.parse("2.0-beta.1+42")
        assertNotNull(v2)
        assertEquals(2, v2!!.major)
        assertEquals(0, v2.minor)
        assertEquals(0, v2.patch)
        assertEquals("beta.1", v2.preRelease)
        assertEquals(42, v2.buildCode)

        assertNull(AppVersion.parse("latest"))
        assertNull(AppVersion.parse(""))
    }

    @Test
    fun comparesSemverPreReleaseAndBuildCode() {
        assertTrue(AppVersion.isNewer("v1.0.1", "1.0.0", 1))
        assertTrue(AppVersion.isNewer("1.1.0", "1.0.9", 1))
        assertTrue(AppVersion.isNewer("v2.0.0", "1.9.9", 1))
        assertTrue(AppVersion.isNewer("1.0.0", "1.0.0-beta.1", 1))
        assertTrue(AppVersion.isNewer("1.0.0+2", "1.0.0", 1))
        assertTrue(AppVersion.isNewer("v0.7.5", "0.7.5-alpha", 1))
        assertTrue(AppVersion.isNewer("v0.8.0-alpha", "0.7.5-alpha", 1))

        assertFalse(AppVersion.isNewer("v1.0.0", "1.0.0", 1))
        assertFalse(AppVersion.isNewer("v0.7.5-alpha", "0.7.5", 1))
        assertFalse(AppVersion.isNewer("v0.9.9", "1.0.0", 1))
        assertFalse(AppVersion.isNewer("v1.0.0-alpha.1", "1.0.0", 1))
        assertFalse(AppVersion.isNewer("not-a-version", "1.0.0", 1))
    }

    @Test
    fun selectsBestApkAssetForDeviceAbis() {
        val assets = listOf(
            ReleaseAsset("checksums.txt", "https://example.com/checksums.txt", 128),
            ReleaseAsset("Sideband-1.1.0-x86_64.apk", "https://example.com/x86.apk", 100_000),
            ReleaseAsset("Sideband-1.1.0-arm64-v8a.apk", "https://example.com/arm64.apk", 95_000),
            ReleaseAsset("Sideband-1.1.0-universal.apk", "https://example.com/univ.apk", 120_000),
        )

        assertEquals(
            "Sideband-1.1.0-arm64-v8a.apk",
            AppVersion.selectBestApkAsset(assets, listOf("arm64-v8a", "armeabi-v7a"))?.name,
        )
        assertEquals(
            "Sideband-1.1.0-x86_64.apk",
            AppVersion.selectBestApkAsset(assets, listOf("x86_64"))?.name,
        )
        assertEquals(
            "Sideband-1.1.0-universal.apk",
            AppVersion.selectBestApkAsset(assets, listOf("armeabi-v7a"))?.name,
        )
    }

    @Test
    fun handlesSingleOrMissingApkAssets() {
        val single = listOf(ReleaseAsset("Sideband.apk", "https://example.com/s.apk", 100))
        assertEquals("Sideband.apk", AppVersion.selectBestApkAsset(single, listOf("arm64-v8a"))?.name)

        val noApks = listOf(ReleaseAsset("notes.md", "https://example.com/n.md", 10))
        assertNull(AppVersion.selectBestApkAsset(noApks, listOf("arm64-v8a")))
    }
}

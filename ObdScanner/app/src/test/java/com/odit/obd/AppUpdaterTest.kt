package com.odit.obd

import com.odit.obd.net.AppUpdater
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdaterTest {

    private fun release(tag: String, apkUrl: String, draft: Boolean = false) = """
        {"tag_name": "$tag", "name": "Odit OBD 2.5", "draft": $draft, "prerelease": false,
         "body": "- **Ново:** нещо\n- второ",
         "assets": [
           {"name": "notes.txt", "browser_download_url": "https://github.com/${AppUpdater.REPO}/releases/download/$tag/notes.txt", "size": 10},
           {"name": "OditOBD-2.5.apk", "browser_download_url": "$apkUrl", "size": 1557721}
         ]}
    """.trimIndent()

    @Test
    fun readsTheLatestReleaseWithItsApk() {
        val url = "https://github.com/${AppUpdater.REPO}/releases/download/v2.5/OditOBD-2.5.apk"
        val r = AppUpdater.parse(release("v2.5", url))!!
        assertEquals("2.5", r.version)
        assertEquals(url, r.apkUrl)
        assertEquals(1557721L, r.sizeBytes)
        assertTrue(r.notes!!.contains("второ"))
    }

    @Test
    fun onlyApksFromTheAppsOwnReleasesAreTaken() {
        assertNull(AppUpdater.parse(release("v2.5", "https://example.com/OditOBD-2.5.apk")))
        assertNull(AppUpdater.parse(release("v2.5", "https://github.com/someone/else/releases/download/v2.5/a.apk")))
        val url = "https://github.com/${AppUpdater.REPO}/releases/download/v2.5/OditOBD-2.5.apk"
        assertNull(AppUpdater.parse(release("v2.5", url, draft = true)))
        assertNull(AppUpdater.parse("not json"))
    }

    @Test
    fun versionsCompareByNumber() {
        assertTrue(AppUpdater.isNewer("2.5", "2.4"))
        assertTrue(AppUpdater.isNewer("2.10", "2.9"))
        assertTrue(AppUpdater.isNewer("3.0", "2.12.1"))
        assertTrue(AppUpdater.isNewer("2.4.1", "2.4"))
        assertFalse(AppUpdater.isNewer("2.4", "2.4"))
        assertFalse(AppUpdater.isNewer("2.4", "2.4.0"))
        assertFalse(AppUpdater.isNewer("2.3", "2.4"))
    }
}

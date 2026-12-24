package com.moneymanager.app.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdatesTest {

    @Test fun newerVersions() {
        assertTrue(Updates.isNewer("0.12.1", "v0.13.0"))
        assertFalse(Updates.isNewer("0.13.0", "v0.13.0"))
        assertFalse(Updates.isNewer("0.13.0", "v0.12.9"))
        assertTrue(Updates.isNewer("0.9.2", "v0.10.0"))
        assertTrue(Updates.isNewer("0.13.0", "0.13.1"))
        assertTrue(Updates.isNewer("0.13", "v0.13.1"))
    }

    @Test fun preReleaseAndJunkAreNotNewer() {
        assertFalse(Updates.isNewer("0.13.0", "v0.14.0-beta"))
        assertFalse(Updates.isNewer("0.13.0", "latest"))
        assertFalse(Updates.isNewer("0.13.0", ""))
    }

    @Test fun apkShaFromNotes() {
        val hash = "06160e494b658251987b427a6553f61af57e4d7bae9ffadee62feaa6c2b85bf1"
        val notes = "## Verify\n- Signing certificate SHA-256: `5191e3e5d3a5437a376791373dfa86d5be22246bfd4ece1106b20aa495d74559`\n- APK SHA-256: `$hash`\n"
        assertEquals(hash, Updates.apkSha256(notes))
        assertEquals(hash, Updates.apkSha256("APK SHA-256: ${hash.uppercase()}"))
    }

    @Test fun noApkShaLine() {
        assertNull(Updates.apkSha256("Signing certificate SHA-256: `5191e3e5d3a5437a376791373dfa86d5be22246bfd4ece1106b20aa495d74559`"))
        assertNull(Updates.apkSha256("APK SHA-256: `1234`"))
    }

    @Test fun picksTheApkAsset() {
        assertEquals(1, Updates.apkIndex(listOf("notes.txt", "MoneyManager-0.13.0.apk")))
        assertEquals(-1, Updates.apkIndex(listOf("source.zip")))
    }
}

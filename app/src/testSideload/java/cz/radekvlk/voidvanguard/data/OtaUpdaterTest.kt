package cz.radekvlk.voidvanguard.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OtaUpdaterTest {

    @Test
    fun `isRemoteNewer compares semver and versionCode override`() {
        assertTrue(OtaUpdater.isRemoteNewer("1.0.1", "1.0.0"))
        assertTrue(OtaUpdater.isRemoteNewer("1.2.0", "1.1.9"))
        assertTrue(OtaUpdater.isRemoteNewer("2.0.0", "1.9.9"))
        assertFalse(OtaUpdater.isRemoteNewer("1.0.0", "1.0.0"))
        assertFalse(OtaUpdater.isRemoteNewer("1.0.0", "1.0.1"))

        assertTrue(
            OtaUpdater.isRemoteNewer(
                remoteVersion = "1.0.0",
                currentVersion = "1.0.0",
                changelog = "Hotfix build\nversionCode: 2",
                currentVersionCode = 1
            )
        )
        assertFalse(
            OtaUpdater.isRemoteNewer(
                remoteVersion = "1.0.5",
                currentVersion = "1.0.0",
                changelog = "versionCode: 1",
                currentVersionCode = 1
            )
        )
    }

    @Test
    fun `isAllowedOtaDownloadUrl allows only official GitHub HTTPS hosts`() {
        assertTrue(
            OtaUpdater.isAllowedOtaDownloadUrl(
                "https://github.com/radekvlk/void-vanguard/releases/download/v1.0.0/VoidVanguard.apk"
            )
        )
        assertTrue(
            OtaUpdater.isAllowedOtaDownloadUrl(
                "https://objects.githubusercontent.com/github-production-release-asset/VoidVanguard.apk"
            )
        )
        assertFalse(
            OtaUpdater.isAllowedOtaDownloadUrl(
                "http://github.com/radekvlk/void-vanguard/releases/download/v1.0.0/VoidVanguard.apk"
            )
        )
        assertFalse(
            OtaUpdater.isAllowedOtaDownloadUrl(
                "https://evil-github.com/VoidVanguard.apk"
            )
        )
        assertFalse(
            OtaUpdater.isAllowedOtaDownloadUrl(
                "https://user:pass@github.com/radekvlk/void-vanguard/VoidVanguard.apk"
            )
        )
    }

    @Test
    fun `extractExpectedSha256 and normalizeRepoSlug parse cleanly`() {
        val hash = "a1b2c3d4e5f60718293a4b5c6d7e8f90112233445566778899aabbccddeeff00"
        assertEquals(hash, OtaUpdater.extractExpectedSha256("Release notes\n\nSHA-256: $hash"))
        assertNull(OtaUpdater.extractExpectedSha256("No hash present"))

        assertEquals(
            "radekvlk/void-vanguard",
            OtaUpdater.normalizeRepoSlug("https://github.com/radekvlk/void-vanguard.git")
        )
        assertTrue(
            OtaUpdater.hasMatchingSigningCertDigests(setOf("abc"), setOf("abc"))
        )
        assertFalse(
            OtaUpdater.hasMatchingSigningCertDigests(setOf("abc"), setOf("def"))
        )
    }
}

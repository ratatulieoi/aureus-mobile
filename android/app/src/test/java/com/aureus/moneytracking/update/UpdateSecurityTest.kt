package com.aureus.moneytracking.update

import java.io.ByteArrayOutputStream
import java.net.URI
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateSecurityTest {
    private val release = UpdateRelease(
        "0.1.0", 2_005_062, 3, "Perbaikan",
        "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
    )
    private val installed = ApkIdentity("com.aureus.moneytracking", 2_005_060, "0.1.0", 24, setOf("ab"))
    private val candidate = installed.copy(code = 2_005_062, name = "0.1.0")

    @Test fun higherBuildCodeUpgradesTheSameDisplayVersionOnApi24() {
        release.verifyUpgrade(installed, candidate, 24)
        assertEquals(release, release.newerThan(2_005_061))
        assertNull(release.newerThan(2_005_062))
        assertNull(release.newerThan(2_005_063))
        assertEquals(
            "https://github.com/ratatulieoi/aureus-mobile/releases/download/v0.1.0-2005062/aureus.apk",
            release.apkUrl,
        )
    }

    @Test fun rejectWrongPackageCodeNameSdkAndCurrentSignerSet() {
        for (invalid in listOf(
            candidate.copy(packageName = "com.aureus.other"), candidate.copy(code = 2_005_063),
            candidate.copy(code = 2_005_062L + (1L shl 32)), candidate.copy(name = "0.1.1"),
            candidate.copy(minSdk = 25), candidate.copy(minSdk = 0), candidate.copy(signers = setOf("cd")),
            candidate.copy(signers = setOf("ab", "cd")), candidate.copy(signers = emptySet()),
        )) {
            assertThrows(IllegalArgumentException::class.java) { release.verifyUpgrade(installed, invalid, 24) }
        }
        assertThrows(IllegalArgumentException::class.java) { release.verifyUpgrade(candidate, candidate, 36) }
        assertThrows(IllegalArgumentException::class.java) {
            release.verifyUpgrade(installed.copy(signers = emptySet()), candidate.copy(signers = emptySet()), 36)
        }
    }

    @Test fun redirectIsRestrictedAtEveryHopIncludingTheSignedAssetUrl() {
        val origin = URI(MANIFEST_URL)
        val manifest = redirect(origin, "/ratatulieoi/aureus-mobile/releases/download/v0.1.0-2005062/update.json", origin)
        val cdn = "https://release-assets.githubusercontent.com/github-production-release-asset/123/abcd?sig=abc%3D"
        assertEquals(URI(cdn), redirect(manifest, cdn, origin))
        for (bad in listOf(
            "http://github.com${origin.rawPath}", "https://evil.example/aureus.apk", "//github.com.example.org/asset",
            "https://user@github.com${origin.rawPath}", "https://github.com:444${origin.rawPath}",
            "https://github.com/other/repo/releases/download/v0.1.0-2005062/update.json", release.apkUrl,
            "https://raw.githubusercontent.com/github-production-release-asset/x", "$cdn#fragment",
            "https://release-assets.githubusercontent.com/unrelated",
        )) {
            assertThrows(bad, IllegalArgumentException::class.java) { redirect(manifest, bad, origin) }
        }
        val apk = URI(release.apkUrl)
        assertThrows(IllegalArgumentException::class.java) { redirect(apk, manifest.toString(), apk) }
    }

    @Test fun sizeLimitAppliesToTheStreamEvenWithoutContentLength() {
        val sink = ByteArrayOutputStream()
        val bytes = ByteArray(64 * 1024 + 1)
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { copyBounded(bytes.inputStream(), sink, 64 * 1024L) }
        }
        assertEquals(64 * 1024, sink.size())
    }

    @Test fun requireBothDigestAndExactByteCount() = runBlocking {
        assertTrue(release.matches("abc".byteInputStream()))
        assertFalse(release.matches("abd".byteInputStream()))
        assertFalse(release.matches("ab".byteInputStream()))
        assertFalse(release.matches("abcd".byteInputStream()))
        assertFalse(release.copy(sizeBytes = 4).matches("abc".byteInputStream()))
    }
}

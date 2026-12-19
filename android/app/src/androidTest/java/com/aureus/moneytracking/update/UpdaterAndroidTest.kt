package com.aureus.moneytracking.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class UpdaterAndroidTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext
    private val metadata = """{
        "schemaVersion":1,"packageName":"com.aureus.moneytracking","versionName":"0.1.0",
        "versionCode":2005062,"tag":"v0.1.0-2005062","sizeBytes":3,"notes":"Perbaikan",
        "sha256":"ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
    }"""

    @Test fun parseTheCiFormatWithoutCoercionOrArbitraryLinks() {
        val release = parseRelease("$metadata\n")
        assertEquals(2_005_062, release.versionCode)
        assertEquals(3L, release.sizeBytes)
        assertEquals("Perbaikan", release.notes)
        for ((original, replacement) in listOf(
            "\"schemaVersion\":1" to "\"schemaVersion\":2", "moneytracking" to "unrelated",
            "\"versionCode\":2005062" to "\"versionCode\":\"2005062\"", "2005062" to "0",
            "2005062" to "2147483648", "v0.1.0-2005062" to "v0.1.0-2005063",
            "0.1.0" to "../aureus", "\"sizeBytes\":3" to "\"sizeBytes\":0",
            "\"sizeBytes\":3" to "\"sizeBytes\":268435457", "\"sizeBytes\":3" to "\"sizeBytes\":3.0",
            "ba7816" to "BA7816", "ba7816" to "a", "\"Perbaikan\"" to "false",
            "\"Perbaikan\"" to "\"${"a".repeat(1001)}\"", "\"notes\"" to "\"url\"",
            "{" to "{\"url\":\"https://example.org\",", "{" to "{\"tag\":\"fake\",", "}" to "} {}",
        )) {
            assertThrows(replacement.take(80), Exception::class.java) { parseRelease(metadata.replace(original, replacement)) }
        }
    }

    @Test fun matchingDigestIsNotEnoughToPromoteAnInvalidApk() = runBlocking {
        val files = UpdateFiles(app)
        val release = parseRelease(metadata)
        val cached = files.cached(release)
        cached.delete()
        var verifying = false
        val result = runCatching {
            files.prepare(release, download = { it.writeText("abc") }, verifying = { verifying = true })
        }
        assertTrue(verifying)
        assertTrue(result.exceptionOrNull() is IllegalArgumentException)
        assertFalse(cached.exists())
        assertFalse(File(app.cacheDir, "aureus-update").listFiles().orEmpty().any { it.isFile })
    }

    @Suppress("DEPRECATION")
    @Test fun readRealArchiveSignersButRejectTheAlreadyInstalledVersion() {
        val apk = File(app.applicationInfo.sourceDir)
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
        val installed = app.packageManager.getPackageInfo(app.packageName, flags)
        val archive = requireNotNull(app.packageManager.getPackageArchiveInfo(apk.path, flags or PackageManager.GET_SIGNATURES))
        assertTrue(installed.identity().signers.isNotEmpty())
        assertEquals(installed.identity(), archive.identity())
        val release = parseRelease(metadata).copy(
            versionName = requireNotNull(installed.versionName),
            versionCode = PackageInfoCompat.getLongVersionCode(installed).toInt(),
        )
        assertThrows(IllegalArgumentException::class.java) { app.verifyArchive(apk, release) }
    }

    @Test fun installerGrantIsReadOnlyAndCannotExposePartialDownloadsOrLedgerFiles() {
        val release = parseRelease(metadata)
        val intent = app.installerIntent(UpdateFiles(app).cached(release))
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals("application/vnd.android.package-archive", intent.type)
        assertEquals(Intent.FLAG_GRANT_READ_URI_PERMISSION, intent.flags)
        val uri = requireNotNull(intent.data)
        assertEquals("content", uri.scheme)
        assertEquals("${app.packageName}.updates", uri.authority)
        assertEquals(uri, intent.clipData?.getItemAt(0)?.uri)
        for (file in listOf(File(app.cacheDir, "aureus-update/partial.apk"), File(app.noBackupFilesDir, "aureus/ledger.json"))) {
            assertThrows(IllegalArgumentException::class.java) { FileProvider.getUriForFile(app, requireNotNull(uri.authority), file) }
        }
        val settings = app.sourceSettings()
        if (Build.VERSION.SDK_INT >= 26) {
            assertEquals(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, settings.action)
            assertEquals("package:${app.packageName}", settings.dataString)
        } else assertEquals(Settings.ACTION_SECURITY_SETTINGS, settings.action)
    }

    @Test fun optOutAndNotificationDenialNeverPreventInAppReviewOrTriggerAnInstaller() {
        val code = PackageInfoCompat.getLongVersionCode(app.installedPackage()) + 1
        val prefs = app.getSharedPreferences("aureus-updates", Context.MODE_PRIVATE)
        assertTrue(prefs.edit().clear().putString("release", metadata.replace("2005062", code.toString()))
            .putBoolean("automatic", false).commit())
        instrumentation.runOnMainSync {
            val updater = AndroidUpdater.get(app)
            val state = updater.state
            assertFalse(state.value.automatic)
            assertNotNull(state.value.available)
            if (Build.VERSION.SDK_INT >= 33) {
                assertEquals(PackageManager.PERMISSION_DENIED, app.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS))
            }
            assertFalse(state.value.showNotice)
            assertFalse(state.value.showPrompt)
            updater.open()
            assertTrue(state.value.showPrompt)
            updater.confirmMetered()
            updater.retry()
            updater.update() // No foreground activity is bound.
            assertEquals(UpdatePhase.AVAILABLE, state.value.phase)
            updater.dismiss()
            assertFalse(state.value.showPrompt)
        }
    }
}

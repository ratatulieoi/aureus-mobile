package com.aureus.moneytracking.update

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import java.io.File
import java.io.IOException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

class UpdateFileProvider : FileProvider()

@Suppress("DEPRECATION")
internal fun Context.installedPackage(): PackageInfo = packageManager.getPackageInfo(packageName, 0)

@Suppress("DEPRECATION")
internal fun Context.canInstall(): Boolean = if (Build.VERSION.SDK_INT >= 26) {
    packageManager.canRequestPackageInstalls()
} else {
    Settings.Secure.getInt(contentResolver, Settings.Secure.INSTALL_NON_MARKET_APPS, 0) == 1
}

internal fun Context.sourceSettings(): Intent = if (Build.VERSION.SDK_INT >= 26) {
    Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.fromParts("package", packageName, null))
} else {
    Intent(Settings.ACTION_SECURITY_SETTINGS)
}

internal fun Context.installerIntent(file: File): Intent {
    val uri = FileProvider.getUriForFile(this, "$packageName.updates", file)
    return Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, "application/vnd.android.package-archive")
        clipData = ClipData.newRawUri("Aureus", uri)
        putExtra(Intent.EXTRA_RETURN_RESULT, true)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
}

@Suppress("DEPRECATION")
internal fun PackageInfo.identity(): ApkIdentity {
    val certificates = if (Build.VERSION.SDK_INT >= 28) signingInfo?.apkContentsSigners else signatures
    return ApkIdentity(
        packageName, PackageInfoCompat.getLongVersionCode(this), versionName,
        requireNotNull(applicationInfo).minSdkVersion,
        certificates.orEmpty().map { it.toByteArray().toHexString() }.toSet(),
    )
}

@Suppress("DEPRECATION")
internal fun Context.verifyArchive(file: File, release: UpdateRelease) {
    val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
    val installed = packageManager.getPackageInfo(packageName, flags)
    // Some platform parsers only collect archive certificates when the legacy bit is also set.
    val candidate = requireNotNull(packageManager.getPackageArchiveInfo(file.absolutePath, flags or PackageManager.GET_SIGNATURES))
    require(candidate.splitNames.isNullOrEmpty())
    release.verifyUpgrade(installed.identity(), candidate.identity(), Build.VERSION.SDK_INT)
}

internal class UpdateFiles(private val context: Context) {
    private val root = File(context.cacheDir, "aureus-update")
    private val verified = File(root, "verified")

    fun cached(release: UpdateRelease) = File(verified, "${release.versionCode}-${release.sha256}.apk")

    fun clean(keep: UpdateRelease?) {
        val current = keep?.let(::cached)
        verified.listFiles()?.filter { it != current }?.forEach { it.delete() }
        root.listFiles()?.filter { it.isFile }?.forEach { it.delete() }
    }

    suspend fun prepare(
        release: UpdateRelease,
        download: suspend (File) -> Unit,
        verifying: suspend () -> Unit,
    ): File {
        clean(release)
        if (!verified.isDirectory && !verified.mkdirs()) throw IOException("Cache unavailable")
        val target = cached(release)
        val existing = target.isFile
        val file = if (existing) target else File.createTempFile("download-", ".apk", root)
        try {
            if (!existing) download(file)
            verifying()
            require(file.length() == release.sizeBytes && file.inputStream().use { release.matches(it) })
            context.verifyArchive(file, release)
            currentCoroutineContext().ensureActive()
            if (!existing && !file.renameTo(target)) throw IOException("Cannot save update")
            return target
        } catch (e: IllegalArgumentException) {
            file.delete()
            throw e
        } finally {
            if (!existing) file.delete()
        }
    }
}

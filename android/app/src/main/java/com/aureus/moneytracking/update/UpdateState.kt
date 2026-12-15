package com.aureus.moneytracking.update

import java.net.URI

internal const val PACKAGE_NAME = "com.aureus.moneytracking"
internal const val RELEASES = "https://github.com/ratatulieoi/aureus-mobile/releases"
internal const val MANIFEST_URL = "$RELEASES/latest/download/update.json"
internal const val MAX_METADATA_BYTES = 16 * 1024
internal const val MAX_APK_BYTES = 256L * 1024 * 1024

enum class UpdatePhase {
    IDLE, CHECKING, CURRENT, AVAILABLE, METERED, DOWNLOADING, VERIFYING, READY, SETTINGS, INSTALLING, ERROR,
}

data class UpdateState(
    val installedVersion: String,
    val installedCode: Long,
    val automatic: Boolean = true,
    val notificationsEnabled: Boolean = false,
    val available: UpdateRelease? = null,
    val phase: UpdatePhase = UpdatePhase.IDLE,
    val downloadedBytes: Long = 0,
    val message: String? = null,
    val showPrompt: Boolean = false,
    val lastCheckedAt: Long = 0,
) {
    val busy: Boolean get() = when (phase) {
        UpdatePhase.CHECKING, UpdatePhase.DOWNLOADING, UpdatePhase.VERIFYING,
        UpdatePhase.SETTINGS, UpdatePhase.INSTALLING -> true
        else -> false
    }
}

private val displayVersion = Regex("(0|[1-9][0-9]*)\\.(0|[1-9][0-9]*)\\.(0|[1-9][0-9]*)")
private val digest = Regex("[0-9a-f]{64}")

@ConsistentCopyVisibility
data class UpdateRelease internal constructor(
    val versionName: String,
    val versionCode: Int,
    val sizeBytes: Long,
    val notes: String,
    internal val sha256: String,
) {
    init {
        require(versionName.length <= 64 && displayVersion.matches(versionName))
        require(versionCode in 1..2_100_000_000 && sizeBytes in 1..MAX_APK_BYTES)
        require(digest.matches(sha256))
        require(notes.isNotBlank() && notes.length <= 1000)
        require(notes.none { it.isISOControl() && it != '\n' || it in '\u202a'..'\u202e' || it in '\u2066'..'\u2069' })
    }

    internal val tag get() = "v$versionName-$versionCode"
    internal val apkUrl get() = "$RELEASES/download/$tag/aureus.apk"
    internal fun newerThan(installedCode: Long) = takeIf { versionCode > installedCode }

    internal fun verifyUpgrade(installed: ApkIdentity, candidate: ApkIdentity, sdk: Int) {
        require(installed.packageName == PACKAGE_NAME && candidate.packageName == installed.packageName)
        require(candidate.code == versionCode.toLong() && newerThan(installed.code) != null)
        require(candidate.name == versionName && candidate.minSdk in 1..sdk)
        require(installed.signers.isNotEmpty() && "" !in installed.signers && installed.signers == candidate.signers)
    }
}

internal data class ApkIdentity(
    val packageName: String,
    val code: Long,
    val name: String?,
    val minSdk: Int,
    val signers: Set<String>,
)

private val manifestPath = Regex("/ratatulieoi/aureus-mobile/releases/download/v[0-9]+\\.[0-9]+\\.[0-9]+-[0-9]+/update\\.json")

internal fun redirect(from: URI, location: String, original: URI): URI {
    require(location.isNotBlank() && '\\' !in location)
    val target = from.resolve(location)
    require(target.scheme == "https" && target.rawUserInfo == null && target.rawFragment == null)
    require(target.port == -1 || target.port == 443)
    when (target.host) {
        "github.com" -> {
            require(target.rawQuery == null)
            require(target.rawPath == original.rawPath ||
                original.toString() == MANIFEST_URL && manifestPath.matches(target.rawPath))
        }
        "release-assets.githubusercontent.com", "objects.githubusercontent.com",
        "github-releases.githubusercontent.com" -> require(
            target.rawPath.startsWith("/github-production-release-asset/") ||
                target.rawPath.startsWith("/github-production-release-asset-"),
        )
        else -> throw IllegalArgumentException("Untrusted release host")
    }
    return target
}

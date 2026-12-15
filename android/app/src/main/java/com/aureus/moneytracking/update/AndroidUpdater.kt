package com.aureus.moneytracking.update

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.pm.PackageInfoCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.aureus.moneytracking.update.UpdatePhase.*
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Main-thread coordinator. Only a live activity can continue a user-initiated install. */
class AndroidUpdater private constructor(private val app: Context) {
    companion object {
        private var instance: AndroidUpdater? = null

        @Synchronized
        fun get(context: Context): AndroidUpdater = instance ?: AndroidUpdater(context.applicationContext).also { instance = it }
    }

    private val prefs = app.getSharedPreferences("aureus-updates", Context.MODE_PRIVATE)
    private val notices = UpdateNotices(app, prefs)
    private val connectivity = requireNotNull(app.getSystemService(ConnectivityManager::class.java))
    private val files = UpdateFiles(app)
    private val fileLock = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mutable = MutableStateFlow(initialState())
    val state: StateFlow<UpdateState> = mutable.asStateFlow()
    private var current: UpdateState
        get() = mutable.value
        set(value) { mutable.value = value }

    private var launcher: ActivityResultLauncher<Intent>? = null
    private var automaticCheck: Job? = null
    private var transfer: Job? = null
    private var retryInstall = false
    private var settingsReturned = false
    private var continueInForeground = false
    private var lastAttempt = 0L

    private fun initialState(): UpdateState {
        val installed = app.installedPackage()
        val code = PackageInfoCompat.getLongVersionCode(installed)
        val available = prefs.getString("release", null)?.let {
            runCatching { parseRelease(it).newerThan(code) }.getOrNull()
        }
        val lastChecked = if (prefs.getLong("installed", 0L) == code) prefs.getLong("checked", 0) else 0L
        if (available == null) {
            notices.clear()
            prefs.edit().remove("release").remove("pending").apply()
        }
        return UpdateState(
            installedVersion = installed.versionName.orEmpty(), installedCode = code,
            automatic = prefs.getBoolean("automatic", true), notificationsEnabled = notices.enabled(),
            available = available, phase = if (available != null) AVAILABLE else IDLE, lastCheckedAt = lastChecked,
        )
    }

    fun bind(activity: ComponentActivity) {
        val result = activity.registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            when (current.phase) {
                SETTINGS -> {
                    settingsReturned = true
                    continueSettings()
                }
                INSTALLING -> installerReturned()
                else -> Unit
            }
        }
        activity.lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onResume(owner: LifecycleOwner) {
                launcher = result
                refreshNotifications()
                continueSettings()
                scope.launch { runCheck(manual = false) }
            }

            override fun onPause(owner: LifecycleOwner) {
                if (launcher === result) {
                    launcher = null
                    continueInForeground = false
                }
            }
        })
        scheduleChecks(app, current.automatic)
        onIntent(activity.intent)
        val keep = current.available
        scope.launch(Dispatchers.IO) { fileLock.withLock { files.clean(keep) } }
    }

    fun onIntent(intent: Intent) {
        val release = current.available ?: return
        if (current.automatic && notices.isPending(intent, release)) open()
    }

    fun refreshNotifications() {
        current = current.copy(notificationsEnabled = notices.enabled())
    }

    fun setAutomatic(enabled: Boolean) {
        if (enabled == current.automatic) return
        prefs.edit().putBoolean("automatic", enabled).apply()
        current = current.copy(automatic = enabled)
        scheduleChecks(app, enabled)
        if (enabled) {
            scope.launch { runCheck(manual = false) }
        } else {
            automaticCheck?.cancel()
            notices.clear()
            prefs.edit().remove("pending").apply()
        }
    }

    fun open() {
        current.available?.let(notices::seen)
        current = current.copy(showPrompt = true)
    }

    fun dismiss() {
        cancel()
        current = current.copy(showPrompt = false)
    }

    fun cancel() {
        if (current.phase !in setOf(METERED, DOWNLOADING, VERIFYING, SETTINGS)) return
        transfer?.cancel()
        settingsReturned = false
        current = current.copy(phase = AVAILABLE, downloadedBytes = 0, message = null)
    }

    fun check() {
        scope.launch { runCheck(manual = true) }
    }

    internal suspend fun periodicCheck(): Boolean = runCheck(manual = false, periodic = true)

    private suspend fun runCheck(manual: Boolean, periodic: Boolean = false): Boolean {
        if (current.busy || current.phase == METERED) return true
        val now = System.currentTimeMillis()
        if (!manual) {
            if (!current.automatic || current.showPrompt) return true
            if (now - current.lastCheckedAt in 0L until TimeUnit.HOURS.toMillis(6)) {
                current.available?.let(notices::post)
                return true
            }
            if (!periodic && now - lastAttempt in 0L until TimeUnit.MINUTES.toMillis(10)) return true
            automaticCheck = currentCoroutineContext().job
        }
        val previous = current
        lastAttempt = now
        current = current.copy(phase = CHECKING, message = null)
        try {
            val network = network()
            val (text, latest) = withContext(Dispatchers.IO) {
                val text = withTimeoutOrNull(45_000) { ReleaseSource.metadata(network) } ?: throw IOException()
                text to parseRelease(text)
            }
            if (!manual && !current.automatic) return true
            val available = latest.newerThan(current.installedCode)
            val checked = System.currentTimeMillis()
            prefs.edit().putLong("installed", current.installedCode).putLong("checked", checked)
                .putString("release", text.takeIf { available != null }).apply()
            retryInstall = false
            current = current.copy(
                available = available, lastCheckedAt = checked, downloadedBytes = 0,
                phase = if (available == null) CURRENT else AVAILABLE,
            )
            when {
                available == null -> notices.clear()
                manual || current.showPrompt -> notices.seen(available)
                else -> notices.post(available)
            }
            return true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (manual) {
                retryInstall = false
                error(if (e is IOException) "Tidak dapat menghubungi GitHub. Periksa koneksi internet lalu coba lagi."
                    else "Informasi pembaruan tidak valid. Coba lagi nanti.")
            }
            return false
        } finally {
            if (current.phase == CHECKING) current = current.copy(phase = previous.phase, message = previous.message)
            if (!manual) automaticCheck = null
        }
    }

    fun retry() {
        if (current.phase != ERROR) return
        if (retryInstall) prepare() else check()
    }

    fun update() {
        if (current.phase == AVAILABLE || current.phase == READY) prepare()
    }

    fun confirmMetered() {
        if (current.phase == METERED) prepare(allowMetered = true)
    }

    private fun network(): Network {
        val active = connectivity.activeNetwork ?: throw IOException()
        if (connectivity.getNetworkCapabilities(active)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) != true) {
            throw IOException()
        }
        return active
    }

    private fun prepare(allowMetered: Boolean = false, afterSettings: Boolean = false) {
        val release = current.available ?: return
        if (launcher == null || !current.showPrompt) return
        retryInstall = true
        continueInForeground = true
        current = current.copy(phase = VERIFYING, downloadedBytes = 0, message = null)
        transfer = scope.launch {
            try {
                val file = withContext(Dispatchers.IO) {
                    fileLock.withLock {
                        files.prepare(release, download = { temp ->
                            if (afterSettings) throw IOException()
                            val network = network()
                            val unmetered = connectivity.getNetworkCapabilities(network)
                                ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) == true
                            if (!unmetered && !allowMetered) throw Metered()
                            withContext(Dispatchers.Main.immediate) { current = current.copy(phase = DOWNLOADING) }
                            download(release, network, temp)
                        }, verifying = {
                            withContext(Dispatchers.Main.immediate) { current = current.copy(phase = VERIFYING) }
                        })
                    }
                }
                launchInstaller(file, afterSettings)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                when (e) {
                    is Metered -> current = current.copy(phase = METERED)
                    is IOException -> error("Unduhan belum selesai. Periksa koneksi dan ruang penyimpanan, lalu coba lagi.")
                    else -> error("APK tidak dapat diverifikasi. Aureus tidak memasangnya.")
                }
            }
        }
    }

    private suspend fun download(release: UpdateRelease, network: Network, file: File) {
        var reported = 0L
        withTimeoutOrNull(TimeUnit.MINUTES.toMillis(15)) {
            file.outputStream().use { output ->
                ReleaseSource.download(network, release, output) { bytes ->
                    if (bytes - reported >= 256 * 1024 || bytes == release.sizeBytes) {
                        reported = bytes
                        withContext(Dispatchers.Main.immediate) { current = current.copy(downloadedBytes = bytes) }
                    }
                }
            }
        } ?: throw IOException()
    }

    private fun launchInstaller(file: File, afterSettings: Boolean) {
        val foreground = launcher
        if (!continueInForeground || foreground == null || !current.showPrompt) {
            current = current.copy(phase = READY)
            return
        }
        try {
            when {
                app.canInstall() -> {
                    current = current.copy(phase = INSTALLING)
                    foreground.launch(app.installerIntent(file))
                }
                afterSettings -> error("Izin pemasangan belum diberikan. Tidak ada pembaruan yang dipasang.")
                else -> {
                    current = current.copy(phase = SETTINGS)
                    foreground.launch(app.sourceSettings())
                }
            }
        } catch (_: RuntimeException) {
            error("Android tidak dapat membuka izin atau pemasang. Coba lagi nanti.")
        }
    }

    private fun continueSettings() {
        if (!settingsReturned || launcher == null || current.phase != SETTINGS) return
        settingsReturned = false
        prepare(afterSettings = true)
    }

    private fun installerReturned() {
        val installed = app.installedPackage()
        val code = PackageInfoCompat.getLongVersionCode(installed)
        if (code >= (current.available?.versionCode ?: return)) {
            current = initialState().copy(phase = CURRENT)
        } else {
            current = current.copy(phase = READY, message = "Pemasangan dibatalkan atau belum selesai. Versi terpasang belum berubah.")
        }
    }

    private fun error(message: String) {
        current = current.copy(phase = ERROR, message = message)
    }

    private class Metered : Exception()
}

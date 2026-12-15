package com.aureus.moneytracking

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.provider.OpenableColumns
import androidx.test.uiautomator.By
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until

internal fun UiDevice.pickBackup(app: Context, uri: Uri) {
    // MediaStore may rename a download when the requested name already exists.
    val name = checkNotNull(app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)).use {
        check(it.moveToFirst()) { "Missing backup fixture: $uri" }
        checkNotNull(it.getString(0))
    }
    val file = By.text(name)
    val drawer = By.text("Open from")
    val deadline = SystemClock.elapsedRealtime() + 15_000L
    var openedRoots = false
    var selectedDownloads = false
    var selectedFile = false
    while (SystemClock.elapsedRealtime() < deadline) {
        try {
            when {
                selectedFile -> {
                    if (wait(Until.hasObject(By.pkg(app.packageName)), 500L) && currentPackageName == app.packageName) return
                }
                selectedDownloads -> {
                    val item = wait(Until.findObject(file), 500L) ?: continue
                    if (hasObject(drawer)) continue
                    item.click()
                    selectedFile = true
                }
                openedRoots || hasObject(drawer) -> {
                    val downloads = wait(Until.findObject(By.text("Downloads")), 500L) ?: continue
                    downloads.click()
                    selectedDownloads = true
                }
                hasObject(file) -> {
                    val item = findObject(file) ?: continue
                    item.click()
                    selectedFile = true
                }
                else -> {
                    val roots = wait(Until.findObject(By.desc("Show roots")), 500L) ?: continue
                    if (hasObject(drawer) || hasObject(file)) continue
                    roots.click()
                    openedRoots = true
                }
            }
        } catch (_: StaleObjectException) {
            // DocumentsUI replaces accessibility nodes as the drawer and directory load.
        }
    }
    error("Picker timeout for $name: roots=$openedRoots downloads=$selectedDownloads file=$selectedFile foreground=$currentPackageName")
}

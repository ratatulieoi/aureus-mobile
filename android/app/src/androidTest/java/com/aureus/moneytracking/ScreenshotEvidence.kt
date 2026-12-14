package com.aureus.moneytracking

import android.app.Instrumentation
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.test.uiautomator.UiDevice
import java.io.File
import org.junit.Assert.*

/** Store the original emulator frame immediately, before any later navigation can fail. */
internal object ScreenshotEvidence {
    fun capture(instrumentation: Instrumentation, directory: File, name: String, dark: Boolean? = null) {
        instrumentation.waitForIdleSync()
        directory.mkdirs()
        val device = UiDevice.getInstance(instrumentation)
        val file = File(directory, "$name.png")
        assertTrue("Could not capture $name", device.takeScreenshot(file))
        val frame = checkNotNull(BitmapFactory.decodeFile(file.path))
        try {
            assertEquals(device.displayWidth, frame.width)
            assertEquals(device.displayHeight, frame.height)
            if (dark != null) {
                val samples = (1..9).flatMap { y -> (1..9).map { x ->
                    Color.luminance(frame.getPixel(frame.width * x / 10, frame.height * y / 10))
                } }
                assertEquals("$name theme", dark, samples.sorted()[samples.size / 2] < 0.3f)
            }
        } finally {
            frame.recycle()
        }
    }
}

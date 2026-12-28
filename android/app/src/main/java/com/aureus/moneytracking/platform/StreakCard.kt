package com.aureus.moneytracking.platform

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.util.DisplayMetrics
import androidx.annotation.DrawableRes
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.createBitmap
import com.aureus.moneytracking.R
import com.aureus.moneytracking.domain.INDONESIAN
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.text.NumberFormat

// Render the card from the count alone. Never capture the screen or pass the ledger to the renderer.
internal fun streakCardPng(context: Context, days: Int): ByteArray {
    require(days > 0)
    val image = createBitmap(1080, 1350)
    try {
        val canvas = Canvas(image)
        // Use a fixed 400 × 500 artboard, independent of device density and font preferences.
        canvas.scale(image.width / 400f, image.height / 500f)
        fun art(@DrawableRes id: Int, x: Int, y: Int, w: Int, h: Int) {
            val drawable = checkNotNull(context.resources.getDrawableForDensity(id, DisplayMetrics.DENSITY_XXXHIGH, null))
            drawable.setBounds(x, y, x + w, y + h)
            drawable.draw(canvas)
        }
        canvas.drawColor(0xFF8FC9FC.toInt())
        art(R.drawable.awan_sky_puff, -21, 67, 124, 44)
        art(R.drawable.awan_sky_sun, 305, 39, 75, 46)
        art(R.drawable.awan_sky_wisp, 278, 136, 110, 24)
        art(R.drawable.awan_sky_wisp, -23, 192, 90, 20)
        art(R.drawable.awan_bank, 0, 268, 400, 185)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = 0xFFFDFDF9.toInt()
        canvas.drawRect(0f, 443f, 400f, 500f, paint)
        art(R.drawable.home_streak, 147, 53, 106, 113)
        art(R.drawable.awan_sparkle, 119, 107, 29, 29)
        art(R.drawable.awan_sparkle, 244, 68, 24, 24)

        val heading = ResourcesCompat.getFont(context, R.font.manrope_800)
        paint.color = 0xFF132D40.toInt()
        paint.textAlign = Paint.Align.CENTER
        paint.typeface = heading
        paint.letterSpacing = -.045f
        paint.textSize = 116f
        val count = NumberFormat.getIntegerInstance(INDONESIAN).format(days)
        val width = paint.measureText(count)
        if (width > 340f) paint.textSize *= 340f / width
        canvas.drawText(count, 200f, 260f, paint)
        paint.textSize = 36f
        canvas.drawText(if (days == 1) "hari" else "hari beruntun", 200f, 305f, paint)
        paint.typeface = ResourcesCompat.getFont(context, R.font.jakarta_650)
        paint.letterSpacing = 0f
        paint.textSize = 22f
        canvas.drawText("mencatat keuangan", 200f, 342f, paint)

        // The transparent adaptive foreground includes a safe zone around the mark.
        art(R.mipmap.ic_launcher_foreground, 120, 411, 58, 58)
        paint.typeface = heading
        paint.letterSpacing = -.045f
        paint.textAlign = Paint.Align.LEFT
        paint.textSize = 27f
        canvas.drawText("Aureus", 174f, 449f, paint)

        val output = ByteArrayOutputStream()
        if (!image.compress(Bitmap.CompressFormat.PNG, 100, output)) throw IOException("Kartu tidak dapat dibuat.")
        return output.toByteArray()
    } finally {
        image.recycle()
    }
}

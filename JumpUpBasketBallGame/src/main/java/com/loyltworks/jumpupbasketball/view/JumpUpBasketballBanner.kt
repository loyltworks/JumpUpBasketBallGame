package com.loyltworks.jumpupbasketball.view

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface

/** Port of makeJumpUpBasketballBannerImage(): a 1152 x 456 PlayZone banner. */
internal fun renderJumpUpBasketballBanner(): Bitmap {
    val width = 1152f
    val height = 456f
    val bitmap = Bitmap.createBitmap(width.toInt(), height.toInt(), Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    paint.shader = LinearGradient(
        0f, 0f, width, height,
        intArrayOf(hex("#0F172A"), hex("#312E81"), hex("#9D174D")),
        floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP,
    )
    canvas.drawRect(0f, 0f, width, height, paint)
    paint.shader = null

    fun fill(color: Int, left: Float, top: Float, w: Float, h: Float, radius: Float = 0f) {
        paint.style = Paint.Style.FILL
        paint.color = color
        canvas.drawRoundRect(RectF(left, top, left + w, top + h), radius, radius, paint)
    }

    fill(hex("#1E293B"), 0f, 332f, width, 124f) // rooftop floor

    fill(hex("#FFFFFF", 0.88f), 840f, 64f, 210f, 140f, 16f) // backboard
    paint.style = Paint.Style.STROKE
    paint.strokeWidth = 8f
    paint.color = hex("#1E293B")
    canvas.drawRoundRect(RectF(840f, 64f, 1050f, 204f), 16f, 16f, paint)

    fill(hex("#F97316"), 892f, 196f, 108f, 16f, 8f) // rim
    fill(hex("#EA580C"), 690f, 344f, 220f, 26f, 13f) // trampoline

    fill(hex("#F97316"), 744f, 204f, 112f, 112f, 56f) // ball
    paint.style = Paint.Style.STROKE
    paint.strokeWidth = 5f
    paint.color = hex("#7C2D12")
    canvas.drawCircle(800f, 260f, 56f, paint)

    fill(hex("#6366F1"), 56f, 74f, 248f, 48f, 24f) // badge

    fun text(value: String, x: Float, top: Float, size: Float, weight: Int, color: Int) {
        paint.style = Paint.Style.FILL
        paint.color = color
        paint.textSize = size
        paint.typeface = Typeface.create(if (weight >= 800) "sans-serif-black" else "sans-serif", Typeface.BOLD)
        canvas.drawText(value, x, top - paint.fontMetrics.ascent, paint) // iOS positions by top edge
    }
    text("STAGE ARCADE", 86f, 86f, 22f, 700, -1)
    text("JUMP UP 3D", 56f, 146f, 64f, 800, -1)
    text("Bounce  •  Swipe to Shoot  •  3 Themes", 56f, 232f, 30f, 600, hex("#FDE68A"))
    return bitmap
}

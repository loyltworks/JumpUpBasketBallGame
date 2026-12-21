package com.loyltworks.jumpupbasketball.view

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import com.loyltworks.jumpupbasketball.model.JumpUpBasketballCourtTheme
import com.loyltworks.jumpupbasketball.model.JumpUpBasketballStageDefinition
import kotlin.math.max
import kotlin.math.min

/** Sky, skyline, floor, painted key and court lines. Redrawn only when the stage or size changes. */
class JumpUpCourtBackgroundView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    View(context, attrs) {

    var stage: JumpUpBasketballStageDefinition = JumpUpBasketballStageDefinition.stage(0)
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(canvas: Canvas) {
        val density = resources.displayMetrics.density
        val w = width / density
        val h = height / density
        if (w <= 10 || h <= 10) return
        canvas.save()
        canvas.scale(density, density)

        val palette = stage.palette
        val horizon = h * 0.64f

        fill(canvas, 0f, horizon, w, palette.skyHexes)
        drawBackdrop(canvas, w, h, horizon)
        fill(canvas, horizon, h, w, palette.floorHexes)

        val key = Path().apply {
            moveTo(w * 0.32f, horizon)
            lineTo(w * 0.68f, horizon)
            lineTo(w * 0.78f, h * 0.88f)
            lineTo(w * 0.22f, h * 0.88f)
            close()
        }
        paint.style = Paint.Style.FILL
        paint.color = hex(palette.keyFillHex, palette.keyFillAlpha)
        canvas.drawPath(key, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2f
        paint.color = hex(palette.keyStrokeHex, palette.keyStrokeAlpha)
        canvas.drawPath(key, paint)

        paint.strokeWidth = 1.2f
        paint.color = hex(palette.courtLinesHex, palette.courtLinesAlpha)
        val vanishY = horizon - h * 0.18f
        val t = (horizon - vanishY) / max(1f, h - vanishY)
        for (i in 0..8) {
            val bottomX = w / 8f * i
            canvas.drawLine(w * 0.5f + (bottomX - w * 0.5f) * t, horizon, bottomX, h, paint)
        }
        for (fraction in floatArrayOf(0.18f, 0.42f, 0.70f)) {
            val y = horizon + (h - horizon) * fraction
            canvas.drawLine(0f, y, w, y, paint)
        }
        paint.style = Paint.Style.FILL
        canvas.restore()
    }

    private fun fill(canvas: Canvas, top: Float, bottom: Float, w: Float, colors: List<String>) {
        paint.style = Paint.Style.FILL
        paint.color = -0x1000000
        paint.shader = LinearGradient(
            0f, top, 0f, bottom, colors.map { hex(it) }.toIntArray(), null, Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, top, w, bottom, paint)
        paint.shader = null
    }

    private fun drawBackdrop(canvas: Canvas, w: Float, h: Float, horizon: Float) {
        val palette = stage.palette
        val silhouette = Path()
        val accent = Path()

        when (stage.theme) {
            JumpUpBasketballCourtTheme.ROOFTOP_DAWN -> {
                val r = min(w, h) * 0.13f
                accent.addCircle(w * 0.5f, horizon - 34f, r, Path.Direction.CW)
                val widths = floatArrayOf(0.15f, 0.13f, 0.15f, 0.14f, 0.15f, 0.14f, 0.14f)
                val heights = floatArrayOf(0.18f, 0.25f, 0.19f, 0.13f, 0.22f, 0.27f, 0.17f)
                var x = 0f
                for (i in widths.indices) {
                    val towerW = w * widths[i]
                    silhouette.addRect(x, horizon - h * heights[i], x + towerW + 1f, horizon, Path.Direction.CW)
                    x += towerW
                }
            }

            JumpUpBasketballCourtTheme.COURT -> {
                silhouette.moveTo(0f, horizon)
                silhouette.lineTo(0f, horizon - h * 0.16f)
                silhouette.quadTo(w * 0.5f, horizon - h * 0.30f, w, horizon - h * 0.16f)
                silhouette.lineTo(w, horizon)
                silhouette.close()
                accent.addRect(0f, horizon - 14f, w, horizon, Path.Direction.CW)
            }

            JumpUpBasketballCourtTheme.BEACH -> {
                silhouette.addRect(0f, horizon - 34f, w, horizon, Path.Direction.CW)
                accent.addCircle(w * 0.78f, horizon - 46f, min(w, h) * 0.11f, Path.Direction.CW)
            }

            JumpUpBasketballCourtTheme.SKYSCRAPER -> {
                val widths = floatArrayOf(0.14f, 0.12f, 0.16f, 0.16f, 0.14f, 0.14f, 0.14f)
                val heights = floatArrayOf(0.22f, 0.31f, 0.25f, 0.18f, 0.29f, 0.34f, 0.21f)
                var x = 0f
                for (i in widths.indices) {
                    val towerW = w * widths[i]
                    val towerH = h * heights[i]
                    silhouette.addRect(x, horizon - towerH, x + towerW + 1f, horizon, Path.Direction.CW)
                    if (i != 3) {
                        for (row in 0 until 3) for (col in 0 until 2) {
                            val wx = x + towerW * (0.24f + col * 0.36f)
                            val wy = horizon - towerH + 14f + row * 18f
                            if (wy + 8f < horizon - 6f) accent.addRect(RectF(wx, wy, wx + 6f, wy + 8f), Path.Direction.CW)
                        }
                    }
                    x += towerW
                }
            }
        }

        paint.style = Paint.Style.FILL
        paint.color = hex(palette.silhouetteHex, palette.silhouetteAlpha)
        canvas.drawPath(silhouette, paint)
        paint.color = hex(palette.accentHex, palette.accentAlpha)
        canvas.drawPath(accent, paint)
    }
}

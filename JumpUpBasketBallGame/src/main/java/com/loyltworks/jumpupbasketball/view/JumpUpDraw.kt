package com.loyltworks.jumpupbasketball.view

import android.graphics.Color
import android.graphics.Matrix
import android.graphics.RadialGradient
import android.graphics.Shader
import kotlin.math.roundToInt

internal fun hex(value: String, alpha: Float = 1f): Int {
    val color = Color.parseColor(value)
    return Color.argb((alpha.coerceIn(0f, 1f) * 255).roundToInt(), Color.red(color), Color.green(color), Color.blue(color))
}

/** Elliptical radial gradient, equivalent to a CAGradientLayer of type .radial. */
internal fun ellipseGradient(cx: Float, cy: Float, rx: Float, ry: Float, colors: IntArray, stops: FloatArray): Shader =
    RadialGradient(0f, 0f, 1f, colors, stops, Shader.TileMode.CLAMP).apply {
        setLocalMatrix(Matrix().apply {
            setScale(rx, ry)
            postTranslate(cx, cy)
        })
    }

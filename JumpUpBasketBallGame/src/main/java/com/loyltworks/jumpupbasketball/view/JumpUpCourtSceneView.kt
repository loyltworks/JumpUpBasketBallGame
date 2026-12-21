package com.loyltworks.jumpupbasketball.view

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import com.loyltworks.jumpupbasketball.engine.JumpUpBasketballEngine
import com.loyltworks.jumpupbasketball.engine.JumpUpBasketballEngine.Companion.BACKBOARD_HEIGHT
import com.loyltworks.jumpupbasketball.engine.JumpUpBasketballEngine.Companion.BALL_DIAMETER
import com.loyltworks.jumpupbasketball.engine.JumpUpBasketballEngine.Companion.RIM_WIDTH
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

/** Draws hoop, net, trampoline, aim dots, barrier and ball, and handles swipe input. */
class JumpUpCourtSceneView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    View(context, attrs) {

    var engine: JumpUpBasketballEngine? = null

    /** Called after touch input changes the engine. */
    var onInput: (() -> Unit)? = null

    private val density = resources.displayMetrics.density
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val rect = RectF()
    private val dots = FloatArray(12)

    private var velocityTracker: VelocityTracker? = null
    private var downX = 0f
    private var downY = 0f
    private var dragging = false

    // Ball shaders never change, so they are built once.
    private val radius = BALL_DIAMETER / 2f
    private val bodyShader = ellipseGradient(
        BALL_DIAMETER * (0.32f - 0.5f), BALL_DIAMETER * (0.28f - 0.5f),
        BALL_DIAMETER * 0.62f, BALL_DIAMETER * 0.66f,
        intArrayOf(hex("#FDBA74"), hex("#FB923C"), hex("#F97316"), hex("#EA580C"), hex("#9A3412")),
        floatArrayOf(0f, 0.24f, 0.56f, 0.84f, 1f),
    )
    private val edgeShader = ellipseGradient(
        BALL_DIAMETER * (0.36f - 0.5f), BALL_DIAMETER * (0.32f - 0.5f),
        BALL_DIAMETER * 0.64f, BALL_DIAMETER * 0.68f,
        intArrayOf(0, 0, hex("#431407", 0.18f), hex("#431407", 0.42f)),
        floatArrayOf(0f, 0.56f, 0.84f, 1f),
    )
    private val highlightShader = ellipseGradient(
        0f, 0f, BALL_DIAMETER * 0.21f, BALL_DIAMETER * 0.15f,
        intArrayOf(hex("#FFFFFF", 0.55f), hex("#FFF7ED", 0.22f), hex("#FFFFFF", 0f)),
        floatArrayOf(0f, 0.48f, 1f),
    )
    private val glowShader = ellipseGradient(
        0f, 0f, radius + 14f, radius + 14f,
        intArrayOf(hex("#F97316", 0.65f), hex("#FB923C", 0.28f), hex("#F97316", 0f)),
        floatArrayOf(0.45f, 0.72f, 1f),
    )
    private val shadowShader = ellipseGradient(
        0f, 0f, BALL_DIAMETER * 0.58f, 9f,
        intArrayOf(hex("#000000", 0.42f), hex("#000000", 0.20f), hex("#000000", 0f)),
        floatArrayOf(0f, 0.52f, 1f),
    )
    private val seams = Path().apply {
        val r = BALL_DIAMETER / 2f
        val d = BALL_DIAMETER
        moveTo(-r, 0f)
        lineTo(r, 0f)
        moveTo(0f, -r)
        lineTo(0f, r)
        moveTo(d * 0.20f - r, d * 0.10f - r)
        quadTo(d * 0.45f - r, 0f, d * 0.20f - r, d * 0.90f - r)
        moveTo(d * 0.80f - r, d * 0.10f - r)
        quadTo(d * 0.55f - r, 0f, d * 0.80f - r, d * 0.90f - r)
    }
    private val ballClip = Path().apply { addCircle(0f, 0f, BALL_DIAMETER / 2f, Path.Direction.CW) }

    // region Touch

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val game = engine ?: return false
        // Raw screen velocity tracking of the first finger only.
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                dragging = false
                velocityTracker?.recycle()
                velocityTracker = VelocityTracker.obtain().also { it.addMovement(event) }
                parent?.requestDisallowInterceptTouchEvent(true)
            }

            MotionEvent.ACTION_MOVE -> {
                velocityTracker?.addMovement(event)
                if (!dragging && hypot(event.x - downX, event.y - downY) > touchSlop) dragging = true
                if (dragging) sendDrag(game, event.x, event.y, release = false)
            }

            MotionEvent.ACTION_UP -> {
                velocityTracker?.addMovement(event)
                if (dragging) sendDrag(game, event.x, event.y, release = true)
                endTouch()
                performClick()
            }

            MotionEvent.ACTION_POINTER_UP -> {
                if (event.actionIndex == 0) {
                    game.cancelDrag()
                    endTouch()
                    onInput?.invoke()
                }
            }

            MotionEvent.ACTION_CANCEL -> {
                game.cancelDrag()
                endTouch()
                onInput?.invoke()
            }
        }
        return true
    }

    override fun performClick(): Boolean = super.performClick()

    private fun sendDrag(game: JumpUpBasketballEngine, x: Float, y: Float, release: Boolean) {
        val tracker = velocityTracker ?: return
        tracker.computeCurrentVelocity(1000)
        val dx = (x - downX) / density
        val dy = (y - downY) / density
        val vx = tracker.xVelocity / density
        val vy = tracker.yVelocity / density
        if (release) game.release(dx, dy, vx, vy) else game.drag(dx, dy, vx, vy)
        onInput?.invoke()
    }

    private fun endTouch() {
        dragging = false
        velocityTracker?.recycle()
        velocityTracker = null
    }

    // endregion

    // region Drawing

    override fun onDraw(canvas: Canvas) {
        val game = engine ?: return
        if (game.courtWidth <= 10 || game.courtHeight <= 10) return
        canvas.save()
        canvas.scale(density, density)

        drawBackboard(canvas, game)
        drawHoopHalf(canvas, game, front = false)
        // A scoring ball sits between the two rim halves so it visibly passes through.
        if (game.isBallBehindFrontRim) drawBall(canvas, game)
        drawShadow(canvas, game)
        drawTrampoline(canvas, game)
        drawAimDots(canvas, game)
        drawHoopHalf(canvas, game, front = true)
        if (!game.isBallBehindFrontRim) drawBall(canvas, game)
        drawBarrier(canvas, game)
        canvas.restore()
    }

    private fun solid(color: Int) {
        paint.shader = null
        paint.style = Paint.Style.FILL
        paint.color = color
    }

    private fun line(color: Int, width: Float, cap: Paint.Cap = Paint.Cap.BUTT) {
        paint.shader = null
        paint.style = Paint.Style.STROKE
        paint.color = color
        paint.strokeWidth = width
        paint.strokeCap = cap
        paint.strokeJoin = Paint.Join.ROUND
    }

    private fun gradient(shader: Shader, alpha: Float = 1f) {
        solid(-0x1000000)
        paint.alpha = (alpha.coerceIn(0f, 1f) * 255).toInt()
        paint.shader = shader
    }

    private fun drawBackboard(canvas: Canvas, game: JumpUpBasketballEngine) {
        val width = game.backboardWidth
        canvas.save()
        canvas.translate(game.hoopX, game.hoopY)
        canvas.rotate(Math.toDegrees(game.hoopTiltAngle.toDouble()).toFloat())

        // Stanchion
        val stanchionY = -36f - BACKBOARD_HEIGHT * 0.45f
        solid(hex("#475569"))
        canvas.drawRoundRect(-6f, stanchionY - 32f, 6f, stanchionY + 32f, 4f, 4f, paint)

        // Board with soft drop shadow
        rect.set(-width / 2f, -36f - BACKBOARD_HEIGHT / 2f, width / 2f, -36f + BACKBOARD_HEIGHT / 2f)
        solid(hex("#000000", 0.12f))
        rect.offset(0f, 4f)
        canvas.drawRoundRect(rect, 12f, 12f, paint)
        rect.offset(0f, -4f)
        solid(hex("#FFFFFF", 0.84f))
        canvas.drawRoundRect(rect, 12f, 12f, paint)
        rect.inset(2f, 2f)
        line(hex("#1E293B"), 4f)
        canvas.drawRoundRect(rect, 10f, 10f, paint)

        // Shooter square
        val top = rect.centerY() + 16f - 19f
        line(hex("#EF4444"), 3.5f)
        canvas.drawRoundRect(-26f, top, 26f, top + 38f, 3f, 3f, paint)
        canvas.restore()
    }

    private fun drawHoopHalf(canvas: Canvas, game: JumpUpBasketballEngine, front: Boolean) {
        canvas.save()
        val angle = Math.toDegrees(game.hoopTiltAngle.toDouble()).toFloat()
        val sinA = sin(game.hoopTiltAngle)
        val cosA = kotlin.math.cos(game.hoopTiltAngle)
        // Rim centre is (rimShake, 24) rotated around the hoop anchor.
        canvas.translate(
            game.hoopX + game.rimShakeOffset * cosA - 24f * sinA,
            game.hoopY + game.rimShakeOffset * sinA + 24f * cosA,
        )
        canvas.rotate(angle)
        canvas.translate(-RIM_WIDTH / 2f, -33f) // local 78 x 66 box

        drawNet(canvas, game, front)

        line(if (front) hex("#F97316") else hex("#C2410C"), if (front) 6.5f else 6f, Paint.Cap.ROUND)
        rect.set(0f, 0f, RIM_WIDTH, 15f)
        canvas.drawArc(rect, if (front) 0f else 180f, 180f, false, paint)
        canvas.restore()
    }

    private fun drawNet(canvas: Canvas, game: JumpUpBasketballEngine, front: Boolean) {
        val topWidth = RIM_WIDTH - 8f
        val compression = game.netCompression
        val ripple = sin(game.netRipplePhase) * compression * 3f
        val height = 50f * (1f - compression * 0.24f)
        val bottomWidth = topWidth * 0.56f + compression * 8f
        val mid = RIM_WIDTH / 2f
        val topLeft = mid - topWidth / 2f
        val bottomLeft = mid - bottomWidth / 2f + game.netSway + ripple
        val top = 8f
        val bottom = top + height
        val columns = 5

        path.rewind()
        for (i in 0..columns) {
            val f = i / columns.toFloat()
            val tx = topLeft + topWidth * f
            val bx = bottomLeft + bottomWidth * f
            path.moveTo(tx, top)
            path.lineTo(bx, bottom)
            if (front && i < columns) {
                val next = (i + 1) / columns.toFloat()
                val nextTx = topLeft + topWidth * next
                val nextBx = bottomLeft + bottomWidth * next
                val midY = top + height / 2f
                val midX = (tx + nextTx) / 2f + (game.netSway + ripple) / 2f
                path.moveTo(tx, top)
                path.lineTo(midX, midY)
                path.lineTo(nextBx, bottom)
                path.moveTo(nextTx, top)
                path.lineTo(midX, midY)
                path.lineTo(bx, bottom)
            }
        }
        path.moveTo(bottomLeft, bottom)
        path.lineTo(bottomLeft + bottomWidth, bottom)
        line(if (front) -1 else hex("#FFFFFF", 0.78f), if (front) 2.2f else 2f)
        canvas.drawPath(path, paint)
    }

    private fun drawShadow(canvas: Canvas, game: JumpUpBasketballEngine) {
        canvas.save()
        canvas.translate(game.ballX, game.trampolineY + 20f)
        canvas.scale(game.shadowScale, game.shadowScale)
        gradient(shadowShader, game.shadowAlpha)
        canvas.drawOval(-BALL_DIAMETER * 0.58f, -9f, BALL_DIAMETER * 0.58f, 9f, paint)
        canvas.restore()
    }

    private fun drawTrampoline(canvas: Canvas, game: JumpUpBasketballEngine) {
        val w = min(192f, game.courtWidth * 0.46f)
        val h = 52f
        val padX = 14f
        val topY = 12f
        val legY = h - 4f
        val sag = game.trampolineCompression * 14f
        canvas.save()
        canvas.translate(game.trampolineX - w / 2f, game.trampolineY - h / 2f)

        line(hex("#FACC15", game.sweetSpotGlow * 0.85f), 4f)
        val glowTop = topY - 4f + sag * 0.5f
        canvas.drawOval(padX + 6f, glowTop, w - padX - 6f, glowTop + 18f, paint)

        line(hex("#334155"), 5f, Paint.Cap.ROUND)
        canvas.drawLine(padX + 8f, topY + 6f, padX - 2f, legY, paint)
        canvas.drawLine(w - padX - 8f, topY + 6f, w - padX + 2f, legY, paint)
        canvas.drawLine(w / 2f, topY + 10f, w / 2f, legY, paint)

        path.rewind()
        path.moveTo(padX, topY)
        path.quadTo(w / 2f, topY + 14f + sag * 1.4f, w - padX, topY)
        path.lineTo(w - padX - 6f, topY + 10f)
        path.quadTo(w / 2f, topY + 22f + sag * 1.4f, padX + 6f, topY + 10f)
        path.close()
        solid(hex("#0F172A"))
        canvas.drawPath(path, paint)
        line(hex("#EA580C"), 3f)
        canvas.drawPath(path, paint)

        path.rewind()
        path.moveTo(padX + 22f, topY + 5f + sag * 0.35f)
        path.quadTo(w / 2f, topY + 11f + sag * 1.1f, w - padX - 22f, topY + 5f + sag * 0.35f)
        line(hex("#F97316", 0.85f), 2.5f, Paint.Cap.ROUND)
        canvas.drawPath(path, paint)

        line(hex("#94A3B8"), 4.5f, Paint.Cap.ROUND)
        canvas.drawLine(padX - 4f, topY + 2f, padX + 10f, topY + 2f, paint)
        canvas.drawLine(w - padX - 10f, topY + 2f, w - padX + 4f, topY + 2f, paint)
        canvas.restore()
    }

    private fun drawAimDots(canvas: Canvas, game: JumpUpBasketballEngine) {
        if (!game.aimPreview(dots)) return
        val color = when {
            game.stats.isOnFire -> hex("#FF5722")
            game.isInSweetSpot -> hex("#FACC15")
            else -> -1
        }
        val count = dots.size / 2
        for (i in 0 until count) {
            val progress = (i + 1) / count.toFloat()
            val r = 5f * (1f - progress * 0.42f)
            val alpha = 0.88f - progress * 0.52f
            solid(color)
            paint.alpha = (alpha * 255).toInt()
            canvas.drawCircle(dots[i * 2], dots[i * 2 + 1], r, paint)
            line(hex("#EA580C", 0.7f * alpha), 1f)
            canvas.drawCircle(dots[i * 2], dots[i * 2 + 1], r - 0.5f, paint)
        }
    }

    private fun drawBall(canvas: Canvas, game: JumpUpBasketballEngine) {
        canvas.save()
        canvas.translate(game.ballX, game.ballY)
        canvas.scale(game.ballScale, game.ballScale)

        if (game.stats.isOnFire) {
            gradient(glowShader)
            canvas.drawCircle(0f, 0f, radius + 14f, paint)
        }
        canvas.save()
        canvas.clipPath(ballClip)
        gradient(bodyShader)
        canvas.drawCircle(0f, 0f, radius, paint)

        canvas.save()
        canvas.rotate(Math.toDegrees(game.ballRotation.toDouble()).toFloat())
        line(hex("#431407", 0.88f), 2f)
        canvas.drawPath(seams, paint)
        canvas.restore()

        gradient(edgeShader)
        canvas.drawCircle(0f, 0f, radius, paint)

        canvas.save()
        canvas.translate(BALL_DIAMETER * 0.32f - radius, BALL_DIAMETER * 0.24f - radius)
        canvas.rotate(-180f / 7f)
        gradient(highlightShader)
        canvas.drawOval(-BALL_DIAMETER * 0.21f, -BALL_DIAMETER * 0.15f, BALL_DIAMETER * 0.21f, BALL_DIAMETER * 0.15f, paint)
        canvas.restore()
        canvas.restore()

        line(hex("#7C2D12", 0.88f), 1.5f)
        canvas.drawCircle(0f, 0f, radius - 0.75f, paint)
        canvas.restore()
    }

    private fun drawBarrier(canvas: Canvas, game: JumpUpBasketballEngine) {
        if (!game.isBarrierVisible) return
        val stage = game.stats.currentStage
        val w = stage.barrierWidth
        val h = 16f
        val open = game.isBarrierOpenWindow
        val alpha = if (open) 0.20f else 1f

        canvas.save()
        canvas.translate(game.barrierX, game.barrierY)
        if (open) canvas.scale(0.28f, 0.72f)
        canvas.translate(-w / 2f, -h / 2f)

        rect.set(0f, 0f, w, h)
        solid(hex("#EF4444", 0.92f * alpha))
        canvas.drawRoundRect(rect, 8f, 8f, paint)
        line(hex("#FFFFFF", 0.9f * alpha), 2f)
        canvas.drawRoundRect(rect, 8f, 8f, paint)
        solid(hex("#FCA5A5", 0.45f * alpha))
        canvas.drawRoundRect(8f, 5f, w - 8f, h - 5f, 3f, 3f, paint)

        if (game.barrierHitsRemaining < stage.barrierMaxHits) {
            path.rewind()
            path.moveTo(w * 0.35f, 2f)
            path.lineTo(w * 0.48f, h * 0.55f)
            path.lineTo(w * 0.42f, h - 2f)
            path.moveTo(w * 0.65f, 2f)
            path.lineTo(w * 0.56f, h * 0.65f)
            line(hex("#FEF08A", alpha), 2f, Paint.Cap.ROUND)
            canvas.drawPath(path, paint)
        }
        canvas.restore()
    }

    // endregion
}

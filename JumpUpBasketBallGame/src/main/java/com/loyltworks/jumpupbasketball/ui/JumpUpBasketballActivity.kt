package com.loyltworks.jumpupbasketball.ui

import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import android.content.res.ColorStateList
import android.os.Build
import android.os.Bundle
import android.view.Choreographer
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.loyltworks.jumpupbasketball.R
import com.loyltworks.jumpupbasketball.data.JumpUpBasketballPrefs
import com.loyltworks.jumpupbasketball.engine.JumpUpBasketballEngine
import com.loyltworks.jumpupbasketball.engine.JumpUpCallout
import com.loyltworks.jumpupbasketball.engine.JumpUpHaptic
import com.loyltworks.jumpupbasketball.model.JumpUpBasketballPhase
import com.loyltworks.jumpupbasketball.model.JumpUpBasketballStageDefinition
import com.loyltworks.jumpupbasketball.view.JumpUpCourtBackgroundView
import com.loyltworks.jumpupbasketball.view.JumpUpCourtSceneView
import com.loyltworks.jumpupbasketball.view.hex
import kotlin.math.roundToInt

class JumpUpBasketballActivity : AppCompatActivity(), JumpUpBasketballEngine.Listener {

    private lateinit var engine: JumpUpBasketballEngine
    private lateinit var background: JumpUpCourtBackgroundView
    private lateinit var scene: JumpUpCourtSceneView
    private lateinit var sweetSpot: TextView

    private var bottomInset = 0
    private var lastFrameNanos = 0L
    private var frameScheduled = false
    private var isForeground = false
    private var progressAnimator: ValueAnimator? = null
    private var hintAnimator: ObjectAnimator? = null

    private val frameCallback = Choreographer.FrameCallback { now ->
        frameScheduled = false
        val dt = if (lastFrameNanos == 0L) 0f else (now - lastFrameNanos) / 1_000_000_000f
        lastFrameNanos = now
        engine.tick(dt)
        render()
        scheduleFrame()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.jub_activity_game)

        val prefs = JumpUpBasketballPrefs(this)
        engine = JumpUpBasketballEngine({ prefs.bestScore }, { prefs.bestScore = it })
        engine.listener = this

        background = findViewById(R.id.jub_court_background)
        scene = findViewById(R.id.jub_court_scene)
        sweetSpot = findViewById(R.id.jub_sweet_spot)
        scene.engine = engine
        scene.onInput = {
            if (engine.phase == JumpUpBasketballPhase.PLAYING) showReady(false)
            render()
            scheduleFrame()
        }
        scene.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> syncCourtSize() }

        findViewById<View>(R.id.jub_back).setOnClickListener { finish() }
        findViewById<View>(R.id.jub_exit).setOnClickListener { finish() }
        findViewById<View>(R.id.jub_start).setOnClickListener {
            if (engine.phase == JumpUpBasketballPhase.READY) {
                engine.startNewGame()
                showReady(false)
                scheduleFrame()
            }
        }
        findViewById<View>(R.id.jub_primary).setOnClickListener {
            engine.onPrimaryResultAction()
            findViewById<View>(R.id.jub_result_overlay).visibility = View.GONE
            showReady(false)
            scheduleFrame()
        }

        applyInsets()
        startHintAnimation()
        onHudChanged()
    }

    override fun onResume() {
        super.onResume()
        isForeground = true
        scheduleFrame()
    }

    override fun onPause() {
        isForeground = false
        Choreographer.getInstance().removeFrameCallback(frameCallback)
        frameScheduled = false
        lastFrameNanos = 0L
        engine.cancelDrag()
        super.onPause()
    }

    override fun onDestroy() {
        engine.listener = null
        hintAnimator?.cancel()
        progressAnimator?.cancel()
        super.onDestroy()
    }

    private fun scheduleFrame() {
        if (!isForeground || frameScheduled) return
        if (engine.phase != JumpUpBasketballPhase.PLAYING) {
            lastFrameNanos = 0L
            return
        }
        frameScheduled = true
        Choreographer.getInstance().postFrameCallback(frameCallback)
    }

    private fun render() {
        sweetSpot.visibility = if (engine.showSweetSpotBanner) View.VISIBLE else View.INVISIBLE
        scene.invalidate()
    }

    private fun syncCourtSize() {
        val density = resources.displayMetrics.density
        engine.setCourtSize(scene.width / density, scene.height / density, bottomInset / density)
        scene.invalidate()
    }

    private fun applyInsets() {
        val root = findViewById<View>(R.id.jub_root)
        val hud = findViewById<View>(R.id.jub_hud)
        val scroll = findViewById<ScrollView>(R.id.jub_result_scroll)
        val start = findViewById<View>(R.id.jub_start)
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout(),
            )
            bottomInset = bars.bottom
            root.setPadding(bars.left, 0, bars.right, 0)
            hud.setPadding(0, bars.top, 0, 0)
            scroll.setPadding(0, bars.top, 0, bars.bottom)
            setBottomMargin(start, dp(22) + bars.bottom)
            setBottomMargin(sweetSpot, dp(168) + bars.bottom)
            scene.post { syncCourtSize() }
            insets
        }
    }

    private fun setBottomMargin(view: View, margin: Int) {
        val params = view.layoutParams as ViewGroup.MarginLayoutParams
        params.bottomMargin = margin
        view.layoutParams = params
    }

    private fun showReady(visible: Boolean) {
        val value = if (visible) View.VISIBLE else View.GONE
        findViewById<View>(R.id.jub_ready_hint).visibility = value
        findViewById<View>(R.id.jub_start).visibility = value
        if (!visible) hintAnimator?.cancel()
    }

    private fun startHintAnimation() {
        hintAnimator = ObjectAnimator.ofPropertyValuesHolder(
            findViewById<View>(R.id.jub_ready_icon),
            PropertyValuesHolder.ofFloat(View.TRANSLATION_Y, dp(8).toFloat(), -dp(10).toFloat()),
            PropertyValuesHolder.ofFloat(View.ALPHA, 1f, 0.35f),
        ).apply {
            duration = 850
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.RESTART
            start()
        }
    }

    // region Engine callbacks

    override fun onHudChanged() {
        val stats = engine.stats
        val stage = stats.currentStage
        val total = JumpUpBasketballStageDefinition.TOTAL_STAGES

        text(R.id.jub_lives, getString(R.string.jub_balls, stats.livesOrShotsRemaining))
        tint(
            R.id.jub_lives,
            when {
                stats.livesOrShotsRemaining <= 1 -> "#EF4444"
                stats.livesOrShotsRemaining == 2 -> "#F59E0B"
                else -> "#10B981"
            },
        )
        text(
            R.id.jub_stage_pill,
            getString(R.string.jub_stage_pill, stage.stageNumber, total, stats.basketsInStage, stats.targetBasketsInStage),
        )
        text(R.id.jub_score, getString(R.string.jub_score, stats.score))
        text(R.id.jub_best, getString(R.string.jub_best, stats.bestScore))
        text(
            R.id.jub_streak,
            getString(if (stats.isOnFire) R.string.jub_streak_fire else R.string.jub_streak, stats.streak),
        )
        text(R.id.jub_stage_banner, stage.themeDisplayName)
        tint(R.id.jub_stage_banner, stage.themeBadgeHex, 0.92f)
        findViewById<View>(R.id.jub_on_fire).visibility = if (stats.isOnFire) View.VISIBLE else View.GONE
        background.stage = stage
        animateProgress(stats.stageProgress)
    }

    override fun onCallout(type: JumpUpCallout, x: Float, y: Float, points: Int) {
        val layer = findViewById<FrameLayout>(R.id.jub_callouts)
        val density = resources.displayMetrics.density
        val label = layoutInflater.inflate(R.layout.jub_view_callout, layer, false) as TextView
        val (message, color) = when (type) {
            JumpUpCallout.SWISH -> getString(R.string.jub_swish, points) to "#FF6B00"
            JumpUpCallout.SCORE -> getString(R.string.jub_scored, points) to "#16A34A"
            JumpUpCallout.SMASH -> getString(R.string.jub_smash) to "#F97316"
            JumpUpCallout.BLOCKED -> getString(R.string.jub_blocked) to "#DC2626"
            JumpUpCallout.RIM_OUT -> getString(R.string.jub_rim_out) to "#EF4444"
            JumpUpCallout.MISSED -> getString(R.string.jub_missed) to "#EF4444"
            JumpUpCallout.STAGE_CLEAR -> getString(R.string.jub_stage_clear) to "#16A34A"
            JumpUpCallout.ALL_CLEAR -> getString(R.string.jub_all_clear) to "#16A34A"
        }
        label.text = message
        label.backgroundTintList = ColorStateList.valueOf(hex(color))
        label.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
        layer.addView(label)
        label.x = x * density - label.measuredWidth / 2f
        label.y = y * density - label.measuredHeight / 2f
        label.animate()
            .translationYBy(-46f * density)
            .alpha(0f)
            .setDuration(900)
            .setInterpolator(DecelerateInterpolator())
            .withEndAction { layer.removeView(label) }
    }

    override fun onHaptic(type: JumpUpHaptic) {
        val modern = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
        val constant = when (type) {
            JumpUpHaptic.BOUNCE -> HapticFeedbackConstants.CLOCK_TICK
            JumpUpHaptic.LAUNCH -> HapticFeedbackConstants.KEYBOARD_TAP
            JumpUpHaptic.IMPACT -> HapticFeedbackConstants.VIRTUAL_KEY
            JumpUpHaptic.SUCCESS -> if (modern) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.LONG_PRESS
            JumpUpHaptic.WARNING -> if (modern) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS
        }
        scene.performHapticFeedback(constant)
    }

    override fun onRoundEnded() {
        val stats = engine.stats
        val stage = stats.currentStage
        val total = JumpUpBasketballStageDefinition.TOTAL_STAGES
        val cleared = engine.phase == JumpUpBasketballPhase.STAGE_CLEARED
        val allClear = cleared && stats.isFinalStage
        sweetSpot.visibility = View.INVISIBLE

        tint(R.id.jub_result_icon_circle, if (cleared) "#DCFCE7" else "#FEE2E2")
        findViewById<ImageView>(R.id.jub_result_icon).apply {
            setImageResource(if (cleared) R.drawable.jub_ic_trophy else R.drawable.jub_ic_basketball)
            imageTintList = ColorStateList.valueOf(hex(if (cleared) "#16A34A" else "#DC2626"))
        }

        val title = findViewById<TextView>(R.id.jub_result_title)
        title.setTextColor(hex(if (cleared) "#15803D" else "#B91C1C"))
        title.text = when {
            allClear -> getString(R.string.jub_title_all_clear, total)
            cleared -> getString(R.string.jub_title_stage_clear, stage.stageNumber)
            else -> getString(R.string.jub_title_game_over)
        }
        text(
            R.id.jub_result_subtitle,
            when {
                allClear -> getString(R.string.jub_subtitle_champion, stage.title)
                cleared -> getString(
                    R.string.jub_subtitle_next,
                    JumpUpBasketballStageDefinition.stage(stats.stageIndex + 1).title,
                )
                else -> getString(R.string.jub_subtitle_reached, stage.title)
            },
        )
        findViewById<View>(R.id.jub_new_best).visibility = if (stats.isNewBest) View.VISIBLE else View.GONE

        statRow(R.id.jub_row_score, R.string.jub_row_score, "${stats.score}")
        statRow(R.id.jub_row_stage, R.string.jub_row_stage, "${stage.stageNumber}/$total")
        statRow(R.id.jub_row_progress, R.string.jub_row_progress, "${stats.basketsInStage}/${stats.targetBasketsInStage}")
        statRow(
            R.id.jub_row_accuracy, R.string.jub_row_accuracy,
            "${stats.accuracyPercent}% (${stats.shotsMade}/${stats.shotsAttempted})",
        )
        statRow(R.id.jub_row_streak, R.string.jub_row_streak, "${stats.bestStreak}")
        statRow(R.id.jub_row_best, R.string.jub_row_best, "${stats.bestScore}")

        val next = cleared && !allClear
        text(R.id.jub_primary_label, getString(if (next) R.string.jub_next_stage else R.string.jub_play_again))
        findViewById<ImageView>(R.id.jub_primary_icon)
            .setImageResource(if (next) R.drawable.jub_ic_arrow else R.drawable.jub_ic_replay)
        tint(R.id.jub_primary, if (cleared) "#16A34A" else "#EA580C")

        val overlay = findViewById<View>(R.id.jub_result_overlay)
        val card = findViewById<View>(R.id.jub_result_card)
        findViewById<ScrollView>(R.id.jub_result_scroll).scrollTo(0, 0)
        overlay.alpha = 0f
        overlay.visibility = View.VISIBLE
        overlay.animate().alpha(1f).setDuration(250)
        card.scaleX = 0.94f
        card.scaleY = 0.94f
        card.animate().scaleX(1f).scaleY(1f).setDuration(250).setInterpolator(OvershootInterpolator(0.8f))
    }

    // endregion

    private fun animateProgress(progress: Float) {
        val track = findViewById<View>(R.id.jub_progress_track)
        val fill = findViewById<View>(R.id.jub_progress_fill)
        track.post {
            progressAnimator?.cancel()
            progressAnimator = ValueAnimator.ofInt(fill.layoutParams.width, (track.width * progress).roundToInt()).apply {
                duration = 180
                addUpdateListener {
                    val params = fill.layoutParams as FrameLayout.LayoutParams
                    params.width = it.animatedValue as Int
                    params.gravity = Gravity.START
                    fill.layoutParams = params
                }
                start()
            }
        }
    }

    private fun statRow(rowId: Int, labelRes: Int, value: String) {
        val row = findViewById<View>(rowId)
        row.findViewById<TextView>(R.id.jub_stat_label).setText(labelRes)
        row.findViewById<TextView>(R.id.jub_stat_value).text = value
    }

    private fun text(id: Int, value: String) {
        findViewById<TextView>(id).text = value
    }

    private fun tint(id: Int, color: String, alpha: Float = 1f) {
        findViewById<View>(id).backgroundTintList = ColorStateList.valueOf(hex(color, alpha))
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()
}

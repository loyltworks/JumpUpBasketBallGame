package com.loyltworks.jumpupbasketball.engine

import com.loyltworks.jumpupbasketball.model.JumpUpBasketballBarrierMode
import com.loyltworks.jumpupbasketball.model.JumpUpBasketballPhase
import com.loyltworks.jumpupbasketball.model.JumpUpBasketballShotOutcome
import com.loyltworks.jumpupbasketball.model.JumpUpBasketballStageDefinition
import com.loyltworks.jumpupbasketball.model.JumpUpBasketballStats
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

enum class JumpUpCallout { SWISH, SCORE, SMASH, BLOCKED, RIM_OUT, MISSED, STAGE_CLEAR, ALL_CLEAR }

enum class JumpUpHaptic { BOUNCE, LAUNCH, IMPACT, SUCCESS, WARNING }

/**
 * All game state and physics. Pure Kotlin with no Android imports.
 * Every length is in dp, which matches the point values of the iOS version 1:1.
 */
class JumpUpBasketballEngine(
    private val loadBestScore: () -> Int,
    private val saveBestScore: (Int) -> Unit,
) {
    interface Listener {
        fun onHudChanged() {}
        fun onCallout(type: JumpUpCallout, x: Float, y: Float, points: Int) {}
        fun onHaptic(type: JumpUpHaptic) {}
        fun onRoundEnded() {}
    }

    var listener: Listener? = null

    var phase = JumpUpBasketballPhase.READY
        private set
    var stats = freshStats(loadBestScore())
        private set

    var courtWidth = 0f
        private set
    var courtHeight = 0f
        private set
    private var bottomInset = 0f

    var ballX = 0f
        private set
    var ballY = 0f
        private set
    private var velocityX = 0f
    private var velocityY = 0f
    var ballScale = 1f
        private set
    var ballRotation = 0f
        private set
    private var flightGravity = 2200f
    private var flightTime = 0f
    private var nominalFlightTime = 0.72f
    var isBallInFlight = false
        private set
    var isBallBehindFrontRim = false
        private set
    private var didHitBackboard = false
    private var didHitRim = false
    private var hasScoredThisShot = false
    private var didHitBarrierThisShot = false

    private var bounceOffsetY = 0f
    private var bounceVelocityY = -540f
    var trampolineCompression = 0f
        private set
    private var isMatCompressed = false
    private var matContactElapsed = 0f

    var isDraggingToShoot = false
        private set
    private var panDx = 0f
    private var panDy = 0f
    private var panVx = 0f
    private var panVy = 0f
    private var pullX = 0f
    private var pullY = 0f

    private var hoopOffsetX = 0f
    private var hoopOffsetY = 0f
    private var hoopPhaseX = 0f
    private var hoopPhaseY = 0f
    private var hoopTiltPhase = 0f
    var hoopTiltAngle = 0f
        private set
    var netCompression = 0f
        private set
    var netSway = 0f
        private set
    var netRipplePhase = 0f
        private set
    var rimShakeOffset = 0f
        private set

    private var barrierOffsetX = 0f
    private var barrierDirection = 1f
    private var barrierVerticalPhase = 0f
    private var barrierAnchorX = 0f
    private var barrierShiftIndex = 0
    private var barrierPulseElapsed = 0f
    private var shotDistanceShiftIndex = 0
    private var shotDistanceShiftY = 0f
    var barrierHitsRemaining = 0
        private set
    private var barrierRespawnTimer = 0f

    // region Derived geometry

    val backboardWidth: Float
        get() = if (courtWidth > 0) min(max(courtWidth * 0.42f, 148f), 180f) else 160f
    val trampolineX: Float get() = courtWidth * 0.5f
    val trampolineY: Float get() = min(courtHeight - bottomInset - 36f, courtHeight * 0.87f)
    private val restBallY: Float get() = trampolineY - BALL_DIAMETER * 0.5f - 10f
    private val baseHoopX: Float get() = courtWidth * 0.5f
    private val baseHoopY: Float
        get() = max(92f, courtHeight * 0.28f + stats.currentStage.hoopDistanceOffsetY + shotDistanceShiftY)
    val hoopX: Float get() = baseHoopX + hoopOffsetX
    val hoopY: Float get() = baseHoopY + hoopOffsetY

    val barrierX: Float get() = courtWidth * 0.5f + barrierOffsetX
    val barrierY: Float
        get() = baseHoopY + 92f + sin(barrierVerticalPhase) * stats.currentStage.barrierVerticalAmplitude
    val isBarrierVisible: Boolean
        get() = stats.currentStage.hasBarrierHazard && barrierHitsRemaining > 0

    val isBarrierOpenWindow: Boolean
        get() {
            val stage = stats.currentStage
            if (stage.barrierMode != JumpUpBasketballBarrierMode.PULSING_ALTERNATING &&
                stage.barrierMode != JumpUpBasketballBarrierMode.GAUNTLET
            ) return false
            val cycle = stage.barrierGuardedSeconds + stage.barrierOpenSeconds
            return cycle > 0 && barrierPulseElapsed % cycle >= stage.barrierGuardedSeconds
        }

    private val heightRatio: Float get() = min(1f, max(0f, -bounceOffsetY) / MAX_BOUNCE_HEIGHT)
    val isInSweetSpot: Boolean
        get() = !isMatCompressed && heightRatio >= 0.44f && bounceVelocityY < 240f

    val showSweetSpotBanner: Boolean
        get() = phase == JumpUpBasketballPhase.PLAYING && !isBallInFlight && !isDraggingToShoot && isInSweetSpot

    val sweetSpotGlow: Float
        get() {
            if (phase != JumpUpBasketballPhase.PLAYING || isBallInFlight || isMatCompressed) return 0f
            val ratio = heightRatio
            return if (ratio >= 0.44f) 1f else ratio * 0.45f
        }

    val shadowScale: Float get() = max(0.32f, (1f - heightFactor * 0.52f) * depthFactor)
    val shadowAlpha: Float
        get() {
            var alpha = max(0.14f, 0.86f - heightFactor * 0.58f) * depthFactor
            if (isBallInFlight && ballY > restBallY) alpha *= max(0f, 1f - (ballY - restBallY) / 60f)
            return alpha
        }
    private val heightFactor: Float get() = max(0f, (restBallY - ballY) / max(1f, restBallY - baseHoopY))
    private val depthFactor: Float get() = if (isBallInFlight) max(0.55f, ballScale) else 1f

    // endregion

    fun setCourtSize(width: Float, height: Float, bottomInset: Float) {
        if (width == courtWidth && height == courtHeight && bottomInset == this.bottomInset) return
        courtWidth = width
        courtHeight = height
        this.bottomInset = bottomInset
        if (!isBallInFlight && phase != JumpUpBasketballPhase.STAGE_CLEARED) {
            ballX = trampolineX
            ballY = restBallY + bounceOffsetY
        }
    }

    // region Lifecycle

    fun startNewGame() {
        val savedBest = max(stats.bestScore, loadBestScore())
        stats = freshStats(savedBest)
        beginStage()
    }

    /** The primary button of the result card: "Next Stage" or "Play Again". */
    fun onPrimaryResultAction() {
        when (phase) {
            JumpUpBasketballPhase.STAGE_CLEARED -> if (stats.isFinalStage) startNewGame() else advanceToNextStage()
            JumpUpBasketballPhase.GAME_OVER -> startNewGame()
            else -> Unit
        }
    }

    private fun advanceToNextStage() {
        val next = JumpUpBasketballStageDefinition.stage(stats.stageIndex + 1)
        stats.stageIndex = next.stageIndex
        stats.basketsInStage = 0
        stats.targetBasketsInStage = next.targetBaskets
        stats.livesOrShotsRemaining = min(3, max(2, stats.livesOrShotsRemaining + 1))
        beginStage()
    }

    private fun beginStage() {
        configureStageState(stats.currentStage)
        phase = JumpUpBasketballPhase.PLAYING
        resetBallToTrampoline()
        listener?.onHudChanged()
    }

    private fun configureStageState(stage: JumpUpBasketballStageDefinition) {
        hoopOffsetX = 0f
        hoopOffsetY = 0f
        hoopPhaseX = 0f
        hoopPhaseY = 0f
        hoopTiltPhase = 0f
        hoopTiltAngle = 0f
        netCompression = 0f
        netSway = 0f
        netRipplePhase = 0f
        rimShakeOffset = 0f
        barrierOffsetX = 0f
        barrierDirection = 1f
        barrierVerticalPhase = 0f
        barrierAnchorX = 0f
        barrierShiftIndex = 0
        barrierPulseElapsed = 0f
        shotDistanceShiftIndex = 0
        shotDistanceShiftY = 0f
        barrierHitsRemaining = stage.barrierMaxHits
        barrierRespawnTimer = 0f
    }

    private fun resetBallToTrampoline() {
        val stage = stats.currentStage
        shotDistanceShiftY = if (stage.shotDistanceVariation > 0) {
            shotDistanceShiftIndex += 1
            floatArrayOf(0f, -stage.shotDistanceVariation, stage.shotDistanceVariation * 0.65f)[shotDistanceShiftIndex % 3]
        } else {
            0f
        }

        if (stage.barrierMode == JumpUpBasketballBarrierMode.SHIFT_BETWEEN_SHOTS && courtWidth > 0) {
            barrierShiftIndex += 1
            val lanes = floatArrayOf(-0.78f, 0f, 0.78f, -0.45f, 0.45f)
            barrierAnchorX = lanes[barrierShiftIndex % lanes.size] * barrierLimit(stage)
            barrierOffsetX = barrierAnchorX
        }

        isBallInFlight = false
        isBallBehindFrontRim = false
        ballScale = 1f
        ballRotation = 0f
        velocityX = 0f
        velocityY = 0f
        flightTime = 0f
        didHitBackboard = false
        didHitRim = false
        hasScoredThisShot = false
        didHitBarrierThisShot = false

        bounceOffsetY = 0f
        bounceVelocityY = -560f
        isMatCompressed = true
        matContactElapsed = 0f
        trampolineCompression = 0.6f
        cancelDrag()
        ballX = trampolineX
        ballY = restBallY
    }

    // endregion

    // region Input

    /** Translation and velocity of the finger, in dp and dp/s, measured from touch down. */
    fun drag(dx: Float, dy: Float, vx: Float, vy: Float) {
        if (!acceptsInput || isBallInFlight) return
        isDraggingToShoot = true
        panDx = dx
        panDy = dy
        panVx = vx
        panVy = vy
        pullX = (dx * 0.14f).coerceIn(-18f, 18f)
        pullY = (dy * 0.10f).coerceIn(-14f, 10f)
    }

    fun release(dx: Float, dy: Float, vx: Float, vy: Float) {
        if (!acceptsInput) {
            cancelDrag()
            return
        }
        val launch = computeLaunch(dx, dy, vx, vy)
        cancelDrag()
        if (isBallInFlight || launch == null) return
        if (phase == JumpUpBasketballPhase.READY) startNewGame()
        launchShot(launch)
    }

    fun cancelDrag() {
        isDraggingToShoot = false
        panDx = 0f
        panDy = 0f
        panVx = 0f
        panVy = 0f
        pullX = 0f
        pullY = 0f
    }

    private val acceptsInput: Boolean
        get() = phase == JumpUpBasketballPhase.READY || phase == JumpUpBasketballPhase.PLAYING

    private class Launch(
        val vx: Float,
        val vy: Float,
        val gravity: Float,
        val nominalFlightTime: Float,
    )

    private fun computeLaunch(dx: Float, dy: Float, vx: Float, vy: Float): Launch? {
        if (courtWidth <= 20 || courtHeight <= 20) return null
        val effectiveDx = dx * 0.65f + vx * 0.14f
        val effectiveDy = dy * 0.65f + vy * 0.14f
        if (-effectiveDy < 26 && -dy < 26) return null

        val power = ((-effectiveDy).coerceIn(36f, 280f) - 36f) / 244f
        val g = max(2100f, courtHeight * 3.7f)
        val deltaY = max(110f, ballY - baseHoopY)
        val boost = if (isInSweetSpot) heightRatio * 20f else 0f
        val rise = if (power <= 0.5f) {
            val t = power / 0.5f
            deltaY * 0.72f + t * (deltaY * 0.28f + 98f) + boost
        } else {
            val t = (power - 0.5f) / 0.5f
            (deltaY + 98f) + t * 112f + boost
        }

        val vy0 = -sqrt(2f * g * max(40f, rise))
        val sweetVy = -sqrt(2f * g * (deltaY + 98f))
        val nominal = max(0.58f, (-sweetVy / g) + sqrt(2f * 98f / g))
        val maxLateral = courtWidth * 0.45f
        val targetX = (effectiveDx * 1.15f).coerceIn(-maxLateral, maxLateral)
        return Launch(targetX / nominal, vy0, g, nominal)
    }

    private fun launchShot(launch: Launch) {
        stats.shotsAttempted += 1
        velocityX = launch.vx
        velocityY = launch.vy
        flightGravity = launch.gravity
        nominalFlightTime = launch.nominalFlightTime
        flightTime = 0f
        didHitBackboard = false
        didHitRim = false
        hasScoredThisShot = false
        didHitBarrierThisShot = false
        isBallBehindFrontRim = false
        isBallInFlight = true
        trampolineCompression = 0f
        listener?.onHaptic(JumpUpHaptic.LAUNCH)
    }

    /** Fills [out] with x,y pairs of the dotted aim preview. Returns false when no dots should show. */
    fun aimPreview(out: FloatArray): Boolean {
        if (!isDraggingToShoot || isBallInFlight) return false
        val launch = computeLaunch(panDx, panDy, panVx, panVy) ?: return false
        val wind = stats.currentStage.crosswindAcceleration
        for (i in 0 until out.size / 2) {
            val t = (i + 1) * 0.056f
            out[i * 2] = ballX + launch.vx * t + 0.5f * wind * t * t
            out[i * 2 + 1] = ballY + launch.vy * t + 0.5f * launch.gravity * t * t
        }
        return true
    }

    // endregion

    // region Simulation

    fun tick(deltaSeconds: Float) {
        if (phase != JumpUpBasketballPhase.PLAYING) return
        val dt = deltaSeconds.coerceIn(0.001f, 0.04f)
        updateHoopAndBarrier(dt)
        decayAnimations(dt)
        if (isBallInFlight) stepFlight(dt) else stepBounce(dt)
    }

    private fun stepBounce(dt: Float) {
        val bounceDt = dt * stats.currentStage.bounceSpeedMultiplier
        if (isMatCompressed) {
            matContactElapsed += bounceDt
            val progress = min(1f, matContactElapsed / MAT_CONTACT_SECONDS)
            trampolineCompression = sin(progress * PI.toFloat())
            bounceOffsetY = trampolineCompression * 12f
            ballRotation += bounceDt * 0.4f
            if (progress >= 1f) {
                isMatCompressed = false
                trampolineCompression = 0f
                bounceOffsetY = 0f
                bounceVelocityY = -sqrt(2f * BOUNCE_GRAVITY * MAX_BOUNCE_HEIGHT)
                listener?.onHaptic(JumpUpHaptic.BOUNCE)
            }
        } else {
            bounceVelocityY += BOUNCE_GRAVITY * bounceDt
            bounceOffsetY += bounceVelocityY * bounceDt
            ballRotation += bounceDt * 1.4f
            if (bounceOffsetY >= 0) {
                bounceOffsetY = 0f
                isMatCompressed = true
                matContactElapsed = 0f
                trampolineCompression = 0f
            }
        }
        ballX = trampolineX + pullX
        ballY = restBallY + bounceOffsetY + pullY
    }

    private fun barrierLimit(stage: JumpUpBasketballStageDefinition) =
        max(40f, (courtWidth - stage.barrierWidth) * 0.34f)

    private fun updateHoopAndBarrier(dt: Float) {
        val stage = stats.currentStage
        if (courtWidth <= 0) return

        val safeMaxX = min(stage.horizontalHoopAmplitude, max(24f, (courtWidth - backboardWidth - 28f) * 0.5f))
        hoopPhaseX += stage.horizontalHoopSpeed * dt
        hoopPhaseY += stage.verticalHoopSpeed * dt
        hoopTiltPhase += stage.hoopTiltSpeed * dt
        hoopOffsetX = sin(hoopPhaseX) * safeMaxX
        hoopOffsetY = sin(hoopPhaseY) * stage.verticalHoopAmplitude
        hoopTiltAngle = sin(hoopTiltPhase) * (stage.hoopTiltDegrees * PI.toFloat() / 180f)

        if (!stage.hasBarrierHazard) return
        barrierVerticalPhase += stage.barrierVerticalSpeed * dt
        if (stage.barrierMode == JumpUpBasketballBarrierMode.PULSING_ALTERNATING ||
            stage.barrierMode == JumpUpBasketballBarrierMode.GAUNTLET
        ) barrierPulseElapsed += dt

        if (barrierHitsRemaining <= 0) {
            barrierRespawnTimer -= dt
            if (barrierRespawnTimer <= 0) barrierHitsRemaining = stage.barrierMaxHits
            return
        }
        val limit = barrierLimit(stage)
        if (stage.barrierMode == JumpUpBasketballBarrierMode.SHIFT_BETWEEN_SHOTS) {
            barrierOffsetX = (barrierAnchorX + sin(hoopPhaseX * 1.4f) * 14f).coerceIn(-limit, limit)
        } else {
            barrierOffsetX += barrierDirection * stage.barrierSpeed * dt
            if (barrierOffsetX >= limit) {
                barrierOffsetX = limit
                barrierDirection = -1f
            } else if (barrierOffsetX <= -limit) {
                barrierOffsetX = -limit
                barrierDirection = 1f
            }
        }
    }

    private fun decayAnimations(dt: Float) {
        if (netCompression > 0.001f) {
            netCompression = max(0f, netCompression - dt * 2.4f)
            netRipplePhase += dt * 22f
        } else {
            netCompression = 0f
        }
        netSway = if (abs(netSway) > 0.001f) netSway * max(0f, 1f - dt * 4.5f) else 0f
        rimShakeOffset = if (abs(rimShakeOffset) > 0.05f) rimShakeOffset * max(0f, 1f - dt * 10f) else 0f
    }

    private fun stepFlight(dt: Float) {
        val previousY = ballY
        flightTime += dt
        val stage = stats.currentStage

        velocityX += stage.crosswindAcceleration * dt
        velocityY += flightGravity * dt
        ballX += velocityX * dt
        ballY += velocityY * dt
        ballRotation += (velocityX * 0.008f + if (velocityY < 0) -4.8f else 2.8f) * dt

        val depthRatio = min(1f, flightTime / max(0.45f, nominalFlightTime))
        ballScale = max(0.70f, 1f - depthRatio * 0.28f)

        val rimX = hoopX
        val rimY = hoopY + 24f

        // Barrier
        if (isBarrierVisible && !isBarrierOpenWindow && !didHitBarrierThisShot && !hasScoredThisShot) {
            val bx = barrierX
            val by = barrierY
            if (abs(ballX - bx) <= stage.barrierWidth * 0.5f + BALL_DIAMETER * 0.34f && abs(ballY - by) <= 18f) {
                didHitBarrierThisShot = true
                if (stats.isOnFire) {
                    barrierHitsRemaining = 0
                    barrierRespawnTimer = stage.barrierRespawnSeconds
                    listener?.onHaptic(JumpUpHaptic.SUCCESS)
                    listener?.onCallout(JumpUpCallout.SMASH, bx, by, 0)
                } else {
                    barrierHitsRemaining -= 1
                    if (barrierHitsRemaining <= 0) barrierRespawnTimer = stage.barrierRespawnSeconds
                    velocityY = max(140f, abs(velocityY) * 0.45f)
                    velocityX = (if (ballX >= bx) 1f else -1f) * 145f
                    listener?.onHaptic(JumpUpHaptic.IMPACT)
                    loseBall(JumpUpCallout.BLOCKED, bx, by)
                    return
                }
            }
        }

        // Backboard bank
        if (!didHitBackboard && !hasScoredThisShot && depthRatio >= 0.52f) {
            if (abs(ballX - rimX) <= backboardWidth * 0.42f &&
                ballY >= rimY - 102f && ballY <= rimY - 16f && velocityY > -240f
            ) {
                didHitBackboard = true
                velocityY = max(65f, abs(velocityY) * 0.40f)
                velocityX = (rimX - ballX) * 1.9f
                listener?.onHaptic(JumpUpHaptic.IMPACT)
            }
        }

        // Rim plane crossing while descending
        if (!hasScoredThisShot && velocityY > 0 && previousY < rimY && ballY >= rimY) {
            val distance = abs(ballX - rimX)
            if (distance <= 18f && !didHitBackboard && !didHitRim) {
                hasScoredThisShot = true
                isBallBehindFrontRim = true
                velocityX *= 0.20f
                velocityY = min(max(velocityY * 0.72f, 220f), 420f)
                registerMake(JumpUpBasketballShotOutcome.SWISH, rimX, rimY)
            } else if (distance <= 29f) {
                hasScoredThisShot = true
                isBallBehindFrontRim = true
                velocityX = (rimX - ballX) * 3f
                velocityY = min(max(velocityY * 0.68f, 200f), 380f)
                registerMake(JumpUpBasketballShotOutcome.SCORED, rimX, rimY)
            } else if (distance <= 45f && !didHitRim) {
                didHitRim = true
                ballY = rimY - 4f
                val direction = if (ballX >= rimX) 1f else -1f
                velocityY = -max(145f, abs(velocityY) * 0.44f)
                velocityX = direction * max(110f, distance * 3.1f)
                rimShakeOffset = direction * 4.5f
                listener?.onHaptic(JumpUpHaptic.IMPACT)
            }
        }

        if (hasScoredThisShot || (velocityY > 0 && ballY >= rimY - 4f && abs(ballX - rimX) <= 29f)) {
            isBallBehindFrontRim = true
        }

        if (hasScoredThisShot && ballY > rimY + 98f) {
            if (stats.stageCleared) handleStageCleared() else resetBallToTrampoline()
            return
        }

        if (ballY > courtHeight + 50f || ballX < -70f || ballX > courtWidth + 70f) {
            if (!hasScoredThisShot && !didHitBarrierThisShot) {
                loseBall(if (didHitRim) JumpUpCallout.RIM_OUT else JumpUpCallout.MISSED, rimX, max(70f, rimY - 2f))
            }
            if (phase == JumpUpBasketballPhase.PLAYING) resetBallToTrampoline()
        }
    }

    // endregion

    // region Scoring

    private fun registerMake(outcome: JumpUpBasketballShotOutcome, rimX: Float, rimY: Float) {
        val swish = outcome == JumpUpBasketballShotOutcome.SWISH
        val base = if (swish) 3 + stats.currentStage.swishBonusPoints else 2
        val awarded = base + if (stats.isOnFire) 1 else 0

        stats.score += awarded
        stats.basketsInStage += 1
        stats.shotsMade += 1
        stats.streak += 1
        stats.bestStreak = max(stats.bestStreak, stats.streak)
        if (stats.score > stats.bestScore) {
            stats.bestScore = stats.score
            stats.isNewBest = true
            saveBestScore(stats.score)
        }

        netCompression = if (swish) 1f else 0.72f
        netSway = (velocityX * 0.04f).coerceIn(-10f, 10f)
        netRipplePhase = 0f

        listener?.onHaptic(if (swish) JumpUpHaptic.SUCCESS else JumpUpHaptic.IMPACT)
        listener?.onCallout(if (swish) JumpUpCallout.SWISH else JumpUpCallout.SCORE, rimX, max(56f, rimY - 44f), awarded)
        listener?.onHudChanged()
    }

    private fun loseBall(callout: JumpUpCallout, x: Float, y: Float) {
        stats.streak = 0
        stats.livesOrShotsRemaining = max(0, stats.livesOrShotsRemaining - 1)
        listener?.onCallout(callout, x, y, 0)
        listener?.onHudChanged()
        if (stats.livesOrShotsRemaining <= 0) {
            cancelDrag()
            phase = JumpUpBasketballPhase.GAME_OVER
            listener?.onHaptic(JumpUpHaptic.WARNING)
            listener?.onRoundEnded()
        }
    }

    private fun handleStageCleared() {
        cancelDrag()
        phase = JumpUpBasketballPhase.STAGE_CLEARED
        listener?.onHaptic(JumpUpHaptic.SUCCESS)
        val callout = if (stats.isFinalStage) JumpUpCallout.ALL_CLEAR else JumpUpCallout.STAGE_CLEAR
        listener?.onCallout(callout, courtWidth * 0.5f, hoopY, 0)
        listener?.onRoundEnded()
    }

    // endregion

    private fun freshStats(best: Int): JumpUpBasketballStats {
        val first = JumpUpBasketballStageDefinition.stage(0)
        return JumpUpBasketballStats(
            bestScore = best,
            targetBasketsInStage = first.targetBaskets,
            livesOrShotsRemaining = first.startingLives,
        )
    }

    companion object {
        const val BALL_DIAMETER = 60f
        const val BACKBOARD_HEIGHT = 106f
        const val RIM_WIDTH = 78f
        private const val BOUNCE_GRAVITY = 1520f
        private const val MAX_BOUNCE_HEIGHT = 104f
        private const val MAT_CONTACT_SECONDS = 0.16f
    }
}

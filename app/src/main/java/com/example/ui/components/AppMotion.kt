package com.example.ui.components

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.invalidatePlacement
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.example.ui.theme.AppTheme
import com.example.ui.theme.ContrastMode
import com.example.ui.theme.LocalAppTokens
import com.example.ui.theme.ResolvedMotionLevel
import com.example.ui.theme.SunContrastHysteresis
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

enum class AppHapticType {
    LIGHT_IMPACT,
    SELECTION,
    SUCCESS,
    WARNING,
    ERROR
}

class AppHaptics(
    private val view: View,
    private val context: Context,
    private val enabled: Boolean
) {
    private var lastSystemCheckMs: Long = 0L
    private var cachedSystemHapticEnabled: Boolean = true

    private fun isSystemHapticEnabled(): Boolean {
        val now = SystemClock.elapsedRealtime()
        if (lastSystemCheckMs == 0L || now - lastSystemCheckMs >= SYSTEM_HAPTIC_CACHE_MS) {
            cachedSystemHapticEnabled = android.provider.Settings.System.getInt(
                context.contentResolver,
                android.provider.Settings.System.HAPTIC_FEEDBACK_ENABLED,
                1
            ) != 0
            lastSystemCheckMs = now
        }
        return cachedSystemHapticEnabled
    }

    fun perform(type: AppHapticType) {
        if (!enabled) return
        if (!isSystemHapticEnabled()) return
        when (type) {
            AppHapticType.LIGHT_IMPACT -> view.performHapticFeedback(
                HapticFeedbackConstants.VIRTUAL_KEY
            )
            AppHapticType.SELECTION -> view.performHapticFeedback(
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                    HapticFeedbackConstants.TEXT_HANDLE_MOVE
                } else {
                    HapticFeedbackConstants.CLOCK_TICK
                }
            )
            AppHapticType.SUCCESS -> vibratePattern(SUCCESS_TIMINGS, SUCCESS_AMPLITUDES)
            AppHapticType.WARNING -> vibratePattern(WARNING_TIMINGS, WARNING_AMPLITUDES)
            AppHapticType.ERROR -> vibratePattern(ERROR_TIMINGS, ERROR_AMPLITUDES)
        }
    }

    private fun vibratePattern(timings: LongArray, amplitudes: IntArray) {
        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            } ?: return
            if (!vibrator.hasVibrator()) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createWaveform(timings, amplitudes, -1))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(timings, -1)
            }
        }
    }

    private companion object {
        const val SYSTEM_HAPTIC_CACHE_MS = 2_000L
        val SUCCESS_TIMINGS = longArrayOf(0, 18, 45, 28)
        val SUCCESS_AMPLITUDES = intArrayOf(0, 140, 0, 210)
        val WARNING_TIMINGS = longArrayOf(0, 35, 50, 35)
        val WARNING_AMPLITUDES = intArrayOf(0, 180, 0, 180)
        val ERROR_TIMINGS = longArrayOf(0, 45, 40, 45, 40, 55)
        val ERROR_AMPLITUDES = intArrayOf(0, 220, 0, 220, 0, 255)
    }
}

@Composable
fun rememberAppHaptics(): AppHaptics {
    val view = LocalView.current
    val context = LocalContext.current
    val enabled = AppTheme.tokens.hapticsEnabled
    return remember(view, context, enabled) { AppHaptics(view, context, enabled) }
}

/**
 * Scales down on press with the snappy spring (0.96 for buttons/tiles, 0.98 for list rows).
 * Implemented with Modifier.Node for zero recomposition and zero allocation overhead per press.
 * Disabled automatically when motion level is MATI or HEMAT.
 */
fun Modifier.appPressScale(
    interactionSource: MutableInteractionSource,
    pressedScale: Float = 0.96f
): Modifier = this.then(PressScaleElement(interactionSource, pressedScale))

private data class PressScaleElement(
    val interactionSource: MutableInteractionSource,
    val pressedScale: Float
) : ModifierNodeElement<PressScaleNode>() {
    override fun create(): PressScaleNode = PressScaleNode(interactionSource, pressedScale)

    override fun update(node: PressScaleNode) {
        node.updateParams(interactionSource, pressedScale)
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "appPressScale"
        properties["pressedScale"] = pressedScale
    }
}

private class PressScaleNode(
    private var interactionSource: MutableInteractionSource,
    private var pressedScale: Float
) : Modifier.Node(), LayoutModifierNode, CompositionLocalConsumerModifierNode {

    private val scaleAnim = Animatable(1f)
    private var collectJob: Job? = null
    private var animJob: Job? = null
    private var pressCount: Int = 0

    override fun onAttach() {
        startCollecting()
    }

    override fun onDetach() {
        collectJob?.cancel()
        collectJob = null
        animJob?.cancel()
        animJob = null
        pressCount = 0
    }

    fun updateParams(newSource: MutableInteractionSource, newPressedScale: Float) {
        pressedScale = newPressedScale
        if (interactionSource !== newSource) {
            interactionSource = newSource
            pressCount = 0
            if (isAttached) {
                startCollecting()
                animateToTarget(isPressed = false)
            }
        }
    }

    private fun startCollecting() {
        collectJob?.cancel()
        collectJob = coroutineScope.launch {
            interactionSource.interactions.collect { interaction ->
                val wasPressed = pressCount > 0
                when (interaction) {
                    is PressInteraction.Press -> pressCount++
                    is PressInteraction.Release,
                    is PressInteraction.Cancel -> pressCount = (pressCount - 1).coerceAtLeast(0)
                }
                val isPressed = pressCount > 0
                if (isPressed != wasPressed) {
                    animateToTarget(isPressed)
                }
            }
        }
    }

    private fun animateToTarget(isPressed: Boolean) {
        val motion = currentValueOf(LocalAppTokens).motion
        val target = if (isPressed && motion.level == ResolvedMotionLevel.PENUH) pressedScale else 1f
        animJob?.cancel()
        if (scaleAnim.value == target && !scaleAnim.isRunning) return
        if (motion.level != ResolvedMotionLevel.PENUH) {
            animJob = coroutineScope.launch {
                scaleAnim.snapTo(1f)
                invalidatePlacement()
            }
            return
        }
        animJob = coroutineScope.launch {
            scaleAnim.animateTo(targetValue = target, animationSpec = motion.snappySpring) {
                invalidatePlacement()
            }
        }
    }

    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val placeable = measurable.measure(constraints)
        return layout(placeable.width, placeable.height) {
            val s = scaleAnim.value
            if (s == 1f) {
                placeable.place(0, 0)
            } else {
                placeable.placeWithLayer(0, 0) {
                    scaleX = s
                    scaleY = s
                }
            }
        }
    }
}

/**
 * Listens to Sensor.TYPE_LIGHT when ContrastMode == OTOMATIS and returns whether high contrast should be active.
 */
@Composable
fun rememberResolvedHighContrast(contrastMode: ContrastMode): Boolean {
    val context = LocalContext.current
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    var autoActive by remember { mutableStateOf(false) }
    val hysteresis = remember { SunContrastHysteresis() }

    DisposableEffect(contrastMode, context, lifecycleOwner) {
        if (contrastMode != ContrastMode.OTOMATIS) {
            hysteresis.reset(false)
            autoActive = false
            return@DisposableEffect onDispose {}
        }
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val lightSensor = sm?.getDefaultSensor(Sensor.TYPE_LIGHT)
        if (sm == null || lightSensor == null) {
            return@DisposableEffect onDispose {}
        }
        var registered = false
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent?) {
                val lux = event?.values?.firstOrNull() ?: return
                val next = hysteresis.onLuxSample(lux, SystemClock.elapsedRealtime())
                if (next != autoActive) autoActive = next
            }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        fun registerIfNeeded() {
            if (!registered) {
                registered = sm.registerListener(listener, lightSensor, SensorManager.SENSOR_DELAY_NORMAL)
            }
        }
        fun unregisterIfNeeded() {
            if (registered) {
                sm.unregisterListener(listener)
                registered = false
            }
        }
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            when (event) {
                androidx.lifecycle.Lifecycle.Event.ON_RESUME -> registerIfNeeded()
                androidx.lifecycle.Lifecycle.Event.ON_PAUSE -> unregisterIfNeeded()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) {
            registerIfNeeded()
        }
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            unregisterIfNeeded()
        }
    }

    return when (contrastMode) {
        ContrastMode.HIDUP -> true
        ContrastMode.MATI -> false
        ContrastMode.OTOMATIS -> autoActive
    }
}

/**
 * Pure frame-jank evaluator (unit-testable): returns true if > 10% of frames exceeded 32 ms.
 */
object JankDetector {
    const val SLOW_FRAME_NANOS = 32_000_000L
    const val WINDOW_NANOS = 3_000_000_000L
    const val SLOW_RATIO_THRESHOLD = 0.10

    fun isJanky(slowFrames: Int, totalFrames: Int): Boolean {
        if (totalFrames < 15) return false
        return slowFrames.toDouble() / totalFrames.toDouble() > SLOW_RATIO_THRESHOLD
    }
}

/**
 * Optional safety net: in PENUH motion mode, triggers [onJankDetected] at most once per session
 * if >10% of frames take >32 ms over a 3 s window. Zero allocation per frame.
 */
@Composable
fun AppJankMonitor(
    enabled: Boolean,
    onJankDetected: () -> Unit
) {
    val currentOnJankDetected by rememberUpdatedState(onJankDetected)
    LaunchedEffect(enabled) {
        if (!enabled) return@LaunchedEffect
        var lastFrameNanos = 0L
        var windowStartNanos = 0L
        var totalFrames = 0
        var slowFrames = 0
        var triggered = false
        val frameCallback: (Long) -> Long = { it }
        while (!triggered) {
            val frameNanos = withFrameNanos(frameCallback)
            if (lastFrameNanos != 0L) {
                val delta = frameNanos - lastFrameNanos
                if (windowStartNanos == 0L) windowStartNanos = frameNanos
                totalFrames++
                if (delta > JankDetector.SLOW_FRAME_NANOS) slowFrames++
                if (frameNanos - windowStartNanos >= JankDetector.WINDOW_NANOS) {
                    if (JankDetector.isJanky(slowFrames, totalFrames)) {
                        triggered = true
                        currentOnJankDetected()
                    }
                    windowStartNanos = frameNanos
                    totalFrames = 0
                    slowFrames = 0
                }
            }
            lastFrameNanos = frameNanos
        }
    }
}

/**
 * Animated checkmark stroke drawn over 400 ms on payment success.
 * Caches Path, PathMeasure, dst Path, and Stroke via drawWithCache for zero per-frame allocations.
 */
@Composable
fun AppSuccessCheckmark(
    color: Color,
    modifier: Modifier = Modifier,
    strokeWidthDp: Float = 5f
) {
    val motion = AppTheme.motion
    val progress = remember { Animatable(if (motion.isOff) 1f else 0f) }
    val haptics = rememberAppHaptics()

    LaunchedEffect(Unit) {
        haptics.perform(AppHapticType.SUCCESS)
        if (motion.isOff) {
            progress.snapTo(1f)
        } else {
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = if (motion.isReduced) 180 else 400)
            )
        }
    }

    Spacer(
        modifier = modifier.drawWithCache {
            val w = size.width
            val h = size.height
            val fullPath = Path().apply {
                moveTo(w * 0.18f, h * 0.52f)
                lineTo(w * 0.41f, h * 0.74f)
                lineTo(w * 0.82f, h * 0.28f)
            }
            val measure = PathMeasure().apply { setPath(fullPath, false) }
            val totalLength = measure.length
            val dst = Path()
            val stroke = Stroke(
                width = strokeWidthDp.dp.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
            onDrawBehind {
                dst.rewind()
                measure.getSegment(0f, totalLength * progress.value, dst, true)
                drawPath(path = dst, color = color, style = stroke)
            }
        }
    )
}

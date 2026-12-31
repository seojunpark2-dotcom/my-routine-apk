package com.example.myroutine

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.positionInRoot
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

// The row moves immediately. Keep the paper at the original control, in root coordinates.
internal class CompletionFeedback {
    val active = mutableStateListOf<Burst>()

    fun record(key: String, origin: Offset, tint: Color, completed: Boolean) {
        active.removeAll { it.key == key }
        if (completed && origin != Offset.Unspecified) active.add(Burst(key, origin, tint))
    }
}

internal class Burst(val key: String, val origin: Offset, val tint: Color)

internal class PaperPiece(
    val dx: Float, val dy: Float, val size: Float, val angle: Float, val spin: Float, val round: Boolean,
) {
    private fun travel(t: Float): Float {
        val drag = (1f - t) * (1f - t)
        return 1f - drag * drag
    }

    fun x(t: Float) = dx * travel(t)
    fun y(t: Float) = dy * travel(t) + 118f * t * t
}

private fun confetti() = List(26) { i ->
    val direction = ((i + Random.nextFloat()) * 2 * PI / 26).toFloat()
    val speed = 72f + Random.nextFloat() * 82f
    PaperPiece(cos(direction) * speed, sin(direction) * speed * .82f - 9f,
        7.5f + Random.nextFloat() * 3f, Random.nextFloat() * 180f,
        (if (i % 2 == 0) -1 else 1) * (170f + Random.nextFloat() * 245f), Random.nextBoolean())
}

@Composable
internal fun CompletionOverlay(feedback: CompletionFeedback) {
    feedback.active.forEach { burst ->
        key(burst) {
            val pieces = remember { confetti() }
            val colors = remember {
                listOf(burst.tint, lerp(burst.tint, Color.White, .4f),
                    lerp(burst.tint, Color.White, .72f), lerp(burst.tint, Color.Black, .12f))
            }
            val progress = remember { Animatable(0f) }
            var top by remember { mutableStateOf(Offset.Unspecified) }
            LaunchedEffect(burst) {
                progress.animateTo(1f, tween(660, easing = LinearEasing))
                feedback.active.remove(burst)
            }
            Canvas(Modifier.fillMaxSize().onGloballyPositioned { top = it.positionInRoot() }) {
                if (top == Offset.Unspecified) return@Canvas
                val t = progress.value
                val start = burst.origin - top
                pieces.forEachIndexed { i, p ->
                    val at = start + Offset(p.x(t), p.y(t)) * density
                    val rotation = p.angle + t * p.spin
                    val flip = abs(cos(rotation * .028f)).coerceAtLeast(.05f)
                    val length = p.size * density
                    val bounds = Size(length, length * flip * .88f)
                    val corner = at - Offset(bounds.width, bounds.height) / 2f
                    val c = colors[i % colors.size].copy(alpha = 1f - t)
                    rotate(rotation, at) {
                        if (p.round) drawOval(c, corner, bounds) else drawRect(c, corner, bounds)
                    }
                }
            }
        }
    }
}

// Key each row by routine id. Track local placement, never viewport scrolling.
@Composable
internal fun Modifier.slideOnReorder(): Modifier {
    val offset = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val previous = remember { floatArrayOf(Float.NaN) }
    return onPlaced { coordinates ->
        val y = coordinates.positionInParent().y
        val delta = previous[0] - y
        previous[0] = y
        if (delta.isFinite() && delta != 0f) {
            scope.launch(start = CoroutineStart.UNDISPATCHED) {
                offset.snapTo(offset.value + delta)
                offset.animateTo(0f, tween(205, easing = FastOutSlowInEasing))
            }
        }
    }.graphicsLayer { translationY = offset.value }
}

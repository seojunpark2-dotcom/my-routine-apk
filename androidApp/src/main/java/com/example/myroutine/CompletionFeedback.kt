package com.example.myroutine

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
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

// Keep the paper at the original control while the row slides to its new slot.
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

internal const val completionBurstMillis = 660

internal fun paperColors(tint: Color) = listOf(
    tint, lerp(tint, Color.White, .4f), lerp(tint, Color.White, .72f), lerp(tint, Color.Black, .12f)
)

internal fun confetti() = List(26) { i ->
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
            val colors = remember { paperColors(burst.tint) }
            val progress = remember { Animatable(0f) }
            var top by remember { mutableStateOf(Offset.Unspecified) }
            LaunchedEffect(burst) {
                progress.animateTo(1f, tween(completionBurstMillis, easing = LinearEasing))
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

// Local coordinates exclude viewport scrolling. Preserve in-flight translation on rapid undo.
@Composable
internal fun Modifier.slideOnReorder(slides: MutableIntState): Modifier {
    val offset = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    val scope = rememberCoroutineScope()
    val previous = remember { arrayOf(Offset.Unspecified) }
    return onPlaced { coordinates ->
        val next = coordinates.positionInParent()
        val last = previous[0]
        previous[0] = next
        if (last != Offset.Unspecified && last != next) {
            val start = slideStart(last, next, offset.value)
            scope.launch(start = CoroutineStart.UNDISPATCHED) {
                slides.intValue++
                try {
                    offset.snapTo(start)
                    offset.animateTo(Offset.Zero, tween(completionSlideMillis, easing = completionEasing))
                } finally {
                    slides.intValue--
                }
            }
        }
    }.graphicsLayer {
        translationX = offset.value.x
        translationY = offset.value.y
    }
}

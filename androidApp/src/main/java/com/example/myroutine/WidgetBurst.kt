package com.example.myroutine

import android.content.Context
import android.os.Build
import android.util.TypedValue.COMPLEX_UNIT_DIP
import android.widget.RemoteViews
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import kotlin.math.roundToInt

internal class WidgetBurst(val origin: Int, val colors: List<Color>, val pieces: List<PaperPiece>)

internal fun skipWidgetReplay(request: WidgetCheck, active: WidgetCheck?, until: Long, now: Long) =
    request == active && now < until

internal fun widgetBurst(before: List<WidgetRow>, after: List<WidgetRow>, key: String): WidgetBurst? {
    val origin = before.indexOfFirst { it.key == key && !it.checked }
    if (origin == -1 || after.none { it.key == key && it.checked }) return null
    val tint = Color(routineColors[before[origin].color ?: 0])
    return WidgetBurst(origin, paperColors(tint), confetti())
}

// A ListView clips at each row. Draw the same trajectory in every cell it crosses.
internal fun WidgetBurst.layers(context: Context, slot: Int): List<RemoteViews> = buildList {
    val center = 18f + (origin - slot) * CELL_DP
    val density = context.resources.displayMetrics.density
    fun px(dp: Float) = (dp * density).roundToInt()
    pieces.forEachIndexed { i, piece ->
        if (center + minOf(0f, piece.dy) > CELL_DP + 7f ||
            center + maxOf(0f, piece.y(1f)) < -7f) return@forEachIndexed
        val paper = RemoteViews(context.packageName, R.layout.widget_paper)
        // The XML translates by child size minus parent size, then adds gravity.
        val top = center - 4.5f
        if (Build.VERSION.SDK_INT >= 31) {
            paper.setViewLayoutMargin(R.id.paper_piece, RemoteViews.MARGIN_TOP, top, COMPLEX_UNIT_DIP)
            paper.setViewLayoutMargin(R.id.paper_piece, RemoteViews.MARGIN_START, 22.5f, COMPLEX_UNIT_DIP)
            paper.setViewLayoutWidth(R.id.paper_piece, 180f + piece.dx, COMPLEX_UNIT_DIP)
            paper.setViewLayoutHeight(R.id.paper_piece, 150f + piece.dy, COMPLEX_UNIT_DIP)
        } else {
            // FrameLayout clamps negative padding. Cancel the three fixed margins with positive padding.
            paper.setViewPadding(R.id.paper_flipper, px(22.5f), px(300f + top),
                px(200f - 22.5f - piece.dx), px(300f - top - piece.dy))
        }
        if (Build.VERSION.SDK_INT >= 35) {
            paper.setFloat(R.id.paper_piece, "setRotation", piece.angle)
            paper.setFloat(R.id.paper_piece, "setScaleX", piece.size / 9f)
            paper.setFloat(R.id.paper_piece, "setScaleY", piece.size / 9f)
        }
        paper.setImageViewResource(R.id.paper_piece, if (piece.round) R.drawable.paper_round else R.drawable.paper_square)
        paper.setInt(R.id.paper_piece, "setColorFilter", colors[i % colors.size].toArgb())
        paper.setDisplayedChild(R.id.paper_flipper, 0)
        add(paper)
    }
}

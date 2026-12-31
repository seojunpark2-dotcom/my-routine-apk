package com.example.myroutine

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

// The order in the picker is independent of the color numbers stored in routines.
private class Palette(val name: String, vararg val shades: Pair<Int, String>)

private val palettes = listOf(
    Palette("기본 색상", 5 to "보라", 2 to "청록", 3 to "노랑", 4 to "분홍", 1 to "하늘"),
    Palette("불꽃놀이", 22 to "장미", 23 to "주황", 24 to "초록", 25 to "금색", 26 to "파랑"),
    Palette("색동 저고리", 27 to "연보라", 28 to "다홍", 29 to "남색", 30 to "옥색", 31 to "살구"),
    Palette("봄빛", 17 to "복숭아", 19 to "모래", 0 to "주홍", 21 to "진달래", 15 to "연두"),
    Palette("새벽 하늘", 7 to "연파랑", 11 to "맑은 하늘", 16 to "수국", 18 to "안개"),
    Palette("정원", 6 to "민트", 9 to "새싹", 13 to "물빛", 20 to "세이지"),
    Palette("파스텔", 10 to "라벤더", 14 to "라일락", 8 to "벚꽃", 12 to "바닐라"),
)

private val highlight @Composable get() = if (card.luminance() < .5f) Color.White else ink
private val rim @Composable get() = if (card.luminance() < .5f) Color(0xFF2D3034) else line

private val gloss = Brush.linearGradient(
    .25f to Color.White.copy(.76f), .25f to Color.White.copy(.44f),
    .42f to Color.White.copy(.44f), .42f to Color.White.copy(.20f),
    .58f to Color.White.copy(.20f), .58f to Color.Transparent,
    .75f to Color.Transparent, .75f to Color.Black.copy(.09f),
)

@Composable
private fun Swatch(index: Int, modifier: Modifier, selected: Boolean = false) {
    Box(modifier.background(if (selected) card else rim, CircleShape)
        .then(if (selected) Modifier.border(3.dp, highlight, CircleShape) else Modifier)
        .padding(if (selected) 6.dp else 4.dp)
        .background(Color(routineColors[index]), CircleShape).background(gloss, CircleShape))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EditorColors(index: Int, select: (Int) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val current = index.coerceIn(routineColors.indices)
    Swatch(current, Modifier.size(42.dp).clip(CircleShape)
        .semantics { contentDescription = "루틴 색상 변경" }
        .clickable(role = Role.Button) { focus.clearFocus(); open = true })
    if (!open) return

    var pending by rememberSaveable(current) { mutableIntStateOf(current) }
    val theme = palettes.indexOfFirst { palette -> palette.shades.any { it.first == pending } }
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val dot = if (card.luminance() < .5f) Color(0xFF3D4148) else line
    ModalBottomSheet(
        onDismissRequest = { open = false }, sheetState = sheet,
        containerColor = card, scrimColor = Color.Black.copy(.2f),
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        dragHandle = { Box(Modifier.padding(top = 9.dp, bottom = 12.dp).size(64.dp, 4.dp).background(dot, CircleShape)) },
    ) {
        Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState())) {
            ColorHeading("색상 테마 선택", Modifier.padding(start = 20.dp))
            PaletteStrip(theme) { palette ->
                pending = palette.shades.firstOrNull { it.first == current }?.first ?: palette.shades.first().first
            }
            Row(Modifier.align(Alignment.CenterHorizontally).padding(top = 19.dp, bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                palettes.indices.forEach { i ->
                    Box(Modifier.size(8.dp).background(if (i == theme) highlight else dot, CircleShape))
                }
            }
            ColorHeading("루틴 색상 선택", Modifier.padding(start = 24.dp))
            BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
                val size = (maxWidth / 5 - 4.dp).coerceIn(48.dp, 56.dp)
                val gap = ((maxWidth - size * 5) / 4).coerceIn(4.dp, 16.dp)
                Row(Modifier.horizontalScroll(rememberScrollState()).selectableGroup(),
                    horizontalArrangement = Arrangement.spacedBy(gap)) {
                    palettes[theme].shades.forEach { (id, name) ->
                        Swatch(id, Modifier.size(size).clip(CircleShape)
                            .semantics { contentDescription = name }
                            .selectable(pending == id, role = Role.RadioButton) { pending = id },
                            selected = pending == id)
                    }
                }
            }
            Spacer(Modifier.height(48.dp))
        }
        Button(onClick = {
            val choice = pending
            scope.launch {
                sheet.hide()
                if (!sheet.isVisible) {
                    open = false
                    select(choice)
                }
            }
        }, modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 24.dp).heightIn(min = 52.dp),
            colors = ButtonDefaults.buttonColors(containerColor = highlight, contentColor = card)) {
            Text("확인", fontSize = 17.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun ColorHeading(text: String, modifier: Modifier) {
    Text(text, modifier.padding(bottom = 14.dp), color = ink, fontSize = 15.sp,
        lineHeight = 22.sp, letterSpacing = 0.sp, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun PaletteStrip(theme: Int, choose: (Palette) -> Unit) {
    val state = rememberLazyListState(initialFirstVisibleItemIndex = theme)
    val shape = RoundedCornerShape(13.dp)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val gap = ((maxWidth - 48.dp - 64.dp * 4) / 3).coerceIn(12.dp, 36.dp)
        LazyRow(Modifier.fillMaxWidth().selectableGroup(), state = state,
            horizontalArrangement = Arrangement.spacedBy(gap), contentPadding = PaddingValues(horizontal = 24.dp)) {
            items(palettes.size) { i ->
                val palette = palettes[i]
                val selected = theme == i
                Column(Modifier.width(64.dp).clip(shape).selectable(selected, role = Role.RadioButton) {
                    if (!selected) choose(palette)
                }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Column(Modifier.fillMaxWidth().height(128.dp).background(if (selected) card else rim, shape)
                        .then(if (selected) Modifier.border(3.dp, highlight, shape) else Modifier)
                        .padding(if (selected) 6.dp else 4.dp).clip(RoundedCornerShape(9.dp))) {
                        palette.shades.forEach { (id, _) ->
                            Box(Modifier.fillMaxWidth().weight(1f).background(Color(routineColors[id])))
                        }
                    }
                    Text(palette.name, Modifier.padding(top = 6.dp), color = ink.copy(.8f), textAlign = TextAlign.Center,
                        fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

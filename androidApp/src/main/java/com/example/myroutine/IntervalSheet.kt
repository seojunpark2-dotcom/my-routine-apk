package com.example.myroutine

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val intervalUnits = mapOf("daily" to "일", "weekly" to "주", "monthly" to "개월", "yearly" to "년")
private enum class Pattern { Regular, Spaced, Grouped, Rest }

private fun Pattern.label(unit: String) = when (this) {
    Pattern.Regular -> if (unit == "개월") "매달" else "매$unit"
    Pattern.Spaced -> "n${unit}마다"
    Pattern.Grouped -> "매 n$unit 중 아무때나"
    Pattern.Rest -> "n일 하고 m일 쉬기"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun IntervalSheet(draft: Routine, dismiss: () -> Unit, confirm: (Routine) -> Unit) {
    val original = when {
        draft.interval.rest > 0 -> Pattern.Rest
        draft.interval.grouped -> Pattern.Grouped
        draft.interval.every > 1 -> Pattern.Spaced
        else -> Pattern.Regular
    }
    var period by rememberSaveable { mutableStateOf(draft.repeat) }
    var pattern by rememberSaveable { mutableStateOf(original) }
    var numbers by rememberSaveable { mutableStateOf(false) }
    val unit = intervalUnits.getValue(period)
    val buttonColors = ButtonDefaults.buttonColors(
        containerColor = if (card.luminance() < .5f) Color.White else ink,
        contentColor = card
    )
    fun applyInterval(interval: Interval) {
        val updated = draft.selectPeriod(period).copy(interval = interval)
        confirm(when {
            interval.grouped -> updated.copy(mode = "any", choice = 0, schedule = null)
            period == "daily" -> updated.copy(mode = "fixed", choice = 0, schedule = null)
            else -> updated
        })
    }

    ModalBottomSheet(
        onDismissRequest = dismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = card, shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        dragHandle = {
            Box(Modifier.padding(top = 9.dp, bottom = 12.dp).size(64.dp, 4.dp)
                .background(muted.copy(alpha = .35f), CircleShape))
        }
    ) {
        BackHandler(numbers) { numbers = false }
        Column(Modifier.fillMaxWidth().imePadding().animateContentSize().padding(bottom = 24.dp)) {
            Text("반복 주기 맞춤 설정", Modifier.padding(horizontal = 20.dp), color = ink,
                fontWeight = FontWeight.Bold, fontSize = 15.sp, lineHeight = 22.sp)
            if (numbers) {
                val existing = draft.interval.takeIf { period == draft.repeat && pattern == original }
                IntervalNumbers(pattern, unit, existing, buttonColors, ::applyInterval)
            } else {
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())
                    .heightIn(min = 438.dp).padding(horizontal = 24.dp)) {
                    Spacer(Modifier.height(22.dp))
                    Row(Modifier.fillMaxWidth().background(line, RoundedCornerShape(12.dp))
                        .padding(4.dp).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        intervalUnits.forEach { (key, name) ->
                            val active = period == key
                            Box(Modifier.weight(1f).clip(RoundedCornerShape(8.dp))
                                .background(if (active) card else Color.Transparent)
                                .selectable(active, role = Role.Tab) {
                                    if (!active) {
                                        period = key
                                        pattern = if (period == draft.repeat) original else Pattern.Regular
                                    }
                                }.heightIn(min = 32.dp), contentAlignment = Alignment.Center) {
                                Text(name.takeLast(1), color = if (active) accent else muted,
                                    fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            }
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Pattern.entries.forEach { option ->
                            if (option != Pattern.Rest || period == "daily") {
                                IntervalOption(option, unit, option == pattern) { pattern = option }
                            }
                        }
                    }
                    Spacer(Modifier.height(32.dp))
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    TextButton(dismiss, Modifier.weight(1f).heightIn(min = 52.dp)) {
                        Text("취소", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = muted)
                    }
                    Button({
                        if (pattern == Pattern.Regular) applyInterval(Interval()) else numbers = true
                    }, Modifier.weight(1f).heightIn(min = 52.dp), colors = buttonColors) {
                        Text("다음", fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun IntervalOption(pattern: Pattern, unit: String, active: Boolean, select: () -> Unit) {
    val edge = if (active) accent else muted.copy(alpha = .48f)
    val shape = RoundedCornerShape(12.dp)
    Row(Modifier.fillMaxWidth().clip(shape).border(2.dp, edge, shape)
        .selectable(active, role = Role.RadioButton, onClick = select)
        .heightIn(min = 76.dp).padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(pattern.label(unit), color = ink, fontSize = 15.sp, lineHeight = 21.sp,
                fontWeight = FontWeight.SemiBold)
            IntervalExample(pattern)
        }
        Spacer(Modifier.width(8.dp))
        Box(Modifier.size(20.dp).border(2.dp, edge, CircleShape), contentAlignment = Alignment.Center) {
            if (active) Box(Modifier.size(12.dp).background(accent, CircleShape))
        }
    }
}

@Composable
private fun IntervalExample(pattern: Pattern) {
    Row(Modifier.clearAndSetSemantics { }.horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        if (pattern != Pattern.Regular) {
            Text(if (pattern == Pattern.Rest) "n=3, m=2 →" else "n=3 →", fontSize = 12.sp,
                lineHeight = 16.sp, color = muted, fontWeight = FontWeight.SemiBold)
        }
        if (pattern == Pattern.Grouped) {
            repeat(3) { group ->
                val first = group * 3 + 1
                Text("$first ${first + 1} ${first + 2}", Modifier.border(1.dp, muted, CircleShape)
                    .widthIn(min = 39.dp).padding(horizontal = 4.dp), color = muted, textAlign = TextAlign.Center,
                    fontSize = 10.sp, lineHeight = 16.sp)
            }
        } else {
            for (n in 1..9) {
                val marked = when (pattern) {
                    Pattern.Spaced -> (n - 1) % 3 == 0
                    Pattern.Rest -> (n - 1) % 5 < 3
                    else -> true
                }
                Text(n.toString(), Modifier.widthIn(min = if (marked) 16.dp else 10.dp)
                    .then(if (marked) Modifier.border(1.dp, muted, CircleShape) else Modifier),
                    color = if (marked) muted else muted.copy(alpha = .55f), textAlign = TextAlign.Center,
                    fontSize = 10.sp, lineHeight = 16.sp)
            }
        }
    }
}

@Composable
private fun ColumnScope.IntervalNumbers(
    pattern: Pattern, unit: String, existing: Interval?, colors: ButtonColors, apply: (Interval) -> Unit,
) {
    val resting = pattern == Pattern.Rest
    var every by rememberSaveable { mutableStateOf(existing?.every?.toString().orEmpty()) }
    var rest by rememberSaveable { mutableStateOf(existing?.rest?.toString().orEmpty()) }
    var showError by rememberSaveable { mutableStateOf(false) }
    val first = remember { FocusRequester() }
    val second = remember { FocusRequester() }
    val minimum = if (resting) 1 else 2
    val n = every.toIntOrNull() ?: 0
    val m = if (resting) rest.toIntOrNull() ?: 0 else 0
    fun submit() {
        if (n < minimum || resting && m == 0) {
            showError = true
            (if (n < minimum) first else second).requestFocus()
        } else {
            apply(Interval(every = n, rest = m, grouped = pattern == Pattern.Grouped))
        }
    }
    LaunchedEffect(Unit) { first.requestFocus() }
    Box(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState())
        .heightIn(min = 170.dp).padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                if (pattern == Pattern.Grouped) Text("매 ", fontSize = 19.sp, color = ink)
                IntervalField(every, if (resting) "진행 일수" else "반복 간격", first, { every = it; showError = false },
                    next = if (resting) second else null, done = ::submit)
                when (pattern) {
                    Pattern.Rest -> {
                        Text("일 하고 ", fontSize = 19.sp, color = ink)
                        IntervalField(rest, "쉬는 일수", second, { rest = it; showError = false }, done = ::submit)
                        Text("일 쉬기", fontSize = 19.sp, color = ink)
                    }
                    Pattern.Grouped -> Text("$unit 중 아무때나", fontSize = 19.sp, color = ink)
                    else -> Text("${unit}마다", fontSize = 19.sp, color = ink)
                }
            }
            if (showError) Text("${minimum}부터 9999까지 입력해 주세요.", Modifier.padding(top = 8.dp),
                color = accent, fontSize = 13.sp)
        }
    }
    Button(::submit, Modifier.fillMaxWidth().padding(horizontal = 24.dp).heightIn(min = 52.dp), colors = colors) {
        Text("확인", fontSize = 17.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun IntervalField(
    value: String, label: String, focus: FocusRequester, change: (String) -> Unit,
    next: FocusRequester? = null, done: () -> Unit,
) {
    val color = ink
    BasicTextField(value, { text -> if (text.length <= 4 && text.all { it in '0'..'9' }) change(text) },
        Modifier.widthIn(min = 40.dp).focusRequester(focus).semantics { contentDescription = label }
            .drawBehind { drawLine(color, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx()) }
            .padding(horizontal = 3.dp, vertical = 2.dp),
        textStyle = TextStyle(fontSize = 19.sp, color = color, textAlign = TextAlign.Center),
        singleLine = true, cursorBrush = SolidColor(accent),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number,
            imeAction = if (next == null) ImeAction.Done else ImeAction.Next),
        keyboardActions = KeyboardActions(onDone = { done() }, onNext = { next?.requestFocus() }))
}

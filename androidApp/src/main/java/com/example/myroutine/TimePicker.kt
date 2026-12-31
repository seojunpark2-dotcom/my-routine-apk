package com.example.myroutine

import android.app.TimePickerDialog
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import java.time.LocalTime

// A widget can replace the current screen while the system dialog is still open.
@Composable
internal fun rememberTimePicker(time: LocalTime?, use24Hour: Boolean, save: (Int, Int) -> Unit): () -> Unit {
    val context = LocalContext.current
    val onSave by rememberUpdatedState(save)
    var visible by remember { mutableStateOf(false) }
    if (visible) DisposableEffect(context) {
        val start = time ?: LocalTime.now()
        val picker = TimePickerDialog(context, { _, h, m -> onSave(h, m) }, start.hour, start.minute, use24Hour)
        picker.setOnDismissListener { visible = false }
        picker.show()
        onDispose {
            picker.setOnDismissListener(null)
            picker.dismiss()
        }
    }
    return { visible = true }
}

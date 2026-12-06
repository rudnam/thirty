package com.rudnam.thirty.core.ui

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.rudnam.thirty.core.designsystem.component.LinkButton
import com.rudnam.thirty.core.designsystem.theme.ThirtyTheme
import java.time.LocalTime

/** Choosing a time of day on the clock face, in the paper's colours. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimeDialog(start: LocalTime, onPick: (LocalTime) -> Unit, onDismiss: () -> Unit) {
    val picker = rememberTimePickerState(start.hour, start.minute, is24Hour = is24Hour || currentLocale.language == "ja")
    val colors = ThirtyTheme.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        text = {
            TimePicker(
                picker,
                colors = TimePickerDefaults.colors(
                    clockDialColor = colors.sunken,
                    selectorColor = colors.ember,
                    timeSelectorSelectedContainerColor = colors.sunken,
                    timeSelectorUnselectedContainerColor = colors.sunken,
                    timeSelectorSelectedContentColor = colors.text,
                    periodSelectorSelectedContainerColor = colors.text,
                    periodSelectorSelectedContentColor = colors.bg,
                    periodSelectorBorderColor = colors.border,
                ),
            )
        },
        confirmButton = { LinkButton(stringResource(R.string.time_ok), { onPick(LocalTime.of(picker.hour, picker.minute)) }) },
        dismissButton = { LinkButton(stringResource(R.string.time_cancel), onDismiss, quiet = true) },
    )
}

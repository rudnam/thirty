package com.rudnam.thirty.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rudnam.thirty.core.designsystem.component.LinkButton
import com.rudnam.thirty.core.designsystem.component.PrimaryButton
import com.rudnam.thirty.core.designsystem.component.Segmented
import com.rudnam.thirty.core.designsystem.icon.LineIcon
import com.rudnam.thirty.core.designsystem.theme.ThirtyTheme
import java.time.LocalTime

private const val CHEVRON_UP = "M6 15l6-6 6 6"
private const val CHEVRON_DOWN = "M6 9l6 6 6-6"

/** Choosing a time of day with Thirty's own hour, minute, and AM/PM controls. */
@Composable
fun TimeDialog(
    start: LocalTime,
    onPick: (LocalTime) -> Unit,
    onDismiss: () -> Unit,
    title: String? = null,
) {
    val use24 = is24Hour || currentLocale.language == "ja"
    val colors = ThirtyTheme.colors
    var hour24 by rememberSaveable { mutableIntStateOf(start.hour) }
    var minute by rememberSaveable { mutableIntStateOf(start.minute) }
    val pm = hour24 >= 12
    val displayHour = if (use24) hour24.toString().padStart(2, '0') else (hour24 % 12).let { if (it == 0) 12 else it }.toString()
    val displayMinute = minute.toString().padStart(2, '0')

    fun stepHour(delta: Int) {
        hour24 = if (use24) {
            (hour24 + delta + 24) % 24
        } else {
            ((hour24 % 12 + delta + 12) % 12) + if (pm) 12 else 0
        }
    }

    fun stepMinute(delta: Int) {
        minute = if (delta > 0) {
            (if (minute % 5 == 0) minute + 5 else ((minute + 4) / 5) * 5) % 60
        } else {
            ((if (minute % 5 == 0) minute - 5 else (minute / 5) * 5) + 60) % 60
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        shape = RoundedCornerShape(24.dp),
        title = {
            Text(
                title ?: stringResource(R.string.time_dialog_title),
                style = MaterialTheme.typography.titleMedium,
                color = colors.text,
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TimeColumn(
                        value = displayHour,
                        upLabel = stringResource(R.string.time_hour_up),
                        downLabel = stringResource(R.string.time_hour_down),
                        onUp = { stepHour(1) },
                        onDown = { stepHour(-1) },
                    )
                    Text(
                        ":",
                        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Medium),
                        color = colors.muted,
                        modifier = Modifier.padding(horizontal = 2.dp),
                    )
                    TimeColumn(
                        value = displayMinute,
                        upLabel = stringResource(R.string.time_minute_up),
                        downLabel = stringResource(R.string.time_minute_down),
                        onUp = { stepMinute(5) },
                        onDown = { stepMinute(-5) },
                    )
                }
                if (!use24) {
                    Segmented(
                        options = listOf("AM", "PM"),
                        selected = if (pm) 1 else 0,
                        onSelect = { idx ->
                            val wantPm = idx == 1
                            if (wantPm != pm) hour24 = if (wantPm) hour24 + 12 else hour24 - 12
                        },
                    )
                }
            }
        },
        confirmButton = { PrimaryButton(stringResource(R.string.time_ok), { onPick(LocalTime.of(hour24, minute)) }, height = 44) },
        dismissButton = { LinkButton(stringResource(R.string.time_cancel), onDismiss, quiet = true) },
    )
}

@Composable
private fun TimeColumn(
    value: String,
    upLabel: String,
    downLabel: String,
    onUp: () -> Unit,
    onDown: () -> Unit,
) {
    val colors = ThirtyTheme.colors
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        IconButton(onClick = onUp) {
            LineIcon(CHEVRON_UP, upLabel, tint = colors.muted, size = 18.dp)
        }
        Box(
            Modifier
                .width(72.dp)
                .height(56.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(colors.sunken),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                value,
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontSize = 32.sp,
                    lineHeight = 40.sp,
                    fontWeight = FontWeight.Medium,
                    fontFeatureSettings = "tnum",
                ),
                color = colors.text,
            )
        }
        IconButton(onClick = onDown) {
            LineIcon(CHEVRON_DOWN, downLabel, tint = colors.muted, size = 18.dp)
        }
    }
}

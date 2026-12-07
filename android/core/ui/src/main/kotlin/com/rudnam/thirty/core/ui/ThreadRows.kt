package com.rudnam.thirty.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.rudnam.thirty.core.designsystem.theme.ThirtyTheme
import com.rudnam.thirty.core.designsystem.theme.ThirtyType
import com.rudnam.thirty.core.model.Day
import java.time.LocalDate

/** The width of the dates down the thread's left edge. */
val ThreadDateWidth: Dp = 56.dp

/**
 * A day lived, in the thread: the date at the left; the line in the user's
 * own words, in the reading serif, under what it was. Without a line, what
 * it was is the line.
 */
@Composable
fun LivedRow(day: Day, modifier: Modifier = Modifier, label: String? = null, detail: String? = null) {
    val colors = ThirtyTheme.colors
    val locale = currentLocale
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            label ?: DayText.shortDate(day.date, locale),
            Modifier.width(ThreadDateWidth).padding(top = 3.dp),
            style = ThirtyType.meta,
            color = colors.faint,
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            if (day.line.isNotEmpty()) {
                Text(
                    if (detail != null) "${day.target}  ·  $detail" else day.target,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.muted,
                )
                Text(day.line, style = ThirtyType.words, color = colors.text)
            } else {
                Text(day.target, style = MaterialTheme.typography.bodyLarge, color = colors.text)
                if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall, color = colors.muted)
            }
        }
    }
}

/**
 * Days with nothing done, [from] the earliest to [to]: the newest date, and a
 * dot for each day. Nothing more.
 */
@Composable
fun GapRow(from: LocalDate, to: LocalDate, modifier: Modifier = Modifier) {
    val colors = ThirtyTheme.colors
    val locale = currentLocale
    val count = (to.toEpochDay() - from.toEpochDay() + 1).toInt()
    val said = if (count == 1) DayText.shortDate(to, locale) else "${DayText.shortDate(from, locale)} – ${DayText.shortDate(to, locale)}"
    Row(
        modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = said },
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(DayText.shortDate(to, locale), Modifier.width(ThreadDateWidth), style = ThirtyType.meta, color = colors.faint, maxLines = 1)
        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            repeat(count.coerceAtMost(14)) { Box(Modifier.size(4.dp).clip(CircleShape).background(colors.faint)) }
        }
    }
}

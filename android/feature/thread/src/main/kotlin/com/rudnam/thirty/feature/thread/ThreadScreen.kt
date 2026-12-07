package com.rudnam.thirty.feature.thread

import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rudnam.thirty.core.designsystem.component.EmptyState
import com.rudnam.thirty.core.designsystem.component.LinkButton
import com.rudnam.thirty.core.designsystem.component.PrimaryButton
import com.rudnam.thirty.core.designsystem.component.Skeleton
import com.rudnam.thirty.core.designsystem.icon.LineIcon
import com.rudnam.thirty.core.designsystem.icon.ThirtyIcons
import com.rudnam.thirty.core.designsystem.theme.ThirtyTheme
import com.rudnam.thirty.core.designsystem.theme.ThirtyType
import com.rudnam.thirty.core.model.Day
import com.rudnam.thirty.core.model.Entry
import com.rudnam.thirty.core.model.MAX_LINE_LENGTH
import com.rudnam.thirty.core.model.Mark
import com.rudnam.thirty.core.model.ThreadMonth
import com.rudnam.thirty.core.ui.DayText
import com.rudnam.thirty.core.ui.GapRow
import com.rudnam.thirty.core.ui.LivedRow
import com.rudnam.thirty.core.ui.ThreadDateWidth
import com.rudnam.thirty.core.ui.currentLocale
import com.rudnam.thirty.core.ui.minutesText
import java.time.LocalDate

@Composable
internal fun ThreadDestination(onBack: () -> Unit, viewModel: ThreadViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    ThreadScreen(state, onBack, onSaveLine = viewModel::saveLine)
}

/**
 * The thread: the days, read back like a diary, newest first. Each month
 * says how many days were on purpose and draws them as thin bars; then each
 * day, what it was and its line. A day not done is a dot.
 */
@Composable
fun ThreadScreen(state: ThreadUiState, onBack: () -> Unit, onSaveLine: (LocalDate, String) -> Unit = { _, _ -> }) {
    val colors = ThirtyTheme.colors
    val bottom = WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom).asPaddingValues()
    var editingDay by remember { mutableStateOf<Day?>(null) }
    CompositionLocalProvider(LocalContentColor provides colors.text) {
        Column(
            Modifier
                .fillMaxSize()
                .background(colors.bg)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(Modifier.fillMaxWidth().widthIn(max = 584.dp).height(56.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { LineIcon(ThirtyIcons.back, stringResource(R.string.back), tint = colors.muted, size = 22.dp) }
            }
            LazyColumn(
                Modifier.fillMaxWidth().widthIn(max = 576.dp),
                contentPadding = PaddingValues(start = 28.dp, end = 28.dp, top = 8.dp, bottom = bottom.calculateBottomPadding() + 40.dp),
            ) {
                when {
                    state.loading -> item { Skeleton(Modifier.padding(top = 24.dp)) }
                    state.months.isEmpty() -> item {
                        EmptyState(stringResource(R.string.empty_title), stringResource(R.string.empty_body))
                    }
                    else -> state.months.forEachIndexed { i, month ->
                        item(key = "head-${month.month}") {
                            MonthHead(month, state.today.year, Modifier.padding(top = if (i == 0) 8.dp else 64.dp))
                        }
                        items(month.entries, key = { e ->
                            when (e) {
                                is Entry.Lived -> e.day.date.toString()
                                is Entry.Today -> "today"
                                is Entry.Gap -> "gap-${e.to}"
                            }
                        }) { entry ->
                            val spacing = Modifier.padding(top = if (entry is Entry.Gap) 18.dp else 22.dp)
                            when (entry) {
                                is Entry.Lived -> LivedRow(
                                    entry.day,
                                    spacing.clickable { editingDay = entry.day },
                                    detail = if (entry.day.elapsedMs > 31 * 60_000L) minutesText(entry.day.elapsedMs / 60_000) else null,
                                )
                                is Entry.Today -> TodayRow(entry, spacing)
                                is Entry.Gap -> GapRow(entry.from, entry.to, spacing)
                            }
                        }
                    }
                }
            }
        }
    }
    editingDay?.let { day ->
        EditLineDialog(
            day = day,
            onSave = { line ->
                editingDay = null
                onSaveLine(day.date, line)
            },
            onDismiss = { editingDay = null },
        )
    }
}

@Composable
private fun EditLineDialog(day: Day, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var draft by rememberSaveable(day.date) { mutableStateOf(day.line) }
    val colors = ThirtyTheme.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        title = { Text(stringResource(R.string.edit_line_title, DayText.shortDate(day.date, currentLocale))) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(day.target, style = MaterialTheme.typography.bodySmall, color = colors.muted)
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it.replace('\n', ' ').take(MAX_LINE_LENGTH) },
                    placeholder = { Text(stringResource(R.string.edit_line_placeholder)) },
                    textStyle = ThirtyType.words,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            PrimaryButton(stringResource(R.string.keep_it), { onSave(draft) })
        },
        dismissButton = {
            LinkButton(stringResource(R.string.cancel), onDismiss, quiet = true)
        },
    )
}

@Composable
private fun MonthHead(month: ThreadMonth, thisYear: Int, modifier: Modifier = Modifier) {
    val colors = ThirtyTheme.colors
    Column(modifier.fillMaxWidth()) {
        Text(
            DayText.month(month.month, thisYear, currentLocale),
            Modifier.semantics { heading() },
            style = MaterialTheme.typography.headlineMedium,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            pluralStringResource(R.plurals.month_count, month.counted, month.onPurpose, month.counted),
            style = MaterialTheme.typography.bodyLarge,
            color = colors.muted,
        )
        Spacer(Modifier.height(22.dp))
        Bars(month.marks)
        Spacer(Modifier.height(10.dp))
    }
}

/**
 * The month as thin bars, one a day: a done day stands as tall as the time
 * it took (thirty minutes, half; an hour or more, all of it); a day not done
 * is a dot; days to come are nothing.
 */
@Composable
private fun Bars(marks: List<Mark>) {
    val colors = ThirtyTheme.colors
    val said = stringResource(R.string.bars_said)
    var grown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { grown = true }
    val growth by animateFloatAsState(if (grown) 1f else 0.7f, tween(300, easing = EaseOut), label = "bars-grow")
    Canvas(Modifier.fillMaxWidth().height(36.dp).semantics { contentDescription = said }) {
        val slot = size.width / marks.size
        val w = 2.dp.toPx()
        val dot = 1.6.dp.toPx()
        val base = size.height - dot
        marks.forEachIndexed { i, mark ->
            val x = slot * i + slot / 2
            when (mark) {
                is Mark.Done -> {
                    val f = 0.5f * (mark.minutes.coerceIn(5, 60) / 30f)
                    val h = (size.height - w) * f.coerceAtMost(1f) * growth
                    drawLine(colors.text, Offset(x, base), Offset(x, base - h), w, StrokeCap.Round)
                }
                is Mark.Gap -> drawCircle(if (mark.isToday) colors.ember else colors.faint, dot, Offset(x, base))
                is Mark.Blank -> {}
            }
        }
    }
}

@Composable
private fun TodayRow(entry: Entry.Today, modifier: Modifier = Modifier) {
    val colors = ThirtyTheme.colors
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.today), Modifier.width(ThreadDateWidth).padding(top = 3.dp), style = ThirtyType.meta, color = colors.ember)
        Column(Modifier.weight(1f)) {
            Text(entry.day.target, style = MaterialTheme.typography.bodyLarge, color = colors.muted)
        }
    }
}

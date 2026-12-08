package com.rudnam.thirty.feature.today

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.BlendMode
import androidx.activity.compose.LocalActivity
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.rudnam.thirty.core.designsystem.component.Chip
import com.rudnam.thirty.core.designsystem.component.EmberDot
import com.rudnam.thirty.core.designsystem.component.Eyebrow
import com.rudnam.thirty.core.designsystem.component.Hairline
import com.rudnam.thirty.core.designsystem.component.Hint
import com.rudnam.thirty.core.designsystem.component.LinkButton
import com.rudnam.thirty.core.designsystem.component.PrimaryButton
import com.rudnam.thirty.core.designsystem.icon.LineIcon
import com.rudnam.thirty.core.designsystem.icon.ThirtyIcons
import com.rudnam.thirty.core.designsystem.theme.ThirtyTheme
import com.rudnam.thirty.core.designsystem.theme.ThirtyType
import com.rudnam.thirty.core.model.Day
import com.rudnam.thirty.core.model.MAX_LINE_LENGTH
import com.rudnam.thirty.core.model.MAX_TARGET_LENGTH
import com.rudnam.thirty.core.model.Moment
import com.rudnam.thirty.core.model.SESSION_MS
import com.rudnam.thirty.core.model.Status
import com.rudnam.thirty.core.model.When
import com.rudnam.thirty.core.ui.DayText
import com.rudnam.thirty.core.ui.GapRow
import com.rudnam.thirty.core.ui.LivedRow
import com.rudnam.thirty.core.ui.currentLocale
import com.rudnam.thirty.core.ui.inDuration
import com.rudnam.thirty.core.ui.is24Hour
import com.rudnam.thirty.core.ui.TimeDialog
import com.rudnam.thirty.core.ui.momentName
import com.rudnam.thirty.core.ui.problem
import com.rudnam.thirty.core.ui.Tab
import com.rudnam.thirty.core.ui.TabBar
import com.rudnam.thirty.core.ui.whenText
import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

/** How wide the day's words grow on a big screen. */
private val MaxWidth = 520.dp

/**
 * The day, drawn from [state] at [now]: choosing what and when, the chosen
 * thing waiting, the half hour, the one line, and the calm after.
 */
@Composable
fun TodayScreen(
    state: TodayUiState,
    actions: TodayActions,
    now: Instant,
    onThread: () -> Unit,
    onSettings: () -> Unit,
    banners: @Composable () -> Unit = {},
    zone: ZoneId = ZoneId.systemDefault(),
) {
    // Tabs only where the day is at rest (choosing, chosen, done, moved); the
    // steps in between (when, the half hour, the line) have a way back instead.
    val tabs: @Composable () -> Unit = {
        TabBar(Tab.Today, onTab = { if (it == Tab.Thread) onThread() else if (it == Tab.Settings) onSettings() })
    }
    AnimatedContent(
        state.screen,
        transitionSpec = {
            if (targetState == TodayScreen.Session || initialState == TodayScreen.Session) {
                fadeIn(tween(340, delayMillis = 60)) togetherWith fadeOut(tween(180))
            } else {
                (fadeIn(tween(240, delayMillis = 40)) + slideInVertically(tween(240, easing = EaseOut)) { 8 }) togetherWith
                    fadeOut(tween(140))
            }
        },
        label = "today",
    ) { screen ->
        when (screen) {
            TodayScreen.Loading -> Box(Modifier.fillMaxSize().background(ThirtyTheme.colors.bg))
            TodayScreen.What -> What(state, actions, now, zone, tabs, banners)
            TodayScreen.When -> WhenStep(state, actions)
            TodayScreen.Chosen -> Chosen(state, actions, now, zone, tabs, banners)
            TodayScreen.Session -> Session(state, actions, now)
            TodayScreen.Running -> Running(state, actions, now, tabs)
            TodayScreen.Line -> Line(state, actions)
            TodayScreen.Finished -> Finished(state, actions, onThread, tabs)
            TodayScreen.Moved -> Moved(state, tabs)
        }
    }
}

// ---------- the frame every moment shares ----------

/** The page: paper, clear of the system bars and keyboard, a bar on top, [content] below, then [bottom] (the tabs). */
@Composable
private fun Frame(
    top: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    bottom: @Composable () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = ThirtyTheme.colors
    CompositionLocalProvider(LocalContentColor provides colors.text) {
        Column(
            modifier
                .fillMaxSize()
                .background(colors.bg)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .imePadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.fillMaxWidth().widthIn(max = MaxWidth + 32.dp).padding(horizontal = 12.dp)) { top() }
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .widthIn(max = MaxWidth + 56.dp)
                    .padding(horizontal = 28.dp)
                    .padding(bottom = 20.dp),
                content = content,
            )
            bottom()
        }
    }
}

/**
 * A column that scrolls when it must, and otherwise fills the height, so
 * [Modifier.weight] spacers can place what's in it: the question a third of
 * the way down rather than stuck to the top.
 */
@Composable
private fun ColumnScope.Fill(content: @Composable ColumnScope.() -> Unit) {
    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
        val height = maxHeight
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = height), content = content)
    }
}

/** The date. The tabs at the bottom are the way to the thread and the settings. */
@Composable
private fun DateBar(state: TodayUiState) {
    Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
        Eyebrow(DayText.longDate(state.today, currentLocale), Modifier.weight(1f).padding(start = 16.dp))
    }
}

/** A way back on the left, and the date. */
@Composable
private fun BackBar(state: TodayUiState, onBack: () -> Unit, close: Boolean = false) {
    Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) {
            LineIcon(if (close) ThirtyIcons.close else ThirtyIcons.back, stringResource(if (close) R.string.cancel else R.string.back), tint = ThirtyTheme.colors.muted, size = 22.dp)
        }
        Eyebrow(DayText.longDate(state.today, currentLocale), Modifier.weight(1f).padding(start = 4.dp))
    }
}

/** The one thing, large. */
@Composable
private fun Display(text: String, modifier: Modifier = Modifier, color: Color = ThirtyTheme.colors.text) {
    Text(text, modifier.semantics { heading() }, style = ThirtyType.display, color = color, maxLines = 4, overflow = TextOverflow.Ellipsis)
}

/** A field written on a line: no box, an ember underline while it's the thing to do. */
@Composable
private fun LineField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    style: TextStyle,
    placeholderStyle: TextStyle = style,
    onDone: () -> Unit,
    capitalize: Boolean = true,
) {
    val colors = ThirtyTheme.colors
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        textStyle = style.copy(color = colors.text),
        cursorBrush = SolidColor(colors.ember),
        keyboardOptions = KeyboardOptions(
            capitalization = if (capitalize) KeyboardCapitalization.Sentences else KeyboardCapitalization.None,
            imeAction = ImeAction.Done,
        ),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        modifier = Modifier
            .fillMaxWidth()
            .drawBehind {
                val w = 1.5.dp.toPx()
                drawLine(colors.ember, Offset(0f, size.height - w / 2), Offset(size.width, size.height - w / 2), w)
            }
            .padding(bottom = 12.dp),
        decorationBox = { inner ->
            Box {
                if (value.isEmpty()) Text(placeholder, style = placeholderStyle, color = colors.faint)
                inner()
            }
        },
    )
}

/**
 * The days before today, oldest at the top fading into the paper, so the
 * morning starts under yesterday.
 */
@Composable
private fun RecentThread(state: TodayUiState, modifier: Modifier = Modifier) {
    val shown = state.recent.dropWhile { it.second?.status != Status.Done }
    if (shown.isEmpty()) return
    val fade = Brush.verticalGradient(0f to Color.Transparent, 0.55f to Color.Black)
    Column(
        modifier
            .fillMaxWidth()
            .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
            .drawWithContent {
                drawContent()
                drawRect(fade, blendMode = BlendMode.DstIn)
            },
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        for ((date, day) in shown) {
            if (day?.status == Status.Done) LivedRow(day) else GapRow(date, date)
        }
    }
}

// ---------- choosing ----------

@Composable
private fun What(state: TodayUiState, actions: TodayActions, now: Instant, zone: ZoneId, tabs: @Composable () -> Unit, banners: @Composable () -> Unit) {
    val hour = now.atZone(zone).hour
    val haptic = LocalHapticFeedback.current
    Frame(
        top = { if (state.changing) BackBar(state, actions::back, close = true) else DateBar(state) },
        bottom = { if (!state.changing) tabs() },
    ) {
        Fill {
            banners()
            Spacer(Modifier.heightIn(min = 24.dp).weight(0.5f))
            Eyebrow(
                stringResource(
                    when {
                        state.changing -> R.string.change_eyebrow
                        hour < 12 -> R.string.greeting_morning
                        hour < 18 -> R.string.greeting_afternoon
                        else -> R.string.greeting_evening
                    },
                ),
            )
            Spacer(Modifier.height(14.dp))
            Display(stringResource(R.string.what_question))
            Spacer(Modifier.height(32.dp))
            LineField(
                value = state.draft,
                onValueChange = actions::setDraft,
                placeholder = stringResource(R.string.what_placeholder),
                style = MaterialTheme.typography.headlineSmall,
                onDone = actions::startNow,
            )
            if (state.draft.length > 110) {
                Spacer(Modifier.height(8.dp))
                Text(
                    "${state.draft.length} / $MAX_TARGET_LENGTH",
                    Modifier.fillMaxWidth(),
                    style = ThirtyType.meta,
                    color = ThirtyTheme.colors.faint,
                    textAlign = androidx.compose.ui.text.style.TextAlign.End,
                )
            }
            if (state.again.isNotEmpty() && !state.changing) {
                Spacer(Modifier.height(36.dp))
                Eyebrow(stringResource(R.string.again))
                Spacer(Modifier.height(12.dp))
                val scroll = rememberScrollState()
                Row(
                    Modifier
                        .fillMaxWidth()
                        .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                        .drawWithContent {
                            drawContent()
                            val edge = 24.dp.toPx()
                            if (scroll.canScrollBackward) {
                                drawRect(
                                    Brush.horizontalGradient(0f to Color.Transparent, 1f to Color.Black, startX = 0f, endX = edge),
                                    topLeft = Offset.Zero,
                                    size = Size(edge, size.height),
                                    blendMode = BlendMode.DstIn,
                                )
                            }
                            if (scroll.canScrollForward) {
                                drawRect(
                                    Brush.horizontalGradient(0f to Color.Black, 1f to Color.Transparent, startX = size.width - edge, endX = size.width),
                                    topLeft = Offset(size.width - edge, 0f),
                                    size = Size(edge, size.height),
                                    blendMode = BlendMode.DstIn,
                                )
                            }
                        }
                        .horizontalScroll(scroll),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    state.again.forEach { target ->
                        Chip(
                            target,
                            selected = false,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                actions.again(target)
                            },
                            modifier = Modifier.widthIn(max = 280.dp),
                        )
                    }
                }
            }
            state.problem?.problem()?.let {
                Spacer(Modifier.height(24.dp))
                Hint(it, color = ThirtyTheme.colors.faint)
            }
            Spacer(Modifier.heightIn(min = 24.dp).weight(1f))
        }
        PrimaryButton(stringResource(R.string.start_now), actions::startNow, Modifier.fillMaxWidth(), enabled = state.canGoOn, trailing = stringResource(R.string.thirty_min))
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            LinkButton(stringResource(R.string.later_today), actions::askWhen, quiet = true, enabled = state.canGoOn)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WhenStep(state: TodayUiState, actions: TodayActions) {
    var picking by rememberSaveable { mutableStateOf(false) }
    val at = state.draftAt
    val picked = (at as? When.Clock)?.time
    Frame(top = { BackBar(state, actions::back) }) {
        Fill {
            Spacer(Modifier.heightIn(min = 24.dp).weight(0.5f))
            Eyebrow(state.draft.trim())
            Spacer(Modifier.height(14.dp))
            Display(stringResource(R.string.when_question))
            Spacer(Modifier.height(32.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                for (moment in Moment.entries) {
                    Chip(
                        momentName(moment),
                        selected = at == When.At(moment),
                        onClick = { actions.pickWhen(When.At(moment)) },
                        detail = DayText.time(state.moments.of(moment), currentLocale, is24Hour),
                    )
                }
                Chip(
                    if (picked != null) DayText.time(picked, currentLocale, is24Hour) else stringResource(R.string.pick_a_time),
                    selected = picked != null,
                    onClick = { picking = true },
                )
            }
            Spacer(Modifier.height(24.dp))
            Hint(
                stringResource(if (at == When.AnyTime) R.string.when_open else R.string.when_quiet),
                color = ThirtyTheme.colors.muted,
            )
            Spacer(Modifier.heightIn(min = 24.dp).weight(1f))
        }
        PrimaryButton(
            whenText(at, state.moments)?.let { stringResource(R.string.set_for, it) } ?: stringResource(R.string.any_time_today),
            actions::choose,
            Modifier.fillMaxWidth(),
        )
    }
    if (picking) {
        TimeDialog(picked ?: LocalTime.of(19, 30), onPick = {
            picking = false
            actions.pickWhen(When.Clock(it))
        }, onDismiss = { picking = false })
    }
}

// ---------- chosen, waiting ----------

@Composable
private fun Chosen(state: TodayUiState, actions: TodayActions, now: Instant, zone: ZoneId, tabs: @Composable () -> Unit, banners: @Composable () -> Unit) {
    val day = state.day ?: return
    val colors = ThirtyTheme.colors
    val haptic = LocalHapticFeedback.current
    Frame(top = { DateBar(state) }, bottom = tabs) {
        banners()
        // On a first day there's nothing to read back yet: the day sits a third of the way down, with a word on how it goes.
        val firstDay = state.recent.none { it.second?.status == Status.Done }
        if (firstDay) {
            Spacer(Modifier.heightIn(min = 24.dp).weight(0.5f))
        } else {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.BottomStart) {
                RecentThread(state, Modifier.padding(bottom = 40.dp))
            }
        }
        Eyebrow(
            if (day.rolledFrom != null) stringResource(R.string.today_carried) else stringResource(R.string.today),
            color = colors.muted,
        )
        Spacer(Modifier.height(12.dp))
        Display(day.target)
        val time = day.at.time(state.moments)
        val label = whenText(day.at, state.moments)
        // Set for later: say so plainly, and that starting now is fine too.
        val later = time != null && label != null && day.date.atTime(time).atZone(zone).toInstant() > now
        if (later) {
            Spacer(Modifier.height(10.dp))
            Text(stringResource(R.string.planned_for, label!!), style = MaterialTheme.typography.bodyMedium, color = colors.muted)
            val at = day.date.atTime(time!!).atZone(zone).toInstant()
            Text(inDuration(Duration.between(now, at)), style = MaterialTheme.typography.bodyMedium, color = colors.faint)
        } else if (label != null) {
            Spacer(Modifier.height(10.dp))
            Text(label, style = MaterialTheme.typography.bodyMedium, color = colors.muted)
        }
        if (firstDay) {
            Spacer(Modifier.height(20.dp))
            Hint(stringResource(R.string.how_it_goes))
        }
        Spacer(Modifier.height(36.dp))
        PrimaryButton(
            stringResource(if (later) R.string.start_now_anyway else R.string.begin),
            {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                actions.begin()
            },
            Modifier.fillMaxWidth(),
            trailing = stringResource(R.string.thirty_min),
        )
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            LinkButton(stringResource(R.string.change), actions::change, quiet = true)
        }
        if (firstDay) Spacer(Modifier.heightIn(min = 24.dp).weight(1f))
    }
}

// ---------- the half hour ----------

/** The session is dark whatever the theme: quiet, nothing but the time and one hairline. */
@Composable
private fun Session(state: TodayUiState, actions: TodayActions, now: Instant) {
    val day = state.day?.settled(now) ?: return
    DarkBars()
    ThirtyTheme(darkTheme = true) {
        val colors = ThirtyTheme.colors
        val running = day.status == Status.Running
        val up = day.status == Status.TimeUp
        val past = day.pastFloor && !up
        val elapsed = day.elapsed(now)
        val haptic = LocalHapticFeedback.current
        val dim by animateFloatAsState(if (day.status == Status.Paused) 0.38f else 1f, tween(400), label = "dim")
        // Leaving doesn't stop anything: the time runs on, and Today says so.
        BackHandler(onBack = actions::leaveSession)
        Frame(top = {
            Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = actions::leaveSession) {
                    LineIcon(ThirtyIcons.back, stringResource(R.string.back), tint = colors.muted, size = 22.dp)
                }
                Text(stringResource(R.string.keeps_running), style = ThirtyType.meta, color = colors.faint)
            }
        }) {
            Spacer(Modifier.weight(1f))
            Eyebrow(
                if (day.date != state.today) stringResource(R.string.from_yesterday, day.target) else day.target,
                color = colors.faint,
            )
            Spacer(Modifier.height(18.dp))
            BasicText(
                when {
                    up -> DayText.clock(SESSION_MS)
                    past -> DayText.clockUp(elapsed)
                    else -> DayText.clock(day.remaining(now))
                },
                Modifier.fillMaxWidth().alpha(dim).semantics { liveRegion = LiveRegionMode.Polite },
                style = ThirtyType.timer.copy(color = colors.text),
                maxLines = 1,
                autoSize = TextAutoSize.StepBased(minFontSize = 56.sp, maxFontSize = 112.sp, stepSize = 2.sp),
            )
            Spacer(Modifier.height(22.dp))
            Hairline(
                fraction = if (up || past) 1f else day.remaining(now).toFloat() / SESSION_MS,
                color = if (day.status == Status.Paused) colors.faint else colors.ember,
            )
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (up) {
                    EmberDot(Modifier.padding(end = 8.dp), pulsing = true)
                }
                Text(
                    stringResource(
                        when {
                            up -> R.string.time_up
                            day.status == Status.Paused -> R.string.paused
                            past -> R.string.past_thirty
                            else -> R.string.left
                        },
                    ),
                    Modifier.weight(1f),
                    style = ThirtyType.meta,
                    color = if (up) colors.ember else colors.faint,
                )
                Text(
                    stringResource(if (up) R.string.keep_going_hint else R.string.thirty_min),
                    style = ThirtyType.meta,
                    color = colors.faint,
                )
            }
            Spacer(Modifier.weight(1.4f))
            when {
                up -> {
                    PrimaryButton(
                        stringResource(R.string.done),
                        {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            actions.finish()
                        },
                        Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                        LinkButton(stringResource(R.string.keep_going), actions::begin, quiet = true)
                    }
                }
                running && past -> {
                    PrimaryButton(
                        stringResource(R.string.done),
                        {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            actions.finish()
                        },
                        Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                        LinkButton(stringResource(R.string.pause), actions::pause, quiet = true)
                    }
                }
                running -> {
                    PrimaryButton(
                        stringResource(R.string.pause),
                        {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            actions.pause()
                        },
                        Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                        LinkButton(stringResource(R.string.finish_early), actions::finish, quiet = true)
                    }
                }
                else -> {
                    PrimaryButton(
                        stringResource(R.string.resume),
                        {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            actions.begin()
                        },
                        Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                        LinkButton(stringResource(if (day.pastFloor) R.string.done else R.string.finish_early), actions::finish, quiet = true)
                    }
                }
            }
        }
    }
    // Awake while the time runs, so a glance is enough.
    val view = LocalView.current
    DisposableEffect(day.status == Status.Running) {
        view.keepScreenOn = day.status == Status.Running
        onDispose { view.keepScreenOn = false }
    }
}

/** Light icons on the status and navigation bars while the dark session shows, whatever the theme. */
@Composable
private fun DarkBars() {
    val activity = LocalActivity.current ?: return
    val view = LocalView.current
    val light = !ThirtyTheme.colors.isDark
    DisposableEffect(light) {
        val bars = WindowCompat.getInsetsController(activity.window, view)
        bars.isAppearanceLightStatusBars = false
        bars.isAppearanceLightNavigationBars = false
        onDispose {
            bars.isAppearanceLightStatusBars = light
            bars.isAppearanceLightNavigationBars = light
        }
    }
}

// ---------- after ----------

/** "34 minutes, on purpose"; under thirty, plainly "12 of 30 minutes". */
@Composable
private fun minutesOnPurpose(day: Day): String {
    val minutes = (day.elapsedMs / 60_000).coerceAtLeast(1).toInt()
    return if (day.elapsedMs < SESSION_MS) stringResource(R.string.minutes_of_thirty, minutes)
    else pluralStringResource(R.plurals.minutes_on_purpose, minutes, minutes)
}

/** The half hour, left running: what it is, the time, and the way back to it. */
@Composable
private fun Running(state: TodayUiState, actions: TodayActions, now: Instant, tabs: @Composable () -> Unit) {
    val day = state.day?.settled(now) ?: return
    val colors = ThirtyTheme.colors
    val up = day.status == Status.TimeUp
    val past = day.pastFloor && !up
    Frame(top = { DateBar(state) }, bottom = tabs) {
        Fill {
            Spacer(Modifier.heightIn(min = 24.dp).weight(0.5f))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(6.dp).clip(CircleShape).background(if (day.status == Status.Paused) colors.faint else colors.ember))
                Spacer(Modifier.width(10.dp))
                Eyebrow(
                    when {
                        up -> stringResource(R.string.time_up)
                        day.status == Status.Paused -> stringResource(R.string.running_paused_left, DayText.clock(day.remaining(now)))
                        past -> stringResource(R.string.running_past, DayText.clockUp(day.elapsed(now)))
                        else -> stringResource(R.string.running_left, DayText.clock(day.remaining(now)))
                    },
                )
            }
            Spacer(Modifier.height(14.dp))
            Display(day.target)
            Spacer(Modifier.height(16.dp))
            Hint(stringResource(R.string.keeps_running_long))
            Spacer(Modifier.heightIn(min = 24.dp).weight(1f))
        }
        PrimaryButton(stringResource(R.string.back_to_session), actions::openSession, Modifier.fillMaxWidth())
    }
}

@Composable
private fun Line(state: TodayUiState, actions: TodayActions) {
    val day = state.day ?: return
    Frame(top = { BackBar(state, actions::skipLine, close = true) }) {
        Fill {
            Spacer(Modifier.heightIn(min = 24.dp).weight(0.5f))
            Row(verticalAlignment = Alignment.CenterVertically) {
                EmberDot()
                Spacer(Modifier.width(10.dp))
                Eyebrow(minutesOnPurpose(day))
            }
            Spacer(Modifier.height(14.dp))
            Display(stringResource(R.string.line_question))
            Spacer(Modifier.height(32.dp))
            LineField(
                value = state.lineDraft,
                onValueChange = actions::setLine,
                placeholder = stringResource(R.string.line_placeholder),
                style = ThirtyType.words.copy(fontSize = 22.sp, lineHeight = 30.sp),
                placeholderStyle = ThirtyType.words.copy(fontSize = 22.sp, lineHeight = 30.sp, fontStyle = FontStyle.Italic),
                onDone = actions::keepLine,
            )
            if (state.lineDraft.length > 220) {
                Spacer(Modifier.height(8.dp))
                Text(
                    "${state.lineDraft.length} / $MAX_LINE_LENGTH",
                    Modifier.fillMaxWidth(),
                    style = ThirtyType.meta,
                    color = ThirtyTheme.colors.faint,
                    textAlign = androidx.compose.ui.text.style.TextAlign.End,
                )
            }
            Spacer(Modifier.height(16.dp))
            Hint(stringResource(R.string.line_optional))
            Spacer(Modifier.heightIn(min = 24.dp).weight(1f))
        }
        PrimaryButton(stringResource(R.string.keep_it), actions::keepLine, Modifier.fillMaxWidth(), enabled = state.lineDraft.isNotBlank())
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            LinkButton(stringResource(if (state.editingLine) R.string.cancel else R.string.skip), actions::skipLine, quiet = true)
        }
    }
}

/** After the half hour and the line: plainly done, what it was, and what comes next. */
@Composable
private fun Finished(state: TodayUiState, actions: TodayActions, onThread: () -> Unit, tabs: @Composable () -> Unit) {
    val day = state.day ?: return
    val colors = ThirtyTheme.colors
    Frame(top = { DateBar(state) }, bottom = tabs) {
        Fill {
            Spacer(Modifier.heightIn(min = 24.dp).weight(0.5f))
            Row(verticalAlignment = Alignment.CenterVertically) {
                EmberDot()
                Spacer(Modifier.width(10.dp))
                Eyebrow(minutesOnPurpose(day))
            }
            Spacer(Modifier.height(14.dp))
            Display(stringResource(R.string.done_for_today))
            Spacer(Modifier.height(18.dp))
            Text(
                day.target,
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 19.sp, lineHeight = 25.sp, fontWeight = FontWeight.Medium),
                color = colors.text,
            )
            if (day.line.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Text(day.line, style = ThirtyType.words.copy(fontSize = 21.sp, lineHeight = 29.sp), color = colors.text)
            }
            Spacer(Modifier.height(28.dp))
            Hairline(0f)
            Spacer(Modifier.height(16.dp))
            Text(
                buildString {
                    append(stringResource(R.string.tomorrow_again))
                    if (state.counted > 0) {
                        append('\n')
                        append(pluralStringResource(R.plurals.month_count_this_month, state.counted, state.onPurpose, state.counted))
                    }
                },
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp, lineHeight = 22.sp),
                color = colors.muted,
            )
            Spacer(Modifier.heightIn(min = 24.dp).weight(1f))
        }
        PrimaryButton(stringResource(R.string.see_the_thread), onThread, Modifier.fillMaxWidth())
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            LinkButton(stringResource(if (day.line.isEmpty()) R.string.add_line else R.string.edit_line), actions::editLine, quiet = true)
        }
    }
}

@Composable
private fun Moved(state: TodayUiState, tabs: @Composable () -> Unit) {
    val day = state.day ?: return
    val colors = ThirtyTheme.colors
    Frame(top = { DateBar(state) }, bottom = tabs) {
        Spacer(Modifier.weight(1f))
        Eyebrow(stringResource(R.string.today))
        Spacer(Modifier.height(12.dp))
        Display(day.target, color = colors.faint)
        Spacer(Modifier.height(14.dp))
        Text(stringResource(R.string.moved), style = MaterialTheme.typography.bodyLarge, color = colors.muted)
        Spacer(Modifier.weight(1.3f))
        Text(
            stringResource(R.string.see_you_tomorrow),
            Modifier.fillMaxWidth().padding(bottom = 12.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.faint,
        )
    }
}

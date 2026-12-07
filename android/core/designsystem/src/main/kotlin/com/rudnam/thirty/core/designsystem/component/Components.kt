package com.rudnam.thirty.core.designsystem.component

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rudnam.thirty.core.designsystem.theme.ThirtyTheme
import com.rudnam.thirty.core.designsystem.theme.ThirtyType

/** Pressed, a control sinks a little: the only motion on a tap. */
@Composable
fun Modifier.pressable(enabled: Boolean = true, role: Role = Role.Button, onClickLabel: String? = null, onClick: () -> Unit): Modifier {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed) 0.97f else 1f, tween(120), label = "press")
    return this.scale(s).clickable(source, null, enabled = enabled, role = role, onClickLabel = onClickLabel, onClick = onClick)
}

/** A sheet on the paper, a little lighter: no border, softly rounded. */
@Composable
fun ThirtyCard(
    modifier: Modifier = Modifier,
    padding: PaddingValues = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
    spacing: Int = 12,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = ThirtyTheme.colors
    Surface(modifier = modifier, shape = MaterialTheme.shapes.large, color = colors.surface, contentColor = colors.text) {
        Column(Modifier.padding(padding), verticalArrangement = Arrangement.spacedBy(spacing.dp), content = content)
    }
}

/** A card's heading. */
@Composable
fun CardTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, style = MaterialTheme.typography.titleSmall)
}

/** A small label above what it names: "Today", "Again". */
@Composable
fun Eyebrow(text: String, modifier: Modifier = Modifier, color: Color = ThirtyTheme.colors.muted) {
    Text(text, modifier, style = ThirtyType.eyebrow, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

/** Small grey help under a field or control. */
@Composable
fun Hint(text: String, modifier: Modifier = Modifier, color: Color = ThirtyTheme.colors.muted) {
    Text(text, modifier, style = MaterialTheme.typography.bodySmall, color = color)
}

/** Something that went wrong, said where it happened; read out when it appears. */
@Composable
fun ErrorText(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier.semantics { liveRegion = LiveRegionMode.Polite },
        style = MaterialTheme.typography.bodyMedium,
        color = ThirtyTheme.colors.danger,
    )
}

/** A notice across the page: a message, and buttons under it (Update / Later). */
@Composable
fun Notice(
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = ThirtyTheme.colors
    Surface(
        modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        shape = MaterialTheme.shapes.large,
        color = colors.surface,
        contentColor = colors.text,
    ) {
        Column(Modifier.padding(start = 18.dp, end = 10.dp, top = 14.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            content()
            Row(Modifier.align(Alignment.End), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically, content = actions)
        }
    }
}

/**
 * The main action: an ink pill. With [trailing] ("30 min") the label sits
 * left and the detail right, faded; without, the label is centred.
 */
@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    danger: Boolean = false,
    trailing: String? = null,
    height: Int = 56,
) {
    val colors = ThirtyTheme.colors
    // Not ready yet (nothing typed): a quiet sheet with faint words, not a greyed-out button.
    val fill = when {
        !enabled -> colors.sunken
        danger -> colors.danger
        else -> colors.accent
    }
    val ink = when {
        !enabled -> colors.faint
        danger -> colors.surface
        else -> colors.accentText
    }
    Row(
        modifier
            .heightIn(min = height.dp)
            .pressable(enabled, onClick = onClick)
            .clip(CircleShape)
            .background(fill)
            .padding(horizontal = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (trailing == null) Arrangement.Center else Arrangement.Start,
    ) {
        Text(
            text,
            if (trailing != null) Modifier.weight(1f) else Modifier,
            style = MaterialTheme.typography.labelLarge,
            color = ink,
            textAlign = if (trailing != null) TextAlign.Start else TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (trailing != null) Text(trailing, style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"), color = ink.copy(alpha = 0.55f))
    }
}

/** A quieter action: a pill on the lighter sheet. */
@Composable
fun SecondaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val colors = ThirtyTheme.colors
    Box(
        modifier
            .heightIn(min = 48.dp)
            .pressable(enabled, onClick = onClick)
            .alpha(if (enabled) 1f else 0.4f)
            .clip(CircleShape)
            .background(colors.surface)
            .padding(horizontal = 20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = colors.text, maxLines = 1)
    }
}

/** A text-only action: [danger] for deleting, [quiet] in grey; ink otherwise. */
@Composable
fun LinkButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    danger: Boolean = false,
    quiet: Boolean = false,
) {
    val colors = ThirtyTheme.colors
    Box(
        modifier
            .heightIn(min = 44.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .alpha(if (enabled) 1f else 0.4f)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelLarge.copy(fontSize = MaterialTheme.typography.bodyMedium.fontSize),
            color = when {
                danger -> colors.danger
                quiet -> colors.muted
                else -> colors.text
            },
            maxLines = 1,
        )
    }
}

/** A choice among a few, as a small pill: on, it's ink; off, a sheet. */
@Composable
fun Chip(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, detail: String? = null) {
    val colors = ThirtyTheme.colors
    val fill by animateColorAsState(if (selected) colors.text else colors.surface, tween(180), label = "chip")
    val ink by animateColorAsState(if (selected) colors.bg else colors.text, tween(180), label = "chip-ink")
    val stroke by animateColorAsState(if (selected) colors.text else colors.border, tween(180), label = "chip-border")
    Row(
        modifier
            .heightIn(min = 40.dp)
            .clip(CircleShape)
            .background(fill)
            .border(1.dp, stroke, CircleShape)
            .selectable(selected = selected, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(text, style = MaterialTheme.typography.bodyMedium, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (detail != null) {
            Text(detail, style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"), color = ink.copy(alpha = 0.5f), maxLines = 1)
        }
    }
}

/**
 * The only progress the app draws: a hairline, filled from the start by
 * [fraction] in [color] (ember while time runs).
 */
@Composable
fun Hairline(fraction: Float, modifier: Modifier = Modifier, color: Color = ThirtyTheme.colors.ember) {
    val track = ThirtyTheme.colors.border
    val animatedFraction by animateFloatAsState(fraction.coerceIn(0f, 1f), tween(240), label = "hairline")
    val animatedColor by animateColorAsState(color, tween(300), label = "hairline-color")
    Canvas(modifier.fillMaxWidth().height(2.dp)) {
        val hair = 1.dp.toPx()
        drawRect(track, topLeft = Offset(0f, (size.height - hair) / 2), size = Size(size.width, hair))
        if (animatedFraction > 0f) drawRect(animatedColor, size = Size(size.width * animatedFraction, size.height))
    }
}

/** A small dot in ember: "this, now". */
@Composable
fun EmberDot(modifier: Modifier = Modifier, pulsing: Boolean = false) {
    val alpha = if (pulsing) {
        val p by rememberInfiniteTransition(label = "ember").animateFloat(
            initialValue = 1f,
            targetValue = 0.65f,
            animationSpec = infiniteRepeatable(tween(1600), RepeatMode.Reverse),
            label = "ember-pulse",
        )
        p
    } else {
        1f
    }
    Box(modifier.size(6.dp).alpha(alpha).clip(CircleShape).background(ThirtyTheme.colors.ember))
}

/** Two or three choices side by side, one picked (Auto / Light / Dark). */
@Composable
fun Segmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val colors = ThirtyTheme.colors
    Row(
        modifier
            .clip(CircleShape)
            .background(colors.sunken)
            .border(1.dp, colors.border.copy(alpha = 0.65f), CircleShape)
            .padding(3.dp)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        options.forEachIndexed { i, label ->
            val on = i == selected
            val fill by animateColorAsState(if (on) colors.surface else colors.surface.copy(alpha = 0f), label = "segment")
            val stroke by animateColorAsState(if (on) colors.border else colors.border.copy(alpha = 0f), label = "segment-border")
            val ink by animateColorAsState(if (on) colors.text else colors.muted, label = "segment-text")
            Box(
                Modifier
                    .clip(CircleShape)
                    .background(fill)
                    .border(1.dp, stroke, CircleShape)
                    .selectable(selected = on, role = Role.RadioButton, onClick = { onSelect(i) })
                    .padding(horizontal = 14.dp, vertical = 7.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(label, style = MaterialTheme.typography.labelMedium, color = ink)
            }
        }
    }
}

/** Grey bars in the shape of what's coming, while a list loads for the first time. */
@Composable
fun Skeleton(modifier: Modifier = Modifier, rows: Int = 3) {
    val pulse by rememberInfiniteTransition(label = "skeleton").animateFloat(
        initialValue = 0.55f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "pulse",
    )
    Column(modifier.fillMaxWidth().alpha(pulse), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        repeat(rows) {
            Box(Modifier.fillMaxWidth().height(18.dp).clip(RoundedCornerShape(9.dp)).background(ThirtyTheme.colors.sunken))
        }
    }
}

/** Nothing here yet, and what to do about it. */
@Composable
fun EmptyState(title: String, body: String?, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxWidth().padding(vertical = 32.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        if (body != null) Text(body, style = MaterialTheme.typography.bodyMedium, color = ThirtyTheme.colors.muted)
    }
}

/** A row in a list of settings: a label, an optional detail, and what's at its end; tappable with [onClick]. */
@Composable
fun SettingRow(
    title: String,
    modifier: Modifier = Modifier,
    detail: String? = null,
    onClick: (() -> Unit)? = null,
    trailing: @Composable () -> Unit = {},
) {
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .then(if (onClick != null) Modifier.clip(MaterialTheme.shapes.small).clickable(onClick = onClick) else Modifier)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (detail != null) Hint(detail)
        }
        trailing()
    }
}

/**
 * A page of the app, on the paper: opaque, so that while the back gesture
 * slides it away the page under it doesn't show through.
 */
@Composable
fun Page(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().background(ThirtyTheme.colors.bg)) { content() }
}

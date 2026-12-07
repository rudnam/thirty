package com.rudnam.thirty.core.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rudnam.thirty.core.designsystem.theme.ThirtyTheme

/** The app's three places. */
enum class Tab { Today, Thread, Settings }

/**
 * The three places, always at the bottom with their names, so it's plain
 * where you are and how to get back. The web app's tabs (web/src/components/ui.tsx).
 */
@Composable
fun TabBar(current: Tab, onTab: (Tab) -> Unit, modifier: Modifier = Modifier) {
    val colors = ThirtyTheme.colors
    Column(modifier.fillMaxWidth().background(colors.bg), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.border))
        Row(
            Modifier.fillMaxWidth().widthIn(max = 576.dp).height(64.dp).selectableGroup(),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            for (tab in Tab.entries) {
                val on = tab == current
                val tint = if (on) colors.text else colors.faint
                Column(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .selectable(selected = on, role = Role.Tab, onClick = { if (!on) onTab(tab) }),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Canvas(Modifier.size(22.dp)) { drawTabIcon(tab, tint, if (on && tab == Tab.Today) colors.ember else tint, colors.bg) }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        stringResource(
                            when (tab) {
                                Tab.Today -> R.string.tab_today
                                Tab.Thread -> R.string.tab_thread
                                Tab.Settings -> R.string.tab_settings
                            },
                        ),
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium,
                        color = tint,
                    )
                }
            }
        }
    }
}

/** On a 24-unit grid, as on the web: today is the app's mark, a stroke and a dot; the thread, days as bars; settings, two sliders. */
private fun DrawScope.drawTabIcon(tab: Tab, ink: Color, dot: Color, paper: Color) {
    val u = size.width / 24f
    fun line(x1: Float, y1: Float, x2: Float, y2: Float, w: Float) =
        drawLine(ink, Offset(x1 * u, y1 * u), Offset(x2 * u, y2 * u), w * u, StrokeCap.Round)
    when (tab) {
        Tab.Today -> {
            line(10f, 20f, 10f, 4f, 2.6f)
            drawCircle(dot, 2.2f * u, Offset(16.5f * u, 19f * u))
        }
        Tab.Thread -> {
            line(5f, 20f, 5f, 13f, 2.2f)
            line(10f, 20f, 10f, 6f, 2.2f)
            line(15f, 20f, 15f, 11f, 2.2f)
            drawCircle(ink, 1.4f * u, Offset(20f * u, 20f * u))
        }
        Tab.Settings -> {
            line(4f, 8f, 20f, 8f, 2f)
            line(4f, 16f, 20f, 16f, 2f)
            for (c in listOf(Offset(9f, 8f), Offset(15f, 16f))) {
                val at = Offset(c.x * u, c.y * u)
                drawCircle(paper, 2.4f * u, at)
                drawCircle(ink, 2.4f * u, at, style = Stroke(2f * u))
            }
        }
    }
}

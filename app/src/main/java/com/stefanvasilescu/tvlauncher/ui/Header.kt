package com.stefanvasilescu.tvlauncher.ui

import android.text.format.DateFormat
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.stefanvasilescu.tvlauncher.LauncherState
import com.stefanvasilescu.tvlauncher.Section
import kotlinx.coroutines.delay
import java.util.Date

@Composable
fun Header(state: LauncherState, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Column(Modifier.weight(1f)) {
            Text("For You", style = Type.title)
            Spacer(Modifier.height(6.dp))
            Row(Modifier.padding(start = 0.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                state.feeds.forEachIndexed { i, feed ->
                    Tab(
                        feed.label,
                        selected = feed == state.feed,
                        focused = state.section == Section.Header && state.headerIndex == i,
                    )
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Clock()
            Gear(state.gearFocused)
        }
    }
}

@Composable
private fun Tab(label: String, selected: Boolean, focused: Boolean) {
    val fill by animateColorAsState(
        if (focused) Bright else if (selected) Color.White.copy(alpha = 0.18f) else Color.White.copy(alpha = 0f),
        glide(), label = "tab",
    )
    val ink by animateColorAsState(if (focused) Ink else if (selected) Bright else Soft, glide(), label = "ink")
    Box(
        Modifier.height(26.dp).background(fill, RoundedCornerShape(13.dp)).padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = Type.label, color = ink)
    }
}

@Composable
private fun Clock() {
    val context = LocalContext.current
    val time by produceState("") {
        val format = DateFormat.getTimeFormat(context)
        while (true) {
            val now = System.currentTimeMillis()
            value = format.format(Date(now))
            // Short enough to recover by itself when the TV wakes up or sets its clock.
            delay(minOf(60_000 - now % 60_000, 15_000))
        }
    }
    Text(time, style = Type.card.copy(fontSize = 17.sp))
}

@Composable
private fun Gear(focused: Boolean) {
    val ink by animateColorAsState(if (focused) Ink else Bright, glide(), label = "gear")
    Box(
        Modifier.focusFrame(focused, 18.dp, 1.12f).size(36.dp)
            .then(if (focused) Modifier.background(Bright) else Modifier.glass(18.dp))
            .drawBehind {
                val unit = size.width / 36f
                val tooth = Size(3.6f * unit, 4f * unit)
                repeat(8) {
                    rotate(it * 45f) {
                        drawRoundRect(
                            ink,
                            topLeft = Offset(center.x - tooth.width / 2, center.y - 9f * unit),
                            size = tooth,
                            cornerRadius = CornerRadius(unit),
                        )
                    }
                }
                drawCircle(ink, radius = 4.8f * unit, style = Stroke(3.2f * unit))
            },
    )
}

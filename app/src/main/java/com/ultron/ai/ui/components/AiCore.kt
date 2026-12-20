package com.ultron.ai.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ultron.ai.ui.theme.UltronColors
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

enum class CoreState { IDLE, LISTENING, THINKING, SPEAKING }

@Composable
fun AiCore(state: CoreState, coreSize: Dp = 170.dp, modifier: Modifier = Modifier) {
    val accent = MaterialTheme.colorScheme.primary
    val target = when (state) {
        CoreState.IDLE -> accent
        CoreState.LISTENING -> UltronColors.Ok
        CoreState.THINKING -> UltronColors.Warn
        CoreState.SPEAKING -> UltronColors.Blue
    }
    val col by animateColorAsState(target, tween(400), label = "col")
    val amp by animateFloatAsState(
        when (state) { CoreState.IDLE -> 0.04f; CoreState.LISTENING -> 0.12f; CoreState.THINKING -> 0.08f; CoreState.SPEAKING -> 0.16f },
        label = "amp"
    )
    val t = rememberInfiniteTransition(label = "core")
    val rot1 by t.animateFloat(0f, 360f, infiniteRepeatable(tween(9000, easing = LinearEasing)), label = "r1")
    val rot2 by t.animateFloat(360f, 0f, infiniteRepeatable(tween(14000, easing = LinearEasing)), label = "r2")
    val rot3 by t.animateFloat(0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing)), label = "r3")
    val p by t.animateFloat(-1f, 1f, infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Reverse), label = "p")

    Box(modifier.size(coreSize)) {
        Canvas(Modifier.size(coreSize)) {
            val c = center
            val r = size.minDimension / 2f
            val k = 1f + amp * p
            drawCircle(
                brush = Brush.radialGradient(listOf(col.copy(alpha = 0.55f), UltronColors.Blue.copy(alpha = 0.12f), Color.Transparent), center = c, radius = r * k),
                radius = r * k, center = c
            )
            drawCircle(
                brush = Brush.radialGradient(listOf(Color.White, col, UltronColors.Blue), center = c, radius = r * 0.35f),
                radius = r * 0.32f * k, center = c
            )
            fun ring(frac: Float, start: Float, sweep: Float, w: Float, color: Color) {
                val rr = r * frac
                drawArc(color, start, sweep, false, Offset(c.x - rr, c.y - rr), Size(rr * 2, rr * 2), style = Stroke(w, cap = StrokeCap.Round))
            }
            for (i in 0 until 3) ring(0.62f, rot1 + i * 120f, 70f, 5f, col)
            for (i in 0 until 4) ring(0.82f, rot2 + i * 90f, 40f, 3f, UltronColors.Blue)
            if (state == CoreState.THINKING) ring(0.5f, rot3, 100f, 4f, Color.White.copy(alpha = 0.8f))
            drawCircle(col.copy(alpha = 0.25f), radius = r * 0.95f, center = c, style = Stroke(1.5f))
        }
    }
}

@Composable
fun SoundWave(state: CoreState, modifier: Modifier = Modifier) {
    val color = MaterialTheme.colorScheme.primary
    val t = rememberInfiniteTransition(label = "wave")
    val ph by t.animateFloat(0f, (2 * PI).toFloat(), infiniteRepeatable(tween(1200, easing = LinearEasing)), label = "ph")
    val amp by animateFloatAsState(if (state == CoreState.LISTENING || state == CoreState.SPEAKING) 1f else 0.06f, label = "amp")
    Canvas(modifier.fillMaxWidth().height(34.dp)) {
        val n = 32
        val w = size.width / (n * 2f)
        for (i in 0 until n) {
            val h = size.height * (0.12f + 0.88f * amp * abs(sin(ph + i * 0.45f)))
            drawRoundRect(
                color = color.copy(alpha = 0.85f),
                topLeft = Offset(i * 2 * w + w / 2, (size.height - h) / 2),
                size = Size(w, h), cornerRadius = CornerRadius(w / 2)
            )
        }
    }
}

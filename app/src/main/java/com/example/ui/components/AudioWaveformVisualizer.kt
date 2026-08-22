package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.ui.theme.CyanSecondaryDark
import com.example.ui.theme.IndigoPrimaryDark
import com.example.ui.theme.RecordRed
import com.example.ui.theme.WaveformGreen
import kotlin.math.sin

@Composable
fun AudioWaveformVisualizer(
    isRecording: Boolean,
    amplitudes: List<Float>,
    rmsDecibels: Float,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val pulseAnim by infiniteTransition.animateFloat(
        initialValue = 0.85f,
        targetValue = 1.15f,
        animationSpec = infiniteRepeatable(
            animation = tween(600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseScale"
    )

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(72.dp),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val canvasWidth = size.width
                val canvasHeight = size.height
                val centerY = canvasHeight / 2f

                val barCount = 36
                val barSpacing = 4.dp.toPx()
                val totalSpacing = barSpacing * (barCount - 1)
                val barWidth = ((canvasWidth - totalSpacing) / barCount).coerceAtLeast(3.dp.toPx())

                val displayAmplitudes = if (amplitudes.isEmpty() || !isRecording) {
                    List(barCount) { idx ->
                        if (isRecording) (0.2f + 0.15f * sin((idx.toDouble() + System.currentTimeMillis() / 200.0)).toFloat()).coerceIn(0.1f, 0.9f)
                        else 0.08f
                    }
                } else {
                    // Normalize to bar count
                    val step = (amplitudes.size.toFloat() / barCount).coerceAtLeast(1f)
                    List(barCount) { idx ->
                        val srcIdx = (idx * step).toInt().coerceIn(0, amplitudes.size - 1)
                        (amplitudes[srcIdx] * 1.5f).coerceIn(0.08f, 1.0f)
                    }
                }

                for (i in 0 until barCount) {
                    val amp = displayAmplitudes.getOrElse(i) { 0.08f }
                    val currentPulse = if (isRecording) pulseAnim else 1.0f
                    val barHeight = ((canvasHeight - 12.dp.toPx()) * amp * currentPulse).coerceIn(4.dp.toPx(), canvasHeight - 8.dp.toPx())

                    val x = i * (barWidth + barSpacing)
                    val y = centerY - (barHeight / 2f)

                    val barColor = when {
                        !isRecording -> Color(0xFF64748B)
                        amp > 0.6f -> RecordRed
                        amp > 0.3f -> CyanSecondaryDark
                        else -> IndigoPrimaryDark
                    }

                    drawRoundRect(
                        color = barColor,
                        topLeft = Offset(x, y),
                        size = Size(barWidth, barHeight),
                        cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
                    )
                }
            }
        }
    }
}

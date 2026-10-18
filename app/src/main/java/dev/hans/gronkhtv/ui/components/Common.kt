package dev.hans.gronkhtv.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import dev.hans.gronkhtv.ui.theme.GronkhGreen

/** tv-material hat keinen kreisfoermigen Indikator – drei pulsierende Punkte. */
@Composable
fun SimpleSpinner(modifier: Modifier = Modifier, color: androidx.compose.ui.graphics.Color = GronkhGreen) {
    val transition = rememberInfiniteTransition(label = "spinner")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart),
        label = "phase",
    )
    Canvas(modifier = modifier.size(36.dp)) {
        val r = size.minDimension / 6f
        val cx = size.width / 2f
        val cy = size.height / 2f
        val dist = size.minDimension / 3.2f
        for (i in 0 until 3) {
            val angle = phase * 2f * Math.PI.toFloat() + i * (2f * Math.PI.toFloat() / 3f)
            val alpha = 0.35f + 0.65f * ((kotlin.math.sin(angle * 2f) + 1f) / 2f)
            drawCircle(
                color = color.copy(alpha = alpha),
                radius = r,
                center = Offset(cx + dist * kotlin.math.cos(angle), cy + dist * kotlin.math.sin(angle)),
            )
        }
    }
}

@Composable
fun LoadingBox(modifier: Modifier = Modifier, label: String = "Lade …") {
    Column(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        SimpleSpinner()
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 16.dp),
        )
    }
}

@Composable
fun ErrorBox(modifier: Modifier = Modifier, message: String, onRetry: (() -> Unit)? = null) {
    Column(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.error,
        )
        if (onRetry != null) {
            Button(onClick = onRetry, modifier = Modifier.padding(top = 16.dp)) {
                Text("Wiederholen")
            }
        }
    }
}

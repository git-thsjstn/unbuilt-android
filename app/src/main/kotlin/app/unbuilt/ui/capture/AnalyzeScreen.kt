package app.unbuilt.ui.capture

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.unbuilt.ai.AiException
import app.unbuilt.ai.Stage
import app.unbuilt.ui.haptics.Haptic
import app.unbuilt.ui.haptics.haptics
import app.unbuilt.ui.theme.DataText
import app.unbuilt.ui.theme.LocalReduceMotion

data class AnalyzeActions(
    val onCancel: () -> Unit,
    val onRetry: () -> Unit,
    val onSettings: () -> Unit,
    val onDone: (String) -> Unit,
)

/** The stages a user sees, in order. SENDING and CHECKING bracket the stream. */
private val SHOWN = listOf(Stage.SENDING, Stage.THINKING, Stage.IDENTIFYING, Stage.PARTS, Stage.FLOWS, Stage.FINISHING, Stage.CHECKING)

@Composable
fun AnalyzeScreen(ui: AnalyzeUi, actions: AnalyzeActions) {
    val haptic = haptics()
    LaunchedEffect(ui.doneId) { ui.doneId?.let { haptic(Haptic.SUCCESS); actions.onDone(it) } }
    LaunchedEffect(ui.error) { if (ui.error != null) haptic(Haptic.REJECT) }
    LaunchedEffect(ui.stage) { if (ui.stage != Stage.SENDING) haptic(Haptic.TICK) }

    Scaffold { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
        ) {
            ScanPreview(ui, Modifier.fillMaxWidth())
            Spacer(Modifier.height(20.dp))
            if (ui.error != null) {
                ErrorCard(ui.error, ui.errorKind, actions)
            } else {
                Progress(ui)
                Spacer(Modifier.height(20.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(ui.modelLabel, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                    TextButton(onClick = { haptic(Haptic.TAP); actions.onCancel() }) { Text("Cancel") }
                }
                Text(
                    "Sizes are AI estimates unless you measured in AR. Drawings are for reference, not certified for manufacture or compliance.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ScanPreview(ui: AnalyzeUi, modifier: Modifier) {
    val reduce = LocalReduceMotion.current
    val accent = MaterialTheme.colorScheme.primary
    val ratio = ui.photo?.let { it.width.toFloat() / it.height } ?: (4f / 3f)
    val running = ui.error == null && ui.doneId == null
    val t = rememberInfiniteTransition(label = "scan")
    val sweep by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1800, easing = LinearEasing), RepeatMode.Reverse), label = "sweep")

    Box(
        modifier.aspectRatio(ratio.coerceIn(0.6f, 1.8f)).clip(MaterialTheme.shapes.extraLarge)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        ui.photo?.let { Image(it.asImageBitmap(), "Photo being analysed", Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        Canvas(Modifier.fillMaxSize()) {
            // A faint measuring grid with a sweeping scan line on top.
            val step = size.minDimension / 8f
            var x = step
            while (x < size.width) { drawLine(Color.White.copy(alpha = 0.10f), Offset(x, 0f), Offset(x, size.height), 1f); x += step }
            var y = step
            while (y < size.height) { drawLine(Color.White.copy(alpha = 0.10f), Offset(0f, y), Offset(size.width, y), 1f); y += step }
            if (running && !reduce) {
                val sy = sweep * size.height
                drawRect(
                    Brush.verticalGradient(listOf(Color.Transparent, accent.copy(alpha = 0.35f)), startY = sy - 80.dp.toPx(), endY = sy),
                    topLeft = Offset(0f, sy - 80.dp.toPx()), size = androidx.compose.ui.geometry.Size(size.width, 80.dp.toPx()),
                )
                drawLine(accent, Offset(0f, sy), Offset(size.width, sy), 2.dp.toPx())
            }
        }
    }
}

@Composable
private fun Progress(ui: AnalyzeUi) {
    Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
        AnimatedContent(ui.subject, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "subject") { s ->
            Column {
                Text(if (s == null) "Analysing…" else "Looks like", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Text(s ?: "Hold tight while Claude studies the photo", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
            }
        }
        if (ui.parts > 0) {
            Spacer(Modifier.height(4.dp))
            Text("${ui.parts} parts mapped", style = DataText.value, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(16.dp))
        val current = SHOWN.indexOf(ui.stage).coerceAtLeast(0)
        SHOWN.forEachIndexed { i, stage ->
            StageRow(stage.label, done = i < current || ui.doneId != null, active = i == current && ui.doneId == null)
        }
    }
}

@Composable
private fun StageRow(label: String, done: Boolean, active: Boolean) {
    Row(Modifier.fillMaxWidth().heightIn(min = 36.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) {
            when {
                done -> Box(Modifier.size(22.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Check, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onPrimary)
                }
                active -> CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                else -> Box(Modifier.size(8.dp).clip(CircleShape).background(MaterialTheme.colorScheme.outlineVariant))
            }
        }
        Spacer(Modifier.width(12.dp))
        Text(
            label,
            style = MaterialTheme.typography.bodyLarge,
            color = if (done || active) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}

@Composable
private fun ErrorCard(message: String, kind: AiException.Kind?, actions: AnalyzeActions) {
    val keyProblem = kind == AiException.Kind.NO_KEY || kind == AiException.Kind.BAD_KEY
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
        Column(Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(if (keyProblem) Icons.Rounded.Key else Icons.Rounded.ErrorOutline, null, tint = MaterialTheme.colorScheme.onErrorContainer)
                Spacer(Modifier.width(10.dp))
                Text(
                    if (keyProblem) "API key needed" else "Analysis didn't finish",
                    style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onErrorContainer)
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (keyProblem) Button(onClick = actions.onSettings) { Text("Open Settings") }
                else Button(onClick = actions.onRetry) { Text("Try again") }
                OutlinedButton(onClick = actions.onCancel) { Text("Back") }
            }
        }
    }
}

package app.unbuilt.ui.project

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.unbuilt.model.LengthUnit
import app.unbuilt.model.Part
import app.unbuilt.model.Teardown
import app.unbuilt.model.Units
import app.unbuilt.ui.components.ConfidenceMeter
import app.unbuilt.ui.components.DataField
import app.unbuilt.ui.components.SourceBadge
import app.unbuilt.ui.components.hexColor
import app.unbuilt.ui.haptics.Haptic
import app.unbuilt.ui.haptics.haptics
import app.unbuilt.ui.theme.DataText

/** Floating spec card for the selected part, with previous/next stepping. */
@Composable
fun PartPanel(t: Teardown, part: Part, number: Int, unit: LengthUnit, onClose: () -> Unit, onStep: (Int) -> Unit, modifier: Modifier = Modifier) {
    val haptic = haptics()
    Surface(
        modifier.fillMaxWidth().padding(horizontal = 12.dp),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = 12.dp,
        tonalElevation = 2.dp,
    ) {
        Column(Modifier.heightIn(max = 340.dp).verticalScroll(rememberScrollState()).padding(start = 18.dp, end = 8.dp, top = 12.dp, bottom = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(32.dp).clip(CircleShape).background(hexColor(part.color)), contentAlignment = Alignment.Center) {
                    Text("$number", style = DataText.caption, fontWeight = FontWeight.Bold, color = androidx.compose.ui.graphics.Color.White)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(part.name, style = MaterialTheme.typography.titleMedium)
                    Text(part.layer, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
                IconButton(onClick = { haptic(Haptic.TICK); onStep(-1) }) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Previous part") }
                IconButton(onClick = { haptic(Haptic.TICK); onStep(1) }) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Next part") }
                IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, "Close part details") }
            }
            Column(Modifier.padding(end = 10.dp)) {
                if (part.function.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(part.function, style = MaterialTheme.typography.bodyMedium)
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.Bottom) {
                    DataField("W × H × D", Units.size(part.sizeMm, unit, t.envelope.tolerancePct)) { SourceBadge(part.dimensionSource, tolerancePct = t.envelope.tolerancePct) }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    if (part.material.isNotBlank()) DataField("Material", part.material, Modifier.weight(1f, fill = false), mono = false)
                    if (part.massG > 0) DataField("Mass ≈", Units.mass(part.massG))
                }
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("CONFIDENCE", style = DataText.caption, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(8.dp))
                    ConfidenceMeter(part.confidence)
                    Spacer(Modifier.width(8.dp))
                    Text(Units.percent(part.confidence), style = DataText.caption)
                }
                if (part.specs.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        part.specs.forEach { s -> DataField(s.key, listOf(s.value, s.unit).filter { it.isNotBlank() }.joinToString(" ")) }
                    }
                }
            }
        }
    }
}

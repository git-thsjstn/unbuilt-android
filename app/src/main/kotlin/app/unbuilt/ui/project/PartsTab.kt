package app.unbuilt.ui.project

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.unbuilt.model.LengthUnit
import app.unbuilt.model.Part
import app.unbuilt.model.Teardown
import app.unbuilt.model.Units
import app.unbuilt.ui.components.ConfidenceMeter
import app.unbuilt.ui.components.DataField
import app.unbuilt.ui.components.SectionLabel
import app.unbuilt.ui.components.SourceBadge
import app.unbuilt.ui.components.hexColor
import app.unbuilt.ui.haptics.Haptic
import app.unbuilt.ui.haptics.haptics
import app.unbuilt.ui.theme.DataText

@Composable
fun PartsTab(
    t: Teardown,
    itemNumbers: Map<String, Int>,
    unit: LengthUnit,
    selected: String?,
    onSelect: (String) -> Unit,
    onEditEnvelope: (Double, Double, Double) -> Unit,
    onMeasureAr: () -> Unit,
    arAvailable: Boolean,
    modifier: Modifier = Modifier,
) {
    val byLayer = t.parts.groupBy { it.layer }
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 160.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        item { EnvelopeCard(t, unit, onEditEnvelope, onMeasureAr, arAvailable) }
        item { SubjectCard(t) }
        for ((layer, parts) in byLayer) {
            item(key = "h-$layer") { SectionLabel("$layer · ${parts.size}", Modifier.padding(top = 10.dp)) }
            items(parts, key = { it.id }) { p -> PartRow(p, itemNumbers[p.id] ?: 0, unit, t.envelope.tolerancePct, p.id == selected) { onSelect(p.id) } }
        }
    }
}

@Composable
private fun EnvelopeCard(t: Teardown, unit: LengthUnit, onEdit: (Double, Double, Double) -> Unit, onMeasureAr: () -> Unit, arAvailable: Boolean) {
    val e = t.envelope
    var editing by rememberSaveable { mutableStateOf(false) }
    val haptic = haptics()
    Surface(shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Overall size", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                SourceBadge(e.source, tolerancePct = e.tolerancePct)
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                DataField("Width", Units.length(e.widthMm, unit, tolerancePct = e.tolerancePct))
                DataField("Height", Units.length(e.heightMm, unit, tolerancePct = e.tolerancePct))
                DataField("Depth", Units.length(e.depthMm, unit, tolerancePct = e.tolerancePct))
            }
            Spacer(Modifier.height(10.dp))
            Text(
                when (e.source) {
                    app.unbuilt.model.MeasureSource.AR_MEASURED -> "Measured in AR. Internal parts are scaled from this size and remain estimates."
                    app.unbuilt.model.MeasureSource.USER -> "Entered by you. Internal parts are scaled from this size and remain estimates."
                    app.unbuilt.model.MeasureSource.AI_ESTIMATE -> "Estimated from the photo. Measure it in AR or type the real size for better numbers."
                },
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (arAvailable) FilledTonalButton(onClick = { haptic(Haptic.TAP); onMeasureAr() }) {
                    Icon(Icons.Rounded.Straighten, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Measure in AR")
                }
                OutlinedButton(onClick = { editing = true }) {
                    Icon(Icons.Rounded.Edit, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Enter size")
                }
            }
        }
    }
    if (editing) EnvelopeDialog(t, unit, onDismiss = { editing = false }) { w, h, d -> editing = false; haptic(Haptic.CONFIRM); onEdit(w, h, d) }
}

@Composable
private fun EnvelopeDialog(t: Teardown, unit: LengthUnit, onDismiss: () -> Unit, onSave: (Double, Double, Double) -> Unit) {
    fun fmt(mm: Double) = Units.round(mm / unit.mmPer, 4)
    var w by rememberSaveable { mutableStateOf(fmt(t.envelope.widthMm)) }
    var h by rememberSaveable { mutableStateOf(fmt(t.envelope.heightMm)) }
    var d by rememberSaveable { mutableStateOf(fmt(t.envelope.depthMm)) }
    fun parse(s: String) = s.replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 }?.times(unit.mmPer)
    val valid = parse(w) != null && parse(h) != null && parse(d) != null
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Real overall size") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Every part is rescaled to match. Use a ruler or tape for the bounding box.", style = MaterialTheme.typography.bodySmall)
                listOf(Triple("Width", w) { v: String -> w = v }, Triple("Height", h) { v: String -> h = v }, Triple("Depth", d) { v: String -> d = v }).forEach { (label, value, set) ->
                    OutlinedTextField(value, set, label = { Text("$label (${unit.symbol})") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), isError = parse(value) == null)
                }
            }
        },
        confirmButton = { TextButton(enabled = valid, onClick = { onSave(parse(w)!!, parse(h)!!, parse(d)!!) }) { Text("Apply") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun SubjectCard(t: Teardown) {
    Surface(shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(t.subject.name, style = MaterialTheme.typography.titleMedium)
                    if (t.subject.commonName.isNotBlank() && t.subject.commonName != t.subject.name) {
                        Text(t.subject.commonName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                ConfidenceMeter(t.subject.confidence)
            }
            Spacer(Modifier.height(8.dp))
            Text(t.subject.summary, style = MaterialTheme.typography.bodyMedium)
            if (t.classification.ranks.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Text(t.classification.system.uppercase(), style = DataText.caption, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(4.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    t.classification.ranks.forEachIndexed { i, r ->
                        Text(
                            r.name + if (i < t.classification.ranks.lastIndex) "  ›" else "",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (i == t.classification.ranks.lastIndex) FontWeight.Bold else FontWeight.Normal,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PartRow(p: Part, n: Int, unit: LengthUnit, tol: Double, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .background(if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLowest)
            .clickable(onClick = onClick)
            .semantics { contentDescription = "Part $n, ${p.name}, ${p.material}" }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(28.dp).clip(CircleShape).background(hexColor(p.color)), contentAlignment = Alignment.Center) {
            Text("$n", style = DataText.caption, fontWeight = FontWeight.Bold, color = androidx.compose.ui.graphics.Color.White)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(p.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(p.material.ifBlank { p.function }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(Units.size(p.sizeMm, unit, tol), style = DataText.caption, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(2.dp))
            SourceBadge(p.dimensionSource)
        }
    }
}

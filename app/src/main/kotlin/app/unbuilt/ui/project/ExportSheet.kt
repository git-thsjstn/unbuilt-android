package app.unbuilt.ui.project

import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.unbuilt.drawing.DrawingStyle
import app.unbuilt.drawing.Sheet
import app.unbuilt.export.ExportFormat
import app.unbuilt.export.ExportRequest
import app.unbuilt.export.PngSize
import app.unbuilt.ui.components.SectionLabel
import app.unbuilt.ui.haptics.Haptic
import app.unbuilt.ui.haptics.haptics

/** Pick a format, the sheets and a style, then share or save. */
@Composable
fun ExportSheet(
    sheets: List<Sheet>,
    currentSheet: Int,
    styleId: String,
    explode: Double,
    status: ExportStatus,
    onExport: (ExportRequest, Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val haptic = haptics()
    val state = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded))
    var format by rememberSaveable { mutableStateOf(ExportFormat.PDF) }
    var allSheets by rememberSaveable { mutableStateOf(true) }
    var sheetIndex by rememberSaveable { mutableIntStateOf(currentSheet) }
    var style by rememberSaveable { mutableStateOf(styleId) }
    var png by rememberSaveable { mutableStateOf(PngSize.UHD) }
    val sheetBased = format in setOf(ExportFormat.PDF, ExportFormat.PNG, ExportFormat.SVG, ExportFormat.DXF)
    val canAll = format != ExportFormat.PNG
    val styled = format in setOf(ExportFormat.PDF, ExportFormat.PNG, ExportFormat.SVG)

    fun request() = ExportRequest(
        format = format,
        sheetIndex = if (!sheetBased) null else if (allSheets && canAll) null else sheetIndex,
        style = DrawingStyle.byId(style), pngSize = png, explodeFactor = explode,
    )

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).navigationBarsPadding().padding(bottom = 16.dp)) {
            Text("Export", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(12.dp))
            SectionLabel("Format")
            ExportFormat.entries.forEach { f ->
                val on = f == format
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 3.dp).clip(RoundedCornerShape(14.dp))
                        .border(if (on) 2.dp else 1.dp, if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))
                        .background(if (on) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f) else MaterialTheme.colorScheme.surface)
                        .clickable(role = Role.RadioButton) { haptic(Haptic.TICK); format = f }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(f.label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.width(96.dp).padding(end = 8.dp))
                    Text(f.blurb, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (sheetBased) {
                SectionLabel("Sheets", Modifier.padding(top = 12.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (canAll) FilterChip(allSheets, { haptic(Haptic.TICK); allSheets = true }, label = { Text("All ${sheets.size}") })
                    sheets.forEachIndexed { i, s ->
                        FilterChip((!allSheets || !canAll) && sheetIndex == i, { haptic(Haptic.TICK); allSheets = false; sheetIndex = i }, label = { Text("${i + 1}. ${s.title}") })
                    }
                }
            }
            if (format == ExportFormat.PNG) {
                SectionLabel("Resolution", Modifier.padding(top = 12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PngSize.entries.forEach { p -> FilterChip(png == p, { haptic(Haptic.TICK); png = p }, label = { Text("${p.label} · ${p.widthPx}px") }) }
                }
            }
            if (styled) {
                SectionLabel("Style", Modifier.padding(top = 12.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DrawingStyle.ALL.forEach { st -> FilterChip(style == st.id, { haptic(Haptic.TICK); style = st.id }, label = { Text(st.name) }) }
                }
            }
            if (format == ExportFormat.DXF || format == ExportFormat.DXF_MODEL) {
                Text(
                    "DXF holds line work and text on named layers (outlines, hidden, centre, hatch, dimensions). Shading and photos are left out.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 10.dp),
                )
            }
            Spacer(Modifier.height(18.dp))
            when (status) {
                is ExportStatus.Working -> Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.5.dp)
                    Spacer(Modifier.width(12.dp))
                    Text("Preparing ${status.what}…")
                }
                is ExportStatus.Failed -> Text(status.message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                else -> Unit
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    enabled = status !is ExportStatus.Working, modifier = Modifier.weight(1f),
                    onClick = { haptic(Haptic.CONFIRM); onExport(request(), true) },
                ) { Icon(Icons.Rounded.IosShare, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Share") }
                OutlinedButton(
                    enabled = status !is ExportStatus.Working, modifier = Modifier.weight(1f),
                    onClick = { haptic(Haptic.CONFIRM); onExport(request(), false) },
                ) { Icon(Icons.Rounded.Download, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Save to…") }
            }
        }
    }
}

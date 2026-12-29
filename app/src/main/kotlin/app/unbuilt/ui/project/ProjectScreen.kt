package app.unbuilt.ui.project

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Label
import androidx.compose.material.icons.automirrored.rounded.LabelOff
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.unbuilt.data.Project
import app.unbuilt.data.settings.AppSettings
import app.unbuilt.drawing.DrawingStyle
import app.unbuilt.export.ExportRequest
import app.unbuilt.ui.components.CategoryUi
import app.unbuilt.ui.components.PillTabs
import app.unbuilt.ui.components.Pill
import app.unbuilt.ui.components.TeardownThumbnail
import app.unbuilt.ui.haptics.Haptic
import app.unbuilt.ui.haptics.haptics
import app.unbuilt.ui.three.ModelTab

data class ProjectScreenState(
    val project: Project?,
    val ui: ProjectUi,
    val sheets: SheetSet?,
    val photo: Bitmap?,
    val settings: AppSettings,
    val exportStatus: ExportStatus = ExportStatus.Idle,
    val arSupported: Boolean = false,
    /** Off in screenshot tests, where Filament can't run. */
    val enable3d: Boolean = true,
)

class ProjectActions(
    val vm: ProjectViewModel? = null,
    val onBack: () -> Unit = {},
    val onRemix: () -> Unit = {},
    val onAr: (measureOnly: Boolean) -> Unit = {},
    val onRescan: () -> Unit = {},
    val onExport: (ExportRequest, Boolean) -> Unit = { _, _ -> },
    val onExportDismiss: () -> Unit = {},
)

@Composable
fun ProjectScreen(state: ProjectScreenState, actions: ProjectActions) {
    val haptic = haptics()
    val p = state.project
    val vm = actions.vm
    var menu by remember { mutableStateOf(false) }
    var exporting by rememberSaveable { mutableStateOf(false) }
    var renaming by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    val snack = remember { SnackbarHostState() }

    Scaffold(
        snackbarHost = { SnackbarHost(snack) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(p?.title ?: "", maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleLarge)
                        if (p != null) Text(
                            "${CategoryUi.label(p.category)} · ${p.teardown.parts.size} parts" + (p.entity.remixTheme?.let { " · $it" } ?: ""),
                            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                navigationIcon = { IconButton(onClick = actions.onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } },
                actions = {
                    IconButton(onClick = { haptic(Haptic.TAP); actions.onRemix() }) { Icon(Icons.Rounded.AutoAwesome, "Remix") }
                    IconButton(onClick = { haptic(Haptic.TAP); exporting = true }) { Icon(Icons.Rounded.IosShare, "Export") }
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, "More") }
                        DropdownMenu(menu, { menu = false }) {
                            val fav = p?.entity?.favorite == true
                            DropdownMenuItem({ Text(if (fav) "Unfavourite" else "Favourite") }, { menu = false; haptic(Haptic.TOGGLE_ON); vm?.toggleFavorite() }, leadingIcon = { Icon(if (fav) Icons.Rounded.StarBorder else Icons.Rounded.Star, null) })
                            DropdownMenuItem({ Text("Rename") }, { menu = false; renaming = true }, leadingIcon = { Icon(Icons.Rounded.Edit, null) })
                            if (p?.entity?.photoFile != null) DropdownMenuItem({ Text("Analyse again") }, { menu = false; actions.onRescan() }, leadingIcon = { Icon(Icons.Rounded.Refresh, null) })
                            DropdownMenuItem({ Text("Delete", color = MaterialTheme.colorScheme.error) }, { menu = false; deleting = true }, leadingIcon = { Icon(Icons.Rounded.Delete, null, tint = MaterialTheme.colorScheme.error) })
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
            )
        },
    ) { pad ->
        if (p == null) {
            Box(Modifier.fillMaxSize().padding(pad), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            return@Scaffold
        }
        val t = p.teardown
        val numbers = state.sheets?.composer?.itemNumbers ?: t.parts.mapIndexed { i, part -> part.id to i + 1 }.toMap()
        Box(Modifier.fillMaxSize().padding(top = pad.calculateTopPadding())) {
            Column(Modifier.fillMaxSize()) {
                PillTabs(ProjectTab.entries, state.ui.tab, { it.label }, { vm?.setTab(it) }, Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                AnimatedContent(state.ui.tab, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "tab", modifier = Modifier.weight(1f)) { tab ->
                    when (tab) {
                        ProjectTab.OVERLAY -> Box(Modifier.fillMaxSize()) {
                            OverlayView(t, state.photo, numbers, state.settings.unit, state.ui.selected, state.ui.showLabels, { vm?.select(it) })
                            FilledTonalButton(
                                onClick = { haptic(Haptic.TICK); vm?.setLabels(!state.ui.showLabels) },
                                modifier = Modifier.align(Alignment.TopEnd).padding(12.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp),
                            ) {
                                Icon(if (state.ui.showLabels) Icons.AutoMirrored.Rounded.LabelOff else Icons.AutoMirrored.Rounded.Label, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (state.ui.showLabels) "Hide labels" else "Show labels")
                            }
                        }
                        ProjectTab.DIAGRAM -> DiagramTab(state, vm)
                        ProjectTab.MODEL -> if (state.enable3d) ModelTab(t, state.ui, vm) else Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            TeardownThumbnail(t, Modifier.fillMaxSize().padding(32.dp), explode = state.ui.explode.toDouble())
                        }
                        ProjectTab.AR -> ArLaunch(t, state.arSupported, actions.onAr)
                        ProjectTab.PARTS -> PartsTab(
                            t, numbers, state.settings.unit, state.ui.selected,
                            onSelect = { haptic(Haptic.TAP); vm?.select(it) },
                            onEditEnvelope = { w, h, d -> vm?.setEnvelope(w, h, d) },
                            onMeasureAr = { actions.onAr(true) },
                            arAvailable = state.arSupported,
                        )
                    }
                }
            }
            val sel = state.ui.selected?.let { t.part(it) }
            AnimatedVisibility(
                sel != null && state.ui.tab != ProjectTab.AR,
                modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 12.dp),
                enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut(),
            ) {
                val part = sel ?: return@AnimatedVisibility
                PartPanel(
                    t, part, numbers[part.id] ?: 0, state.settings.unit,
                    onClose = { vm?.selectExact(null) },
                    onStep = { d ->
                        val i = t.parts.indexOfFirst { it.id == part.id }
                        vm?.selectExact(t.parts[(i + d + t.parts.size) % t.parts.size].id)
                    },
                )
            }
        }

        if (exporting && state.sheets != null) {
            ExportSheet(
                sheets = state.sheets.sheets, currentSheet = state.ui.sheetIndex, styleId = p.entity.styleId,
                explode = state.ui.explode.toDouble() * 1.2, status = state.exportStatus,
                onExport = actions.onExport,
                onDismiss = { exporting = false; actions.onExportDismiss() },
            )
        }
        if (state.exportStatus is ExportStatus.Ready && exporting) exporting = false
        if (renaming) {
            var name by rememberSaveable { mutableStateOf(p.title) }
            AlertDialog(
                onDismissRequest = { renaming = false }, title = { Text("Rename") },
                text = { OutlinedTextField(name, { name = it }, singleLine = true) },
                confirmButton = { TextButton(onClick = { renaming = false; vm?.rename(name) }) { Text("Save") } },
                dismissButton = { TextButton(onClick = { renaming = false }) { Text("Cancel") } },
            )
        }
        if (deleting) {
            AlertDialog(
                onDismissRequest = { deleting = false }, title = { Text("Delete “${p.title}”?") },
                text = { Text("This removes it here and from synced devices.") },
                confirmButton = { TextButton(onClick = { deleting = false; haptic(Haptic.REJECT); vm?.delete(); actions.onBack() }) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
                dismissButton = { TextButton(onClick = { deleting = false }) { Text("Cancel") } },
            )
        }
    }
}

@Composable
private fun DiagramTab(state: ProjectScreenState, vm: ProjectViewModel?) {
    val haptic = haptics()
    val set = state.sheets
    if (set == null || set.sheets.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    val index = state.ui.sheetIndex.coerceIn(0, set.sheets.lastIndex)
    val styleId = state.project?.entity?.styleId ?: DrawingStyle.TECHNICAL.id
    val sheetRow = rememberLazyListState()
    val styleRow = rememberLazyListState()
    val styleIndex = DrawingStyle.ALL.indexOfFirst { it.id == styleId }.coerceAtLeast(0)
    // Keep the active chips on screen, e.g. after opening a project on its third sheet.
    LaunchedEffect(index) { sheetRow.animateScrollToItem(index) }
    LaunchedEffect(styleIndex) { styleRow.animateScrollToItem(styleIndex) }
    Column(Modifier.fillMaxSize()) {
        LazyRow(state = sheetRow, contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            itemsIndexed(set.sheets) { i, s ->
                FilterChip(i == index, { haptic(Haptic.TICK); vm?.setSheet(i) }, label = { Text("${i + 1} · ${s.title}") })
            }
        }
        LazyRow(state = styleRow, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(DrawingStyle.ALL) { st ->
                FilterChip(st.id == styleId, { haptic(Haptic.TICK); vm?.setStyle(st.id) }, label = { Text(st.name, style = MaterialTheme.typography.labelSmall) })
            }
        }
        Surface(Modifier.fillMaxSize().padding(start = 8.dp, end = 8.dp, top = 4.dp), shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp), color = MaterialTheme.colorScheme.surfaceContainerLowest) {
            Box(Modifier.fillMaxSize()) {
                DiagramView(
                    set.sheets[index], DrawingStyle.byId(styleId),
                    images = state.photo?.let { mapOf("photo" to it) } ?: emptyMap(),
                    selected = state.ui.selected,
                    onSelect = { vm?.selectExact(it) },
                )
                Text(
                    "Pinch or double-tap to zoom · tap a part",
                    Modifier.align(Alignment.BottomCenter).padding(bottom = 20.dp)
                        .clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.9f))
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ArLaunch(t: app.unbuilt.model.Teardown, supported: Boolean, onAr: (Boolean) -> Unit) {
    val haptic = haptics()
    Column(Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        TeardownThumbnail(t, Modifier.size(220.dp), explode = 0.6)
        Spacer(Modifier.height(16.dp))
        Text("Inspect it in your space", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(8.dp))
        Text(
            "Place the teardown at real size on a table, pull it apart, and tap parts to highlight them. Or measure the real object first for more accurate numbers.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        Spacer(Modifier.height(20.dp))
        if (supported) {
            Button(onClick = { haptic(Haptic.CONFIRM); onAr(false) }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Rounded.ViewInAr, null); Spacer(Modifier.width(8.dp)); Text("Place in AR")
            }
            Spacer(Modifier.height(8.dp))
            FilledTonalButton(onClick = { haptic(Haptic.TAP); onAr(true) }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Rounded.Straighten, null); Spacer(Modifier.width(8.dp)); Text("Measure real size")
            }
        } else {
            Pill("AR isn't available on this device — the 3D tab has the same model", container = MaterialTheme.colorScheme.errorContainer, content = MaterialTheme.colorScheme.onErrorContainer)
        }
    }
}

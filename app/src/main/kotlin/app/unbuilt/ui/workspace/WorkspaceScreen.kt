package app.unbuilt.ui.workspace

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.Image
import app.unbuilt.data.Project
import app.unbuilt.data.db.Origin
import app.unbuilt.model.Category
import app.unbuilt.ui.components.CategoryUi
import app.unbuilt.ui.components.Pill
import app.unbuilt.ui.components.TeardownThumbnail
import app.unbuilt.ui.haptics.Haptic
import app.unbuilt.ui.haptics.haptics
import app.unbuilt.ui.theme.DataText
import app.unbuilt.ui.theme.LocalReduceMotion

enum class SyncBadge { LOCAL_ONLY, SIGNED_OUT, SYNCED, PENDING, SYNCING, ERROR }

data class WorkspaceState(
    val projects: List<Project> = emptyList(),
    val query: String = "",
    val category: Category? = null,
    val sync: SyncBadge = SyncBadge.LOCAL_ONLY,
    val pending: Int = 0,
    val hasClaudeKey: Boolean = false,
)

data class WorkspaceActions(
    val onQuery: (String) -> Unit = {},
    val onCategory: (Category?) -> Unit = {},
    val onOpen: (String) -> Unit = {},
    val onScan: () -> Unit = {},
    val onSettings: () -> Unit = {},
    val onAccount: () -> Unit = {},
    val onFavorite: (String) -> Unit = {},
    val onDuplicate: (String) -> Unit = {},
    val onRename: (String, String) -> Unit = { _, _ -> },
    val onDelete: (String) -> Unit = {},
    val loadThumb: (Project) -> android.graphics.Bitmap? = { null },
)

@Composable
fun WorkspaceScreen(state: WorkspaceState, actions: WorkspaceActions) {
    val haptic = haptics()
    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { haptic(Haptic.CONFIRM); actions.onScan() },
                icon = { Icon(Icons.Rounded.CameraAlt, null) },
                text = { Text("Scan anything") },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shape = RoundedCornerShape(20.dp),
            )
        },
    ) { pad ->
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 164.dp),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = pad.calculateTopPadding() + 8.dp, bottom = pad.calculateBottomPadding() + 96.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) { Header(state, actions) }
            item(span = { GridItemSpan(maxLineSpan) }) { SearchField(state.query, actions.onQuery) }
            item(span = { GridItemSpan(maxLineSpan) }) { CategoryRow(state.category, actions.onCategory) }
            if (state.projects.none { it.origin != Origin.SAMPLE } && state.query.isEmpty() && state.category == null) {
                item(span = { GridItemSpan(maxLineSpan) }) { ScanHero(state.hasClaudeKey, actions.onScan, actions.onSettings) }
            }
            if (state.projects.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        if (state.query.isNotEmpty()) "Nothing matches “${state.query}”." else "No projects in this category yet.",
                        Modifier.padding(vertical = 32.dp).fillMaxWidth(),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(state.projects, key = { it.id }) { p -> ProjectCard(p, actions) }
        }
    }
}

@Composable
private fun Header(state: WorkspaceState, actions: WorkspaceActions) {
    val haptic = haptics()
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Unbuilt", style = MaterialTheme.typography.headlineLarge, color = MaterialTheme.colorScheme.onSurface)
            Text("See inside anything", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        val (icon, desc) = when (state.sync) {
            SyncBadge.LOCAL_ONLY -> Icons.Rounded.CloudOff to "Cloud sync not set up"
            SyncBadge.SIGNED_OUT -> Icons.Rounded.Cloud to "Sign in to sync"
            SyncBadge.SYNCED -> Icons.Rounded.CloudDone to "All projects synced"
            SyncBadge.PENDING -> Icons.Rounded.CloudSync to "${state.pending} changes waiting to sync"
            SyncBadge.SYNCING -> Icons.Rounded.CloudSync to "Syncing"
            SyncBadge.ERROR -> Icons.Rounded.CloudOff to "Sync problem"
        }
        IconButton(onClick = { haptic(Haptic.TAP); actions.onAccount() }, modifier = Modifier.semantics { contentDescription = desc }) {
            Icon(icon, null, tint = if (state.sync == SyncBadge.ERROR) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
        }
        IconButton(onClick = { haptic(Haptic.TAP); actions.onSettings() }) {
            Icon(Icons.Rounded.Settings, "Settings", tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SearchField(query: String, onQuery: (String) -> Unit) {
    TextField(
        value = query, onValueChange = onQuery,
        modifier = Modifier.fillMaxWidth(),
        placeholder = { Text("Search projects, parts, materials") },
        leadingIcon = { Icon(Icons.Rounded.Search, null) },
        trailingIcon = {
            AnimatedVisibility(query.isNotEmpty(), enter = fadeIn(), exit = fadeOut()) {
                IconButton(onClick = { onQuery("") }) { Icon(Icons.Rounded.Close, "Clear search") }
            }
        },
        singleLine = true,
        shape = RoundedCornerShape(18.dp),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        colors = TextFieldDefaults.colors(
            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ),
    )
}

@Composable
private fun CategoryRow(selected: Category?, onSelect: (Category?) -> Unit) {
    val haptic = haptics()
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            FilterChip(selected == null, onClick = { haptic(Haptic.TICK); onSelect(null) }, label = { Text("All") }, shape = CircleShape)
        }
        items(Category.entries) { c ->
            FilterChip(
                selected == c,
                onClick = { haptic(Haptic.TICK); onSelect(if (selected == c) null else c) },
                label = { Text(CategoryUi.label(c)) },
                leadingIcon = { Icon(CategoryUi.icon(c), null, Modifier.size(FilterChipDefaults.IconSize)) },
                shape = CircleShape,
            )
        }
    }
}

/** First-run card: what the app does, with an animated scan line. */
@Composable
private fun ScanHero(hasKey: Boolean, onScan: () -> Unit, onSettings: () -> Unit) {
    val primary = MaterialTheme.colorScheme.primary
    val reduce = LocalReduceMotion.current
    val t = rememberInfiniteTransition(label = "scan")
    val sweep by t.animateFloat(0f, 1f, infiniteRepeatable(tween(2400, easing = LinearEasing), RepeatMode.Reverse), label = "sweep")
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Box(
            Modifier.drawBehind {
                // Blueprint grid with a sweeping scan line.
                val step = 22.dp.toPx()
                var x = 0f
                while (x < size.width) { drawLine(primary.copy(alpha = 0.08f), Offset(x, 0f), Offset(x, size.height)); x += step }
                var y = 0f
                while (y < size.height) { drawLine(primary.copy(alpha = 0.08f), Offset(0f, y), Offset(size.width, y)); y += step }
                val sy = (if (reduce) 0.5f else sweep) * size.height
                drawRect(Brush.verticalGradient(listOf(Color.Transparent, primary.copy(alpha = 0.22f)), startY = sy - 60.dp.toPx(), endY = sy), topLeft = Offset(0f, sy - 60.dp.toPx()), size = androidx.compose.ui.geometry.Size(size.width, 60.dp.toPx()))
                drawLine(primary.copy(alpha = 0.8f), Offset(0f, sy), Offset(size.width, sy), strokeWidth = 2.dp.toPx())
            },
        ) {
            Column(Modifier.padding(20.dp)) {
                Text("Point. Shoot. Unbuild.", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Photograph a gadget, animal, plant or vehicle. Unbuilt names its parts, draws a labelled cutaway, explodes it in 3D and pins it to the real thing in AR.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                )
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Pill("Cutaways", icon = Icons.Rounded.AutoAwesome, container = MaterialTheme.colorScheme.surface.copy(alpha = 0.6f), content = MaterialTheme.colorScheme.onSurface)
                    Pill("3D + AR", icon = Icons.Rounded.ViewInAr, container = MaterialTheme.colorScheme.surface.copy(alpha = 0.6f), content = MaterialTheme.colorScheme.onSurface)
                }
                if (!hasKey) {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "Scanning needs your Anthropic API key. The sample projects below work without one.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    TextButton(onClick = onSettings, contentPadding = PaddingValues(0.dp)) { Text("Add key in Settings") }
                } else {
                    Spacer(Modifier.height(8.dp))
                    TextButton(onClick = onScan, contentPadding = PaddingValues(0.dp)) { Text("Start a scan") }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ProjectCard(p: Project, actions: WorkspaceActions) {
    val haptic = haptics()
    var menu by remember { mutableStateOf(false) }
    var renaming by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    val thumb = remember(p.id, p.entity.updatedAt) { actions.loadThumb(p)?.asImageBitmap() }
    val desc = "${p.title}, ${CategoryUi.label(p.category)}, ${p.teardown.parts.size} parts"

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .semantics { contentDescription = desc }
            .combinedClickable(
                onClick = { haptic(Haptic.TAP); actions.onOpen(p.id) },
                onLongClick = { haptic(Haptic.LONG_PRESS); menu = true },
            ),
    ) {
        Column {
            Box(
                Modifier.fillMaxWidth().aspectRatio(1.05f).clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            ) {
                if (thumb != null) {
                    Image(thumb, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    // Small exploded inset so photos still show "what's inside".
                    Box(
                        Modifier.align(Alignment.BottomEnd).padding(8.dp).size(64.dp).clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.88f)),
                    ) { TeardownThumbnail(p.teardown, Modifier.fillMaxSize().padding(4.dp), outline = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)) }
                } else {
                    TeardownThumbnail(p.teardown, Modifier.fillMaxSize().padding(14.dp), outline = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f))
                }
                if (p.entity.favorite) {
                    Icon(Icons.Rounded.Star, "Favourite", Modifier.align(Alignment.TopEnd).padding(10.dp).size(18.dp), tint = Color(0xFFFFC53D))
                }
                if (p.origin == Origin.SAMPLE || p.isVariant) {
                    Pill(
                        if (p.isVariant) (p.entity.remixTheme ?: "Remix") else "Sample",
                        Modifier.align(Alignment.TopStart).padding(10.dp),
                        icon = if (p.isVariant) Icons.Rounded.AutoAwesome else null,
                        container = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f), content = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
            Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                Text(p.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(CategoryUi.icon(p.category), null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(4.dp))
                    Text(CategoryUi.label(p.category), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.weight(1f))
                    Text("${p.teardown.parts.size} parts", style = DataText.caption, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Medium)
                }
            }
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(
                text = { Text(if (p.entity.favorite) "Unfavourite" else "Favourite") },
                leadingIcon = { Icon(if (p.entity.favorite) Icons.Rounded.StarBorder else Icons.Rounded.Star, null) },
                onClick = { menu = false; haptic(Haptic.TOGGLE_ON); actions.onFavorite(p.id) },
            )
            DropdownMenuItem(text = { Text("Rename") }, leadingIcon = { Icon(Icons.Rounded.Edit, null) }, onClick = { menu = false; renaming = true })
            DropdownMenuItem(text = { Text("Duplicate") }, leadingIcon = { Icon(Icons.Rounded.ContentCopy, null) }, onClick = { menu = false; haptic(Haptic.CONFIRM); actions.onDuplicate(p.id) })
            DropdownMenuItem(
                text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                leadingIcon = { Icon(Icons.Rounded.Delete, null, tint = MaterialTheme.colorScheme.error) },
                onClick = { menu = false; confirmDelete = true },
            )
        }
    }

    if (renaming) {
        var name by rememberSaveable { mutableStateOf(p.title) }
        AlertDialog(
            onDismissRequest = { renaming = false },
            title = { Text("Rename project") },
            text = { OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("Name") }) },
            confirmButton = { TextButton(onClick = { renaming = false; haptic(Haptic.CONFIRM); actions.onRename(p.id, name) }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { renaming = false }) { Text("Cancel") } },
        )
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete “${p.title}”?") },
            text = { Text("It will be removed from this device and, if you sync, from your other devices.") },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; haptic(Haptic.REJECT); actions.onDelete(p.id) }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}

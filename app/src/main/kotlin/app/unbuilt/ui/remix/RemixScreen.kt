package app.unbuilt.ui.remix

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.IntrinsicSize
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.unbuilt.data.Project
import app.unbuilt.data.secure.SecretKind
import app.unbuilt.drawing.DrawingStyle
import app.unbuilt.ui.components.PillTabs
import app.unbuilt.ui.components.TeardownThumbnail
import app.unbuilt.ui.haptics.Haptic
import app.unbuilt.ui.haptics.haptics

data class RemixScreenState(
    val project: Project?,
    val tab: RemixTab,
    val previews: Map<String, Bitmap>,
    val keys: Set<SecretKind>,
    val concept: ConceptState,
    val art: ArtState,
    val existingArt: Bitmap?,
    val variants: List<Project>,
)

data class RemixActions(
    val onBack: () -> Unit,
    val onTab: (RemixTab) -> Unit,
    val onStyle: (String) -> Unit,
    val onRemix: (String) -> Unit,
    val onCancelRemix: () -> Unit,
    val onGenerate: (style: String, exploded: Boolean, useReference: Boolean, aspect: String) -> Unit,
    val onCancelArt: () -> Unit,
    val onSaveArt: () -> Unit,
    val onDiscardArt: () -> Unit,
    val onShareArt: (Bitmap?) -> Unit,
    val onOpen: (String) -> Unit,
    val onSettings: () -> Unit,
)

@Composable
fun RemixScreen(state: RemixScreenState, actions: RemixActions) {
    val haptic = haptics()
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Remix studio", style = MaterialTheme.typography.titleLarge)
                        state.project?.let { Text(it.title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    }
                },
                navigationIcon = { IconButton(onClick = { haptic(Haptic.TAP); actions.onBack() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } },
            )
        },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            PillTabs(RemixTab.entries, state.tab, { it.label }, actions.onTab, Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            AnimatedContent(state.tab, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "remixTab", modifier = Modifier.weight(1f)) { tab ->
                when (tab) {
                    RemixTab.STYLES -> StylesTab(state, actions)
                    RemixTab.CONCEPT -> ConceptTab(state, actions)
                    RemixTab.ART -> ArtTab(state, actions)
                }
            }
        }
    }
}

@Composable
private fun StylesTab(state: RemixScreenState, actions: RemixActions) {
    val haptic = haptics()
    val current = state.project?.entity?.styleId
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 168.dp),
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Text(
                "Restyle every drawing and export. Geometry and measurements stay the same.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        items(DrawingStyle.ALL, key = { it.id }) { s ->
            val selected = s.id == current
            val border by animateColorAsState(if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, label = "styleBorder")
            OutlinedCard(
                border = BorderStroke(if (selected) 2.dp else 1.dp, border),
                modifier = Modifier.selectable(selected, role = Role.RadioButton) { haptic(Haptic.TICK); actions.onStyle(s.id) },
            ) {
                Box(Modifier.fillMaxWidth().aspectRatio(1.414f).background(MaterialTheme.colorScheme.surfaceContainer)) {
                    state.previews[s.id]?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                        ?: CircularProgressIndicator(Modifier.align(Alignment.Center).size(24.dp), strokeWidth = 2.dp)
                    if (selected) Icon(Icons.Rounded.CheckCircle, "Selected", Modifier.align(Alignment.TopEnd).padding(8.dp), tint = MaterialTheme.colorScheme.primary)
                }
                Column(Modifier.padding(12.dp)) {
                    Text(s.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    if (s.description.isNotBlank()) Text(s.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ConceptTab(state: RemixScreenState, actions: RemixActions) {
    val haptic = haptics()
    var custom by rememberSaveable { mutableStateOf("") }
    val working = state.concept as? ConceptState.Working
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text(
            "Claude redesigns the teardown in a new theme and saves it as a variant: new parts, materials, flows and notes.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(12.dp))
        if (SecretKind.ANTHROPIC !in state.keys) {
            KeyNeeded("Concept remixes use your Anthropic key.", actions.onSettings)
            Spacer(Modifier.height(12.dp))
        }
        (state.concept as? ConceptState.Failed)?.let { f ->
            ErrorNote(f.message, f.keyProblem, actions.onSettings)
            Spacer(Modifier.height(12.dp))
        }
        if (working != null) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    val label = THEMES.firstOrNull { it.prompt == working.theme }?.name ?: "“${working.theme}”"
                    Text("Remixing as $label", style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        working.subject?.let { "$it${if (working.parts > 0) " · ${working.parts} parts" else ""}" } ?: "Claude is sketching ideas…",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(Modifier.height(10.dp))
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    TextButton(onClick = actions.onCancelRemix, modifier = Modifier.align(Alignment.End)) { Text("Cancel") }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
        val canRemix = working == null && SecretKind.ANTHROPIC in state.keys
        // Two equal columns that fill the width; cards in a row share the taller one's height.
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            THEMES.chunked(2).forEach { row ->
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { t ->
                        OutlinedCard(
                            onClick = { haptic(Haptic.CONFIRM); actions.onRemix(t.prompt) },
                            enabled = canRemix,
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                        ) {
                            Column(Modifier.padding(12.dp).alpha(if (canRemix) 1f else 0.45f)) {
                                Text(t.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                                Text(t.blurb, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        OutlinedTextField(
            custom, { custom = it.take(300) },
            label = { Text("Your own theme") },
            placeholder = { Text("e.g. built by bees, for a Mars colony, made of candy") },
            modifier = Modifier.fillMaxWidth(), minLines = 2,
        )
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = { haptic(Haptic.CONFIRM); actions.onRemix(custom) },
            enabled = custom.isNotBlank() && working == null && SecretKind.ANTHROPIC in state.keys,
            modifier = Modifier.fillMaxWidth(),
        ) { Icon(Icons.Rounded.AutoAwesome, null); Spacer(Modifier.width(8.dp)); Text("Remix with Claude") }

        if (state.variants.isNotEmpty()) {
            Spacer(Modifier.height(24.dp))
            Text("Variants", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            state.variants.forEach { v ->
                Card(onClick = { haptic(Haptic.TAP); actions.onOpen(v.id) }, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        TeardownThumbnail(v.teardown, Modifier.size(56.dp).clip(MaterialTheme.shapes.medium))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(v.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(v.entity.remixTheme.orEmpty(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ArtTab(state: RemixScreenState, actions: RemixActions) {
    val haptic = haptics()
    var style by rememberSaveable { mutableStateOf(ART_STYLES.first()) }
    var custom by rememberSaveable { mutableStateOf("") }
    var exploded by rememberSaveable { mutableStateOf(true) }
    val hasPhoto = state.project?.entity?.photoFile != null
    var useRef by rememberSaveable { mutableStateOf(true) }
    var aspect by rememberSaveable { mutableStateOf("4:3") }
    val hasKey = SecretKind.GEMINI in state.keys

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text(
            "Gemini paints the subject in a new style. The result is artwork, not a measured drawing.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(12.dp))
        if (!hasKey) { KeyNeeded("AI art uses your Google Gemini key.", actions.onSettings); Spacer(Modifier.height(12.dp)) }

        when (val a = state.art) {
            is ArtState.Ready -> ArtResult(a.bitmap, a.caption, a.saved, onSave = { haptic(Haptic.SUCCESS); actions.onSaveArt() }, onShare = { actions.onShareArt(null) }, onDiscard = actions.onDiscardArt)
            ArtState.Working -> Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text("Painting…", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(10.dp))
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    TextButton(onClick = actions.onCancelArt, modifier = Modifier.align(Alignment.End)) { Text("Cancel") }
                }
            }
            is ArtState.Failed -> ErrorNote(a.message, a.keyProblem, actions.onSettings)
            ArtState.Idle -> state.existingArt?.let { ArtResult(it, "Saved artwork", saved = true, onSave = {}, onShare = { actions.onShareArt(it) }, onDiscard = null) }
        }
        Spacer(Modifier.height(16.dp))

        Text("Style", style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ART_STYLES.forEach { s ->
                FilterChip(selected = custom.isBlank() && style == s, onClick = { haptic(Haptic.TICK); style = s; custom = "" }, label = { Text(s) })
            }
        }
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(custom, { custom = it.take(200) }, label = { Text("Or describe a style") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        Spacer(Modifier.height(16.dp))

        Text("View", style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(8.dp))
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            SegmentedButton(exploded, { haptic(Haptic.TICK); exploded = true }, SegmentedButtonDefaults.itemShape(0, 2)) { Text("Exploded") }
            SegmentedButton(!exploded, { haptic(Haptic.TICK); exploded = false }, SegmentedButtonDefaults.itemShape(1, 2)) { Text("Cutaway") }
        }
        Spacer(Modifier.height(12.dp))
        Text("Aspect ratio", style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ASPECTS.forEach { r -> FilterChip(selected = aspect == r, onClick = { haptic(Haptic.TICK); aspect = r }, label = { Text(r) }) }
        }
        if (hasPhoto) {
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Use my photo as reference", style = MaterialTheme.typography.bodyLarge)
                    Text("Sends the photo to Google with the prompt", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(useRef, { haptic(if (it) Haptic.TOGGLE_ON else Haptic.TOGGLE_OFF); useRef = it })
            }
        }
        Spacer(Modifier.height(16.dp))
        Button(
            onClick = { haptic(Haptic.CONFIRM); actions.onGenerate(custom.ifBlank { style }, exploded, hasPhoto && useRef, aspect) },
            enabled = hasKey && state.art != ArtState.Working,
            modifier = Modifier.fillMaxWidth(),
        ) { Icon(Icons.Rounded.AutoAwesome, null); Spacer(Modifier.width(8.dp)); Text("Generate art") }
    }
}

@Composable
private fun ArtResult(bitmap: Bitmap, caption: String, saved: Boolean, onSave: () -> Unit, onShare: () -> Unit, onDiscard: (() -> Unit)?) {
    Card(Modifier.fillMaxWidth()) {
        Image(
            bitmap.asImageBitmap(), caption.ifBlank { "Generated artwork" },
            Modifier.fillMaxWidth().aspectRatio(bitmap.width.toFloat() / bitmap.height.coerceAtLeast(1)),
            contentScale = ContentScale.Fit,
        )
        Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), verticalAlignment = Alignment.CenterVertically) {
            onDiscard?.let { TextButton(onClick = it) { Text("Discard") } }
            OutlinedButton(onClick = onShare) { Icon(Icons.Rounded.Share, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Share") }
            if (!saved) Button(onClick = onSave) { Text("Save to project") }
            else Text("Saved", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(horizontal = 8.dp))
        }
    }
}

@Composable
private fun KeyNeeded(text: String, onSettings: () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Key, null, tint = MaterialTheme.colorScheme.onTertiaryContainer)
            Spacer(Modifier.width(10.dp))
            Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onTertiaryContainer)
            TextButton(onClick = onSettings) { Text("Settings") }
        }
    }
}

@Composable
private fun ErrorNote(message: String, keyProblem: Boolean, onSettings: () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(message, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onErrorContainer)
            if (keyProblem) TextButton(onClick = onSettings) { Text("Settings") }
        }
    }
}

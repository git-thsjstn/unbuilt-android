package app.unbuilt.ui.settings

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Colorize
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.unbuilt.BuildConfig
import app.unbuilt.data.secure.SecretKind
import app.unbuilt.data.settings.Accent
import app.unbuilt.data.settings.AnalysisDepth
import app.unbuilt.data.settings.AppSettings
import app.unbuilt.data.settings.ClaudeModel
import app.unbuilt.data.settings.ContrastLevel
import app.unbuilt.data.settings.HapticLevel
import app.unbuilt.data.settings.ThemeMode
import app.unbuilt.drawing.DrawingStyle
import app.unbuilt.drawing.Paper
import app.unbuilt.drawing.Projection
import app.unbuilt.model.LengthUnit
import app.unbuilt.ui.components.SectionLabel
import app.unbuilt.ui.components.ValueSlider
import app.unbuilt.ui.haptics.Haptic
import app.unbuilt.ui.haptics.haptics
import app.unbuilt.ui.theme.DataText
import app.unbuilt.ui.theme.LocalExtendedColors
import app.unbuilt.ui.theme.Tonal

data class KeyUiState(val present: Boolean = false, val masked: String = "", val testing: Boolean = false, val result: String? = null, val ok: Boolean? = null)

data class SettingsUiState(
    val settings: AppSettings = AppSettings(),
    val keys: Map<SecretKind, KeyUiState> = emptyMap(),
)

class SettingsActions(
    val update: ((AppSettings) -> AppSettings) -> Unit = {},
    val saveKey: (SecretKind, String) -> Unit = { _, _ -> },
    val clearKey: (SecretKind) -> Unit = {},
    val testKey: (SecretKind) -> Unit = {},
    val onAccount: () -> Unit = {},
    val onBack: () -> Unit = {},
)

@Composable
fun SettingsScreen(state: SettingsUiState, actions: SettingsActions) {
    val s = state.settings
    val haptic = haptics()
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())
    fun set(f: (AppSettings) -> AppSettings) = actions.update(f)

    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            LargeTopAppBar(
                title = { Text("Settings") },
                navigationIcon = { IconButton(onClick = actions.onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } },
                scrollBehavior = scroll,
            )
        },
    ) { pad ->
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = pad.calculateTopPadding(), bottom = pad.calculateBottomPadding() + 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Group("Appearance") {
                    Label("Theme")
                    Segmented(ThemeMode.entries, s.themeMode, { it.label }) { m -> haptic(Haptic.TICK); set { it.copy(themeMode = m) } }
                    Spacer(Modifier.height(16.dp))
                    Label("Accent")
                    AccentPicker(s, enabled = !s.dynamicColor) { a, seed -> haptic(Haptic.TICK); set { it.copy(accent = a, customSeed = seed ?: it.customSeed) } }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        SwitchRow("Wallpaper colours", "Use Material You colours from your wallpaper", s.dynamicColor) { v -> haptic(if (v) Haptic.TOGGLE_ON else Haptic.TOGGLE_OFF); set { it.copy(dynamicColor = v) } }
                    }
                    Spacer(Modifier.height(8.dp))
                    Label("Contrast")
                    Segmented(ContrastLevel.entries, s.contrast, { it.label }) { c -> haptic(Haptic.TICK); set { it.copy(contrast = c) } }
                    SwitchRow("Reduce motion", "Replace springs and sweeps with simple fades", s.reduceMotion) { v -> haptic(if (v) Haptic.TOGGLE_ON else Haptic.TOGGLE_OFF); set { it.copy(reduceMotion = v) } }
                }
            }
            item {
                Group("Touch feedback") {
                    Label("Haptic intensity")
                    Segmented(HapticLevel.entries, s.haptics, { it.label }) { h -> set { it.copy(haptics = h) } }
                    Text(
                        "Detents on sliders, a click when a part snaps into focus and a firm tap on capture.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
            item {
                Group("AI") {
                    KeyEditor(SecretKind.ANTHROPIC, "sk-ant-…", "Used to identify objects and generate teardowns. Get one at console.anthropic.com.", state.keys[SecretKind.ANTHROPIC] ?: KeyUiState(), actions)
                    Spacer(Modifier.height(12.dp))
                    Label("Claude model")
                    ClaudeModel.entries.forEach { m ->
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                                .selectable(s.claudeModel == m.id, role = Role.RadioButton) { haptic(Haptic.TICK); set { it.copy(claudeModel = m.id) } }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = s.claudeModel == m.id, onClick = null)
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text(m.label, style = MaterialTheme.typography.bodyLarge)
                                Text(m.blurb, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Label("Analysis depth")
                    Segmented(AnalysisDepth.entries, s.depth, { it.label }) { d -> haptic(Haptic.TICK); set { it.copy(depth = d) } }
                    Text("Deeper analysis finds more parts but takes longer and uses more tokens.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
                    Spacer(Modifier.height(16.dp))
                    KeyEditor(SecretKind.GEMINI, "AIza…", "Optional. Powers AI art remixes. Get one at aistudio.google.com.", state.keys[SecretKind.GEMINI] ?: KeyUiState(), actions)
                    Spacer(Modifier.height(8.dp))
                    var model by rememberSaveable(s.geminiModel) { mutableStateOf(s.geminiModel) }
                    OutlinedTextField(
                        model, { model = it }, Modifier.fillMaxWidth(), singleLine = true,
                        label = { Text("Gemini image model") },
                        supportingText = { Text("Default: ${AppSettings.DEFAULT_GEMINI_IMAGE_MODEL}") },
                        trailingIcon = {
                            if (model != s.geminiModel) IconButton(onClick = { haptic(Haptic.CONFIRM); set { it.copy(geminiModel = model.ifBlank { AppSettings.DEFAULT_GEMINI_IMAGE_MODEL }) } }) { Icon(Icons.Rounded.Check, "Save model") }
                        },
                    )
                }
            }
            item {
                Group("Drawings") {
                    Label("Units")
                    Segmented(LengthUnit.entries, s.unit, { if (it == LengthUnit.MM) "Millimetres" else "Inches" }) { u -> haptic(Haptic.TICK); set { it.copy(unit = u) } }
                    Spacer(Modifier.height(12.dp))
                    Label("Projection")
                    Segmented(Projection.entries, s.projection, { it.label }) { p -> haptic(Haptic.TICK); set { it.copy(projection = p) } }
                    Text("Third angle is usual in North America, first angle in Europe and most of Asia.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
                    Spacer(Modifier.height(12.dp))
                    Label("Paper")
                    Segmented(Paper.entries, s.paper, { it.label }) { p -> haptic(Haptic.TICK); set { it.copy(paper = p) } }
                    Spacer(Modifier.height(12.dp))
                    Label("Default style")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DrawingStyle.ALL.forEach { st ->
                            FilterChip(s.drawingStyleId == st.id, onClick = { haptic(Haptic.TICK); set { it.copy(drawingStyleId = st.id) } }, label = { Text(st.name) })
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    var author by rememberSaveable(s.author) { mutableStateOf(s.author) }
                    OutlinedTextField(
                        author, { author = it }, Modifier.fillMaxWidth(), singleLine = true,
                        label = { Text("“Drawn by” on title blocks") },
                        trailingIcon = { if (author != s.author) IconButton(onClick = { set { it.copy(author = author.trim()) } }) { Icon(Icons.Rounded.Check, "Save name") } },
                    )
                }
            }
            item {
                Group("Cloud sync") {
                    ListRow("Account & sync", "Sign in to sync projects across your devices", onClick = actions.onAccount)
                    SwitchRow("Sync automatically", "After changes and every few hours", s.autoSync) { v -> set { it.copy(autoSync = v) } }
                    SwitchRow("Only on Wi-Fi", "Photos and art can be large", s.syncOnWifiOnly) { v -> set { it.copy(syncOnWifiOnly = v) } }
                    var advanced by rememberSaveable { mutableStateOf(false) }
                    TextButton(onClick = { advanced = !advanced }) {
                        Text("Server settings")
                        Icon(if (advanced) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null)
                    }
                    AnimatedVisibility(advanced) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Leave blank to use the values this build was made with.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            CommitField("Supabase URL", s.supabaseUrl, BuildConfig.SUPABASE_URL) { v -> set { it.copy(supabaseUrl = v) } }
                            CommitField("Supabase anon key", s.supabaseAnonKey, BuildConfig.SUPABASE_ANON_KEY.take(12).let { if (it.isEmpty()) "" else "$it…" }) { v -> set { it.copy(supabaseAnonKey = v) } }
                            CommitField("Google web client ID", s.googleWebClientId, BuildConfig.GOOGLE_WEB_CLIENT_ID) { v -> set { it.copy(googleWebClientId = v) } }
                        }
                    }
                }
            }
            item {
                Group("About") {
                    Text("Unbuilt ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Teardowns are generated by AI from a photo, for fun and creative exploration. Overall size can be measured in AR; internal parts are scaled estimates. " +
                            "Every dimension is tagged with its source and tolerance. Drawings follow ISO conventions but are reference only — not certified for manufacture or compliance.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text("API keys are encrypted with the Android Keystore, stay on this device and are never synced.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun Group(title: String, content: @Composable () -> Unit) {
    Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            SectionLabel(title, Modifier.padding(bottom = 4.dp))
            content()
        }
    }
}

@Composable
private fun Label(text: String) = Text(text, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(bottom = 8.dp))

@Composable
private fun <T> Segmented(options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        options.forEachIndexed { i, o ->
            SegmentedButton(
                selected = o == selected, onClick = { onSelect(o) },
                shape = SegmentedButtonDefaults.itemShape(i, options.size),
                label = { Text(label(o), maxLines = 1, style = MaterialTheme.typography.labelMedium) },
            )
        }
    }
}

@Composable
private fun SwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(role = Role.Switch) { onChange(!checked) }.padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun ListRow(title: String, subtitle: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun CommitField(label: String, value: String, placeholder: String, onCommit: (String) -> Unit) {
    var text by rememberSaveable(value) { mutableStateOf(value) }
    OutlinedTextField(
        text, { text = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(label) },
        placeholder = { if (placeholder.isNotEmpty()) Text(placeholder, maxLines = 1) },
        trailingIcon = { if (text != value) IconButton(onClick = { onCommit(text.trim()) }) { Icon(Icons.Rounded.Check, "Save") } },
    )
}

@Composable
private fun KeyEditor(kind: SecretKind, hint: String, help: String, state: KeyUiState, actions: SettingsActions) {
    val haptic = haptics()
    var editing by rememberSaveable(kind, state.present) { mutableStateOf(!state.present) }
    val field = rememberTextFieldState()
    var reveal by remember { mutableStateOf(false) }
    val ext = LocalExtendedColors.current
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Key, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(kind.label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            if (state.present && !editing) Text(state.masked, style = DataText.caption, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(help, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 6.dp))
        if (editing) {
            OutlinedSecureTextField(
                state = field, modifier = Modifier.fillMaxWidth(),
                placeholder = { Text(hint) },
                textObfuscationMode = if (reveal) TextObfuscationMode.Visible else TextObfuscationMode.RevealLastTyped,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                trailingIcon = { IconButton(onClick = { reveal = !reveal }) { Icon(if (reveal) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, if (reveal) "Hide key" else "Show key") } },
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                FilledTonalButton(enabled = field.text.isNotBlank(), onClick = {
                    haptic(Haptic.CONFIRM); actions.saveKey(kind, field.text.toString()); field.clearText(); editing = false
                }) { Text("Save & test") }
                if (state.present) TextButton(onClick = { editing = false; field.clearText() }) { Text("Cancel") }
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(enabled = !state.testing, onClick = { haptic(Haptic.TAP); actions.testKey(kind) }) { Text(if (state.testing) "Testing…" else "Test") }
                OutlinedButton(onClick = { editing = true }) { Text("Replace") }
                TextButton(onClick = { haptic(Haptic.REJECT); actions.clearKey(kind) }) { Text("Remove", color = MaterialTheme.colorScheme.error) }
            }
        }
        state.result?.let { msg ->
            Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                val ok = state.ok == true
                Icon(if (ok) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline, null, Modifier.size(16.dp), tint = if (ok) ext.success else MaterialTheme.colorScheme.error)
                Spacer(Modifier.width(6.dp))
                Text(msg, style = MaterialTheme.typography.bodySmall, color = if (ok) ext.success else MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun AccentPicker(s: AppSettings, enabled: Boolean, onPick: (Accent, Int?) -> Unit) {
    var custom by remember { mutableStateOf(false) }
    val dark = LocalExtendedColors.current.isDark
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Accent.entries.forEach { a ->
            val seed = if (a == Accent.CUSTOM) s.customSeed else a.seed
            val swatch = remember(seed, dark, a) { Tonal.scheme(seed, dark, mono = a == Accent.MONO).primary }
            val selected = s.accent == a
            val ring by animateDpAsState(if (selected) 3.dp else 0.dp, label = "ring")
            Box(
                Modifier.size(40.dp).clip(CircleShape)
                    .border(ring, MaterialTheme.colorScheme.onSurface, CircleShape)
                    .padding(if (selected) 5.dp else 0.dp).clip(CircleShape)
                    .background(if (enabled) swatch else swatch.copy(alpha = 0.35f))
                    .semantics { contentDescription = "${a.label} accent" + if (selected) ", selected" else "" }
                    .clickable(enabled = enabled, role = Role.RadioButton) { if (a == Accent.CUSTOM) custom = true else onPick(a, null) },
                contentAlignment = Alignment.Center,
            ) {
                if (a == Accent.CUSTOM) Icon(Icons.Rounded.Colorize, null, tint = MaterialTheme.colorScheme.contentColorFor(swatch), modifier = Modifier.size(18.dp))
                else if (selected) Icon(Icons.Rounded.Check, null, tint = MaterialTheme.colorScheme.contentColorFor(swatch), modifier = Modifier.size(18.dp))
            }
        }
    }
    if (custom) SeedPicker(s.customSeed, onDismiss = { custom = false }) { seed -> custom = false; onPick(Accent.CUSTOM, seed) }
}

private fun androidx.compose.material3.ColorScheme.contentColorFor(bg: Color): Color =
    if (Tonal.contrast(bg, Color.White) >= Tonal.contrast(bg, Color.Black)) Color.White else Color.Black

/** Hue + vividness picker with a live preview of the generated palette. */
@Composable
private fun SeedPicker(initial: Int, onDismiss: () -> Unit, onPick: (Int) -> Unit) {
    val start = remember(initial) { Tonal.seedLch(initial) }
    var hue by remember { mutableFloatStateOf(start.h.toFloat()) }
    var vivid by remember { mutableFloatStateOf(start.c.toFloat().coerceIn(0.04f, 0.3f)) }
    val dark = LocalExtendedColors.current.isDark
    val seed = Tonal.fromTone(55.0, vivid.toDouble(), hue.toDouble())
    val preview = remember(seed, dark) { Tonal.scheme(seed.toArgb(), dark) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Custom accent") },
        text = {
            Column {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(preview.primary, preview.primaryContainer, preview.secondaryContainer, preview.tertiary, preview.surfaceContainerHigh).forEach {
                        Box(Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(it))
                    }
                }
                Spacer(Modifier.height(16.dp))
                Text("Hue", style = MaterialTheme.typography.labelLarge)
                ValueSlider(hue, { hue = it }, valueRange = 0f..359f)
                Text("Vividness", style = MaterialTheme.typography.labelLarge)
                ValueSlider(vivid, { vivid = it }, valueRange = 0.04f..0.3f)
            }
        },
        confirmButton = { TextButton(onClick = { onPick(seed.toArgb()) }) { Text("Use colour") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

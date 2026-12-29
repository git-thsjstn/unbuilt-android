package app.unbuilt.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.LocalFlorist
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Pets
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.unbuilt.model.Category
import app.unbuilt.model.MeasureSource
import app.unbuilt.ui.theme.DataText
import app.unbuilt.ui.theme.LocalExtendedColors

object CategoryUi {
    fun icon(c: Category): ImageVector = when (c) {
        Category.TECH -> Icons.Rounded.Memory
        Category.ANIMAL -> Icons.Rounded.Pets
        Category.PLANT -> Icons.Rounded.LocalFlorist
        Category.VEHICLE -> Icons.Rounded.DirectionsCar
        Category.OBJECT -> Icons.Rounded.Category
    }

    fun label(c: Category): String = when (c) {
        Category.TECH -> "Tech"
        Category.ANIMAL -> "Animal"
        Category.PLANT -> "Plant"
        Category.VEHICLE -> "Vehicle"
        Category.OBJECT -> "Object"
    }
}

/** Small pill with an icon, used for categories and statuses. */
@Composable
fun Pill(text: String, modifier: Modifier = Modifier, icon: ImageVector? = null, container: Color = MaterialTheme.colorScheme.secondaryContainer, content: Color = MaterialTheme.colorScheme.onSecondaryContainer) {
    Row(
        modifier.clip(CircleShape).background(container).padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, Modifier.size(13.dp), tint = content)
            Spacer(Modifier.width(4.dp))
        }
        Text(text, style = MaterialTheme.typography.labelSmall, color = content, maxLines = 1)
    }
}

/** Where a number came from, so users never mistake an estimate for a measurement. */
@Composable
fun SourceBadge(source: MeasureSource, modifier: Modifier = Modifier, tolerancePct: Double? = null) {
    val c = LocalExtendedColors.current.forSource(source)
    val label = when (source) {
        MeasureSource.AR_MEASURED -> "AR"
        MeasureSource.USER -> "USER"
        MeasureSource.AI_ESTIMATE -> "EST"
    }
    val long = when (source) {
        MeasureSource.AR_MEASURED -> "Measured in AR"
        MeasureSource.USER -> "Entered by you"
        MeasureSource.AI_ESTIMATE -> "AI estimate"
    }
    Row(
        modifier
            .semantics { contentDescription = long + (tolerancePct?.let { ", plus or minus ${it.toInt()} percent" } ?: "") }
            .clip(RoundedCornerShape(5.dp))
            .border(1.dp, c.copy(alpha = 0.6f), RoundedCornerShape(5.dp))
            .background(c.copy(alpha = 0.10f))
            .padding(horizontal = 5.dp, vertical = 1.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = DataText.caption, color = c, fontWeight = FontWeight.Bold)
        if (tolerancePct != null) {
            Spacer(Modifier.width(4.dp))
            Text("±${tolerancePct.toInt()}%", style = DataText.caption, color = c)
        }
    }
}

/** A labelled value in monospace, e.g. "WIDTH  44 mm". */
@Composable
fun DataField(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    // Numbers get the tabular monospace face; words read better in the body face.
    mono: Boolean = value.any { it.isDigit() },
    trailing: @Composable RowScope.() -> Unit = {},
) {
    Column(modifier) {
        Text(label.uppercase(), style = DataText.caption, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(value, style = if (mono) DataText.value else MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            trailing()
        }
    }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(), modifier.padding(top = 8.dp, bottom = 6.dp),
        style = DataText.caption, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold,
    )
}

/** Confidence meter: five segments, filled by confidence. */
@Composable
fun ConfidenceMeter(confidence: Double, modifier: Modifier = Modifier) {
    val filled = (confidence.coerceIn(0.0, 1.0) * 5).let { kotlin.math.round(it).toInt() }
    Row(modifier.semantics { contentDescription = "Confidence ${(confidence * 100).toInt()} percent" }, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        repeat(5) { i ->
            val target = if (i < filled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
            val col by animateColorAsState(target, label = "conf")
            Box(Modifier.size(width = 8.dp, height = 4.dp).clip(RoundedCornerShape(2.dp)).background(col))
        }
    }
}

fun hexColor(hex: String, fallback: Color = Color.Gray): Color = runCatching {
    Color(android.graphics.Color.parseColor(if (hex.startsWith("#")) hex else "#$hex"))
}.getOrDefault(fallback)

/** Slider wrapper over the state-based Material 3 API that keeps a plain value/callback shape. */
@Composable
fun ValueSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    enabled: Boolean = true,
    onValueChangeFinished: (() -> Unit)? = null,
) {
    val state = androidx.compose.runtime.remember(valueRange, steps) {
        androidx.compose.material3.SliderState(value, steps, valueRange)
    }
    androidx.compose.runtime.SideEffect { if (state.value != value) state.value = value }
    androidx.compose.material3.Slider(
        state = state,
        onValueChange = { state.value = it; onValueChange(it) },
        modifier = modifier,
        enabled = enabled,
        onValueChangeFinished = onValueChangeFinished,
    )
}

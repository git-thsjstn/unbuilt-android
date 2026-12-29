package app.unbuilt.ui.capture

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.RectF
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.mlkit.vision.MlKitAnalyzer
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateRectAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.NoPhotography
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.unbuilt.model.Category
import app.unbuilt.model.Envelope
import app.unbuilt.model.Units
import app.unbuilt.ui.components.CategoryUi
import app.unbuilt.ui.haptics.Haptic
import app.unbuilt.ui.haptics.haptics
import app.unbuilt.ui.theme.LocalReduceMotion
import com.google.mlkit.vision.objects.ObjectDetection
import com.google.mlkit.vision.objects.defaults.ObjectDetectorOptions
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

data class CaptureActions(
    val onBack: () -> Unit,
    val onCaptured: (file: File, hint: String?) -> Unit,
    val onMeasure: () -> Unit,
    val onClearMeasure: () -> Unit,
)

/** A detected object in preview-view pixels plus ML Kit's coarse label, if any. */
private data class Framing(val box: RectF, val label: String?)

/**
 * Camera with a live object-framing box. ML Kit only frames the subject and
 * nudges the category hint; identification happens later with Claude.
 */
@Composable
fun CaptureScreen(measured: Envelope?, arSupported: Boolean, actions: CaptureActions) {
    val context = LocalContext.current
    val haptic = haptics()
    val scope = rememberCoroutineScope()
    val camera = remember { CameraHandle() }

    var granted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    var askedOnce by remember { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        granted = ok; askedOnce = true
    }
    LaunchedEffect(Unit) { if (!granted) permission.launch(Manifest.permission.CAMERA) }

    var category by remember { mutableStateOf<Category?>(null) }
    var note by remember { mutableStateOf("") }
    var editingNote by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    fun hint(): String? = listOfNotNull(category?.let { CategoryUi.label(it) }, note.trim().ifEmpty { null })
        .joinToString(": ").ifEmpty { null }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri != null) scope.launch {
            busy = true
            runCatching { Captures.copyFrom(context, uri) }
                .onSuccess { haptic(Haptic.CONFIRM); actions.onCaptured(it, hint()) }
                .onFailure { haptic(Haptic.REJECT); error = it.message ?: "Couldn't open that image" }
            busy = false
        }
    }
    fun pickFromGallery() = picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (granted) {
            CameraLayer(
                handle = camera,
                busy = busy,
                onBusy = { busy = it },
                onLabel = { label ->
                    // A coarse ML Kit "Plant" label pre-selects the matching hint, once.
                    if (category == null && label == "Plant") category = Category.PLANT
                },
                onCaptured = { file -> actions.onCaptured(file, hint()) },
                onError = { error = it },
            )
        } else {
            NoCamera(askedOnce, onAllow = { permission.launch(Manifest.permission.CAMERA) }, onGallery = ::pickFromGallery)
        }

        // Top bar
        Row(
            Modifier.fillMaxWidth().systemBarsPadding().padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GlassIconButton(Icons.AutoMirrored.Rounded.ArrowBack, "Back") { haptic(Haptic.TAP); actions.onBack() }
            Spacer(Modifier.weight(1f))
            if (arSupported || measured != null) MeasureChip(camera, measured, onMeasure = { haptic(Haptic.TAP); actions.onMeasure() }, onClear = actions.onClearMeasure)
        }

        // Bottom controls
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().systemBarsPadding()
                .background(Color.Black.copy(alpha = 0.35f)).padding(top = 10.dp, bottom = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            HintChips(category, note, onCategory = { haptic(Haptic.TICK); category = if (category == it) null else it }, onEditNote = { editingNote = true })
            Spacer(Modifier.height(14.dp))
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 28.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlassIconButton(Icons.Rounded.PhotoLibrary, "Choose from gallery", size = 52) { haptic(Haptic.TAP); pickFromGallery() }
                if (granted) ShutterHost(camera, busy) else Spacer(Modifier.size(78.dp))
                if (granted) CameraFlipHost(camera) else Spacer(Modifier.size(52.dp))
            }
            Spacer(Modifier.height(8.dp))
            Text(
                if (granted) "Fill the frame with one thing. Pinch to zoom, tap to focus." else "Pick a photo to analyse",
                style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.75f),
            )
        }
    }

    if (editingNote) NoteDialog(note, onDone = { note = it; editingNote = false }, onDismiss = { editingNote = false })
    error?.let { msg ->
        AlertDialog(
            onDismissRequest = { error = null },
            confirmButton = { TextButton(onClick = { error = null }) { Text("OK") } },
            title = { Text("Couldn't use that photo") },
            text = { Text(msg) },
        )
    }
}

/**
 * Shares the bound camera between the preview and the buttons in the top and
 * bottom bars, which live outside the preview's layout.
 */
private class CameraHandle {
    var controller: LifecycleCameraController? = null
    var takePicture: (() -> Unit)? = null
}

@Composable
private fun CameraLayer(
    handle: CameraHandle,
    busy: Boolean,
    onBusy: (Boolean) -> Unit,
    onLabel: (String?) -> Unit,
    onCaptured: (File) -> Unit,
    onError: (String) -> Unit,
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current
    val haptic = haptics()
    val reduce = LocalReduceMotion.current
    val density = LocalDensity.current
    // The camera callbacks outlive recompositions; read the latest values through these.
    val isBusy by rememberUpdatedState(busy)
    val setBusy by rememberUpdatedState(onBusy)
    val labelCb by rememberUpdatedState(onLabel)
    val capturedCb by rememberUpdatedState(onCaptured)
    val errorCb by rememberUpdatedState(onError)
    var framing by remember { mutableStateOf<Framing?>(null) }
    var viewSize by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
    var flash by remember { mutableStateOf(false) }

    val detector = remember {
        ObjectDetection.getClient(
            ObjectDetectorOptions.Builder()
                .setDetectorMode(ObjectDetectorOptions.STREAM_MODE)
                .enableClassification()
                .build(),
        )
    }
    val controller = remember {
        LifecycleCameraController(context).apply {
            setEnabledUseCases(CameraController.IMAGE_CAPTURE or CameraController.IMAGE_ANALYSIS)
            imageCaptureMode = ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY
            imageAnalysisBackpressureStrategy = ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST
        }
    }

    DisposableEffect(lifecycle) {
        val exec = ContextCompat.getMainExecutor(context)
        controller.setImageAnalysisAnalyzer(
            exec,
            MlKitAnalyzer(listOf(detector), ImageAnalysis.COORDINATE_SYSTEM_VIEW_REFERENCED, exec) { result ->
                val objs = result.getValue(detector).orEmpty()
                val best = objs.maxByOrNull { it.boundingBox.width() * it.boundingBox.height() }
                val wasEmpty = framing == null
                framing = best?.let { o -> Framing(RectF(o.boundingBox), o.labels.maxByOrNull { it.confidence }?.text) }
                if (wasEmpty && framing != null) haptic(Haptic.TICK)
                labelCb(framing?.label)
            },
        )
        controller.bindToLifecycle(lifecycle)
        handle.controller = controller
        handle.takePicture = {
            if (!isBusy) {
                setBusy(true)
                haptic(Haptic.SHUTTER)
                flash = true
                val file = Captures.newFile(context)
                controller.takePicture(
                    ImageCapture.OutputFileOptions.Builder(file).build(),
                    exec,
                    object : ImageCapture.OnImageSavedCallback {
                        override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                            setBusy(false); capturedCb(file)
                        }
                        override fun onError(e: ImageCaptureException) {
                            setBusy(false); haptic(Haptic.REJECT); errorCb(e.message ?: "The camera couldn't take a photo")
                        }
                    },
                )
            }
        }
        onDispose {
            controller.clearImageAnalysisAnalyzer()
            controller.unbind()
            detector.close()
            handle.controller = null
            handle.takePicture = null
        }
    }

    LaunchedEffect(flash) { if (flash) { delay(120); flash = false } }

    Box(Modifier.fillMaxSize().onSizeChanged { viewSize = it }) {
        AndroidView(
            modifier = Modifier.fillMaxSize().semantics { contentDescription = "Camera preview" },
            factory = { ctx ->
                PreviewView(ctx).apply {
                    scaleType = PreviewView.ScaleType.FILL_CENTER
                    implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                    this.controller = controller
                }
            },
        )

        // Framing brackets: follow the detected object, or rest as a centred reticle.
        val w = viewSize.width.toFloat(); val h = viewSize.height.toFloat()
        val fallback = if (w > 0) {
            val side = minOf(w, h) * 0.62f
            Rect(Offset((w - side) / 2, (h - side) / 2 - h * 0.04f), androidx.compose.ui.geometry.Size(side, side))
        } else Rect.Zero
        val target = framing?.box?.let { Rect(it.left, it.top, it.right, it.bottom) } ?: fallback
        val rect by animateRectAsState(target, if (reduce) tween(0) else tween(160), label = "frame")
        val locked = framing != null
        val accent = MaterialTheme.colorScheme.primary
        Canvas(Modifier.fillMaxSize()) {
            if (rect.width <= 0f) return@Canvas
            val c = if (locked) accent else Color.White.copy(alpha = 0.7f)
            val len = minOf(rect.width, rect.height) * 0.18f
            val sw = 3.dp.toPx()
            fun corner(x: Float, y: Float, dx: Float, dy: Float) {
                drawLine(c, Offset(x, y), Offset(x + dx * len, y), sw, StrokeCap.Round)
                drawLine(c, Offset(x, y), Offset(x, y + dy * len), sw, StrokeCap.Round)
            }
            corner(rect.left, rect.top, 1f, 1f); corner(rect.right, rect.top, -1f, 1f)
            corner(rect.left, rect.bottom, 1f, -1f); corner(rect.right, rect.bottom, -1f, -1f)
            if (locked) drawRoundRect(accent.copy(alpha = 0.08f), rect.topLeft, rect.size, androidx.compose.ui.geometry.CornerRadius(12.dp.toPx()))
            else drawCircle(c.copy(alpha = 0.6f), 4.dp.toPx(), rect.center, style = Stroke(1.5.dp.toPx()))
        }
        framing?.label?.let { label ->
            Surface(
                color = MaterialTheme.colorScheme.primary, shape = RoundedCornerShape(8.dp),
                modifier = with(density) { Modifier.padding(start = rect.left.toDp(), top = (rect.top.toDp() - 30.dp).coerceAtLeast(0.dp)) },
            ) {
                Text(label, Modifier.padding(horizontal = 8.dp, vertical = 3.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimary)
            }
        }
        AnimatedVisibility(flash, enter = fadeIn(tween(30)), exit = fadeOut(tween(160))) {
            Box(Modifier.fillMaxSize().background(Color.White.copy(alpha = 0.85f)))
        }
    }
}

@Composable
private fun ShutterHost(handle: CameraHandle, busy: Boolean) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed || busy) 0.88f else 1f, label = "shutter")
    val ring = MaterialTheme.colorScheme.primary
    Box(
        Modifier.size(78.dp).scale(scale).clip(CircleShape).border(4.dp, Color.White, CircleShape)
            .clickable(source, indication = null, enabled = !busy) { handle.takePicture?.invoke() }
            .semantics { contentDescription = "Take photo" },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(62.dp).clip(CircleShape).background(if (busy) ring else Color.White))
    }
}

@Composable
private fun CameraFlipHost(handle: CameraHandle) {
    val haptic = haptics()
    GlassIconButton(Icons.Rounded.Cameraswitch, "Switch camera", size = 52) {
        val c = handle.controller ?: return@GlassIconButton
        haptic(Haptic.TOGGLE_ON)
        c.cameraSelector = if (c.cameraSelector == CameraSelector.DEFAULT_BACK_CAMERA) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
    }
}

@Composable
private fun TorchButton(handle: CameraHandle) {
    val haptic = haptics()
    var on by remember { mutableStateOf(false) }
    GlassIconButton(if (on) Icons.Rounded.FlashOn else Icons.Rounded.FlashOff, if (on) "Torch off" else "Torch on") {
        val c = handle.controller ?: return@GlassIconButton
        if (c.cameraInfo?.hasFlashUnit() != true) { haptic(Haptic.REJECT); return@GlassIconButton }
        on = !on; haptic(if (on) Haptic.TOGGLE_ON else Haptic.TOGGLE_OFF)
        c.enableTorch(on)
    }
}

@Composable
private fun GlassIconButton(icon: androidx.compose.ui.graphics.vector.ImageVector, description: String, size: Int = 48, onClick: () -> Unit) {
    FilledTonalIconButton(
        onClick = onClick,
        modifier = Modifier.size(size.dp),
        colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = Color.Black.copy(alpha = 0.45f), contentColor = Color.White),
    ) { Icon(icon, description) }
}

@Composable
private fun MeasureChip(handle: CameraHandle, measured: Envelope?, onMeasure: () -> Unit, onClear: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        TorchButton(handle)
        Spacer(Modifier.width(8.dp))
        Surface(
            onClick = onMeasure,
            shape = RoundedCornerShape(50),
            color = if (measured != null) MaterialTheme.colorScheme.primary else Color.Black.copy(alpha = 0.45f),
            contentColor = if (measured != null) MaterialTheme.colorScheme.onPrimary else Color.White,
        ) {
            Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(if (measured != null) Icons.Rounded.CheckCircle else Icons.Rounded.Straighten, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    if (measured != null) Units.size(measured.size, app.unbuilt.model.LengthUnit.MM, null) else "Measure first (AR)",
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
        if (measured != null) TextButton(onClick = onClear) { Text("Clear", color = Color.White) }
    }
}

@Composable
private fun HintChips(selected: Category?, note: String, onCategory: (Category) -> Unit, onEditNote: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val colors = FilterChipDefaults.filterChipColors(
            containerColor = Color.Black.copy(alpha = 0.4f), labelColor = Color.White, iconColor = Color.White,
            selectedContainerColor = MaterialTheme.colorScheme.primary, selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
            selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary,
        )
        FilterChip(
            selected = selected == null, onClick = { selected?.let(onCategory) },
            label = { Text("Auto") }, leadingIcon = { Icon(Icons.Rounded.AutoAwesome, null, Modifier.size(18.dp)) }, colors = colors,
        )
        Category.entries.forEach { c ->
            FilterChip(
                selected = selected == c, onClick = { onCategory(c) },
                label = { Text(CategoryUi.label(c)) }, leadingIcon = { Icon(CategoryUi.icon(c), null, Modifier.size(18.dp)) }, colors = colors,
            )
        }
        FilterChip(
            selected = note.isNotBlank(), onClick = onEditNote,
            label = { Text(note.ifBlank { "Add a hint" }.take(24)) }, leadingIcon = { Icon(Icons.Rounded.Edit, null, Modifier.size(18.dp)) }, colors = colors,
        )
    }
}

@Composable
private fun NoteDialog(initial: String, onDone: (String) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("What is it?") },
        text = {
            Column {
                Text("Optional. A name or model helps Claude, e.g. \"1960s film camera\" or \"monstera leaf\".", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(text, { text = it.take(120) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = { Button(onClick = { onDone(text) }) { Text("Done") } },
        dismissButton = { TextButton(onClick = { onDone("") }) { Text("Clear") } },
    )
}

@Composable
private fun NoCamera(askedOnce: Boolean, onAllow: () -> Unit, onGallery: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(Icons.Rounded.NoPhotography, null, Modifier.size(56.dp), tint = Color.White.copy(alpha = 0.8f))
        Spacer(Modifier.height(16.dp))
        Text("Camera access is off", style = MaterialTheme.typography.titleLarge, color = Color.White, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        Text(
            "Unbuilt uses the camera only while this screen is open. Photos go to Anthropic for analysis when you take one, and nowhere else unless you turn on sync.",
            style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.75f), textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(24.dp))
        if (askedOnce) FilledTonalButton(onClick = onAllow) { Text("Allow camera") }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = onGallery) { Text("Choose a photo", color = Color.White) }
    }
}

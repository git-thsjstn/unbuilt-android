package app.unbuilt.export

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.util.Base64
import androidx.core.content.FileProvider
import app.unbuilt.drawing.DrawingStyle
import app.unbuilt.drawing.DxfWriter
import app.unbuilt.drawing.Sheet
import app.unbuilt.drawing.SheetComposer
import app.unbuilt.drawing.SvgWriter
import app.unbuilt.mesh.ObjWriter
import app.unbuilt.model.Teardown
import app.unbuilt.model.TeardownJson
import app.unbuilt.render.SheetRenderer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.ceil
import kotlin.math.roundToInt

enum class ExportFormat(val label: String, val ext: String, val mime: String, val blurb: String) {
    PDF("PDF", "pdf", "application/pdf", "Vector, multi-page, ready to print"),
    PNG("PNG", "png", "image/png", "High-resolution image"),
    SVG("SVG", "svg", "image/svg+xml", "Vector for Illustrator, Inkscape, Figma"),
    DXF("DXF", "dxf", "application/dxf", "CAD line work (AutoCAD R12)"),
    DXF_MODEL("DXF 1:1", "dxf", "application/dxf", "Section + side view at real scale for CAD"),
    OBJ("OBJ", "obj", "model/obj", "3D model of the exploded assembly"),
    JSON("Spec JSON", "json", "application/json", "The raw teardown spec"),
}

enum class PngSize(val label: String, val widthPx: Int) { HD("2K", 2048), UHD("4K", 3840), MAX("8K", 7680) }

data class ExportRequest(
    val format: ExportFormat,
    /** Index into the sheet list, or null for all sheets (PDF, SVG zip). */
    val sheetIndex: Int? = null,
    val style: DrawingStyle = DrawingStyle.TECHNICAL,
    val pngSize: PngSize = PngSize.UHD,
    val explodeFactor: Double = 0.6,
)

data class ExportResult(val file: File, val mime: String, val displayName: String)

/** Writes exports to the app cache (shared through FileProvider or copied to a SAF document). */
class Exporter(private val context: Context) {

    private val outDir get() = File(context.cacheDir, "exports").apply { mkdirs() }

    suspend fun export(t: Teardown, title: String, sheets: List<Sheet>, composer: SheetComposer, req: ExportRequest, photo: Bitmap?): ExportResult =
        withContext(Dispatchers.Default) {
            val base = slug(title).ifEmpty { "unbuilt" }
            val images = photo?.let { mapOf("photo" to it) } ?: emptyMap()
            val picked = req.sheetIndex?.let { listOfNotNull(sheets.getOrNull(it)) } ?: sheets
            val suffix = if (req.sheetIndex != null && picked.size == 1) "-" + slug(picked[0].title) else ""
            when (req.format) {
                ExportFormat.PDF -> {
                    val f = File(outDir, "$base$suffix.pdf")
                    writePdf(f, picked, req.style, images)
                    ExportResult(f, req.format.mime, f.name)
                }
                ExportFormat.PNG -> {
                    val sheet = picked.first()
                    val f = File(outDir, "$base-${slug(sheet.title)}-${req.pngSize.label.lowercase()}.png")
                    writePng(f, sheet, req.style, req.pngSize.widthPx, images)
                    ExportResult(f, req.format.mime, f.name)
                }
                ExportFormat.SVG -> {
                    val photoHref = photo?.let { "data:image/jpeg;base64," + Base64.encodeToString(jpeg(it), Base64.NO_WRAP) }
                    val imgs = photoHref?.let { mapOf("photo" to it) } ?: emptyMap()
                    if (picked.size == 1) {
                        val f = File(outDir, "$base$suffix.svg")
                        f.writeText(SvgWriter.write(picked[0], req.style, imgs))
                        ExportResult(f, req.format.mime, f.name)
                    } else {
                        val f = File(outDir, "$base-svg.zip")
                        ZipOutputStream(f.outputStream().buffered()).use { z ->
                            picked.forEachIndexed { i, s ->
                                z.putNextEntry(ZipEntry("${i + 1}-${slug(s.title)}.svg"))
                                z.write(SvgWriter.write(s, req.style, imgs).toByteArray())
                                z.closeEntry()
                            }
                        }
                        ExportResult(f, "application/zip", f.name)
                    }
                }
                ExportFormat.DXF -> {
                    if (picked.size == 1) {
                        val f = File(outDir, "$base$suffix.dxf")
                        f.writeText(DxfWriter.write(picked[0]))
                        ExportResult(f, req.format.mime, f.name)
                    } else {
                        val f = File(outDir, "$base-dxf.zip")
                        ZipOutputStream(f.outputStream().buffered()).use { z ->
                            picked.forEachIndexed { i, s ->
                                z.putNextEntry(ZipEntry("${i + 1}-${slug(s.title)}.dxf"))
                                z.write(DxfWriter.write(s).toByteArray())
                                z.closeEntry()
                            }
                        }
                        ExportResult(f, "application/zip", f.name)
                    }
                }
                ExportFormat.DXF_MODEL -> {
                    val f = File(outDir, "$base-model-1to1.dxf")
                    f.writeText(DxfWriter.write(composer.model()))
                    ExportResult(f, req.format.mime, f.name)
                }
                ExportFormat.OBJ -> {
                    val f = File(outDir, "$base.obj")
                    f.writeText(ObjWriter.write(t, req.explodeFactor))
                    ExportResult(f, req.format.mime, f.name)
                }
                ExportFormat.JSON -> {
                    val f = File(outDir, "$base.json")
                    f.writeText(TeardownJson.encode(t, pretty = true))
                    ExportResult(f, req.format.mime, f.name)
                }
            }
        }

    /** Vector PDF: one page per sheet at true paper size. */
    fun writePdf(f: File, sheets: List<Sheet>, style: DrawingStyle, images: Map<String, Bitmap>) {
        val doc = PdfDocument()
        val renderer = SheetRenderer(style)
        try {
            sheets.forEachIndexed { i, s ->
                val wPt = (s.widthMm * PT_PER_MM).roundToInt()
                val hPt = (s.heightMm * PT_PER_MM).roundToInt()
                val page = doc.startPage(PdfDocument.PageInfo.Builder(wPt, hPt, i + 1).create())
                page.canvas.scale(PT_PER_MM.toFloat(), PT_PER_MM.toFloat())
                renderer.draw(page.canvas, s, images)
                doc.finishPage(page)
            }
            f.outputStream().buffered().use { doc.writeTo(it) }
        } finally {
            doc.close()
        }
    }

    /** Renders in horizontal strips into a streaming encoder, so 8K stays within memory. */
    fun writePng(f: File, sheet: Sheet, style: DrawingStyle, widthPx: Int, images: Map<String, Bitmap>) {
        val scale = widthPx / sheet.widthMm.toFloat()
        val heightPx = ceil(sheet.heightMm * scale).toInt()
        val stripH = 256
        val strip = Bitmap.createBitmap(widthPx, stripH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(strip)
        val pixels = IntArray(widthPx * stripH)
        val renderer = SheetRenderer(style)
        val dpi = (widthPx / (sheet.widthMm / 25.4)).roundToInt()
        f.outputStream().buffered(1 shl 16).use { out ->
            StreamingPng(out, widthPx, heightPx, dpi).use { png ->
                var y = 0
                while (y < heightPx) {
                    val rows = minOf(stripH, heightPx - y)
                    strip.eraseColor(android.graphics.Color.WHITE)
                    canvas.save()
                    canvas.translate(0f, -y.toFloat())
                    canvas.scale(scale, scale)
                    renderer.draw(canvas, sheet, images)
                    canvas.restore()
                    strip.getPixels(pixels, 0, widthPx, 0, 0, widthPx, rows)
                    png.writeRows(pixels, rows)
                    y += rows
                }
            }
        }
        strip.recycle()
    }

    fun uriFor(file: File): Uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)

    fun shareIntent(r: ExportResult): Intent {
        val uri = uriFor(r.file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = r.mime
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TITLE, r.displayName)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(send, "Share ${r.displayName}")
    }

    /** Copies an export into a document the user picked with the system file picker. */
    suspend fun saveTo(r: ExportResult, target: Uri) = withContext(Dispatchers.IO) {
        context.contentResolver.openOutputStream(target)?.use { out -> r.file.inputStream().use { it.copyTo(out) } }
            ?: error("Couldn't open the destination")
    }

    companion object {
        const val PT_PER_MM = 72.0 / 25.4

        fun slug(s: String) = s.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').take(48)

        fun jpeg(b: Bitmap, quality: Int = 88): ByteArray = ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.JPEG, quality, it) }.toByteArray()
    }
}

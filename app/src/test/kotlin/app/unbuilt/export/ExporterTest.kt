package app.unbuilt.export

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import app.unbuilt.drawing.DrawingStyle
import app.unbuilt.drawing.SheetComposer
import app.unbuilt.drawing.SheetOptions
import app.unbuilt.model.Samples
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.zip.ZipFile
import javax.imageio.ImageIO

/**
 * Runs every export format end to end on a sample and keeps the files in build/export-check, so
 * they can also be opened by outside tools (ezdxf, pypdf) as a second opinion.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class ExporterTest {
    private val keep = File(System.getProperty("user.dir"), "build/export-check").apply { mkdirs() }

    @Test
    fun everyFormatWritesAReadableFile() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val exporter = Exporter(context)
        val t = Samples.watch
        val composer = SheetComposer(t, SheetOptions(date = "2026-12-18"))
        val sheets = composer.all(includeOverlay = true)
        val title = t.subject.commonName

        suspend fun run(req: ExportRequest, name: String): File {
            val r = exporter.export(t, title, sheets, composer, req, photo = null)
            assertTrue("${req.format} wrote something", r.file.length() > 200)
            return r.file.copyTo(File(keep, name), overwrite = true)
        }

        val png = run(ExportRequest(ExportFormat.PNG, sheetIndex = 0, pngSize = PngSize.HD), "watch-sheet1-2k.png")
        val img = ImageIO.read(png)
        assertEquals(2048, img.width)
        assertEquals(Math.ceil(sheets[0].heightMm * 2048 / sheets[0].widthMm).toInt(), img.height)

        val svg = run(ExportRequest(ExportFormat.SVG, sheetIndex = 1, style = DrawingStyle.BLUEPRINT), "watch-sheet2-blueprint.svg")
        assertTrue(svg.readText().trimStart().startsWith("<?xml") || svg.readText().trimStart().startsWith("<svg"))

        val svgZip = run(ExportRequest(ExportFormat.SVG), "watch-svg.zip")
        ZipFile(svgZip).use { assertEquals(sheets.size, it.size()) }

        run(ExportRequest(ExportFormat.DXF, sheetIndex = 0), "watch-sheet1.dxf")
        run(ExportRequest(ExportFormat.DXF_MODEL), "watch-model-1to1.dxf")
        val obj = run(ExportRequest(ExportFormat.OBJ), "watch.obj")
        assertTrue(obj.readLines().any { it.startsWith("f ") })
        run(ExportRequest(ExportFormat.JSON), "watch.json")
        File(keep, "sheet-count.txt").writeText(sheets.size.toString())
    }

    /** Robolectric has no native PdfDocument (new documents report closed); this runs on devices. */
    @Test
    fun pdfWritesWherePdfDocumentIsAvailable() = runBlocking {
        val probe = android.graphics.pdf.PdfDocument()
        val nativePdf = runCatching { probe.finishPage(probe.startPage(android.graphics.pdf.PdfDocument.PageInfo.Builder(10, 10, 1).create())) }.isSuccess
        runCatching { probe.close() }
        assumeTrue("PdfDocument is not implemented in this JVM test environment", nativePdf)
        val context = ApplicationProvider.getApplicationContext<Application>()
        val t = Samples.watch
        val composer = SheetComposer(t, SheetOptions(date = "2026-12-18"))
        val sheets = composer.all(includeOverlay = true)
        val r = Exporter(context).export(t, t.subject.commonName, sheets, composer, ExportRequest(ExportFormat.PDF), photo = null)
        assertArrayEquals("%PDF".toByteArray(), r.file.readBytes().copyOf(4))
        r.file.copyTo(File(keep, "watch.pdf"), overwrite = true)
        Unit
    }
}

package app.unbuilt.drawing

import app.unbuilt.model.Samples
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DrawingTest {
    private val out = File(System.getProperty("drawingOut") ?: "build/drawings").apply { mkdirs() }

    @Test
    fun composesSheetsForEverySampleAndWritesValidSvgAndDxf() {
        for (s in Samples.all) {
            val sheets = SheetComposer(s, SheetOptions(date = "2026-12-18")).all(includeOverlay = true)
            assertTrue(sheets.size >= 4, "${s.subject.name}: ${sheets.size} sheets")
            val slug = s.subject.commonName.lowercase().replace(Regex("[^a-z0-9]+"), "-")
            sheets.forEachIndexed { i, sheet ->
                assertTrue(sheet.items.size > 20, "${sheet.title} has content")
                for (style in listOf(DrawingStyle.TECHNICAL, DrawingStyle.BLUEPRINT, DrawingStyle.DA_VINCI)) {
                    val svg = SvgWriter.write(sheet, style)
                    DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(svg.byteInputStream())
                    if (style == DrawingStyle.TECHNICAL || i == 0) File(out, "$slug-${i + 1}-${style.id}.svg").writeText(svg)
                }
                val dxf = DxfWriter.write(sheet)
                val lines = dxf.lines().dropLastWhile { it.isEmpty() }
                assertEquals(0, lines.size % 2, "DXF group codes come in pairs")
                assertEquals("EOF", lines.last())
                File(out, "$slug-${i + 1}.dxf").writeText(dxf)
            }
            File(out, "$slug-model.dxf").writeText(DxfWriter.write(SheetComposer(s).model()))
        }
    }

    @Test
    fun sectionRemovesPartsInFrontOfThePlaneAndHatchesCutParts() {
        val sheet = SheetComposer(Samples.watch).section()
        val hatched = sheet.items.filter { it.role == Role.HATCH }.mapNotNull { it.partId }.toSet()
        assertTrue("case" in hatched, "the case is cut by A–A")
        assertTrue("crystal" !in hatched, "crystal sits in front of A–A")
        val text = sheet.items.filterIsInstance<TextItem>().joinToString(" ") { it.text }
        assertTrue(text.contains("Removed by section A–A") && text.contains("Crystal"))
        assertTrue(sheet.scaleLabel == "2:1" || sheet.scaleLabel == "1:1", sheet.scaleLabel)
    }

    @Test
    fun hatchStaysInsidePolygon() {
        val square = listOf(Pt(0.0, 0.0), Pt(10.0, 0.0), Pt(10.0, 10.0), Pt(0.0, 10.0))
        val hole = listOf(Pt(3.0, 3.0), Pt(7.0, 3.0), Pt(7.0, 7.0), Pt(3.0, 7.0))
        val lines = Geometry2D.hatch(square, listOf(hole), 45.0, 1.0)
        assertTrue(lines.isNotEmpty())
        for ((a, b) in lines) {
            val mid = (a + b) * 0.5
            assertTrue(mid.x in -0.01..10.01 && mid.y in -0.01..10.01)
            assertTrue(!(mid.x in 3.01..6.99 && mid.y in 3.01..6.99), "no hatch inside hole: $mid")
        }
    }

    @Test
    fun calloutsDoNotOverlap() {
        val reqs = (0 until 12).map { Callouts.Request("p$it", Pt(50.0 + (it % 2) * 10, 50.0 + it * 0.5)) }
        val placed = Callouts.layout(reqs, 10.0, 100.0, 20.0, 120.0, 55.0, 8.0)
        for (side in listOf(true, false)) {
            val ys = placed.filter { it.left == side }.map { it.label.y }.sorted()
            for (i in 1 until ys.size) assertTrue(ys[i] - ys[i - 1] >= 7.99)
        }
    }

    @Test
    fun calloutClusterStaysCentredOnItsAnchors() {
        // Six anchors bunched at y = 100 in a 0..200 column: labels should straddle 100, not start there.
        val reqs = (0 until 6).map { Callouts.Request("p$it", Pt(20.0, 100.0 + it * 0.1)) }
        val placed = Callouts.layout(reqs, 0.0, 200.0, 0.0, 200.0, 100.0, 10.0)
        for (side in listOf(true, false)) {
            val ys = placed.filter { it.left == side }.map { it.label.y }.sorted()
            assertTrue(ys.isNotEmpty())
            assertEquals(100.0, ys.average(), 1.0)
            for (i in 1 until ys.size) assertTrue(ys[i] - ys[i - 1] >= 9.99)
        }
        // Near an edge the column clamps inside the bounds.
        val low = Callouts.layout(reqs.map { it.copy(anchor = Pt(20.0, 195.0)) }, 0.0, 200.0, 0.0, 200.0, 100.0, 10.0)
        assertTrue(low.all { it.label.y in 0.0..200.0 })
    }

    @Test
    fun concentricPartsGetDistinctVisibleAnchors() {
        val watch = Samples.watch
        val parts = ProjectedPart.of(watch, View.FRONT).sortedBy { it.centerDepth }
        val anchors = VisibleAnchors.pick(parts)
        assertEquals(watch.parts.size, anchors.size)
        val pts = anchors.values.toList()
        var close = 0
        for (i in pts.indices) for (j in i + 1 until pts.size) if (pts[i].dist(pts[j]) < 0.5) close++
        assertEquals(0, close, "no two anchors on the same spot")
        for (pp in parts) {
            val a = anchors.getValue(pp.part.id)
            val inside = Geometry2D.contains(pp.outline, a) || a.dist(Geometry2D.centroid(pp.outline)) < 1e-6
            assertTrue(inside, "${pp.part.name} anchor lies on the part")
        }
    }
}

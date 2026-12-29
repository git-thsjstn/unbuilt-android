package app.unbuilt.drawing

import app.unbuilt.mesh.Detail
import app.unbuilt.mesh.MeshFactory
import app.unbuilt.model.DrawingScales
import app.unbuilt.model.LengthUnit
import app.unbuilt.model.MeasureSource
import app.unbuilt.model.Part
import app.unbuilt.model.Shape
import app.unbuilt.model.Teardown
import app.unbuilt.model.Units
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.min

data class SheetOptions(
    val paper: Paper = Paper.A3,
    val unit: LengthUnit = LengthUnit.MM,
    val projection: Projection = Projection.THIRD_ANGLE,
    val explodeFactor: Double = 0.6,
    val drawingNumber: String = "UB-0001",
    val date: String = "",
    val author: String = "Unbuilt",
    /** Shown after the title, e.g. "Steampunk remix". */
    val variantLabel: String = "",
)

/**
 * Turns a [Teardown] into drawing sheets. Pure geometry: no colours are decided here
 * (only semantic roles and part colour hints), so every [DrawingStyle] reuses the result.
 */
class SheetComposer(private val t: Teardown, private val o: SheetOptions = SheetOptions()) {

    private val W = o.paper.widthMm
    private val H = o.paper.heightMm
    private val frame = Rect(10.0, 10.0, W - 10.0, H - 10.0)
    private val colW = min(180.0, W * 0.42)
    private val titleH = 46.0
    private val titleRect = Rect(frame.right - colW, frame.bottom - titleH, frame.right, frame.bottom)
    private val columnRect = Rect(frame.right - colW, frame.top, frame.right, titleRect.top - 4)
    private val viewRect = Rect(frame.left + 4, frame.top + 4, columnRect.left - 6, frame.bottom - 4)

    val itemNumbers: Map<String, Int> = t.parts.mapIndexed { i, p -> p.id to i + 1 }.toMap()

    private val bomRowH = 5.5
    private val GAP = 28.0
    private val bomCapacity = ((columnRect.height - 12) / bomRowH).toInt() - 1

    // ── public API ────────────────────────────────────────────────────────────────────────────

    /** All sheets in print order, each with frame and title block. */
    fun all(includeOverlay: Boolean = false, photo: PhotoInfo? = null): List<Sheet> {
        val bodies = mutableListOf<Body>()
        bodies += sectionBody()
        bodies += explodedBody()
        bodies += systemsBody()
        if (includeOverlay) bodies += overlayBody(photo)
        if (t.parts.size > bomCapacity) bodies += partsListBodies()
        return bodies.mapIndexed { i, b -> b.toSheet(i + 1, bodies.size) }
    }

    fun section(): Sheet = sectionBody().toSheet(1, 1)
    fun exploded(): Sheet = explodedBody().toSheet(1, 1)
    fun systems(): Sheet = systemsBody().toSheet(1, 1)
    fun overlay(photo: PhotoInfo?): Sheet = overlayBody(photo).toSheet(1, 1)

    /** Section and side views at 1:1 real scale with no frame — for CAD (DXF) export. */
    fun model(): Sheet {
        val (items, _) = sectionViews(scale = 1.0, left = 30.0, centerY = 0.0, withBalloons = false)
        val r = Rect.of(items.flatMap { pointsOf(it) })
        val shifted = items.map { shift(it, Pt(-r.left + 20, -r.top + 20)) }
        return Sheet("${t.subject.name} — model 1:1", SheetKind.MODEL, r.width + 40, r.height + 40, shifted, "1:1", 1.0)
    }

    data class PhotoInfo(val widthPx: Int, val heightPx: Int)

    // ── sheet bodies ──────────────────────────────────────────────────────────────────────────

    private inner class Body(
        val title: String,
        val kind: SheetKind,
        val items: List<Item>,
        val scaleLabel: String,
        val scale: Double,
        val column: ColumnContent,
    ) {
        fun toSheet(n: Int, total: Int): Sheet {
            val all = ArrayList<Item>()
            all += frameItems()
            all += when (column) {
                ColumnContent.Bom -> bomItems(columnRect)
                is ColumnContent.Text -> columnText(column.sections)
                ColumnContent.None -> emptyList()
            }
            all += items
            all += titleBlock(title, scaleLabel, n, total)
            return Sheet(title, kind, W, H, all, scaleLabel, scale)
        }
    }

    private sealed interface ColumnContent {
        data object Bom : ColumnContent
        data object None : ColumnContent
        data class Text(val sections: List<Pair<String, List<String>>>) : ColumnContent
    }

    private fun sectionBody(): Body {
        val margins = 20.0 + GAP + 10.0
        val front = ProjectedPart.of(t, View.FRONT)
        val side = ProjectedPart.of(t, sideView())
        val fb = Rect.of(front.flatMap { it.outline } + envelopeCorners(View.FRONT))
        val sb = Rect.of(side.flatMap { it.outline } + envelopeCorners(sideView()))
        val maxScale = min((viewRect.width - margins) / (fb.width + sb.width), (viewRect.height - 40.0) / max(fb.height, sb.height))
        val (label, scale) = DrawingScales.all.firstOrNull { it.second <= maxScale } ?: DrawingScales.all.last()
        val totalW = 20.0 + scale * fb.width + GAP + scale * sb.width + 10.0
        val left = viewRect.left + (viewRect.width - totalW) / 2 + 20.0
        val centerY = viewRect.top + 14 + (viewRect.height - 14 - 26) / 2
        val (items, _) = sectionViews(scale, left, centerY, withBalloons = true)
        return Body("Section A–A & side view", SheetKind.SECTION, items, label, scale, ColumnContent.Bom)
    }

    private fun explodedBody(): Body {
        val parts = ProjectedPart.of(t, View.ISO, o.explodeFactor).map { pp ->
            if (pp.part.isShell) {
                val offset = pp.part.explode * (t.envelope.maxMm * o.explodeFactor)
                ProjectedPart(
                    pp.part,
                    MeshFactory.clipZ(MeshFactory.forPartInSubject(pp.part, Detail.MEDIUM), 0.0).translated(offset),
                    View.ISO,
                    MeshFactory.clipZ(MeshFactory.forPartInSubject(pp.part, Detail.HIGH), 0.0).translated(offset),
                )
            } else pp
        }
        val assembled = t.parts.associate { it.id to it.positionMm }
        val area = Rect(viewRect.left + 24, viewRect.top + 16, viewRect.right - 24, viewRect.bottom - 10)
        val bounds = Rect.of(parts.flatMap { it.outline })
        // Exploded illustrations are conventionally not to scale: use the whole area.
        val scale = min(area.width / bounds.width.coerceAtLeast(1e-6), area.height / bounds.height.coerceAtLeast(1e-6)) * 0.94
        val label = "NTS"
        val m = SheetMapping.fit(bounds, area, scale)
        val items = ArrayList<Item>()

        // Assembly trace lines (drawn first so parts sit on top of them).
        for (pp in parts) {
            if (pp.part.explode.length() < 1e-6) continue
            val from = assembled.getValue(pp.part.id)
            val to = from + pp.part.explode * (t.envelope.maxMm * o.explodeFactor)
            items += LineItem(m.map(Pt(View.ISO.u(from), View.ISO.v(from))), m.map(Pt(View.ISO.u(to), View.ISO.v(to))), Role.CENTER, pp.part.id)
        }
        for (pp in parts.sortedBy { it.centerDepth }) {
            val tris = if (pp.part.isShell) shellTriangles(pp) else pp.shadedTriangles()
            for ((tri, shade, _) in tris.sortedBy { it.third }) {
                items += PolyItem(m.map(tri), true, Role.SHADE, Fill(FillKind.PART, pp.part.color, shade), partId = pp.part.id)
            }
            items += PolyItem(m.map(pp.outline), true, Role.OUTLINE_THICK, partId = pp.part.id)
        }
        items += balloons(parts.associate { it.part.id to m.map(Geometry2D.centroid(it.outline)) }, area)
        items += TextItem(Pt(viewRect.left + 2, viewRect.top + 5), "EXPLODED ISOMETRIC VIEW", 3.5, Role.TITLE, bold = true)
        items += TextItem(Pt(viewRect.left + 2, viewRect.top + 10), "Explode factor ×${Units.round(o.explodeFactor, 2)} · shells shown cut at plane A–A", 2.0, Role.SMALL_TEXT)
        return Body("Exploded isometric view", SheetKind.EXPLODED, items, label, scale, ColumnContent.Bom)
    }

    private fun shellTriangles(pp: ProjectedPart): List<Triple<List<Pt>, Double, Double>> {
        val m = pp.mesh; val v = pp.view
        val light = app.unbuilt.model.Vec3(-0.35, 0.8, 0.55).normalized()
        val out = ArrayList<Triple<List<Pt>, Double, Double>>()
        for (i in 0 until m.triangleCount) {
            val a = m.position(m.indices[i * 3]); val b = m.position(m.indices[i * 3 + 1]); val c = m.position(m.indices[i * 3 + 2])
            val n = ProjectedPart.cross(b - a, c - a).normalized()
            val facing = n.dot(v.toViewer) > 0
            val shade = if (facing) 0.55 + 0.45 * max(0.0, n.dot(light)) else 0.38 + 0.2 * max(0.0, -n.dot(light))
            out += Triple(listOf(Pt(v.u(a), v.v(a)), Pt(v.u(b), v.v(b)), Pt(v.u(c), v.v(c))), shade, (v.depth(a) + v.depth(b) + v.depth(c)) / 3)
        }
        return out
    }

    private fun systemsBody(): Body {
        val items = ArrayList<Item>()
        val half = viewRect.left + viewRect.width * 0.42
        // Classification chain
        items += TextItem(Pt(viewRect.left + 2, viewRect.top + 5), "CLASSIFICATION", 3.5, Role.TITLE, bold = true)
        items += TextItem(Pt(viewRect.left + 2, viewRect.top + 10), t.classification.system, 2.0, Role.SMALL_TEXT)
        val boxW = min(78.0, half - viewRect.left - 12)
        val ranks = t.classification.ranks
        val step = min(15.0, (viewRect.height * 0.62) / ranks.size.coerceAtLeast(1))
        var y = viewRect.top + 16
        ranks.forEachIndexed { i, r ->
            val box = Rect(viewRect.left + 6 + i * 2.0, y, viewRect.left + 6 + i * 2.0 + boxW, y + step - 4)
            val last = i == ranks.lastIndex
            items += PolyItem(rect(box), true, Role.NODE, Fill(if (last) FillKind.ACCENT_SOFT else FillKind.PAPER))
            items += TextItem(Pt(box.left + 2, box.top + 3.6), r.rank.uppercase(), 1.8, Role.SMALL_TEXT)
            items += TextItem(Pt(box.left + 2, box.bottom - 2.0), TextMetrics.fit(r.name, 3.0, box.width - 4), 3.0, Role.NODE_TEXT, bold = last)
            if (!last) items += LineItem(Pt(box.left + 8, box.bottom), Pt(box.left + 10, box.bottom + 4), Role.LEADER)
            y += step
        }
        // Summary below the chain
        var ty = y + 6
        items += TextItem(Pt(viewRect.left + 2, ty), t.subject.name.uppercase(), 2.5, Role.TEXT, bold = true); ty += 5
        for (line in TextWrap.wrap(t.subject.summary, 2.2, half - viewRect.left - 8)) {
            if (ty > viewRect.bottom - 4) break
            items += TextItem(Pt(viewRect.left + 2, ty), line, 2.2, Role.TEXT); ty += 3.6
        }

        // Flow / system diagram
        val region = Rect(half + 6, viewRect.top + 14, viewRect.right - 2, viewRect.bottom - 22)
        items += TextItem(Pt(half + 6, viewRect.top + 5), if (t.flows.isNotEmpty()) "SYSTEMS & FLOWS" else "SYSTEMS", 3.5, Role.TITLE, bold = true)
        items += flowDiagram(region)

        val column = ColumnContent.Text(
            listOfNotNull(
                ("HOW IT WORKS" to t.howItWorks.mapIndexed { i, s -> "${i + 1}. $s" }).takeIf { t.howItWorks.isNotEmpty() },
                ("DID YOU KNOW" to t.subject.funFacts.map { "• $it" }).takeIf { t.subject.funFacts.isNotEmpty() },
                ("NOTES" to t.notes.map { "• $it" }).takeIf { t.notes.isNotEmpty() },
            ),
        )
        return Body("Classification & systems", SheetKind.SYSTEMS, items, "NTS", 0.0, column)
    }

    private fun flowDiagram(region: Rect): List<Item> {
        val items = ArrayList<Item>()
        data class Node(val id: String, val label: String, val sub: String, val color: String)
        data class Edge(val from: String, val to: String, val kind: String, val label: String)
        val nodes: List<Node>
        val edges: List<Edge>
        if (t.flows.isNotEmpty()) {
            val ids = t.flows.flatMap { listOf(it.from, it.to) }.distinct()
            nodes = ids.mapNotNull { id -> t.part(id)?.let { Node(id, it.name, it.layer, it.color) } }
            edges = t.flows.filter { it.from != it.to }.map { Edge(it.from, it.to, it.kind, it.label) }
        } else {
            nodes = t.layers.map { l -> Node(l, l, "${t.parts.count { it.layer == l }} parts", t.parts.first { it.layer == l }.color) }
            edges = emptyList()
        }
        if (nodes.isEmpty()) return items

        val layout = LayeredLayout.compute(nodes.map { it.id }, edges.map { it.from to it.to }, region, maxNodeW = 42.0, nodeH = 11.0)
        val nw = layout.nodeW; val nh = layout.nodeH

        // Edges under nodes, labels above edges.
        val labels = ArrayList<Item>()
        val pairCount = HashMap<Pair<String, String>, Int>()
        for (e in edges) {
            val route = layout.routes[e.from to e.to] ?: continue
            val key = if (e.from < e.to) e.from to e.to else e.to to e.from
            val k = pairCount.merge(key, 1, Int::plus)!! - 1
            val shift = if (k == 0) 0.0 else ((k + 1) / 2) * 3.0 * (if (k % 2 == 1) 1 else -1)
            val pts = route.map { Pt(it.x + shift, it.y) }.toMutableList()
            pts[0] = clipToBox(pts[0], pts[1], pts[0], nw, nh)
            pts[pts.lastIndex] = clipToBox(pts.last(), pts[pts.lastIndex - 1], pts.last(), nw, nh)
            val color = FlowPalette.color(e.kind)
            items += PolyItem(pts, false, Role.FLOW, color = color)
            items += PolyItem(Geometry2D.arrowHead(pts[pts.lastIndex - 1], pts.last(), 2.6, 1.0), true, Role.FLOW, Fill(FillKind.ACCENT), color = color)
            val text = TextMetrics.fit(e.label.ifEmpty { e.kind }, 1.9, 30.0)
            val seg = pts.size / 2 - 1
            val mid = (pts[seg] + pts[seg + 1]) * 0.5
            val tw = TextMetrics.width(text, 1.9)
            labels += PolyItem(rect(Rect(mid.x - tw / 2 - 0.8, mid.y - 1.9, mid.x + tw / 2 + 0.8, mid.y + 1.2)), true, Role.FLOW_TEXT, Fill(FillKind.PAPER), stroke = false)
            labels += TextItem(Pt(mid.x, mid.y + 0.6), text, 1.9, Role.FLOW_TEXT, Align.MIDDLE, color = color)
        }
        for (n in nodes) {
            val c = layout.centers[n.id] ?: continue
            val box = Rect(c.x - nw / 2, c.y - nh / 2, c.x + nw / 2, c.y + nh / 2)
            items += PolyItem(rect(box), true, Role.NODE, Fill(FillKind.PAPER), partId = n.id)
            items += PolyItem(rect(Rect(box.left, box.top, box.left + 2.2, box.bottom)), true, Role.NODE, Fill(FillKind.PART, n.color), partId = n.id, stroke = false)
            items += TextItem(Pt(c.x + 1.1, c.y - 0.6), TextMetrics.fit(n.label, 2.3, nw - 5), 2.3, Role.NODE_TEXT, Align.MIDDLE, bold = true, partId = n.id)
            items += TextItem(Pt(c.x + 1.1, c.y + 3.4), TextMetrics.fit(n.sub, 1.8, nw - 5), 1.8, Role.SMALL_TEXT, Align.MIDDLE, partId = n.id)
        }
        items += labels
        // Legend
        val kinds = edges.map { it.kind }.distinct()
        var lx = region.left
        val ly = region.bottom + 12
        for (k in kinds) {
            val color = FlowPalette.color(k)
            items += LineItem(Pt(lx, ly), Pt(lx + 8, ly), Role.FLOW, color = color)
            items += TextItem(Pt(lx + 10, ly + 0.9), k, 2.0, Role.FLOW_TEXT, color = color)
            lx += 14 + TextMetrics.width(k, 2.0)
            if (lx > region.right - 20) break
        }
        return items
    }

    private fun clipToBox(from: Pt, to: Pt, center: Pt, w: Double, h: Double): Pt {
        val d = to - from
        val tx = if (d.x != 0.0) (w / 2 + 0.8) / kotlin.math.abs(d.x) else Double.MAX_VALUE
        val ty = if (d.y != 0.0) (h / 2 + 0.8) / kotlin.math.abs(d.y) else Double.MAX_VALUE
        val k = min(tx, ty).coerceAtMost(0.5)
        return Pt(center.x + (from.x - center.x) + d.x * k, center.y + (from.y - center.y) + d.y * k)
    }

    private fun overlayBody(photo: PhotoInfo?): Body {
        val items = ArrayList<Item>()
        val area = Rect(viewRect.left + 52, viewRect.top + 12, viewRect.right - 52, viewRect.bottom - 4)
        val anchors = HashMap<String, Pt>()
        val usePhoto = photo != null && photo.widthPx > 0 && t.imageFrame.width > 0
        if (usePhoto) {
            val ar = photo!!.widthPx.toDouble() / photo.heightPx
            val w = min(area.width, area.height * ar); val h = w / ar
            val img = Rect(area.cx - w / 2, area.cy - h / 2, area.cx + w / 2, area.cy + h / 2)
            items += ImageItem(img.left, img.top, img.width, img.height, "photo")
            items += PolyItem(rect(img), true, Role.FRAME)
            for (p in t.parts) if (p.anchor.isSet) {
                anchors[p.id] = Pt(img.left + p.anchor.x / t.imageFrame.width * img.width, img.top + p.anchor.y / t.imageFrame.height * img.height)
            }
        } else {
            val (render, a) = frontRender(area)
            items += render; anchors += a
        }
        val placed = Callouts.layout(
            anchors.map { Callouts.Request(it.key, it.value) },
            leftX = viewRect.left + 2, rightX = viewRect.right - 2,
            top = area.top + 4, bottom = area.bottom - 4, centerX = area.cx, maxSpacing = 10.0,
        )
        for (pl in placed) {
            val part = t.part(pl.id) ?: continue
            val n = itemNumbers[pl.id] ?: 0
            val labelW = 48.0
            val textX = if (pl.left) pl.label.x else pl.label.x - labelW
            val elbow = if (pl.left) Pt(area.left - 2, pl.label.y) else Pt(area.right + 2, pl.label.y)
            val lineEnd = if (pl.left) Pt(pl.label.x + labelW - 1, pl.label.y) else Pt(pl.label.x - labelW + 1, pl.label.y)
            items += LineItem(pl.anchor, elbow, Role.LEADER, pl.id)
            items += LineItem(elbow, lineEnd, Role.LEADER, pl.id)
            items += CircleItem(pl.anchor, 0.9, Role.LEADER, Fill(FillKind.ACCENT), pl.id)
            items += TextItem(Pt(textX, pl.label.y - 1.0), TextMetrics.fit("$n  ${part.name}", 2.4, labelW - 2), 2.4, Role.TEXT, bold = true, partId = pl.id)
            items += TextItem(Pt(textX, pl.label.y + 3.0), TextMetrics.fit(Units.size(part.sizeMm, o.unit, t.envelope.tolerancePct), 1.9, labelW - 2), 1.9, Role.SMALL_TEXT, partId = pl.id)
        }
        items += TextItem(Pt(viewRect.left + 2, viewRect.top + 5), if (usePhoto) "ANNOTATED PHOTO" else "FRONT VIEW (RENDERED)", 3.5, Role.TITLE, bold = true)
        return Body("Annotated view", SheetKind.OVERLAY, items, "NTS", 0.0, ColumnContent.Bom)
    }

    /** A shaded, un-sectioned front render used when there is no photo (e.g. samples, remixes). */
    fun frontRender(area: Rect): Pair<List<Item>, Map<String, Pt>> {
        val parts = ProjectedPart.of(t, View.FRONT)
        val bounds = Rect.of(parts.flatMap { it.outline })
        val scale = min(area.width / bounds.width.coerceAtLeast(1e-6), area.height / bounds.height.coerceAtLeast(1e-6)) * 0.96
        val m = SheetMapping.fit(bounds, area, scale)
        val items = ArrayList<Item>()
        val anchors = HashMap<String, Pt>()
        val paintOrder = parts.sortedBy { it.centerDepth }
        for (pp in paintOrder) {
            for ((tri, shade, _) in pp.shadedTriangles().sortedBy { it.third }) {
                items += PolyItem(m.map(tri), true, Role.SHADE, Fill(FillKind.PART, pp.part.color, shade), partId = pp.part.id)
            }
            items += PolyItem(m.map(pp.outline), true, Role.OUTLINE_THIN, partId = pp.part.id)
        }
        for ((id, pt) in VisibleAnchors.pick(paintOrder)) anchors[id] = m.map(pt)
        return items to anchors
    }

    private fun partsListBodies(): List<Body> {
        val rowsPerSheet = ((viewRect.height - 20) / 6.0).toInt() - 1
        return t.parts.chunked(rowsPerSheet).mapIndexed { idx, chunk ->
            val r = Rect(viewRect.left, viewRect.top + 10, viewRect.right, viewRect.bottom)
            val items = ArrayList<Item>()
            items += TextItem(Pt(viewRect.left + 2, viewRect.top + 5), "PARTS LIST${if (idx > 0) " (cont.)" else ""}", 3.5, Role.TITLE, bold = true)
            val cols = listOf("#" to 0.04, "Part" to 0.2, "Layer" to 0.13, "Material" to 0.2, "Function" to 0.25, "Size" to 0.18)
            items += table(r, cols, chunk.map { p ->
                listOf(itemNumbers[p.id].toString(), p.name, p.layer, p.material, p.function, Units.size(p.sizeMm, o.unit, t.envelope.tolerancePct))
            }, 6.0, 2.0)
            Body("Parts list", SheetKind.PARTS_LIST, items, "NTS", 0.0, ColumnContent.None)
        }
    }

    // ── section view machinery ────────────────────────────────────────────────────────────────

    private fun sideView() = if (o.projection == Projection.THIRD_ANGLE) View.RIGHT else View.LEFT

    private fun envelopeCorners(v: View): List<Pt> {
        val e = t.envelope
        val pts = ArrayList<Pt>()
        for (sx in listOf(-0.5, 0.5)) for (sy in listOf(-0.5, 0.5)) for (sz in listOf(-0.5, 0.5)) {
            val p = app.unbuilt.model.Vec3(e.widthMm * sx, e.heightMm * sy, e.depthMm * sz)
            pts += Pt(v.u(p), v.v(p))
        }
        return pts
    }

    /** Builds front section + side view at [scale]; [left] is the front view's left edge on the sheet. */
    private fun sectionViews(scale: Double, left: Double, centerY: Double, withBalloons: Boolean): Pair<List<Item>, Pair<Rect, Rect>> {
        val items = ArrayList<Item>()
        val front = ProjectedPart.of(t, View.FRONT)
        val side = ProjectedPart.of(t, sideView())
        val fb = Rect.of(front.flatMap { it.outline } + envelopeCorners(View.FRONT))
        val sb = Rect.of(side.flatMap { it.outline } + envelopeCorners(sideView()))
        val frontRect = Rect(left, centerY - fb.height * scale / 2, left + fb.width * scale, centerY + fb.height * scale / 2)
        val sideLeft = frontRect.right + GAP
        val sideRect = Rect(sideLeft, centerY - sb.height * scale / 2, sideLeft + sb.width * scale, centerY + sb.height * scale / 2)
        val fm = SheetMapping.fit(fb, frontRect, scale)
        val sm = SheetMapping.fit(sb, sideRect, scale)

        // Front: section A–A at z = 0.
        val removed = front.filter { it.depthRange.start > 1e-6 }
        val behind = front.filter { it.depthRange.endInclusive < -1e-6 }
        val cut = front.filter { it !in removed && it !in behind }
        val anchors = LinkedHashMap<String, Pt>()
        val regions = ArrayList<VisibleAnchors.Region>()

        for (pp in behind.sortedBy { it.centerDepth }) {
            val outline = fm.map(pp.outline)
            val holes = listOfNotNull(pp.hole?.let(fm::map))
            items += PolyItem(outline, true, Role.OUTLINE_THIN, Fill(FillKind.PART, pp.part.color, 0.82), holes = holes, partId = pp.part.id)
            regions += VisibleAnchors.Region(pp.part.id, outline, holes)
        }
        val ordered = cut.sortedWith(compareBy({ !it.part.isShell }, { it.centerDepth }))
        ordered.forEachIndexed { i, pp ->
            val outer = fm.map(pp.outline)
            val holes = ArrayList<List<Pt>>()
            pp.hole?.let { holes += fm.map(it) }
            if (pp.part.isShell && pp.part.wallMm > 0) {
                Geometry2D.inset(pp.outline, pp.part.wallMm)?.let { holes += fm.map(it) }
            }
            items += PolyItem(outer, true, Role.OUTLINE_THICK, Fill(FillKind.PART, pp.part.color, 1.0), holes = holes, partId = pp.part.id)
            val angle = if (i % 2 == 0) 45.0 else 135.0
            val spacing = if (i % 3 == 2) 3.0 else 2.0
            for ((a, b) in Geometry2D.hatch(outer, holes, angle, spacing)) items += LineItem(a, b, Role.HATCH, pp.part.id)
            // A cut shell is only a thin wall on paper, so its leader lands on the wall itself.
            val wall = if (pp.part.isShell && holes.isNotEmpty()) {
                val top = outer.minBy { it.y }
                val c = Geometry2D.centroid(outer)
                top + (c - top) * (min(1.5, pp.part.wallMm * scale / 2) / top.dist(c).coerceAtLeast(1e-6))
            } else null
            regions += VisibleAnchors.Region(pp.part.id, outer, holes, fixed = wall)
        }
        anchors += VisibleAnchors.pickRegions(regions, grid = 11)
        // Centre lines on round parts large enough to read.
        val round = setOf(Shape.CYLINDER, Shape.SPHERE, Shape.ELLIPSOID, Shape.TORUS, Shape.CONE, Shape.CAPSULE)
        (behind + cut).filter { it.part.shape in round }
            .map { it to Rect.of(fm.map(it.outline)) }
            .filter { it.second.width > 8 || it.second.height > 8 }
            .sortedByDescending { it.second.width * it.second.height }
            .take(8)
            .forEach { (pp, r) ->
                items += LineItem(Pt(r.left - 2, r.cy), Pt(r.right + 2, r.cy), Role.CENTER, pp.part.id)
                items += LineItem(Pt(r.cx, r.top - 2), Pt(r.cx, r.bottom + 2), Role.CENTER, pp.part.id)
            }

        // Side view, full.
        for (pp in side.sortedBy { it.centerDepth }) {
            items += PolyItem(sm.map(pp.outline), true, Role.OUTLINE_THICK, Fill(FillKind.PART, pp.part.color, 0.92), holes = listOfNotNull(pp.hole?.let(sm::map)), partId = pp.part.id)
        }
        // Cutting plane A–A shown on the side view (z = 0 is u = 0 in both side views).
        val planeX = sm.map(Pt(0.0, 0.0)).x
        val pTop = sideRect.top - 6; val pBot = sideRect.bottom + 6
        items += LineItem(Pt(planeX, pTop), Pt(planeX, pBot), Role.CENTER)
        val arrowDir = if (o.projection == Projection.THIRD_ANGLE) -1.0 else 1.0 // arrows point toward the viewing direction
        for (y in listOf(pTop, pBot)) {
            items += LineItem(Pt(planeX, y), Pt(planeX + 5 * arrowDir, y), Role.OUTLINE_THICK)
            items += PolyItem(Geometry2D.arrowHead(Pt(planeX, y), Pt(planeX + 6 * arrowDir, y), 2.2, 0.8), true, Role.OUTLINE_THICK, Fill(FillKind.INK))
            items += TextItem(Pt(planeX + 3 * arrowDir, y + if (y == pTop) -1.5 else 4.0), "A", 3.5, Role.TEXT, Align.MIDDLE, bold = true)
        }

        // Dimensions (overall envelope).
        val e = t.envelope
        val prefix = if (e.source == MeasureSource.AI_ESTIMATE) "≈" else ""
        fun dimText(mm: Double) = prefix + Units.length(mm, o.unit, withUnit = false, tolerancePct = e.tolerancePct)
        val fl = fm.map(Pt(-e.widthMm / 2, -e.heightMm / 2)); val fr = fm.map(Pt(e.widthMm / 2, -e.heightMm / 2))
        items += dimension(fl, fr, Pt(0.0, 1.0), 8.0, dimText(e.widthMm))
        val sTop = sm.map(Pt(0.0, e.heightMm / 2)); val sBot = sm.map(Pt(0.0, -e.heightMm / 2))
        val sx = sideRect.right
        items += dimension(Pt(sx, sBot.y), Pt(sx, sTop.y), Pt(1.0, 0.0), 7.0, dimText(e.heightMm))
        val sl = sm.map(Pt(-e.depthMm / 2, -e.heightMm / 2)); val sr = sm.map(Pt(e.depthMm / 2, -e.heightMm / 2))
        items += dimension(Pt(min(sl.x, sr.x), sl.y), Pt(max(sl.x, sr.x), sl.y), Pt(0.0, 1.0), 14.0, dimText(e.depthMm))

        // Labels
        items += TextItem(Pt(frontRect.cx, frontRect.top - 7), "SECTION A–A", 3.5, Role.TITLE, Align.MIDDLE, bold = true)
        items += TextItem(Pt(sideRect.cx, sideRect.top - 16), if (o.projection == Projection.THIRD_ANGLE) "VIEW FROM RIGHT" else "VIEW FROM LEFT", 3.5, Role.TITLE, Align.MIDDLE, bold = true)
        if (removed.isNotEmpty()) {
            val names = removed.joinToString(", ") { it.part.name }
            val lines = TextWrap.wrap("Removed by section A–A: $names", 1.8, frontRect.width + 30)
            lines.take(2).forEachIndexed { i, l -> items += TextItem(Pt(frontRect.left - 18, frontRect.bottom + 16 + i * 3.0), l, 1.8, Role.SMALL_TEXT) }
        }
        if (withBalloons) {
            val region = Rect(frontRect.left - 13, viewRect.top + 14, frontRect.right + GAP / 2, viewRect.bottom - 6)
            items += balloons(anchors, region)
        }
        return items to (frontRect to sideRect)
    }

    private fun balloons(anchors: Map<String, Pt>, region: Rect): List<Item> {
        val items = ArrayList<Item>()
        val placed = Callouts.layout(
            anchors.map { Callouts.Request(it.key, it.value) },
            leftX = region.left, rightX = region.right, top = region.top, bottom = region.bottom, centerX = region.cx, maxSpacing = 8.0,
        )
        val r = 3.2
        for (pl in placed) {
            val n = itemNumbers[pl.id] ?: continue
            val d = pl.anchor - pl.label
            val len = d.dist(Pt(0.0, 0.0)).coerceAtLeast(1e-6)
            val edge = pl.label + d * (r / len)
            items += LineItem(pl.anchor, edge, Role.LEADER, pl.id)
            items += CircleItem(pl.anchor, 0.6, Role.LEADER, Fill(FillKind.INK), pl.id)
            items += CircleItem(pl.label, r, Role.BALLOON, Fill(FillKind.PAPER), pl.id)
            items += TextItem(Pt(pl.label.x, pl.label.y + 0.9), n.toString(), 2.5, Role.BALLOON_TEXT, Align.MIDDLE, bold = true, partId = pl.id)
        }
        return items
    }

    /** ISO 129 style linear dimension between [a] and [b], offset by [offset] mm along [dir]. */
    private fun dimension(a: Pt, b: Pt, dir: Pt, offset: Double, text: String): List<Item> {
        val items = ArrayList<Item>()
        val gap = 1.0; val over = 2.0
        val da = a + dir * offset; val db = b + dir * offset
        items += LineItem(a + dir * gap, a + dir * (offset + over), Role.DIMENSION)
        items += LineItem(b + dir * gap, b + dir * (offset + over), Role.DIMENSION)
        items += LineItem(da, db, Role.DIMENSION)
        items += PolyItem(Geometry2D.arrowHead(db, da, 2.5, 0.65), true, Role.DIMENSION, Fill(FillKind.INK))
        items += PolyItem(Geometry2D.arrowHead(da, db, 2.5, 0.65), true, Role.DIMENSION, Fill(FillKind.INK))
        val mid = (da + db) * 0.5
        val vertical = kotlin.math.abs(a.x - b.x) < 1e-6
        items += if (vertical) TextItem(Pt(mid.x + 4.2, mid.y), text, 2.5, Role.DIM_TEXT, Align.MIDDLE, rotationDeg = -90.0)
        else TextItem(Pt(mid.x, mid.y + (if (dir.y > 0) -1.0 else -1.0)), text, 2.5, Role.DIM_TEXT, Align.MIDDLE)
        return items
    }

    // ── frame, title block, tables ────────────────────────────────────────────────────────────

    private fun rect(r: Rect) = listOf(Pt(r.left, r.top), Pt(r.right, r.top), Pt(r.right, r.bottom), Pt(r.left, r.bottom))

    private fun frameItems(): List<Item> {
        val items = ArrayList<Item>()
        items += PolyItem(rect(frame), true, Role.BORDER)
        // Centring marks (ISO 5457)
        items += LineItem(Pt(W / 2, 5.0), Pt(W / 2, frame.top), Role.BORDER)
        items += LineItem(Pt(W / 2, H - 5.0), Pt(W / 2, frame.bottom), Role.BORDER)
        items += LineItem(Pt(5.0, H / 2), Pt(frame.left, H / 2), Role.BORDER)
        items += LineItem(Pt(W - 5.0, H / 2), Pt(frame.right, H / 2), Role.BORDER)
        return items
    }

    private fun titleBlock(sheetTitle: String, scaleLabel: String, n: Int, total: Int): List<Item> {
        val items = ArrayList<Item>()
        val r = titleRect
        items += PolyItem(rect(r), true, Role.FRAME, Fill(FillKind.PAPER))
        val rows = listOf(14.0, 8.0, 8.0, 8.0, 8.0)
        var y = r.top
        val ys = rows.map { y += it; y }
        ys.dropLast(1).forEach { items += LineItem(Pt(r.left, it), Pt(r.right, it), Role.FRAME) }
        val split = r.left + r.width * 0.68
        items += LineItem(Pt(split, r.top), Pt(split, ys[0]), Role.FRAME)
        fun cells(rowTop: Double, rowBottom: Double, fracs: List<Double>, labels: List<Pair<String, String>>) {
            var x = r.left
            fracs.forEachIndexed { i, f ->
                val w = r.width * f
                if (i > 0) items += LineItem(Pt(x, rowTop), Pt(x, rowBottom), Role.FRAME)
                items += TextItem(Pt(x + 1.2, rowTop + 2.4), labels[i].first, 1.6, Role.SMALL_TEXT)
                items += TextItem(Pt(x + 1.2, rowBottom - 1.4), TextMetrics.fit(labels[i].second, 2.4, w - 2.5), 2.4, Role.TEXT, bold = i == 0)
                x += w
            }
        }
        val title = t.subject.name + if (o.variantLabel.isNotEmpty()) " — ${o.variantLabel}" else ""
        items += TextItem(Pt(r.left + 2, r.top + 3.2), "TITLE", 1.6, Role.SMALL_TEXT)
        val titleLines = TextWrap.wrap(title, 3.8, split - r.left - 4)
        titleLines.take(2).forEachIndexed { i, l -> items += TextItem(Pt(r.left + 2, r.top + 7.6 + i * 4.6), l, 3.8, Role.TITLE, bold = true) }
        items += projectionSymbol(Pt(split + (r.right - split) / 2 - 2, r.top + 7.5))
        items += TextItem(Pt(r.right - 1.5, r.top + 13.0), o.projection.label.uppercase(), 1.6, Role.SMALL_TEXT, Align.END)
        cells(ys[0], ys[1], listOf(0.5, 0.25, 0.25), listOf("DRAWING" to sheetTitle, "SCALE" to scaleLabel, "UNITS" to o.unit.symbol))
        cells(ys[1], ys[2], listOf(0.5, 0.25, 0.25), listOf("DWG NO." to o.drawingNumber, "SHEET" to "$n / $total", "DATE" to o.date))
        val tol = "±${Units.round(t.envelope.tolerancePct, 2)} % · " + when (t.envelope.source) {
            MeasureSource.AR_MEASURED -> "overall size AR-measured"
            MeasureSource.USER -> "overall size user-entered"
            MeasureSource.AI_ESTIMATE -> "AI estimate from photo"
        }
        cells(ys[2], ys[3], listOf(0.68, 0.32), listOf("GENERAL TOLERANCE" to tol, "DRAWN" to o.author))
        items += TextItem(Pt(r.cx, ys[4] - 2.6), "REFERENCE ONLY — NOT CERTIFIED FOR MANUFACTURE OR COMPLIANCE", 1.9, Role.TEXT, Align.MIDDLE, bold = true)
        return items
    }

    /** ISO 5456-2 projection symbol: a truncated cone in side view next to its end view. */
    private fun projectionSymbol(c: Pt): List<Item> {
        // Third angle: end view on the right of the side view; first angle: on the left.
        val dir = if (o.projection == Projection.THIRD_ANGLE) 1.0 else -1.0
        val side = c.x - 8 * dir
        val end = c.x + 8 * dir
        val bigX = side - 5 * dir   // large end faces away from the end view
        val smallX = side + 5 * dir
        return listOf(
            PolyItem(listOf(Pt(bigX, c.y - 4), Pt(smallX, c.y - 2), Pt(smallX, c.y + 2), Pt(bigX, c.y + 4)), true, Role.OUTLINE_THIN),
            CircleItem(Pt(end, c.y), 4.0, Role.OUTLINE_THIN),
            CircleItem(Pt(end, c.y), 2.0, Role.OUTLINE_THIN),
            LineItem(Pt(min(bigX, end - 5.5), c.y), Pt(max(bigX, end + 5.5), c.y), Role.CENTER),
            LineItem(Pt(end, c.y - 5.5), Pt(end, c.y + 5.5), Role.CENTER),
        )
    }

    private fun bomItems(r: Rect): List<Item> {
        val items = ArrayList<Item>()
        items += TextItem(Pt(r.left, r.top + 4), "PARTS LIST", 3.5, Role.TITLE, bold = true)
        val rows = t.parts.take(bomCapacity).map { p ->
            val src = when (p.dimensionSource) {
                MeasureSource.AR_MEASURED -> "AR"
                MeasureSource.USER -> "User"
                MeasureSource.AI_ESTIMATE -> "AI"
            }
            listOf(itemNumbers[p.id].toString(), p.name, p.material, Units.size(p.sizeMm, o.unit, t.envelope.tolerancePct), src)
        }
        items += table(Rect(r.left, r.top + 7, r.right, r.bottom), listOf("#" to 0.06, "Part" to 0.3, "Material" to 0.3, "Size W×H×D" to 0.26, "Src" to 0.08), rows, bomRowH, 2.0)
        if (t.parts.size > bomCapacity) {
            items += TextItem(Pt(r.left, r.bottom), "… ${t.parts.size - bomCapacity} more on the parts list sheet", 1.8, Role.SMALL_TEXT)
        }
        return items
    }

    private fun table(r: Rect, cols: List<Pair<String, Double>>, rows: List<List<String>>, rowH: Double, textSize: Double): List<Item> {
        val items = ArrayList<Item>()
        val total = cols.sumOf { it.second }
        val widths = cols.map { r.width * it.second / total }
        val height = rowH * (rows.size + 1)
        items += PolyItem(rect(Rect(r.left, r.top, r.right, r.top + rowH)), true, Role.TABLE_LINE, Fill(FillKind.ACCENT_SOFT))
        items += PolyItem(rect(Rect(r.left, r.top, r.right, r.top + height)), true, Role.TABLE_LINE)
        var x = r.left
        widths.forEachIndexed { i, w ->
            if (i > 0) items += LineItem(Pt(x, r.top), Pt(x, r.top + height), Role.TABLE_LINE)
            items += TextItem(Pt(x + 1.2, r.top + rowH - 1.7), cols[i].first.uppercase(), textSize, Role.TABLE_HEADER, bold = true)
            x += w
        }
        rows.forEachIndexed { ri, row ->
            val top = r.top + rowH * (ri + 1)
            items += LineItem(Pt(r.left, top), Pt(r.right, top), Role.TABLE_LINE)
            var cx = r.left
            row.forEachIndexed { ci, cell ->
                items += TextItem(Pt(cx + 1.2, top + rowH - 1.7), TextMetrics.fit(cell, textSize, widths[ci] - 2.4), textSize, Role.TABLE_TEXT)
                cx += widths[ci]
            }
        }
        return items
    }

    private fun columnText(sections: List<Pair<String, List<String>>>): List<Item> {
        val items = ArrayList<Item>()
        var y = columnRect.top + 4
        for ((title, lines) in sections) {
            if (y > columnRect.bottom - 8) break
            items += TextItem(Pt(columnRect.left, y), title, 3.0, Role.TITLE, bold = true); y += 5.5
            for (entry in lines) {
                for (l in TextWrap.wrap(entry, 2.2, columnRect.width - 2)) {
                    if (y > columnRect.bottom) break
                    items += TextItem(Pt(columnRect.left, y), l, 2.2, Role.TEXT); y += 3.5
                }
                y += 1.2
            }
            y += 4
        }
        return items
    }

    // ── helpers ───────────────────────────────────────────────────────────────────────────────

    private fun pointsOf(i: Item): List<Pt> = when (i) {
        is LineItem -> listOf(i.a, i.b)
        is PolyItem -> i.points
        is CircleItem -> listOf(Pt(i.c.x - i.r, i.c.y - i.r), Pt(i.c.x + i.r, i.c.y + i.r))
        is TextItem -> listOf(i.p, Pt(i.p.x + TextMetrics.width(i.text, i.size), i.p.y))
        is ImageItem -> listOf(Pt(i.x, i.y), Pt(i.x + i.w, i.y + i.h))
    }

    private fun shift(i: Item, d: Pt): Item = when (i) {
        is LineItem -> i.copy(a = i.a + d, b = i.b + d)
        is PolyItem -> i.copy(points = i.points.map { it + d }, holes = i.holes.map { h -> h.map { it + d } })
        is CircleItem -> i.copy(c = i.c + d)
        is TextItem -> i.copy(p = i.p + d)
        is ImageItem -> i.copy(x = i.x + d.x, y = i.y + d.y)
    }

    @Suppress("unused") private fun Part.short() = name.take(18)
}

object FlowPalette {
    private val map = mapOf(
        "power" to "#F59E0B", "electric" to "#F59E0B", "energy" to "#F59E0B",
        "data" to "#3B82F6", "signal" to "#3B82F6",
        "fluid" to "#06B6D4", "water" to "#06B6D4", "coolant" to "#06B6D4",
        "air" to "#94A3B8", "fuel" to "#B45309",
        "torque" to "#7C3AED", "rotation" to "#7C3AED",
        "force" to "#C026D3", "motion" to "#C026D3", "pressure" to "#C026D3",
        "heat" to "#EF4444", "light" to "#EAB308",
        "blood" to "#DC2626", "nerve" to "#EC4899",
        "nutrient" to "#22C55E", "sugar" to "#84CC16", "food" to "#22C55E",
    )

    /** Distinct fallbacks so two unknown kinds on one diagram rarely share a colour. */
    private val extra = listOf("#64748B", "#0D9488", "#A16207", "#4F46E5", "#BE123C", "#15803D")

    fun color(kind: String): String {
        val k = kind.lowercase().trim()
        return map[k] ?: extra[Math.floorMod(k.hashCode(), extra.size)]
    }
}

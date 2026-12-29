package app.unbuilt.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Picture
import android.graphics.RectF
import android.graphics.Typeface
import app.unbuilt.drawing.Align
import app.unbuilt.drawing.CircleItem
import app.unbuilt.drawing.Colors
import app.unbuilt.drawing.DrawingStyle
import app.unbuilt.drawing.FillKind
import app.unbuilt.drawing.ImageItem
import app.unbuilt.drawing.Item
import app.unbuilt.drawing.LineItem
import app.unbuilt.drawing.PolyItem
import app.unbuilt.drawing.Pt
import app.unbuilt.drawing.Role
import app.unbuilt.drawing.Sheet
import app.unbuilt.drawing.Sketch
import app.unbuilt.drawing.TextItem
import kotlin.math.min

/**
 * Draws a drawing-IR [Sheet] on an Android [Canvas] in sheet millimetres. The same code paints
 * the on-screen viewer, PDF pages (vector) and PNG exports, so they always match the SVG output.
 */
class SheetRenderer(private val style: DrawingStyle) {

    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.style = Paint.Style.FILL }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
    private val path = Path()
    private val baseFace: Typeface = when (style.fontFamily) {
        "serif" -> Typeface.SERIF
        "sans-serif" -> Typeface.SANS_SERIF
        else -> Typeface.MONOSPACE
    }
    private val boldFace: Typeface = Typeface.create(baseFace, Typeface.BOLD)
    private val dashes = Role.entries.associateWith { r -> style.dash(r)?.let { d -> DashPathEffect(FloatArray(d.size) { d[it].toFloat() }, 0f) } }

    private fun color(hex: String, alpha: Double = 1.0): Int {
        val rgb = Colors.parse(hex) and 0xFFFFFF
        return ((alpha.coerceIn(0.0, 1.0) * 255).toInt() shl 24) or rgb
    }

    /**
     * @param images logical ref → bitmap (e.g. "photo").
     * @param highlight part id to emphasise; other parts are left as-is.
     */
    fun draw(canvas: Canvas, sheet: Sheet, images: Map<String, Bitmap> = emptyMap(), highlight: String? = null, drawPaper: Boolean = true) {
        if (drawPaper) {
            fill.color = color(style.paper); fill.alpha = 255
            canvas.drawRect(0f, 0f, sheet.widthMm.toFloat(), sheet.heightMm.toFloat(), fill)
        }
        if (style.glow) {
            // Cheap glow that also survives PDF: a wide translucent stroke under each line.
            for (item in sheet.items) if (item !is TextItem && item.role != Role.SHADE && item.role != Role.HATCH) drawItem(canvas, item, images, glowPass = true)
        }
        for (item in sheet.items) drawItem(canvas, item, images, glowPass = false)
        if (highlight != null) drawHighlight(canvas, sheet, highlight)
    }

    private fun jitterFor(role: Role) = if (role == Role.SHADE || role == Role.HATCH) style.jitter * 0.3 else style.jitter

    private fun pathOf(points: List<Pt>, closed: Boolean, jitter: Double, into: Path = path, reset: Boolean = true): Path {
        if (reset) into.rewind()
        val pts = Sketch.wobble(points, closed, jitter)
        if (pts.isEmpty()) return into
        into.moveTo(pts[0].x.toFloat(), pts[0].y.toFloat())
        for (i in 1 until pts.size) into.lineTo(pts[i].x.toFloat(), pts[i].y.toFloat())
        if (closed) into.close()
        return into
    }

    private fun setStroke(role: Role, override: String?, glowPass: Boolean) {
        val w = style.weight(role).toFloat()
        stroke.pathEffect = dashes[role]
        if (glowPass) {
            stroke.color = color(override ?: style.color(role), 0.28)
            stroke.strokeWidth = w * 4f + 0.4f
        } else {
            stroke.color = color(override ?: style.color(role))
            stroke.strokeWidth = w
        }
    }

    private fun drawItem(canvas: Canvas, item: Item, images: Map<String, Bitmap>, glowPass: Boolean) {
        val jitter = jitterFor(item.role)
        when (item) {
            is LineItem -> {
                setStroke(item.role, item.color, glowPass)
                if (jitter > 0) canvas.drawPath(pathOf(listOf(item.a, item.b), false, jitter), stroke)
                else canvas.drawLine(item.a.x.toFloat(), item.a.y.toFloat(), item.b.x.toFloat(), item.b.y.toFloat(), stroke)
            }
            is PolyItem -> {
                if (item.points.isEmpty()) return
                pathOf(item.points, item.closed, jitter)
                for (h in item.holes) pathOf(h, true, jitter, reset = false)
                path.fillType = Path.FillType.EVEN_ODD
                val f = item.fill
                if (f != null && !glowPass) {
                    val hex = if (item.color != null && f.kind == FillKind.ACCENT) item.color!! else Colors.fill(f, style)
                    fill.color = color(hex, f.alpha)
                    canvas.drawPath(path, fill)
                    if (item.role == Role.SHADE) {
                        // Hairline in the fill colour hides seams between shading triangles.
                        stroke.pathEffect = null; stroke.color = fill.color; stroke.strokeWidth = 0.08f
                        canvas.drawPath(path, stroke)
                        return
                    }
                }
                if (item.role == Role.SHADE || !item.stroke) return
                setStroke(item.role, item.color, glowPass)
                canvas.drawPath(path, stroke)
            }
            is CircleItem -> {
                val cx = item.c.x.toFloat(); val cy = item.c.y.toFloat(); val r = item.r.toFloat()
                item.fill?.takeIf { !glowPass }?.let {
                    fill.color = color(if (item.color != null && it.kind == FillKind.ACCENT) item.color!! else Colors.fill(it, style), it.alpha)
                    canvas.drawCircle(cx, cy, r, fill)
                }
                setStroke(item.role, item.color, glowPass)
                if (jitter > 0) {
                    val ring = (0 until 40).map { i -> val a = i * Math.PI * 2 / 40; Pt(item.c.x + item.r * kotlin.math.cos(a), item.c.y + item.r * kotlin.math.sin(a)) }
                    canvas.drawPath(pathOf(ring, true, jitter), stroke)
                } else canvas.drawCircle(cx, cy, r, stroke)
            }
            is TextItem -> drawText(canvas, item)
            is ImageItem -> {
                if (glowPass) return
                val bmp = images[item.ref]
                val dst = RectF(item.x.toFloat(), item.y.toFloat(), (item.x + item.w).toFloat(), (item.y + item.h).toFloat())
                if (bmp == null) {
                    fill.color = color(Colors.mix(style.paper, style.ink, 0.08)); canvas.drawRect(dst, fill)
                } else {
                    // Fit (meet) inside the box, centred.
                    val s = min(dst.width() / bmp.width, dst.height() / bmp.height)
                    val w = bmp.width * s; val h = bmp.height * s
                    val r = RectF(dst.centerX() - w / 2, dst.centerY() - h / 2, dst.centerX() + w / 2, dst.centerY() + h / 2)
                    canvas.drawBitmap(bmp, null, r, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
                }
            }
        }
    }

    private fun drawText(canvas: Canvas, item: TextItem) {
        text.color = color(item.color ?: style.color(item.role))
        text.typeface = if (item.bold) boldFace else baseFace
        text.textSize = (item.size * 1.03).toFloat()
        text.textAlign = when (item.align) { Align.START -> Paint.Align.LEFT; Align.MIDDLE -> Paint.Align.CENTER; Align.END -> Paint.Align.RIGHT }
        val x = item.p.x.toFloat(); val y = item.p.y.toFloat()
        if (item.rotationDeg != 0.0) {
            canvas.save(); canvas.rotate(item.rotationDeg.toFloat(), x, y)
            canvas.drawText(item.text, x, y, text)
            canvas.restore()
        } else canvas.drawText(item.text, x, y, text)
    }

    private fun drawHighlight(canvas: Canvas, sheet: Sheet, id: String) {
        val accent = style.accent
        for (item in sheet.items) {
            if (item.partId != id) continue
            when (item) {
                is PolyItem -> if (item.closed && item.points.size >= 3 && item.role != Role.SHADE) {
                    pathOf(item.points, true, 0.0)
                    fill.color = color(accent, 0.22); canvas.drawPath(path, fill)
                    stroke.pathEffect = null; stroke.color = color(accent); stroke.strokeWidth = (style.thick * 1.6).toFloat()
                    canvas.drawPath(path, stroke)
                } else if (!item.closed) {
                    pathOf(item.points, false, 0.0)
                    stroke.pathEffect = null; stroke.color = color(accent); stroke.strokeWidth = (style.thick * 1.2).toFloat()
                    canvas.drawPath(path, stroke)
                }
                is LineItem -> if (item.role == Role.LEADER) {
                    stroke.pathEffect = null; stroke.color = color(accent); stroke.strokeWidth = (style.thin * 2).toFloat()
                    canvas.drawLine(item.a.x.toFloat(), item.a.y.toFloat(), item.b.x.toFloat(), item.b.y.toFloat(), stroke)
                }
                is CircleItem -> if (item.role == Role.BALLOON) {
                    fill.color = color(accent); canvas.drawCircle(item.c.x.toFloat(), item.c.y.toFloat(), item.r.toFloat(), fill)
                }
                is TextItem -> if (item.role == Role.BALLOON_TEXT) {
                    drawText(canvas, item.copy(color = style.paper))
                }
                else -> Unit
            }
        }
    }

    /** Records the sheet once so the viewer can redraw it cheaply at any zoom. */
    fun record(sheet: Sheet, images: Map<String, Bitmap> = emptyMap(), highlight: String? = null): Picture {
        val pic = Picture()
        val c = pic.beginRecording(kotlin.math.ceil(sheet.widthMm).toInt(), kotlin.math.ceil(sheet.heightMm).toInt())
        draw(c, sheet, images, highlight)
        pic.endRecording()
        return pic
    }

    /** Renders to a bitmap [widthPx] wide (height follows the sheet's aspect ratio). */
    fun toBitmap(sheet: Sheet, widthPx: Int, images: Map<String, Bitmap> = emptyMap()): Bitmap {
        val scale = widthPx / sheet.widthMm.toFloat()
        val h = (sheet.heightMm * scale).toInt().coerceAtLeast(1)
        val bmp = Bitmap.createBitmap(widthPx, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.scale(scale, scale)
        draw(c, sheet, images)
        return bmp
    }
}

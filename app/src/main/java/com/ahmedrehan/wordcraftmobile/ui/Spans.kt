package com.ahmedrehan.wordcraftmobile.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.Spanned
import android.text.TextPaint
import android.text.style.AlignmentSpan
import android.text.style.LeadingMarginSpan
import android.text.style.LineBackgroundSpan
import android.text.style.LineHeightSpan
import android.text.style.MetricAffectingSpan
import android.text.style.ReplacementSpan
import android.text.style.UpdateLayout
import com.ahmedrehan.wordcraftmobile.doc.Align
import com.ahmedrehan.wordcraftmobile.doc.Bidi
import com.ahmedrehan.wordcraftmobile.doc.Border
import com.ahmedrehan.wordcraftmobile.doc.DocxWriter
import com.ahmedrehan.wordcraftmobile.doc.ListKind
import com.ahmedrehan.wordcraftmobile.doc.ParaProps
import com.ahmedrehan.wordcraftmobile.doc.Table
import kotlin.math.max

/** A run's font by Word name; bold and italic from the style spans are applied on top. */
class FontSpan(val name: String) : MetricAffectingSpan() {
    override fun updateDrawState(tp: TextPaint) = apply(tp)
    override fun updateMeasureState(tp: TextPaint) = apply(tp)

    private fun apply(p: TextPaint) {
        val st = p.typeface?.style ?: 0
        p.typeface = Fonts.resolve(name, st and Typeface.BOLD != 0, st and Typeface.ITALIC != 0)
    }
}

/** A run's size in points, relative to the size the base text stands for. */
class SizeSpan(val pt: Float) : MetricAffectingSpan() {
    override fun updateDrawState(tp: TextPaint) {
        tp.textSize = tp.textSize * pt / Metrics.basePt
    }

    override fun updateMeasureState(tp: TextPaint) {
        tp.textSize = tp.textSize * pt / Metrics.basePt
    }
}

/**
 * Everything a paragraph carries: alignment, indents, spacing, list marker, shading and borders. One span per
 * paragraph, always covering it exactly; [ParaNormalizer] keeps it so while the user types.
 */
class ParaSpan(val props: ParaProps, private val number: Int = -1) :
    LeadingMarginSpan, LineHeightSpan.WithDensity, LineBackgroundSpan, AlignmentSpan, UpdateLayout {

    fun withNumber(n: Int) = ParaSpan(props, n)

    private fun listStart(): Float =
        if (props.indentStartPt > 0f) props.indentStartPt else DocxWriter.LIST_INDENT_PT + props.listLevel * DocxWriter.LIST_HANGING_PT

    // ---- alignment -----------------------------------------------------------------------------------

    override fun getAlignment(): Layout.Alignment = when (props.align) {
        Align.CENTER -> Layout.Alignment.ALIGN_CENTER
        Align.END -> Layout.Alignment.ALIGN_OPPOSITE
        else -> Layout.Alignment.ALIGN_NORMAL
    }

    // ---- start margin and list marker ----------------------------------------------------------------

    override fun getLeadingMargin(first: Boolean): Int {
        val k = Metrics.pxPerPt
        val v = if (props.list != ListKind.NONE) {
            if (first) listStart() - DocxWriter.LIST_HANGING_PT else listStart()
        } else {
            if (first) props.indentStartPt + props.firstLinePt else props.indentStartPt
        }
        return (max(0f, v) * k).toInt()
    }

    override fun drawLeadingMargin(
        c: Canvas, p: Paint, x: Int, dir: Int, top: Int, baseline: Int, bottom: Int,
        text: CharSequence, start: Int, end: Int, first: Boolean, layout: Layout?,
    ) {
        if (!first || props.list == ListKind.NONE) return
        val k = Metrics.pxPerPt
        val marker = if (props.list == ListKind.BULLET) "•" else "${if (number >= 0) number else countNumber(text, start)}."
        val paint = Paint(p)
        paint.typeface = Fonts.resolve(Metrics.defaultFont, false, false)
        paint.textSize = Metrics.basePt * k
        paint.color = 0xFF000000.toInt()
        val w = paint.measureText(marker)
        val from = (listStart() - DocxWriter.LIST_HANGING_PT) * k
        val xx = if (dir > 0) x + from else x - from - w
        c.drawText(marker, xx, baseline.toFloat(), paint)
    }

    private fun countNumber(text: CharSequence, start: Int): Int {
        val sp = text as? Spanned ?: return 1
        var n = 1
        var pos = start
        while (pos > 0) {
            var ps = pos - 1
            while (ps > 0 && text[ps - 1] != '\n') ps--
            val prev = sp.getSpans(ps, ps, ParaSpan::class.java).firstOrNull { sp.getSpanStart(it) == ps } ?: break
            if (prev.props.list != ListKind.NUMBER || prev.props.listLevel != props.listLevel) break
            n++
            pos = ps
        }
        return n
    }

    // ---- spacing ---------------------------------------------------------------------------------------

    override fun chooseHeight(text: CharSequence, start: Int, end: Int, spanstartv: Int, lineHeight: Int, fm: Paint.FontMetricsInt) {
        val k = Metrics.pxPerPt
        val sp = text as? Spanned
        val ps = sp?.getSpanStart(this) ?: start
        val pe = sp?.getSpanEnd(this) ?: end
        if (props.lineMult != 1f) {
            val extra = ((props.lineMult - 1f) * (fm.descent - fm.ascent)).toInt()
            fm.ascent -= extra
            fm.top -= extra
        }
        if (start <= ps && props.spaceBeforePt > 0f) {
            val d = (props.spaceBeforePt * k).toInt()
            fm.ascent -= d
            fm.top -= d
        }
        if (end >= pe && props.spaceAfterPt > 0f) {
            val d = (props.spaceAfterPt * k).toInt()
            fm.descent += d
            fm.bottom += d
        }
    }

    override fun chooseHeight(text: CharSequence, start: Int, end: Int, spanstartv: Int, lineHeight: Int, fm: Paint.FontMetricsInt, paint: TextPaint) =
        chooseHeight(text, start, end, spanstartv, lineHeight, fm)

    // ---- shading and borders -----------------------------------------------------------------------------

    override fun drawBackground(
        c: Canvas, p: Paint, left: Int, right: Int, top: Int, baseline: Int, bottom: Int,
        text: CharSequence, start: Int, end: Int, lnum: Int,
    ) {
        val box = props.border?.takeIf { !it.isEmpty }
        if (box == null && props.shade == null) return
        val k = Metrics.pxPerPt
        val sp = text as? Spanned
        val ps = sp?.getSpanStart(this) ?: start
        val pe = sp?.getSpanEnd(this) ?: end
        val rtl = Bidi.firstStrongRtl(text.subSequence(ps, pe)) ?: Metrics.defaultRtl
        val startIndent = if (props.list != ListKind.NONE) listStart() - DocxWriter.LIST_HANGING_PT else props.indentStartPt
        val l = left + (if (rtl) props.indentEndPt else startIndent) * k
        val r = right - (if (rtl) startIndent else props.indentEndPt) * k
        val firstLine = start <= ps
        val lastLine = end >= pe
        val t = top + if (firstLine) props.spaceBeforePt * k else 0f
        val b = bottom - if (lastLine) props.spaceAfterPt * k else 0f
        props.shade?.let {
            val fill = Paint()
            fill.color = 0xFF000000.toInt() or it
            c.drawRect(l, t, r, b, fill)
        }
        if (box != null) {
            if (firstLine) box.top?.let { line(c, it, l, t + half(it, k), r, t + half(it, k), k) }
            if (lastLine) box.bottom?.let { line(c, it, l, b - half(it, k), r, b - half(it, k), k) }
            box.left?.let { line(c, it, l + half(it, k), t, l + half(it, k), b, k) }
            box.right?.let { line(c, it, r - half(it, k), t, r - half(it, k), b, k) }
        }
    }

    private fun half(b: Border, k: Float) = max(1f, b.widthPt * k) / 2f

    companion object {
        fun line(c: Canvas, b: Border, x1: Float, y1: Float, x2: Float, y2: Float, k: Float) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            p.style = Paint.Style.STROKE
            p.color = 0xFF000000.toInt() or b.color
            val w = max(1f, b.widthPt * k)
            p.strokeWidth = w
            when (b.style) {
                "dashed" -> p.pathEffect = DashPathEffect(floatArrayOf(w * 4, w * 2), 0f)
                "dotted" -> p.pathEffect = DashPathEffect(floatArrayOf(w, w * 2), 0f)
                "double" -> {
                    p.strokeWidth = max(1f, w / 3f)
                    val dx = if (y1 == y2) 0f else w / 2f
                    val dy = if (y1 == y2) w / 2f else 0f
                    c.drawLine(x1 - dx, y1 - dy, x2 - dx, y2 - dy, p)
                    c.drawLine(x1 + dx, y1 + dy, x2 + dx, y2 + dy, p)
                    return
                }
            }
            c.drawLine(x1, y1, x2, y2, p)
        }
    }
}

/** A picture in the text: one object character that draws a bitmap at a size given in points. */
class PicSpan(val data: ByteArray, val ext: String, val widthPt: Float, val heightPt: Float) : ReplacementSpan() {
    private var bmp: Bitmap? = null
    private var tried = false

    fun bitmap(): Bitmap? {
        if (!tried) {
            tried = true
            try {
                val o = BitmapFactory.Options()
                o.inJustDecodeBounds = true
                BitmapFactory.decodeByteArray(data, 0, data.size, o)
                var s = 1
                while (o.outWidth / s > 1600 || o.outHeight / s > 1600) s *= 2
                val d = BitmapFactory.Options()
                d.inSampleSize = s
                bmp = BitmapFactory.decodeByteArray(data, 0, data.size, d)
            } catch (_: Throwable) {
                bmp = null
            }
        }
        return bmp
    }

    /** The size to draw at, in pixels, shrunk to fit the line. */
    fun sizePx(): Pair<Float, Float> {
        val k = Metrics.pxPerPt
        var w = widthPt * k
        var h = heightPt * k
        val maxW = Metrics.contentWidthPx
        if (w > maxW && maxW > 0f) {
            h *= maxW / w
            w = maxW
        }
        return w to h
    }

    override fun getSize(paint: Paint, text: CharSequence?, start: Int, end: Int, fm: Paint.FontMetricsInt?): Int {
        val (w, h) = sizePx()
        if (fm != null) {
            fm.ascent = -h.toInt()
            fm.top = fm.ascent
            fm.descent = 0
            fm.bottom = 0
        }
        return w.toInt()
    }

    override fun draw(canvas: Canvas, text: CharSequence?, start: Int, end: Int, x: Float, top: Int, y: Int, bottom: Int, paint: Paint) {
        val (w, h) = sizePx()
        val dst = RectF(x, y - h, x + w, y.toFloat())
        val b = bitmap()
        if (b != null) {
            canvas.drawBitmap(b, null, dst, Paint(Paint.FILTER_BITMAP_FLAG))
        } else {
            val p = Paint()
            p.style = Paint.Style.STROKE
            p.color = 0xFF888888.toInt()
            canvas.drawRect(dst, p)
        }
    }
}

/** A table in the text: one object character on a paragraph of its own. Immutable; editing swaps the span. */
class TableSpan(val table: Table) : ReplacementSpan() {
    private var cachedW = -1f
    private var cachedK = -1f
    private var cached: TableRender.TLayout? = null

    fun layout(): TableRender.TLayout {
        val w = Metrics.contentWidthPx
        val k = Metrics.pxPerPt
        val c = cached
        if (c != null && cachedW == w && cachedK == k) return c
        val n = TableRender.layout(table, w, k)
        cached = n
        cachedW = w
        cachedK = k
        return n
    }

    override fun getSize(paint: Paint, text: CharSequence?, start: Int, end: Int, fm: Paint.FontMetricsInt?): Int {
        val l = layout()
        if (fm != null) {
            fm.ascent = -l.totalH.toInt()
            fm.top = fm.ascent
            fm.descent = 0
            fm.bottom = 0
        }
        return Metrics.contentWidthPx.toInt()
    }

    override fun draw(canvas: Canvas, text: CharSequence?, start: Int, end: Int, x: Float, top: Int, y: Int, bottom: Int, paint: Paint) {
        val l = layout()
        TableRender.draw(canvas, table, l, x, y - l.totalH, 0, table.rows.size)
    }
}

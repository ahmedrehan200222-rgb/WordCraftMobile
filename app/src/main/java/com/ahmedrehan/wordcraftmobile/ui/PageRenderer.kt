package com.ahmedrehan.wordcraftmobile.ui

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.os.Build
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import com.ahmedrehan.wordcraftmobile.doc.Align
import com.ahmedrehan.wordcraftmobile.doc.Bidi
import com.ahmedrehan.wordcraftmobile.doc.ListKind
import com.ahmedrehan.wordcraftmobile.doc.PageSetup
import com.ahmedrehan.wordcraftmobile.doc.ParaProps
import com.ahmedrehan.wordcraftmobile.doc.Table
import java.io.OutputStream

/** The text cut into pages the way a printer would: page size, margins, page breaks and the page border. */
class PageModel(val setup: PageSetup, val pages: List<Page>) {
    val unitW: Float get() = setup.widthPt * Metrics.PAGE_UNIT
    val unitH: Float get() = setup.heightPt * Metrics.PAGE_UNIT
}

class Page {
    val ops = ArrayList<Op>()
}

sealed class Op

class ParaOp(
    val layout: StaticLayout,
    val first: Int,
    val last: Int,
    val x: Float,
    val y: Float,
    val srcStart: Int,
) : Op()

class TableOp(
    val table: Table,
    val tl: TableRender.TLayout,
    val rowFrom: Int,
    val rowTo: Int,
    val x: Float,
    val y: Float,
    val srcStart: Int,
) : Op()

object PageRenderer {
    private val U get() = Metrics.PAGE_UNIT

    fun build(sp: Spanned, setup: PageSetup): PageModel {
        val contentW = setup.contentWidthPt * U
        return Metrics.asPage(contentW) { paginate(sp, setup, contentW) }
    }

    private fun paginate(sp: Spanned, setup: PageSetup, contentW: Float): PageModel {
        val pages = ArrayList<Page>()
        val left = setup.marginLeftPt * U
        val top = setup.marginTopPt * U
        val bottom = (setup.heightPt - setup.marginBottomPt) * U
        var page = Page()
        pages.add(page)
        var y = top
        fun newPage() {
            page = Page()
            pages.add(page)
            y = top
        }

        val paint = Metrics.basePaint(U)
        val heur = if (Metrics.defaultRtl) TextDirectionHeuristics.FIRSTSTRONG_RTL else TextDirectionHeuristics.FIRSTSTRONG_LTR
        val text = sp.toString()
        var prev = ParaProps()
        val numbers = IntArray(10)

        for (r in Bridge.paragraphRanges(text)) {
            val ps = r.first
            val pe = r.last + 1
            val props = sp.getSpans(ps, ps, ParaSpan::class.java).firstOrNull { sp.getSpanStart(it) == ps }?.props ?: prev
            prev = props

            if (props.list == ListKind.NUMBER) {
                val lv = props.listLevel.coerceIn(0, 9)
                numbers[lv]++
                for (i in lv + 1..9) numbers[i] = 0
            } else {
                numbers.fill(0)
            }

            if (props.pageBreakBefore && page.ops.isNotEmpty()) newPage()

            // A paragraph that holds only a table is a block of its own.
            if (pe - ps == 1 && text[ps] == Bridge.OBJ) {
                val ts = sp.getSpans(ps, ps + 1, TableSpan::class.java).firstOrNull()
                if (ts != null) {
                    val tl = TableRender.layout(ts.table, contentW, U)
                    var row = 0
                    while (row < ts.table.rows.size) {
                        var to = row
                        var used = 0f
                        while (to < ts.table.rows.size && (to == row || y + used + tl.rowH[to] <= bottom)) {
                            used += tl.rowH[to]
                            to++
                        }
                        if (to == row) to = row + 1
                        if (y + tl.rowH[row] > bottom && page.ops.isNotEmpty()) {
                            newPage()
                            continue
                        }
                        page.ops.add(TableOp(ts.table, tl, row, to, left, y, ps))
                        y += used
                        row = to
                        if (row < ts.table.rows.size) newPage()
                    }
                    continue
                }
            }

            val slice = SpannableStringBuilder(sp, ps, pe)
            for (old in slice.getSpans(0, slice.length, ParaSpan::class.java)) slice.removeSpan(old)
            val num = if (props.list == ListKind.NUMBER) numbers[props.listLevel.coerceIn(0, 9)] else -1
            val body: SpannableStringBuilder
            if (slice.isEmpty()) {
                body = SpannableStringBuilder("​")
            } else {
                body = slice
            }
            body.setSpan(ParaSpan(props, num), 0, body.length, Spanned.SPAN_PARAGRAPH)

            val rtl = Bidi.firstStrongRtl(body) ?: Metrics.defaultRtl
            val width = (contentW - props.indentEndPt * U).coerceAtLeast(U * 20f)
            val x = left + if (rtl) props.indentEndPt * U else 0f
            val b = StaticLayout.Builder.obtain(body, 0, body.length, paint, width.toInt())
                .setTextDirection(heur)
                .setIncludePad(false)
            if (props.align == Align.JUSTIFY && Build.VERSION.SDK_INT >= 26) b.setJustificationMode(Layout.JUSTIFICATION_MODE_INTER_WORD)
            val layout = b.build()

            var line = 0
            val lc = layout.lineCount
            while (line < lc) {
                val avail = bottom - y
                var last = line
                val lineTop = layout.getLineTop(line)
                while (last + 1 < lc && layout.getLineBottom(last + 1) - lineTop <= avail) last++
                val fits = layout.getLineBottom(last) - lineTop <= avail
                if (!fits && page.ops.isNotEmpty() && y > top + 1f) {
                    newPage()
                    continue
                }
                val h = layout.getLineBottom(last) - lineTop
                page.ops.add(ParaOp(layout, line, last, x, y - lineTop, ps))
                y += h
                line = last + 1
                if (line < lc) newPage()
            }
        }
        return PageModel(setup, pages)
    }

    /** Draws page [index] with its top-left corner at the origin, in page units. */
    fun drawPage(c: Canvas, model: PageModel, index: Int) {
        val s = model.setup
        Metrics.asPage(s.contentWidthPt * U) {
            val w = model.unitW
            val h = model.unitH
            val fill = Paint()
            fill.color = 0xFFFFFFFF.toInt()
            c.drawRect(0f, 0f, w, h, fill)
            drawPageBorder(c, s, w, h)
            for (op in model.pages[index].ops) {
                when (op) {
                    is ParaOp -> {
                        c.save()
                        c.translate(op.x, op.y)
                        c.clipRect(-w, op.layout.getLineTop(op.first).toFloat(), w * 2, op.layout.getLineBottom(op.last).toFloat())
                        op.layout.draw(c)
                        c.restore()
                    }
                    is TableOp -> TableRender.draw(c, op.table, op.tl, op.x, op.y, op.rowFrom, op.rowTo)
                }
            }
        }
    }

    private fun drawPageBorder(c: Canvas, s: PageSetup, w: Float, h: Float) {
        val box = s.border?.takeIf { !it.isEmpty } ?: return
        val sp = s.borderSpacePt * U
        val l: Float
        val t: Float
        val r: Float
        val b: Float
        if (s.borderFromText) {
            l = s.marginLeftPt * U - sp
            t = s.marginTopPt * U - sp
            r = w - s.marginRightPt * U + sp
            b = h - s.marginBottomPt * U + sp
        } else {
            l = sp
            t = sp
            r = w - sp
            b = h - sp
        }
        box.top?.let { ParaSpan.line(c, it, l, t, r, t, U) }
        box.bottom?.let { ParaSpan.line(c, it, l, b, r, b, U) }
        box.left?.let { ParaSpan.line(c, it, l, t, l, b, U) }
        box.right?.let { ParaSpan.line(c, it, r, t, r, b, U) }
    }

    /** The source text offset under a point of page [index] (page units), or -1. */
    fun hitTest(model: PageModel, index: Int, px: Float, py: Float): Int {
        var best = -1
        var bestDist = Float.MAX_VALUE
        for (op in model.pages[index].ops) {
            when (op) {
                is ParaOp -> {
                    val top = op.y + op.layout.getLineTop(op.first)
                    val bottom = op.y + op.layout.getLineBottom(op.last)
                    val d = if (py < top) top - py else if (py > bottom) py - bottom else 0f
                    if (d < bestDist) {
                        bestDist = d
                        val ly = (py - op.y).coerceIn(op.layout.getLineTop(op.first).toFloat(), op.layout.getLineBottom(op.last) - 1f)
                        val line = op.layout.getLineForVertical(ly.toInt())
                        val off = op.layout.getOffsetForHorizontal(line, px - op.x)
                        best = op.srcStart + off.coerceIn(0, (op.layout.text.length - 1).coerceAtLeast(0))
                    }
                }
                is TableOp -> {
                    val top = op.y
                    val bottom = op.y + (op.tl.rowY[op.rowTo - 1] + op.tl.rowH[op.rowTo - 1] - op.tl.rowY[op.rowFrom])
                    val d = if (py < top) top - py else if (py > bottom) py - bottom else 0f
                    if (d < bestDist) {
                        bestDist = d
                        best = op.srcStart
                    }
                }
            }
        }
        return best
    }

    fun exportPdf(model: PageModel, out: OutputStream) {
        val pdf = PdfDocument()
        try {
            for (i in model.pages.indices) {
                val info = PdfDocument.PageInfo.Builder(model.setup.widthPt.toInt(), model.setup.heightPt.toInt(), i + 1).create()
                val page = pdf.startPage(info)
                page.canvas.scale(1f / U, 1f / U)
                drawPage(page.canvas, model, i)
                pdf.finishPage(page)
            }
            pdf.writeTo(out)
        } finally {
            pdf.close()
        }
    }
}

package com.ahmedrehan.wordcraftmobile.ui

import android.graphics.Canvas
import android.graphics.Paint
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import com.ahmedrehan.wordcraftmobile.doc.Table
import kotlin.math.max
import kotlin.math.min

/** Lays out and draws a table at a given scale (pixels per point). */
object TableRender {
    class CellLayout(val x: Float, val w: Float, val layout: StaticLayout?, val shade: Int?)

    class TLayout(
        val rows: List<List<CellLayout>>,
        val rowY: FloatArray,
        val rowH: FloatArray,
        val totalW: Float,
        val totalH: Float,
        val offsetX: Float,
        val pad: Float,
    )

    fun layout(t: Table, widthPx: Float, k: Float): TLayout {
        val cols = t.colCount.coerceAtLeast(1)
        val pts = (0 until cols).map { t.colWidthsPt.getOrNull(it) ?: 72f }
        val sum = pts.sum() * k
        val scale = if (sum > widthPx && sum > 0f) widthPx / sum else 1f
        val colW = pts.map { it * k * scale }
        val totalW = colW.sum()
        val pad = 4f * k
        val minH = Metrics.basePt * k * 1.6f
        val heur = if (Metrics.defaultRtl) TextDirectionHeuristics.FIRSTSTRONG_RTL else TextDirectionHeuristics.FIRSTSTRONG_LTR
        val paint = Metrics.basePaint(k)

        val rows = ArrayList<List<CellLayout>>()
        val rowH = FloatArray(t.rows.size)
        val rowY = FloatArray(t.rows.size)
        var y = 0f
        for ((ri, row) in t.rows.withIndex()) {
            var col = 0
            val cells = ArrayList<CellLayout>()
            var h = minH
            for (cell in row.cells) {
                val span = cell.span.coerceAtLeast(1)
                val from = min(col, cols - 1)
                val to = min(col + span, cols)
                val w = (from until to).sumOf { colW[it].toDouble() }.toFloat()
                var startX = 0f
                for (i in 0 until from) startX += colW[i]
                val x = if (t.rtl) totalW - startX - w else startX
                col += span
                val text = Bridge.cellText(cell)
                val avail = (w - 2 * pad).toInt().coerceAtLeast(1)
                val sl = StaticLayout.Builder.obtain(text, 0, text.length, paint, avail)
                    .setTextDirection(heur)
                    .setIncludePad(false)
                    .build()
                h = max(h, sl.height + 2 * pad)
                cells.add(CellLayout(x, w, sl, cell.shade))
            }
            rows.add(cells)
            rowH[ri] = h
            rowY[ri] = y
            y += h
        }
        val offsetX = if (t.rtl) max(0f, widthPx - totalW) else 0f
        return TLayout(rows, rowY, rowH, totalW, y, offsetX, pad)
    }

    /** Draws rows [rowFrom, rowTo) with the top of the first one at [y]. */
    fun draw(c: Canvas, t: Table, l: TLayout, x: Float, y: Float, rowFrom: Int, rowTo: Int) {
        if (rowFrom >= rowTo || rowFrom >= l.rows.size) return
        val k = Metrics.pxPerPt
        val y0 = l.rowY[rowFrom]
        val fill = Paint()
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG)
        stroke.style = Paint.Style.STROKE
        t.border?.let {
            stroke.color = 0xFF000000.toInt() or it.color
            stroke.strokeWidth = max(1f, it.widthPt * k)
        }
        for (r in rowFrom until min(rowTo, l.rows.size)) {
            val top = y + l.rowY[r] - y0
            val h = l.rowH[r]
            for (cell in l.rows[r]) {
                val left = x + l.offsetX + cell.x
                cell.shade?.let {
                    fill.color = 0xFF000000.toInt() or it
                    c.drawRect(left, top, left + cell.w, top + h, fill)
                }
                if (t.border != null) c.drawRect(left, top, left + cell.w, top + h, stroke)
                cell.layout?.let { sl ->
                    c.save()
                    c.translate(left + l.pad, top + l.pad)
                    sl.draw(c)
                    c.restore()
                }
            }
        }
    }
}

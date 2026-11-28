package com.ahmedrehan.wordcraftmobile.ui

import android.graphics.Typeface
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.text.style.CharacterStyle
import android.text.style.ForegroundColorSpan
import android.text.style.StrikethroughSpan
import android.text.style.StyleSpan
import android.text.style.UnderlineSpan
import com.ahmedrehan.wordcraftmobile.doc.Bidi
import com.ahmedrehan.wordcraftmobile.doc.Block
import com.ahmedrehan.wordcraftmobile.doc.Cell
import com.ahmedrehan.wordcraftmobile.doc.Doc
import com.ahmedrehan.wordcraftmobile.doc.ImageRun
import com.ahmedrehan.wordcraftmobile.doc.PageSetup
import com.ahmedrehan.wordcraftmobile.doc.Para
import com.ahmedrehan.wordcraftmobile.doc.ParaProps
import com.ahmedrehan.wordcraftmobile.doc.Run
import com.ahmedrehan.wordcraftmobile.doc.RunProps
import com.ahmedrehan.wordcraftmobile.doc.Table
import com.ahmedrehan.wordcraftmobile.doc.TextRun
import java.util.TreeSet
import kotlin.math.abs

/**
 * Converts between the document model and the text the editor holds: paragraphs joined by newlines, character
 * formatting as spans, one [ParaSpan] per paragraph, tables and pictures as object characters.
 */
object Bridge {
    const val OBJ = '￼'
    private const val CHAR_FLAGS = Spanned.SPAN_EXCLUSIVE_INCLUSIVE

    fun toSpannable(doc: Doc): SpannableStringBuilder {
        val out = SpannableStringBuilder()
        for ((i, b) in doc.blocks.withIndex()) appendBlock(out, b, i == doc.blocks.lastIndex)
        return out
    }

    /** The text of a table cell, laid out like body text. */
    fun cellText(cell: Cell): SpannableStringBuilder {
        val out = SpannableStringBuilder()
        for ((i, p) in cell.paras.withIndex()) appendPara(out, p, i == cell.paras.lastIndex)
        return out
    }

    private fun appendBlock(out: SpannableStringBuilder, b: Block, last: Boolean) {
        when (b) {
            is Para -> appendPara(out, b, last)
            is Table -> {
                val s = out.length
                out.append(OBJ)
                out.setSpan(TableSpan(b), s, s + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                if (!last) out.append('\n')
                out.setSpan(ParaSpan(ParaProps()), s, out.length, Spanned.SPAN_PARAGRAPH)
            }
        }
    }

    fun appendPara(out: SpannableStringBuilder, p: Para, last: Boolean) {
        val start = out.length
        val plain = p.runs.joinToString("") { if (it is TextRun) it.text else "" }
        val effective = Bidi.firstStrongRtl(plain) ?: Metrics.defaultRtl
        val want = p.props.rtl
        if (want != null && want != effective) out.append(if (want) Bidi.RLM else Bidi.LRM)
        for (r in p.runs) appendRun(out, r)
        if (!last) out.append('\n')
        if (out.length > start) out.setSpan(ParaSpan(p.props.copy(rtl = null)), start, out.length, Spanned.SPAN_PARAGRAPH)
    }

    private fun appendRun(out: SpannableStringBuilder, r: Run) {
        when (r) {
            is TextRun -> {
                val s = out.length
                out.append(r.text.filter { it != '\n' && it != '\r' && it != OBJ })
                if (out.length > s) for (sp in charSpans(r.props)) out.setSpan(sp, s, out.length, CHAR_FLAGS)
            }
            is ImageRun -> {
                val s = out.length
                out.append(OBJ)
                out.setSpan(PicSpan(r.data, r.ext, r.widthPt, r.heightPt), s, s + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
    }

    fun charSpans(p: RunProps): List<Any> {
        val l = ArrayList<Any>()
        if (p.bold) l.add(StyleSpan(Typeface.BOLD))
        if (p.italic) l.add(StyleSpan(Typeface.ITALIC))
        if (p.underline) l.add(UnderlineSpan())
        if (p.strike) l.add(StrikethroughSpan())
        p.color?.let { l.add(ForegroundColorSpan(0xFF000000.toInt() or it)) }
        p.highlight?.let { l.add(BackgroundColorSpan(0xFF000000.toInt() or it)) }
        p.font?.let { l.add(FontSpan(it)) }
        p.sizePt?.let { if (abs(it - Metrics.basePt) > 0.01f) l.add(SizeSpan(it)) }
        return l
    }

    // ---- back to the model -----------------------------------------------------------------------------------

    fun fromSpannable(sp: Spanned, page: PageSetup, defaultSizePt: Float, defaultFont: String?, defaultRtl: Boolean): Doc {
        val doc = Doc(page = page, defaultSizePt = defaultSizePt, defaultFont = defaultFont, defaultRtl = defaultRtl)
        val text = sp.toString()
        var pos = 0
        var prev = ParaProps()
        while (true) {
            val nl = text.indexOf('\n', pos)
            val pe = if (nl < 0) text.length else nl
            val props = sp.getSpans(pos, pos, ParaSpan::class.java).firstOrNull { sp.getSpanStart(it) == pos }?.props ?: prev
            prev = props
            readParagraph(sp, text, pos, pe, props, doc.blocks)
            if (nl < 0) break
            pos = nl + 1
        }
        if (doc.blocks.isEmpty() || doc.blocks.last() is Table) doc.blocks.add(Para(props = prev))
        return doc
    }

    private fun readParagraph(sp: Spanned, text: String, a: Int, b: Int, props: ParaProps, out: MutableList<Block>) {
        var seg = a
        var hadTable = false
        for (i in a until b) {
            if (text[i] != OBJ) continue
            val t = sp.getSpans(i, i + 1, TableSpan::class.java).firstOrNull() ?: continue
            if (seg < i) out.add(buildPara(sp, text, seg, i, props))
            out.add(t.table)
            hadTable = true
            seg = i + 1
        }
        if (seg < b || !hadTable) out.add(buildPara(sp, text, seg, b, props))
    }

    private fun buildPara(sp: Spanned, text: String, a: Int, b: Int, props: ParaProps): Para {
        var from = a
        var rtl: Boolean? = null
        if (from < b && text[from] == Bidi.RLM) { rtl = true; from++ }
        else if (from < b && text[from] == Bidi.LRM) { rtl = false; from++ }
        val para = Para(props = props.copy(rtl = rtl))
        if (from >= b) return para
        val cuts = TreeSet<Int>()
        cuts.add(from)
        cuts.add(b)
        for (s in sp.getSpans(from, b, CharacterStyle::class.java)) {
            cuts.add(sp.getSpanStart(s).coerceIn(from, b))
            cuts.add(sp.getSpanEnd(s).coerceIn(from, b))
        }
        for (i in from until b) if (text[i] == OBJ) { cuts.add(i); cuts.add(i + 1) }
        val pts = cuts.toList()
        for (j in 0 until pts.size - 1) {
            val x = pts[j]
            val y = pts[j + 1]
            if (x >= y) continue
            if (text[x] == OBJ) {
                val pic = sp.getSpans(x, x + 1, PicSpan::class.java).firstOrNull()
                if (pic != null) para.runs.add(ImageRun(pic.data, pic.ext, pic.widthPt, pic.heightPt))
                continue
            }
            val s = text.substring(x, y).filter { it != OBJ }
            if (s.isEmpty()) continue
            val rp = runPropsAt(sp, x, y)
            val last = para.runs.lastOrNull()
            if (last is TextRun && last.props == rp) para.runs[para.runs.size - 1] = TextRun(last.text + s, rp)
            else para.runs.add(TextRun(s, rp))
        }
        return para
    }

    fun runPropsAt(sp: Spanned, a: Int, b: Int): RunProps {
        var bold = false
        var italic = false
        var underline = false
        var strike = false
        var size: Float? = null
        var color: Int? = null
        var hl: Int? = null
        var font: String? = null
        for (s in sp.getSpans(a, b, CharacterStyle::class.java)) {
            if (sp.getSpanStart(s) > a || sp.getSpanEnd(s) < b) continue
            if (sp.getSpanFlags(s) and 0x100 != 0) continue // the keyboard's composing mark
            when (s) {
                is StyleSpan -> {
                    if (s.style and Typeface.BOLD != 0) bold = true
                    if (s.style and Typeface.ITALIC != 0) italic = true
                }
                is UnderlineSpan -> underline = true
                is StrikethroughSpan -> strike = true
                is ForegroundColorSpan -> color = s.foregroundColor and 0xFFFFFF
                is BackgroundColorSpan -> hl = s.backgroundColor and 0xFFFFFF
                is FontSpan -> font = s.name
                is SizeSpan -> size = s.pt
            }
        }
        return RunProps(bold, italic, underline, strike, size, color, hl, font)
    }

    /** Paragraph boundaries of [text]: each range ends before its newline. */
    fun paragraphRanges(text: CharSequence): List<IntRange> {
        val out = ArrayList<IntRange>()
        var pos = 0
        while (true) {
            var nl = pos
            while (nl < text.length && text[nl] != '\n') nl++
            out.add(pos until nl)
            if (nl >= text.length) break
            pos = nl + 1
        }
        return out
    }
}

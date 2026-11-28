package com.ahmedrehan.wordcraftmobile.ui

import android.graphics.Typeface
import android.text.Editable
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.text.style.CharacterStyle
import android.text.style.ForegroundColorSpan
import android.text.style.StrikethroughSpan
import android.text.style.StyleSpan
import android.text.style.UnderlineSpan
import com.ahmedrehan.wordcraftmobile.doc.ParaProps
import com.ahmedrehan.wordcraftmobile.doc.RunProps

/** One character-formatting change. A null colour or font removes the setting. */
sealed class Attr {
    class Bold(val on: Boolean) : Attr()
    class Italic(val on: Boolean) : Attr()
    class Underline(val on: Boolean) : Attr()
    class Strike(val on: Boolean) : Attr()
    class Size(val pt: Float) : Attr()
    class Color(val rgb: Int?) : Attr()
    class Highlight(val rgb: Int?) : Attr()
    class Font(val name: String?) : Attr()
}

/** Formatting that applies to the next typed text when nothing is selected. */
class Pending {
    var bold: Boolean? = null
    var italic: Boolean? = null
    var underline: Boolean? = null
    var strike: Boolean? = null
    var size: Float? = null
    var color: Int? = null
    var colorSet = false
    var highlight: Int? = null
    var highlightSet = false
    var font: String? = null
    var fontSet = false
    var version = 0

    fun attrs(): List<Attr> {
        val l = ArrayList<Attr>()
        bold?.let { l.add(Attr.Bold(it)) }
        italic?.let { l.add(Attr.Italic(it)) }
        underline?.let { l.add(Attr.Underline(it)) }
        strike?.let { l.add(Attr.Strike(it)) }
        size?.let { l.add(Attr.Size(it)) }
        if (colorSet) l.add(Attr.Color(color))
        if (highlightSet) l.add(Attr.Highlight(highlight))
        if (fontSet) l.add(Attr.Font(font))
        return l
    }

    fun set(a: Attr) {
        when (a) {
            is Attr.Bold -> bold = a.on
            is Attr.Italic -> italic = a.on
            is Attr.Underline -> underline = a.on
            is Attr.Strike -> strike = a.on
            is Attr.Size -> size = a.pt
            is Attr.Color -> { color = a.rgb; colorSet = true }
            is Attr.Highlight -> { highlight = a.rgb; highlightSet = true }
            is Attr.Font -> { font = a.name; fontSet = true }
        }
    }
}

object Format {
    private const val FLAGS = Spanned.SPAN_EXCLUSIVE_INCLUSIVE

    private fun matches(sp: Any, a: Attr): Boolean = when (a) {
        is Attr.Bold -> sp is StyleSpan && sp.style == Typeface.BOLD
        is Attr.Italic -> sp is StyleSpan && sp.style == Typeface.ITALIC
        is Attr.Underline -> sp is UnderlineSpan
        is Attr.Strike -> sp is StrikethroughSpan
        is Attr.Size -> sp is SizeSpan
        is Attr.Color -> sp is ForegroundColorSpan
        is Attr.Highlight -> sp is BackgroundColorSpan
        is Attr.Font -> sp is FontSpan
    }

    private fun clone(sp: Any): Any = when (sp) {
        is StyleSpan -> StyleSpan(sp.style)
        is UnderlineSpan -> UnderlineSpan()
        is StrikethroughSpan -> StrikethroughSpan()
        is SizeSpan -> SizeSpan(sp.pt)
        is ForegroundColorSpan -> ForegroundColorSpan(sp.foregroundColor)
        is BackgroundColorSpan -> BackgroundColorSpan(sp.backgroundColor)
        is FontSpan -> FontSpan(sp.name)
        else -> sp
    }

    private fun create(a: Attr): Any? = when (a) {
        is Attr.Bold -> if (a.on) StyleSpan(Typeface.BOLD) else null
        is Attr.Italic -> if (a.on) StyleSpan(Typeface.ITALIC) else null
        is Attr.Underline -> if (a.on) UnderlineSpan() else null
        is Attr.Strike -> if (a.on) StrikethroughSpan() else null
        is Attr.Size -> if (kotlin.math.abs(a.pt - Metrics.basePt) < 0.01f) null else SizeSpan(a.pt)
        is Attr.Color -> a.rgb?.let { ForegroundColorSpan(0xFF000000.toInt() or it) }
        is Attr.Highlight -> a.rgb?.let { BackgroundColorSpan(0xFF000000.toInt() or it) }
        is Attr.Font -> a.name?.let { FontSpan(it) }
    }

    /** Sets [a] on [s, t): spans of the same kind are trimmed away from the range, then the new one is added. */
    fun applyAttr(e: Editable, s: Int, t: Int, a: Attr) {
        if (s >= t) return
        for (sp in e.getSpans(s, t, CharacterStyle::class.java)) {
            if (!matches(sp, a)) continue
            val st = e.getSpanStart(sp)
            val en = e.getSpanEnd(sp)
            e.removeSpan(sp)
            if (st < s) e.setSpan(clone(sp), st, s, FLAGS)
            if (en > t) e.setSpan(clone(sp), t, en, FLAGS)
        }
        create(a)?.let { e.setSpan(it, s, t, FLAGS) }
    }

    /** What the toolbar shows: the text just before the cursor, or the start of the selection. */
    fun readAt(e: Spanned, s: Int, t: Int): RunProps {
        if (e.isEmpty()) return RunProps()
        val a = if (s == t) (s - 1).coerceAtLeast(0) else s
        val b = if (s == t) (a + 1).coerceAtMost(e.length) else (a + 1).coerceAtMost(e.length)
        return Bridge.runPropsAt(e, a, b)
    }

    // ---- paragraphs ----------------------------------------------------------------------------------------

    fun paragraphStart(text: CharSequence, pos: Int): Int {
        var p = pos.coerceIn(0, text.length)
        while (p > 0 && text[p - 1] != '\n') p--
        return p
    }

    /** The end of the paragraph holding [pos], after its newline when it has one. */
    fun paragraphEnd(text: CharSequence, pos: Int): Int {
        var p = pos.coerceIn(0, text.length)
        while (p < text.length && text[p] != '\n') p++
        return if (p < text.length) p + 1 else p
    }

    fun paraAt(e: Spanned, pos: Int): ParaProps {
        val ps = paragraphStart(e, pos)
        return e.getSpans(ps, ps, ParaSpan::class.java).firstOrNull { e.getSpanStart(it) == ps }?.props ?: ParaProps()
    }

    /** Applies [f] to every paragraph touched by [s, t]. Returns false when only an empty last paragraph is touched. */
    fun updateParas(e: Editable, s: Int, t: Int, f: (ParaProps) -> ParaProps): Boolean {
        var any = false
        var ps = paragraphStart(e, s)
        val last = paragraphStart(e, t)
        while (true) {
            val pe = paragraphEnd(e, ps)
            if (pe > ps) {
                val old = e.getSpans(ps, ps, ParaSpan::class.java).firstOrNull { e.getSpanStart(it) == ps }
                val np = f(old?.props ?: ParaProps())
                if (old != null) e.removeSpan(old)
                e.setSpan(ParaSpan(np), ps, pe, Spanned.SPAN_PARAGRAPH)
                any = true
            }
            if (ps >= last || pe >= e.length) break
            ps = pe
        }
        return any
    }
}

/**
 * Keeps one [ParaSpan] on each paragraph, covering it exactly. After an edit a span can cover two paragraphs
 * (Enter pressed) or none (a new paragraph at the end); the new paragraph takes the properties of the one before.
 */
object ParaNormalizer {
    fun normalize(e: Editable, from: Int, to: Int, inherit: ParaProps?): Boolean {
        var used = false
        var pos = Format.paragraphStart(e, from)
        val limit = Format.paragraphEnd(e, to.coerceIn(0, e.length))
        var prev: ParaProps? = if (pos > 0) Format.paraAt(e, pos - 1) else null
        while (pos < e.length) {
            val end = Format.paragraphEnd(e, pos)
            if (end == pos) break
            val spans = e.getSpans(pos, end, ParaSpan::class.java)
            val exact = spans.firstOrNull { e.getSpanStart(it) == pos && e.getSpanEnd(it) == end }
            if (exact != null && spans.size == 1) {
                prev = exact.props
            } else {
                val chosen = exact ?: spans.firstOrNull { e.getSpanStart(it) == pos } ?: spans.firstOrNull()
                val props = chosen?.props ?: inherit?.also { used = true } ?: prev ?: ParaProps()
                for (s in spans) e.removeSpan(s)
                e.setSpan(ParaSpan(props), pos, end, Spanned.SPAN_PARAGRAPH)
                prev = props
            }
            if (end >= limit) break
            pos = end
        }
        return used
    }
}

/** Snapshots of the whole text for undo and redo. */
class History(private val limit: Int = 60) {
    class Snap(val text: CharSequence, val selStart: Int, val selEnd: Int)

    private val undo = ArrayList<Snap>()
    private val redo = ArrayList<Snap>()

    fun push(s: Snap) {
        undo.add(s)
        if (undo.size > limit) undo.removeAt(0)
        redo.clear()
    }

    val canUndo get() = undo.isNotEmpty()
    val canRedo get() = redo.isNotEmpty()

    fun undo(current: Snap): Snap? {
        if (undo.isEmpty()) return null
        redo.add(current)
        return undo.removeAt(undo.size - 1)
    }

    fun redo(current: Snap): Snap? {
        if (redo.isEmpty()) return null
        undo.add(current)
        return redo.removeAt(redo.size - 1)
    }

    fun clear() {
        undo.clear()
        redo.clear()
    }
}

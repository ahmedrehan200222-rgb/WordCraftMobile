package com.ahmedrehan.wordcraftmobile.doc

import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.InputSource
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.StringReader
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory

class DocxException(message: String) : Exception(message)

/**
 * Reads the parts of a .docx the editor shows: text with its character formatting, paragraph formatting
 * (resolved through styles), borders and shading, tables, pictures and the page setup.
 */
object DocxReader {
    private const val W = "http://schemas.openxmlformats.org/wordprocessingml/2006/main"
    private const val R = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
    private const val A = "http://schemas.openxmlformats.org/drawingml/2006/main"
    private const val WP = "http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing"

    private const val MAX_ENTRY = 64L * 1024 * 1024
    private const val MAX_TOTAL = 160L * 1024 * 1024
    private const val MAX_ENTRIES = 4000
    private const val AUTO = -1

    fun read(input: InputStream): Doc {
        val parts = readParts(input)
        val docBytes = parts["word/document.xml"] ?: throw DocxException("ليس ملف Word صالحًا (لا يوجد word/document.xml)")
        val styles = Styles()
        parts["word/styles.xml"]?.let { styles.load(parse(it)) }
        val numbering = parts["word/numbering.xml"]?.let { readNumbering(parse(it)) } ?: emptyMap()
        val rels = parts["word/_rels/document.xml.rels"]?.let { readRels(parse(it)) } ?: emptyMap()
        val ctx = Ctx(styles, numbering, rels, parts)

        val root = parse(docBytes)
        val body = root.kid("body") ?: throw DocxException("المستند فارغ")
        val doc = Doc()
        styles.applyDefaults(doc)
        readBlocks(body, ctx, doc.blocks)
        body.kid("sectPr")?.let { readSection(it, doc.page) }
        if (doc.blocks.isEmpty() || doc.blocks.last() is Table) doc.blocks.add(Para())
        return doc
    }

    // ---- zip and xml -------------------------------------------------------------------------------

    private fun readParts(input: InputStream): Map<String, ByteArray> {
        val parts = HashMap<String, ByteArray>()
        var total = 0L
        var count = 0
        ZipInputStream(input).use { zin ->
            while (true) {
                val e = zin.nextEntry ?: break
                if (++count > MAX_ENTRIES) throw DocxException("الملف يحتوي على عدد كبير جدًا من الأجزاء")
                val name = e.name
                val wanted = name == "word/document.xml" || name == "word/styles.xml" || name == "word/numbering.xml" ||
                    name == "word/_rels/document.xml.rels" || name.startsWith("word/media/")
                if (!wanted) continue
                val out = ByteArrayOutputStream()
                val buf = ByteArray(16 * 1024)
                var size = 0L
                while (true) {
                    val n = zin.read(buf)
                    if (n <= 0) break
                    size += n
                    total += n
                    if (size > MAX_ENTRY || total > MAX_TOTAL) throw DocxException("الملف أكبر من المسموح")
                    out.write(buf, 0, n)
                }
                parts[name] = out.toByteArray()
            }
        }
        return parts
    }

    private fun parse(bytes: ByteArray): Element {
        // Word files never carry a DTD; refusing one removes the entity-expansion attacks.
        if (indexOf(bytes, "<!DOCTYPE") >= 0 || indexOf(bytes, "<!ENTITY") >= 0) throw DocxException("ملف غير آمن")
        val f = DocumentBuilderFactory.newInstance()
        f.isNamespaceAware = true
        f.isExpandEntityReferences = false
        try { f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) } catch (_: Exception) {}
        try { f.setFeature("http://xml.org/sax/features/external-general-entities", false) } catch (_: Exception) {}
        val b = f.newDocumentBuilder()
        b.setEntityResolver { _, _ -> InputSource(StringReader("")) }
        return b.parse(ByteArrayInputStream(bytes)).documentElement
    }

    private fun indexOf(hay: ByteArray, needle: String): Int {
        val n = needle.toByteArray(Charsets.US_ASCII)
        outer@ for (i in 0..hay.size - n.size) {
            for (j in n.indices) if (hay[i + j] != n[j]) continue@outer
            return i
        }
        return -1
    }

    private fun Element.ln(): String = localName ?: nodeName.substringAfter(':')

    private fun Element.kids(): List<Element> {
        val out = ArrayList<Element>()
        var n: Node? = firstChild
        while (n != null) {
            if (n is Element) out.add(n)
            n = n.nextSibling
        }
        return out
    }

    private fun Element.kid(name: String): Element? = kids().firstOrNull { it.ln() == name }

    private fun Element.attr(name: String): String? {
        val v = getAttributeNS(W, name)
        if (v.isNotEmpty()) return v
        val p = getAttribute("w:$name")
        if (p.isNotEmpty()) return p
        val q = getAttribute(name)
        return q.takeIf { it.isNotEmpty() }
    }

    private fun Element.onOff(): Boolean {
        val v = attr("val") ?: return true
        return !(v == "0" || v == "false" || v == "off")
    }

    private fun hex(v: String?): Int? {
        if (v == null || v == "auto" || v.length != 6) return null
        return v.toIntOrNull(16)
    }

    private fun twips(v: String?): Float? = v?.toFloatOrNull()?.div(20f)

    // ---- relationships and numbering ---------------------------------------------------------------

    private fun readRels(root: Element): Map<String, String> {
        val m = HashMap<String, String>()
        for (e in root.kids()) {
            val id = e.getAttribute("Id")
            val target = e.getAttribute("Target")
            if (id.isNotEmpty() && target.isNotEmpty()) m[id] = target
        }
        return m
    }

    private fun readNumbering(root: Element): Map<Int, Map<Int, ListKind>> {
        val abstract = HashMap<Int, Map<Int, ListKind>>()
        for (a in root.kids().filter { it.ln() == "abstractNum" }) {
            val id = a.attr("abstractNumId")?.toIntOrNull() ?: continue
            val levels = HashMap<Int, ListKind>()
            for (l in a.kids().filter { it.ln() == "lvl" }) {
                val il = l.attr("ilvl")?.toIntOrNull() ?: continue
                val fmt = l.kid("numFmt")?.attr("val")
                levels[il] = when (fmt) {
                    null -> ListKind.NUMBER
                    "bullet" -> ListKind.BULLET
                    "none" -> ListKind.NONE
                    else -> ListKind.NUMBER
                }
            }
            abstract[id] = levels
        }
        val out = HashMap<Int, Map<Int, ListKind>>()
        for (n in root.kids().filter { it.ln() == "num" }) {
            val id = n.attr("numId")?.toIntOrNull() ?: continue
            val aid = n.kid("abstractNumId")?.attr("val")?.toIntOrNull() ?: continue
            abstract[aid]?.let { out[id] = it }
        }
        return out
    }

    // ---- run and paragraph properties --------------------------------------------------------------

    private class RP {
        var b: Boolean? = null
        var bCs: Boolean? = null
        var i: Boolean? = null
        var iCs: Boolean? = null
        var u: Boolean? = null
        var strike: Boolean? = null
        var sz: Float? = null
        var szCs: Float? = null
        var color: Int? = null
        var hl: Int? = null
        var font: String? = null
        var fontCs: String? = null
        var rtl: Boolean? = null
        var vanish: Boolean? = null

        fun copy(): RP {
            val o = RP()
            o.b = b; o.bCs = bCs; o.i = i; o.iCs = iCs; o.u = u; o.strike = strike
            o.sz = sz; o.szCs = szCs; o.color = color; o.hl = hl; o.font = font; o.fontCs = fontCs
            o.rtl = rtl; o.vanish = vanish
            return o
        }

        fun apply(rPr: Element?) {
            if (rPr == null) return
            for (e in rPr.kids()) when (e.ln()) {
                "b" -> b = e.onOff()
                "bCs" -> bCs = e.onOff()
                "i" -> i = e.onOff()
                "iCs" -> iCs = e.onOff()
                "u" -> u = (e.attr("val") ?: "single") != "none"
                "strike", "dstrike" -> strike = e.onOff()
                "sz" -> e.attr("val")?.toFloatOrNull()?.let { sz = it / 2f }
                "szCs" -> e.attr("val")?.toFloatOrNull()?.let { szCs = it / 2f }
                "color" -> color = if (e.attr("val") == "auto") AUTO else hex(e.attr("val")) ?: color
                "highlight" -> hl = highlightColor(e.attr("val"))
                "shd" -> if (hl == null) hex(e.attr("fill"))?.let { hl = it }
                "rFonts" -> {
                    (e.attr("ascii") ?: e.attr("hAnsi"))?.let { font = it }
                    e.attr("cs")?.let { fontCs = it }
                }
                "rtl" -> rtl = e.onOff()
                "vanish" -> vanish = e.onOff()
            }
        }

        fun toRunProps(cs: Boolean): RunProps = RunProps(
            bold = (if (cs) bCs ?: b else b) == true,
            italic = (if (cs) iCs ?: i else i) == true,
            underline = u == true,
            strike = strike == true,
            sizePt = if (cs) szCs ?: sz else sz,
            color = color?.takeIf { it != AUTO },
            highlight = hl?.takeIf { it != AUTO },
            font = if (cs) fontCs ?: font else font,
        )
    }

    private fun highlightColor(name: String?): Int = when (name) {
        "yellow" -> 0xFFFF00
        "green" -> 0x00FF00
        "cyan" -> 0x00FFFF
        "magenta" -> 0xFF00FF
        "blue" -> 0x0000FF
        "red" -> 0xFF0000
        "darkBlue" -> 0x000080
        "darkCyan" -> 0x008080
        "darkGreen" -> 0x008000
        "darkMagenta" -> 0x800080
        "darkRed" -> 0x800000
        "darkYellow" -> 0x808000
        "darkGray" -> 0x808080
        "lightGray" -> 0xC0C0C0
        "black" -> 0x000000
        "white" -> 0xFFFFFF
        else -> AUTO
    }

    private class Side {
        var set = false
        var b: Border? = null
    }

    private class PP {
        var align: Align? = null
        var bidi: Boolean? = null
        var before: Float? = null
        var after: Float? = null
        var line: Float? = null
        var indStart: Float? = null
        var indEnd: Float? = null
        var first: Float? = null
        val top = Side()
        val left = Side()
        val bottom = Side()
        val right = Side()
        var shade: Int? = null
        var numId: Int? = null
        var ilvl: Int? = null
        var pageBreakBefore: Boolean? = null

        fun copy(): PP {
            val o = PP()
            o.align = align; o.bidi = bidi; o.before = before; o.after = after; o.line = line
            o.indStart = indStart; o.indEnd = indEnd; o.first = first; o.shade = shade
            o.numId = numId; o.ilvl = ilvl; o.pageBreakBefore = pageBreakBefore
            for ((s, d) in listOf(top to o.top, left to o.left, bottom to o.bottom, right to o.right)) {
                d.set = s.set; d.b = s.b
            }
            return o
        }

        fun apply(pPr: Element?) {
            if (pPr == null) return
            for (e in pPr.kids()) when (e.ln()) {
                "jc" -> align = when (e.attr("val")) {
                    "left", "start" -> Align.START
                    "right", "end" -> Align.END
                    "center" -> Align.CENTER
                    "both", "distribute", "thaiDistribute", "justify" -> Align.JUSTIFY
                    else -> align
                }
                "bidi" -> bidi = e.onOff()
                "spacing" -> {
                    twips(e.attr("before"))?.let { before = it }
                    twips(e.attr("after"))?.let { after = it }
                    val rule = e.attr("lineRule")
                    val l = e.attr("line")?.toFloatOrNull()
                    if (l != null && (rule == null || rule == "auto")) line = l / 240f
                }
                "ind" -> {
                    (e.attr("left") ?: e.attr("start"))?.let { twips(it)?.let { v -> indStart = v } }
                    (e.attr("right") ?: e.attr("end"))?.let { twips(it)?.let { v -> indEnd = v } }
                    val fl = twips(e.attr("firstLine"))
                    val hg = twips(e.attr("hanging"))
                    if (hg != null) first = -hg else if (fl != null) first = fl
                }
                "pBdr" -> for (s in e.kids()) {
                    val side = when (s.ln()) {
                        "top" -> top
                        "left", "start" -> left
                        "bottom" -> bottom
                        "right", "end" -> right
                        else -> null
                    } ?: continue
                    side.set = true
                    side.b = readBorder(s)
                }
                "shd" -> {
                    val fill = e.attr("fill")
                    shade = if (fill == null || fill == "auto") null else hex(fill)
                }
                "numPr" -> {
                    e.kid("numId")?.attr("val")?.toIntOrNull()?.let { numId = it }
                    e.kid("ilvl")?.attr("val")?.toIntOrNull()?.let { ilvl = it }
                }
                "pageBreakBefore" -> pageBreakBefore = e.onOff()
            }
        }

        fun toProps(numbering: Map<Int, Map<Int, ListKind>>): ParaProps {
            val box = Box(top.b, left.b, bottom.b, right.b).takeIf { !it.isEmpty }
            val level = ilvl ?: 0
            val kind = numId?.let { id ->
                if (id == 0) ListKind.NONE else numbering[id]?.let { m -> m[level] ?: m[0] } ?: ListKind.NONE
            } ?: ListKind.NONE
            return ParaProps(
                align = align,
                rtl = bidi,
                spaceBeforePt = before ?: 0f,
                spaceAfterPt = after ?: 0f,
                lineMult = line ?: 1f,
                indentStartPt = indStart ?: 0f,
                indentEndPt = indEnd ?: 0f,
                firstLinePt = first ?: 0f,
                border = box,
                shade = shade,
                list = kind,
                listLevel = level,
                pageBreakBefore = pageBreakBefore == true,
            )
        }
    }

    private fun readBorder(e: Element): Border? {
        val v = e.attr("val")
        if (v == null || v == "nil" || v == "none") return null
        val sz = e.attr("sz")?.toFloatOrNull() ?: 4f
        val color = hex(e.attr("color")) ?: 0x000000
        val style = when (v) {
            "double", "triple", "thinThickSmallGap", "thickThinSmallGap", "thinThickThinSmallGap" -> "double"
            "dashed", "dashSmallGap", "dashDotStroked" -> "dashed"
            "dotted", "dotDash", "dotDotDash" -> "dotted"
            else -> "single"
        }
        return Border((sz / 8f).coerceIn(0.25f, 12f), color, style)
    }

    // ---- styles --------------------------------------------------------------------------------------

    private class StyleDef(
        val id: String,
        val type: String,
        val basedOn: String?,
        val pPr: Element?,
        val rPr: Element?,
        val tblPr: Element?,
        val isDefault: Boolean,
    )

    private class Styles {
        val byId = HashMap<String, StyleDef>()
        var defRP = RP()
        var defPP = PP()
        var defaultPara: String? = null
        private val cache = HashMap<String, Pair<PP, RP>>()
        private val rcache = HashMap<String, RP>()

        fun load(root: Element) {
            root.kid("docDefaults")?.let { d ->
                d.kid("rPrDefault")?.kid("rPr")?.let { defRP.apply(it) }
                d.kid("pPrDefault")?.kid("pPr")?.let { defPP.apply(it) }
            }
            for (s in root.kids().filter { it.ln() == "style" }) {
                val id = s.attr("styleId") ?: continue
                val def = StyleDef(
                    id = id,
                    type = s.attr("type") ?: "paragraph",
                    basedOn = s.kid("basedOn")?.attr("val"),
                    pPr = s.kid("pPr"),
                    rPr = s.kid("rPr"),
                    tblPr = s.kid("tblPr"),
                    isDefault = s.attr("default") == "1" || s.attr("default") == "true",
                )
                byId[id] = def
                if (def.type == "paragraph" && def.isDefault) defaultPara = id
            }
        }

        private fun chain(id: String?): List<StyleDef> {
            val out = ArrayList<StyleDef>()
            var cur = id
            var guard = 0
            while (cur != null && guard++ < 20) {
                val d = byId[cur] ?: break
                out.add(0, d)
                cur = d.basedOn
            }
            return out
        }

        fun effectivePara(id: String?): Pair<PP, RP> {
            val key = id ?: defaultPara ?: ""
            cache[key]?.let { return it.first.copy() to it.second.copy() }
            val pp = defPP.copy()
            val rp = defRP.copy()
            for (s in chain(id ?: defaultPara)) {
                pp.apply(s.pPr)
                rp.apply(s.rPr)
            }
            cache[key] = pp to rp
            return pp.copy() to rp.copy()
        }

        fun charStyle(id: String?): RP {
            val key = id ?: return RP()
            rcache[key]?.let { return it.copy() }
            val rp = RP()
            for (s in chain(id)) rp.apply(s.rPr)
            rcache[key] = rp
            return rp.copy()
        }

        fun tableBorder(id: String?): Border? {
            for (s in chain(id).reversed()) {
                val bd = s.tblPr?.kid("tblBorders") ?: continue
                return firstBorder(bd)
            }
            return null
        }

        fun applyDefaults(doc: Doc) {
            val (pp, rp) = effectivePara(null)
            doc.defaultSizePt = rp.sz ?: rp.szCs ?: 10f
            doc.defaultFont = rp.font ?: rp.fontCs
            doc.defaultRtl = pp.bidi == true
        }
    }

    private fun firstBorder(bd: Element): Border? {
        for (n in listOf("top", "insideH", "left", "bottom", "right", "insideV", "start", "end")) {
            val s = bd.kid(n) ?: continue
            readBorder(s)?.let { return it }
        }
        return null
    }

    // ---- body ----------------------------------------------------------------------------------------

    private class Ctx(
        val styles: Styles,
        val numbering: Map<Int, Map<Int, ListKind>>,
        val rels: Map<String, String>,
        val parts: Map<String, ByteArray>,
    ) {
        var carryPageBreak = false
    }

    private fun readBlocks(container: Element, ctx: Ctx, out: MutableList<Block>) {
        for (e in container.kids()) when (e.ln()) {
            "p" -> out.addAll(readParagraph(e, ctx))
            "tbl" -> out.add(readTable(e, ctx))
            "sdt" -> e.kid("sdtContent")?.let { readBlocks(it, ctx, out) }
            "customXml" -> readBlocks(e, ctx, out)
        }
    }

    private class ParaBuilder(val base: ParaProps) {
        val out = ArrayList<Para>()
        var cur = Para(mutableListOf(), base)
        var curFromBreak = false

        fun text(s: String, rp: RunProps) {
            if (s.isEmpty()) return
            curFromBreak = false
            val last = cur.runs.lastOrNull()
            if (last is TextRun && last.props == rp) cur.runs[cur.runs.size - 1] = TextRun(last.text + s, rp)
            else cur.runs.add(TextRun(s, rp))
        }

        fun image(r: ImageRun) {
            curFromBreak = false
            cur.runs.add(r)
        }

        fun lineBreak() {
            cur.props = cur.props.copy(spaceAfterPt = 0f)
            out.add(cur)
            cur = Para(mutableListOf(), cur.props.copy(spaceBeforePt = 0f, spaceAfterPt = base.spaceAfterPt, firstLinePt = 0f, pageBreakBefore = false))
            curFromBreak = false
        }

        fun pageBreak() {
            out.add(cur)
            cur = Para(mutableListOf(), base.copy(pageBreakBefore = true))
            curFromBreak = true
        }
    }

    private fun readParagraph(p: Element, ctx: Ctx): List<Para> {
        val pPr = p.kid("pPr")
        val styleId = pPr?.kid("pStyle")?.attr("val")
        val (pp, rp) = ctx.styles.effectivePara(styleId)
        pp.apply(pPr)
        var props = pp.toProps(ctx.numbering)
        if (ctx.carryPageBreak) {
            props = props.copy(pageBreakBefore = true)
            ctx.carryPageBreak = false
        }
        val b = ParaBuilder(props)
        walk(p, rp, b, ctx)
        if (b.cur.runs.isEmpty() && b.curFromBreak && b.out.isNotEmpty()) {
            ctx.carryPageBreak = true
        } else {
            b.out.add(b.cur)
        }
        return b.out
    }

    private fun walk(el: Element, base: RP, b: ParaBuilder, ctx: Ctx) {
        for (k in el.kids()) when (k.ln()) {
            "r" -> readRun(k, base, b, ctx)
            "hyperlink", "ins", "smartTag", "fldSimple", "bdo", "dir", "customXml", "moveTo" -> walk(k, base, b, ctx)
            "sdt" -> k.kid("sdtContent")?.let { walk(it, base, b, ctx) }
            "sdtContent" -> walk(k, base, b, ctx)
        }
    }

    private fun readRun(r: Element, base: RP, b: ParaBuilder, ctx: Ctx) {
        val rPr = r.kid("rPr")
        val rp = base.copy()
        val rs = rPr?.kid("rStyle")?.attr("val")
        if (rs != null) {
            val c = ctx.styles.charStyle(rs)
            mergeInto(rp, c)
        }
        rp.apply(rPr)
        if (rp.vanish == true) return
        val sb = StringBuilder()
        fun flush() {
            if (sb.isEmpty()) return
            val s = sb.toString()
            sb.setLength(0)
            val cs = rp.rtl == true || s.any { Bidi.isRtlChar(it) }
            b.text(s, rp.toRunProps(cs))
        }
        for (k in r.kids()) when (k.ln()) {
            "t" -> sb.append(k.textContent)
            "tab" -> sb.append('\t')
            "noBreakHyphen" -> sb.append('‑')
            "br" -> {
                flush()
                when (k.attr("type")) {
                    "page" -> b.pageBreak()
                    "column" -> {}
                    else -> b.lineBreak()
                }
            }
            "cr" -> {
                flush()
                b.lineBreak()
            }
            "drawing" -> {
                flush()
                readDrawing(k, ctx)?.let { b.image(it) }
            }
            "AlternateContent" -> {
                flush()
                val choice = k.kids().firstOrNull { it.ln() == "Choice" } ?: k
                choice.getElementsByTagNameNS(W, "drawing").let { nl ->
                    if (nl.length > 0) (nl.item(0) as? Element)?.let { d -> readDrawing(d, ctx)?.let { img -> b.image(img) } }
                }
            }
        }
        flush()
    }

    private fun mergeInto(dst: RP, src: RP) {
        src.b?.let { dst.b = it }; src.bCs?.let { dst.bCs = it }
        src.i?.let { dst.i = it }; src.iCs?.let { dst.iCs = it }
        src.u?.let { dst.u = it }; src.strike?.let { dst.strike = it }
        src.sz?.let { dst.sz = it }; src.szCs?.let { dst.szCs = it }
        src.color?.let { dst.color = it }; src.hl?.let { dst.hl = it }
        src.font?.let { dst.font = it }; src.fontCs?.let { dst.fontCs = it }
        src.rtl?.let { dst.rtl = it }; src.vanish?.let { dst.vanish = it }
    }

    private fun readDrawing(d: Element, ctx: Ctx): ImageRun? {
        val holder = d.kids().firstOrNull { it.ln() == "inline" || it.ln() == "anchor" } ?: return null
        val extent = holder.kids().firstOrNull { it.ln() == "extent" } ?: return null
        val cx = extent.getAttribute("cx").toFloatOrNull() ?: return null
        val cy = extent.getAttribute("cy").toFloatOrNull() ?: return null
        val blips = holder.getElementsByTagNameNS(A, "blip")
        if (blips.length == 0) return null
        val blip = blips.item(0) as Element
        val rid = blip.getAttributeNS(R, "embed").ifEmpty { blip.getAttribute("r:embed") }
        val target = ctx.rels[rid] ?: return null
        val path = when {
            target.startsWith("/") -> target.removePrefix("/")
            target.startsWith("word/") -> target
            else -> "word/$target"
        }
        val data = ctx.parts[path] ?: return null
        val ext = path.substringAfterLast('.', "png").lowercase()
        if (cx <= 0f || cy <= 0f) return null
        return ImageRun(data, ext, cx / 12700f, cy / 12700f)
    }

    // ---- tables --------------------------------------------------------------------------------------

    private fun readTable(tbl: Element, ctx: Ctx): Table {
        val tblPr = tbl.kid("tblPr")
        val styleId = tblPr?.kid("tblStyle")?.attr("val")
        var border = ctx.styles.tableBorder(styleId)
        tblPr?.kid("tblBorders")?.let { border = firstBorder(it) }
        val t = Table(border = border, rtl = tblPr?.kid("bidiVisual") != null)
        tbl.kid("tblGrid")?.let { g ->
            for (c in g.kids().filter { it.ln() == "gridCol" }) t.colWidthsPt.add(twips(c.attr("w")) ?: 72f)
        }
        for (tr in tbl.kids().filter { it.ln() == "tr" }) {
            val row = Row()
            for (tc in tr.kids().filter { it.ln() == "tc" }) {
                val cell = Cell()
                val tcPr = tc.kid("tcPr")
                cell.span = (tcPr?.kid("gridSpan")?.attr("val")?.toIntOrNull() ?: 1).coerceIn(1, 64)
                tcPr?.kid("shd")?.attr("fill")?.let { hex(it) }?.let { cell.shade = it }
                val tmp = ArrayList<Block>()
                readBlocks(tc, ctx, tmp)
                collectParas(tmp, cell.paras)
                if (cell.paras.isEmpty()) cell.paras.add(Para())
                row.cells.add(cell)
            }
            t.rows.add(row)
        }
        val cols = t.colCount
        if (t.colWidthsPt.size < cols) {
            val fill = if (t.colWidthsPt.isEmpty()) 468f / cols.coerceAtLeast(1) else t.colWidthsPt.average().toFloat()
            while (t.colWidthsPt.size < cols) t.colWidthsPt.add(fill)
        }
        return t
    }

    /** Nested tables become plain paragraphs of the cell that holds them. */
    private fun collectParas(blocks: List<Block>, out: MutableList<Para>) {
        for (bl in blocks) when (bl) {
            is Para -> out.add(bl)
            is Table -> for (r in bl.rows) for (c in r.cells) out.addAll(c.paras)
        }
    }

    // ---- page ----------------------------------------------------------------------------------------

    private fun readSection(s: Element, page: PageSetup) {
        s.kid("pgSz")?.let {
            twips(it.attr("w"))?.let { v -> if (v > 36f) page.widthPt = v }
            twips(it.attr("h"))?.let { v -> if (v > 36f) page.heightPt = v }
        }
        s.kid("pgMar")?.let {
            twips(it.attr("top"))?.let { v -> page.marginTopPt = v.coerceAtLeast(0f) }
            twips(it.attr("bottom"))?.let { v -> page.marginBottomPt = v.coerceAtLeast(0f) }
            twips(it.attr("left"))?.let { v -> page.marginLeftPt = v.coerceAtLeast(0f) }
            twips(it.attr("right"))?.let { v -> page.marginRightPt = v.coerceAtLeast(0f) }
        }
        // A margin pair that leaves no room for text would break pagination.
        if (page.contentWidthPt < 72f) { page.marginLeftPt = 36f; page.marginRightPt = 36f }
        if (page.contentHeightPt < 72f) { page.marginTopPt = 36f; page.marginBottomPt = 36f }
        s.kid("pgBorders")?.let { pb ->
            fun side(n: String): Border? = pb.kid(n)?.let { readBorder(it) }
            val box = Box(side("top"), side("left"), side("bottom"), side("right"))
            if (!box.isEmpty) {
                page.border = box
                page.borderFromText = pb.attr("offsetFrom") == "text"
                val sp = listOf("top", "left", "bottom", "right").firstNotNullOfOrNull { pb.kid(it)?.attr("space")?.toFloatOrNull() }
                if (sp != null) page.borderSpacePt = sp
            }
        }
    }
}

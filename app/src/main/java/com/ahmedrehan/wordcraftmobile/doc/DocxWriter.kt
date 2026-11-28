package com.ahmedrehan.wordcraftmobile.doc

import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.roundToInt

/** Writes a [Doc] as a .docx that Word, LibreOffice and WordCraft open. */
object DocxWriter {
    const val LIST_INDENT_PT = 36f
    const val LIST_HANGING_PT = 18f

    private const val NS = "xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\" " +
        "xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\" " +
        "xmlns:wp=\"http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing\" " +
        "xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\" " +
        "xmlns:pic=\"http://schemas.openxmlformats.org/drawingml/2006/picture\""

    private class Image(val rid: String, val name: String, val data: ByteArray)

    private class Out(val doc: Doc) {
        val images = ArrayList<Image>()
        var drawingId = 1
        var usesLists = false
    }

    fun write(doc: Doc, out: OutputStream) {
        val ctx = Out(doc)
        val body = StringBuilder()
        var prevWasTable = false
        for (b in doc.blocks) {
            when (b) {
                is Para -> {
                    writePara(b, body, ctx)
                    prevWasTable = false
                }
                is Table -> {
                    // Two tables in a row would merge into one in Word.
                    if (prevWasTable) body.append("<w:p/>")
                    writeTable(b, body, ctx)
                    prevWasTable = true
                }
            }
        }
        if (prevWasTable || doc.blocks.isEmpty()) body.append("<w:p/>")
        body.append(sectPr(doc.page))

        val documentXml = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n" +
            "<w:document $NS><w:body>$body</w:body></w:document>"

        val zip = ZipOutputStream(out)
        fun put(name: String, text: String) = put(zip, name, text.toByteArray(Charsets.UTF_8))
        put("[Content_Types].xml", contentTypes(ctx))
        put("_rels/.rels", ROOT_RELS)
        put("word/document.xml", documentXml)
        put("word/styles.xml", styles(doc))
        put("word/numbering.xml", NUMBERING)
        put("word/_rels/document.xml.rels", documentRels(ctx))
        for (img in ctx.images) put(zip, "word/media/${img.name}", img.data)
        zip.finish()
        zip.flush()
    }

    private fun put(zip: ZipOutputStream, name: String, data: ByteArray) {
        zip.putNextEntry(ZipEntry(name))
        zip.write(data)
        zip.closeEntry()
    }

    // ---- package parts -------------------------------------------------------------------------------

    private const val ROOT_RELS = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n" +
        "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
        "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"word/document.xml\"/>" +
        "</Relationships>"

    private fun contentTypes(ctx: Out): String {
        val exts = ctx.images.map { it.name.substringAfterLast('.') }.toSet()
        val sb = StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n")
        sb.append("<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">")
        sb.append("<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>")
        sb.append("<Default Extension=\"xml\" ContentType=\"application/xml\"/>")
        for (e in exts) sb.append("<Default Extension=\"$e\" ContentType=\"${mime(e)}\"/>")
        sb.append("<Override PartName=\"/word/document.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml\"/>")
        sb.append("<Override PartName=\"/word/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml\"/>")
        sb.append("<Override PartName=\"/word/numbering.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.numbering+xml\"/>")
        sb.append("</Types>")
        return sb.toString()
    }

    private fun mime(ext: String) = when (ext) {
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "gif" -> "image/gif"
        "bmp" -> "image/bmp"
        else -> "application/octet-stream"
    }

    private fun documentRels(ctx: Out): String {
        val sb = StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n")
        sb.append("<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">")
        sb.append("<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/>")
        sb.append("<Relationship Id=\"rId2\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/numbering\" Target=\"numbering.xml\"/>")
        for (img in ctx.images) {
            sb.append("<Relationship Id=\"${img.rid}\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/image\" Target=\"media/${img.name}\"/>")
        }
        sb.append("</Relationships>")
        return sb.toString()
    }

    private fun styles(doc: Doc): String {
        val font = esc(doc.defaultFont ?: "Arial")
        val sz = (doc.defaultSizePt * 2).roundToInt()
        return "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n" +
            "<w:styles xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\">" +
            "<w:docDefaults><w:rPrDefault><w:rPr><w:rFonts w:ascii=\"$font\" w:hAnsi=\"$font\" w:cs=\"$font\"/>" +
            "<w:sz w:val=\"$sz\"/><w:szCs w:val=\"$sz\"/></w:rPr></w:rPrDefault>" +
            "<w:pPrDefault><w:pPr>" + (if (doc.defaultRtl) "<w:bidi/>" else "") + "</w:pPr></w:pPrDefault></w:docDefaults>" +
            "<w:style w:type=\"paragraph\" w:default=\"1\" w:styleId=\"Normal\"><w:name w:val=\"Normal\"/><w:qFormat/></w:style>" +
            "</w:styles>"
    }

    private const val NUMBERING = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n" +
        "<w:numbering xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\">" +
        "<w:abstractNum w:abstractNumId=\"0\"><w:multiLevelType w:val=\"hybridMultilevel\"/>" +
        "<w:lvl w:ilvl=\"0\"><w:start w:val=\"1\"/><w:numFmt w:val=\"bullet\"/><w:lvlText w:val=\"•\"/><w:lvlJc w:val=\"left\"/>" +
        "<w:pPr><w:ind w:left=\"720\" w:hanging=\"360\"/></w:pPr></w:lvl></w:abstractNum>" +
        "<w:abstractNum w:abstractNumId=\"1\"><w:multiLevelType w:val=\"hybridMultilevel\"/>" +
        "<w:lvl w:ilvl=\"0\"><w:start w:val=\"1\"/><w:numFmt w:val=\"decimal\"/><w:lvlText w:val=\"%1.\"/><w:lvlJc w:val=\"left\"/>" +
        "<w:pPr><w:ind w:left=\"720\" w:hanging=\"360\"/></w:pPr></w:lvl></w:abstractNum>" +
        "<w:num w:numId=\"1\"><w:abstractNumId w:val=\"0\"/></w:num>" +
        "<w:num w:numId=\"2\"><w:abstractNumId w:val=\"1\"/></w:num>" +
        "</w:numbering>"

    // ---- section -------------------------------------------------------------------------------------

    private fun sectPr(p: PageSetup): String {
        val sb = StringBuilder("<w:sectPr>")
        val landscape = if (p.widthPt > p.heightPt) " w:orient=\"landscape\"" else ""
        sb.append("<w:pgSz w:w=\"${tw(p.widthPt)}\" w:h=\"${tw(p.heightPt)}\"$landscape/>")
        sb.append("<w:pgMar w:top=\"${tw(p.marginTopPt)}\" w:right=\"${tw(p.marginRightPt)}\" w:bottom=\"${tw(p.marginBottomPt)}\" w:left=\"${tw(p.marginLeftPt)}\" w:header=\"708\" w:footer=\"708\" w:gutter=\"0\"/>")
        val bd = p.border
        if (bd != null && !bd.isEmpty) {
            val space = p.borderSpacePt.roundToInt().coerceIn(0, 31)
            sb.append("<w:pgBorders w:offsetFrom=\"${if (p.borderFromText) "text" else "page"}\">")
            bd.top?.let { sb.append(side("top", it, space)) }
            bd.left?.let { sb.append(side("left", it, space)) }
            bd.bottom?.let { sb.append(side("bottom", it, space)) }
            bd.right?.let { sb.append(side("right", it, space)) }
            sb.append("</w:pgBorders>")
        }
        sb.append("</w:sectPr>")
        return sb.toString()
    }

    private fun side(name: String, b: Border, space: Int): String =
        "<w:$name w:val=\"${styleName(b.style)}\" w:sz=\"${(b.widthPt * 8).roundToInt().coerceIn(2, 96)}\" w:space=\"$space\" w:color=\"${rgb(b.color)}\"/>"

    private fun styleName(s: String) = when (s) {
        "double" -> "double"
        "dashed" -> "dashed"
        "dotted" -> "dotted"
        else -> "single"
    }

    // ---- paragraphs ----------------------------------------------------------------------------------

    private fun writePara(p: Para, sb: StringBuilder, ctx: Out) {
        val pr = p.props
        val text = p.plainText()
        val paraRtl = pr.rtl ?: Bidi.firstStrongRtl(text) ?: ctx.doc.defaultRtl
        sb.append("<w:p><w:pPr>")
        if (pr.pageBreakBefore) sb.append("<w:pageBreakBefore/>")
        if (pr.list != ListKind.NONE) {
            ctx.usesLists = true
            val id = if (pr.list == ListKind.BULLET) 1 else 2
            sb.append("<w:numPr><w:ilvl w:val=\"${pr.listLevel.coerceIn(0, 8)}\"/><w:numId w:val=\"$id\"/></w:numPr>")
        }
        pr.border?.takeIf { !it.isEmpty }?.let { bd ->
            sb.append("<w:pBdr>")
            bd.top?.let { sb.append(side("top", it, 1)) }
            bd.left?.let { sb.append(side("left", it, 4)) }
            bd.bottom?.let { sb.append(side("bottom", it, 1)) }
            bd.right?.let { sb.append(side("right", it, 4)) }
            sb.append("</w:pBdr>")
        }
        pr.shade?.let { sb.append("<w:shd w:val=\"clear\" w:color=\"auto\" w:fill=\"${rgb(it)}\"/>") }
        if (paraRtl) sb.append("<w:bidi/>")
        if (pr.spaceBeforePt > 0f || pr.spaceAfterPt > 0f || pr.lineMult != 1f) {
            sb.append("<w:spacing w:before=\"${tw(pr.spaceBeforePt)}\" w:after=\"${tw(pr.spaceAfterPt)}\" w:line=\"${(pr.lineMult * 240).roundToInt().coerceIn(60, 2400)}\" w:lineRule=\"auto\"/>")
        }
        var start = pr.indentStartPt
        var first = pr.firstLinePt
        if (pr.list != ListKind.NONE) {
            if (start <= 0f) start = LIST_INDENT_PT + pr.listLevel * LIST_HANGING_PT
            first = -LIST_HANGING_PT
        }
        if (start != 0f || pr.indentEndPt != 0f || first != 0f) {
            val firstAttr = when {
                first < 0f -> " w:hanging=\"${tw(-first)}\""
                first > 0f -> " w:firstLine=\"${tw(first)}\""
                else -> ""
            }
            sb.append("<w:ind w:left=\"${tw(start)}\" w:right=\"${tw(pr.indentEndPt)}\"$firstAttr/>")
        }
        val jc = when (pr.align) {
            Align.START -> "left"
            Align.CENTER -> "center"
            Align.END -> "right"
            Align.JUSTIFY -> "both"
            null -> null
        }
        if (jc != null) sb.append("<w:jc w:val=\"$jc\"/>")
        sb.append("</w:pPr>")
        for (r in p.runs) when (r) {
            is TextRun -> writeText(r, paraRtl, sb, ctx)
            is ImageRun -> writeImage(r, sb, ctx)
        }
        sb.append("</w:p>")
    }

    private fun writeText(r: TextRun, paraRtl: Boolean, sb: StringBuilder, ctx: Out) {
        val text = clean(r.text)
        if (text.isEmpty()) return
        var curRtl = paraRtl
        val seg = StringBuilder()
        fun flush() {
            if (seg.isEmpty()) return
            writeSegment(seg.toString(), r.props, curRtl, sb)
            seg.setLength(0)
        }
        for (c in text) {
            val d: Boolean? = when {
                Bidi.isRtlChar(c) -> true
                Bidi.isStrongLtr(c) -> false
                else -> null
            }
            if (d != null && d != curRtl) {
                flush()
                curRtl = d
            }
            seg.append(c)
        }
        flush()
    }

    private fun writeSegment(text: String, p: RunProps, rtl: Boolean, sb: StringBuilder) {
        val rpr = rPr(p, rtl)
        val parts = text.split('\t')
        for ((i, part) in parts.withIndex()) {
            if (i > 0) sb.append("<w:r>").append(rpr).append("<w:tab/></w:r>")
            if (part.isNotEmpty()) sb.append("<w:r>").append(rpr).append("<w:t xml:space=\"preserve\">").append(esc(part)).append("</w:t></w:r>")
        }
    }

    private fun rPr(p: RunProps, rtl: Boolean): String {
        val sb = StringBuilder("<w:rPr>")
        p.font?.let { f -> val e = esc(f); sb.append("<w:rFonts w:ascii=\"$e\" w:hAnsi=\"$e\" w:cs=\"$e\"/>") }
        if (p.bold) sb.append("<w:b/><w:bCs/>")
        if (p.italic) sb.append("<w:i/><w:iCs/>")
        if (p.strike) sb.append("<w:strike/>")
        p.color?.let { sb.append("<w:color w:val=\"${rgb(it)}\"/>") }
        p.sizePt?.let { val v = (it * 2).roundToInt().coerceIn(2, 3276); sb.append("<w:sz w:val=\"$v\"/><w:szCs w:val=\"$v\"/>") }
        if (p.underline) sb.append("<w:u w:val=\"single\"/>")
        p.highlight?.let { sb.append("<w:shd w:val=\"clear\" w:color=\"auto\" w:fill=\"${rgb(it)}\"/>") }
        if (rtl) sb.append("<w:rtl/>")
        if (sb.length == "<w:rPr>".length) return ""
        sb.append("</w:rPr>")
        return sb.toString()
    }

    private fun writeImage(r: ImageRun, sb: StringBuilder, ctx: Out) {
        val n = ctx.images.size + 1
        val ext = when (r.ext.lowercase()) {
            "jpeg" -> "jpg"
            "png", "jpg", "gif", "bmp" -> r.ext.lowercase()
            else -> "png"
        }
        val img = Image("rId${100 + n}", "image$n.$ext", r.data)
        ctx.images.add(img)
        val cx = (r.widthPt * 12700).roundToInt().coerceAtLeast(1)
        val cy = (r.heightPt * 12700).roundToInt().coerceAtLeast(1)
        val id = ctx.drawingId++
        sb.append("<w:r><w:drawing><wp:inline distT=\"0\" distB=\"0\" distL=\"0\" distR=\"0\">")
        sb.append("<wp:extent cx=\"$cx\" cy=\"$cy\"/><wp:docPr id=\"$id\" name=\"Picture $id\"/>")
        sb.append("<wp:cNvGraphicFramePr><a:graphicFrameLocks noChangeAspect=\"1\"/></wp:cNvGraphicFramePr>")
        sb.append("<a:graphic><a:graphicData uri=\"http://schemas.openxmlformats.org/drawingml/2006/picture\">")
        sb.append("<pic:pic><pic:nvPicPr><pic:cNvPr id=\"$id\" name=\"${img.name}\"/><pic:cNvPicPr/></pic:nvPicPr>")
        sb.append("<pic:blipFill><a:blip r:embed=\"${img.rid}\"/><a:stretch><a:fillRect/></a:stretch></pic:blipFill>")
        sb.append("<pic:spPr><a:xfrm><a:off x=\"0\" y=\"0\"/><a:ext cx=\"$cx\" cy=\"$cy\"/></a:xfrm><a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom></pic:spPr>")
        sb.append("</pic:pic></a:graphicData></a:graphic></wp:inline></w:drawing></w:r>")
    }

    // ---- tables --------------------------------------------------------------------------------------

    private fun writeTable(t: Table, sb: StringBuilder, ctx: Out) {
        val cols = t.colCount.coerceAtLeast(1)
        val widths = (0 until cols).map { t.colWidthsPt.getOrNull(it) ?: 72f }
        sb.append("<w:tbl><w:tblPr>")
        if (t.rtl) sb.append("<w:bidiVisual/>")
        sb.append("<w:tblW w:w=\"${tw(widths.sum())}\" w:type=\"dxa\"/>")
        t.border?.let { b ->
            sb.append("<w:tblBorders>")
            for (n in listOf("top", "left", "bottom", "right", "insideH", "insideV")) sb.append(side(n, b, 0))
            sb.append("</w:tblBorders>")
        }
        sb.append("<w:tblLayout w:type=\"fixed\"/></w:tblPr><w:tblGrid>")
        for (w in widths) sb.append("<w:gridCol w:w=\"${tw(w)}\"/>")
        sb.append("</w:tblGrid>")
        for (row in t.rows) {
            sb.append("<w:tr>")
            var col = 0
            for (cell in row.cells) {
                val span = cell.span.coerceAtLeast(1)
                val w = (col until col + span).sumOf { (widths.getOrNull(it) ?: 72f).toDouble() }.toFloat()
                col += span
                sb.append("<w:tc><w:tcPr><w:tcW w:w=\"${tw(w)}\" w:type=\"dxa\"/>")
                if (span > 1) sb.append("<w:gridSpan w:val=\"$span\"/>")
                cell.shade?.let { sb.append("<w:shd w:val=\"clear\" w:color=\"auto\" w:fill=\"${rgb(it)}\"/>") }
                sb.append("</w:tcPr>")
                if (cell.paras.isEmpty()) sb.append("<w:p/>") else for (p in cell.paras) writePara(p, sb, ctx)
                sb.append("</w:tc>")
            }
            sb.append("</w:tr>")
        }
        sb.append("</w:tbl>")
    }

    // ---- helpers -------------------------------------------------------------------------------------

    private fun tw(pt: Float): Int = (pt * 20f).roundToInt()

    private fun rgb(c: Int): String = String.format("%06X", c and 0xFFFFFF)

    /** Drops what XML 1.0 cannot carry. */
    private fun clean(s: String): String {
        val sb = StringBuilder(s.length)
        var i = 0
        while (i < s.length) {
            val c = s[i]
            when {
                c == '\t' || c == '\n' || c == '\r' -> sb.append(c)
                c < ' ' || c == '￾' || c == '￿' || c == '￼' -> {}
                Character.isHighSurrogate(c) && i + 1 < s.length && Character.isLowSurrogate(s[i + 1]) -> {
                    sb.append(c).append(s[i + 1]); i++
                }
                Character.isSurrogate(c) -> {}
                else -> sb.append(c)
            }
            i++
        }
        return sb.toString().replace("\n", "").replace("\r", "")
    }

    private fun esc(s: String): String {
        val sb = StringBuilder(s.length + 8)
        for (c in s) when (c) {
            '&' -> sb.append("&amp;")
            '<' -> sb.append("&lt;")
            '>' -> sb.append("&gt;")
            '"' -> sb.append("&quot;")
            else -> sb.append(c)
        }
        return sb.toString()
    }
}

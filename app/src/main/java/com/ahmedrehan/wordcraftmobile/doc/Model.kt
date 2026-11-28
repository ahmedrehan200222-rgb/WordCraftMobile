package com.ahmedrehan.wordcraftmobile.doc

/** Logical alignment: START is the right edge in a right-to-left paragraph. */
enum class Align { START, CENTER, END, JUSTIFY }

enum class ListKind { NONE, BULLET, NUMBER }

/** A line style. [color] is 0xRRGGBB, [style] one of single, double, dashed, dotted. */
data class Border(val widthPt: Float = 0.5f, val color: Int = 0x000000, val style: String = "single")

/** Four sides; null means no line on that side. */
data class Box(
    val top: Border? = null,
    val left: Border? = null,
    val bottom: Border? = null,
    val right: Border? = null,
) {
    val isEmpty: Boolean get() = top == null && left == null && bottom == null && right == null

    companion object {
        fun all(b: Border) = Box(b, b, b, b)
    }
}

data class RunProps(
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val strike: Boolean = false,
    /** Null means the document's default size. */
    val sizePt: Float? = null,
    val color: Int? = null,
    val highlight: Int? = null,
    /** Null means the document's default font. */
    val font: String? = null,
)

sealed class Run

class TextRun(val text: String, val props: RunProps = RunProps()) : Run()

class ImageRun(val data: ByteArray, val ext: String, val widthPt: Float, val heightPt: Float) : Run()

data class ParaProps(
    val align: Align? = null,
    /** Explicit direction; null means "follow the text". */
    val rtl: Boolean? = null,
    val spaceBeforePt: Float = 0f,
    val spaceAfterPt: Float = 0f,
    /** Line height as a multiple of single spacing. */
    val lineMult: Float = 1f,
    /** Indents are logical: start is the right edge in a right-to-left paragraph. */
    val indentStartPt: Float = 0f,
    val indentEndPt: Float = 0f,
    val firstLinePt: Float = 0f,
    val border: Box? = null,
    val shade: Int? = null,
    val list: ListKind = ListKind.NONE,
    val listLevel: Int = 0,
    val pageBreakBefore: Boolean = false,
)

sealed class Block

class Para(val runs: MutableList<Run> = mutableListOf(), var props: ParaProps = ParaProps()) : Block() {
    fun plainText(): String = runs.joinToString("") { if (it is TextRun) it.text else "￼" }
}

class Cell(
    val paras: MutableList<Para> = mutableListOf(),
    var shade: Int? = null,
    var span: Int = 1,
)

class Row(val cells: MutableList<Cell> = mutableListOf())

class Table(
    val rows: MutableList<Row> = mutableListOf(),
    var colWidthsPt: MutableList<Float> = mutableListOf(),
    /** One style for every grid line; null draws no lines. */
    var border: Border? = null,
    var rtl: Boolean = false,
) : Block() {
    val colCount: Int get() = rows.maxOfOrNull { r -> r.cells.sumOf { it.span } } ?: 0

    fun copyDeep(): Table = Table(
        rows.map { r -> Row(r.cells.map { c -> Cell(c.paras.map { Para(it.runs.toMutableList(), it.props) }.toMutableList(), c.shade, c.span) }.toMutableList()) }.toMutableList(),
        colWidthsPt.toMutableList(),
        border,
        rtl,
    )
}

class PageSetup(
    var widthPt: Float = 595.3f,
    var heightPt: Float = 841.9f,
    var marginTopPt: Float = 72f,
    var marginBottomPt: Float = 72f,
    var marginLeftPt: Float = 72f,
    var marginRightPt: Float = 72f,
    var border: Box? = null,
    /** Distance from the page edge (or from the text when [borderFromText]) to the line. */
    var borderSpacePt: Float = 24f,
    var borderFromText: Boolean = false,
) {
    val contentWidthPt: Float get() = widthPt - marginLeftPt - marginRightPt
    val contentHeightPt: Float get() = heightPt - marginTopPt - marginBottomPt
}

class Doc(
    val blocks: MutableList<Block> = mutableListOf(),
    var page: PageSetup = PageSetup(),
    var defaultSizePt: Float = 12f,
    var defaultFont: String? = null,
    var defaultRtl: Boolean = false,
)

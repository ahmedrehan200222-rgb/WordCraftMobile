package com.ahmedrehan.wordcraftmobile.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.GridLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TableLayout
import android.widget.TableRow
import android.widget.TextView
import android.widget.Toast
import com.ahmedrehan.wordcraftmobile.doc.Border
import com.ahmedrehan.wordcraftmobile.doc.Box
import com.ahmedrehan.wordcraftmobile.doc.Cell
import com.ahmedrehan.wordcraftmobile.doc.PageSetup
import com.ahmedrehan.wordcraftmobile.doc.Para
import com.ahmedrehan.wordcraftmobile.doc.ParaProps
import com.ahmedrehan.wordcraftmobile.doc.Row
import com.ahmedrehan.wordcraftmobile.doc.RunProps
import com.ahmedrehan.wordcraftmobile.doc.Table
import com.ahmedrehan.wordcraftmobile.doc.TextRun

/** Small view and dialog helpers; every label is Arabic and every dialog lays out right to left. */
object Ui {
    const val ACCENT = 0xFF1565C0.toInt()
    const val BAR = 0xFFF3F4F6.toInt()

    fun dp(c: Context, v: Int): Int = (v * c.resources.displayMetrics.density + 0.5f).toInt()

    fun toast(c: Context, s: String) = Toast.makeText(c, s, Toast.LENGTH_SHORT).show()

    private fun round(c: Context, color: Int, radiusDp: Int = 8): GradientDrawable {
        val g = GradientDrawable()
        g.cornerRadius = dp(c, radiusDp).toFloat()
        g.setColor(color)
        return g
    }

    fun selector(c: Context): StateListDrawable {
        val d = StateListDrawable()
        d.addState(intArrayOf(android.R.attr.state_selected), round(c, 0xFFBBDEFB.toInt()))
        d.addState(intArrayOf(android.R.attr.state_pressed), round(c, 0xFFDADCE0.toInt()))
        d.addState(intArrayOf(), round(c, 0x00000000))
        return d
    }

    /** A toolbar button: text, flat, shows a tint while selected. */
    fun tool(c: Context, label: String, onClick: () -> Unit): TextView {
        val t = TextView(c)
        t.text = label
        t.textSize = 15f
        t.gravity = Gravity.CENTER
        t.setTextColor(0xFF202124.toInt())
        t.minWidth = dp(c, 44)
        t.minHeight = dp(c, 44)
        t.setPadding(dp(c, 10), dp(c, 6), dp(c, 10), dp(c, 6))
        t.background = selector(c)
        t.isClickable = true
        t.setOnClickListener { it.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY); onClick() }
        return t
    }

    fun text(c: Context, s: String, size: Float = 15f, bold: Boolean = false): TextView {
        val t = TextView(c)
        t.text = s
        t.textSize = size
        t.setTextColor(0xFF202124.toInt())
        if (bold) t.setTypeface(t.typeface, Typeface.BOLD)
        return t
    }

    fun number(c: Context, value: String, decimal: Boolean = true): EditText {
        val e = EditText(c)
        e.setText(value)
        e.inputType = InputType.TYPE_CLASS_NUMBER or if (decimal) InputType.TYPE_NUMBER_FLAG_DECIMAL else 0
        e.gravity = Gravity.CENTER
        e.minWidth = dp(c, 72)
        return e
    }

    /** Reads a number that may use Arabic-Indic digits or an Arabic decimal mark. */
    fun parseNum(s: String): Float? {
        val sb = StringBuilder()
        for (ch in s.trim()) {
            when (ch) {
                in '٠'..'٩' -> sb.append('0' + (ch - '٠'))
                in '۰'..'۹' -> sb.append('0' + (ch - '۰'))
                '٫', '٬', ',', '،' -> sb.append('.')
                else -> sb.append(ch)
            }
        }
        return sb.toString().toFloatOrNull()
    }

    fun rtl(v: View): View {
        v.layoutDirection = View.LAYOUT_DIRECTION_RTL
        return v
    }

    fun column(c: Context): LinearLayout {
        val l = LinearLayout(c)
        l.orientation = LinearLayout.VERTICAL
        l.layoutDirection = View.LAYOUT_DIRECTION_RTL
        val p = dp(c, 16)
        l.setPadding(p, p, p, p)
        return l
    }

    fun rowOf(c: Context, vararg v: View): LinearLayout {
        val l = LinearLayout(c)
        l.orientation = LinearLayout.HORIZONTAL
        l.gravity = Gravity.CENTER_VERTICAL
        l.layoutDirection = View.LAYOUT_DIRECTION_RTL
        for (x in v) l.addView(x, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            marginEnd = dp(c, 8)
        })
        return l
    }

    fun dialog(a: Activity, title: String, content: View): AlertDialog.Builder {
        val sv = ScrollView(a)
        sv.layoutDirection = View.LAYOUT_DIRECTION_RTL
        sv.addView(content)
        return AlertDialog.Builder(a).setTitle(title).setView(sv)
    }

    // ---- colour ------------------------------------------------------------------------------------------------

    private val palette = intArrayOf(
        0x000000, 0x434343, 0x666666, 0x999999, 0xCCCCCC, 0xEFEFEF, 0xF3F3F3, 0xFFFFFF,
        0x980000, 0xFF0000, 0xFF9900, 0xFFFF00, 0x00FF00, 0x00FFFF, 0x4A86E8, 0x0000FF,
        0x9900FF, 0xFF00FF, 0xE6B8AF, 0xF4CCCC, 0xFCE5CD, 0xFFF2CC, 0xD9EAD3, 0xD0E0E3,
        0xC9DAF8, 0xCFE2F3, 0xD9D2E9, 0xEAD1DC, 0xDD7E6B, 0xEA9999, 0xF9CB9C, 0xFFE599,
        0xB6D7A8, 0xA2C4C9, 0xA4C2F4, 0x9FC5E8, 0xB4A7D6, 0xD5A6BD, 0x6AA84F, 0x3D85C6,
    )

    /** Pick a colour from a palette or type a hex code; [allowNone] adds a button that clears it. */
    fun pickColor(a: Activity, title: String, noneLabel: String?, onPick: (Int?) -> Unit) {
        val col = column(a)
        val grid = GridLayout(a)
        grid.columnCount = 8
        grid.layoutDirection = View.LAYOUT_DIRECTION_LTR
        var dlg: AlertDialog? = null
        val size = dp(a, 36)
        for (c in palette) {
            val v = View(a)
            val g = GradientDrawable()
            g.setColor(0xFF000000.toInt() or c)
            g.setStroke(dp(a, 1), 0xFF9AA0A6.toInt())
            g.cornerRadius = dp(a, 6).toFloat()
            v.background = g
            val lp = GridLayout.LayoutParams()
            lp.width = size
            lp.height = size
            lp.setMargins(dp(a, 3), dp(a, 3), dp(a, 3), dp(a, 3))
            v.setOnClickListener { dlg?.dismiss(); onPick(c) }
            grid.addView(v, lp)
        }
        col.addView(grid)
        val hex = EditText(a)
        hex.hint = "رمز اللون مثل 1E88E5"
        hex.filters = arrayOf(android.text.InputFilter.LengthFilter(6))
        hex.layoutDirection = View.LAYOUT_DIRECTION_LTR
        hex.gravity = Gravity.CENTER
        col.addView(hex)
        val b = Dialog(a, title, col)
            .setPositiveButton("تطبيق الرمز", null)
            .setNegativeButton("إلغاء", null)
        if (noneLabel != null) b.setNeutralButton(noneLabel) { _, _ -> onPick(null) }
        dlg = b.create()
        dlg.setOnShowListener {
            dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val v = hex.text.toString().trim().removePrefix("#")
                val n = if (v.length == 6) v.toIntOrNull(16) else null
                if (n == null) toast(a, "اكتب 6 خانات من 0-9 وA-F") else { dlg.dismiss(); onPick(n) }
            }
        }
        dlg.show()
    }

    private fun Dialog(a: Activity, title: String, content: View): AlertDialog.Builder = dialog(a, title, content)

    // ---- font, size, spacing ---------------------------------------------------------------------------------

    fun pickFont(a: Activity, onPick: (String?) -> Unit, onAddFont: () -> Unit) {
        val names = ArrayList<String>()
        names.add("الخط الافتراضي")
        names.addAll(Fonts.customNames())
        names.addAll(Fonts.builtin)
        names.add("إضافة خط من الجهاز…")
        val lv = ListView(a)
        lv.layoutDirection = View.LAYOUT_DIRECTION_RTL
        lv.adapter = object : ArrayAdapter<String>(a, android.R.layout.simple_list_item_1, names) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val v = super.getView(position, convertView, parent) as TextView
                v.textSize = 18f
                val n = names[position]
                v.typeface = if (position == 0 || position == names.lastIndex) Typeface.DEFAULT else Fonts.resolve(n, false, false)
                return v
            }
        }
        var dlg: AlertDialog? = null
        lv.setOnItemClickListener { _, _, pos, _ ->
            dlg?.dismiss()
            when (pos) {
                0 -> onPick(null)
                names.lastIndex -> onAddFont()
                else -> onPick(names[pos])
            }
        }
        dlg = AlertDialog.Builder(a).setTitle("الخط").setView(lv).setNegativeButton("إلغاء", null).create()
        dlg.show()
    }

    fun pickSize(a: Activity, current: Float, onPick: (Float) -> Unit) {
        val col = column(a)
        val e = number(a, fmt(current))
        col.addView(rowOf(a, text(a, "الحجم بالنقطة"), e))
        val presets = listOf(8, 9, 10, 11, 12, 14, 16, 18, 20, 24, 28, 32, 36, 48, 72)
        val flow = GridLayout(a)
        flow.columnCount = 5
        flow.layoutDirection = View.LAYOUT_DIRECTION_RTL
        for (p in presets) flow.addView(tool(a, p.toString()) { e.setText(p.toString()) })
        col.addView(flow)
        dialog(a, "حجم الخط", col)
            .setPositiveButton("تطبيق") { _, _ ->
                val v = parseNum(e.text.toString())
                if (v == null || v < 1f || v > 400f) toast(a, "اكتب حجمًا بين 1 و400") else onPick(v)
            }
            .setNegativeButton("إلغاء", null).show()
    }

    fun fmt(v: Float): String = if (v == v.toInt().toFloat()) v.toInt().toString() else String.format(java.util.Locale.US, "%.2f", v).trimEnd('0').trimEnd('.')

    fun spacing(a: Activity, p: ParaProps, onDone: (ParaProps) -> Unit) {
        val col = column(a)
        val before = number(a, fmt(p.spaceBeforePt))
        val after = number(a, fmt(p.spaceAfterPt))
        val line = number(a, fmt(p.lineMult))
        col.addView(rowOf(a, text(a, "قبل الفقرة (نقطة)"), before))
        col.addView(rowOf(a, text(a, "بعد الفقرة (نقطة)"), after))
        col.addView(rowOf(a, text(a, "تباعد الأسطر (1 = عادي)"), line))
        dialog(a, "التباعد", col)
            .setPositiveButton("تطبيق") { _, _ ->
                val b = parseNum(before.text.toString())?.coerceIn(0f, 200f) ?: p.spaceBeforePt
                val af = parseNum(after.text.toString())?.coerceIn(0f, 200f) ?: p.spaceAfterPt
                val l = parseNum(line.text.toString())?.coerceIn(0.5f, 4f) ?: p.lineMult
                onDone(p.copy(spaceBeforePt = b, spaceAfterPt = af, lineMult = l))
            }
            .setNegativeButton("إلغاء", null).show()
    }

    // ---- borders -----------------------------------------------------------------------------------------------

    private val widths = listOf(0.5f, 1f, 1.5f, 2.25f, 3f, 4.5f, 6f)
    private val styleNames = listOf("خط عادي", "خط مزدوج", "متقطع", "منقط")
    private val styleKeys = listOf("single", "double", "dashed", "dotted")

    /** Four sides, one line style and colour for all of them. [onDone] gets null to remove the border. */
    fun borderDialog(a: Activity, title: String, initial: Box?, onDone: (Box?) -> Unit) {
        val col = column(a)
        val first = listOfNotNull(initial?.top, initial?.bottom, initial?.left, initial?.right).firstOrNull()
        var color = first?.color ?: 0x000000
        val top = CheckBox(a).apply { text = "أعلى"; isChecked = initial?.top != null || initial == null }
        val bottom = CheckBox(a).apply { text = "أسفل"; isChecked = initial?.bottom != null || initial == null }
        val right = CheckBox(a).apply { text = "يمين"; isChecked = initial?.right != null || initial == null }
        val left = CheckBox(a).apply { text = "يسار"; isChecked = initial?.left != null || initial == null }
        col.addView(rowOf(a, top, bottom, right, left))
        val wSpin = Spinner(a)
        wSpin.adapter = ArrayAdapter(a, android.R.layout.simple_spinner_dropdown_item, widths.map { fmt(it) + " نقطة" })
        wSpin.setSelection(widths.indexOfFirst { it >= (first?.widthPt ?: 1f) }.let { if (it < 0) 1 else it })
        col.addView(rowOf(a, text(a, "السُّمك"), wSpin))
        val sSpin = Spinner(a)
        sSpin.adapter = ArrayAdapter(a, android.R.layout.simple_spinner_dropdown_item, styleNames)
        sSpin.setSelection(styleKeys.indexOf(first?.style ?: "single").coerceAtLeast(0))
        col.addView(rowOf(a, text(a, "النوع"), sSpin))
        val swatch = tool(a, "اللون") {}
        fun paint() {
            val g = GradientDrawable()
            g.setColor(0xFF000000.toInt() or color)
            g.setStroke(dp(a, 1), 0xFF9AA0A6.toInt())
            g.cornerRadius = dp(a, 6).toFloat()
            swatch.background = g
            val lum = ((color shr 16 and 255) * 299 + (color shr 8 and 255) * 587 + (color and 255) * 114) / 1000
            swatch.setTextColor(if (lum > 140) 0xFF000000.toInt() else 0xFFFFFFFF.toInt())
        }
        paint()
        swatch.setOnClickListener { pickColor(a, "لون الإطار", null) { c -> color = c ?: color; paint() } }
        col.addView(rowOf(a, text(a, "اللون"), swatch))
        dialog(a, title, col)
            .setPositiveButton("تطبيق") { _, _ ->
                val b = Border(widths[wSpin.selectedItemPosition], color, styleKeys[sSpin.selectedItemPosition])
                val box = Box(
                    if (top.isChecked) b else null,
                    if (left.isChecked) b else null,
                    if (bottom.isChecked) b else null,
                    if (right.isChecked) b else null,
                )
                onDone(box.takeIf { !it.isEmpty })
            }
            .setNeutralButton("إزالة الإطار") { _, _ -> onDone(null) }
            .setNegativeButton("إلغاء", null).show()
    }

    // ---- page setup ----------------------------------------------------------------------------------------------

    fun pageSetup(a: Activity, p: PageSetup, onDone: () -> Unit) {
        val col = column(a)
        val papers = listOf("A4" to (595.3f to 841.9f), "A5" to (419.5f to 595.3f), "Letter" to (612f to 792f), "Legal" to (612f to 1008f))
        val paper = Spinner(a)
        paper.adapter = ArrayAdapter(a, android.R.layout.simple_spinner_dropdown_item, papers.map { it.first })
        val shortSide = minOf(p.widthPt, p.heightPt)
        paper.setSelection(papers.indexOfFirst { kotlin.math.abs(it.second.first - shortSide) < 3f }.coerceAtLeast(0))
        col.addView(rowOf(a, text(a, "حجم الورق"), paper))
        val orient = Spinner(a)
        orient.adapter = ArrayAdapter(a, android.R.layout.simple_spinner_dropdown_item, listOf("طولي", "عرضي"))
        orient.setSelection(if (p.widthPt > p.heightPt) 1 else 0)
        col.addView(rowOf(a, text(a, "الاتجاه"), orient))
        val margins = listOf("عادي (2.54 سم)" to 72f, "ضيق (1.27 سم)" to 36f, "متوسط (1.9 سم)" to 54f, "واسع (3.17 سم)" to 90f)
        val mSpin = Spinner(a)
        mSpin.adapter = ArrayAdapter(a, android.R.layout.simple_spinner_dropdown_item, margins.map { it.first })
        mSpin.setSelection(margins.indexOfFirst { kotlin.math.abs(it.second - p.marginLeftPt) < 2f }.coerceAtLeast(0))
        col.addView(rowOf(a, text(a, "الهوامش"), mSpin))
        dialog(a, "إعداد الصفحة", col)
            .setPositiveButton("تطبيق") { _, _ ->
                val (w, h) = papers[paper.selectedItemPosition].second
                val land = orient.selectedItemPosition == 1
                p.widthPt = if (land) h else w
                p.heightPt = if (land) w else h
                val m = margins[mSpin.selectedItemPosition].second
                p.marginTopPt = m; p.marginBottomPt = m; p.marginLeftPt = m; p.marginRightPt = m
                onDone()
            }
            .setNegativeButton("إلغاء", null).show()
    }

    // ---- insert table ----------------------------------------------------------------------------------------------

    fun newTableDialog(a: Activity, contentWidthPt: Float, onDone: (Table) -> Unit) {
        val col = column(a)
        val rows = number(a, "3", false)
        val cols = number(a, "3", false)
        col.addView(rowOf(a, text(a, "عدد الصفوف"), rows))
        col.addView(rowOf(a, text(a, "عدد الأعمدة"), cols))
        dialog(a, "إدراج جدول", col)
            .setPositiveButton("إدراج") { _, _ ->
                val r = (parseNum(rows.text.toString())?.toInt() ?: 3).coerceIn(1, 50)
                val c = (parseNum(cols.text.toString())?.toInt() ?: 3).coerceIn(1, 12)
                val t = Table(border = Border(0.5f, 0x000000, "single"), rtl = Metrics.defaultRtl)
                repeat(c) { t.colWidthsPt.add(contentWidthPt / c) }
                repeat(r) { t.rows.add(Row(MutableList(c) { Cell(mutableListOf(Para())) })) }
                onDone(t)
            }
            .setNegativeButton("إلغاء", null).show()
    }

    // ---- table editor ----------------------------------------------------------------------------------------------

    /** Edits cell text as plain text, with rows, columns, cell shading and the grid line style. */
    fun editTable(a: Activity, original: Table, onDone: (Table) -> Unit, onDelete: () -> Unit) {
        val t = original.copyDeep()
        val root = column(a)
        val gridHolder = LinearLayout(a)
        gridHolder.layoutDirection = View.LAYOUT_DIRECTION_RTL
        val hs = HorizontalScrollView(a)
        hs.layoutDirection = View.LAYOUT_DIRECTION_RTL
        hs.addView(gridHolder)
        root.addView(hs)

        var edits: List<List<EditText>> = emptyList()
        var focusR = 0
        var focusC = 0

        fun cellProps(c: Cell): Pair<RunProps, ParaProps> {
            val p = c.paras.firstOrNull()
            val r = p?.runs?.filterIsInstance<TextRun>()?.firstOrNull()?.props ?: RunProps()
            return r to (p?.props ?: ParaProps())
        }

        fun commitText() {
            for ((ri, row) in t.rows.withIndex()) for ((ci, cell) in row.cells.withIndex()) {
                val e = edits.getOrNull(ri)?.getOrNull(ci) ?: continue
                val (rp, pp) = cellProps(cell)
                val s = e.text.toString()
                val current = cell.paras.joinToString("\n") { it.plainText() }
                if (s == current) continue
                cell.paras.clear()
                for (line in s.split('\n')) {
                    val p = Para(props = pp)
                    if (line.isNotEmpty()) p.runs.add(TextRun(line, rp))
                    cell.paras.add(p)
                }
            }
        }

        fun rebuild() {
            gridHolder.removeAllViews()
            val tl = TableLayout(a)
            tl.layoutDirection = View.LAYOUT_DIRECTION_RTL
            val all = ArrayList<List<EditText>>()
            for ((ri, row) in t.rows.withIndex()) {
                val tr = TableRow(a)
                val line = ArrayList<EditText>()
                for ((ci, cell) in row.cells.withIndex()) {
                    val e = EditText(a)
                    e.setText(cell.paras.joinToString("\n") { it.plainText() })
                    e.minWidth = dp(a, 90)
                    e.textSize = 15f
                    e.setBackgroundColor(0xFF000000.toInt() or (cell.shade ?: 0xFFFFFF))
                    e.setOnFocusChangeListener { _, has -> if (has) { focusR = ri; focusC = ci } }
                    val lp = TableRow.LayoutParams(TableRow.LayoutParams.WRAP_CONTENT, TableRow.LayoutParams.WRAP_CONTENT)
                    lp.span = cell.span
                    lp.setMargins(dp(a, 1), dp(a, 1), dp(a, 1), dp(a, 1))
                    tr.addView(e, lp)
                    line.add(e)
                }
                tl.addView(tr)
                all.add(line)
            }
            edits = all
            gridHolder.addView(tl)
        }
        rebuild()

        fun hasSpans() = t.rows.any { r -> r.cells.any { it.span > 1 } }

        val bar1 = LinearLayout(a)
        bar1.layoutDirection = View.LAYOUT_DIRECTION_RTL
        bar1.addView(tool(a, "+ صف") {
            commitText()
            val at = (focusR + 1).coerceAtMost(t.rows.size)
            t.rows.add(at, Row(MutableList(t.rows[focusR.coerceIn(0, t.rows.lastIndex)].cells.size) { Cell(mutableListOf(Para())) }))
            rebuild()
        })
        bar1.addView(tool(a, "− صف") {
            if (t.rows.size <= 1) toast(a, "لا يمكن حذف آخر صف") else {
                commitText()
                t.rows.removeAt(focusR.coerceIn(0, t.rows.lastIndex))
                focusR = 0
                rebuild()
            }
        })
        bar1.addView(tool(a, "+ عمود") {
            if (hasSpans()) toast(a, "الجدول فيه خلايا مدمجة") else {
                commitText()
                val at = (focusC + 1).coerceAtMost(t.colWidthsPt.size)
                for (r in t.rows) r.cells.add(at.coerceAtMost(r.cells.size), Cell(mutableListOf(Para())))
                t.colWidthsPt.add(at.coerceAtMost(t.colWidthsPt.size), t.colWidthsPt.average().toFloat())
                rebuild()
            }
        })
        bar1.addView(tool(a, "− عمود") {
            if (hasSpans()) toast(a, "الجدول فيه خلايا مدمجة")
            else if (t.colWidthsPt.size <= 1) toast(a, "لا يمكن حذف آخر عمود") else {
                commitText()
                val at = focusC.coerceIn(0, t.colWidthsPt.lastIndex)
                for (r in t.rows) if (at < r.cells.size) r.cells.removeAt(at)
                t.colWidthsPt.removeAt(at)
                focusC = 0
                rebuild()
            }
        })
        val sc1 = HorizontalScrollView(a)
        sc1.layoutDirection = View.LAYOUT_DIRECTION_RTL
        sc1.addView(bar1)
        root.addView(sc1)

        val bar2 = LinearLayout(a)
        bar2.layoutDirection = View.LAYOUT_DIRECTION_RTL
        bar2.addView(tool(a, "لون الخلية") {
            pickColor(a, "لون تظليل الخلية", "بدون تظليل") { c ->
                commitText()
                t.rows.getOrNull(focusR)?.cells?.getOrNull(focusC)?.shade = c
                rebuild()
            }
        })
        bar2.addView(tool(a, "خطوط الجدول") {
            borderDialog(a, "خطوط الجدول", t.border?.let { Box.all(it) }) { box ->
                commitText()
                t.border = box?.top ?: box?.left ?: box?.bottom ?: box?.right
            }
        })
        bar2.addView(tool(a, "حذف الجدول") {
            AlertDialog.Builder(a).setMessage("حذف الجدول بالكامل؟")
                .setPositiveButton("حذف") { _, _ -> onDelete() }
                .setNegativeButton("إلغاء", null).show()
        })
        val sc2 = HorizontalScrollView(a)
        sc2.layoutDirection = View.LAYOUT_DIRECTION_RTL
        sc2.addView(bar2)
        root.addView(sc2)

        AlertDialog.Builder(a).setTitle("تحرير الجدول").setView(root)
            .setPositiveButton("حفظ") { _, _ -> commitText(); onDone(t) }
            .setNegativeButton("إلغاء", null).show()
    }
}

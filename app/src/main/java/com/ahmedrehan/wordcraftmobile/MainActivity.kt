package com.ahmedrehan.wordcraftmobile

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.OpenableColumns
import android.text.Editable
import android.text.InputType
import android.text.Spannable
import android.text.SpannableString
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextWatcher
import android.text.style.StrikethroughSpan
import android.text.style.StyleSpan
import android.text.style.UnderlineSpan
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.TextView
import com.ahmedrehan.wordcraftmobile.doc.Align
import com.ahmedrehan.wordcraftmobile.doc.Bidi
import com.ahmedrehan.wordcraftmobile.doc.Box
import com.ahmedrehan.wordcraftmobile.doc.Doc
import com.ahmedrehan.wordcraftmobile.doc.DocxReader
import com.ahmedrehan.wordcraftmobile.doc.DocxWriter
import com.ahmedrehan.wordcraftmobile.doc.ListKind
import com.ahmedrehan.wordcraftmobile.doc.PageSetup
import com.ahmedrehan.wordcraftmobile.doc.Para
import com.ahmedrehan.wordcraftmobile.doc.ParaProps
import com.ahmedrehan.wordcraftmobile.doc.RunProps
import com.ahmedrehan.wordcraftmobile.doc.Table
import com.ahmedrehan.wordcraftmobile.ui.Attr
import com.ahmedrehan.wordcraftmobile.ui.Bridge
import com.ahmedrehan.wordcraftmobile.ui.DocEditText
import com.ahmedrehan.wordcraftmobile.ui.Fonts
import com.ahmedrehan.wordcraftmobile.ui.Format
import com.ahmedrehan.wordcraftmobile.ui.History
import com.ahmedrehan.wordcraftmobile.ui.Metrics
import com.ahmedrehan.wordcraftmobile.ui.PageRenderer
import com.ahmedrehan.wordcraftmobile.ui.PageView
import com.ahmedrehan.wordcraftmobile.ui.ParaNormalizer
import com.ahmedrehan.wordcraftmobile.ui.ParaSpan
import com.ahmedrehan.wordcraftmobile.ui.Pending
import com.ahmedrehan.wordcraftmobile.ui.PicSpan
import com.ahmedrehan.wordcraftmobile.ui.TableSpan
import com.ahmedrehan.wordcraftmobile.ui.Ui
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

class MainActivity : Activity() {
    companion object {
        const val REQ_OPEN = 1
        const val REQ_SAVE_AS = 2
        const val REQ_IMAGE = 3
        const val REQ_FONT = 4
        const val REQ_PDF = 5
        const val DOCX = "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        const val MAX_IMPORT = 40L * 1024 * 1024
    }

    private lateinit var prefs: SharedPreferences
    private lateinit var editor: DocEditText
    private lateinit var pageView: PageView
    private lateinit var titleView: TextView
    private lateinit var undoBtn: TextView
    private lateinit var redoBtn: TextView
    private lateinit var viewBtn: TextView
    private lateinit var tabsRow: LinearLayout
    private lateinit var toolScroll: HorizontalScrollView
    private lateinit var toolRow: LinearLayout
    private val tabButtons = ArrayList<TextView>()
    private val toolButtons = HashMap<String, TextView>()

    private var tab = 0
    private var page = PageSetup()
    private var uri: Uri? = null
    private var docName = "مستند جديد"
    private var dirty = false
    private val history = History()
    private var pending: Pending? = null
    private var pendingPara: ParaProps? = null
    private var textVersion = 0
    private var lastSelVersion = 0
    private var internal = false
    private var lastTypeAt = 0L
    private var zoom = 1f
    private var pinchAcc = 1f
    private var pagesMode = false
    private var busy = false

    // ---- life cycle ------------------------------------------------------------------------------------------

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Fonts.init(this)
        prefs = getSharedPreferences("wc", MODE_PRIVATE)
        Metrics.defaultRtl = prefs.getBoolean("rtl", true)
        zoom = prefs.getFloat("zoom", 1f).coerceIn(0.7f, 2.5f)
        window.statusBarColor = Ui.BAR
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        buildUi()
        if (!openFromIntent(intent) && !restoreDraft()) newDoc()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        openFromIntent(intent)
    }

    override fun onPause() {
        super.onPause()
        saveDraft()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        when {
            pagesMode -> showMobile()
            dirty -> confirmDiscard("الخروج") { super.onBackPressed() }
            else -> super.onBackPressed()
        }
    }

    // ---- layout ------------------------------------------------------------------------------------------------

    private fun dp(v: Int) = Ui.dp(this, v)

    private fun buildUi() {
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.layoutDirection = View.LAYOUT_DIRECTION_RTL
        root.setBackgroundColor(Color.WHITE)

        val top = LinearLayout(this)
        top.orientation = LinearLayout.HORIZONTAL
        top.gravity = Gravity.CENTER_VERTICAL
        top.setBackgroundColor(Ui.BAR)
        top.setPadding(dp(4), dp(2), dp(4), dp(2))
        lateinit var menu: TextView
        menu = Ui.tool(this, "☰") { showMenu(menu) }
        titleView = Ui.text(this, docName, 15f, true)
        titleView.maxLines = 1
        titleView.ellipsize = android.text.TextUtils.TruncateAt.END
        titleView.setPadding(dp(8), 0, dp(8), 0)
        undoBtn = Ui.tool(this, "↶") { undo() }
        redoBtn = Ui.tool(this, "↷") { redo() }
        viewBtn = Ui.tool(this, "صفحات") { if (pagesMode) showMobile() else showPages() }
        viewBtn.setTextColor(Ui.ACCENT)
        top.addView(menu)
        top.addView(titleView, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        top.addView(undoBtn)
        top.addView(redoBtn)
        top.addView(viewBtn)
        root.addView(top)

        val content = FrameLayout(this)
        editor = DocEditText(this)
        editor.gravity = Gravity.TOP or Gravity.START
        editor.setPadding(dp(16), dp(12), dp(16), dp(28))
        editor.setBackgroundColor(Color.WHITE)
        editor.includeFontPadding = false
        editor.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_AUTO_CORRECT
        editor.setHorizontallyScrolling(false)
        editor.isVerticalScrollBarEnabled = true
        editor.setTextColor(Color.BLACK)
        if (Build.VERSION.SDK_INT >= 26) editor.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
        editor.onObjectTap = { span, at -> onObjectTap(span, at) }
        editor.onSelectionChange = { onSelection() }
        editor.onPinch = { f ->
            pinchAcc *= f
            if (abs(pinchAcc - 1f) > 0.05f) {
                setZoom(zoom * pinchAcc)
                pinchAcc = 1f
            }
        }
        editor.addTextChangedListener(watcher)
        editor.customSelectionActionModeCallback = object : android.view.ActionMode.Callback {
            override fun onCreateActionMode(m: android.view.ActionMode, menu: android.view.Menu): Boolean {
                menu.add(0, 101, 0, "B").setShowAsAction(android.view.MenuItem.SHOW_AS_ACTION_ALWAYS)
                menu.add(0, 102, 1, "I").setShowAsAction(android.view.MenuItem.SHOW_AS_ACTION_ALWAYS)
                menu.add(0, 103, 2, "U").setShowAsAction(android.view.MenuItem.SHOW_AS_ACTION_ALWAYS)
                menu.add(0, 104, 3, "حجم +").setShowAsAction(android.view.MenuItem.SHOW_AS_ACTION_IF_ROOM)
                menu.add(0, 105, 4, "حجم −").setShowAsAction(android.view.MenuItem.SHOW_AS_ACTION_IF_ROOM)
                return true
            }
            override fun onPrepareActionMode(m: android.view.ActionMode, menu: android.view.Menu) = false
            override fun onActionItemClicked(m: android.view.ActionMode, item: android.view.MenuItem): Boolean {
                when (item.itemId) {
                    101 -> toggle({ it.bold }, { Attr.Bold(it) })
                    102 -> toggle({ it.italic }, { Attr.Italic(it) })
                    103 -> toggle({ it.underline }, { Attr.Underline(it) })
                    104 -> stepSize(1f)
                    105 -> stepSize(-1f)
                    else -> return false
                }
                return true
            }
            override fun onDestroyActionMode(m: android.view.ActionMode) {}
        }
        pageView = PageView(this)
        pageView.visibility = View.GONE
        pageView.onTapText = { off ->
            showMobile()
            editor.requestFocus()
            editor.setSelection(off.coerceIn(0, editor.text.length))
        }
        content.addView(editor, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        content.addView(pageView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        root.addView(content, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        tabsRow = LinearLayout(this)
        tabsRow.orientation = LinearLayout.HORIZONTAL
        tabsRow.setBackgroundColor(Ui.BAR)
        for ((i, n) in listOf("نص", "فقرة", "إطار", "إدراج").withIndex()) {
            val b = Ui.tool(this, n) { selectTab(i) }
            tabButtons.add(b)
            tabsRow.addView(b, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        root.addView(tabsRow)

        toolScroll = HorizontalScrollView(this)
        toolScroll.layoutDirection = View.LAYOUT_DIRECTION_RTL
        toolScroll.setBackgroundColor(Ui.BAR)
        toolScroll.isHorizontalScrollBarEnabled = false
        toolRow = LinearLayout(this)
        toolRow.orientation = LinearLayout.HORIZONTAL
        toolRow.gravity = Gravity.CENTER_VERTICAL
        toolRow.layoutDirection = View.LAYOUT_DIRECTION_RTL
        toolScroll.addView(toolRow)
        root.addView(toolScroll)
        setContentView(root)
        selectTab(0)
    }

    private fun selectTab(i: Int) {
        tab = i
        for ((k, b) in tabButtons.withIndex()) b.isSelected = k == i
        toolRow.removeAllViews()
        toolButtons.clear()
        fun add(key: String?, label: CharSequence, onClick: () -> Unit) {
            val b = Ui.tool(this, "", onClick)
            b.text = label
            toolRow.addView(b)
            if (key != null) toolButtons[key] = b
        }
        when (i) {
            0 -> {
                add("font", "الخط") { pickFont() }
                add("size", "14") { pickSize() }
                add(null, "−") { stepSize(-1f) }
                add(null, "+") { stepSize(1f) }
                add("bold", styled("B", StyleSpan(Typeface.BOLD))) { toggle({ it.bold }, { Attr.Bold(it) }) }
                add("italic", styled("I", StyleSpan(Typeface.ITALIC))) { toggle({ it.italic }, { Attr.Italic(it) }) }
                add("under", styled("U", UnderlineSpan())) { toggle({ it.underline }, { Attr.Underline(it) }) }
                add("strike", styled("S", StrikethroughSpan())) { toggle({ it.strike }, { Attr.Strike(it) }) }
                add(null, "لون الخط") { Ui.pickColor(this, "لون الخط", "تلقائي") { c -> charFormat(Attr.Color(c)) } }
                add(null, "تمييز") { Ui.pickColor(this, "لون التمييز", "بدون تمييز") { c -> charFormat(Attr.Highlight(c)) } }
            }
            1 -> {
                add("alignRight", "يمين") { alignVisual(true) }
                add("alignCenter", "وسط") { paraFormat { it.copy(align = Align.CENTER) } }
                add("alignLeft", "يسار") { alignVisual(false) }
                add("alignJustify", "ضبط") { paraFormat { it.copy(align = Align.JUSTIFY) } }
                add("rtl", "RTL") { setDirection(true) }
                add("ltr", "LTR") { setDirection(false) }
                add("bullet", "نقطية") { paraFormat { it.copy(list = if (it.list == ListKind.BULLET) ListKind.NONE else ListKind.BULLET) } }
                add("number", "رقمية") { paraFormat { it.copy(list = if (it.list == ListKind.NUMBER) ListKind.NONE else ListKind.NUMBER) } }
                add(null, "إزاحة +") { paraFormat { it.copy(indentStartPt = it.indentStartPt + 18f) } }
                add(null, "إزاحة −") { paraFormat { it.copy(indentStartPt = max(0f, it.indentStartPt - 18f)) } }
                add(null, "التباعد") { Ui.spacing(this, curPara()) { np -> paraFormat { np } } }
            }
            2 -> {
                add(null, "إطار الفقرة") { Ui.borderDialog(this, "إطار الفقرة", curPara().border) { box -> paraFormat { it.copy(border = box) } } }
                add(null, "تظليل الفقرة") { Ui.pickColor(this, "لون تظليل الفقرة", "بدون تظليل") { c -> paraFormat { it.copy(shade = c) } } }
                add(null, "إطار الصفحة") {
                    Ui.borderDialog(this, "إطار الصفحة", page.border) { box ->
                        page.border = box
                        markDirty()
                        Ui.toast(this, "يظهر إطار الصفحة في عرض الصفحات")
                    }
                }
                add(null, "إعداد الصفحة") { Ui.pageSetup(this, page) { markDirty() } }
            }
            3 -> {
                add(null, "جدول") { insertTable() }
                add(null, "صورة") { pickImage() }
                add("pagebreak", "فاصل صفحة") { paraFormat { it.copy(pageBreakBefore = !it.pageBreakBefore) } }
            }
        }
        refreshToolbar()
    }

    private fun styled(s: String, span: Any): CharSequence {
        val ss = SpannableString(s)
        ss.setSpan(span, 0, s.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        if (span !is StyleSpan) ss.setSpan(StyleSpan(Typeface.BOLD), 0, s.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        return ss
    }

    // ---- view modes ----------------------------------------------------------------------------------------------

    private fun showPages() {
        if (pagesMode) return
        hideKeyboard()
        try {
            pageView.model = PageRenderer.build(editor.text, page)
        } catch (t: Throwable) {
            Ui.toast(this, "تعذر عرض الصفحات: ${t.message}")
            return
        }
        pagesMode = true
        editor.visibility = View.GONE
        pageView.visibility = View.VISIBLE
        tabsRow.visibility = View.GONE
        toolScroll.visibility = View.GONE
        viewBtn.text = "موبايل"
    }

    private fun showMobile() {
        pagesMode = false
        editor.visibility = View.VISIBLE
        pageView.visibility = View.GONE
        tabsRow.visibility = View.VISIBLE
        toolScroll.visibility = View.VISIBLE
        viewBtn.text = "صفحات"
    }

    private fun hideKeyboard() {
        val m = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        m.hideSoftInputFromWindow(editor.windowToken, 0)
    }

    private fun setZoom(z: Float) {
        zoom = z.coerceIn(0.7f, 2.5f)
        prefs.edit().putFloat("zoom", zoom).apply()
        applyEditorMetrics()
    }

    private fun applyEditorMetrics() {
        val px = Ui.dp(this, 17) * zoom
        Metrics.pxPerPt = px / Metrics.basePt
        editor.setTextSize(TypedValue.COMPLEX_UNIT_PX, px)
        editor.typeface = Fonts.resolve(Metrics.defaultFont, false, false)
        editor.textDirection = if (Metrics.defaultRtl) View.TEXT_DIRECTION_FIRST_STRONG_RTL else View.TEXT_DIRECTION_FIRST_STRONG_LTR
    }

    // ---- text watching, history ------------------------------------------------------------------------------

    private val watcher = object : TextWatcher {
        private var chStart = 0
        private var chCount = 0

        override fun beforeTextChanged(s: CharSequence, start: Int, count: Int, after: Int) {
            if (internal) return
            val now = SystemClock.uptimeMillis()
            if (now - lastTypeAt > 1200L) pushUndo()
            lastTypeAt = now
        }

        override fun onTextChanged(s: CharSequence, start: Int, before: Int, count: Int) {
            if (internal) return
            chStart = start
            chCount = count
            textVersion++
        }

        override fun afterTextChanged(e: Editable) {
            if (internal) return
            internal = true
            try {
                val used = ParaNormalizer.normalize(e, max(0, chStart - 1), min(e.length, chStart + chCount + 1), pendingPara)
                if (used) pendingPara = null
                pending?.let { p ->
                    if (chCount > 0) for (a in p.attrs()) Format.applyAttr(e, chStart, min(e.length, chStart + chCount), a)
                }
            } finally {
                internal = false
            }
            markDirty()
            updateUndoButtons()
        }
    }

    private fun pushUndo() {
        history.push(History.Snap(SpannableStringBuilder(editor.text), editor.selectionStart, editor.selectionEnd))
        updateUndoButtons()
    }

    private fun updateUndoButtons() {
        undoBtn.alpha = if (history.canUndo) 1f else 0.35f
        redoBtn.alpha = if (history.canRedo) 1f else 0.35f
    }

    private fun undo() {
        val cur = History.Snap(SpannableStringBuilder(editor.text), editor.selectionStart, editor.selectionEnd)
        history.undo(cur)?.let { restore(it) }
        updateUndoButtons()
    }

    private fun redo() {
        val cur = History.Snap(SpannableStringBuilder(editor.text), editor.selectionStart, editor.selectionEnd)
        history.redo(cur)?.let { restore(it) }
        updateUndoButtons()
    }

    private fun restore(s: History.Snap) {
        internal = true
        try {
            val e = editor.text
            clearManagedSpans(e)
            e.replace(0, e.length, s.text)
            ParaNormalizer.normalize(e, 0, e.length, null)
            val n = e.length
            editor.setSelection(s.selStart.coerceIn(0, n), s.selEnd.coerceIn(0, n))
        } finally {
            internal = false
        }
        pending = null
        pendingPara = null
        markDirty()
        refreshToolbar()
    }

    private fun clearManagedSpans(e: Editable) {
        for (sp in e.getSpans(0, e.length, Any::class.java)) {
            if (sp is ParaSpan || sp is android.text.style.CharacterStyle) e.removeSpan(sp)
        }
    }

    private val autoSave = Runnable { if (dirty && uri != null && !busy) writeTo(uri!!, true) }

    private fun markDirty() {
        if (!dirty) {
            dirty = true
            updateTitle()
        }
        if (uri != null && ::editor.isInitialized) {
            editor.removeCallbacks(autoSave)
            editor.postDelayed(autoSave, 4000)
        }
    }

    private fun updateTitle() {
        titleView.text = (if (dirty) "● " else if (uri != null) "✓ " else "") + docName
    }

    // ---- selection, toolbar state --------------------------------------------------------------------------------

    private fun sel(): Pair<Int, Int> {
        val n = editor.text.length
        val a = editor.selectionStart.coerceIn(0, n)
        val b = editor.selectionEnd.coerceIn(0, n)
        return min(a, b) to max(a, b)
    }

    private fun onSelection() {
        if (internal) return
        if (textVersion == lastSelVersion) {
            pending = null
            pendingPara = null
        }
        lastSelVersion = textVersion
        refreshToolbar()
    }

    private fun curRun(): RunProps {
        val (s, e) = sel()
        var rp = Format.readAt(editor.text, s, e)
        pending?.let { p ->
            rp = rp.copy(
                bold = p.bold ?: rp.bold,
                italic = p.italic ?: rp.italic,
                underline = p.underline ?: rp.underline,
                strike = p.strike ?: rp.strike,
                sizePt = p.size ?: rp.sizePt,
                font = if (p.fontSet) p.font else rp.font,
            )
        }
        return rp
    }

    private fun curPara(): ParaProps {
        pendingPara?.let { return it }
        val e = editor.text
        val (s, _) = sel()
        val ps = Format.paragraphStart(e, s)
        if (ps == e.length && ps > 0) return Format.paraAt(e, ps - 1)
        return Format.paraAt(e, ps)
    }

    private fun paragraphIsRtl(pos: Int): Boolean {
        val e = editor.text
        val ps = Format.paragraphStart(e, pos)
        val pe = Format.paragraphEnd(e, pos)
        return Bidi.firstStrongRtl(e.subSequence(ps, pe)) ?: Metrics.defaultRtl
    }

    private fun refreshToolbar() {
        if (!::toolRow.isInitialized) return
        val rp = curRun()
        val pp = curPara()
        val rtl = paragraphIsRtl(sel().first)
        toolButtons["bold"]?.isSelected = rp.bold
        toolButtons["italic"]?.isSelected = rp.italic
        toolButtons["under"]?.isSelected = rp.underline
        toolButtons["strike"]?.isSelected = rp.strike
        toolButtons["size"]?.text = Ui.fmt(rp.sizePt ?: Metrics.basePt)
        toolButtons["font"]?.text = rp.font ?: "الخط"
        val logical = pp.align ?: Align.START
        val visualRight = (logical == Align.START && rtl) || (logical == Align.END && !rtl)
        val visualLeft = (logical == Align.START && !rtl) || (logical == Align.END && rtl)
        toolButtons["alignRight"]?.isSelected = visualRight
        toolButtons["alignLeft"]?.isSelected = visualLeft
        toolButtons["alignCenter"]?.isSelected = logical == Align.CENTER
        toolButtons["alignJustify"]?.isSelected = logical == Align.JUSTIFY
        toolButtons["rtl"]?.isSelected = rtl
        toolButtons["ltr"]?.isSelected = !rtl
        toolButtons["bullet"]?.isSelected = pp.list == ListKind.BULLET
        toolButtons["number"]?.isSelected = pp.list == ListKind.NUMBER
        toolButtons["pagebreak"]?.isSelected = pp.pageBreakBefore
    }

    // ---- formatting commands ---------------------------------------------------------------------------------------

    private fun charFormat(a: Attr) {
        val (s, e) = sel()
        if (s != e) {
            pushUndo()
            Format.applyAttr(editor.text, s, e, a)
            markDirty()
        } else {
            val p = pending ?: Pending().also { pending = it }
            p.set(a)
            lastSelVersion = textVersion
        }
        refreshToolbar()
    }

    private fun toggle(get: (RunProps) -> Boolean, make: (Boolean) -> Attr) {
        charFormat(make(!get(curRun())))
    }

    private fun stepSize(d: Float) {
        val cur = curRun().sizePt ?: Metrics.basePt
        charFormat(Attr.Size((cur + d).coerceIn(1f, 400f)))
    }

    private fun pickSize() {
        Ui.pickSize(this, curRun().sizePt ?: Metrics.basePt) { charFormat(Attr.Size(it)) }
    }

    private fun pickFont() {
        Ui.pickFont(this, { charFormat(Attr.Font(it)) }) {
            val i = Intent(Intent.ACTION_OPEN_DOCUMENT)
            i.addCategory(Intent.CATEGORY_OPENABLE)
            i.type = "*/*"
            startActivityForResult(i, REQ_FONT)
        }
    }

    private fun paraFormat(f: (ParaProps) -> ParaProps) {
        pushUndo()
        val (s, e) = sel()
        val touched = Format.updateParas(editor.text, s, e, f)
        if (!touched) {
            pendingPara = f(curPara())
            lastSelVersion = textVersion
        }
        markDirty()
        refreshToolbar()
    }

    /** "Right" and "left" are what the reader sees; the file stores start and end. */
    private fun alignVisual(right: Boolean) {
        paraFormat { p ->
            val e = editor.text
            val rtl = paragraphIsRtl(sel().first)
            p.copy(align = if (right == rtl) Align.START else Align.END).also { e.length }
        }
    }

    /** Makes the selected paragraphs run right to left or left to right by a mark at their start. */
    private fun setDirection(rtl: Boolean) {
        pushUndo()
        val e = editor.text
        val (s, t) = sel()
        val starts = ArrayList<Int>()
        var ps = Format.paragraphStart(e, s)
        val last = Format.paragraphStart(e, t)
        while (true) {
            starts.add(ps)
            val pe = Format.paragraphEnd(e, ps)
            if (ps >= last || pe >= e.length) break
            ps = pe
        }
        internal = true
        try {
            for (p in starts.reversed()) {
                if (p < e.length && (e[p] == Bidi.RLM || e[p] == Bidi.LRM)) e.delete(p, p + 1)
                val pe = Format.paragraphEnd(e, p)
                val effective = Bidi.firstStrongRtl(e.subSequence(p, pe)) ?: Metrics.defaultRtl
                if (effective != rtl) {
                    e.insert(p, (if (rtl) Bidi.RLM else Bidi.LRM).toString())
                    ParaNormalizer.normalize(e, p, p + 1, null)
                }
            }
        } finally {
            internal = false
        }
        markDirty()
        refreshToolbar()
    }

    // ---- tables and pictures ----------------------------------------------------------------------------------------

    private fun insertTable() {
        Ui.newTableDialog(this, page.contentWidthPt) { t -> insertObject(TableSpan(t), true) }
    }

    private fun insertObject(span: Any, ownParagraph: Boolean) {
        pushUndo()
        val e = editor.text
        val (s, t) = sel()
        internal = true
        var at: Int
        try {
            if (s != t) e.delete(s, t)
            val ps = Format.paragraphStart(e, s)
            val prefix = if (ownParagraph && s > ps) "\n" else ""
            val suffix = if (ownParagraph) "\n" else ""
            e.insert(s, prefix + Bridge.OBJ + suffix)
            at = s + prefix.length
            e.setSpan(span, at, at + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            ParaNormalizer.normalize(e, max(0, s - 1), min(e.length, s + prefix.length + 3), null)
            if (ownParagraph) Format.updateParas(e, at, at) { ParaProps() }
        } finally {
            internal = false
        }
        textVersion++
        markDirty()
        editor.setSelection(min(e.length, at + 2))
    }

    private fun pickImage() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT)
        i.addCategory(Intent.CATEGORY_OPENABLE)
        i.type = "image/*"
        startActivityForResult(i, REQ_IMAGE)
    }

    private fun addImage(bytes: ByteArray) {
        val o = BitmapFactory.Options()
        o.inJustDecodeBounds = true
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
        val w = o.outWidth
        val h = o.outHeight
        if (w <= 0 || h <= 0) {
            Ui.toast(this, "تعذر قراءة الصورة")
            return
        }
        var data = bytes
        var ext = when (o.outMimeType) {
            "image/png" -> "png"
            "image/jpeg" -> "jpg"
            else -> ""
        }
        if (ext.isEmpty() || bytes.size > 3_000_000 || max(w, h) > 3000) {
            var sample = 1
            while (max(w, h) / sample > 2000) sample *= 2
            val d = BitmapFactory.Options()
            d.inSampleSize = sample
            val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, d)
            if (bmp == null) {
                Ui.toast(this, "تعذر قراءة الصورة")
                return
            }
            val out = ByteArrayOutputStream()
            if (bmp.hasAlpha()) {
                bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
                ext = "png"
            } else {
                bmp.compress(Bitmap.CompressFormat.JPEG, 85, out)
                ext = "jpg"
            }
            data = out.toByteArray()
        }
        val wPt = min(w * 0.75f, page.contentWidthPt * 0.8f)
        val hPt = wPt * h / w
        insertObject(PicSpan(data, ext, wPt, hPt), false)
    }

    private fun onObjectTap(span: Any, at: Int) {
        val e = editor.text
        if (span is TableSpan) {
            Ui.editTable(this, span.table, { nt ->
                pushUndo()
                val st = e.getSpanStart(span)
                if (st >= 0) {
                    e.removeSpan(span)
                    e.setSpan(TableSpan(nt), st, st + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    markDirty()
                }
            }, {
                pushUndo()
                val st = e.getSpanStart(span)
                if (st >= 0) {
                    val ps = Format.paragraphStart(e, st)
                    val pe = Format.paragraphEnd(e, st)
                    e.delete(ps, if (pe == ps) ps + 1 else pe)
                }
            })
        } else if (span is PicSpan) {
            val labels = arrayOf("25% من عرض الصفحة", "50%", "75%", "100%", "حذف الصورة")
            AlertDialog.Builder(this).setTitle("الصورة").setItems(labels) { _, which ->
                val st = e.getSpanStart(span)
                if (st < 0) return@setItems
                pushUndo()
                if (which == 4) {
                    e.delete(st, st + 1)
                } else {
                    val frac = floatArrayOf(0.25f, 0.5f, 0.75f, 1f)[which]
                    val nw = page.contentWidthPt * frac
                    val nh = nw * span.heightPt / span.widthPt
                    e.removeSpan(span)
                    e.setSpan(PicSpan(span.data, span.ext, nw, nh), st, st + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    markDirty()
                }
            }.show()
        }
    }

    // ---- menu --------------------------------------------------------------------------------------------------------

    private fun showMenu(anchor: View) {
        val m = PopupMenu(this, anchor)
        m.menu.add(0, 1, 0, "مستند جديد")
        m.menu.add(0, 2, 1, "فتح ملف…")
        m.menu.add(0, 11, 1, "آخر الملفات")
        m.menu.add(0, 3, 2, "حفظ")
        m.menu.add(0, 4, 3, "حفظ باسم…")
        m.menu.add(0, 12, 3, "طباعة…")
        m.menu.add(0, 5, 4, "تصدير PDF")
        m.menu.add(0, 6, 5, "إعداد الصفحة")
        m.menu.add(0, 7, 6, "تكبير النص")
        m.menu.add(0, 8, 7, "تصغير النص")
        m.menu.add(0, 9, 8, if (Metrics.defaultRtl) "الاتجاه الافتراضي: يمين ← يسار (اضغط للتغيير)" else "الاتجاه الافتراضي: يسار → يمين (اضغط للتغيير)")
        m.menu.add(0, 10, 9, "إضافة خط من الجهاز")
        m.setOnMenuItemClickListener {
            when (it.itemId) {
                1 -> confirmDiscard("إنشاء مستند جديد") { newDoc() }
                2 -> confirmDiscard("فتح ملف آخر") { openPicker() }
                11 -> showRecent()
                12 -> printDoc()
                3 -> save()
                4 -> saveAs()
                5 -> exportPdf()
                6 -> Ui.pageSetup(this, page) { markDirty() }
                7 -> setZoom(zoom * 1.15f)
                8 -> setZoom(zoom / 1.15f)
                9 -> toggleDefaultDirection()
                10 -> {
                    val i = Intent(Intent.ACTION_OPEN_DOCUMENT)
                    i.addCategory(Intent.CATEGORY_OPENABLE)
                    i.type = "*/*"
                    startActivityForResult(i, REQ_FONT)
                }
            }
            true
        }
        m.show()
    }

    private fun recents(): List<Pair<String, String>> {
        val arr = try { org.json.JSONArray(prefs.getString("recent", "[]")) } catch (_: Exception) { org.json.JSONArray() }
        return (0 until arr.length()).map { arr.getJSONObject(it).let { o -> o.getString("u") to o.getString("n") } }
    }

    private fun addRecent(u: Uri, name: String) {
        val list = recents().filter { it.first != u.toString() }.toMutableList()
        list.add(0, u.toString() to name)
        val arr = org.json.JSONArray()
        for ((a, b) in list.take(8)) arr.put(org.json.JSONObject().put("u", a).put("n", b))
        prefs.edit().putString("recent", arr.toString()).apply()
    }

    private fun showRecent() {
        val list = recents()
        if (list.isEmpty()) {
            Ui.toast(this, "لا توجد ملفات حديثة")
            return
        }
        AlertDialog.Builder(this).setTitle("آخر الملفات")
            .setItems(list.map { it.second }.toTypedArray()) { _, i ->
                confirmDiscard("فتح ملف") { loadFromUri(Uri.parse(list[i].first)) }
            }.show()
    }

    private fun toggleDefaultDirection() {
        Metrics.defaultRtl = !Metrics.defaultRtl
        prefs.edit().putBoolean("rtl", Metrics.defaultRtl).apply()
        applyEditorMetrics()
        editor.requestLayout()
        refreshToolbar()
        Ui.toast(this, if (Metrics.defaultRtl) "الفقرات الفارغة تبدأ من اليمين" else "الفقرات الفارغة تبدأ من اليسار")
    }

    private fun confirmDiscard(what: String, then: () -> Unit) {
        if (!dirty) {
            then()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("تغييرات غير محفوظة")
            .setMessage("هل تريد تجاهل التغييرات والمتابعة ($what)؟")
            .setPositiveButton("تجاهل ومتابعة") { _, _ -> then() }
            .setNeutralButton("حفظ أولًا") { _, _ -> save() }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    // ---- documents -----------------------------------------------------------------------------------------------

    private fun newDoc() {
        val d = Doc(defaultSizePt = 14f, defaultRtl = Metrics.defaultRtl)
        d.blocks.add(Para())
        applyDoc(d, null, "مستند جديد", false)
    }

    private fun applyDoc(d: Doc, u: Uri?, name: String, isDirty: Boolean) {
        Metrics.basePt = d.defaultSizePt.coerceIn(6f, 72f)
        Metrics.defaultFont = d.defaultFont
        page = d.page
        applyEditorMetrics()
        val sp = Bridge.toSpannable(d)
        internal = true
        try {
            editor.setText(sp, TextView.BufferType.EDITABLE)
            editor.setSelection(0)
        } finally {
            internal = false
        }
        history.clear()
        pending = null
        pendingPara = null
        uri = u
        docName = name
        dirty = isDirty
        updateTitle()
        updateUndoButtons()
        showMobile()
        refreshToolbar()
    }

    private fun displayName(u: Uri): String {
        try {
            contentResolver.query(u, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) return c.getString(0) ?: ""
            }
        } catch (_: Exception) {
        }
        return u.lastPathSegment ?: "مستند"
    }

    private fun openFromIntent(i: Intent?): Boolean {
        if (i == null) return false
        val u: Uri = when (i.action) {
            Intent.ACTION_VIEW, Intent.ACTION_EDIT -> i.data
            Intent.ACTION_SEND -> if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java) else @Suppress("DEPRECATION") i.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
            else -> null
        } ?: return false
        loadFromUri(u)
        return true
    }

    private fun openPicker() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT)
        i.addCategory(Intent.CATEGORY_OPENABLE)
        i.type = "*/*"
        i.putExtra(Intent.EXTRA_MIME_TYPES, arrayOf(DOCX, "application/octet-stream"))
        startActivityForResult(i, REQ_OPEN)
    }

    private fun readAll(u: Uri, limit: Long): ByteArray {
        val input = contentResolver.openInputStream(u) ?: throw java.io.IOException("تعذر فتح الملف")
        input.use { s ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(16 * 1024)
            var total = 0L
            while (true) {
                val n = s.read(buf)
                if (n <= 0) break
                total += n
                if (total > limit) throw java.io.IOException("الملف كبير جدًا")
                out.write(buf, 0, n)
            }
            return out.toByteArray()
        }
    }

    private fun loadFromUri(u: Uri) {
        if (busy) return
        busy = true
        Ui.toast(this, "جارٍ فتح الملف…")
        val name = displayName(u)
        Thread {
            try {
                val bytes = readAll(u, MAX_IMPORT)
                val d = DocxReader.read(bytes.inputStream())
                runOnUiThread {
                    busy = false
                    applyDoc(d, u, name, false)
                    addRecent(u, name)
                }
            } catch (t: Throwable) {
                runOnUiThread {
                    busy = false
                    Ui.toast(this, "تعذر فتح الملف: ${t.message ?: t.javaClass.simpleName}")
                }
            }
        }.start()
    }

    private fun buildDoc(): Doc =
        Bridge.fromSpannable(editor.text, page, Metrics.basePt, Metrics.defaultFont, Metrics.defaultRtl)

    private fun save() {
        val u = uri
        if (u == null) saveAs() else writeTo(u)
    }

    private fun saveAs() {
        val i = Intent(Intent.ACTION_CREATE_DOCUMENT)
        i.addCategory(Intent.CATEGORY_OPENABLE)
        i.type = DOCX
        val base = docName.removeSuffix(".docx")
        i.putExtra(Intent.EXTRA_TITLE, "$base.docx")
        startActivityForResult(i, REQ_SAVE_AS)
    }

    private fun writeTo(u: Uri, silent: Boolean = false) {
        if (busy) return
        busy = true
        val d = buildDoc()
        Thread {
            try {
                val bos = ByteArrayOutputStream()
                DocxWriter.write(d, bos)
                val bytes = bos.toByteArray()
                val out = try {
                    contentResolver.openOutputStream(u, "wt")
                } catch (_: Exception) {
                    contentResolver.openOutputStream(u, "w")
                } ?: throw java.io.IOException("تعذر الكتابة في الملف")
                out.use { it.write(bytes) }
                runOnUiThread {
                    busy = false
                    uri = u
                    docName = displayName(u)
                    dirty = false
                    updateTitle()
                    File(filesDir, "draft.docx").delete()
                    prefs.edit().putBoolean("draft_dirty", false).apply()
                    addRecent(u, docName)
                    if (!silent) Ui.toast(this, "تم الحفظ")
                }
            } catch (t: Throwable) {
                runOnUiThread {
                    busy = false
                    Ui.toast(this, "تعذر الحفظ في الملف الأصلي، اختر مكانًا للحفظ")
                    if (!silent) saveAs()
                }
            }
        }.start()
    }

    private fun printDoc() {
        val model = try { PageRenderer.build(editor.text, page) } catch (t: Throwable) {
            Ui.toast(this, "تعذرت الطباعة: ${t.message ?: ""}")
            return
        }
        val bos = ByteArrayOutputStream()
        try { PageRenderer.exportPdf(model, bos) } catch (t: Throwable) {
            Ui.toast(this, "تعذرت الطباعة: ${t.message ?: ""}")
            return
        }
        val bytes = bos.toByteArray()
        val name = docName.removeSuffix(".docx")
        val pm = getSystemService(PRINT_SERVICE) as android.print.PrintManager
        pm.print(name, object : android.print.PrintDocumentAdapter() {
            override fun onLayout(old: android.print.PrintAttributes?, attrs: android.print.PrintAttributes?, cancel: android.os.CancellationSignal?, cb: LayoutResultCallback, extras: Bundle?) {
                if (cancel?.isCanceled == true) {
                    cb.onLayoutCancelled()
                    return
                }
                cb.onLayoutFinished(
                    android.print.PrintDocumentInfo.Builder("$name.pdf")
                        .setContentType(android.print.PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                        .setPageCount(model.pages.size)
                        .build(), true)
            }

            override fun onWrite(pages: Array<out android.print.PageRange>?, dest: android.os.ParcelFileDescriptor, cancel: android.os.CancellationSignal?, cb: WriteResultCallback) {
                try {
                    java.io.FileOutputStream(dest.fileDescriptor).use { it.write(bytes) }
                    cb.onWriteFinished(arrayOf(android.print.PageRange.ALL_PAGES))
                } catch (t: Throwable) {
                    cb.onWriteFailed(t.message)
                }
            }
        }, null)
    }

    private fun exportPdf() {
        val i = Intent(Intent.ACTION_CREATE_DOCUMENT)
        i.addCategory(Intent.CATEGORY_OPENABLE)
        i.type = "application/pdf"
        i.putExtra(Intent.EXTRA_TITLE, docName.removeSuffix(".docx") + ".pdf")
        startActivityForResult(i, REQ_PDF)
    }

    private fun writePdf(u: Uri) {
        try {
            val model = PageRenderer.build(editor.text, page)
            val bos = ByteArrayOutputStream()
            PageRenderer.exportPdf(model, bos)
            val bytes = bos.toByteArray()
            Thread {
                try {
                    val out = contentResolver.openOutputStream(u, "wt") ?: throw java.io.IOException("تعذر الكتابة")
                    out.use { it.write(bytes) }
                    runOnUiThread { Ui.toast(this, "تم تصدير PDF") }
                } catch (t: Throwable) {
                    runOnUiThread { Ui.toast(this, "تعذر التصدير: ${t.message ?: t.javaClass.simpleName}") }
                }
            }.start()
        } catch (t: Throwable) {
            Ui.toast(this, "تعذر التصدير: ${t.message ?: t.javaClass.simpleName}")
        }
    }

    // ---- draft ------------------------------------------------------------------------------------------------------

    private fun saveDraft() {
        if (!dirty || !::editor.isInitialized) return
        val d = try { buildDoc() } catch (_: Throwable) { return }
        val f = File(filesDir, "draft.docx")
        prefs.edit().putBoolean("draft_dirty", true).putString("draft_name", docName).putString("draft_uri", uri?.toString()).apply()
        Thread {
            try {
                val bos = ByteArrayOutputStream()
                DocxWriter.write(d, bos)
                f.writeBytes(bos.toByteArray())
            } catch (_: Throwable) {
            }
        }.start()
    }

    private fun restoreDraft(): Boolean {
        val f = File(filesDir, "draft.docx")
        if (!prefs.getBoolean("draft_dirty", false) || !f.exists()) return false
        val name = prefs.getString("draft_name", "مستند") ?: "مستند"
        val u = prefs.getString("draft_uri", null)?.let { Uri.parse(it) }
        busy = true
        Thread {
            try {
                val d = DocxReader.read(f.inputStream())
                runOnUiThread {
                    busy = false
                    applyDoc(d, u, name, true)
                    Ui.toast(this, "تمت استعادة آخر تعديلات غير محفوظة")
                }
            } catch (_: Throwable) {
                runOnUiThread {
                    busy = false
                    newDoc()
                }
            }
        }.start()
        return true
    }

    // ---- results ------------------------------------------------------------------------------------------------------

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK) return
        val u = data?.data ?: return
        when (requestCode) {
            REQ_OPEN -> {
                try {
                    contentResolver.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                } catch (_: Exception) {
                    try { contentResolver.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) {}
                }
                loadFromUri(u)
            }
            REQ_SAVE_AS -> {
                try { contentResolver.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) } catch (_: Exception) {}
                writeTo(u)
            }
            REQ_PDF -> writePdf(u)
            REQ_IMAGE -> {
                try {
                    addImage(readAll(u, 25L * 1024 * 1024))
                } catch (t: Throwable) {
                    Ui.toast(this, "تعذر قراءة الصورة: ${t.message ?: ""}")
                }
            }
            REQ_FONT -> {
                try {
                    val name = displayName(u).substringBeforeLast('.')
                    val ext = displayName(u).substringAfterLast('.', "").lowercase()
                    if (ext != "ttf" && ext != "otf") {
                        Ui.toast(this, "اختر ملف خط بصيغة ttf أو otf")
                        return
                    }
                    val added = Fonts.add(name, readAll(u, 25L * 1024 * 1024))
                    if (added == null) {
                        Ui.toast(this, "الملف ليس خطًا صالحًا")
                    } else {
                        Ui.toast(this, "أُضيف الخط: $added")
                        charFormat(Attr.Font(added))
                    }
                } catch (t: Throwable) {
                    Ui.toast(this, "تعذر إضافة الخط: ${t.message ?: ""}")
                }
            }
        }
    }
}

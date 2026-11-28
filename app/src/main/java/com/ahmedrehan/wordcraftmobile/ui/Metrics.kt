package com.ahmedrehan.wordcraftmobile.ui

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.text.TextPaint
import java.io.File

/**
 * Shared drawing state. Spans measure in points; [pxPerPt] turns points into pixels for whatever is being
 * laid out right now (the editor at its zoom, or a page at [PAGE_UNIT] pixels per point). Everything runs on
 * the main thread, so one set of values is enough.
 */
object Metrics {
    const val PAGE_UNIT = 4f

    /** The size, in points, that the editor's base text size stands for. */
    var basePt = 12f
    var pxPerPt = 1.5f
    var contentWidthPx = 600f
    var defaultRtl = true
    var defaultFont: String? = null

    inline fun <T> asPage(contentWidthPx: Float, block: () -> T): T {
        val a = pxPerPt
        val b = this.contentWidthPx
        pxPerPt = PAGE_UNIT
        this.contentWidthPx = contentWidthPx
        try {
            return block()
        } finally {
            pxPerPt = a
            this.contentWidthPx = b
        }
    }

    fun basePaint(k: Float): TextPaint {
        val p = TextPaint(Paint.ANTI_ALIAS_FLAG)
        p.textSize = basePt * k
        p.color = 0xFF000000.toInt()
        p.typeface = Fonts.resolve(defaultFont, false, false)
        return p
    }
}

/** The fonts the picker offers: common Word names mapped to what Android has, plus fonts the user added. */
object Fonts {
    val builtin = listOf(
        "Arial", "Calibri", "Tahoma", "Verdana", "Segoe UI",
        "Times New Roman", "Cambria", "Georgia",
        "Traditional Arabic", "Simplified Arabic", "Sakkal Majalla",
        "Courier New", "Consolas",
    )

    private val serif = setOf("times new roman", "cambria", "georgia", "traditional arabic", "simplified arabic", "sakkal majalla", "noto naskh arabic", "amiri", "scheherazade", "book antiqua", "garamond", "palatino linotype")
    private val mono = setOf("courier new", "consolas", "lucida console", "monospace", "courier")

    private var dir: File? = null
    private val custom = LinkedHashMap<String, Typeface>()
    private val cache = HashMap<String, Typeface>()

    fun init(context: Context) {
        val d = File(context.filesDir, "fonts")
        d.mkdirs()
        dir = d
        custom.clear()
        cache.clear()
        for (f in d.listFiles().orEmpty().sortedBy { it.name }) {
            val ext = f.extension.lowercase()
            if (ext != "ttf" && ext != "otf") continue
            try {
                custom[f.nameWithoutExtension] = Typeface.createFromFile(f)
            } catch (_: Exception) {
            }
        }
    }

    fun customNames(): List<String> = custom.keys.toList()

    /** Copies a font file into the app's storage and makes it available by its file name. */
    fun add(name: String, bytes: ByteArray): String? {
        val d = dir ?: return null
        val clean = name.replace(Regex("[^\\p{L}\\p{N} _.-]"), "_").take(60).ifBlank { "font" }
        val f = File(d, "$clean.ttf")
        f.writeBytes(bytes)
        return try {
            val tf = Typeface.createFromFile(f)
            custom[clean] = tf
            cache.clear()
            clean
        } catch (_: Exception) {
            f.delete()
            null
        }
    }

    fun resolve(name: String?, bold: Boolean, italic: Boolean): Typeface {
        val style = (if (bold) Typeface.BOLD else 0) or (if (italic) Typeface.ITALIC else 0)
        val key = "${name ?: ""}|$style"
        cache[key]?.let { return it }
        val base: Typeface = when {
            name == null -> Typeface.SANS_SERIF
            custom.containsKey(name) -> custom.getValue(name)
            name.lowercase() in serif -> Typeface.SERIF
            name.lowercase() in mono -> Typeface.MONOSPACE
            else -> Typeface.SANS_SERIF
        }
        val tf = Typeface.create(base, style)
        cache[key] = tf
        return tf
    }
}

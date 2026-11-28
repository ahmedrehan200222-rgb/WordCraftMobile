package com.ahmedrehan.wordcraftmobile.doc

/** Direction helpers shared by the file layer and the editor. */
object Bidi {
    /** A character of a right-to-left script (Arabic, Hebrew, Syriac, Thaana and so on). */
    fun isRtlChar(c: Char): Boolean {
        val d = Character.getDirectionality(c)
        return d == Character.DIRECTIONALITY_RIGHT_TO_LEFT || d == Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC
    }

    fun isStrongLtr(c: Char): Boolean = Character.getDirectionality(c) == Character.DIRECTIONALITY_LEFT_TO_RIGHT

    /**
     * The direction of the first strong letter (UAX #9 rule P2): true for right to left, false for left to
     * right, null when the text has no strong character. U+200F and U+200E count as strong marks.
     */
    fun firstStrongRtl(text: CharSequence): Boolean? {
        for (c in text) {
            if (c == RLM) return true
            if (c == LRM) return false
            if (isRtlChar(c)) return true
            if (isStrongLtr(c)) return false
        }
        return null
    }

    /** Is there more right-to-left than other text? */
    fun mostlyRtl(text: CharSequence): Boolean {
        var rtl = 0
        var other = 0
        for (c in text) {
            if (!Character.isLetter(c)) continue
            if (isRtlChar(c)) rtl++ else other++
        }
        return rtl > other
    }

    const val RLM = '‏'
    const val LRM = '‎'
}

package com.ahmedrehan.wordcraftmobile.ui

import android.content.Context
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.widget.EditText
import android.text.style.ReplacementSpan
import kotlin.math.max
import kotlin.math.min

/** The editor: an EditText that also reports taps on pictures and tables, selection changes and pinch zoom. */
class DocEditText(context: Context) : EditText(context) {
    /** Called with the span and its text offset when a picture or table is tapped. */
    var onObjectTap: ((Any, Int) -> Unit)? = null
    var onSelectionChange: (() -> Unit)? = null
    var onPinch: ((Float) -> Unit)? = null

    private val taps = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onSingleTapUp(e: MotionEvent): Boolean = handleTap(e)
    })

    private val pinch = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(d: ScaleGestureDetector): Boolean {
            onPinch?.invoke(d.scaleFactor)
            return true
        }
    })

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        if (View.MeasureSpec.getMode(widthMeasureSpec) != View.MeasureSpec.UNSPECIFIED) {
            val w = View.MeasureSpec.getSize(widthMeasureSpec)
            Metrics.contentWidthPx = (w - compoundPaddingLeft - compoundPaddingRight).toFloat().coerceAtLeast(50f)
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    override fun onSelectionChanged(selStart: Int, selEnd: Int) {
        super.onSelectionChanged(selStart, selEnd)
        onSelectionChange?.invoke()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        pinch.onTouchEvent(event)
        if (pinch.isInProgress) return true
        taps.onTouchEvent(event)
        return super.onTouchEvent(event)
    }

    private fun handleTap(e: MotionEvent): Boolean {
        val l = layout ?: return false
        val t = text ?: return false
        val x = e.x + scrollX - totalPaddingLeft
        val y = e.y + scrollY - totalPaddingTop
        if (y < 0f || y > l.height) return false
        val line = l.getLineForVertical(y.toInt())
        val ls = l.getLineStart(line)
        val le = l.getLineEnd(line)
        for (sp in t.getSpans(ls, le, ReplacementSpan::class.java)) {
            val st = t.getSpanStart(sp)
            if (st < ls || st >= le) continue
            if (sp is TableSpan) {
                onObjectTap?.invoke(sp, st)
                return true
            }
            if (sp is PicSpan) {
                val a = l.getPrimaryHorizontal(st)
                val b = l.getPrimaryHorizontal(st + 1)
                if (x >= min(a, b) && x <= max(a, b)) {
                    onObjectTap?.invoke(sp, st)
                    return true
                }
            }
        }
        return false
    }
}

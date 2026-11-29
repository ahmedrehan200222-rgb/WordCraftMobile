package com.ahmedrehan.wordcraftmobile.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.widget.OverScroller
import kotlin.math.max

/** Shows the pages one under another, with pinch zoom, panning and a tap that jumps to that text. */
class PageView(context: Context) : View(context) {
    var model: PageModel? = null
        set(v) {
            field = v
            clamp()
            invalidate()
        }

    /** Called with the text offset that was tapped. */
    var onTapText: ((Int) -> Unit)? = null

    private val density = resources.displayMetrics.density
    private val gap = 14f * density
    private val side = 12f * density
    private var zoom = 1f
    private var sx = 0f
    private var sy = 0f
    private val scroller = OverScroller(context)
    private val bg = Paint().apply { color = 0xFFB8BCC2.toInt() }
    private val shadow = Paint().apply { color = 0x33000000 }

    private fun scale(): Float {
        val m = model ?: return 1f
        return ((width - 2 * side) / m.unitW).coerceAtLeast(0.01f) * zoom
    }

    private fun contentW(): Float {
        val m = model ?: return width.toFloat()
        return max(width.toFloat(), m.unitW * scale() + 2 * side)
    }

    private fun contentH(): Float {
        val m = model ?: return height.toFloat()
        return m.pages.size * (m.unitH * scale() + gap) + gap
    }

    private fun originX(): Float {
        val m = model ?: return 0f
        val pw = m.unitW * scale()
        return if (contentW() <= width) (width - pw) / 2f else side - sx
    }

    private fun pageTop(i: Int): Float {
        val m = model ?: return 0f
        return gap + i * (m.unitH * scale() + gap) - sy
    }

    private fun clamp() {
        sx = sx.coerceIn(0f, max(0f, contentW() - width))
        sy = sy.coerceIn(0f, max(0f, contentH() - height))
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        clamp()
    }

    override fun onDraw(c: Canvas) {
        c.drawPaint(bg)
        val m = model ?: return
        val k = scale()
        val ox = originX()
        for (i in m.pages.indices) {
            val top = pageTop(i)
            val bottom = top + m.unitH * k
            if (bottom < 0f || top > height) continue
            c.drawRect(ox + 3f * density, top + 3f * density, ox + m.unitW * k + 3f * density, bottom + 3f * density, shadow)
            c.save()
            c.translate(ox, top)
            c.scale(k, k)
            PageRenderer.drawPage(c, m, i)
            c.restore()
        }
        // which page is in the middle of the screen
        var cur = 0
        for (i in m.pages.indices) if (pageTop(i) + m.unitH * k / 2f < height / 2f + m.unitH * k / 2f) cur = i
        val label = "${cur + 1} / ${m.pages.size}"
        val tw = badgeText.measureText(label)
        val bx = width / 2f
        val by = height - 22f * density
        c.drawRoundRect(bx - tw / 2f - 12f * density, by - 18f * density, bx + tw / 2f + 12f * density, by + 8f * density, 14f * density, 14f * density, badgeBg)
        c.drawText(label, bx - tw / 2f, by, badgeText)
    }

    private val badgeBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xCC202124.toInt() }
    private val badgeText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt()
        textSize = 13f * density
    }

    override fun computeScroll() {
        if (scroller.computeScrollOffset()) {
            sx = scroller.currX.toFloat()
            sy = scroller.currY.toFloat()
            clamp()
            postInvalidateOnAnimation()
        }
    }

    private val scaleDetector = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(d: ScaleGestureDetector): Boolean {
            zoomBy(d.scaleFactor, d.focusX, d.focusY)
            return true
        }
    })

    private fun zoomBy(f: Float, fx: Float, fy: Float) {
        val nz = (zoom * f).coerceIn(0.6f, 4f)
        val real = nz / zoom
        zoom = nz
        // keep the point under the fingers where it was
        sx = (sx + fx) * real - fx
        sy = (sy + fy) * real - fy
        clamp()
        invalidate()
    }

    private val gestures = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent): Boolean {
            scroller.forceFinished(true)
            return true
        }

        override fun onScroll(e1: MotionEvent?, e2: MotionEvent, dx: Float, dy: Float): Boolean {
            sx += dx
            sy += dy
            clamp()
            invalidate()
            return true
        }

        override fun onFling(e1: MotionEvent?, e2: MotionEvent, vx: Float, vy: Float): Boolean {
            scroller.fling(
                sx.toInt(), sy.toInt(), -vx.toInt(), -vy.toInt(),
                0, max(0f, contentW() - width).toInt(), 0, max(0f, contentH() - height).toInt(),
            )
            postInvalidateOnAnimation()
            return true
        }

        override fun onDoubleTap(e: MotionEvent): Boolean {
            val target = if (zoom < 1.5f) 2f else 1f
            zoomBy(target / zoom, e.x, e.y)
            return true
        }

        override fun onSingleTapUp(e: MotionEvent): Boolean {
            val m = model ?: return false
            val k = scale()
            val ox = originX()
            for (i in m.pages.indices) {
                val top = pageTop(i)
                if (e.y >= top && e.y <= top + m.unitH * k) {
                    val off = PageRenderer.hitTest(m, i, (e.x - ox) / k, (e.y - top) / k)
                    if (off >= 0) onTapText?.invoke(off)
                    return true
                }
            }
            return false
        }
    })

    override fun onTouchEvent(e: MotionEvent): Boolean {
        scaleDetector.onTouchEvent(e)
        if (!scaleDetector.isInProgress) gestures.onTouchEvent(e)
        return true
    }

    /** Scrolls so that page [i] is at the top. */
    fun showPage(i: Int) {
        val m = model ?: return
        sy = (gap + i * (m.unitH * scale() + gap) - gap).coerceAtLeast(0f)
        clamp()
        invalidate()
    }
}

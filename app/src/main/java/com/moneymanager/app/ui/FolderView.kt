package com.moneymanager.app.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.tan

/**
 * Native port of the "InteractiveFolder" web component: a folder that opens on tap, papers that fan
 * out with spring physics, and a paper that drifts under your finger (the web version used the mouse).
 * Drawn on a Canvas with a tiny spring solver (same stiffness/damping as the framer-motion original),
 * so no libraries are needed. Respects the system "Remove animations" setting.
 */
class FolderView @JvmOverloads constructor(ctx: Context, attrs: AttributeSet? = null) : View(ctx, attrs) {

    /** One paper: a short title (e.g. "+৳ 500") and an optional second line. Null title = blank lines. */
    data class Paper(val title: String?, val sub: String? = null, val titleColor: Int? = null)

    var color: Int = 0xFF5227FF.toInt()
        set(v) { field = v; backColor = darken(v, 0.12f); invalidate() }
    var label: String? = null
        set(v) { field = v; invalidate() }
    var papers: List<Paper> = emptyList()
        set(v) { field = v; invalidate() }
    /** Scale factor (1 = the original 110×85 dp folder). */
    var scale: Float = 1f
        set(v) { field = v; requestLayout() }

    /** Called when the folder opens or closes because of a tap. */
    var onToggle: ((Boolean) -> Unit)? = null
    /** Called when an open paper is tapped. */
    var onPaperClick: ((Int) -> Unit)? = null

    var isOpen = false
        private set

    private var backColor = darken(color, 0.12f)
    private val d = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        textAlign = Paint.Align.CENTER
    }
    private val rect = RectF()

    // ---------- springs ----------

    private class Spring(var value: Float, val k: Float, val c: Float) {
        var target = value
        var velocity = 0f
        fun step(dt: Float) {
            val force = -k * (value - target) - c * velocity
            velocity += force * dt
            value += velocity * dt
        }
        val settled get() = abs(value - target) < 0.001f && abs(velocity) < 0.01f
        fun snap() { value = target; velocity = 0f }
    }

    /** 0 = closed, 1 = open (flap). */
    private val flap = Spring(0f, 300f, 25f)
    /** Per paper: open amount, drift x/y (px), hover scale. */
    private val paperOpen = List(3) { Spring(0f, 260f, 20f) }
    private val driftX = List(3) { Spring(0f, 260f, 20f) }
    private val driftY = List(3) { Spring(0f, 260f, 20f) }
    private val hover = List(3) { Spring(1f, 260f, 20f) }
    private val springs = listOf(flap) + paperOpen + driftX + driftY + hover
    private var lastFrame = 0L

    fun setOpen(open: Boolean, animate: Boolean = true) {
        if (open == isOpen && animate) return
        isOpen = open
        flap.target = if (open) 1f else 0f
        paperOpen.forEach { it.target = if (open) 1f else 0f }
        if (!open) clearHover()
        if (!animate || !ValueAnimator.areAnimatorsEnabled()) springs.forEach { it.snap() }
        kick()
    }

    private fun clearHover() {
        hovered = -1
        driftX.forEach { it.target = 0f }; driftY.forEach { it.target = 0f }; hover.forEach { it.target = 1f }
    }

    private fun kick() { lastFrame = 0L; postInvalidateOnAnimation() }

    // ---------- geometry (dp × scale) ----------

    private fun u(v: Float) = v * d * scale
    private val paperW = floatArrayOf(75f, 85f, 95f)
    private val paperH = floatArrayOf(65f, 70f, 75f)
    /** Open positions from the web component: x/y as fractions of the paper size, rotation in degrees. */
    private val openX = floatArrayOf(-1.2f, 0.1f, -0.5f)
    private val openY = floatArrayOf(-0.75f, -0.75f, -1.05f)
    private val openRot = floatArrayOf(-15f, 15f, 5f)

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        // Room for the papers fanned out above and beside the folder.
        val w = u(230f).toInt() + paddingLeft + paddingRight
        val h = u(200f).toInt() + paddingTop + paddingBottom
        setMeasuredDimension(resolveSize(w, widthMeasureSpec), resolveSize(h, heightMeasureSpec))
    }

    /** Folder back rectangle (without the tab). */
    private fun back(out: RectF) {
        val w = u(110f); val h = u(85f)
        val cx = paddingLeft + (width - paddingLeft - paddingRight) / 2f
        val bottom = height - paddingBottom - u(10f)
        out.set(cx - w / 2, bottom - h, cx + w / 2, bottom)
    }

    private fun paperRect(i: Int, b: RectF, out: RectF) {
        val w = u(paperW[i]); val h = u(paperH[i])
        val t = paperOpen[i].value
        val x = lerp(-0.5f, openX[i], t) * w + driftX[i].value
        val y = lerp(0.10f, openY[i], t) * h + driftY[i].value
        val left = b.centerX() + x
        val top = b.top + y
        out.set(left, top, left + w, top + h)
    }

    // ---------- drawing ----------

    override fun onDraw(canvas: Canvas) {
        stepSprings()
        val b = RectF(); back(b)
        val r = u(12f)

        // back + tab
        paint.color = backColor
        paint.setShadowLayer(u(if (isOpen) 14f else 6f), 0f, u(if (isOpen) 8f else 3f), 0x22000000)
        canvas.drawRoundRect(b, r, r, paint)
        paint.clearShadowLayer()
        rect.set(b.left, b.top - u(12f), b.left + u(35f), b.top + u(6f))
        canvas.drawRoundRect(rect, u(6f), u(6f), paint)
        canvas.drawRect(b.left, b.top, b.left + r, b.top + r, paint) // square top-left corner like the original

        // papers (back to front)
        val pr = RectF()
        for (i in 0 until 3) {
            paperRect(i, b, pr)
            canvas.save()
            val rot = openRot[i] * paperOpen[i].value
            val s = hover[i].value
            canvas.rotate(rot, pr.centerX(), pr.centerY())
            canvas.scale(s, s, pr.centerX(), pr.centerY())
            paint.color = PAPER[i]
            paint.setShadowLayer(u(4f), 0f, u(1.5f), 0x1A000000)
            canvas.drawRoundRect(pr, u(8f), u(8f), paint)
            paint.clearShadowLayer()
            drawPaperContent(canvas, i, pr)
            canvas.restore()
        }

        // front flap: two halves that skew apart and drop when open
        val p = flap.value
        for (side in 0..1) {
            canvas.save()
            val skew = tan(Math.toRadians((if (side == 0) 15.0 else -15.0) * p)).toFloat()
            canvas.translate(b.centerX(), b.bottom + u(4f) * p)
            canvas.scale(1f, 1f - 0.4f * p)
            canvas.skew(-skew, 0f)
            canvas.translate(-b.centerX(), -b.bottom)
            if (side == 0) canvas.clipRect(b.left - u(1f), b.top, b.centerX() + 0.5f, b.bottom)
            else canvas.clipRect(b.centerX() - 0.5f, b.top, b.right + u(1f), b.bottom)
            paint.color = color
            canvas.drawRoundRect(b, r, r, paint)
            // soft highlight along the top edge of the flap
            paint.color = 0x22FFFFFF
            rect.set(b.left, b.top, b.right, b.top + u(3f))
            canvas.drawRoundRect(rect, r, r, paint)
            canvas.restore()
        }

        // label on the closed flap
        label?.let {
            val alpha = ((1f - p * 2.5f).coerceIn(0f, 1f) * 230).toInt()
            if (alpha > 0) {
                textPaint.color = Color.argb(alpha, 255, 255, 255)
                textPaint.textSize = u(12f)
                canvas.drawText(ellipsize(it, b.width() - u(16f)), b.centerX(), b.centerY() + u(4f), textPaint)
            }
        }

        if (springs.any { !it.settled }) postInvalidateOnAnimation()
    }

    private fun drawPaperContent(canvas: Canvas, i: Int, pr: RectF) {
        val paper = papers.getOrNull(i)
        val visible = paperOpen[i].value > 0.35f
        if (paper?.title != null && visible) {
            textPaint.color = paper.titleColor ?: 0xFF1A1A1B.toInt()
            textPaint.textSize = u(12.5f)
            textPaint.typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            val subY = if (paper.sub != null) pr.centerY() - u(2f) else pr.centerY() + u(4f)
            canvas.drawText(ellipsize(paper.title, pr.width() - u(10f)), pr.centerX(), subY, textPaint)
            paper.sub?.let {
                textPaint.color = 0xFF6B6B76.toInt()
                textPaint.textSize = u(9.5f)
                textPaint.typeface = Typeface.create("sans-serif", Typeface.NORMAL)
                canvas.drawText(ellipsize(it, pr.width() - u(10f)), pr.centerX(), subY + u(14f), textPaint)
            }
        } else {
            // placeholder lines, like the web component's empty papers
            paint.color = 0x2E1A1A1B
            val x = pr.left + u(8f); val lh = u(4f)
            val widths = floatArrayOf(0.75f, 0.5f, 0.66f)
            for (n in 0 until 3) {
                val y = pr.top + u(10f) + n * u(8f)
                rect.set(x, y, x + (pr.width() - u(16f)) * widths[n], y + lh)
                canvas.drawRoundRect(rect, lh, lh, paint)
            }
        }
    }

    private fun ellipsize(s: String, max: Float): String {
        if (textPaint.measureText(s) <= max) return s
        var t = s
        while (t.length > 1 && textPaint.measureText("$t…") > max) t = t.dropLast(1)
        return "$t…"
    }

    private fun stepSprings() {
        val now = System.nanoTime()
        if (lastFrame == 0L) { lastFrame = now; return }
        val dt = ((now - lastFrame) / 1e9f).coerceAtMost(1f / 30f)
        lastFrame = now
        if (!ValueAnimator.areAnimatorsEnabled()) { springs.forEach { it.snap() }; return }
        val steps = 4
        repeat(steps) { springs.forEach { s -> s.step(dt / steps) } }
    }

    // ---------- touch: tap to open/close, drag a paper to make it drift ----------

    private var downX = 0f
    private var downY = 0f
    private var hovered = -1

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val b = RectF(); back(b)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.x; downY = e.y
                hovered = if (isOpen) paperAt(e.x, e.y, b) else -1
                if (hovered >= 0) {
                    parent?.requestDisallowInterceptTouchEvent(true)
                    hover[hovered].target = 1.1f
                    drift(e, b)
                } else if (!b.contains(e.x, e.y) && !isOpen) {
                    return false // let the list scroll when touching empty space
                }
                isPressed = true
                kick()
                return true
            }
            MotionEvent.ACTION_MOVE -> if (hovered >= 0) drift(e, b)
            MotionEvent.ACTION_UP -> {
                isPressed = false
                val tap = hypot(e.x - downX, e.y - downY) < 12 * d
                val wasPaper = hovered
                clearHover(); kick()
                if (tap) {
                    if (wasPaper >= 0 && papers.getOrNull(wasPaper)?.title != null && onPaperClick != null) {
                        onPaperClick?.invoke(wasPaper)
                    } else {
                        performClick()
                    }
                }
                return true
            }
            MotionEvent.ACTION_CANCEL -> { isPressed = false; clearHover(); kick() }
        }
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        setOpen(!isOpen)
        onToggle?.invoke(isOpen)
        return true
    }

    private fun drift(e: MotionEvent, b: RectF) {
        val pr = RectF(); paperRect(hovered, b, pr)
        // The original moves 20% of the pointer's distance from the paper's resting centre.
        val cx = pr.centerX() - driftX[hovered].value
        val cy = pr.centerY() - driftY[hovered].value
        driftX[hovered].target = ((e.x - cx) * 0.2f).coerceIn(-u(30f), u(30f))
        driftY[hovered].target = ((e.y - cy) * 0.2f).coerceIn(-u(30f), u(30f))
        kick()
    }

    private fun paperAt(x: Float, y: Float, b: RectF): Int {
        val pr = RectF()
        for (i in 2 downTo 0) { paperRect(i, b, pr); if (pr.contains(x, y)) return i }
        return -1
    }

    init {
        isClickable = true
        isFocusable = true
        setLayerType(LAYER_TYPE_SOFTWARE, null) // soft shadows on every Android version
    }

    companion object {
        private val PAPER = intArrayOf(0xFFE6E6E6.toInt(), 0xFFF2F2F2.toInt(), 0xFFFFFFFF.toInt())

        private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t

        /** Same maths as the web component's darkenColor(). */
        fun darken(c: Int, percent: Float): Int {
            val f = 1f - percent
            return Color.argb(Color.alpha(c), (Color.red(c) * f).toInt(), (Color.green(c) * f).toInt(), (Color.blue(c) * f).toInt())
        }
    }
}

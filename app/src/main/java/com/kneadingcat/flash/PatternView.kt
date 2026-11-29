package com.kneadingcat.flash

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View

/**
 * Draws a pattern as a timeline: filled blocks for ON segments on a faint track.
 * All presets share the same time scale ([scaleMs]) so their lengths are comparable.
 * [progress] (0..1 of the pattern, or -1 for none) draws a playhead during preview.
 */
class PatternView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs) {

    var timings: List<Long> = emptyList()
        set(value) { field = value; invalidate() }

    var scaleMs: Long = 1000
        set(value) { field = value.coerceAtLeast(1); invalidate() }

    var progress: Float = -1f
        set(value) { field = value; invalidate() }

    var color: Int = 0xFF4CAF50.toInt()
        set(value) {
            field = value
            onPaint.color = value
            trackPaint.color = (value and 0x00FFFFFF) or 0x33000000
            headPaint.color = value
            invalidate()
        }

    private val onPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val headPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = 3f * resources.displayMetrics.density }
    private val rect = RectF()

    init { color = color }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val h = (14 * resources.displayMetrics.density).toInt()
        setMeasuredDimension(
            MeasureSpec.getSize(widthMeasureSpec),
            resolveSize(h, heightMeasureSpec)
        )
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat() - paddingLeft - paddingRight
        val top = paddingTop.toFloat()
        val bottom = height.toFloat() - paddingBottom
        val r = (bottom - top) / 4
        val pxPerMs = w / scaleMs

        rect.set(paddingLeft.toFloat(), top + (bottom - top) * 0.4f, paddingLeft + w, bottom - (bottom - top) * 0.4f)
        canvas.drawRoundRect(rect, r, r, trackPaint)

        var t = 0L
        timings.forEachIndexed { i, ms ->
            if (i % 2 == 0) {
                val minPx = 2 * resources.displayMetrics.density
                val left = paddingLeft + t * pxPerMs
                rect.set(left, top, left + maxOf(ms * pxPerMs, minPx), bottom)
                canvas.drawRoundRect(rect, r, r, onPaint)
            }
            t += ms
        }

        if (progress >= 0f) {
            val x = paddingLeft + progress * timings.sum() * pxPerMs
            canvas.drawLine(x, 0f, x, height.toFloat(), headPaint)
        }
    }
}

package com.luthfikarim.bagiwaris.ui.common

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import kotlin.math.min

/**
 * Lightweight custom Canvas Donut/Pie chart view for visualizing Tirkah asset composition
 * without adding third-party charting libraries.
 */
class PieChartView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    data class Slice(
        val label: String,
        val value: Double,
        val color: Int
    )

    private var slices: List<Slice> = emptyList()
    private val slicePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val holePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xFF1F1611.toInt()
    }
    private val emptyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xFF2D2018.toInt()
    }
    private val centerTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFAF3E6.toInt()
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }
    private val oval = RectF()
    private var centerLabel: String = ""

    fun setData(items: List<Slice>, centerText: String = "") {
        slices = items.filter { it.value > 0.0 }
        centerLabel = centerText
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val size = min(width, height).toFloat()
        if (size <= 0f) return

        val pad = size * 0.06f
        val left = (width - size) / 2f + pad
        val top = (height - size) / 2f + pad
        val right = left + size - pad * 2f
        val bottom = top + size - pad * 2f
        oval.set(left, top, right, bottom)

        val total = slices.sumOf { it.value }
        if (total <= 0.0) {
            canvas.drawOval(oval, emptyPaint)
        } else {
            var startAngle = -90f
            for (slice in slices) {
                val sweep = ((slice.value / total) * 360.0).toFloat()
                slicePaint.color = slice.color
                canvas.drawArc(oval, startAngle, sweep, true, slicePaint)
                startAngle += sweep
            }
        }

        // Donut hole for clean modern readability
        val cx = width / 2f
        val cy = height / 2f
        val holeRadius = (size - pad * 2f) * 0.28f
        canvas.drawCircle(cx, cy, holeRadius, holePaint)

        if (centerLabel.isNotBlank()) {
            centerTextPaint.textSize = holeRadius * 0.42f
            val yOffset = (centerTextPaint.descent() + centerTextPaint.ascent()) / 2f
            canvas.drawText(centerLabel, cx, cy - yOffset, centerTextPaint)
        }
    }
}

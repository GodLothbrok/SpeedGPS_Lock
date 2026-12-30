package com.ciater.cebongspeedgpslock

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.view.View
import android.view.animation.DecelerateInterpolator
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

class SpeedGaugeView(context: Context) : View(context) {
    private val maxSpeed = 150f
    private val startAngle = 135f
    private val sweepAngle = 270f
    private val dp = resources.displayMetrics.density

    private var currentSpeed = 0f
    private var animator: ValueAnimator? = null

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 16f * dp
        strokeCap = Paint.Cap.ROUND
    }
    private val activePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 16f * dp
        strokeCap = Paint.Cap.ROUND
    }
    private val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(215, 234, 234, 234)
        textSize = 12f * dp
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private val speedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 62f * dp
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private val unitPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#9A9A9A")
        textSize = 16f * dp
        textAlign = Paint.Align.CENTER
    }

    private val arcRect = RectF()
    private var trackShader: Shader? = null
    private var activeShader: Shader? = null

    fun setSpeed(kmh: Float) {
        val target = kmh.coerceIn(0f, maxSpeed)
        if (kotlin.math.abs(target - currentSpeed) < 0.2f) return
        animator?.cancel()
        animator = ValueAnimator.ofFloat(currentSpeed, target).apply {
            duration = 550L
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                currentSpeed = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        super.onDetachedFromWindow()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val desired = (280 * dp).toInt()
        val w = resolveSize(desired, widthMeasureSpec)
        val size = min(w, desired)
        setMeasuredDimension(size, size)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val cx = w / 2f
        val cy = h / 2f
        val stroke = 16f * dp
        val radius = min(w, h) / 2f - stroke / 2f - 4f * dp
        arcRect.set(cx - radius, cy - radius, cx + radius, cy + radius)

        // Colors: green at 0, yellow at 70, red at 120..150
        val colorsTrack = intArrayOf(
            Color.argb(72, 0, 200, 83),
            Color.argb(72, 255, 214, 0),
            Color.argb(72, 255, 23, 68),
            Color.argb(72, 255, 23, 68)
        )
        val colorsActive = intArrayOf(
            Color.rgb(0, 200, 83),
            Color.rgb(255, 214, 0),
            Color.rgb(255, 23, 68),
            Color.rgb(255, 23, 68)
        )
        // Map sweep gradient positions onto full 360deg starting at startAngle
        val p0 = 0f
        val p1 = (sweepAngle / 360f) * (70f / maxSpeed)
        val p2 = (sweepAngle / 360f) * (120f / maxSpeed)
        val p3 = sweepAngle / 360f
        val positions = floatArrayOf(p0, p1, p2, p3)

        val matrix = Matrix().apply { postRotate(startAngle, cx, cy) }
        trackShader = SweepGradient(cx, cy, colorsTrack, positions).also { it.setLocalMatrix(matrix) }
        activeShader = SweepGradient(cx, cy, colorsActive, positions).also { it.setLocalMatrix(matrix) }
        trackPaint.shader = trackShader
        activePaint.shader = activeShader
    }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f

        // Faint background arc
        canvas.drawArc(arcRect, startAngle, sweepAngle, false, trackPaint)

        // Active progress arc
        val frac = (currentSpeed / maxSpeed).coerceIn(0f, 1f)
        val activeSweep = sweepAngle * frac
        if (activeSweep > 0.5f) {
            canvas.drawArc(arcRect, startAngle, activeSweep, false, activePaint)
        }

        // Ticks and labels
        val tickOuter = arcRect.width() / 2f - 16f * dp / 2f - 6f * dp
        for (v in 0..maxSpeed.toInt() step 10) {
            val rad = Math.toRadians((startAngle + sweepAngle * (v / maxSpeed)).toDouble())
            val cosA = cos(rad).toFloat()
            val sinA = sin(rad).toFloat()
            val major = v % 30 == 0
            val len = if (major) 11f * dp else 5f * dp
            tickPaint.strokeWidth = if (major) 2.5f * dp else 1.5f * dp
            tickPaint.color = if (major) Color.argb(230, 234, 234, 234) else Color.argb(120, 234, 234, 234)

            canvas.drawLine(
                cx + cosA * tickOuter,
                cy + sinA * tickOuter,
                cx + cosA * (tickOuter - len),
                cy + sinA * (tickOuter - len),
                tickPaint
            )

            if (major) {
                val rLabel = tickOuter - 24f * dp
                val lx = cx + cosA * rLabel
                val ly = cy + sinA * rLabel + 4f * dp
                canvas.drawText("$v", lx, ly, labelPaint)
            }
        }

        // Big digital speed readout centered
        val shown = Math.round(currentSpeed)
        speedPaint.color = when {
            shown >= 120 -> Color.parseColor("#FF5252")
            shown >= 70 -> Color.parseColor("#FAE199")
            shown > 0 -> Color.parseColor("#A0DAA9")
            else -> Color.parseColor("#EAEAEA")
        }
        canvas.drawText("$shown", cx, cy + 16f * dp, speedPaint)
        canvas.drawText("km/jam", cx, cy + 40f * dp, unitPaint)
    }
}

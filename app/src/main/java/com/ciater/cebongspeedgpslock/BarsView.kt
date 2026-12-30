package com.ciater.cebongspeedgpslock

import android.content.Context
import android.graphics.*
import android.view.View

class BarsView(c: Context) : View(c) {
    private var sats = listOf<Sat>()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dp = resources.displayMetrics.density

    // GNSS lain, GPS, SBAS, GLONASS, QZSS, BeiDou, Galileo, NavIC (Pastel Pantone AMOLED palette)
    private val colors = longArrayOf(
        0xFFCCCCCC, 0xFF92A8D1, 0xFFD2C4D6, 0xFFF7CAC9,
        0xFFFAE199, 0xFFF5B895, 0xFFA0DAA9, 0xFF9ED9D5
    )
    private val names = arrayOf("?", "GPS", "SBAS", "GLO", "QZSS", "BDS", "GAL", "IRN")

    fun show(list: List<Sat>) {
        val sorted = list.sortedWith(compareByDescending<Sat> { it.used }.thenByDescending { it.cn0 })
        val sizeChanged = sorted.size != sats.size
        sats = sorted
        if (sizeChanged) requestLayout()
        invalidate()
    }

    override fun onMeasure(w: Int, h: Int) {
        val heightPx = (sats.size * 24 * dp).toInt().coerceAtLeast(0)
        setMeasuredDimension(MeasureSpec.getSize(w), heightPx)
    }

    override fun onDraw(canvas: Canvas) {
        val left = 76 * dp
        val full = (width - left - 42 * dp).coerceAtLeast(10f)
        paint.textSize = 12 * dp
        sats.forEachIndexed { i, s ->
            val system = if (s.system in names.indices) s.system else 0
            val y = i * 24 * dp
            val end = left + full * (s.cn0 / 50f).coerceIn(0f, 1f)
            paint.color = colors[system].toInt()
            paint.style = Paint.Style.FILL
            canvas.drawText("${names[system]} ${s.id}", 0f, y + 16 * dp, paint)
            canvas.drawText("%.0f".format(s.cn0), width - 28 * dp, y + 16 * dp, paint)
            paint.style = if (s.used) Paint.Style.FILL else Paint.Style.STROKE
            paint.strokeWidth = 1.2f * dp
            canvas.drawRoundRect(left, y + 5 * dp, end, y + 19 * dp, 5 * dp, 5 * dp, paint)
        }
    }
}

package com.seti.netmeter

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.view.View
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

class GaugeView(context: Context) : View(context) {
    var max = 100f
        set(v) { field = v; invalidate() }
    private var value = 0f
    private var anim: ValueAnimator? = null
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val cyan = Color.parseColor("#00E5FF")
    private val green = Color.parseColor("#39FF88")

    init { setLayerType(LAYER_TYPE_SOFTWARE, null) }

    fun setSpeed(v: Float) {
        anim?.cancel()
        anim = ValueAnimator.ofFloat(value, v).apply {
            duration = 700
            addUpdateListener { value = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    override fun onMeasure(w: Int, h: Int) {
        val width = MeasureSpec.getSize(w)
        setMeasuredDimension(width, (width * 0.85f).toInt())
    }

    private fun line(c: Canvas, angle: Double, from: Float, to: Float) {
        val a = Math.toRadians(angle)
        val x = cos(a).toFloat()
        val y = sin(a).toFloat()
        val cx = width / 2f
        val cy = width * 0.47f
        c.drawLine(cx + x * from, cy + y * from, cx + x * to, cy + y * to, p)
    }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = width * 0.47f
        val r = width * 0.39f
        val box = RectF(cx - r, cy - r, cx + r, cy + r)

        p.style = Paint.Style.STROKE
        p.strokeCap = Paint.Cap.ROUND
        p.strokeWidth = r * 0.1f
        p.color = Color.parseColor("#17303A")
        canvas.drawArc(box, 150f, 240f, false, p)
        val shader = SweepGradient(cx, cy, intArrayOf(cyan, green, green, cyan),
            floatArrayOf(0f, 0.67f, 0.85f, 1f))
        shader.setLocalMatrix(Matrix().apply { setRotate(145f, cx, cy) })
        p.shader = shader
        p.setShadowLayer(r * 0.12f, 0f, 0f, cyan)
        canvas.drawArc(box, 150f, 240f, false, p)
        p.shader = null
        p.clearShadowLayer()

        p.color = Color.parseColor("#6FA8C0")
        p.strokeWidth = r * 0.012f
        for (i in 0..40) line(canvas, 150.0 + i * 6, r * if (i % 10 == 0) 0.83f else 0.87f, r * 0.91f)

        p.style = Paint.Style.FILL
        p.textAlign = Paint.Align.CENTER
        p.textSize = r * 0.11f
        p.color = Color.WHITE
        for (i in 0..4) {
            val a = Math.toRadians(150.0 + i * 60)
            canvas.drawText(String.format(Locale.US, "%.0f", max * i / 4),
                cx + (cos(a) * r * 0.72).toFloat(), cy + (sin(a) * r * 0.72).toFloat(), p)
        }

        p.strokeWidth = r * 0.035f
        p.setShadowLayer(r * 0.08f, 0f, 0f, green)
        line(canvas, 150.0 + 240.0 * (value / max).coerceIn(0f, 1f), 0f, r * 0.66f)
        canvas.drawCircle(cx, cy, r * 0.07f, p)
        p.textSize = r * 0.32f
        p.isFakeBoldText = true
        canvas.drawText(String.format(Locale.US, "%.2f", value), cx, cy + r * 0.48f, p)
        p.isFakeBoldText = false
        p.clearShadowLayer()
        p.color = cyan
        p.textSize = r * 0.12f
        canvas.drawText("مگابایت بر ثانیه", cx, cy + r * 0.68f, p)
    }
}

class ChartView(context: Context) : View(context) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(canvas: Canvas) {
        val prefs = Store.prefs(context)
        val data = FloatArray(24) { prefs.getFloat("h$it", 0f) }
        val top = data.maxOf { it }.coerceAtLeast(0.1f)
        val w = width / 24f
        val base = height - w * 1.6f
        for (i in 0..23) {
            p.color = Color.parseColor(if (i % 2 == 0) "#00E5FF" else "#39FF88")
            val h = (data[i] / top * base).coerceAtLeast(3f)
            canvas.drawRoundRect(i * w + 3, base - h, (i + 1) * w - 3, base, 8f, 8f, p)
            if (i % 6 == 0) {
                p.color = Color.GRAY
                p.textSize = w
                canvas.drawText("$i", i * w, height - 4f, p)
            }
        }
    }
}

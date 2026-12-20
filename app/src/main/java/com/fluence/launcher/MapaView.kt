package com.fluence.launcher

import android.content.Context
import android.graphics.*
import android.util.AttributeSet
import android.view.View

/** Fundo decorativo do card do Waze (fica atrás da janela do Waze). */
class MapaView(ctx: Context, attrs: AttributeSet?) : View(ctx, attrs) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        val raio = 18f * resources.displayMetrics.density
        c.save()
        c.clipPath(Path().apply { addRoundRect(RectF(0f, 0f, w, h), raio, raio, Path.Direction.CW) })
        p.color = Color.parseColor("#131C2A")
        val quadras = arrayOf(
            floatArrayOf(.03f, .10f, .23f, .30f), floatArrayOf(.30f, .08f, .52f, .26f), floatArrayOf(.57f, .10f, .76f, .38f),
            floatArrayOf(.80f, .05f, .98f, .26f), floatArrayOf(.04f, .45f, .20f, .74f), floatArrayOf(.58f, .52f, .73f, .70f),
            floatArrayOf(.81f, .40f, .97f, .72f), floatArrayOf(.05f, .84f, .26f, 1f), floatArrayOf(.76f, .80f, .99f, 1f))
        for (q in quadras) c.drawRoundRect(q[0] * w, q[1] * h, q[2] * w, q[3] * h, 14f, 14f, p)
        p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND
        p.color = Color.parseColor("#1C2838"); p.strokeWidth = 10f
        c.drawLine(0f, h * .36f, w, h * .31f, p); c.drawLine(0f, h * .78f, w, h * .74f, p)
        c.drawLine(w * .25f, 0f, w * .24f, h, p); c.drawLine(w * .77f, 0f, w * .78f, h, p)
        p.color = Color.parseColor("#243247"); p.strokeWidth = 20f
        val avenida = Path().apply { moveTo(0f, h * .6f); cubicTo(w * .27f, h * .53f, w * .57f, h * .72f, w, h * .47f) }
        c.drawPath(avenida, p)
        p.style = Paint.Style.FILL
        c.restore()
    }
}

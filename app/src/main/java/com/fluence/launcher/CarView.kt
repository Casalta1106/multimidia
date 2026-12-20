package com.fluence.launcher

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.util.AttributeSet
import android.view.View

/** Desenha a foto do Fluence com o brilho do farol e as portas abertas destacadas. */
class CarView(ctx: Context, attrs: AttributeSet?) : View(ctx, attrs) {
    private val carro: Bitmap = BitmapFactory.decodeResource(resources, R.drawable.fluence)
    private val pinta = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val destino = RectF()
    private var nivelFarol = 0f
    private var animador: ValueAnimator? = null
    var portas: Int = 0
        set(v) { field = v; invalidate() }

    // Posições na foto (frações da largura/altura), carro virado para a esquerda.
    private val farol = PointF(0.045f, 0.43f)
    private val lanterna = PointF(0.955f, 0.36f)
    private val areaPortaDianteira = RectF(0.27f, 0.06f, 0.53f, 0.78f)
    private val areaPortaTraseira = RectF(0.53f, 0.06f, 0.79f, 0.78f)
    private val areaPortaMalas = RectF(0.84f, 0.24f, 0.995f, 0.46f)
    private val areaCapo = RectF(0.02f, 0.30f, 0.25f, 0.45f)

    fun definirFarol(aceso: Boolean, animar: Boolean = true) {
        val alvo = if (aceso) 1f else 0f
        animador?.cancel()
        if (!animar) { nivelFarol = alvo; invalidate(); return }
        animador = ValueAnimator.ofFloat(nivelFarol, alvo).apply {
            duration = 700
            addUpdateListener { nivelFarol = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        if (w <= 0 || h <= 0) return
        val prop = carro.width.toFloat() / carro.height
        var dw = w; var dh = w / prop
        if (dh > h * 0.92f) { dh = h * 0.92f; dw = dh * prop }
        val esq = w - dw
        val topo = h - dh - h * 0.02f
        destino.set(esq, topo, esq + dw, topo + dh)

        // sombra/brilho no chão
        pinta.shader = RadialGradient(destino.centerX(), destino.bottom - dh * 0.05f, dw * 0.55f,
            Color.argb(70, 160, 190, 230), Color.TRANSPARENT, Shader.TileMode.CLAMP)
        c.save(); c.scale(1f, 0.12f, destino.centerX(), destino.bottom - dh * 0.05f)
        c.drawCircle(destino.centerX(), destino.bottom - dh * 0.05f, dw * 0.55f, pinta)
        c.restore(); pinta.shader = null

        // facho do farol (atrás do carro)
        if (nivelFarol > 0.01f) {
            val fx = destino.left + farol.x * dw; val fy = destino.top + farol.y * dh
            val caminho = Path().apply {
                moveTo(fx, fy - dh * 0.05f); lineTo(0f, fy - dh * 0.28f)
                lineTo(0f, fy + dh * 0.42f); lineTo(fx, fy + dh * 0.07f); close()
            }
            pinta.shader = LinearGradient(fx, fy, 0f, fy,
                Color.argb((190 * nivelFarol).toInt(), 255, 243, 209), Color.TRANSPARENT, Shader.TileMode.CLAMP)
            c.drawPath(caminho, pinta); pinta.shader = null
        }

        c.drawBitmap(carro, null, destino, pinta)

        // portas abertas
        val p = portas
        fun marca(area: RectF) {
            val r = RectF(destino.left + area.left * dw, destino.top + area.top * dh,
                destino.left + area.right * dw, destino.top + area.bottom * dh)
            pinta.style = Paint.Style.FILL; pinta.color = Color.argb(100, 229, 72, 77)
            c.drawRoundRect(r, 14f, 14f, pinta)
            pinta.style = Paint.Style.STROKE; pinta.strokeWidth = 4f; pinta.color = Color.rgb(229, 72, 77)
            c.drawRoundRect(r, 14f, 14f, pinta)
            pinta.style = Paint.Style.FILL
        }
        if ((p and CanState.PORTA_MOTORISTA) != 0) marca(areaPortaDianteira)
        if ((p and CanState.PORTA_TRAS_ESQ) != 0) marca(areaPortaTraseira)
        if ((p and CanState.PORTA_MALAS) != 0) marca(areaPortaMalas)
        if ((p and CanState.CAPO) != 0) marca(areaCapo)

        // brilho dos faróis e lanternas
        if (nivelFarol > 0.01f) {
            fun brilho(pt: PointF, raio: Float, cor: Int) {
                val x = destino.left + pt.x * dw; val y = destino.top + pt.y * dh
                pinta.shader = RadialGradient(x, y, raio, cor, Color.TRANSPARENT, Shader.TileMode.CLAMP)
                c.drawCircle(x, y, raio, pinta); pinta.shader = null
            }
            val a = (255 * nivelFarol).toInt()
            brilho(farol, dh * 0.22f, Color.argb(a, 255, 250, 235))
            brilho(lanterna, dh * 0.18f, Color.argb((230 * nivelFarol).toInt(), 255, 60, 70))
        }
    }
}

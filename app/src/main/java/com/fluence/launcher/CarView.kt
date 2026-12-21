package com.fluence.launcher

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.util.AttributeSet
import android.view.View

/**
 * Desenha a foto do Fluence com o brilho do farol e anima portas, porta-malas e capô abrindo.
 * A foto mostra o lado esquerdo (motorista): porta dianteira e traseira esquerdas abrem girando
 * na dobradiça; o porta-malas e o capô levantam. As portas do lado direito aparecem tracejadas.
 */
class CarView(ctx: Context, attrs: AttributeSet?) : View(ctx, attrs) {
    private val carro: Bitmap = BitmapFactory.decodeResource(resources, R.drawable.fluence)
    private val pinta = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val destino = RectF()
    private var nivelFarol = 0f
    private var animador: ValueAnimator? = null
    var portas: Int = 0
        set(v) { if (v != field) { field = v; animarPartes() } }

    // 0 = fechada, 1 = aberta (animado)
    private val abertura = FloatArray(4)
    private val animPartes = arrayOfNulls<ValueAnimator>(4)
    private val bitsPartes = intArrayOf(CanState.PORTA_MOTORISTA, CanState.PORTA_TRAS_ESQ, CanState.PORTA_MALAS, CanState.CAPO)
    private val camera = Camera().apply { setLocation(0f, 0f, -20f) }
    private val matriz = Matrix()
    private val origem = Rect()
    private val alvo = RectF()
    private val vermelho = PorterDuffColorFilter(Color.argb(110, 229, 72, 77), PorterDuff.Mode.SRC_ATOP)
    private val tracejado = DashPathEffect(floatArrayOf(14f, 10f), 0f)

    private fun animarPartes() {
        for (i in 0 until 4) {
            val destinoAnim = if ((portas and bitsPartes[i]) != 0) 1f else 0f
            if (abertura[i] == destinoAnim && animPartes[i]?.isRunning != true) continue
            animPartes[i]?.cancel()
            animPartes[i] = ValueAnimator.ofFloat(abertura[i], destinoAnim).apply {
                duration = 650
                interpolator = android.view.animation.DecelerateInterpolator(1.6f)
                addUpdateListener { abertura[i] = it.animatedValue as Float; invalidate() }
                start()
            }
        }
        invalidate()
    }

    // Posições na foto (frações da largura/altura), carro virado para a esquerda.
    private val farol = PointF(0.045f, 0.43f)
    private val lanterna = PointF(0.955f, 0.36f)
    private val areaPortaDianteira = RectF(0.27f, 0.06f, 0.53f, 0.78f)
    private val areaPortaTraseira = RectF(0.53f, 0.06f, 0.79f, 0.78f)
    private val areaPortaMalas = RectF(0.82f, 0.22f, 0.995f, 0.42f)
    private val areaCapo = RectF(0.03f, 0.28f, 0.26f, 0.40f)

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
        // a cor/transparência da tinta também vale para a foto: sempre começa opaca
        pinta.color = Color.WHITE; pinta.style = Paint.Style.FILL; pinta.colorFilter = null; pinta.shader = null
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

        pinta.color = Color.WHITE
        c.drawBitmap(carro, null, destino, pinta)

        val p = portas
        // portas, porta-malas e capô
        val areas = arrayOf(areaPortaDianteira, areaPortaTraseira, areaPortaMalas, areaCapo)
        for (i in 0 until 4) {
            val t = abertura[i]
            if (t <= 0.01f) continue
            val ar = areas[i]
            alvo.set(destino.left + ar.left * dw, destino.top + ar.top * dh, destino.left + ar.right * dw, destino.top + ar.bottom * dh)
            origem.set((ar.left * carro.width).toInt(), (ar.top * carro.height).toInt(), (ar.right * carro.width).toInt(), (ar.bottom * carro.height).toInt())
            // vão escuro onde a peça estava
            pinta.color = Color.argb((235 * t).toInt(), 14, 18, 26)
            c.drawRoundRect(alvo, 12f, 12f, pinta)
            c.save()
            when (i) {
                0, 1 -> {   // porta: gira na dobradiça (borda da frente), vindo na direção de quem olha
                    camera.save(); camera.rotateY(-58f * t); camera.getMatrix(matriz); camera.restore()
                    matriz.preTranslate(-alvo.left, -alvo.centerY()); matriz.postTranslate(alvo.left, alvo.centerY())
                    c.concat(matriz)
                }
                2 -> c.rotate(-32f * t, alvo.left, alvo.top)    // porta-malas levanta
                3 -> c.rotate(26f * t, alvo.right, alvo.top)    // capô levanta
            }
            pinta.color = Color.WHITE
            pinta.colorFilter = vermelho
            c.drawBitmap(carro, origem, alvo, pinta)
            pinta.colorFilter = null
            pinta.style = Paint.Style.STROKE; pinta.strokeWidth = 3f; pinta.color = Color.argb((255 * t).toInt(), 229, 72, 77)
            c.drawRoundRect(alvo, 12f, 12f, pinta)
            pinta.style = Paint.Style.FILL
            c.restore()
        }

        // portas do lado direito (não aparecem na foto): contorno tracejado no lugar correspondente
        fun tracejar(area: RectF) {
            val r = RectF(destino.left + area.left * dw, destino.top + area.top * dh,
                destino.left + area.right * dw, destino.top + area.bottom * dh)
            pinta.style = Paint.Style.STROKE; pinta.strokeWidth = 3f; pinta.color = Color.rgb(229, 72, 77)
            pinta.pathEffect = tracejado
            c.drawRoundRect(r, 12f, 12f, pinta)
            pinta.pathEffect = null; pinta.style = Paint.Style.FILL
        }
        if ((p and CanState.PORTA_PASSAGEIRO) != 0) tracejar(areaPortaDianteira)
        if ((p and CanState.PORTA_TRAS_DIR) != 0) tracejar(areaPortaTraseira)

        pinta.color = Color.WHITE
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

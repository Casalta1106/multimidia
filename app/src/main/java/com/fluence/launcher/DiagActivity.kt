package com.fluence.launcher

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.ScrollView
import android.widget.TextView

/** Tela de diagnóstico: mostra os sinais do CANbus ao vivo (segure "MEU FLUENCE" na tela inicial). */
class DiagActivity : Activity() {
    private val h = Handler(Looper.getMainLooper())
    private lateinit var txt: TextView
    @Volatile private var adb = "testando..."
    private val tique = object : Runnable { override fun run() { mostrar(); h.postDelayed(this, 500) } }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        txt = TextView(this).apply {
            setTextColor(Color.parseColor("#EEF2F8")); textSize = 14f; typeface = Typeface.MONOSPACE
            setPadding(32, 24, 32, 24)
        }
        setContentView(ScrollView(this).apply { setBackgroundColor(Color.parseColor("#0C1018")); addView(txt) })
        CanState.iniciar()
        Thread { adb = if (AdbLocal.shell("echo ok")) "funcionando" else "NÃO responde (botões de música e fechar apps usam o modo simples)" }.start()
    }

    override fun onResume() { super.onResume(); h.post(tique) }
    override fun onPause() { super.onPause(); h.removeCallbacks(tique) }

    private fun mostrar() {
        val p = CanState.portas
        val sb = StringBuilder()
        sb.append("Diagnóstico do CANbus\n\n")
        sb.append(if (CanState.recebendo) "Recebendo dados do Hiworld: SIM\n" else "Recebendo dados do Hiworld: NÃO (falta a permissão READ_LOGS?)\n")
        sb.append("ADB interno da central: $adb\n")
        sb.append("Farol: ${CanState.farol}\n")
        sb.append("Byte das portas: ${Integer.toBinaryString(p or 0x100).substring(1)}  (bit 7 à esquerda)\n")
        sb.append("Interpretação: ${CanState.portasAbertasTexto() ?: "tudo fechado"}\n\n")
        sb.append("Abra uma porta de cada vez e anote qual bit vira 1.\n\n")
        sb.append("Último quadro 0x11: ${CanState.ultimo11}\n")
        sb.append("Último quadro 0x12: ${CanState.ultimo12}\n\nHistórico:\n")
        synchronized(CanState.historico) { CanState.historico.forEach { sb.append(it).append('\n') } }
        txt.text = sb.toString()
    }
}

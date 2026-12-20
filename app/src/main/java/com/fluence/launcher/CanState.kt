package com.fluence.launcher

import android.os.Handler
import android.os.Looper
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Lê os quadros do módulo CANbus (Hiworld) que a central registra no log do sistema.
 * Precisa da permissão READ_LOGS (o script de instalação libera pelo ADB).
 *
 * Mapeamento encontrado no teste (central QF8581 + Hiworld LNF1, Fluence):
 *  - quadro 0x11, byte 0, bit 1  -> farol aceso
 *  - quadro 0x12, byte 2         -> portas (bit 7 = motorista, confirmado; os outros bits seguem o padrão Hiworld e precisam ser conferidos)
 */
object CanState {
    const val PORTA_MOTORISTA = 0x80
    const val PORTA_PASSAGEIRO = 0x40
    const val PORTA_TRAS_ESQ = 0x20
    const val PORTA_TRAS_DIR = 0x10
    const val PORTA_MALAS = 0x08
    const val CAPO = 0x04

    @Volatile var farol: Boolean? = null
    @Volatile var portas: Int = 0
    @Volatile var recebendo = false
    @Volatile var ultimo11 = "-"
    @Volatile var ultimo12 = "-"
    val historico = java.util.ArrayDeque<String>()

    private val ouvintes = CopyOnWriteArrayList<() -> Unit>()
    private val main = Handler(Looper.getMainLooper())
    private var leitor: Thread? = null
    private val hora = SimpleDateFormat("HH:mm:ss", Locale.US)
    private val regex = Regex("""MCU2APP\s*:\s*\[([0-9a-fA-F ]+)]""")

    fun ouvir(f: () -> Unit) { ouvintes.add(f) }
    fun parar(f: () -> Unit) { ouvintes.remove(f) }

    @Synchronized
    fun iniciar() {
        if (leitor != null) return
        leitor = Thread({
            while (true) {
                try {
                    val p = Runtime.getRuntime().exec(arrayOf("logcat", "-v", "brief", "mcu_services:E", "*:S"))
                    p.inputStream.bufferedReader().useLines { linhas -> linhas.forEach { processar(it) } }
                } catch (e: Exception) { }
                try { Thread.sleep(5000) } catch (e: InterruptedException) { break }
            }
        }, "leitor-can").apply { isDaemon = true; start() }
    }

    private fun processar(linha: String) {
        val m = regex.find(linha) ?: return
        val b = m.groupValues[1].trim().split(Regex("\\s+"))
        var i = -1
        for (k in 0 until b.size - 1) if (b[k].equals("5a", true) && b[k + 1].equals("a5", true)) { i = k; break }
        if (i < 0 || i + 3 >= b.size) return
        val len = b[i + 2].toIntOrNull(16) ?: return
        val tipo = b[i + 3].lowercase()
        val fim = minOf(b.size, i + 3 + len)
        val dados = b.subList(i + 4, maxOf(i + 4, fim)).mapNotNull { it.toIntOrNull(16) }
        recebendo = true
        var mudou = false
        when (tipo) {
            "11" -> if (dados.isNotEmpty()) {
                val f = (dados[0] and 0x02) != 0
                val txt = dados.joinToString(" ") { "%02x".format(it) }
                if (txt != ultimo11) { ultimo11 = txt; registrar("0x11 $txt"); }
                if (farol != f) { farol = f; mudou = true }
            }
            "12" -> if (dados.size > 2) {
                val txt = dados.joinToString(" ") { "%02x".format(it) }
                if (txt != ultimo12) { ultimo12 = txt; registrar("0x12 $txt  (portas=${bits(dados[2])})") }
                if (portas != dados[2]) { portas = dados[2]; mudou = true }
            }
        }
        if (mudou) main.post { ouvintes.forEach { it() } }
    }

    private fun bits(v: Int) = Integer.toBinaryString(v or 0x100).substring(1)

    private fun registrar(t: String) {
        synchronized(historico) {
            historico.addFirst("${hora.format(Date())}  $t")
            while (historico.size > 40) historico.removeLast()
        }
    }

    fun portasAbertasTexto(): String? {
        val p = portas
        val nomes = mutableListOf<String>()
        if ((p and PORTA_MOTORISTA) != 0) nomes += "motorista"
        if ((p and PORTA_PASSAGEIRO) != 0) nomes += "passageiro"
        if ((p and PORTA_TRAS_ESQ) != 0) nomes += "traseira esq."
        if ((p and PORTA_TRAS_DIR) != 0) nomes += "traseira dir."
        if ((p and PORTA_MALAS) != 0) nomes += "porta-malas"
        if ((p and CAPO) != 0) nomes += "capô"
        if (nomes.isEmpty()) return null
        return if (nomes.size == 1) {
            when (nomes[0]) {
                "porta-malas" -> "Porta-malas aberto"
                "capô" -> "Capô aberto"
                else -> "Porta ${nomes[0]} aberta".replace("Porta motorista", "Porta do motorista").replace("Porta passageiro", "Porta do passageiro")
            }
        } else "Abertos: " + nomes.joinToString(", ")
    }
}

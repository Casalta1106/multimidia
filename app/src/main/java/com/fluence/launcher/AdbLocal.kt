package com.fluence.launcher

import java.io.DataInputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Roda um comando do sistema pelo ADB da própria central (porta 9876, que nesta central
 * fica aberta sem senha). Serve para fechar de verdade o Waze e o Spotify (am force-stop),
 * coisa que um app comum não consegue. Se o ADB estiver fechado ou pedir senha, devolve false.
 * Não chamar na linha principal.
 */
object AdbLocal {
    private const val CNXN = 0x4e584e43
    private const val OPEN = 0x4e45504f
    private const val OKAY = 0x59414b4f
    private const val CLSE = 0x45534c43
    private const val WRTE = 0x45545257

    var porta = 9876

    private class Msg(val cmd: Int, val a0: Int, val a1: Int, val dados: ByteArray)

    fun shell(comando: String): Boolean = executar(comando, null)

    /** Igual ao shell, mas devolve o texto que o comando escreveu (null se o ADB não respondeu). */
    fun texto(comando: String): String? {
        val saida = java.io.ByteArrayOutputStream()
        return if (executar(comando, saida)) saida.toString("UTF-8") else null
    }

    private fun executar(comando: String, resposta: java.io.ByteArrayOutputStream?): Boolean {
        try {
            Socket().use { s ->
                s.connect(InetSocketAddress("127.0.0.1", porta), 2000)
                s.soTimeout = 6000
                val saida = s.getOutputStream()
                val entrada = DataInputStream(s.getInputStream())
                enviar(saida, CNXN, 0x01000000, 4096, "host::\u0000".toByteArray())
                val ola = ler(entrada)
                if (ola.cmd != CNXN) return false
                enviar(saida, OPEN, 1, 0, "shell:$comando\u0000".toByteArray())
                var aberto = false
                while (true) {
                    val m = ler(entrada)
                    when (m.cmd) {
                        OKAY -> aberto = true
                        WRTE -> { resposta?.write(m.dados); enviar(saida, OKAY, 1, m.a0, ByteArray(0)) }
                        CLSE -> {
                            try { enviar(saida, CLSE, 1, m.a0, ByteArray(0)) } catch (e: Exception) { }
                            return aberto
                        }
                    }
                }
            }
        } catch (e: Exception) {
            return false
        }
        @Suppress("UNREACHABLE_CODE")
        return false
    }

    private fun enviar(o: OutputStream, cmd: Int, a0: Int, a1: Int, dados: ByteArray) {
        var soma = 0
        for (b in dados) soma += (b.toInt() and 0xff)
        val buf = ByteBuffer.allocate(24 + dados.size).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(cmd); buf.putInt(a0); buf.putInt(a1); buf.putInt(dados.size); buf.putInt(soma); buf.putInt(cmd xor -1)
        buf.put(dados)
        o.write(buf.array()); o.flush()
    }

    private fun ler(i: DataInputStream): Msg {
        val h = ByteArray(24)
        i.readFully(h)
        val b = ByteBuffer.wrap(h).order(ByteOrder.LITTLE_ENDIAN)
        val cmd = b.getInt(); val a0 = b.getInt(); val a1 = b.getInt(); val tam = b.getInt()
        val corpo = if (tam in 1..(1 shl 20)) ByteArray(tam) else ByteArray(0)
        i.readFully(corpo)
        return Msg(cmd, a0, a1, corpo)
    }
}

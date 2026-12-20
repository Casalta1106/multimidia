package com.fluence.launcher

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.browse.MediaBrowser
import android.media.session.MediaController
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log

/**
 * Conversa com o Spotify pelo mesmo canal que o Android Auto usa (MediaBrowserService):
 * lista as tocadas recentemente e manda tocar sem abrir a tela do Spotify.
 * O Spotify pode recusar a conexão; nesse caso os botões ficam como atalhos manuais.
 */
class SpotifyBrowser(private val ctx: Context, private val aoAtualizar: (List<MediaBrowser.MediaItem>) -> Unit) {

    companion object {
        const val PKG = "com.spotify.music"
        private const val TAG = "FluenceSpotify"
    }

    private val main = Handler(Looper.getMainLooper())
    private var browser: MediaBrowser? = null
    private var conectando = false
    private var ultimaCarga = 0L
    private val pendentes = mutableListOf<(MediaController) -> Unit>()

    var falhou = false
        private set

    val conectado: Boolean get() = browser?.isConnected == true

    fun controle(): MediaController? {
        val b = browser ?: return null
        if (!b.isConnected) return null
        return try { MediaController(ctx, b.sessionToken) } catch (e: Exception) { null }
    }

    private fun componente(): ComponentName? {
        val i = Intent("android.media.browse.MediaBrowserService").setPackage(PKG)
        val r = ctx.packageManager.queryIntentServices(i, 0).firstOrNull() ?: return null
        return ComponentName(r.serviceInfo.packageName, r.serviceInfo.name)
    }

    fun conectar() {
        if (conectado || conectando) return
        val comp = componente()
        if (comp == null) { falhou = true; aoAtualizar(emptyList()); return }
        val dicas = Bundle().apply { putBoolean("android.media.browse.CONTENT_STYLE_SUPPORTED", true) }
        conectando = true
        try {
            browser = MediaBrowser(ctx, comp, conexao, dicas)
            browser?.connect()
        } catch (e: Exception) {
            conectando = false; falhou = true; browser = null
            aoAtualizar(emptyList())
        }
    }

    fun desconectar() {
        try { browser?.disconnect() } catch (e: Exception) { }
        browser = null; conectando = false
    }

    /** Recarrega a lista (no máximo uma vez por minuto). */
    fun recarregar() {
        if (!conectado) { conectar(); return }
        if (SystemClock.elapsedRealtime() - ultimaCarga > 60_000) carregar()
    }

    /** Roda a ação assim que houver conexão com o Spotify. */
    fun quandoConectado(acao: (MediaController) -> Unit) {
        val c = controle()
        if (c != null) { acao(c); return }
        pendentes.add(acao)
        conectar()
    }

    fun tocar(item: MediaBrowser.MediaItem) {
        val id = item.mediaId ?: return
        quandoConectado { it.transportControls.playFromMediaId(id, null) }
    }

    private val conexao = object : MediaBrowser.ConnectionCallback() {
        override fun onConnected() {
            conectando = false; falhou = false
            val c = controle()
            val lista = pendentes.toList(); pendentes.clear()
            if (c != null) lista.forEach { try { it(c) } catch (e: Exception) { } }
            carregar()
        }
        override fun onConnectionFailed() {
            Log.w(TAG, "O Spotify recusou a conexão")
            conectando = false; falhou = true; browser = null; pendentes.clear()
            aoAtualizar(emptyList())
        }
        override fun onConnectionSuspended() {
            conectando = false; browser = null
        }
    }

    private fun carregar() {
        val b = browser ?: return
        ultimaCarga = SystemClock.elapsedRealtime()
        descer(b, b.root, 0)
    }

    private fun ehRecente(i: MediaBrowser.MediaItem): Boolean {
        val t = (i.description.title?.toString() ?: "").lowercase()
        val id = (i.mediaId ?: "").lowercase()
        return t.contains("recent") || id.contains("recent")
    }

    /** Entra nas pastas até achar itens tocáveis, preferindo "tocadas recentemente". */
    private fun descer(b: MediaBrowser, id: String, nivel: Int) {
        try { b.unsubscribe(id) } catch (e: Exception) { }
        b.subscribe(id, object : MediaBrowser.SubscriptionCallback() {
            override fun onChildrenLoaded(parentId: String, children: MutableList<MediaBrowser.MediaItem>) {
                try { b.unsubscribe(parentId) } catch (e: Exception) { }
                val recente = children.firstOrNull { it.isBrowsable && ehRecente(it) }
                val tocaveis = children.filter { it.isPlayable }
                val proximo = recente ?: if (tocaveis.isEmpty()) children.firstOrNull { it.isBrowsable } else null
                val pid = proximo?.mediaId
                when {
                    pid != null && nivel < 3 -> descer(b, pid, nivel + 1)
                    tocaveis.isNotEmpty() -> aoAtualizar(tocaveis.take(4))
                    else -> aoAtualizar(emptyList())
                }
            }
            override fun onError(parentId: String) { aoAtualizar(emptyList()) }
        })
    }

    /** Capa da playlist, já reduzida. Chama de volta na linha principal. */
    fun carregarIcone(item: MediaBrowser.MediaItem, tamanho: Int, volta: (Bitmap?) -> Unit) {
        val pronto = item.description.iconBitmap
        if (pronto != null) { volta(reduzir(pronto, tamanho)); return }
        val uri = item.description.iconUri
        if (uri == null) { volta(null); return }
        Thread {
            val bmp = try {
                val fluxo = when (uri.scheme) {
                    "content", "android.resource", "file" -> ctx.contentResolver.openInputStream(uri)
                    "http", "https" -> java.net.URL(uri.toString()).openStream()
                    else -> null
                }
                fluxo?.use { BitmapFactory.decodeStream(it) }?.let { reduzir(it, tamanho) }
            } catch (e: Exception) { null }
            main.post { volta(bmp) }
        }.start()
    }

    private fun reduzir(b: Bitmap, t: Int): Bitmap =
        if (b.width == t && b.height == t) b else Bitmap.createScaledBitmap(b, t, t, true)
}

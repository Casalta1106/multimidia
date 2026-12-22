package com.fluence.launcher

import android.Manifest
import android.app.Activity
import android.app.ActivityManager
import android.app.ActivityOptions
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.graphics.Rect
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.media.MediaMetadata
import android.media.browse.MediaBrowser
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.InputType
import android.text.TextUtils
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class MainActivity : Activity() {

    companion object {
        const val SPOTIFY = "com.spotify.music"
        const val WAZE = "com.waze"
        const val YOUTUBE = "com.google.android.youtube"
        const val ZLINK = "com.zjinnova.zlink"
        /** Tempo de tela apagada (carro desligado) a partir do qual religar conta como "ligar o carro". */
        const val DESLIGADO_MIN_MS = 3 * 60_000L
        /** Já abriu Waze e Spotify desde que a central ligou (vale para o processo inteiro). */
        @Volatile var autoFeito = false
        const val VELOCIDADE_LIMITE_KMH = 8.0
    }

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var dados: Dados

    private lateinit var raiz: View
    private lateinit var carro: CarView
    private lateinit var chipFarol: TextView
    private lateinit var chipBateria: TextView
    private lateinit var chipPorta: TextView
    private lateinit var chipLembrete: TextView
    private lateinit var dataTxt: TextView
    private lateinit var titulo: TextView
    private lateinit var artista: TextView
    private lateinit var capa: ImageView
    private lateinit var progresso: ProgressBar
    private lateinit var tempoAtual: TextView
    private lateinit var tempoTotal: TextView
    private lateinit var btPlay: ImageButton
    private lateinit var avisoVideo: TextView
    private lateinit var txtConsumo: TextView
    private lateinit var txtLembrete: TextView

    private var controle: MediaController? = null
    private var sessoes: MediaSessionManager? = null
    private var emMovimento = false
    private var tensao: String? = null
    private lateinit var spotify: SpotifyBrowser
    private lateinit var botoesPlaylist: List<TextView>
    private var playlistsAuto: List<MediaBrowser.MediaItem> = emptyList()
    private var pacoteNaFrente: String? = null
    private var ultimaConsulta = 0L
    private var telaApagadaEm = 0L
    /** O Waze está aberto dentro do quadro do mapa (para trazer de volta quando a tela inicial cobrir). */
    private var wazeNoCard = false

    private val ouvinteCan: () -> Unit = { atualizarCarro() }

    // ---------------------------------------------------------------- ciclo de vida

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        dados = Dados(this)
        spotify = SpotifyBrowser(this) { mostrarPlaylists(it) }
        ligarViews()
        configurarCliques()
        configurarPlaylists()
        CanState.iniciar()
        CanState.ouvir(ouvinteCan)
        iniciarGps()
        registrarBateria()
        aplicarModoNoite(animar = false)
        registrarTela()
        handler.post(vigia)
    }

    override fun onResume() {
        super.onResume()
        atualizarData()
        atualizarCarro()
        atualizarTelemetria()
        conectarMidia()
        spotify.recarregar()
        trazerWazeDeVolta()
        handler.removeCallbacks(tique)
        handler.post(tique)
        if (!autoFeito) {
            autoFeito = true
            // Primeira tela depois que a central ligou: abre Waze e Spotify.
            if (SystemClock.elapsedRealtime() < 15 * 60_000L) abrirAoLigar()
        }
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        // Botão "início" com a tela inicial já aberta: o Waze pode ter ficado atrás.
        trazerWazeDeVolta()
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(tique)
    }

    override fun onDestroy() {
        CanState.parar(ouvinteCan)
        try { unregisterReceiver(receptorBateria) } catch (e: Exception) { }
        try { unregisterReceiver(receptorTela) } catch (e: Exception) { }
        handler.removeCallbacks(vigia)
        spotify.desconectar()
        try { (getSystemService(LOCATION_SERVICE) as LocationManager).removeUpdates(gps) } catch (e: Exception) { }
        try { sessoes?.removeOnActiveSessionsChangedListener(mudancaSessoes) } catch (e: Exception) { }
        controle?.unregisterCallback(callbackMidia)
        conferencia++
        super.onDestroy()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        aplicarModoNoite(animar = true)
    }

    // Como é a tela inicial, o botão voltar não fecha nada.
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() { }

    private var segundos = 0
    private val tique = object : Runnable {
        override fun run() {
            atualizarProgresso()
            lerTensao()
            segundos++
            if (segundos % 60 == 0) atualizarData()
            handler.postDelayed(this, 1000)
        }
    }

    // ---------------------------------------------------------------- views

    private fun ligarViews() {
        raiz = findViewById(R.id.raiz)
        carro = findViewById(R.id.carro)
        chipFarol = findViewById(R.id.chipFarol)
        chipBateria = findViewById(R.id.chipBateria)
        chipPorta = findViewById(R.id.chipPorta)
        chipLembrete = findViewById(R.id.chipLembrete)
        dataTxt = findViewById(R.id.data)
        titulo = findViewById(R.id.titulo)
        artista = findViewById(R.id.artista)
        capa = findViewById(R.id.capa)
        progresso = findViewById(R.id.progresso)
        tempoAtual = findViewById(R.id.tempoAtual)
        tempoTotal = findViewById(R.id.tempoTotal)
        btPlay = findViewById(R.id.btPlay)
        avisoVideo = findViewById(R.id.avisoVideo)
        txtConsumo = findViewById(R.id.txtConsumo)
        txtLembrete = findViewById(R.id.txtLembrete)
    }

    private fun configurarCliques() {
        val cardWaze = findViewById<View>(R.id.cardWaze)
        val cardVideo = findViewById<View>(R.id.cardVideo)

        findViewById<View>(R.id.btApps).setOnClickListener { startActivity(Intent(this, AppsActivity::class.java)) }
        findViewById<View>(R.id.btAjustes).setOnClickListener { abrirPacote("com.android.settings") }
        findViewById<View>(R.id.btMeuFluence).setOnClickListener { startActivity(Intent(this, MeuFluenceActivity::class.java)) }
        chipLembrete.setOnClickListener { startActivity(Intent(this, MeuFluenceActivity::class.java)) }
        findViewById<View>(R.id.cardConsumo).setOnClickListener { startActivity(Intent(this, MeuFluenceActivity::class.java)) }
        findViewById<View>(R.id.cardLembrete).setOnClickListener { startActivity(Intent(this, MeuFluenceActivity::class.java)) }
        findViewById<View>(R.id.btAbastecer).setOnClickListener { dialogoAbastecimento() }
        findViewById<View>(R.id.rotuloCarro).setOnLongClickListener { startActivity(Intent(this, DiagActivity::class.java)); true }
        findViewById<View>(R.id.btTelefone).setOnClickListener { abrirPrimeiro("com.qf.bluetooth", "com.android.dialer") }
        findViewById<View>(R.id.btCamera).setOnClickListener { abrirPrimeiro("com.qf.backcar", "com.qf.avm") }

        // Waze
        findViewById<View>(R.id.btWazeAqui).setOnClickListener { abrirNoCard(lancador(WAZE), cardWaze) }
        findViewById<View>(R.id.btWazeCheio).setOnClickListener { conferencia++; lancador(WAZE)?.let { iniciar(it) } }
        configurarDestino(findViewById(R.id.btCasa), "casa", "Casa", cardWaze)
        configurarDestino(findViewById(R.id.btTrabalho), "trabalho", "Trabalho", cardWaze)
        findViewById<View>(R.id.btPosto).setOnClickListener {
            val i = Intent(Intent.ACTION_VIEW, Uri.parse("https://waze.com/ul?q=" + Uri.encode("posto de combustível"))).setPackage(WAZE)
            abrirNoCard(i, cardWaze)
        }

        // Música
        findViewById<View>(R.id.areaMusica).setOnClickListener { abrirPacote(SPOTIFY) }
        btPlay.setOnClickListener {
            val tocando = controle?.playbackState?.state == PlaybackState.STATE_PLAYING
            teclaMidia(if (tocando) KeyEvent.KEYCODE_MEDIA_PAUSE else KeyEvent.KEYCODE_MEDIA_PLAY)
        }
        findViewById<View>(R.id.btAnterior).setOnClickListener { teclaMidia(KeyEvent.KEYCODE_MEDIA_PREVIOUS) }
        findViewById<View>(R.id.btProxima).setOnClickListener { teclaMidia(KeyEvent.KEYCODE_MEDIA_NEXT) }
        findViewById<View>(R.id.btAleatorio).setOnClickListener { acaoPersonalizada("shuffle") }
        findViewById<View>(R.id.btBuscaMusica).setOnClickListener {
            val i = Intent(Intent.ACTION_VIEW, Uri.parse("spotify:search")).setPackage(SPOTIFY)
            if (!iniciar(i)) abrirPacote(SPOTIFY)
        }
        findViewById<View>(R.id.btEq).setOnClickListener { abrirPacote("com.qf.soundeffect") }

        // Vídeo
        cardVideo.setOnClickListener { abrirNoCard(lancador(YOUTUBE), cardVideo) }
        findViewById<View>(R.id.btCinema).setOnClickListener { lancador(YOUTUBE)?.let { iniciar(it) } }
    }

    // ---------------------------------------------------------------- farol / modo noite / portas

    private fun noiteDoSistema(): Boolean =
        (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

    private fun aplicarModoNoite(animar: Boolean) {
        val farol = CanState.farol ?: noiteDoSistema()
        raiz.setBackgroundResource(if (farol) R.drawable.fundo_noite else R.drawable.fundo_dia)
        chipFarol.text = if (farol) "Faróis: ligados" else "Faróis: desligados"
        chipFarol.setTextColor(if (farol) 0xFFFFE7A8.toInt() else 0xFFEEF2F8.toInt())
        carro.definirFarol(farol, animar)
    }

    private fun atualizarCarro() {
        aplicarModoNoite(animar = true)
        carro.portas = CanState.portas
        val txt = CanState.portasAbertasTexto()
        chipPorta.visibility = if (txt != null) View.VISIBLE else View.GONE
        chipPorta.text = txt ?: ""
    }

    // ---------------------------------------------------------------- bateria

    private val receptorBateria = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) { lerTensao() }
    }

    private fun registrarBateria() {
        try { registerReceiver(receptorBateria, IntentFilter("com.qf.action.update_battery_power")) } catch (e: Exception) { }
    }

    private fun propriedade(chave: String): String = try {
        Class.forName("android.os.SystemProperties").getMethod("get", String::class.java).invoke(null, chave) as String
    } catch (e: Throwable) { "" }

    private fun lerTensao() {
        val bruto = propriedade("sys.qf.update_battery_power").trim().toIntOrNull()
        tensao = if (bruto != null && bruto in 60..200) Dados.decimal(bruto / 10.0) + " V" else null
        chipBateria.visibility = if (tensao != null) View.VISIBLE else View.GONE
        chipBateria.text = tensao ?: ""
    }

    // ---------------------------------------------------------------- data, consumo e lembretes

    private fun atualizarData() {
        val agora = Calendar.getInstance()
        val h = agora.get(Calendar.HOUR_OF_DAY)
        val saudacao = when (h) { in 5..11 -> "Bom dia"; in 12..17 -> "Boa tarde"; else -> "Boa noite" }
        val d = SimpleDateFormat("EEEE, d 'de' MMMM", Locale("pt", "BR")).format(Date())
        dataTxt.text = "$saudacao · $d"
    }

    private fun atualizarTelemetria() {
        txtConsumo.text = dados.consumoMedio()?.let { Dados.decimal(it) + " km/l" } ?: "registre 2 abastecimentos"
        txtConsumo.textSize = if (dados.consumoMedio() != null) 15f else 11f
        val prox = dados.proximoLembrete()
        if (prox == null) {
            txtLembrete.text = "Nenhum"; chipLembrete.visibility = View.GONE
        } else {
            val (l, sit) = prox
            txtLembrete.text = l.nome
            val urgente = sit.second < 30
            chipLembrete.visibility = if (urgente) View.VISIBLE else View.GONE
            chipLembrete.text = "${l.nome}: ${sit.first}"
        }
    }

    private fun dialogoAbastecimento() {
        val caixa = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 16, 48, 0) }
        fun campo(dica: String, valor: String = ""): EditText = EditText(this).apply {
            hint = dica; setText(valor)
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            caixa.addView(this)
        }
        val km = campo("Quilometragem do painel (km)", if (dados.kmAtual() > 0) dados.kmAtual().toString() else "")
        val litros = campo("Litros abastecidos")
        val valor = campo("Valor total pago (R\$)")
        AlertDialog.Builder(this)
            .setTitle("Registrar abastecimento")
            .setMessage("Considere sempre tanque cheio para o consumo ficar certo.")
            .setView(caixa)
            .setPositiveButton("Salvar") { _, _ ->
                val k = Dados.numero(km.text.toString())?.toInt() ?: 0
                val l = Dados.numero(litros.text.toString()) ?: 0.0
                val v = Dados.numero(valor.text.toString()) ?: 0.0
                if (l <= 0) { avisar("Informe os litros."); return@setPositiveButton }
                dados.adicionarAbastecimento(k, l, v)
                atualizarTelemetria()
                avisar("Abastecimento salvo.")
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    // ---------------------------------------------------------------- destinos e playlists

    private fun configurarDestino(bt: TextView, chave: String, nome: String, card: View) {
        bt.setOnClickListener {
            val end = dados.texto("destino_$chave")
            if (end.isEmpty()) { editarDestino(chave, nome); return@setOnClickListener }
            val i = Intent(Intent.ACTION_VIEW, Uri.parse("https://waze.com/ul?q=" + Uri.encode(end) + "&navigate=yes")).setPackage(WAZE)
            abrirNoCard(i, card)
        }
        bt.setOnLongClickListener { editarDestino(chave, nome); true }
    }

    private fun editarDestino(chave: String, nome: String) {
        val campo = EditText(this).apply { hint = "Rua, número, cidade"; setText(dados.texto("destino_$chave")) }
        AlertDialog.Builder(this)
            .setTitle("Endereço de $nome")
            .setMessage("Para mudar depois, segure o botão.")
            .setView(campo)
            .setPositiveButton("Salvar") { _, _ -> dados.salvar("destino_$chave", campo.text.toString().trim()) }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun configurarPlaylists() {
        botoesPlaylist = listOf(R.id.pl1, R.id.pl2).map { findViewById<TextView>(it) }
        botoesPlaylist.forEachIndexed { idx, bt ->
            val n = idx + 1
            bt.isSingleLine = true
            bt.ellipsize = TextUtils.TruncateAt.END
            bt.setOnClickListener {
                val link = dados.texto("pl${n}_link")
                if (link.isNotEmpty()) {
                    val i = Intent(Intent.ACTION_VIEW, Uri.parse(link)).setPackage(SPOTIFY)
                    if (!iniciar(i)) abrirPacote(SPOTIFY)
                    return@setOnClickListener
                }
                val item = playlistsAuto.getOrNull(idx)
                if (item != null) spotify.tocar(item) else editarPlaylist(n)
            }
            bt.setOnLongClickListener { editarPlaylist(n); true }
        }
        mostrarPlaylists(emptyList())
    }

    /** Preenche os 4 botões: atalho fixado pela usuária tem prioridade; senão, tocadas recentemente. */
    private fun mostrarPlaylists(itens: List<MediaBrowser.MediaItem>) {
        playlistsAuto = itens
        val tam = (28 * resources.displayMetrics.density).toInt()
        botoesPlaylist.forEachIndexed { idx, bt ->
            val n = idx + 1
            val link = dados.texto("pl${n}_link")
            val item = itens.getOrNull(idx)
            when {
                link.isNotEmpty() -> { bt.text = dados.texto("pl${n}_nome").ifEmpty { "Playlist $n" }; capaNoBotao(bt, null) }
                item != null -> {
                    bt.text = item.description.title ?: "Playlist"
                    capaNoBotao(bt, null)
                    spotify.carregarIcone(item, tam) { b -> if (playlistsAuto.getOrNull(idx) === item) capaNoBotao(bt, b) }
                }
                else -> {
                    bt.text = if (spotify.falhou) "+ Fixar playlist" else "[Playlist $n]"
                    capaNoBotao(bt, null)
                }
            }
        }
    }

    private fun capaNoBotao(bt: TextView, b: Bitmap?) {
        if (b == null) { bt.setCompoundDrawables(null, null, null, null); return }
        val d = BitmapDrawable(resources, b)
        d.setBounds(0, 0, b.width, b.height)
        bt.setCompoundDrawables(d, null, null, null)
    }

    private fun editarPlaylist(n: Int) {
        val caixa = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 16, 48, 0) }
        val nome = EditText(this).apply { hint = "Nome (ex.: Estrada)"; setText(dados.texto("pl${n}_nome")) }
        val link = EditText(this).apply { hint = "Link da playlist"; setText(dados.texto("pl${n}_link")) }
        caixa.addView(nome); caixa.addView(link)
        AlertDialog.Builder(this)
            .setTitle("Fixar playlist no botão $n")
            .setMessage("No Spotify, abra a playlist, toque em Compartilhar → Copiar link, e cole aqui. Sem playlist fixada, o botão mostra as tocadas recentemente.")
            .setView(caixa)
            .setPositiveButton("Salvar") { _, _ ->
                dados.salvar("pl${n}_nome", nome.text.toString().trim())
                dados.salvar("pl${n}_link", link.text.toString().trim())
                mostrarPlaylists(playlistsAuto)
            }
            .setNeutralButton("Usar recentes") { _, _ ->
                dados.salvar("pl${n}_nome", ""); dados.salvar("pl${n}_link", "")
                mostrarPlaylists(playlistsAuto)
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    // ---------------------------------------------------------------- ao ligar o carro / ZLink

    private val receptorTela = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) {
            when (i?.action) {
                Intent.ACTION_SCREEN_OFF -> telaApagadaEm = SystemClock.elapsedRealtime()
                Intent.ACTION_SCREEN_ON -> {
                    val apagada = telaApagadaEm
                    telaApagadaEm = 0L
                    if (apagada > 0 && SystemClock.elapsedRealtime() - apagada > DESLIGADO_MIN_MS) abrirAoLigar()
                }
            }
        }
    }

    private fun registrarTela() {
        val f = IntentFilter().apply { addAction(Intent.ACTION_SCREEN_OFF); addAction(Intent.ACTION_SCREEN_ON) }
        try { registerReceiver(receptorTela, f) } catch (e: Exception) { }
    }

    /** Toca o Spotify (sem abrir a tela dele) e abre o Waze no quadro do mapa. Não faz nada com o ZLink na frente. */
    private fun abrirAoLigar() {
        handler.postDelayed({ if (pacoteNaFrente != ZLINK) tocarSpotify() }, 3000)
        handler.postDelayed({
            if (pacoteNaFrente != ZLINK) {
                abrirNoCard(lancador(WAZE), findViewById(R.id.cardWaze))
                conferirWazeAoLigar()
            }
        }, 6000)
    }

    /** Número da conferência em andamento; mudar o valor cancela a anterior. */
    @Volatile private var conferencia = 0

    /**
     * Ao ligar, a central pode já ter uma janela do Waze em tela cheia, e o Android não a transforma em quadro.
     * Durante cerca de 1 minuto confere o modo da janela; se não for quadro, fecha o Waze e abre de novo no lugar certo.
     */
    private fun conferirWazeAoLigar() {
        val minha = ++conferencia
        Thread {
            var certas = 0
            var consertos = 0
            for (volta in 1..15) {
                try { Thread.sleep(4000) } catch (e: InterruptedException) { }
                if (minha != conferencia || pacoteNaFrente == ZLINK) break
                val lista = AdbLocal.texto("am stack list") ?: continue
                val noQuadro = wazeNoQuadro(lista)
                if (noQuadro == true) { if (++certas >= 3) break; continue }
                certas = 0
                if (noQuadro == false) {
                    if (++consertos > 3) break
                    AdbLocal.shell("am force-stop $WAZE")
                    try { Thread.sleep(1000) } catch (e: InterruptedException) { }
                }
                if (minha != conferencia) break
                runOnUiThread { abrirNoCard(lancador(WAZE), findViewById(R.id.cardWaze)) }
            }
        }.start()
    }

    /** true = Waze em janela de quadro; false = tela cheia; null = Waze não está aberto. */
    private fun wazeNoQuadro(lista: String): Boolean? {
        val bloco = lista.split(Regex("(?m)^(?=Stack id=)"))
            .firstOrNull { it.contains(Regex("taskId=\\d+: com\\.waze/")) } ?: return null
        return bloco.contains("mWindowingMode=freeform")
    }

    private fun tocarSpotify() {
        val atual = controle?.takeIf { it.packageName == SPOTIFY }
        if (atual != null) {
            if (atual.playbackState?.state != PlaybackState.STATE_PLAYING) atual.transportControls.play()
            return
        }
        if (spotify.falhou) { botaoPlaySpotify(); return }
        var feito = false
        spotify.quandoConectado { c ->
            if (!feito) { feito = true; c.transportControls.play() }
        }
        // Se o Spotify não aceitar a conexão, manda o botão "play" direto para ele.
        handler.postDelayed({
            if (!feito) { feito = true; botaoPlaySpotify() }
        }, 10000)
    }

    /**
     * Botões de música: manda a tecla como se fosse o botão do volante (o Spotify obedece e não abre a tela).
     * Usa o ADB da central; se não der, manda o botão direto para o Spotify.
     */
    private fun teclaMidia(codigo: Int) {
        val outro = controle?.takeIf { it.packageName != SPOTIFY }
        Thread {
            if (!AdbLocal.shell("input keyevent $codigo")) runOnUiThread {
                if (outro != null) {
                    outro.dispatchMediaButtonEvent(KeyEvent(KeyEvent.ACTION_DOWN, codigo))
                    outro.dispatchMediaButtonEvent(KeyEvent(KeyEvent.ACTION_UP, codigo))
                } else enviarBotaoSpotify(codigo)
            }
        }.start()
    }

    private fun botaoPlaySpotify() = enviarBotaoSpotify(KeyEvent.KEYCODE_MEDIA_PLAY)

    private fun enviarBotaoSpotify(codigo: Int) {
        for (acao in intArrayOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
            val i = Intent(Intent.ACTION_MEDIA_BUTTON).setPackage(SPOTIFY)
                .putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(acao, codigo))
            try { sendBroadcast(i) } catch (e: Exception) { }
        }
    }

    /** A cada 2 s olha qual app veio para a frente (precisa da permissão de uso liberada pelo instalador). */
    private val vigia = object : Runnable {
        override fun run() {
            verificarFrente()
            handler.postDelayed(this, 2000)
        }
    }

    private fun verificarFrente() {
        val usm = getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager ?: return
        val agora = System.currentTimeMillis()
        val desde = if (ultimaConsulta == 0L) agora - 10_000 else ultimaConsulta
        ultimaConsulta = agora
        val eventos = try { usm.queryEvents(desde, agora) } catch (e: Exception) { return } ?: return
        val e = UsageEvents.Event()
        var novo: String? = null
        while (eventos.hasNextEvent()) {
            eventos.getNextEvent(e)
            if (e.eventType == 1) novo = e.packageName   // 1 = app veio para a frente
            if (e.eventType == 24 && e.packageName == WAZE) wazeFechado()   // 24 = janela fechada
        }
        if (novo != null && novo != pacoteNaFrente) {
            pacoteNaFrente = novo
            if (novo == ZLINK) pararWazeESpotify()
        }
    }

    /** ZLink (CarPlay / Android Auto) abriu: pausa e fecha Waze e Spotify. */
    private fun pararWazeESpotify() {
        conferencia++
        wazeFechado()
        try {
            sessoes?.getActiveSessions(ComponentName(this, MediaListener::class.java))
                ?.filter { it.packageName == SPOTIFY || it.packageName == WAZE }
                ?.forEach { it.transportControls.pause() }
        } catch (e: Exception) { }
        val am = getSystemService(ACTIVITY_SERVICE) as ActivityManager
        Thread {
            val fechou = AdbLocal.shell("am force-stop $WAZE; am force-stop $SPOTIFY")
            if (!fechou) {
                try { Thread.sleep(1500) } catch (e: InterruptedException) { }
                try { am.killBackgroundProcesses(WAZE); am.killBackgroundProcesses(SPOTIFY) } catch (e: Exception) { }
            }
        }.start()
    }

    // ---------------------------------------------------------------- mídia (Spotify)

    private val callbackMidia = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) { mostrarMidia() }
        override fun onPlaybackStateChanged(state: PlaybackState?) { mostrarMidia() }
        override fun onSessionDestroyed() { trocarControle(null) }
    }

    private val mudancaSessoes = MediaSessionManager.OnActiveSessionsChangedListener { lista -> escolherSessao(lista) }

    private fun conectarMidia() {
        val msm = getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
        sessoes = msm
        val comp = ComponentName(this, MediaListener::class.java)
        try {
            escolherSessao(msm.getActiveSessions(comp))
            msm.removeOnActiveSessionsChangedListener(mudancaSessoes)
            msm.addOnActiveSessionsChangedListener(mudancaSessoes, comp)
        } catch (e: SecurityException) {
            artista.text = "Falta liberar o acesso às notificações"
        }
    }

    private fun escolherSessao(lista: List<MediaController>?) {
        val l = lista ?: emptyList()
        val escolhida = l.firstOrNull { it.packageName == SPOTIFY } ?: l.firstOrNull { it.packageName != YOUTUBE } ?: l.firstOrNull()
        if (escolhida?.sessionToken != controle?.sessionToken) trocarControle(escolhida)
        mostrarMidia()
    }

    private fun trocarControle(novo: MediaController?) {
        controle?.unregisterCallback(callbackMidia)
        controle = novo
        novo?.registerCallback(callbackMidia, handler)
        mostrarMidia()
    }

    private fun mostrarMidia() {
        val c = controle
        val md = c?.metadata
        if (c == null || md == null) {
            titulo.text = "Nada tocando"
            artista.text = "Toque para abrir o Spotify"
            capa.setImageResource(R.drawable.ic_musica); capa.scaleType = ImageView.ScaleType.CENTER
            btPlay.setImageResource(R.drawable.ic_play)
            progresso.progress = 0; tempoAtual.text = ""; tempoTotal.text = ""
            return
        }
        titulo.text = md.getString(MediaMetadata.METADATA_KEY_TITLE) ?: "Sem título"
        artista.text = md.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: md.getString(MediaMetadata.METADATA_KEY_ALBUM) ?: ""
        val arte: Bitmap? = md.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) ?: md.getBitmap(MediaMetadata.METADATA_KEY_ART)
        if (arte != null) { capa.setImageBitmap(arte); capa.scaleType = ImageView.ScaleType.CENTER_CROP }
        else { capa.setImageResource(R.drawable.ic_musica); capa.scaleType = ImageView.ScaleType.CENTER }
        val tocando = c.playbackState?.state == PlaybackState.STATE_PLAYING
        btPlay.setImageResource(if (tocando) R.drawable.ic_pausa else R.drawable.ic_play)
        atualizarProgresso()
    }

    private fun atualizarProgresso() {
        val c = controle ?: return
        val st = c.playbackState ?: return
        val dur = c.metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
        var pos = st.position
        if (st.state == PlaybackState.STATE_PLAYING) {
            pos += ((SystemClock.elapsedRealtime() - st.lastPositionUpdateTime) * st.playbackSpeed).toLong()
        }
        if (dur > 0) {
            pos = pos.coerceIn(0, dur)
            progresso.progress = (pos * 1000 / dur).toInt()
            tempoAtual.text = tempo(pos); tempoTotal.text = tempo(dur)
        }
    }

    private fun tempo(ms: Long): String { val s = ms / 1000; return "%d:%02d".format(s / 60, s % 60) }

    private fun acaoPersonalizada(trecho: String) {
        val c = controle ?: run { abrirPacote(SPOTIFY); return }
        val acao = c.playbackState?.customActions?.firstOrNull { it.action.contains(trecho, true) }
        if (acao != null) c.transportControls.sendCustomAction(acao.action, null) else avisar("O app não oferece esse comando aqui.")
    }

    // ---------------------------------------------------------------- GPS (trava do vídeo)

    private val gps = object : LocationListener {
        override fun onLocationChanged(l: Location) {
            val kmh = if (l.hasSpeed()) l.speed * 3.6 else 0.0
            val movendo = kmh > VELOCIDADE_LIMITE_KMH
            // Sem trava: o vídeo continua com o carro andando (para o passageiro assistir).
            emMovimento = movendo
        }
        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(p: String?, s: Int, e: Bundle?) { }
        override fun onProviderEnabled(p: String) { }
        override fun onProviderDisabled(p: String) { }
    }

    private fun iniciarGps() {
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION), 1); return
        }
        try {
            (getSystemService(LOCATION_SERVICE) as LocationManager)
                .requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, gps, Looper.getMainLooper())
        } catch (e: Exception) { }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) iniciarGps()
    }

    /** Ao começar a andar, pausa o YouTube (se estiver tocando). */
    private fun pausarVideo() {
        try {
            sessoes?.getActiveSessions(ComponentName(this, MediaListener::class.java))
                ?.filter { it.packageName == YOUTUBE }
                ?.forEach { it.transportControls.pause() }
        } catch (e: Exception) { }
    }

    // ---------------------------------------------------------------- abrir apps

    private fun lancador(pacote: String): Intent? = packageManager.getLaunchIntentForPackage(pacote)

    private fun iniciar(i: Intent, opcoes: Bundle? = null): Boolean = try {
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); startActivity(i, opcoes); true
    } catch (e: Exception) { false }

    private fun abrirPacote(pacote: String) {
        val i = lancador(pacote)
        if (i == null || !iniciar(i)) avisar("App não encontrado: $pacote")
    }

    private fun abrirPrimeiro(vararg pacotes: String) {
        for (p in pacotes) { val i = lancador(p); if (i != null && iniciar(i)) return }
        avisar("App não encontrado.")
    }

    /**
     * Com o Waze no quadro, a tela inicial deixa de "pegar o foco" quando é tocada.
     * Assim o Android não a traz para frente e o Waze continua visível (os botões continuam funcionando).
     */
    private fun wazeAberto() {
        wazeNoCard = true
        window.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
    }

    private fun wazeFechado() {
        wazeNoCard = false
        window.clearFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
    }

    private fun trazerWazeDeVolta() {
        if (!wazeNoCard) return
        handler.postDelayed({
            if (wazeNoCard && pacoteNaFrente != ZLINK) abrirNoCard(lancador(WAZE), findViewById(R.id.cardWaze))
        }, 400)
    }

    /** Abre um app numa janela do tamanho e na posição do card (janelas de formato livre). */
    private fun abrirNoCard(i: Intent?, card: View) {
        if (i == null) { avisar("App não instalado."); return }
        if ((i.`package` ?: i.component?.packageName) == WAZE) wazeAberto()
        // Logo ao ligar, a tela pode ainda não ter medidas: espera para não abrir em tela cheia.
        if (card.width == 0 || card.height == 0) { handler.postDelayed({ abrirNoCard(i, card) }, 500); return }
        val loc = IntArray(2); card.getLocationOnScreen(loc)
        val r = Rect(loc[0], loc[1], loc[0] + card.width, loc[1] + card.height)
        val op = ActivityOptions.makeBasic()
        op.setLaunchBounds(r)
        try {
            ActivityOptions::class.java.getMethod("setLaunchWindowingMode", Int::class.javaPrimitiveType).invoke(op, 5)
        } catch (e: Throwable) { }
        if (!iniciar(i, op.toBundle())) iniciar(i)
        if ((i.`package` ?: i.component?.packageName) == WAZE) ajustarJanelaWaze(r)
    }

    /**
     * Se a janela do Waze já existia, o Android mantém o tamanho antigo. Aqui ela é
     * redimensionada para o tamanho exato do quadro, pelo ADB da própria central.
     */
    private fun ajustarJanelaWaze(r: Rect) {
        val cmd = "t=\$(am stack list | sed -n 's#.*taskId=\\([0-9]*\\): com\\.waze/.*#\\1#p' | head -n 1); " +
            "[ -n \"\$t\" ] && am task resize \$t ${r.left} ${r.top} ${r.right} ${r.bottom}"
        Thread {
            try { Thread.sleep(700) } catch (e: InterruptedException) { }
            AdbLocal.shell(cmd)
        }.start()
    }

    private fun avisar(t: String) = Toast.makeText(this, t, Toast.LENGTH_SHORT).show()
}

package com.fluence.launcher

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/** Lembretes de manutenção e histórico de abastecimentos. */
class MeuFluenceActivity : Activity() {
    private lateinit var dados: Dados
    private lateinit var listaLembretes: LinearLayout
    private lateinit var listaAbastecimentos: LinearLayout
    private lateinit var resumo: TextView
    private var d = 1f

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        dados = Dados(this)
        d = resources.displayMetrics.density
        val raiz = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundResource(R.drawable.fundo_dia)
            setPadding(dp(14), dp(10), dp(14), dp(10))
        }

        // Coluna 1: carro e km
        val c1 = coluna(raiz, 0.8f)
        c1.addView(botao("‹  Início") { finish() }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(40)))
        c1.addView(texto("Meu Fluence", 24f, true).apply { setPadding(0, dp(10), 0, 0) })
        c1.addView(android.widget.ImageView(this).apply {
            setImageResource(R.drawable.fluence); adjustViewBounds = true; setPadding(0, dp(12), 0, dp(12))
        })
        resumo = texto("", 14f, false)
        c1.addView(resumo)
        c1.addView(botao("Atualizar quilometragem") { dialogoKm() }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(42)).apply { topMargin = dp(12) })

        // Coluna 2: lembretes
        val c2 = coluna(raiz, 1f)
        c2.addView(cabecalho("Lembretes", "+ Novo") { dialogoLembrete() })
        listaLembretes = rolavel(c2)

        // Coluna 3: abastecimentos
        val c3 = coluna(raiz, 1f)
        c3.addView(cabecalho("Abastecimentos", "+ Registrar") { dialogoAbastecimento() })
        listaAbastecimentos = rolavel(c3)

        setContentView(raiz)
        atualizar()
    }

    private fun dp(v: Int) = (v * d).toInt()

    private fun coluna(pai: LinearLayout, peso: Float): LinearLayout {
        val c = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.card)
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        pai.addView(c, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, peso).apply { marginEnd = dp(10) })
        return c
    }

    private fun rolavel(pai: LinearLayout): LinearLayout {
        val lista = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        pai.addView(ScrollView(this).apply { addView(lista) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f).apply { topMargin = dp(8) })
        return lista
    }

    private fun texto(t: String, tam: Float, negrito: Boolean, cor: String = "#EEF2F8") = TextView(this).apply {
        text = t; textSize = tam; setTextColor(Color.parseColor(cor))
        if (negrito) setTypeface(typeface, android.graphics.Typeface.BOLD)
    }

    private fun botao(t: String, acao: () -> Unit) = TextView(this).apply {
        text = t; textSize = 14f; setTextColor(Color.parseColor("#EEF2F8")); gravity = Gravity.CENTER
        setBackgroundResource(R.drawable.botao); setPadding(dp(14), 0, dp(14), 0)
        setOnClickListener { acao() }
    }

    private fun cabecalho(titulo: String, acaoTxt: String, acao: () -> Unit): View {
        val l = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        l.addView(texto(titulo, 20f, true), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        l.addView(botao(acaoTxt, acao), LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(38)))
        return l
    }

    private fun item(principal: String, secundario: String, corSec: String, aoSegurar: () -> Unit): View {
        val l = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setBackgroundResource(R.drawable.botao)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            setOnLongClickListener { aoSegurar(); true }
        }
        l.addView(texto(principal, 15f, true))
        l.addView(texto(secundario, 12f, false, corSec))
        return l.also { it.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(6) } }
    }

    private fun atualizar() {
        val km = dados.kmAtual()
        val consumo = dados.consumoMedio()
        resumo.text = buildString {
            append("Quilometragem: ").append(if (km > 0) Dados.milhar(km) + " km" else "não informada").append('\n')
            append("Consumo médio: ").append(consumo?.let { Dados.decimal(it) + " km/l" } ?: "--").append('\n')
            append("Gasto no mês: ").append(Dados.reais(dados.gastoDoMes())).append('\n')
            dados.ultimoPrecoLitro()?.let { append("Último preço: ").append(Dados.reais(it)).append("/l") }
        }

        listaLembretes.removeAllViews()
        val lembretes = dados.lembretes().map { it to dados.situacao(it) }.sortedBy { it.second.second }
        if (lembretes.isEmpty()) listaLembretes.addView(texto("Nenhum lembrete. Toque em + Novo.\nEx.: Troca de óleo (por km), IPVA (por data).", 13f, false, "#A9B6C8"))
        lembretes.forEach { (l, sit) ->
            val cor = when { sit.second < 0 -> "#FF8A8D"; sit.second < 30 -> "#FFC857"; else -> "#5BE0C4" }
            listaLembretes.addView(item(l.nome, sit.first, cor) {
                confirmar("Apagar o lembrete \"${l.nome}\"?") { dados.salvarLembretes(dados.lembretes() - l); atualizar() }
            })
        }
        if (lembretes.isNotEmpty()) listaLembretes.addView(texto("Segure um lembrete para apagar.", 11f, false, "#A9B6C8"))

        listaAbastecimentos.removeAllViews()
        val abs = dados.abastecimentos().reversed()
        if (abs.isEmpty()) listaAbastecimentos.addView(texto("Nenhum abastecimento ainda.", 13f, false, "#A9B6C8"))
        abs.forEach { a ->
            val sec = "${dados.dataBr(a.data)} · ${Dados.decimal(a.litros, 2)} L · ${if (a.km > 0) Dados.milhar(a.km) + " km" else "sem km"}"
            listaAbastecimentos.addView(item(Dados.reais(a.valor), sec, "#A9B6C8") {
                confirmar("Apagar este abastecimento?") { dados.salvarAbastecimentos(dados.abastecimentos() - a); atualizar() }
            })
        }
    }

    private fun confirmar(pergunta: String, acao: () -> Unit) {
        AlertDialog.Builder(this).setMessage(pergunta)
            .setPositiveButton("Apagar") { _, _ -> acao() }.setNegativeButton("Cancelar", null).show()
    }

    private fun caixa() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), 0) }
    private fun campo(c: LinearLayout, dica: String, numerico: Boolean, valor: String = "") = EditText(this).apply {
        hint = dica; setText(valor)
        if (numerico) inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        c.addView(this)
    }

    private fun dialogoKm() {
        val c = caixa()
        val km = campo(c, "Quilometragem do painel", true, if (dados.kmAtual() > 0) dados.kmAtual().toString() else "")
        AlertDialog.Builder(this).setTitle("Quilometragem atual").setView(c)
            .setPositiveButton("Salvar") { _, _ -> Dados.numero(km.text.toString())?.let { dados.kmManual = it.toInt(); atualizar() } }
            .setNegativeButton("Cancelar", null).show()
    }

    private fun dialogoLembrete() {
        val c = caixa()
        val nome = campo(c, "Nome (ex.: Troca de óleo)", false)
        val data = campo(c, "Data (dd/mm/aaaa) — opcional", false)
        val km = campo(c, "Quilometragem alvo — opcional", true)
        AlertDialog.Builder(this).setTitle("Novo lembrete")
            .setMessage("Preencha a data, a quilometragem ou as duas.").setView(c)
            .setPositiveButton("Salvar") { _, _ ->
                val n = nome.text.toString().trim()
                val dIso = if (data.text.isBlank()) "" else dados.isoDeBr(data.text.toString()) ?: run { aviso("Data inválida. Use dd/mm/aaaa."); return@setPositiveButton }
                val k = Dados.numero(km.text.toString())?.toInt() ?: 0
                if (n.isEmpty() || (dIso.isEmpty() && k == 0)) { aviso("Informe o nome e uma data ou quilometragem."); return@setPositiveButton }
                dados.salvarLembretes(dados.lembretes() + Lembrete(n, dIso, k)); atualizar()
            }
            .setNegativeButton("Cancelar", null).show()
    }

    private fun dialogoAbastecimento() {
        val c = caixa()
        val km = campo(c, "Quilometragem do painel", true, if (dados.kmAtual() > 0) dados.kmAtual().toString() else "")
        val litros = campo(c, "Litros", true)
        val valor = campo(c, "Valor total (R\$)", true)
        AlertDialog.Builder(this).setTitle("Registrar abastecimento").setView(c)
            .setPositiveButton("Salvar") { _, _ ->
                val l = Dados.numero(litros.text.toString()) ?: 0.0
                if (l <= 0) { aviso("Informe os litros."); return@setPositiveButton }
                dados.adicionarAbastecimento(Dados.numero(km.text.toString())?.toInt() ?: 0, l, Dados.numero(valor.text.toString()) ?: 0.0)
                atualizar()
            }
            .setNegativeButton("Cancelar", null).show()
    }

    private fun aviso(t: String) = Toast.makeText(this, t, Toast.LENGTH_LONG).show()
}

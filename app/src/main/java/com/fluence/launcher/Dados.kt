package com.fluence.launcher

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

data class Abastecimento(val data: String, val km: Int, val litros: Double, val valor: Double)
data class Lembrete(val nome: String, val data: String, val km: Int)

/** Guarda os dados do usuário no próprio aparelho (SharedPreferences). */
class Dados(ctx: Context) {
    private val prefs = ctx.getSharedPreferences("fluence", Context.MODE_PRIVATE)
    private val iso = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    private val br = SimpleDateFormat("dd/MM/yyyy", Locale("pt", "BR"))

    fun texto(chave: String): String = prefs.getString(chave, "") ?: ""
    fun salvar(chave: String, valor: String) = prefs.edit().putString(chave, valor).apply()

    var kmManual: Int
        get() = prefs.getInt("km_manual", 0)
        set(v) = prefs.edit().putInt("km_manual", v).apply()

    // ---------- Abastecimentos ----------
    fun abastecimentos(): List<Abastecimento> {
        val arr = JSONArray(prefs.getString("abastecimentos", "[]"))
        return (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            Abastecimento(o.optString("data"), o.optInt("km"), o.optDouble("litros"), o.optDouble("valor"))
        }.sortedBy { it.km }
    }

    fun salvarAbastecimentos(lista: List<Abastecimento>) {
        val arr = JSONArray()
        lista.forEach {
            arr.put(JSONObject().put("data", it.data).put("km", it.km).put("litros", it.litros).put("valor", it.valor))
        }
        prefs.edit().putString("abastecimentos", arr.toString()).apply()
    }

    fun adicionarAbastecimento(km: Int, litros: Double, valor: Double) {
        salvarAbastecimentos(abastecimentos() + Abastecimento(iso.format(Date()), km, litros, valor))
        if (km > kmManual) kmManual = km
    }

    fun kmAtual(): Int = maxOf(kmManual, abastecimentos().maxOfOrNull { it.km } ?: 0)

    /** km/l considerando que cada abastecimento enche o tanque. */
    fun consumoMedio(): Double? {
        val l = abastecimentos().filter { it.km > 0 && it.litros > 0 }
        if (l.size < 2) return null
        val km = l.last().km - l.first().km
        val litros = l.drop(1).sumOf { it.litros }
        return if (km > 0 && litros > 0) km / litros else null
    }

    fun gastoDoMes(): Double {
        val mes = SimpleDateFormat("yyyy-MM", Locale.US).format(Date())
        return abastecimentos().filter { it.data.startsWith(mes) }.sumOf { it.valor }
    }

    fun ultimoPrecoLitro(): Double? = abastecimentos().lastOrNull { it.litros > 0 }?.let { it.valor / it.litros }

    // ---------- Lembretes ----------
    fun lembretes(): List<Lembrete> {
        val arr = JSONArray(prefs.getString("lembretes", "[]"))
        return (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            Lembrete(o.optString("nome"), o.optString("data"), o.optInt("km"))
        }
    }

    fun salvarLembretes(lista: List<Lembrete>) {
        val arr = JSONArray()
        lista.forEach { arr.put(JSONObject().put("nome", it.nome).put("data", it.data).put("km", it.km)) }
        prefs.edit().putString("lembretes", arr.toString()).apply()
    }

    fun diasAte(dataIso: String): Long? {
        return try {
            val d = iso.parse(dataIso) ?: return null
            TimeUnit.MILLISECONDS.toDays(d.time - System.currentTimeMillis()) + 1
        } catch (e: Exception) { null }
    }

    fun dataBr(dataIso: String): String = try { br.format(iso.parse(dataIso)!!) } catch (e: Exception) { dataIso }
    fun isoDeBr(texto: String): String? = try { iso.format(br.parse(texto.trim())!!) } catch (e: Exception) { null }

    /** Texto curto do quanto falta, e uma "urgência" para ordenar (menor = mais urgente). */
    fun situacao(l: Lembrete): Pair<String, Double> {
        val partes = mutableListOf<String>()
        var urg = Double.MAX_VALUE
        if (l.km > 0) {
            val falta = l.km - kmAtual()
            partes += if (falta >= 0) "faltam ${milhar(falta)} km" else "passou ${milhar(-falta)} km"
            urg = minOf(urg, falta / 50.0) // 50 km ~ 1 dia
        }
        if (l.data.isNotEmpty()) {
            val dias = diasAte(l.data)
            if (dias != null) {
                partes += when {
                    dias < 0 -> "venceu há ${-dias} dias"
                    dias == 0L -> "hoje"
                    dias == 1L -> "amanhã"
                    dias < 45 -> "em $dias dias"
                    else -> dataBr(l.data)
                }
                urg = minOf(urg, dias.toDouble())
            }
        }
        return Pair(partes.joinToString(" · ").ifEmpty { "sem prazo" }, urg)
    }

    fun proximoLembrete(): Pair<Lembrete, Pair<String, Double>>? =
        lembretes().map { it to situacao(it) }.minByOrNull { it.second.second }

    companion object {
        fun milhar(n: Int): String = String.format(Locale("pt", "BR"), "%,d", n)
        fun reais(v: Double): String = String.format(Locale("pt", "BR"), "R$ %,.2f", v)
        fun decimal(v: Double, casas: Int = 1): String = String.format(Locale("pt", "BR"), "%.${casas}f", v)
        /** Aceita "38,2", "38.2" e "1.234,56". */
        fun numero(t: String): Double? {
            val s = t.trim().replace("R$", "").replace(" ", "")
            if (s.isEmpty()) return null
            return if (s.contains(",")) s.replace(".", "").replace(",", ".").toDoubleOrNull() else s.toDoubleOrNull()
        }
    }
}

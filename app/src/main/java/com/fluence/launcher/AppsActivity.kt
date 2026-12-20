package com.fluence.launcher

import android.app.Activity
import android.content.Intent
import android.content.pm.ResolveInfo
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.GridView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/** Gaveta de apps com busca. */
class AppsActivity : Activity() {
    data class App(val nome: String, val pacote: String, val classe: String, val icone: Drawable)

    private var todos = listOf<App>()
    private var filtrados = listOf<App>()
    private lateinit var adaptador: BaseAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val d = resources.displayMetrics.density
        val raiz = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.fundo_dia)
            setPadding((16 * d).toInt(), (12 * d).toInt(), (16 * d).toInt(), 0)
        }
        val busca = EditText(this).apply {
            hint = "Buscar app"
            setHintTextColor(Color.parseColor("#9FB0C6")); setTextColor(Color.WHITE)
            setBackgroundResource(R.drawable.chip)
            setPadding((16 * d).toInt(), 0, (16 * d).toInt(), 0)
            setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_busca, 0, 0, 0)
            compoundDrawablePadding = (8 * d).toInt()
            isSingleLine = true
        }
        raiz.addView(busca, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (42 * d).toInt()))
        val grade = GridView(this).apply {
            numColumns = GridView.AUTO_FIT
            columnWidth = (104 * d).toInt()
            verticalSpacing = (10 * d).toInt()
            stretchMode = GridView.STRETCH_COLUMN_WIDTH
            setPadding(0, (12 * d).toInt(), 0, 0)
        }
        raiz.addView(grade, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(raiz)

        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        todos = packageManager.queryIntentActivities(intent, 0)
            .filter { it.activityInfo.packageName != packageName }
            .map { r: ResolveInfo -> App(r.loadLabel(packageManager).toString(), r.activityInfo.packageName, r.activityInfo.name, r.loadIcon(packageManager)) }
            .sortedBy { it.nome.lowercase() }
        filtrados = todos

        adaptador = object : BaseAdapter() {
            override fun getCount() = filtrados.size
            override fun getItem(p: Int) = filtrados[p]
            override fun getItemId(p: Int) = p.toLong()
            override fun getView(p: Int, v: View?, parent: ViewGroup?): View {
                val caixa = (v as? LinearLayout) ?: LinearLayout(this@AppsActivity).apply {
                    orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
                    setPadding(0, (8 * d).toInt(), 0, (8 * d).toInt())
                    setBackgroundResource(R.drawable.botao)
                    addView(ImageView(context), LinearLayout.LayoutParams((52 * d).toInt(), (52 * d).toInt()))
                    addView(TextView(context).apply {
                        setTextColor(Color.parseColor("#EEF2F8")); textSize = 12f
                        gravity = Gravity.CENTER; maxLines = 2
                    }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
                }
                val app = filtrados[p]
                (caixa.getChildAt(0) as ImageView).setImageDrawable(app.icone)
                (caixa.getChildAt(1) as TextView).text = app.nome
                return caixa
            }
        }
        grade.adapter = adaptador
        grade.setOnItemClickListener { _, _, pos, _ ->
            val a = filtrados[pos]
            try {
                startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                    .setClassName(a.pacote, a.classe).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                finish()
            } catch (e: Exception) { }
        }
        grade.setOnItemLongClickListener { _, _, pos, _ ->
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + filtrados[pos].pacote)))
            true
        }
        busca.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {
                val t = s.toString().trim().lowercase()
                filtrados = if (t.isEmpty()) todos else todos.filter { it.nome.lowercase().contains(t) }
                adaptador.notifyDataSetChanged()
            }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) { }
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) { }
        })
    }
}

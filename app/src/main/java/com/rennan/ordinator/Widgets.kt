package com.rennan.ordinator

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.widget.RemoteViews

/** "Falta pagar este mês" e as próximas contas. */
class WidgetContas : WidgetBase() {
    override fun montar(ctx: Context, opcoes: Bundle?) = Widgets.contas(ctx, Widgets.linhasQueCabem(opcoes))
}

class WidgetReceber : WidgetBase() {
    override fun montar(ctx: Context, opcoes: Bundle?) = Widgets.receber(ctx)
}

class WidgetPagas : WidgetBase() {
    override fun montar(ctx: Context, opcoes: Bundle?) = Widgets.pagas(ctx)
}

abstract class WidgetBase : AppWidgetProvider() {
    abstract fun montar(ctx: Context, opcoes: Bundle?): RemoteViews

    override fun onUpdate(ctx: Context, gerente: AppWidgetManager, ids: IntArray) {
        Dados.iniciar(ctx)
        // O dia pode ter virado desde a última vez: cria as contas do mês novo antes de mostrar.
        Dados.atualizarRecorrentes()
        ids.forEach { gerente.updateAppWidget(it, montar(ctx, gerente.getAppWidgetOptions(it))) }
    }

    override fun onAppWidgetOptionsChanged(ctx: Context, gerente: AppWidgetManager, id: Int, opcoes: Bundle?) {
        Dados.iniciar(ctx)
        gerente.updateAppWidget(id, montar(ctx, opcoes))
    }
}

/**
 * Widgets da tela inicial. Com o bloqueio ligado (e "Mostrar valores no widget" desligado) eles só levam
 * quantidades: nome e valor não são nem enviados para a tela inicial.
 */
object Widgets {
    private val fila = Handler(Looper.getMainLooper())
    private var pendente: Runnable? = null

    /** Os dados mudaram. Junta mudanças seguidas (ex.: digitando nos Ajustes) numa atualização só. */
    @Synchronized
    fun pedirAtualizacao(ctx: Context) {
        pendente?.let { fila.removeCallbacks(it) }
        pendente = Runnable { atualizar(ctx) }.also { fila.postDelayed(it, 300) }
    }

    fun atualizar(ctx: Context) {
        val g = AppWidgetManager.getInstance(ctx) ?: return
        listOf(WidgetContas(), WidgetReceber(), WidgetPagas()).forEach { w ->
            try {
                g.getAppWidgetIds(ComponentName(ctx, w.javaClass)).forEach { g.updateAppWidget(it, w.montar(ctx, g.getAppWidgetOptions(it))) }
            } catch (e: Exception) {
                // Um problema no widget nunca pode derrubar o app nem o salvamento dos dados.
                Log.e("Ordinator", "Falha ao atualizar o widget", e)
            }
        }
    }

    /** Linhas de conta que cabem na altura atual do widget (0 a 3). */
    fun linhasQueCabem(opcoes: Bundle?): Int {
        val altura = opcoes?.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT) ?: 0
        return if (altura <= 0) 3 else ((altura - 92) / 25).coerceIn(0, 3)
    }

    private class Linha(val raiz: Int, val ponto: Int, val nome: Int, val quando: Int, val valor: Int)

    private val LINHAS = listOf(
        Linha(R.id.l1, R.id.l1_ponto, R.id.l1_nome, R.id.l1_quando, R.id.l1_valor),
        Linha(R.id.l2, R.id.l2_ponto, R.id.l2_nome, R.id.l2_quando, R.id.l2_valor),
        Linha(R.id.l3, R.id.l3_ponto, R.id.l3_nome, R.id.l3_quando, R.id.l3_valor),
    )

    private const val VERMELHO = 0xFFEF4444.toInt()
    private const val AMBAR = 0xFFF59E0B.toInt()
    private const val CINZA = 0xFF94A3B8.toInt()

    private fun plural(n: Int, um: String, varios: String) = if (n == 1) um else varios

    fun contas(ctx: Context, linhas: Int): RemoteViews {
        val a = Dados.ajustes.value
        val h = hoje()
        val r = ResumoMes(Dados.visiveis(Dados.contas.value), h, a.diasAntes)
        val v = RemoteViews(ctx.packageName, R.layout.widget_contas)
        v.setTextViewText(R.id.mes, java.time.LocalDate.now().format(java.time.format.DateTimeFormatter.ofPattern("MMMM", BR)))

        v.setViewVisibility(R.id.rotulo, if (a.mostrarNoWidget) View.VISIBLE else View.GONE)
        v.setViewVisibility(R.id.rodape, if (a.mostrarNoWidget || linhas < 3) View.GONE else View.VISIBLE)

        // ponto, nome, quando, valor
        val itens: List<List<Any>>
        if (a.mostrarNoWidget) {
            v.setTextViewText(R.id.total, dinheiro(r.falta))
            itens = r.aPagar.map { c ->
                val falta = c.vencimento - h
                listOf(
                    if (falta <= 0) VERMELHO else if (falta <= a.diasAntes) AMBAR else CINZA,
                    c.nome,
                    if (falta < 0) "${dias(-falta)} atrasada" else if (falta == 0L) "hoje" else if (falta <= a.diasAntes) "em ${dias(falta)}" else ddmm(c.vencimento),
                    (if (c.estimado) "~" else "") + dinheiro(c.valor),
                )
            }
        } else {
            val n = r.aPagar.size
            val vencidas = r.aPagar.count { it.vencimento < h }
            val proximas = r.aPagar.count { it.vencimento in h..(h + a.diasAntes) }
            val depois = n - vencidas - proximas
            v.setTextViewText(R.id.total, if (n == 0) "Nada para pagar" else "$n ${plural(n, "conta", "contas")} para pagar")
            itens = listOfNotNull(
                if (vencidas > 0) listOf(VERMELHO, "$vencidas ${plural(vencidas, "vencida", "vencidas")}", "", "") else null,
                if (proximas > 0) listOf(AMBAR, "$proximas ${plural(proximas, "vence", "vencem")} em até ${dias(a.diasAntes.toLong())}", "", "") else null,
                if (depois > 0) listOf(CINZA, "$depois mais adiante", "", "") else null,
            )
        }
        LINHAS.forEachIndexed { i, l ->
            val item = itens.getOrNull(i).takeIf { i < linhas }
            v.setViewVisibility(l.raiz, if (item == null) View.GONE else View.VISIBLE)
            // Escreve sempre, mesmo escondida: o texto antigo (com valor) não pode sobrar por baixo.
            v.setTextColor(l.ponto, item?.get(0) as? Int ?: CINZA)
            v.setTextViewText(l.nome, item?.get(1) as? String ?: "")
            v.setTextViewText(l.quando, item?.get(2) as? String ?: "")
            v.setTextViewText(l.valor, item?.get(3) as? String ?: "")
        }
        pintar(
            ctx, v, a.tema,
            fortes = listOf(R.id.total) + LINHAS.flatMap { listOf(it.nome, it.valor) },
            suaves = listOf(R.id.mes, R.id.rotulo, R.id.rodape) + LINHAS.map { it.quando },
            marca = R.id.marca,
        )
        v.setOnClickPendingIntent(R.id.raiz, Avisos.abrirApp(ctx, 21) { putExtra(Avisos.EXTRA_ABA, ABA_CONTAS) })
        return v
    }

    fun receber(ctx: Context): RemoteViews {
        val h = hoje()
        val abertas = Dados.cobrancas.value.filter { !it.quitada }
        val atrasadas = abertas.count { it.vencAtual < h }
        val pessoas = abertas.map { it.nome.trim().lowercase(BR) }.distinct().size
        return pequeno(
            ctx, 22, ABA_COBRANCAS, "A receber",
            if (Dados.ajustes.value.mostrarNoWidget) dinheiro(abertas.sumOf { it.falta }) else "$pessoas ${plural(pessoas, "pessoa", "pessoas")}",
            if (abertas.isEmpty()) "ninguém te deve" else if (atrasadas > 0) "$atrasadas ${plural(atrasadas, "atrasada", "atrasadas")}" else "tudo em dia",
        )
    }

    fun pagas(ctx: Context): RemoteViews {
        val a = Dados.ajustes.value
        val r = ResumoMes(Dados.visiveis(Dados.contas.value), hoje(), a.diasAntes)
        val faltam = r.abertasNoMes.size
        return pequeno(
            ctx, 23, ABA_CONTAS, "Pagas no mês", "${r.pagas.size} de ${r.pagas.size + faltam}",
            if (a.mostrarNoWidget) "${dinheiro(r.pago)} pagos" else if (faltam > 0) "${plural(faltam, "falta", "faltam")} $faltam" else "tudo pago",
        )
    }

    private fun pequeno(ctx: Context, codigo: Int, aba: Int, rotulo: String, valor: String, detalhe: String) =
        RemoteViews(ctx.packageName, R.layout.widget_pequeno).apply {
            setTextViewText(R.id.rotulo, rotulo)
            setTextViewText(R.id.total, valor)
            setTextViewText(R.id.detalhe, detalhe)
            pintar(ctx, this, Dados.ajustes.value.tema, listOf(R.id.total), listOf(R.id.rotulo, R.id.detalhe), null)
            setOnClickPendingIntent(R.id.raiz, Avisos.abrirApp(ctx, codigo) { putExtra(Avisos.EXTRA_ABA, aba) })
        }

    /** "Igual ao celular" fica com as cores do próprio layout, que o Android troca sozinho (values-night). */
    private fun pintar(ctx: Context, v: RemoteViews, tema: TemaApp, fortes: List<Int>, suaves: List<Int>, marca: Int?) {
        if (tema == TemaApp.SISTEMA) return
        val escuro = tema == TemaApp.ESCURO
        v.setInt(R.id.raiz, "setBackgroundResource", if (escuro) R.drawable.widget_escuro else R.drawable.widget_claro)
        fortes.forEach { v.setTextColor(it, ctx.getColor(if (escuro) R.color.escuro_texto else R.color.claro_texto)) }
        suaves.forEach { v.setTextColor(it, ctx.getColor(if (escuro) R.color.escuro_suave else R.color.claro_suave)) }
        if (marca != null) v.setTextColor(marca, ctx.getColor(if (escuro) R.color.escuro_marca else R.color.claro_marca))
    }
}

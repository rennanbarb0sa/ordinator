package com.rennan.ordinator

import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

fun mesDe(dia: Long): YearMonth = YearMonth.from(LocalDate.ofEpochDay(dia))

/** As contas do mês atual, separadas do jeito que a tela Contas e o widget mostram. */
class ResumoMes(contas: List<Conta>, h: Long, diasAntes: Int) {
    private val mes = mesDe(h)
    private val fimMes = mes.atEndOfMonth().toEpochDay()
    private val abertas = contas.filter { !it.paga }.sortedBy { it.vencimento }

    val vencidas = abertas.filter { it.vencimento < h }
    val proximas = abertas.filter { it.vencimento in h..(h + diasAntes) }
    val depois = abertas.filter { it.vencimento > h + diasAntes }
    val pagas = contas.filter { it.paga && mesDe(it.pagaEm) == mes }.sortedByDescending { it.pagaEm }

    /** Em aberto até o fim do mês (inclui as atrasadas de meses anteriores). */
    val abertasNoMes = abertas.filter { it.vencimento <= fimMes }
    val falta = abertasNoMes.sumOf { it.valor }
    val pago = pagas.sumOf { it.valor }

    /** As que o widget lista: as do mês e as dos próximos dias. */
    val aPagar = abertas.filter { it.vencimento <= maxOf(fimMes, h + diasAntes) }
}

private fun Conta.noMes(mes: YearMonth, k: Int) = copy(
    id = "prevista-$serie-$mes",
    vencimento = mes.atDay(dia.coerceIn(1, mes.lengthOfMonth())).toEpochDay(),
    parcela = if (tipo == Tipo.PARCELADA) parcela + k else 0,
    paga = false, pagaEm = 0, adiadoAte = 0, oculta = false, comprovante = "", codigo = "",
    estimado = tipo == Tipo.VARIAVEL,
)

/**
 * Contas que ainda não existem, mas vão existir em [mes]: as que se repetem e as parcelas que faltam.
 * [todas] inclui as ocultas, porque elas também contam para a série continuar.
 */
fun previstas(todas: List<Conta>, mes: YearMonth): List<Conta> =
    todas.filter { it.tipo != Tipo.UNICA }.groupBy { it.serie }.values.mapNotNull { serie ->
        val ultima = serie.maxBy { it.vencimento }
        val k = ChronoUnit.MONTHS.between(mesDe(ultima.vencimento), mes).toInt()
        when {
            k <= 0 -> null
            ultima.tipo == Tipo.PARCELADA && ultima.totalParcelas > 0 && ultima.parcela + k > ultima.totalParcelas -> null
            else -> ultima.noMes(mes, k)
        }
    }

/** Tudo o que vence em [mes]: as contas de verdade e as previstas. */
fun contasDoMes(todas: List<Conta>, mes: YearMonth): List<Conta> =
    (todas.filter { !it.oculta && mesDe(it.vencimento) == mes } + previstas(todas, mes)).sortedBy { it.vencimento }

val Conta.prevista get() = id.startsWith("prevista-")

/** Quanto falta de uma conta parcelada (financiamento). */
data class Quitacao(val restantes: List<Conta>, val total: Int) {
    val falta get() = restantes.sumOf { it.valor }
    val pagas get() = (total - restantes.size).coerceAtLeast(0)
    val ultima get() = restantes.lastOrNull()?.vencimento
}

/** Parcelas em aberto da série de [c], as de verdade e as que ainda vão chegar; null se não for parcelada. */
fun quitacao(todas: List<Conta>, c: Conta): Quitacao? {
    if (c.tipo != Tipo.PARCELADA || c.totalParcelas <= 0) return null
    val serie = todas.filter { it.serie == c.serie && it.tipo == Tipo.PARCELADA }
    val ultima = serie.maxByOrNull { it.vencimento } ?: return null
    val futuras = (1..(ultima.totalParcelas - ultima.parcela).coerceIn(0, 600)).map { k ->
        ultima.noMes(mesDe(ultima.vencimento).plusMonths(k.toLong()), k)
    }
    val abertas = serie.filter { !it.paga && !it.oculta }.sortedBy { it.vencimento }
    return Quitacao(abertas + futuras, ultima.totalParcelas)
}

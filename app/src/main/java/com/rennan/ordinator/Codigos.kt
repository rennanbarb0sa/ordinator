package com.rennan.ordinator

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/** O que dá para tirar de um boleto lido (código de barras ou linha digitável). */
data class LeituraBoleto(
    val linha: String,          // linha digitável (só números), para colar no app do banco
    val valor: Long?,           // centavos
    val vencimento: Long?,      // epochDay
    val banco: String?,
)

object Boleto {
    /** Aceita código de barras (44), linha digitável de banco (47) ou de concessionária (48). */
    fun ler(texto: String, hoje: LocalDate = LocalDate.now()): LeituraBoleto? {
        val d = texto.filter { it.isDigit() }
        val barras = when (d.length) {
            44 -> d
            47 -> d.substring(0, 4) + d[32] + d.substring(33, 47) + d.substring(4, 9) + d.substring(10, 20) + d.substring(21, 31)
            48 -> d.chunked(12).joinToString("") { it.take(11) }
            else -> return null
        }
        if (barras.length != 44) return null

        return if (barras[0] == '8') {
            // Concessionária / convênio (luz, água, telefone, impostos)
            val valor = if (barras[2] == '6' || barras[2] == '8') barras.substring(4, 15).toLongOrNull() else null
            LeituraBoleto(linhaConvenio(barras), valor?.takeIf { it > 0 }, null, null)
        } else {
            val fator = barras.substring(5, 9).toIntOrNull() ?: 0
            val valor = barras.substring(9, 19).toLongOrNull() ?: 0
            LeituraBoleto(
                linha = linhaBanco(barras),
                valor = valor.takeIf { it > 0 },
                vencimento = if (fator == 0) null else dataFator(fator, hoje).toEpochDay(),
                banco = BANCOS[barras.substring(0, 3)],
            )
        }
    }

    /** O fator de vencimento recomeçou em 1000 no dia 22/02/2025; fica com a data mais perto de hoje. */
    private fun dataFator(fator: Int, hoje: LocalDate): LocalDate {
        val antiga = LocalDate.of(1997, 10, 7).plusDays(fator.toLong())
        val nova = LocalDate.of(2025, 2, 22).plusDays((fator - 1000).toLong())
        return if (abs(ChronoUnit.DAYS.between(hoje, antiga)) <= abs(ChronoUnit.DAYS.between(hoje, nova))) antiga else nova
    }

    private fun linhaBanco(b: String): String {
        val c1 = b.substring(0, 4) + b.substring(19, 24)
        val c2 = b.substring(24, 34)
        val c3 = b.substring(34, 44)
        return c1 + mod10(c1) + c2 + mod10(c2) + c3 + mod10(c3) + b[4] + b.substring(5, 19)
    }

    private fun linhaConvenio(b: String): String {
        val usaMod10 = b[2] == '6' || b[2] == '7'
        return b.chunked(11).joinToString("") { it + if (usaMod10) mod10(it) else mod11(it) }
    }

    fun mod10(s: String): Int {
        var soma = 0
        var peso = 2
        for (i in s.indices.reversed()) {
            var p = (s[i] - '0') * peso
            if (p > 9) p = p / 10 + p % 10
            soma += p
            peso = if (peso == 2) 1 else 2
        }
        return (10 - soma % 10) % 10
    }

    private fun mod11(s: String): Int {
        var soma = 0
        var peso = 2
        for (i in s.indices.reversed()) {
            soma += (s[i] - '0') * peso
            peso = if (peso == 9) 2 else peso + 1
        }
        val r = soma % 11
        return when (r) { 0, 1 -> 0; 10 -> 1; else -> 11 - r }
    }

    /** Linha digitável com espaços, só para mostrar na tela. */
    fun formatar(linha: String): String = when (linha.length) {
        47 -> "${linha.substring(0, 5)}.${linha.substring(5, 10)} ${linha.substring(10, 15)}.${linha.substring(15, 21)} " +
            "${linha.substring(21, 26)}.${linha.substring(26, 32)} ${linha[32]} ${linha.substring(33)}"
        48 -> linha.chunked(12).joinToString(" ")
        else -> linha
    }

    private val BANCOS = mapOf(
        "001" to "Banco do Brasil", "033" to "Santander", "104" to "Caixa", "237" to "Bradesco",
        "341" to "Itaú", "260" to "Nubank", "077" to "Inter", "756" to "Sicoob", "748" to "Sicredi",
        "336" to "C6 Bank", "212" to "Banco Original", "290" to "PagBank", "323" to "Mercado Pago",
        "380" to "PicPay", "403" to "Cora", "197" to "Stone", "070" to "BRB", "041" to "Banrisul",
        "004" to "Banco do Nordeste", "037" to "Banpará", "422" to "Safra", "655" to "Votorantim",
    )
}

data class LeituraPix(val valor: Long?, val recebedor: String?)

/** Pix copia e cola (BR Code): lê valor e nome de quem recebe. */
object Pix {
    fun eh(texto: String) = texto.trim().startsWith("000201")

    fun ler(texto: String): LeituraPix? {
        val t = texto.trim()
        if (!eh(t)) return null
        val campos = mutableMapOf<String, String>()
        var i = 0
        while (i + 4 <= t.length) {
            val id = t.substring(i, i + 2)
            val tam = t.substring(i + 2, i + 4).toIntOrNull() ?: break
            if (i + 4 + tam > t.length) break
            campos[id] = t.substring(i + 4, i + 4 + tam)
            i += 4 + tam
        }
        val valor = campos["54"]?.toBigDecimalOrNull()?.movePointRight(2)?.toLong()
        val nome = campos["59"]?.trim()?.takeIf { it.isNotEmpty() }
            ?.lowercase(BR)?.split(' ')?.joinToString(" ") { p -> p.replaceFirstChar { it.titlecase(BR) } }
        return LeituraPix(valor, nome)
    }
}

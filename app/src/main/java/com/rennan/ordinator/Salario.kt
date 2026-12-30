package com.rennan.ordinator

import org.json.JSONObject
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

/** Salário informado em Ajustes > Meu salário. Valores em centavos. */
data class Salario(
    val soLiquido: Boolean = false, // true = não sabe o bruto; [liquidoInformado] vale direto
    val bruto: Long = 0,
    val dependentes: Int = 0,
    val outros: Long = 0,           // plano de saúde, vale etc.
    val liquidoInformado: Long = 0, // digitado à mão (no modo bruto, corrige a conta do app)
    val dia: Int = 5,
) {
    val liquido: Long get() = if (soLiquido || liquidoInformado > 0) liquidoInformado else Descontos.calcular(bruto, dependentes, outros).liquido
    val cadastrado get() = liquido > 0

    fun json(): JSONObject = JSONObject().put("soLiquido", soLiquido).put("bruto", bruto).put("dependentes", dependentes)
        .put("outros", outros).put("liquidoInformado", liquidoInformado).put("dia", dia)

    companion object {
        fun de(o: JSONObject?) = if (o == null) Salario() else Salario(
            soLiquido = o.optBoolean("soLiquido"),
            bruto = o.optLong("bruto").coerceAtLeast(0),
            dependentes = o.optInt("dependentes").coerceIn(0, 20),
            outros = o.optLong("outros").coerceAtLeast(0),
            liquidoInformado = o.optLong("liquidoInformado").coerceAtLeast(0),
            dia = o.optInt("dia", 5).coerceIn(1, 31),
        )
    }
}

data class Contracheque(val bruto: Long, val inss: Long, val ir: Long, val outros: Long) {
    val liquido get() = (bruto - inss - ir - outros).coerceAtLeast(0)
}

/**
 * Descontos de quem tem carteira assinada (CLT). Tabelas de [ANO]; quando sair a portaria do INSS do ano
 * seguinte (costuma ser em janeiro), trocar as faixas aqui.
 * INSS 2026: faixas até 1.621,00 / 2.902,84 / 4.354,27 / 8.475,55 (teto).
 * IR: tabela mensal desde 05/2025 (Lei 15.191/2025) e redução da Lei 15.270/2025, desde 01/2026.
 */
object Descontos {
    const val ANO = 2026
    private val INSS = listOf(1621.00 to 0.075, 2902.84 to 0.09, 4354.27 to 0.12, 8475.55 to 0.14)
    private val IR = listOf( // até, alíquota, parcela a deduzir
        Triple(2428.80, 0.0, 0.0), Triple(2826.65, 0.075, 182.16), Triple(3751.05, 0.15, 394.16),
        Triple(4664.68, 0.225, 675.49), Triple(Double.MAX_VALUE, 0.275, 908.73),
    )
    private const val DEPENDENTE = 189.59
    private const val SIMPLIFICADO = 607.20

    fun inss(bruto: Long): Long {
        val b = bruto / 100.0
        var de = 0.0
        var total = 0.0
        for ((ate, aliquota) in INSS) {
            if (b > de) total += (min(b, ate) - de) * aliquota
            de = ate
        }
        return (total * 100).roundToLong()
    }

    fun ir(bruto: Long, inss: Long, dependentes: Int): Long {
        val b = bruto / 100.0
        // Vale o desconto maior: INSS + dependentes ou o simplificado.
        val base = b - max(inss / 100.0 + dependentes * DEPENDENTE, SIMPLIFICADO)
        val (_, aliquota, deduzir) = IR.first { base <= it.first }
        val imposto = max(0.0, base * aliquota - deduzir)
        val reducao = when {
            b <= 5000.0 -> imposto // até R$ 5 mil o imposto é zerado
            b <= 7350.0 -> 978.62 - 0.133145 * b
            else -> 0.0
        }
        return (max(0.0, imposto - max(0.0, reducao)) * 100).roundToLong()
    }

    fun calcular(bruto: Long, dependentes: Int, outros: Long): Contracheque {
        val inss = inss(bruto)
        return Contracheque(bruto, inss, ir(bruto, inss, dependentes), outros)
    }
}

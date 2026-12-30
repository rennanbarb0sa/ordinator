package com.rennan.ordinator

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

// ---------- Tipos ----------

/** Única (paga uma vez), Fixa (mesmo valor todo mês), Variável (valor muda todo mês) ou Parcelada. */
enum class Tipo(val rotulo: String) { UNICA("Única"), FIXA("Fixa"), VARIAVEL("Valor muda"), PARCELADA("Parcelada") }

enum class Forma { BOLETO, PIX, OUTRO }

/** Uma conta a pagar. Contas recorrentes são uma "série": cada mês é uma Conta com o mesmo [serie]. */
data class Conta(
    val id: String,
    val serie: String,
    val nome: String,
    val icone: String,
    val valor: Long,          // centavos
    val vencimento: Long,     // dia (epochDay)
    val dia: Int,             // dia do mês original (para repetir no mesmo dia)
    val tipo: Tipo,
    val parcela: Int = 0,
    val totalParcelas: Int = 0,
    val forma: Forma = Forma.OUTRO,
    val codigo: String = "",  // linha digitável do boleto ou Pix copia e cola
    val paga: Boolean = false,
    val pagaEm: Long = 0,
    val estimado: Boolean = false, // valor copiado do mês anterior, falta atualizar
    val adiadoAte: Long = 0,
    val comprovante: String = "", // arquivo em files/comprovantes (vazio = sem comprovante)
    val oculta: Boolean = false, // apagada "só esta" de uma conta que se repete (fica só para a série continuar)
) {
    val ultimaParcela get() = tipo == Tipo.PARCELADA && totalParcelas > 0 && parcela >= totalParcelas

    fun json() = JSONObject()
        .put("id", id).put("serie", serie).put("nome", nome).put("icone", icone)
        .put("valor", valor).put("vencimento", vencimento).put("dia", dia).put("tipo", tipo.name)
        .put("parcela", parcela).put("totalParcelas", totalParcelas).put("forma", forma.name)
        .put("codigo", codigo).put("paga", paga).put("pagaEm", pagaEm)
        .put("estimado", estimado).put("adiadoAte", adiadoAte).put("oculta", oculta).put("comprovante", comprovante)

    companion object {
        fun de(o: JSONObject) = Conta(
            id = o.getString("id"),
            serie = o.optString("serie", o.getString("id")),
            nome = o.optString("nome"),
            icone = o.optString("icone", "📄"),
            valor = o.optLong("valor"),
            vencimento = o.optLong("vencimento"),
            dia = o.optInt("dia", LocalDate.ofEpochDay(o.optLong("vencimento")).dayOfMonth),
            tipo = runCatching { Tipo.valueOf(o.optString("tipo")) }.getOrDefault(Tipo.UNICA),
            parcela = o.optInt("parcela"),
            totalParcelas = o.optInt("totalParcelas"),
            forma = runCatching { Forma.valueOf(o.optString("forma")) }.getOrDefault(Forma.OUTRO),
            codigo = o.optString("codigo"),
            paga = o.optBoolean("paga"),
            pagaEm = o.optLong("pagaEm"),
            estimado = o.optBoolean("estimado"),
            adiadoAte = o.optLong("adiadoAte"),
            oculta = o.optBoolean("oculta"),
            comprovante = o.optString("comprovante").takeIf { Comprovantes.nomeValido(it) } ?: "",
        )
    }
}

data class Pagamento(val valor: Long, val dia: Long, val comprovante: String = "")
data class Evento(val dia: Long, val texto: String)

/** Alguém que te deve. */
data class Cobranca(
    val id: String,
    val nome: String,
    val telefone: String,
    val descricao: String,
    val valor: Long,
    val vencimento: Long,
    val lembrarCada: Int = 3, // 0 = não lembrar depois de atrasado
    val criadaEm: Long,
    val parcelas: Int = 1,    // 4 = paga em 4x; [vencimento] é a 1ª e as outras vêm todo mês no mesmo dia
    val pagamentos: List<Pagamento> = emptyList(),
    val eventos: List<Evento> = emptyList(),
) {
    val pago get() = pagamentos.sumOf { it.valor }
    val falta get() = (valor - pago).coerceAtLeast(0)
    val quitada get() = pago >= valor
    val primeiroNome get() = nome.trim().substringBefore(' ')

    // ---------- Parcelas (1 = à vista) ----------
    val n get() = parcelas.coerceAtLeast(1)
    val parcelado get() = n > 1

    /** Valor de cada parcela; a última absorve os centavos que sobram da divisão. */
    fun valorDaParcela(i: Int): Long {
        val base = valor / n
        return if (i == n - 1) valor - base * (n - 1) else base
    }

    fun vencDaParcela(i: Int): Long = LocalDate.ofEpochDay(vencimento).plusMonths(i.toLong()).toEpochDay()

    /** Soma das parcelas 0..i. */
    fun acumulado(i: Int): Long = (0..i).sumOf { valorDaParcela(it) }

    /** Os pagamentos vão quitando as parcelas em ordem. */
    fun parcelaPaga(i: Int) = pago >= acumulado(i)

    /** Primeira parcela ainda não quitada (null = tudo pago). */
    val proxima: Int? get() = (0 until n).firstOrNull { !parcelaPaga(it) }

    /** Vencimento que vale agora: o da próxima parcela em aberto. */
    val vencAtual: Long get() = vencDaParcela(proxima ?: (n - 1))

    /** Quanto já deveria ter sido pago até [dia] e ainda não foi. */
    fun devido(dia: Long): Long =
        ((0 until n).filter { vencDaParcela(it) <= dia }.sumOf { valorDaParcela(it) } - pago).coerceAtLeast(0)

    /** Valor para cobrar agora: o que está atrasado ou, se nada atrasou, o que falta da próxima parcela. */
    fun aCobrar(dia: Long): Long = devido(dia).takeIf { it > 0 } ?: proxima?.let { acumulado(it) - pago } ?: 0

    /** "parcela 2/4" (ou "parcelas 2 e 3/4" quando mais de uma atrasou). */
    fun rotuloParcela(dia: Long): String {
        val p = proxima ?: return ""
        if (!parcelado) return ""
        val atrasadas = (p until n).filter { vencDaParcela(it) <= dia }
        return if (atrasadas.size > 1) "parcelas ${atrasadas.joinToString(", ") { "${it + 1}" }}/$n" else "parcela ${p + 1}/$n"
    }

    fun json(): JSONObject {
        val pg = JSONArray().apply { pagamentos.forEach { put(JSONObject().put("valor", it.valor).put("dia", it.dia).put("comprovante", it.comprovante)) } }
        val ev = JSONArray().apply { eventos.forEach { put(JSONObject().put("dia", it.dia).put("texto", it.texto)) } }
        return JSONObject()
            .put("id", id).put("nome", nome).put("telefone", telefone).put("descricao", descricao)
            .put("valor", valor).put("vencimento", vencimento).put("lembrarCada", lembrarCada)
            .put("criadaEm", criadaEm).put("parcelas", parcelas).put("pagamentos", pg).put("eventos", ev)
    }

    companion object {
        fun de(o: JSONObject): Cobranca {
            val pg = o.optJSONArray("pagamentos") ?: JSONArray()
            val ev = o.optJSONArray("eventos") ?: JSONArray()
            return Cobranca(
                id = o.getString("id"),
                nome = o.optString("nome"),
                telefone = o.optString("telefone"),
                descricao = o.optString("descricao"),
                valor = o.optLong("valor"),
                vencimento = o.optLong("vencimento"),
                lembrarCada = o.optInt("lembrarCada", 3),
                criadaEm = o.optLong("criadaEm"),
                parcelas = o.optInt("parcelas", 1),
                pagamentos = (0 until pg.length()).map { pg.getJSONObject(it).let { p -> Pagamento(p.optLong("valor"), p.optLong("dia"), p.optString("comprovante").takeIf { Comprovantes.nomeValido(it) } ?: "") } },
                eventos = (0 until ev.length()).map { ev.getJSONObject(it).let { e -> Evento(e.optLong("dia"), e.optString("texto")) } },
            )
        }
    }
}

/** Empresa que manda conta por e-mail/WhatsApp; quando a notificação dela chega, o app avisa. */
data class Fonte(
    val id: String,
    val nome: String,
    val icone: String,
    val palavras: List<String>, // procuradas (sem maiúsculas) no título/texto da notificação
    val serie: String = "",     // conta que ela atualiza ("" = o app adivinha pelo nome)
    val ativa: Boolean = true,
) {
    fun json() = JSONObject().put("id", id).put("nome", nome).put("icone", icone)
        .put("palavras", JSONArray(palavras)).put("serie", serie).put("ativa", ativa)

    companion object {
        fun de(o: JSONObject): Fonte {
            val p = o.optJSONArray("palavras") ?: JSONArray()
            return Fonte(
                id = o.getString("id"), nome = o.optString("nome"), icone = o.optString("icone", "📄"),
                palavras = (0 until p.length()).map { p.getString(it) },
                serie = o.optString("serie"), ativa = o.optBoolean("ativa", true),
            )
        }

        val PADRAO = listOf(
            Fonte("equatorial", "Equatorial Energia", "⚡", listOf("equatorial")),
            Fonte("caesa", "Caesa (água)", "💧", listOf("caesa")),
        )
    }
}

/** Ajustes > Aparência. */
enum class TemaApp(val rotulo: String) { CLARO("Claro"), ESCURO("Escuro"), SISTEMA("Igual ao celular") }

data class Ajustes(
    val nome: String = "",
    val chavePix: String = "",
    val horaAviso: Int = 8,
    val diasAntes: Int = 5,
    val avisarNoDia: Boolean = false,
    val atualizarSozinho: Boolean = true,
    val bloqueio: Boolean = false,
    val avisoContas: Boolean = false,
    val fontes: List<Fonte> = Fonte.PADRAO,
    val tema: TemaApp = TemaApp.SISTEMA,
    val widgetValores: Boolean = false, // com o bloqueio ligado, o widget só mostra nomes e valores se isto for true
    val salario: Salario = Salario(),
) {
    val mostrarNoWidget get() = !bloqueio || widgetValores

    fun json() = JSONObject().put("nome", nome).put("chavePix", chavePix).put("horaAviso", horaAviso)
        .put("diasAntes", diasAntes).put("avisarNoDia", avisarNoDia).put("atualizarSozinho", atualizarSozinho).put("bloqueio", bloqueio)
        .put("avisoContas", avisoContas).put("fontes", JSONArray().apply { fontes.forEach { put(it.json()) } })
        .put("tema", tema.name).put("widgetValores", widgetValores).put("salario", salario.json())

    companion object {
        fun de(o: JSONObject?) = if (o == null) Ajustes() else Ajustes(
            nome = o.optString("nome"),
            chavePix = o.optString("chavePix"),
            horaAviso = o.optInt("horaAviso", 8),
            diasAntes = o.optInt("diasAntes", 5),
            avisarNoDia = o.optBoolean("avisarNoDia", false),
            atualizarSozinho = o.optBoolean("atualizarSozinho", true),
            bloqueio = o.optBoolean("bloqueio", false),
            avisoContas = o.optBoolean("avisoContas", false),
            fontes = o.optJSONArray("fontes")?.let { a -> (0 until a.length()).map { Fonte.de(a.getJSONObject(it)) } } ?: Fonte.PADRAO,
            tema = runCatching { TemaApp.valueOf(o.optString("tema")) }.getOrDefault(TemaApp.SISTEMA),
            widgetValores = o.optBoolean("widgetValores", false),
            salario = Salario.de(o.optJSONObject("salario")),
        )
    }
}

// ---------- Formatos ----------

val BR: Locale = Locale.forLanguageTag("pt-BR")

fun novoId(): String = UUID.randomUUID().toString()

fun hoje(): Long = LocalDate.now().toEpochDay()

fun dinheiro(centavos: Long): String = "R$ " + String.format(BR, "%,.2f", centavos / 100.0)

/** Aceita "1230,50", "1.230,50", "R$ 1.230,50" ou "1230.50". */
fun lerDinheiro(texto: String): Long? {
    var t = texto.replace("R$", "").replace(" ", "").replace(" ", "").trim()
    if (t.isEmpty()) return null
    if (t.contains(',')) t = t.replace(".", "").replace(',', '.')
    val v = t.toBigDecimalOrNull() ?: return null
    return v.movePointRight(2).setScale(0, java.math.RoundingMode.HALF_UP).toLong()
}

/** Valor para mostrar num campo de texto: 123050 -> "1230,50". */
fun valorCampo(centavos: Long): String = if (centavos <= 0) "" else String.format(BR, "%.2f", centavos / 100.0)

fun ddmm(dia: Long): String = LocalDate.ofEpochDay(dia).format(DateTimeFormatter.ofPattern("dd/MM"))
fun ddmmaaaa(dia: Long): String = LocalDate.ofEpochDay(dia).format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))

fun diaSemana(dia: Long): String =
    LocalDate.ofEpochDay(dia).format(DateTimeFormatter.ofPattern("EEEE", BR)).substringBefore('-')

fun dias(n: Long): String = if (n == 1L) "1 dia" else "$n dias"

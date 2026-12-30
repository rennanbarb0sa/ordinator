package com.rennan.ordinator

import android.content.Context
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate
import java.time.YearMonth

/** Tudo o que o dados.json guarda. */
data class Conteudo(val contas: List<Conta>, val cobrancas: List<Cobranca>, val ajustes: Ajustes) {
    /** Nomes dos arquivos de comprovante usados pelas contas e pelos pagamentos. */
    fun comprovantes(): Set<String> =
        (contas.map { it.comprovante } + cobrancas.flatMap { c -> c.pagamentos.map { it.comprovante } }).filter { it.isNotBlank() }.toSet()
}

/**
 * Tudo fica salvo só no celular, num arquivo do próprio app (dados.json).
 * Nada vai para a internet.
 */
object Dados {
    private var arquivo: File? = null
    private var app: Context? = null

    private val _contas = MutableStateFlow<List<Conta>>(emptyList())
    /** Todas, inclusive as ocultas (use [visiveis] para mostrar e avisar). */
    val contas: StateFlow<List<Conta>> = _contas
    fun visiveis(lista: List<Conta>) = lista.filterNot { it.oculta }

    private val _cobrancas = MutableStateFlow<List<Cobranca>>(emptyList())
    val cobrancas: StateFlow<List<Cobranca>> = _cobrancas

    private val _ajustes = MutableStateFlow(Ajustes())
    val ajustes: StateFlow<Ajustes> = _ajustes

    /** Versão do formato do arquivo; sobe quando o formato muda (para migrar em vez de falhar). */
    private const val VERSAO = 1

    /** Cópias diárias da última versão boa: dados.1.json (mais nova) a dados.3.json. */
    private const val COPIAS = 3

    /** Mensagem para mostrar uma vez ao abrir (ex.: dados recuperados de uma cópia). */
    @Volatile var aviso: String? = null

    private fun copia(n: Int) = File(arquivo!!.parentFile, "dados.$n.json")

    /** Interpreta o texto do dados.json. Lança exceção se estiver ilegível. */
    fun ler(texto: String): Conteudo {
        val o = JSONObject(texto)
        val c = o.optJSONArray("contas") ?: JSONArray()
        val p = o.optJSONArray("cobrancas") ?: JSONArray()
        return Conteudo(
            contas = (0 until c.length()).map { Conta.de(c.getJSONObject(it)) },
            cobrancas = (0 until p.length()).map { Cobranca.de(p.getJSONObject(it)) },
            ajustes = Ajustes.de(o.optJSONObject("ajustes")),
        )
    }

    private fun usar(d: Conteudo) {
        _contas.value = d.contas
        _cobrancas.value = d.cobrancas
        _ajustes.value = d.ajustes
    }

    /** Lê um arquivo de dados para memória. Só troca o que está em memória depois de ler tudo sem erro. */
    private fun carregar(f: File) = usar(ler(f.readText()))

    /** O conteúdo atual, no formato do dados.json (para o backup). */
    @Synchronized
    fun exportar(): String = JSONObject()
        .put("versao", VERSAO)
        .put("contas", JSONArray().apply { _contas.value.forEach { put(it.json()) } })
        .put("cobrancas", JSONArray().apply { _cobrancas.value.forEach { put(it.json()) } })
        .put("ajustes", _ajustes.value.json())
        .toString()

    /** Nenhuma conta nem cobrança cadastrada. */
    fun vazio() = _contas.value.isEmpty() && _cobrancas.value.isEmpty()

    /** Troca tudo pelo conteúdo de um backup. O bloqueio com digital e os valores no widget continuam como estão neste celular. */
    @Synchronized
    fun substituir(d: Conteudo) {
        val antes = Conteudo(_contas.value, _cobrancas.value, _ajustes.value)
        usar(d.copy(ajustes = d.ajustes.copy(bloqueio = antes.ajustes.bloqueio, widgetValores = antes.ajustes.widgetValores)))
        try {
            salvar()
        } catch (e: Exception) {
            usar(antes)
            throw e
        }
        serieAlvo = null
        atualizarRecorrentes()
    }

    @Synchronized
    fun iniciar(ctx: Context) {
        if (arquivo != null) return
        val f = File(ctx.applicationContext.filesDir, "dados.json")
        arquivo = f
        app = ctx.applicationContext
        if (f.exists()) {
            val ok = runCatching { carregar(f) }.onFailure { Log.e("Ordinator", "Falha ao ler dados", it) }.isSuccess
            if (!ok) {
                // NUNCA gravar por cima de um arquivo que não deu para ler: guarda ele à parte
                // e tenta as cópias de segurança, da mais nova para a mais antiga.
                val guardado = File(f.parentFile, "dados.ilegivel.${System.currentTimeMillis()}.json")
                f.renameTo(guardado)
                val boa = (1..COPIAS).map { copia(it) }.firstOrNull { c ->
                    c.exists() && runCatching { carregar(c) }.isSuccess
                }
                aviso = if (boa != null) {
                    val dia = java.text.SimpleDateFormat("dd/MM 'às' HH:mm", BR).format(java.util.Date(boa.lastModified()))
                    "Não consegui ler seus dados e recuperei a cópia de segurança de $dia. O arquivo com problema foi guardado à parte."
                } else {
                    "Não consegui ler seus dados e não havia cópia de segurança. O arquivo com problema foi guardado à parte, nada foi apagado."
                }
                if (boa != null) salvar()
            }
        }
        atualizarRecorrentes()
    }

    @Synchronized
    private fun salvar() {
        val f = arquivo ?: return
        val texto = exportar()
        // Uma vez por dia, antes de gravar, guarda a versão atual como cópia de segurança (até 3 dias).
        runCatching {
            if (f.exists()) {
                val c1 = copia(1)
                val hojeMs = java.time.LocalDate.now().atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
                if (!c1.exists() || c1.lastModified() < hojeMs) {
                    for (n in COPIAS downTo 2) {
                        val de = copia(n - 1)
                        if (de.exists()) de.copyTo(copia(n), overwrite = true).setLastModified(de.lastModified())
                    }
                    f.copyTo(c1, overwrite = true)
                }
            }
        }.onFailure { Log.e("Ordinator", "Falha ao fazer cópia de segurança", it) }
        // Grava num temporário e troca: se o celular desligar no meio, o arquivo antigo continua inteiro.
        val tmp = File(f.parentFile, "dados.tmp")
        tmp.writeText(texto)
        if (!tmp.renameTo(f)) {
            f.writeText(texto)
            tmp.delete()
        }
        app?.let { Widgets.pedirAtualizacao(it) }
    }

    // ---------- Contas ----------

    fun conta(id: String) = _contas.value.firstOrNull { it.id == id }

    @Synchronized
    fun salvarConta(c: Conta) {
        val lista = _contas.value.toMutableList()
        val i = lista.indexOfFirst { it.id == c.id }
        if (i >= 0) lista[i] = c else lista += c
        _contas.value = lista
        atualizarRecorrentes()
        salvar()
    }

    @Synchronized
    fun marcarPaga(id: String, paga: Boolean) {
        val c = conta(id) ?: return
        salvarConta(c.copy(paga = paga, pagaEm = if (paga) hoje() else 0, adiadoAte = 0))
    }

    @Synchronized
    fun adiar(id: String) {
        val c = conta(id) ?: return
        salvarConta(c.copy(adiadoAte = hoje() + 1))
    }

    /** Apaga esta conta; com [proximas], apaga também as que vêm depois na mesma série e para de repetir. */
    @Synchronized
    fun apagarConta(id: String, proximas: Boolean) {
        val c = conta(id) ?: return
        if (!proximas && c.tipo != Tipo.UNICA) {
            // Some da tela, mas continua marcando o mês para a série não recriar esta conta.
            salvarConta(c.copy(oculta = true, paga = true, pagaEm = c.vencimento))
            return
        }
        var lista = _contas.value.filterNot { it.id == id }
        if (proximas) {
            lista = lista.filterNot { it.serie == c.serie && it.vencimento >= c.vencimento }
            // As anteriores continuam no histórico, mas viram "única" para não gerar mais meses.
            lista = lista.map { if (it.serie == c.serie) it.copy(tipo = Tipo.UNICA) else it }
        }
        _contas.value = lista
        salvar()
    }

    /**
     * Contas recorrentes: quando a do mês é paga ou chega o vencimento, cria a do mês seguinte
     * (mesmo dia). Parcelada para na última parcela. "Valor muda" copia o valor anterior como estimado.
     */
    @Synchronized
    fun atualizarRecorrentes() {
        val h = hoje()
        val lista = _contas.value.toMutableList()
        var mudou = false
        lista.filter { it.tipo != Tipo.UNICA }.groupBy { it.serie }.forEach { (_, itens) ->
            var ultima = itens.maxBy { it.vencimento }
            var limite = 0
            while (limite++ < 24 && (ultima.paga || h >= ultima.vencimento) && !ultima.ultimaParcela) {
                val mes = YearMonth.from(LocalDate.ofEpochDay(ultima.vencimento)).plusMonths(1)
                val venc = mes.atDay(ultima.dia.coerceIn(1, mes.lengthOfMonth())).toEpochDay()
                val nova = ultima.copy(
                    id = novoId(),
                    vencimento = venc,
                    parcela = if (ultima.tipo == Tipo.PARCELADA) ultima.parcela + 1 else 0,
                    paga = false,
                    pagaEm = 0,
                    estimado = ultima.tipo == Tipo.VARIAVEL,
                    adiadoAte = 0,
                    oculta = false,
                    comprovante = "",
                    // Boleto muda todo mês; Pix fixo (chave do recebedor) pode continuar o mesmo.
                    codigo = if (ultima.tipo == Tipo.FIXA && ultima.forma == Forma.PIX) ultima.codigo else "",
                )
                lista += nova
                ultima = nova
                mudou = true
            }
        }
        if (mudou) {
            _contas.value = lista
            salvar()
        }
    }

    // ---------- Faturas que chegam ----------

    /** Série marcada pelo aviso "Chegou sua conta nova": o próximo PDF compartilhado vai para ela. */
    @Volatile var serieAlvo: String? = null

    /** Contas que se repetem (uma por série), para escolher qual conta uma empresa atualiza. */
    fun series(): List<Conta> = visiveis(_contas.value).filter { it.tipo != Tipo.UNICA }
        .groupBy { it.serie }.map { (_, l) -> l.maxBy { it.vencimento } }.sortedBy { it.nome }

    /** Conta que a empresa atualiza: a escolhida, ou uma adivinhada pelo nome (luz/energia, água...). */
    fun serieDaFonte(f: Fonte): String? {
        if (f.serie.isNotBlank() && series().any { it.serie == f.serie }) return f.serie
        val dicas = f.palavras + when (f.icone) {
            "⚡" -> listOf("luz", "energia", "equatorial")
            "💧" -> listOf("água", "agua", "caesa")
            "📶" -> listOf("internet", "wifi", "fibra")
            else -> emptyList()
        }
        return series().firstOrNull { c -> dicas.any { c.nome.lowercase(BR).contains(it) } }?.serie
    }

    /** A conta em aberto de uma série (a mais antiga ainda não paga). */
    fun abertaDaSerie(serie: String): Conta? =
        visiveis(_contas.value).filter { it.serie == serie && !it.paga }.minByOrNull { it.vencimento }

    /**
     * Põe na conta o que foi lido da fatura (boleto ou Pix): valor exato, vencimento (quando o boleto traz)
     * e o código para pagar. Retorna a conta atualizada, ou null se o código não for boleto nem Pix.
     */
    @Synchronized
    fun aplicarFatura(id: String, bruto: String): Conta? {
        val c = conta(id) ?: return null
        val t = bruto.trim()
        val nova = Pix.ler(t)?.let { p ->
            c.copy(forma = Forma.PIX, codigo = t, valor = p.valor ?: c.valor, estimado = if (p.valor != null) false else c.estimado)
        } ?: Boleto.ler(t)?.let { b ->
            c.copy(
                forma = Forma.BOLETO, codigo = b.linha, valor = b.valor ?: c.valor,
                vencimento = b.vencimento ?: c.vencimento, estimado = if (b.valor != null) false else c.estimado,
            )
        } ?: return null
        salvarConta(nova)
        return nova
    }

    // ---------- Cobranças ----------

    fun cobranca(id: String) = _cobrancas.value.firstOrNull { it.id == id }

    @Synchronized
    fun salvarCobranca(c: Cobranca) {
        val lista = _cobrancas.value.toMutableList()
        val i = lista.indexOfFirst { it.id == c.id }
        if (i >= 0) lista[i] = c else lista += c
        _cobrancas.value = lista
        salvar()
    }

    @Synchronized
    fun apagarCobranca(id: String) {
        _cobrancas.value = _cobrancas.value.filterNot { it.id == id }
        salvar()
    }

    @Synchronized
    fun registrarPagamento(id: String, valor: Long, comprovante: String = "") {
        val c = cobranca(id) ?: return
        salvarCobranca(c.copy(pagamentos = c.pagamentos + Pagamento(valor, hoje(), comprovante)))
    }

    /** Marca a conta como paga (se ainda não estava) e guarda o comprovante nela. */
    @Synchronized
    fun anexarComprovante(id: String, arquivo: String) {
        val c = conta(id) ?: return
        salvarConta(c.copy(comprovante = arquivo, paga = true, pagaEm = if (c.paga) c.pagaEm else hoje(), adiadoAte = 0))
    }

    /** Pagamentos anteriores da mesma série (para ver os comprovantes de outros meses). */
    fun pagasDaSerie(c: Conta): List<Conta> =
        visiveis(_contas.value).filter { it.serie == c.serie && it.paga && it.id != c.id }.sortedByDescending { it.vencimento }

    @Synchronized
    fun registrarEvento(id: String, texto: String) {
        val c = cobranca(id) ?: return
        salvarCobranca(c.copy(eventos = c.eventos + Evento(hoje(), texto)))
    }

    // ---------- Ajustes ----------

    @Synchronized
    fun salvarAjustes(a: Ajustes) {
        _ajustes.value = a
        salvar()
    }
}

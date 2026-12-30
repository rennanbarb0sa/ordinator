package com.rennan.ordinator

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** O que tem dentro de um backup (para mostrar antes de restaurar). */
data class ResumoBackup(
    val nome: String,
    val contas: Int,
    val cobrancas: Int,
    val comprovantes: Int,
    val feitoEm: Long, // milissegundos
    val tamanho: Long,
)

/** Backup já copiado para a pasta temporária do app e conferido, pronto para restaurar. */
class PreviaBackup internal constructor(val resumo: ResumoBackup, internal val arquivo: File, internal val dados: Conteudo)

/** Backup automático: para onde vai, quando foi o último e o último erro. */
data class EstadoAuto(
    val ligado: Boolean = false,
    val destino: String = "",
    val rotulo: String = "",
    val pasta: Boolean = true, // false = um arquivo só (Google Drive)
    val ultimo: Long = 0,      // milissegundos
    val erro: String = "",
) {
    /** Dia (epochDay) do próximo backup; null se ainda não houve nenhum. */
    val proximo: Long? get() = if (ultimo == 0L) null else Backup.diaDe(ultimo) + 7
}

/**
 * Backup num arquivo .ordinator: um zip com
 *   manifesto.json      (versão do formato, data e quantidades)
 *   dados.json          (contas, cobranças e ajustes)
 *   comprovantes/…      (fotos e PDFs)
 */
object Backup {
    private const val FORMATO = 1
    private const val MIME = "application/octet-stream"
    private const val PREFIXO_AUTO = "Ordinator-auto-"
    private const val EXT = ".ordinator"
    private const val GUARDAR = 4
    private const val LIMITE_DADOS = 64L * 1024 * 1024
    private const val LIMITE_TOTAL = 4L * 1024 * 1024 * 1024
    private const val DRIVE = "com.google.android.apps.docs.storage"

    /** Mensagem que pode ser mostrada na tela. */
    class Falha(mensagem: String) : IOException(mensagem)

    private val trava = Mutex()

    fun nomeManual() = "Ordinator-${LocalDate.now()}$EXT"
    fun diaDe(ms: Long): Long = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay()
    fun tamanho(bytes: Long): String =
        if (bytes < 1024 * 1024) "${(bytes + 1023) / 1024} KB" else String.format(BR, "%.1f MB", bytes / 1048576.0)

    // ---------- Criar ----------

    /** Monta o backup em [destino] e confere lendo de volta. */
    private fun criar(ctx: Context, destino: File, nome: String): ResumoBackup {
        val texto = Dados.exportar()
        val dados = Dados.ler(texto)
        val fotos = dados.comprovantes().map { Comprovantes.arquivo(ctx, it) }.filter { it.isFile }
        val agora = System.currentTimeMillis()
        val manifesto = JSONObject()
            .put("app", "ordinator").put("formato", FORMATO).put("versaoApp", BuildConfig.VERSION_NAME)
            .put("feitoEm", agora).put("comprovantes", fotos.size)
        destino.parentFile?.mkdirs()
        ZipOutputStream(destino.outputStream().buffered()).use { zip ->
            fun texto(nomeEntrada: String, t: String) {
                zip.putNextEntry(ZipEntry(nomeEntrada))
                zip.write(t.toByteArray())
                zip.closeEntry()
            }
            texto("manifesto.json", manifesto.toString())
            texto("dados.json", texto)
            for (f in fotos) {
                zip.putNextEntry(ZipEntry("comprovantes/${f.name}"))
                f.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
        return conferir(destino, nome).resumo
    }

    // ---------- Ler ----------

    /** Passa por todo o zip. [aoAchar] recebe cada comprovante. */
    private fun percorrer(arquivo: File, aoAchar: (String, InputStream) -> Unit): Pair<String?, String?> {
        var manifesto: String? = null
        var dados: String? = null
        ZipInputStream(arquivo.inputStream().buffered()).use { zip ->
            while (true) {
                val e = zip.nextEntry ?: break
                when {
                    e.name == "manifesto.json" -> manifesto = zip.textoLimitado()
                    e.name == "dados.json" -> dados = zip.textoLimitado()
                    e.name.startsWith("comprovantes/") -> {
                        val nome = e.name.removePrefix("comprovantes/")
                        // Só nomes simples: nada de "../" escrevendo fora da pasta.
                        if (Comprovantes.nomeValido(nome)) aoAchar(nome, zip)
                    }
                }
            }
        }
        return manifesto to dados
    }

    private fun InputStream.textoLimitado(): String {
        val saida = java.io.ByteArrayOutputStream()
        copiarLimitado(saida, LIMITE_DADOS)
        return saida.toString("UTF-8")
    }

    private fun InputStream.copiarLimitado(saida: OutputStream, limite: Long): Long {
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val n = read(buffer)
            if (n < 0) return total
            total += n
            if (total > limite) throw Falha("Esse arquivo é grande demais para ser um backup do Ordinator.")
            saida.write(buffer, 0, n)
        }
    }

    private object Nada : OutputStream() {
        override fun write(b: Int) = Unit
        override fun write(b: ByteArray, off: Int, len: Int) = Unit
    }

    private fun conferir(arquivo: File, nome: String): PreviaBackup {
        val invalido = "Esse arquivo não é um backup do Ordinator ou está danificado."
        val achados = mutableSetOf<String>()
        var total = 0L
        try {
            // Ler cada comprovante até o fim confere o CRC do zip.
            val (m, d) = percorrer(arquivo) { n, e ->
                total += e.copiarLimitado(Nada, LIMITE_TOTAL - total)
                achados += n
            }
            if (m == null || d == null) throw Falha(invalido)
            val manifesto = JSONObject(m)
            if (manifesto.optString("app") != "ordinator") throw Falha(invalido)
            if (manifesto.optInt("formato") > FORMATO) {
                throw Falha("Esse backup foi feito numa versão mais nova do Ordinator. Atualize o app e tente de novo.")
            }
            if (achados.size < manifesto.optInt("comprovantes")) throw Falha(invalido)
            val dados = Dados.ler(d)
            return PreviaBackup(
                ResumoBackup(
                    nome, Dados.visiveis(dados.contas).size, dados.cobrancas.size, achados.size,
                    manifesto.optLong("feitoEm"), arquivo.length(),
                ),
                arquivo, dados,
            )
        } catch (e: Falha) {
            throw e
        } catch (e: Exception) {
            Log.w("Ordinator", "Backup inválido", e)
            throw Falha(invalido)
        }
    }

    // ---------- Exportar / importar ----------

    private fun temporario(ctx: Context, nome: String) = File(ctx.cacheDir, "backup").apply { mkdirs() }.let { File(it, nome) }

    /** "Exportar tudo": grava o backup no arquivo escolhido. Lança [Falha] com a mensagem para a tela. */
    suspend fun exportar(ctx: Context, destino: Uri): ResumoBackup = withContext(Dispatchers.IO) {
        trava.withLock {
            val tmp = temporario(ctx, "exportar$EXT")
            try {
                val r = criar(ctx, tmp, nomeDe(ctx, destino) ?: nomeManual())
                try {
                    gravar(ctx, tmp, destino)
                } catch (e: Exception) {
                    // Não deixa para trás um arquivo pela metade com cara de backup.
                    runCatching { DocumentsContract.deleteDocument(ctx.contentResolver, destino) }
                    throw e
                }
                r
            } catch (e: Exception) {
                Log.e("Ordinator", "Falha ao exportar", e)
                throw Falha("Não consegui salvar o backup. Confira o espaço livre e tente de novo.")
            } finally {
                tmp.delete()
            }
        }
    }

    /** Copia o arquivo escolhido para dentro do app e confere. Não muda nada nos dados. */
    suspend fun abrir(ctx: Context, origem: Uri): PreviaBackup = withContext(Dispatchers.IO) {
        val tmp = temporario(ctx, "importar$EXT")
        try {
            val entrada = ctx.contentResolver.openInputStream(origem) ?: throw IOException("sem conteúdo")
            entrada.use { e -> tmp.outputStream().use { e.copiarLimitado(it, LIMITE_TOTAL) } }
        } catch (e: Falha) {
            throw e
        } catch (e: Exception) {
            Log.w("Ordinator", "Falha ao abrir backup", e)
            throw Falha("Não consegui abrir esse arquivo. Se ele está no Drive, confira a internet.")
        }
        conferir(tmp, nomeDe(ctx, origem) ?: "backup$EXT")
    }

    /** Cópia do que estava no app antes da última restauração. */
    fun copiaAnterior(ctx: Context) = File(File(ctx.filesDir, "copias"), "antes-de-restaurar$EXT")

    suspend fun abrirCopiaAnterior(ctx: Context): PreviaBackup = withContext(Dispatchers.IO) {
        val tmp = temporario(ctx, "importar$EXT")
        try {
            copiaAnterior(ctx).copyTo(tmp, overwrite = true)
        } catch (e: Exception) {
            throw Falha("Não consegui abrir a cópia.")
        }
        conferir(tmp, "Cópia de antes da restauração")
    }

    /** Troca os dados do app pelos do backup, guardando antes uma cópia do que existe hoje. */
    suspend fun restaurar(ctx: Context, p: PreviaBackup) = withContext(Dispatchers.IO) {
        trava.withLock {
            try {
                if (!Dados.vazio()) {
                    val alvo = copiaAnterior(ctx)
                    val novo = File(alvo.parentFile, "nova.tmp")
                    criar(ctx, novo, alvo.name)
                    if (!novo.renameTo(alvo)) throw IOException("não troquei a cópia anterior")
                }
                percorrer(p.arquivo) { nome, entrada ->
                    val alvo = Comprovantes.arquivo(ctx, nome)
                    val tmp = File(alvo.parentFile, "$nome.tmp")
                    tmp.outputStream().use { entrada.copyTo(it) }
                    if (!tmp.renameTo(alvo)) throw IOException("não gravei $nome")
                }
                Dados.substituir(p.dados)
            } catch (e: Exception) {
                Log.e("Ordinator", "Falha ao restaurar", e)
                throw Falha("Não consegui restaurar. Seus dados atuais continuam como estavam.")
            } finally {
                p.arquivo.delete()
            }
        }
        // Avisos antigos apontam para contas que podem não existir mais.
        Avisos.limpar(ctx)
        Avisos.agendar(ctx)
    }

    // ---------- Automático ----------

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("backup", Context.MODE_PRIVATE)

    // Fica fora do dados.json: a pasta escolhida só vale neste celular e não deve ir junto no backup.
    private val _auto = MutableStateFlow<EstadoAuto?>(null)

    fun auto(ctx: Context): StateFlow<EstadoAuto?> {
        if (_auto.value == null) _auto.value = lerEstado(ctx)
        return _auto
    }

    private fun lerEstado(ctx: Context) = prefs(ctx).run {
        EstadoAuto(
            getBoolean("ligado", false), getString("destino", "")!!, getString("rotulo", "")!!,
            getBoolean("pasta", true), getLong("ultimo", 0), getString("erro", "")!!,
        )
    }

    private fun gravarEstado(ctx: Context, e: EstadoAuto) {
        prefs(ctx).edit().putBoolean("ligado", e.ligado).putString("destino", e.destino).putString("rotulo", e.rotulo)
            .putBoolean("pasta", e.pasta).putLong("ultimo", e.ultimo).putString("erro", e.erro).commit()
        _auto.value = e
    }

    private const val LER_E_GRAVAR = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION

    /** Guarda o destino escolhido, liga o automático e já faz o primeiro backup. */
    suspend fun escolherDestino(ctx: Context, uri: Uri, pasta: Boolean): Boolean {
        val pronto = withContext(Dispatchers.IO) {
            trava.withLock {
                val antigo = lerEstado(ctx)
                try {
                    ctx.contentResolver.takePersistableUriPermission(uri, LER_E_GRAVAR)
                } catch (e: SecurityException) {
                    Log.w("Ordinator", "Destino sem permissão permanente", e)
                    return@withLock false
                }
                if (antigo.destino.isNotBlank() && antigo.destino != uri.toString()) {
                    runCatching { ctx.contentResolver.releasePersistableUriPermission(Uri.parse(antigo.destino), LER_E_GRAVAR) }
                }
                gravarEstado(ctx, EstadoAuto(true, uri.toString(), rotulo(ctx, uri, pasta), pasta))
                true
            }
        }
        if (pronto) executarAuto(ctx, forcar = true)
        return pronto
    }

    suspend fun ligarAuto(ctx: Context, ligado: Boolean) {
        withContext(Dispatchers.IO) { trava.withLock { gravarEstado(ctx, lerEstado(ctx).copy(ligado = ligado, erro = "")) } }
        if (ligado) executarAuto(ctx)
    }

    /**
     * Faz o backup da semana, se já passaram 7 dias do último. Se falhar, tenta de novo no dia seguinte
     * (ou ao abrir o app). Retorna false só quando tentou e não conseguiu.
     */
    suspend fun executarAuto(ctx: Context, forcar: Boolean = false): Boolean = withContext(Dispatchers.IO) {
        trava.withLock {
            val e = lerEstado(ctx)
            if (!e.ligado || e.destino.isBlank()) return@withLock true
            if (!forcar && e.proximo.let { it != null && hoje() < it }) return@withLock true
            // App vazio (recém-instalado): não grava por cima de backups bons de outra instalação.
            if (Dados.vazio()) return@withLock true
            val tmp = temporario(ctx, "auto$EXT")
            try {
                val nome = "$PREFIXO_AUTO${LocalDate.now()}$EXT"
                criar(ctx, tmp, nome)
                val uri = Uri.parse(e.destino)
                if (e.pasta) gravarNaPasta(ctx, tmp, uri, nome) else gravar(ctx, tmp, uri)
                gravarEstado(ctx, e.copy(ultimo = System.currentTimeMillis(), erro = ""))
                true
            } catch (x: Exception) {
                Log.e("Ordinator", "Falha no backup automático", x)
                gravarEstado(ctx, e.copy(erro = if (e.pasta) "Não consegui gravar na pasta. Escolha de novo." else "Não consegui gravar no arquivo. Escolha de novo."))
                false
            } finally {
                tmp.delete()
            }
        }
    }

    private fun gravarNaPasta(ctx: Context, origem: File, pasta: Uri, nome: String) {
        val cr = ctx.contentResolver
        val id = DocumentsContract.getTreeDocumentId(pasta)
        val novo = DocumentsContract.createDocument(cr, DocumentsContract.buildDocumentUriUsingTree(pasta, id), MIME, nome)
            ?: throw IOException("a pasta não aceitou o arquivo")
        try {
            gravar(ctx, origem, novo)
        } catch (e: Exception) {
            runCatching { DocumentsContract.deleteDocument(cr, novo) }
            throw e
        }
        // Só depois de gravar o novo: apaga os automáticos mais antigos (os manuais ficam).
        runCatching {
            val antigos = mutableListOf<Pair<Uri, Long>>()
            cr.query(
                DocumentsContract.buildChildDocumentsUriUsingTree(pasta, id),
                arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_LAST_MODIFIED,
                ),
                null, null, null,
            )?.use { c ->
                while (c.moveToNext()) {
                    val n = c.getString(1) ?: continue
                    if (n.startsWith(PREFIXO_AUTO) && n.contains(EXT)) {
                        antigos += DocumentsContract.buildDocumentUriUsingTree(pasta, c.getString(0)) to c.getLong(2)
                    }
                }
            }
            antigos.filter { it.first != novo }.sortedByDescending { it.second }.drop(GUARDAR - 1)
                .forEach { DocumentsContract.deleteDocument(cr, it.first) }
        }.onFailure { Log.w("Ordinator", "Falha ao limpar backups antigos", it) }
    }

    /** Grava por cima. Cada app de arquivos aceita um modo: o Drive, por exemplo, recusa "wt". */
    private fun gravar(ctx: Context, origem: File, destino: Uri) {
        var erro: Exception? = null
        for (modo in listOf("wt", "rwt", "w")) {
            val saida = try {
                ctx.contentResolver.openOutputStream(destino, modo)
            } catch (e: SecurityException) {
                throw e
            } catch (e: Exception) {
                erro = e
                null
            } ?: continue
            saida.use { s -> origem.inputStream().use { it.copyTo(s) } }
            return
        }
        throw erro ?: IOException("não abri o destino")
    }

    // ---------- Nomes ----------

    private fun nomeDe(ctx: Context, uri: Uri): String? = runCatching {
        ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        }
    }.getOrNull()

    private fun rotulo(ctx: Context, uri: Uri, pasta: Boolean): String {
        if (!pasta) return if (uri.authority == DRIVE) "Google Drive" else nomeDe(ctx, uri) ?: "Arquivo"
        val id = DocumentsContract.getTreeDocumentId(uri)
        return if (uri.authority == "com.android.externalstorage.documents") {
            id.substringAfter(':').replace("/", " › ").ifBlank { "Armazenamento" }
        } else {
            nomeDe(ctx, DocumentsContract.buildDocumentUriUsingTree(uri, id)) ?: "Pasta escolhida"
        }
    }
}

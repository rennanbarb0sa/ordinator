package com.rennan.ordinator

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import android.widget.Toast
import androidx.core.content.FileProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.withContext
import java.io.File

/** Trabalho que precisa terminar mesmo se a janela que começou fechar (ex.: o app travou com a câmera aberta). */
val EscopoApp = CoroutineScope(SupervisorJob() + Dispatchers.Main)

/** Comprovantes ficam só no celular, em files/comprovantes (fora da galeria). */
object Comprovantes {
    private fun pasta(ctx: Context) = File(ctx.filesDir, "comprovantes").apply { mkdirs() }

    fun arquivo(ctx: Context, nome: String) = File(pasta(ctx), nome)

    /** Nome simples de arquivo, sem pastas (backups vêm de fora do app). */
    fun nomeValido(nome: String) = Regex("[A-Za-z0-9_-]+\\.(jpg|png|pdf)").matches(nome)

    fun ehPdf(nome: String) = nome.endsWith(".pdf")

    /** Arquivo novo e vazio (para a câmera gravar a foto). */
    fun novaFoto(ctx: Context): Pair<String, Uri> {
        val nome = "comp_${System.currentTimeMillis()}.jpg"
        return nome to uri(ctx, nome)
    }

    fun uri(ctx: Context, nome: String): Uri =
        FileProvider.getUriForFile(ctx, "${ctx.packageName}.arquivos", arquivo(ctx, nome))

    /** Copia o arquivo escolhido/compartilhado para dentro do app. Retorna o nome guardado. */
    suspend fun guardar(ctx: Context, origem: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            val tipo = ctx.contentResolver.getType(origem) ?: ""
            val ext = when {
                tipo.contains("pdf") || origem.toString().lowercase().endsWith(".pdf") -> "pdf"
                tipo.contains("png") -> "png"
                else -> "jpg"
            }
            val nome = "comp_${System.currentTimeMillis()}.$ext"
            ctx.contentResolver.openInputStream(origem)!!.use { ent ->
                arquivo(ctx, nome).outputStream().use { ent.copyTo(it) }
            }
            nome
        }.onFailure { Log.e("Ordinator", "Falha ao guardar comprovante", it) }.getOrNull()
    }

    fun apagar(ctx: Context, nome: String) {
        if (nome.isNotBlank()) arquivo(ctx, nome).delete()
    }

    private fun mime(nome: String) = when {
        ehPdf(nome) -> "application/pdf"
        nome.endsWith(".png") -> "image/png"
        else -> "image/jpeg"
    }

    fun ver(ctx: Context, nome: String) {
        val u = uri(ctx, nome)
        val i = Intent(Intent.ACTION_VIEW).setDataAndType(u, mime(nome))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            ctx.startActivity(i)
        } catch (_: Exception) {
            Toast.makeText(ctx, "Nenhum app para abrir esse arquivo", Toast.LENGTH_SHORT).show()
        }
    }

    /** Abre a lista do Android (WhatsApp, e-mail, Drive...) com o comprovante. */
    fun enviar(ctx: Context, nome: String, texto: String) {
        val u = uri(ctx, nome)
        val i = Intent(Intent.ACTION_SEND).setType(mime(nome))
            .putExtra(Intent.EXTRA_STREAM, u)
            .putExtra(Intent.EXTRA_TEXT, texto)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        i.clipData = ClipData.newRawUri("", u)
        ctx.startActivity(Intent.createChooser(i, "Enviar comprovante").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** Miniatura pequena da imagem (null para PDF). */
    fun miniatura(ctx: Context, nome: String): Bitmap? {
        if (ehPdf(nome)) return null
        val f = arquivo(ctx, nome)
        if (!f.exists()) return null
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, o)
        var amostra = 1
        while (o.outHeight / amostra > 400) amostra *= 2
        return BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = amostra })
    }

    /** Valores "R$ 1.234,56" que aparecem no texto do comprovante (o maior costuma ser o pago). */
    fun valores(texto: String): List<Long> =
        Regex("""R\$\s?([\d.]{1,12},\d{2})""").findAll(texto).mapNotNull { lerDinheiro(it.groupValues[1]) }.distinct().toList()
}

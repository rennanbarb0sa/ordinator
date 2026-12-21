package com.rennan.ordinator

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.util.Log
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/** Lê código de barras de boleto (ITF) e QR Code de Pix pela câmera, por foto ou por PDF. */
object Leitor {
    private val FORMATOS = intArrayOf(Barcode.FORMAT_ITF, Barcode.FORMAT_QR_CODE)

    /** Só serve se for boleto ou Pix. */
    private fun util(texto: String?): Boolean =
        texto != null && (Pix.eh(texto) || Boleto.ler(texto) != null)

    /** Abre a tela de leitura do Google. [resultado] recebe null se cancelar ou falhar. */
    fun camera(ctx: Context, resultado: (String?) -> Unit) {
        val opcoes = GmsBarcodeScannerOptions.Builder()
            .setBarcodeFormats(FORMATOS[0], FORMATOS[1])
            .enableAutoZoom()
            .build()
        GmsBarcodeScanning.getClient(ctx, opcoes).startScan()
            .addOnSuccessListener { resultado(it.rawValue) }
            .addOnCanceledListener { resultado(null) }
            .addOnFailureListener {
                Log.e("Ordinator", "Leitor da câmera falhou", it)
                resultado(null)
            }
    }

    private val cliente by lazy {
        BarcodeScanning.getClient(
            BarcodeScannerOptions.Builder().setBarcodeFormats(FORMATOS[0], FORMATOS[1]).build(),
        )
    }

    private suspend fun ler(imagem: InputImage): String? =
        cliente.process(imagem).await().map { it.rawValue }.firstOrNull { util(it) }

    private val textos by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }

    /** Texto escrito na imagem ou na 1ª página do PDF (para achar o valor do comprovante). */
    suspend fun texto(ctx: Context, uri: Uri, pdf: Boolean): String = runCatching {
        if (pdf) {
            withContext(Dispatchers.IO) {
                ctx.contentResolver.openFileDescriptor(uri, "r")?.use { fd ->
                    PdfRenderer(fd).use { r ->
                        r.openPage(0).use { p ->
                            val larg = 1600
                            Bitmap.createBitmap(larg, (larg.toFloat() * p.height / p.width).toInt().coerceAtMost(3200), Bitmap.Config.ARGB_8888)
                                .also { it.eraseColor(Color.WHITE); p.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT) }
                        }
                    }
                }
            }?.let { textos.process(InputImage.fromBitmap(it, 0)).await().text } ?: ""
        } else {
            textos.process(InputImage.fromFilePath(ctx, uri)).await().text
        }
    }.onFailure { Log.e("Ordinator", "Falha ao ler texto", it) }.getOrDefault("")

    suspend fun foto(ctx: Context, uri: Uri): String? = runCatching {
        ler(InputImage.fromFilePath(ctx, uri))
    }.onFailure { Log.e("Ordinator", "Falha ao ler foto", it) }.getOrNull()

    /** Desenha as primeiras páginas do PDF em alta resolução e procura o código em cada uma. */
    suspend fun pdf(ctx: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            ctx.contentResolver.openFileDescriptor(uri, "r")?.use { fd ->
                PdfRenderer(fd).use { pdf ->
                    for (i in 0 until minOf(pdf.pageCount, 4)) {
                        val bmp = pdf.openPage(i).use { pagina ->
                            val largura = 2400
                            val altura = (largura.toFloat() * pagina.height / pagina.width).toInt().coerceAtMost(4000)
                            Bitmap.createBitmap(largura, altura, Bitmap.Config.ARGB_8888).also {
                                it.eraseColor(Color.WHITE)
                                pagina.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                            }
                        }
                        val achou = ler(InputImage.fromBitmap(bmp, 0))
                        bmp.recycle()
                        if (achou != null) return@runCatching achou
                    }
                }
            }
            null
        }.onFailure { Log.e("Ordinator", "Falha ao ler PDF", it) }.getOrNull()
    }
}

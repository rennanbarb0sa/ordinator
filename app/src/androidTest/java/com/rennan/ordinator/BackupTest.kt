package com.rennan.ordinator

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Exportar, conferir, restaurar e desfazer, com comprovantes. */
@RunWith(AndroidJUnit4::class)
class BackupTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private val arquivo = File(ctx.cacheDir, "teste.ordinator")

    @Before
    fun preparar() {
        Dados.iniciar(ctx)
        dadosDeTeste(ctx)
        arquivo.delete()
        Backup.copiaAnterior(ctx).delete()
    }

    private fun falha(bloco: suspend () -> Unit): String = try {
        runBlocking { bloco() }
        throw AssertionError("devia ter falhado")
    } catch (e: Backup.Falha) {
        e.message!!
    }

    @Test
    fun idaEVolta() = runBlocking {
        val contas = Dados.contas.value
        val cobrancas = Dados.cobrancas.value
        val r = Backup.exportar(ctx, Uri.fromFile(arquivo))
        assertEquals(2, r.contas)
        assertEquals(1, r.cobrancas)
        assertEquals(2, r.comprovantes)

        // "Celular novo": outros dados, sem os comprovantes, com o bloqueio ligado.
        Comprovantes.apagar(ctx, "comp_1.jpg")
        Comprovantes.apagar(ctx, "comp_2.pdf")
        Dados.substituir(Conteudo(listOf(conta("nova", "Outra", 1)), emptyList(), Ajustes(nome = "X")))
        Dados.salvarAjustes(Dados.ajustes.value.copy(bloqueio = true))

        val p = Backup.abrir(ctx, Uri.fromFile(arquivo))
        assertEquals("abrir não pode mudar nada", "Outra", Dados.contas.value.single().nome)
        Backup.restaurar(ctx, p)
        assertEquals(contas, Dados.contas.value)
        assertEquals(cobrancas, Dados.cobrancas.value)
        assertEquals("Rennan", Dados.ajustes.value.nome)
        assertTrue("bloqueio é do celular, não do backup", Dados.ajustes.value.bloqueio)
        assertEquals("foto", Comprovantes.arquivo(ctx, "comp_1.jpg").readText())
        assertEquals("pdf", Comprovantes.arquivo(ctx, "comp_2.pdf").readText())
        // O que foi para o disco é o que está na memória.
        assertEquals(contas, Dados.ler(File(ctx.filesDir, "dados.json").readText()).contas)

        // Desfazer: volta ao estado de antes da restauração.
        Backup.restaurar(ctx, Backup.abrirCopiaAnterior(ctx))
        assertEquals("Outra", Dados.contas.value.single().nome)
        Backup.restaurar(ctx, Backup.abrirCopiaAnterior(ctx))
        assertEquals(contas, Dados.contas.value)
    }

    @Test
    fun recusaArquivoRuim() {
        val antes = Dados.contas.value
        arquivo.writeText("isto não é um backup")
        falha { Backup.abrir(ctx, Uri.fromFile(arquivo)) }

        runBlocking { Backup.exportar(ctx, Uri.fromFile(arquivo)) }
        val bytes = arquivo.readBytes()
        arquivo.writeBytes(bytes.copyOf(bytes.size / 2))
        falha { Backup.abrir(ctx, Uri.fromFile(arquivo)) }

        zip("manifesto.json" to """{"app":"ordinator","formato":99}""", "dados.json" to "{}")
        assertTrue(falha { Backup.abrir(ctx, Uri.fromFile(arquivo)) }.contains("mais nova"))
        assertEquals(antes, Dados.contas.value)
    }

    @Test
    fun naoEscreveForaDaPasta() {
        // O próprio Android recusa um zip com "../" no nome; o app trata como arquivo ruim.
        zip(
            "manifesto.json" to """{"app":"ordinator","formato":1}""",
            "dados.json" to "{}",
            "comprovantes/../../invadido.jpg" to "x",
        )
        falha { Backup.abrir(ctx, Uri.fromFile(arquivo)) }
        zip(
            "manifesto.json" to """{"app":"ordinator","formato":1}""",
            "dados.json" to """{"contas":[{"id":"a","nome":"A","comprovante":"../dados.json"}]}""",
            "comprovantes/pasta/invadido.jpg" to "x",
        )
        val p = runBlocking { Backup.abrir(ctx, Uri.fromFile(arquivo)) }
        assertEquals(0, p.resumo.comprovantes)
        runBlocking { Backup.restaurar(ctx, p) }
        assertEquals("", Dados.contas.value.first().comprovante)
        assertFalse(File(ctx.filesDir, "invadido.jpg").exists())
        assertFalse(File(ctx.filesDir.parentFile, "invadido.jpg").exists())
    }

    private fun zip(vararg itens: Pair<String, String>) = ZipOutputStream(arquivo.outputStream()).use { z ->
        itens.forEach { (n, t) -> z.putNextEntry(ZipEntry(n)); z.write(t.toByteArray()); z.closeEntry() }
    }
}

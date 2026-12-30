package com.rennan.ordinator

import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.regex.Pattern

/** Backup pela tela, avisos com o bloqueio ligado e janelas que fecham quando o app trava. */
@RunWith(AndroidJUnit4::class)
class TelaTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx = inst.targetContext
    private val dev = UiDevice.getInstance(inst)
    private val nm = ctx.getSystemService(NotificationManager::class.java)
    private val PIN = "1111"

    private fun shell(c: String) = dev.executeShellCommand(c)
    private fun foto(nome: String) {
        Thread.sleep(700)
        shell("screencap -p /data/local/tmp/capturas/$nome.png")
    }

    private fun achar(s: BySelector, ms: Long = 15_000): UiObject2 = dev.wait(Until.findObject(s), ms) ?: run {
        foto("falha-${System.currentTimeMillis() % 100000}")
        throw AssertionError("não achei $s")
    }
    private fun tocar(texto: String) = achar(By.text(Pattern.compile(texto, Pattern.CASE_INSENSITIVE))).click()

    private fun abrirApp(extras: Intent.() -> Unit = {}) = ctx.startActivity(
        Intent(ctx, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP).apply(extras),
    )

    private fun digitarPin() {
        achar(By.clazz("android.widget.EditText"))
        shell("input text $PIN")
        shell("input keyevent 66")
    }

    @Before
    fun preparar() {
        shell("pm grant ${ctx.packageName} android.permission.POST_NOTIFICATIONS")
        shell("settings put secure lock_screen_allow_private_notifications 1")
        Dados.iniciar(ctx)
        Avisos.criarCanais(ctx)
        nm.cancelAll()
        dadosDeTeste(ctx)
    }

    @After
    fun limpar() {
        shell("locksettings clear --old $PIN")
        shell("input keyevent 3")
    }

    @Test
    fun backupAutomaticoNaPasta() {
        abrirApp()
        tocar("Ajustes")
        tocar("Exportar, importar e backup automático")
        achar(By.text("Exportar tudo"))
        foto("1-backup")
        achar(By.checkable(true)).click()
        achar(By.text("Onde guardar?"))
        foto("2-onde-guardar")
        tocar("Pasta do celular")
        Thread.sleep(2000)
        foto("3-seletor")
        if (!dev.hasObject(By.text("Ordinator"))) {
            if (!dev.hasObject(By.text("Documents"))) {
                achar(By.desc("Show roots")).click()
                achar(By.text(Pattern.compile(".*(sdk|Android|Pixel).*", Pattern.CASE_INSENSITIVE))).click()
            }
            tocar("Documents")
        }
        tocar("Ordinator")
        tocar("Use this folder")
        tocar("Allow")
        achar(By.textStartsWith("✓ ").textContains("/"))
        foto("4-automatico-feito")
        val arquivos = shell("ls /sdcard/Documents/Ordinator")
        assertTrue(arquivos, arquivos.contains("Ordinator-auto-"))

        // Seis backups seguidos: ficam só os 4 últimos.
        kotlinx.coroutines.runBlocking { repeat(5) { assertTrue(Backup.executarAuto(ctx, forcar = true)); Thread.sleep(1100) } }
        assertEquals(4, shell("ls /sdcard/Documents/Ordinator").lines().count { it.contains("Ordinator-auto-") })

        // Pasta apagada: avisa em vez de falhar calado.
        shell("rm -r /sdcard/Documents/Ordinator")
        assertFalse(kotlinx.coroutines.runBlocking { Backup.executarAuto(ctx, forcar = true) })
        achar(By.textContains("Escolha de novo"))
        foto("5-falhou")
    }

    private fun Notification.titulo() = extras.getCharSequence(Notification.EXTRA_TITLE).toString()
    private fun Notification.tudo() = extras.keySet().joinToString { "${extras.get(it)}" }
    private fun avisos(): List<Notification> {
        Avisos.verificar(ctx)
        Thread.sleep(1500)
        return nm.activeNotifications.map { it.notification }
            .filter { it.flags and Notification.FLAG_GROUP_SUMMARY == 0 } // resumo que o próprio Android cria
            .filter { it.channelId == Avisos.CANAL_CONTAS || it.channelId == Avisos.CANAL_COBRANCAS }
    }

    private fun semDadosPessoais(n: Notification) {
        assertFalse(n.tudo(), n.tudo().contains("luz") || n.tudo().contains("Raimundo") || n.tudo().contains("R$"))
        assertEquals(listOf("Abrir"), n.actions.map { it.title.toString() })
    }

    @Test
    fun avisosDiscretos() {
        // Sem bloqueio: completo.
        assertTrue(avisos().any { it.titulo().contains("Conta de luz") && it.publicVersion == null })

        // Com bloqueio e o celular mostrando tudo na tela travada: só a versão discreta.
        dadosDeTeste(ctx, bloqueio = true)
        Avisos.refazer(ctx)
        val discretos = avisos()
        assertEquals(discretos.joinToString("\n") { it.toString() + it.tudo() }, 2, discretos.size)
        discretos.forEach { semDadosPessoais(it) }

        // Com bloqueio e o celular escondendo conteúdo: completa por dentro, discreta na tela travada.
        shell("settings put secure lock_screen_allow_private_notifications 0")
        nm.cancelAll()
        val privados = avisos()
        assertEquals(privados.joinToString("\n") { it.toString() + it.tudo() }, 2, privados.size)
        privados.forEach {
            assertEquals(Notification.VISIBILITY_PRIVATE, it.visibility)
            semDadosPessoais(it.publicVersion)
        }
        assertTrue(privados.any { it.titulo().contains("Conta de luz") })
        shell("locksettings set-pin $PIN")
        shell("input keyevent 223")
        Thread.sleep(1500)
        shell("input keyevent 224")
        Thread.sleep(2500)
        foto("6-tela-travada")
        assertFalse(dev.hasObject(By.textContains("Conta de luz")))
        shell("wm dismiss-keyguard")
        Thread.sleep(1000)
        shell("input text $PIN")
        shell("input keyevent 66")
        Thread.sleep(1500)
    }

    @Test
    fun janelaFechaQuandoTravaEBotaoPedeDigital() {
        shell("locksettings set-pin $PIN")
        dadosDeTeste(ctx, bloqueio = true)

        // "Já paguei" da notificação: nada muda antes do PIN.
        abrirApp { putExtra(Avisos.EXTRA_PAGAR, "luz") }
        achar(By.clazz("android.widget.EditText"))
        assertFalse(Dados.conta("luz")!!.paga)
        digitarPin()
        achar(By.text("Linha digitável"))
        assertTrue(Dados.conta("luz")!!.paga)
        foto("7-pago-depois-do-pin")

        // Mais de 1 minuto fora com a folha aberta: trava e a folha some; volta depois do PIN.
        shell("input keyevent 3")
        Thread.sleep(62_000)
        abrirApp()
        achar(By.clazz("android.widget.EditText"))
        shell("input keyevent 4")
        shell("input keyevent 4")
        achar(By.text("Usar o PIN do celular"))
        foto("8-travado-sem-folha")
        assertFalse(dev.hasObject(By.text("Linha digitável")))
        assertFalse(dev.hasObject(By.textContains("Conta de luz")))
        tocar("Usar o PIN do celular")
        digitarPin()
        achar(By.text("Linha digitável"))
        foto("9-folha-voltou")
    }
}

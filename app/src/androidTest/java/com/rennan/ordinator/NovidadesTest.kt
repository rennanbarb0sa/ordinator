package com.rennan.ordinator

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.RemoteViews
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.YearMonth
import java.util.regex.Pattern

/** 0.7.0: salário, contas previstas, financiamento, tema, calendário e widgets. */
@RunWith(AndroidJUnit4::class)
class NovidadesTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx = inst.targetContext
    private val dev = UiDevice.getInstance(inst)

    private fun foto(nome: String) {
        Thread.sleep(900)
        dev.executeShellCommand("screencap -p /data/local/tmp/capturas/$nome.png")
    }
    private fun achar(s: BySelector) = dev.wait(Until.findObject(s), 15_000) ?: run {
        foto("falha-n-${System.currentTimeMillis() % 100000}")
        throw AssertionError("não achei $s")
    }
    private fun tocar(t: String) = achar(By.text(t)).click()
    private fun abrirApp() = ctx.startActivity(
        Intent(ctx, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
    )

    private fun c(id: String, nome: String, icone: String, valor: Long, venc: Long, tipo: Tipo, paga: Boolean = false, p: Int = 0, t: Int = 0) = Conta(
        id = id, serie = id, nome = nome, icone = icone, valor = valor, vencimento = venc, dia = LocalDate.ofEpochDay(venc).dayOfMonth,
        tipo = tipo, parcela = p, totalParcelas = t, paga = paga, pagaEm = if (paga) hoje() else 0,
    )

    @Before
    fun preparar() {
        dev.executeShellCommand("pm grant ${ctx.packageName} android.permission.POST_NOTIFICATIONS")
        Dados.iniciar(ctx)
        val h = hoje()
        Dados.substituir(
            Conteudo(
                listOf(
                    c("aluguel", "Aluguel", "🏠", 110000, h - 5, Tipo.UNICA, paga = true),
                    c("luz", "Conta de luz", "💡", 28740, h - 3, Tipo.UNICA),
                    c("cartao", "Cartão de crédito", "💳", 123050, h + 3, Tipo.VARIAVEL),
                    c("carro", "Financiamento carro", "🚗", 98000, h + 8, Tipo.PARCELADA, p = 39, t = 48),
                ),
                listOf(Cobranca("rai", "Raimundo Silva", "", "", 80000, h - 2, criadaEm = h)),
                Ajustes(nome = "Rennan", atualizarSozinho = false, tema = TemaApp.CLARO, salario = Salario(bruto = 550000)),
            ),
        )
        Dados.salvarAjustes(Dados.ajustes.value.copy(bloqueio = false, widgetValores = false))
    }

    @After
    fun limpar() {
        dev.executeShellCommand("cmd uimode night no")
        dev.executeShellCommand("input keyevent 3")
    }

    @Test
    fun salarioDe2026() {
        val x = Descontos.calcular(550000, 0, 0)
        assertEquals(57151, x.inss)
        assertEquals(19047, x.ir)
        assertEquals(473802, x.liquido)
        assertEquals(0, Descontos.calcular(500000, 0, 0).ir)
        assertEquals(12158, Descontos.inss(162100)) // 1 salário mínimo: 121,575
        assertEquals("teto do INSS", Descontos.inss(847555), Descontos.inss(2000000))
        assertEquals(98809, Descontos.inss(2000000))
        // 10.000: sem redução. Base 10.000 - 988,09 = 9.011,91 x 27,5% - 908,73
        assertEquals(156955, Descontos.calcular(1000000, 0, 0).ir)
        assertTrue(Descontos.calcular(1000000, 2, 0).ir < 156955)
        assertEquals(0, Descontos.calcular(0, 0, 0).liquido)
        assertEquals("corrigido à mão", 470000, Salario(bruto = 550000, liquidoInformado = 470000).liquido)
        assertEquals("só o líquido", 0, Salario(soLiquido = true, bruto = 550000).liquido)
    }

    @Test
    fun dadosAntigosAbremEOsNovosVoltamIguais() {
        // Ajustes gravados pela 0.6.1, sem os campos novos.
        val antigo = Ajustes.de(JSONObject("""{"nome":"Rennan","chavePix":"x","horaAviso":9,"diasAntes":3,"bloqueio":true}"""))
        assertEquals(TemaApp.SISTEMA, antigo.tema)
        assertFalse("com digital, o widget começa escondido", antigo.mostrarNoWidget)
        assertFalse(antigo.salario.cadastrado)
        assertEquals(3, antigo.diasAntes)
        val novo = Ajustes(tema = TemaApp.ESCURO, widgetValores = true, salario = Salario(false, 550000, 2, 1000, 470000, 31))
        assertEquals(novo, Ajustes.de(JSONObject(novo.json().toString())))
        assertEquals(Dados.ajustes.value, Dados.ler(java.io.File(ctx.filesDir, "dados.json").readText()).ajustes)
    }

    @Test
    fun previstasEFinanciamento() {
        fun d(a: Int, m: Int, dia: Int) = LocalDate.of(a, m, dia).toEpochDay()
        val carro = c("carro", "Carro", "🚗", 98000, d(2027, 1, 31), Tipo.PARCELADA, p = 39, t = 48)
        val luz = c("luz", "Luz", "💡", 100, d(2027, 1, 20), Tipo.VARIAVEL).copy(oculta = true, paga = true)
        val unica = c("u", "U", "📄", 100, d(2027, 1, 20), Tipo.UNICA)
        val todas = listOf(carro, luz, unica)
        // Dia 31 cai no último dia do mês curto; a oculta continua a série; a única não se repete.
        val fev = contasDoMes(todas, YearMonth.of(2027, 2))
        assertEquals(listOf(d(2027, 2, 20), d(2027, 2, 28)), fev.map { it.vencimento })
        assertEquals(40, fev[1].parcela)
        assertTrue(fev.all { it.prevista } && fev[0].estimado)
        assertEquals(listOf("carro", "u"), contasDoMes(todas, YearMonth.of(2027, 1)).map { it.id }.sorted())
        assertEquals(48, previstas(todas, YearMonth.of(2027, 10)).first { it.serie == "carro" }.parcela)
        assertTrue(previstas(todas, YearMonth.of(2027, 11)).none { it.serie == "carro" })
        assertTrue(previstas(todas, YearMonth.of(2026, 12)).isEmpty())

        val q = quitacao(todas, carro)!!
        assertEquals(980000, q.falta)
        assertEquals(38, q.pagas)
        assertEquals(10, q.restantes.size)
        assertEquals(d(2027, 10, 31), q.ultima)
        // Uma atrasada e a seguinte já criada: as duas contam, sem repetir.
        val q2 = quitacao(listOf(carro, carro.copy(id = "b", parcela = 40, vencimento = d(2027, 2, 28))), carro)!!
        assertEquals(10, q2.restantes.size)
        // Última paga: acabou.
        val fim = quitacao(listOf(carro.copy(parcela = 48, paga = true)), carro)!!
        assertNull(fim.ultima)
        assertEquals(48, fim.pagas)
        assertNull(quitacao(todas, unica))
    }

    @Test
    fun telasNosDoisTemas() {
        abrirApp()
        for (tema in listOf(TemaApp.CLARO, TemaApp.ESCURO)) {
            val n = "novo-${tema.name.lowercase()}"
            Dados.salvarAjustes(Dados.ajustes.value.copy(tema = tema))
            tocar("Contas")
            achar(By.text("Sobra depois das contas"))
            foto("$n-1-contas")
            tocar("Financiamento carro")
            achar(By.text("Falta para quitar"))
            assertTrue(dev.hasObject(By.text("R$ 9.800,00")))
            assertTrue(dev.hasObject(By.text("38 de 48 pagas")))
            foto("$n-2-financiamento")
            dev.pressBack()
            tocar("Calendário")
            achar(By.text("Vencimentos"))
            foto("$n-3-calendario")
            achar(By.desc("Próximo mês")).click()
            achar(By.desc("Próximo mês")).click()
            achar(By.text("com contas previstas"))
            foto("$n-4-daqui-a-2-meses")
            tocar("Cobranças")
            achar(By.text("Raimundo Silva"))
            foto("$n-5-cobrancas")
            tocar("Raimundo Silva")
            achar(By.text("Registrar pagamento"))
            foto("$n-6-pessoa")
            dev.pressBack()
            tocar("Ajustes")
            achar(By.text("Igual ao celular"))
            foto("$n-7-ajustes")
            tocar("Meu salário")
            achar(By.text("− R$ 571,51"))
            achar(By.text("R$ 4.738,02"))
            foto("$n-8-salario")
            tocar("Só sei o líquido")
            foto("$n-9-so-liquido")
            dev.pressBack()
            tocar("Contas")
            achar(By.desc("Nova conta")).click()
            achar(By.text("Vencimento"))
            foto("$n-10-nova-conta")
            dev.pressBack()
        }
        // "Igual ao celular": troca com o app aberto, sem recomeçar a tela.
        Dados.salvarAjustes(Dados.ajustes.value.copy(tema = TemaApp.SISTEMA))
        achar(By.desc("Nova conta")).click()
        achar(By.clazz("android.widget.EditText")).text = "Teste do tema"
        dev.executeShellCommand("cmd uimode night yes")
        Thread.sleep(1500)
        achar(By.text("Teste do tema"))
        assertTrue(com.rennan.ordinator.ui.Escuro)
        foto("novo-sistema-escuro")
        dev.pressBack()
        dev.pressBack()
    }

    @Test
    fun cadastrarSalarioPelaTela() {
        Dados.salvarAjustes(Dados.ajustes.value.copy(salario = Salario()))
        abrirApp()
        tocar("Contas")
        achar(By.desc("Nova conta"))
        assertFalse(dev.hasObject(By.textContains("Salário líquido")))
        tocar("Ajustes")
        tocar("Meu salário")
        achar(By.text("Sei o bruto"))
        dev.findObjects(By.clazz("android.widget.EditText"))[0].text = "5500,00"
        achar(By.text("R$ 4.738,02"))
        dev.pressBack() // fecha o teclado, se abriu
        if (!dev.hasObject(By.text("Sei o bruto"))) {
            tocar("Meu salário")
            dev.wait(Until.findObject(By.clazz("android.widget.EditText")), 5000).text = "5500,00"
        }
        if (!dev.wait(Until.hasObject(By.text("Salvar")), 3000)) achar(By.scrollable(true)).scroll(Direction.DOWN, 1f)
        tocar("Salvar")
        achar(By.textContains("R$ 4.738,02 líquido"))
        assertEquals(550000, Dados.ajustes.value.salario.bruto)
    }

    private fun textos(v: View): List<String> = when (v) {
        is TextView -> listOf(v.text.toString())
        is ViewGroup -> (0 until v.childCount).flatMap { textos(v.getChildAt(it)) }
        else -> emptyList()
    }

    private fun textos(r: RemoteViews): String {
        var t = ""
        inst.runOnMainSync { t = textos(r.apply(ctx, FrameLayout(ctx))).joinToString("|") }
        return t
    }

    @Test
    fun widgetEscondeComBloqueio() {
        val aberto = textos(Widgets.contas(ctx, 3))
        assertTrue(aberto, aberto.contains("Conta de luz") && aberto.contains("R$ 287,40") && aberto.contains("3 dias atrasada"))
        assertTrue(textos(Widgets.receber(ctx)).contains("R$ 800,00"))

        Dados.salvarAjustes(Dados.ajustes.value.copy(bloqueio = true))
        val tudo = listOf(Widgets.contas(ctx, 3), Widgets.contas(ctx, 0), Widgets.receber(ctx), Widgets.pagas(ctx)).joinToString("\n") { textos(it) }
        listOf("R$", "luz", "Cartão", "carro", "Raimundo", "Internet").forEach { assertFalse("$it em $tudo", tudo.contains(it)) }
        assertTrue(tudo, tudo.contains("1 vencida") && tudo.contains("1 pessoa"))

        Dados.salvarAjustes(Dados.ajustes.value.copy(widgetValores = true))
        assertTrue(textos(Widgets.contas(ctx, 3)).contains("R$ 287,40"))
        // Restaurar um backup não pode fazer os valores aparecerem.
        Dados.salvarAjustes(Dados.ajustes.value.copy(widgetValores = false))
        Dados.substituir(Conteudo(Dados.contas.value, Dados.cobrancas.value, Ajustes(widgetValores = true)))
        assertFalse(Dados.ajustes.value.mostrarNoWidget)
    }

    /** Põe os widgets de verdade na tela inicial do emulador. */
    @Test
    fun widgetNaTelaInicial() {
        abrirApp()
        achar(By.desc("Nova conta"))
        val g = AppWidgetManager.getInstance(ctx)
        assertTrue(g.isRequestPinAppWidgetSupported)
        for (w in listOf(WidgetContas::class.java, WidgetReceber::class.java, WidgetPagas::class.java)) {
            inst.runOnMainSync { g.requestPinAppWidget(ComponentName(ctx, w), null, null) }
            achar(By.text(Pattern.compile("add to home screen|add automatically", Pattern.CASE_INSENSITIVE))).click()
            Thread.sleep(2000)
        }
        assertEquals(1, g.getAppWidgetIds(ComponentName(ctx, WidgetContas::class.java)).size)
        dev.pressHome()
        achar(By.text("Conta de luz"))
        foto("widget-1-valores")
        Dados.salvarAjustes(Dados.ajustes.value.copy(tema = TemaApp.ESCURO))
        foto("widget-2-escuro")
        // Pagou: o widget se atualiza sozinho.
        Dados.marcarPaga("luz", true)
        assertTrue(dev.wait(Until.gone(By.text("Conta de luz")), 5000))
        foto("widget-3-depois-de-pagar")
        Dados.salvarAjustes(Dados.ajustes.value.copy(bloqueio = true, tema = TemaApp.SISTEMA))
        assertTrue(dev.wait(Until.gone(By.textContains("R$")), 5000))
        foto("widget-4-escondido")
        Dados.salvarAjustes(Dados.ajustes.value.copy(bloqueio = false))
        achar(By.text("A receber")).click()
        achar(By.text("Raimundo Silva"))
        foto("widget-5-abriu-cobrancas")
    }
}

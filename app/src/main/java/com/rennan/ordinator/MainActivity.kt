package com.rennan.ordinator

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.rennan.ordinator.ui.*
import kotlinx.coroutines.launch

const val ABA_CONTAS = 0
const val ABA_CALENDARIO = 1
const val ABA_COBRANCAS = 2
const val ABA_AJUSTES = 3

/** Telas que abrem por cima das abas. */
sealed interface Tela {
    data class EditarConta(val id: String?, val codigo: String? = null) : Tela
    data class Pessoa(val id: String) : Tela
    data class EditarCobranca(val id: String?) : Tela
    data class Cobrar(val id: String) : Tela
    data object BackupDados : Tela
    data object MeuSalario : Tela
}

class MainActivity : FragmentActivity() {
    private val pedido = mutableStateOf<Intent?>(null)

    /** App travado esperando digital. */
    private val bloqueado = mutableStateOf(false)
    private var saiuEm = 0L
    private var autenticando = false
    private var aoTerminar: (Boolean) -> Unit = {}
    private lateinit var prompt: BiometricPrompt

    companion object {
        /** Fora do app por mais que isso, pede a digital de novo (sair para o WhatsApp ou a câmera não trava). */
        private const val TEMPO_BLOQUEIO = 60_000L
        private const val TIPOS = BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
    }

    fun biometriaDisponivel() = BiometricManager.from(this).canAuthenticate(TIPOS) == BiometricManager.BIOMETRIC_SUCCESS

    /** Abre a digital / rosto / PIN do celular. */
    fun autenticar(titulo: String, fim: (Boolean) -> Unit) {
        if (autenticando) return
        autenticando = true
        aoTerminar = fim
        prompt.authenticate(
            BiometricPrompt.PromptInfo.Builder()
                .setTitle(titulo)
                .setSubtitle("Use a digital, o rosto ou o PIN do celular")
                .setAllowedAuthenticators(TIPOS)
                .build(),
        )
    }

    fun desbloquear() = autenticar("Desbloquear o Ordinator") { ok -> if (ok) bloqueado.value = false }

    /** Com o bloqueio ligado, o conteúdo some da tela de apps recentes. */
    fun aplicarPrivacidade(ligado: Boolean) {
        if (Build.VERSION.SDK_INT >= 33) {
            setRecentsScreenshotEnabled(!ligado)
        } else if (ligado) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        Dados.iniciar(this)
        prompt = BiometricPrompt(
            this,
            ContextCompat.getMainExecutor(this),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    autenticando = false
                    aoTerminar(true)
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    autenticando = false
                    aoTerminar(false)
                }
            },
        )
        val trava = Dados.ajustes.value.bloqueio
        bloqueado.value = trava
        aplicarPrivacidade(trava)
        Avisos.criarCanais(this)
        Avisos.agendar(this)
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        // Tela recriada pelo Android: "Já paguei"/"Adiar" já foram feitos, não repete.
        if (savedInstanceState != null || intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) {
            intent.removeExtra(Avisos.EXTRA_PAGAR)
            intent.removeExtra(Avisos.EXTRA_ADIAR)
        }
        pedido.value = intent
        setContent {
            val ajustes by Dados.ajustes.collectAsState()
            Tema(ajustes.tema) {
                // Relógio e botões do Android: claros no modo escuro e na tela de bloqueio, que é sempre azul.
                val fundoEscuro = Escuro || bloqueado.value
                LaunchedEffect(fundoEscuro) {
                    val estilo = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT) { fundoEscuro }
                    enableEdgeToEdge(estilo, estilo)
                }
                Box(Modifier.fillMaxSize()) {
                    CompositionLocalProvider(LocalTravado provides bloqueado.value) { App(pedido) }
                    if (bloqueado.value) TelaBloqueio(onDesbloquear = { desbloquear() })
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // Botões da notificação sempre pedem a digital, mesmo se o app acabou de ser usado.
        if (Dados.ajustes.value.bloqueio && (intent.hasExtra(Avisos.EXTRA_PAGAR) || intent.hasExtra(Avisos.EXTRA_ADIAR))) {
            bloqueado.value = true
            window.decorView.post { if (bloqueado.value) desbloquear() }
        }
        pedido.value = intent
    }

    override fun onStart() {
        super.onStart()
        if (Dados.ajustes.value.bloqueio && saiuEm > 0 && SystemClock.elapsedRealtime() - saiuEm > TEMPO_BLOQUEIO) {
            bloqueado.value = true
        }
        if (bloqueado.value) window.decorView.post { desbloquear() }
    }

    override fun onStop() {
        super.onStop()
        saiuEm = SystemClock.elapsedRealtime()
    }

    override fun onResume() {
        super.onResume()
        Dados.atualizarRecorrentes()
    }
}

@Composable
private fun App(pedido: MutableState<Intent?>) {
    val travado = LocalTravado.current
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var aba by rememberSaveable { mutableIntStateOf(ABA_CONTAS) }
    val pilha = remember { mutableStateListOf<Tela>() }
    var abrirConta by remember { mutableStateOf<String?>(null) }
    var atualizacao by remember { mutableStateOf<VersaoNova?>(null) }
    var fatura by remember { mutableStateOf<Uri?>(null) }

    // Veio de uma notificação?
    // Com o app travado o pedido espera a digital: nada abre nem muda antes disso.
    LaunchedEffect(pedido.value, travado) {
        if (travado) return@LaunchedEffect
        val i = pedido.value ?: return@LaunchedEffect
        pedido.value = null
        i.getStringExtra(Avisos.EXTRA_COBRAR)?.let { id ->
            Dados.cobranca(id)?.let { c ->
                aba = ABA_COBRANCAS
                WhatsApp.cobrar(ctx, c, WhatsApp.mensagem(c, if (hoje() - c.vencAtual > 7) Tom.FIRME else Tom.NORMAL, Dados.ajustes.value))
            }
        }
        i.getStringExtra(Avisos.EXTRA_PESSOA)?.let { id ->
            aba = ABA_COBRANCAS
            pilha.clear()
            pilha.add(Tela.Pessoa(id))
        }
        i.getStringExtra(Avisos.EXTRA_PAGAR)?.let { id ->
            val c = Dados.conta(id)
            if (c != null) {
                if (!c.paga) Dados.marcarPaga(id, true)
                NotificationManagerCompat.from(ctx).cancel(Avisos.numero(id))
                Toast.makeText(ctx, "Marcada como paga ✅", Toast.LENGTH_SHORT).show()
                aba = ABA_CONTAS
                pilha.clear()
                abrirConta = id
            }
        }
        i.getStringExtra(Avisos.EXTRA_ADIAR)?.let { id ->
            Dados.adiar(id)
            NotificationManagerCompat.from(ctx).cancel(Avisos.numero(id))
            Toast.makeText(ctx, "Te lembro amanhã", Toast.LENGTH_SHORT).show()
        }
        if (i.getBooleanExtra(Avisos.EXTRA_BACKUP, false)) {
            aba = ABA_AJUSTES
            pilha.clear()
            pilha.add(Tela.BackupDados)
        }
        if (i.getBooleanExtra(Avisos.EXTRA_ATUALIZAR, false)) {
            EscopoApp.launch { Atualizador.verificar()?.let { atualizacao = it } }
        }
        // "Compartilhar → Ordinator" com o PDF/foto da fatura
        if (i.action == Intent.ACTION_SEND) {
            val u: Uri? = if (Build.VERSION.SDK_INT >= 33) {
                i.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                i.getParcelableExtra(Intent.EXTRA_STREAM)
            }
            if (u != null) {
                aba = ABA_CONTAS
                pilha.clear()
                fatura = u
            }
        }
        // Tocou em "Atualizar conta" no aviso "Chegou sua conta nova"
        i.getStringExtra(Ouvinte.EXTRA_SERIE)?.let { serie ->
            aba = ABA_CONTAS
            pilha.clear()
            Dados.serieAlvo = serie.ifBlank { null }
            if (serie.isNotBlank()) Dados.abertaDaSerie(serie)?.let { abrirConta = it.id }
            Toast.makeText(
                ctx, "Abra o PDF da fatura no e-mail e toque em Compartilhar → Ordinator", Toast.LENGTH_LONG,
            ).show()
        }
        // Tocou no widget (com um formulário aberto, não troca de tela)
        i.getIntExtra(Avisos.EXTRA_ABA, -1).let { if (it >= 0 && pilha.isEmpty()) aba = it }
        i.getStringExtra(Avisos.EXTRA_ID)?.let { id ->
            aba = ABA_CONTAS
            pilha.clear()
            abrirConta = id
        }
    }

    // Garante o backup da semana mesmo se o aviso diário não rodou.
    LaunchedEffect(Unit) { EscopoApp.launch { Backup.executarAuto(ctx.applicationContext) } }

    LaunchedEffect(Unit) { if (Dados.ajustes.value.atualizarSozinho) atualizacao = Atualizador.verificar() }

    // Dados recuperados de uma cópia de segurança (ou ilegíveis): avisa uma vez.
    var avisoDados by remember { mutableStateOf(Dados.aviso) }
    avisoDados?.let { msg ->
        Dialogo(
            onDismissRequest = { avisoDados = null; Dados.aviso = null },
            title = { Text("Seus dados") },
            text = { Text(msg) },
            confirmButton = { TextButton(onClick = { avisoDados = null; Dados.aviso = null }) { Text("Entendi") } },
        )
    }

    // Travou: tira o cursor dos campos, para o teclado não escrever por baixo da tela de bloqueio.
    val foco = LocalFocusManager.current
    LaunchedEffect(travado) { if (travado) foco.clearFocus(force = true) }

    BackHandler(enabled = pilha.isNotEmpty() && !travado) { pilha.removeAt(pilha.lastIndex) }
    val voltar: () -> Unit = { if (pilha.isNotEmpty()) pilha.removeAt(pilha.lastIndex) }

    Box(
        Modifier.fillMaxSize().background(Fundo).systemBarsPadding().imePadding()
            // Travado: o leitor de tela também não enxerga o que está por baixo.
            .then(if (travado) Modifier.clearAndSetSemantics {} else Modifier),
    ) {
        when (val t = pilha.lastOrNull()) {
            is Tela.EditarConta -> TelaNovaConta(t.id, voltar, t.codigo)
            is Tela.Pessoa -> TelaPessoa(
                t.id, voltar,
                cobrar = { pilha.add(Tela.Cobrar(t.id)) },
                editar = { pilha.add(Tela.EditarCobranca(t.id)) },
            )
            is Tela.EditarCobranca -> TelaNovaCobranca(t.id, voltar)
            is Tela.Cobrar -> TelaCobrar(t.id, voltar)
            Tela.BackupDados -> TelaBackup(voltar)
            Tela.MeuSalario -> TelaSalario(voltar)
            null -> Scaffold(
                containerColor = Fundo,
                contentWindowInsets = WindowInsets(0),
                bottomBar = {
                    NavigationBar(containerColor = Superficie, windowInsets = WindowInsets(0)) {
                        listOf("🏠" to "Contas", "📅" to "Calendário", "🤝" to "Cobranças", "⚙️" to "Ajustes").forEachIndexed { i, (emoji, nome) ->
                            NavigationBarItem(
                                selected = aba == i,
                                onClick = { aba = i },
                                icon = { Text(emoji, fontSize = 20.sp) },
                                label = { Text(nome) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedTextColor = if (i == ABA_COBRANCAS) Anil else Verde,
                                    indicatorColor = if (i == ABA_COBRANCAS) AnilFundo else VerdeFundo,
                                ),
                            )
                        }
                    }
                },
            ) { pad ->
                Box(Modifier.padding(pad)) {
                    when (aba) {
                        ABA_CONTAS -> TelaContas(abrirConta, aoAbrirConta = { abrirConta = null }, editar = { pilha.add(Tela.EditarConta(it)) })
                        ABA_CALENDARIO -> TelaCalendario(editar = { pilha.add(Tela.EditarConta(it)) })
                        ABA_COBRANCAS -> TelaCobrancas(
                            abrir = { pilha.add(Tela.Pessoa(it)) },
                            cobrar = { pilha.add(Tela.Cobrar(it)) },
                            nova = { pilha.add(Tela.EditarCobranca(null)) },
                        )
                        else -> TelaAjustes(
                            aoAchar = { atualizacao = it },
                            abrirBackup = { pilha.add(Tela.BackupDados) },
                            abrirSalario = { pilha.add(Tela.MeuSalario) },
                        )
                    }
                }
            }
        }
    }

    atualizacao?.let { FolhaAtualizacao(it) { atualizacao = null } }
    fatura?.let { u ->
        FolhaFatura(u, fechar = { fatura = null }, novaConta = { codigo ->
            fatura = null
            pilha.add(Tela.EditarConta(null, codigo))
        })
    }
}

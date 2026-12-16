package com.rennan.ordinator

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.sp
import com.rennan.ordinator.ui.*

/** Telas que abrem por cima das abas. */
sealed interface Tela {
    data class EditarConta(val id: String?) : Tela
    data class Pessoa(val id: String) : Tela
    data class EditarCobranca(val id: String?) : Tela
    data class Cobrar(val id: String) : Tela
}

class MainActivity : ComponentActivity() {
    private val pedido = mutableStateOf<Intent?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        Dados.iniciar(this)
        Avisos.criarCanais(this)
        Avisos.agendar(this)
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        pedido.value = intent
        setContent { Tema { App(pedido) } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        pedido.value = intent
    }

    override fun onResume() {
        super.onResume()
        Dados.atualizarRecorrentes()
    }
}

@Composable
private fun App(pedido: MutableState<Intent?>) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var aba by rememberSaveable { mutableIntStateOf(0) }
    val pilha = remember { mutableStateListOf<Tela>() }
    var abrirConta by remember { mutableStateOf<String?>(null) }
    var atualizacao by remember { mutableStateOf<VersaoNova?>(null) }

    // Veio de uma notificação?
    LaunchedEffect(pedido.value) {
        val i = pedido.value ?: return@LaunchedEffect
        pedido.value = null
        i.getStringExtra(Avisos.EXTRA_COBRAR)?.let { id ->
            Dados.cobranca(id)?.let { c ->
                aba = 1
                WhatsApp.cobrar(ctx, c, WhatsApp.mensagem(c, if (hoje() - c.vencimento > 7) Tom.FIRME else Tom.NORMAL, Dados.ajustes.value))
            }
        }
        i.getStringExtra(Avisos.EXTRA_PESSOA)?.let { id ->
            aba = 1
            pilha.clear()
            pilha.add(Tela.Pessoa(id))
        }
        if (i.getBooleanExtra(Avisos.EXTRA_ATUALIZAR, false)) {
            Atualizador.verificar()?.let { atualizacao = it }
        }
        i.getStringExtra(Avisos.EXTRA_ID)?.let { id ->
            aba = 0
            pilha.clear()
            abrirConta = id
        }
    }

    LaunchedEffect(Unit) { if (Dados.ajustes.value.atualizarSozinho) atualizacao = Atualizador.verificar() }

    BackHandler(enabled = pilha.isNotEmpty()) { pilha.removeAt(pilha.lastIndex) }
    val voltar: () -> Unit = { if (pilha.isNotEmpty()) pilha.removeAt(pilha.lastIndex) }

    Box(Modifier.fillMaxSize().background(Fundo).systemBarsPadding().imePadding()) {
        when (val t = pilha.lastOrNull()) {
            is Tela.EditarConta -> TelaNovaConta(t.id, voltar)
            is Tela.Pessoa -> TelaPessoa(
                t.id, voltar,
                cobrar = { pilha.add(Tela.Cobrar(t.id)) },
                editar = { pilha.add(Tela.EditarCobranca(t.id)) },
            )
            is Tela.EditarCobranca -> TelaNovaCobranca(t.id, voltar)
            is Tela.Cobrar -> TelaCobrar(t.id, voltar)
            null -> Scaffold(
                containerColor = Fundo,
                contentWindowInsets = WindowInsets(0),
                bottomBar = {
                    NavigationBar(containerColor = Color.White, windowInsets = WindowInsets(0)) {
                        listOf("🏠" to "Contas", "🤝" to "Cobranças", "⚙️" to "Ajustes").forEachIndexed { i, (emoji, nome) ->
                            NavigationBarItem(
                                selected = aba == i,
                                onClick = { aba = i },
                                icon = { Text(emoji, fontSize = 20.sp) },
                                label = { Text(nome) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedTextColor = if (i == 1) Anil else Verde,
                                    indicatorColor = if (i == 1) Color(0xFFE0E7FF) else Color(0xFFCCFBF1),
                                ),
                            )
                        }
                    }
                },
            ) { pad ->
                Box(Modifier.padding(pad)) {
                    when (aba) {
                        0 -> TelaContas(abrirConta, aoAbrirConta = { abrirConta = null }, editar = { pilha.add(Tela.EditarConta(it)) })
                        1 -> TelaCobrancas(
                            abrir = { pilha.add(Tela.Pessoa(it)) },
                            cobrar = { pilha.add(Tela.Cobrar(it)) },
                            nova = { pilha.add(Tela.EditarCobranca(null)) },
                        )
                        else -> TelaAjustes(aoAchar = { atualizacao = it })
                    }
                }
            }
        }
    }

    atualizacao?.let { FolhaAtualizacao(it) { atualizacao = null } }
}

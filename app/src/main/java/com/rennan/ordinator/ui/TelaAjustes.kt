package com.rennan.ordinator.ui

import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rennan.ordinator.*
import kotlinx.coroutines.launch

@Composable
fun TelaAjustes(aoAchar: (VersaoNova) -> Unit) {
    val ctx = LocalContext.current
    val escopo = rememberCoroutineScope()
    val a by Dados.ajustes.collectAsState()
    var nome by remember { mutableStateOf(a.nome) }
    var pix by remember { mutableStateOf(a.chavePix) }
    var procurando by remember { mutableStateOf(false) }

    fun mudar(novo: Ajustes) {
        Dados.salvarAjustes(novo)
        Avisos.agendar(ctx)
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 32.dp)) {
        Cabecalho("Ordinator", "Ajustes")

        Secao("Você")
        Cartao {
            Campo("Seu nome", nome, { nome = it; Dados.salvarAjustes(a.copy(nome = it)) }, dica = "Aparece na saudação e na cobrança firme")
            Spacer(Modifier.height(10.dp))
            Campo("Sua chave Pix", pix, { pix = it; Dados.salvarAjustes(a.copy(chavePix = it)) }, dica = "Vai junto nas mensagens de cobrança")
        }

        Secao("Segurança")
        Cartao {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Bloqueio com digital", fontSize = 15.sp, color = Texto)
                    Text(
                        "Pede digital, rosto ou o PIN do celular para abrir. Some da tela de apps recentes.",
                        fontSize = 12.sp, color = TextoSuave,
                    )
                }
                Switch(
                    checked = a.bloqueio,
                    onCheckedChange = { ligar ->
                        val act = ctx as? MainActivity ?: return@Switch
                        if (ligar && !act.biometriaDisponivel()) {
                            Toast.makeText(ctx, "Cadastre uma digital ou um PIN nas configurações do celular primeiro", Toast.LENGTH_LONG).show()
                            return@Switch
                        }
                        // Confirma a digital antes de ligar ou desligar.
                        act.autenticar(if (ligar) "Ligar o bloqueio" else "Desligar o bloqueio") { ok ->
                            if (ok) {
                                Dados.salvarAjustes(Dados.ajustes.value.copy(bloqueio = ligar))
                                act.aplicarPrivacidade(ligar)
                            }
                        }
                    },
                    colors = SwitchDefaults.colors(checkedTrackColor = Verde),
                )
            }
        }

        Secao("Avisos das contas")
        Cartao {
            Text("Hora do aviso", fontSize = 12.sp, color = TextoSuave, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            Opcoes(listOf(7, 8, 9, 12, 18, 20), a.horaAviso, { "${it}h" }) { mudar(a.copy(horaAviso = it)) }
            Spacer(Modifier.height(14.dp))
            Text("Avisar antes do vencimento", fontSize = 12.sp, color = TextoSuave, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            Opcoes(listOf(1, 2, 3, 5, 7), a.diasAntes, { "$it dia${if (it > 1) "s" else ""}" }) { mudar(a.copy(diasAntes = it)) }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Avisar também no dia", fontSize = 15.sp, color = Texto)
                    Text("Atrasadas já avisam todo dia até você marcar como paga", fontSize = 12.sp, color = TextoSuave)
                }
                Switch(
                    checked = a.avisarNoDia,
                    onCheckedChange = { mudar(a.copy(avisarNoDia = it)) },
                    colors = SwitchDefaults.colors(checkedTrackColor = Verde),
                )
            }
            Spacer(Modifier.height(12.dp))
            BotaoGrande("🔔 Testar avisos agora", Verde, contorno = true) {
                val n = Avisos.verificar(ctx)
                Toast.makeText(
                    ctx,
                    if (n == 0) "Nada para avisar hoje (ou as notificações estão desligadas)" else "$n aviso${if (n > 1) "s" else ""} enviado${if (n > 1) "s" else ""}",
                    Toast.LENGTH_LONG,
                ).show()
            }
        }

        Secao("WhatsApp")
        Cartao {
            Text(
                "As cobranças abrem o seu WhatsApp com a mensagem pronta — você só toca em enviar. " +
                    "Receber os seus próprios lembretes por WhatsApp (bot) fica para uma próxima versão.",
                fontSize = 13.sp, color = TextoSuave, lineHeight = 19.sp,
            )
        }

        Secao("Sobre")
        Cartao {
            Text("Ordinator ${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})", fontSize = 15.sp, color = Texto)
            Text("Seus dados ficam só neste celular.", fontSize = 12.sp, color = TextoSuave)
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Atualização automática", fontSize = 15.sp, color = Texto)
                    Text("Procura versão nova todo dia e ao abrir o app, e avisa para instalar", fontSize = 12.sp, color = TextoSuave)
                }
                Switch(
                    checked = a.atualizarSozinho,
                    onCheckedChange = { Dados.salvarAjustes(a.copy(atualizarSozinho = it)) },
                    colors = SwitchDefaults.colors(checkedTrackColor = Verde),
                )
            }
            Spacer(Modifier.height(10.dp))
            BotaoGrande(if (procurando) "Procurando…" else "Procurar atualização", Verde, contorno = true) {
                if (procurando) return@BotaoGrande
                procurando = true
                escopo.launch {
                    val v = Atualizador.verificar()
                    procurando = false
                    if (v != null) aoAchar(v) else Toast.makeText(ctx, "Você já está na versão mais nova", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
}

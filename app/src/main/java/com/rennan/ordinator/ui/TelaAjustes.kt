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
import android.content.Intent
import androidx.compose.ui.graphics.Color
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.style.TextAlign
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun TelaAjustes(aoAchar: (VersaoNova) -> Unit, abrirBackup: () -> Unit, abrirSalario: () -> Unit) {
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

        Secao("Aparência")
        Cartao {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TemaApp.entries.forEach { t ->
                    OpcaoTema(t, a.tema == t, Modifier.weight(1f)) { Dados.salvarAjustes(a.copy(tema = t)) }
                }
            }
        }

        Secao("Salário")
        Cartao(Modifier.clickable(onClick = abrirSalario)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Meu salário", fontSize = 15.sp, color = Texto)
                    Text(
                        if (a.salario.cadastrado) "${dinheiro(a.salario.liquido)} líquido · todo dia ${a.salario.dia.toString().padStart(2, '0')}"
                        else "Cadastre para ver quanto sobra depois das contas",
                        fontSize = 12.sp, color = TextoSuave,
                    )
                }
                Text("›", fontSize = 22.sp, color = TextoSuave)
            }
        }

        Secao("Segurança")
        Cartao {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Bloqueio com digital", fontSize = 15.sp, color = Texto)
                    Text(
                        "Pede digital, rosto ou o PIN do celular para abrir. Some da tela de apps recentes, " +
                            "e os avisos na tela travada saem sem nome nem valor.",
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
                                // O widget começa escondido sempre que o bloqueio é ligado.
                                Dados.salvarAjustes(Dados.ajustes.value.copy(bloqueio = ligar, widgetValores = false))
                                act.aplicarPrivacidade(ligar)
                                Avisos.refazer(ctx)
                            }
                        }
                    },
                    colors = SwitchDefaults.colors(checkedTrackColor = Verde),
                )
            }
            if (a.bloqueio) {
                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Mostrar valores no widget", fontSize = 15.sp, color = Texto)
                        Text(
                            if (a.widgetValores) "Ligado: a tela inicial mostra nomes e valores sem pedir a digital."
                            else "Desligado: a tela inicial mostra só quantas contas há, sem nome nem valor.",
                            fontSize = 12.sp, color = TextoSuave,
                        )
                    }
                    Switch(
                        checked = a.widgetValores,
                        onCheckedChange = { Dados.salvarAjustes(a.copy(widgetValores = it)) },
                        colors = SwitchDefaults.colors(checkedTrackColor = Verde),
                    )
                }
            }
        }

        Secao("Backup")
        Cartao(Modifier.clickable(onClick = abrirBackup)) {
            val auto by remember { Backup.auto(ctx) }.collectAsState()
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Exportar, importar e backup automático", fontSize = 15.sp, color = Texto)
                    val e = auto ?: EstadoAuto()
                    Text(
                        when {
                            e.ligado && e.erro.isNotBlank() -> "⚠ O último backup automático falhou"
                            e.ligado && e.ultimo > 0 -> "✓ Último backup automático: ${ddmm(Backup.diaDe(e.ultimo))}"
                            e.ligado -> "Backup automático ligado"
                            else -> "Backup automático desligado"
                        },
                        fontSize = 12.sp, color = if (e.ligado && e.erro.isNotBlank()) Laranja else TextoSuave,
                    )
                }
                Text("›", fontSize = 22.sp, color = TextoSuave)
            }
        }

        Secao("Você")
        Cartao {
            Campo("Seu nome", nome, { nome = it; Dados.salvarAjustes(a.copy(nome = it)) }, dica = "Aparece na saudação e na cobrança firme")
            Spacer(Modifier.height(10.dp))
            Campo("Sua chave Pix", pix, { pix = it; Dados.salvarAjustes(a.copy(chavePix = it)) }, dica = "Vai junto nas mensagens de cobrança")
        }

        ContasQueChegam(a)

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


/** Ajustes > Contas que chegam: avisar quando o e-mail/WhatsApp da Equatorial (e outras) chegar. */
@Composable
private fun ContasQueChegam(a: Ajustes) {
    val ctx = LocalContext.current
    var liberado by remember { mutableStateOf(Ouvinte.liberado(ctx)) }
    // Volta da tela do Android já mostrando se a permissão foi dada.
    LaunchedEffect(Unit) {
        while (true) {
            liberado = Ouvinte.liberado(ctx)
            delay(1500)
        }
    }
    var editando by remember { mutableStateOf<Fonte?>(null) }
    var nova by remember { mutableStateOf(false) }
    val abrirPermissao = { ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }

    Secao("Contas que chegam")
    Cartao {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Avisar quando chegar conta nova", fontSize = 15.sp, color = Texto)
                Text(
                    "Lê só os avisos de e-mail e WhatsApp das empresas abaixo. O resto é ignorado e nada fica guardado.",
                    fontSize = 12.sp, color = TextoSuave,
                )
            }
            Switch(
                checked = a.avisoContas,
                onCheckedChange = { ligar ->
                    Dados.salvarAjustes(a.copy(avisoContas = ligar))
                    if (ligar && !liberado) abrirPermissao()
                },
                colors = SwitchDefaults.colors(checkedTrackColor = Verde),
            )
        }
        if (a.avisoContas) {
            Spacer(Modifier.height(8.dp))
            if (liberado) {
                Text("✓ Acesso às notificações liberado", fontSize = 12.sp, color = VerdeOk, fontWeight = FontWeight.Bold)
            } else {
                Text(
                    "⚠ Falta liberar o acesso às notificações. Toque aqui e ative o Ordinator.",
                    fontSize = 12.sp, color = Laranja, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable { abrirPermissao() },
                )
            }
        }
    }
    if (a.avisoContas) {
        Cartao {
            Text("Empresas que eu acompanho", fontSize = 12.sp, color = TextoSuave, fontWeight = FontWeight.SemiBold)
            a.fontes.forEach { f ->
                val conta = Dados.serieDaFonte(f)?.let { s -> Dados.series().firstOrNull { it.serie == s } }
                Row(
                    Modifier.fillMaxWidth().clickable { editando = f }.padding(vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icone(f.icone)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(f.nome, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Texto)
                        Text(
                            if (conta != null) "→ atualiza \"${conta.nome}\"" else "→ escolher qual conta",
                            fontSize = 12.sp, color = TextoSuave,
                        )
                    }
                    Checkbox(
                        checked = f.ativa,
                        onCheckedChange = { at -> Dados.salvarAjustes(a.copy(fontes = a.fontes.map { if (it.id == f.id) it.copy(ativa = at) else it })) },
                    )
                }
            }
            TextButton(onClick = { nova = true }, modifier = Modifier.fillMaxWidth()) { Text("＋ Adicionar empresa", fontWeight = FontWeight.Bold) }
        }
        Text(
            "Quando o aviso chegar: abra o PDF da fatura no e-mail e toque em Compartilhar → Ordinator para pegar o valor certo.",
            fontSize = 11.sp, color = TextoSuave, lineHeight = 16.sp, modifier = Modifier.padding(horizontal = 20.dp).padding(bottom = 6.dp),
        )
    }

    editando?.let { f ->
        val series = Dados.series()
        Dialogo(
            onDismissRequest = { editando = null },
            title = { Text("${f.icone} ${f.nome}") },
            text = {
                Column {
                    Text("Qual conta ela atualiza?", fontSize = 13.sp, color = TextoSuave)
                    Spacer(Modifier.height(6.dp))
                    if (series.isEmpty()) {
                        Text("Cadastre antes a conta (ex.: Conta de luz, repetindo \"Valor muda\").", fontSize = 13.sp)
                    }
                    series.forEach { c ->
                        Row(
                            Modifier.fillMaxWidth().clickable {
                                Dados.salvarAjustes(a.copy(fontes = a.fontes.map { if (it.id == f.id) it.copy(serie = c.serie) else it }))
                                editando = null
                            }.padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = Dados.serieDaFonte(f) == c.serie, onClick = null)
                            Spacer(Modifier.width(8.dp))
                            Text("${c.icone} ${c.nome}")
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text("Palavras procuradas: ${f.palavras.joinToString(", ")}", fontSize = 11.sp, color = TextoSuave)
                }
            },
            confirmButton = { TextButton(onClick = { editando = null }) { Text("Fechar") } },
            dismissButton = {
                TextButton(onClick = {
                    Dados.salvarAjustes(a.copy(fontes = a.fontes.filterNot { it.id == f.id }))
                    editando = null
                }) { Text("Remover empresa", color = Vermelho) }
            },
        )
    }

    if (nova) {
        var nome by remember { mutableStateOf("") }
        var palavra by remember { mutableStateOf("") }
        Dialogo(
            onDismissRequest = { nova = false },
            title = { Text("Adicionar empresa") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Campo("Nome", nome, { nome = it }, dica = "Ex.: Claro internet")
                    Campo("Palavra que aparece no aviso", palavra, { palavra = it }, dica = "Ex.: claro")
                    Text("É a palavra que vem no e-mail ou na mensagem da empresa (de preferência o nome dela).", fontSize = 11.sp, color = TextoSuave)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (nome.isNotBlank() && palavra.isNotBlank()) {
                        val f = Fonte(novoId(), nome.trim(), "📄", listOf(palavra.trim().lowercase(BR)))
                        Dados.salvarAjustes(a.copy(fontes = a.fontes + f))
                        nova = false
                    }
                }) { Text("Adicionar") }
            },
            dismissButton = { TextButton(onClick = { nova = false }) { Text("Cancelar") } },
        )
    }
}

/** Miniatura do tema: claro, escuro ou metade de cada. */
@Composable
private fun OpcaoTema(t: TemaApp, marcado: Boolean, modifier: Modifier, onClick: () -> Unit) {
    fun faixa(claro: Color, escuro: Color) = when (t) {
        TemaApp.CLARO -> Brush.horizontalGradient(listOf(claro, claro))
        TemaApp.ESCURO -> Brush.horizontalGradient(listOf(escuro, escuro))
        TemaApp.SISTEMA -> Brush.horizontalGradient(0f to claro, 0.5f to claro, 0.5f to escuro, 1f to escuro)
    }
    Column(
        modifier.clip(RoundedCornerShape(14.dp)).border(2.dp, if (marcado) Verde else Linha, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick).padding(7.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            Modifier.fillMaxWidth().height(58.dp).clip(RoundedCornerShape(9.dp)).background(faixa(Color(0xFFF8FAFC), Color(0xFF0B1426)))
                .border(1.dp, Linha, RoundedCornerShape(9.dp)).padding(9.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(4.dp)).background(faixa(Color(0xFF0F766E), Ouro)))
            Box(Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(4.dp)).background(faixa(Color(0xFFE2E8F0), Color(0xFF2A3B5C))))
        }
        Spacer(Modifier.height(6.dp))
        Text(
            t.rotulo, fontSize = 12.sp, lineHeight = 15.sp, color = Texto, textAlign = TextAlign.Center,
            fontWeight = if (marcado) FontWeight.Bold else FontWeight.Medium,
        )
    }
}

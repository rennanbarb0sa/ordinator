package com.rennan.ordinator.ui

import android.content.ActivityNotFoundException
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rennan.ordinator.*
import kotlinx.coroutines.launch

private val VerdeOk = Color(0xFF15803D)
private val Laranja = Color(0xFFB45309)

/** Ajustes > Backup: exportar, importar e o backup automático da semana. */
@Composable
fun TelaBackup(voltar: () -> Unit) {
    val ctx = LocalContext.current
    val app = ctx.applicationContext
    val auto = remember { Backup.auto(app) }.collectAsState().value ?: EstadoAuto()
    var ocupado by remember { mutableStateOf<String?>(null) }
    var exportado by remember { mutableStateOf<ResumoBackup?>(null) }
    var previa by remember { mutableStateOf<PreviaBackup?>(null) }
    var escolherOnde by remember { mutableStateOf(false) }
    var temCopia by remember { mutableStateOf(Backup.copiaAnterior(app).exists()) }

    fun avisar(t: String) = Toast.makeText(app, t, Toast.LENGTH_LONG).show()

    // EscopoApp: sair desta tela no meio não pode deixar um backup pela metade.
    fun fazer(mensagem: String, bloco: suspend () -> Unit) {
        if (ocupado != null) return
        ocupado = mensagem
        EscopoApp.launch {
            try {
                bloco()
            } catch (e: Backup.Falha) {
                avisar(e.message!!)
            } finally {
                ocupado = null
            }
        }
    }

    fun abrir(lancar: () -> Unit) {
        try {
            lancar()
        } catch (_: ActivityNotFoundException) {
            avisar("Não achei um app de arquivos neste celular")
        }
    }

    val exportar = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { u ->
        if (u != null) fazer("Exportando…") {
            exportado = Backup.exportar(app, u)
            avisar("Backup salvo ✅")
        }
    }
    val importar = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) fazer("Abrindo o backup…") { previa = Backup.abrir(app, u) }
    }
    fun destino(u: Uri?, pasta: Boolean) {
        if (u != null) fazer("Fazendo o primeiro backup…") {
            if (!Backup.escolherDestino(app, u, pasta)) avisar("Esse lugar não deixa o app gravar sozinho. Escolha outro.")
        }
    }
    val pasta = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { destino(it, true) }
    val drive = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { destino(it, false) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 32.dp)) {
        Cabecalho("Ajustes", "Backup", voltar)

        Cartao {
            Text("Cópia manual", fontSize = 12.sp, color = TextoSuave, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BotaoAlto("📤", "Exportar tudo", true, Modifier.weight(1f)) {
                    if (ocupado == null) abrir { exportar.launch(Backup.nomeManual()) }
                }
                BotaoAlto("📥", "Importar backup", false, Modifier.weight(1f)) {
                    if (ocupado == null) abrir { importar.launch(arrayOf("*/*")) }
                }
            }
            ocupado?.let {
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(16.dp), color = Verde, strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(it, fontSize = 13.sp, color = TextoSuave)
                }
            }
            exportado?.let { r ->
                Spacer(Modifier.height(10.dp))
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Fundo).padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.size(width = 36.dp, height = 42.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFF16284A)),
                        contentAlignment = Alignment.Center,
                    ) { Text("ORD", color = Color(0xFFE7B84F), fontSize = 11.sp, fontWeight = FontWeight.ExtraBold) }
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(r.nome, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Texto)
                        Text(
                            "contas, cobranças, ajustes e ${r.comprovantes} comprovante${if (r.comprovantes == 1) "" else "s"} · ${Backup.tamanho(r.tamanho)}",
                            fontSize = 12.sp, color = TextoSuave,
                        )
                    }
                }
            }
        }

        Cartao {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Backup automático toda semana", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Texto)
                    Text(
                        "Salva uma cópia numa pasta do celular (guarda as 4 últimas) ou no Google Drive.",
                        fontSize = 12.sp, color = TextoSuave, lineHeight = 17.sp,
                    )
                }
                Spacer(Modifier.width(10.dp))
                Switch(
                    checked = auto.ligado,
                    enabled = ocupado == null,
                    onCheckedChange = { ligar ->
                        if (ligar && auto.destino.isBlank()) escolherOnde = true
                        else fazer(if (ligar) "Ligando…" else "Desligando…") { Backup.ligarAuto(app, ligar) }
                    },
                    colors = SwitchDefaults.colors(checkedTrackColor = Verde),
                )
            }
            if (auto.ligado) {
                Spacer(Modifier.height(8.dp))
                LinhaInfo(if (auto.pasta) "Pasta" else "Arquivo", "${auto.rotulo} ›", Color(0xFF16284A)) { if (ocupado == null) escolherOnde = true }
                HorizontalDivider(color = Color(0xFFF1F5F9))
                if (auto.ultimo > 0) {
                    LinhaInfo("Último backup", "✓ ${diaCurto(Backup.diaDe(auto.ultimo))}", VerdeOk)
                } else {
                    LinhaInfo("Último backup", "ainda não houve", TextoSuave)
                }
                HorizontalDivider(color = Color(0xFFF1F5F9))
                LinhaInfo(
                    "Próximo",
                    auto.proximo?.takeIf { it > hoje() }?.let { diaCurto(it) }
                        ?: if (Dados.vazio()) "quando houver contas" else "no próximo aviso diário",
                    Color(0xFF334155),
                )
                if (auto.erro.isNotBlank()) {
                    Text("⚠ ${auto.erro}", fontSize = 12.sp, color = Laranja, fontWeight = FontWeight.Bold)
                }
            }
        }

        Cartao {
            Text("Cópias automáticas no celular", fontSize = 12.sp, color = TextoSuave, fontWeight = FontWeight.SemiBold)
            LinhaInfo("Últimos 3 dias", "✓ ativas", VerdeOk)
            if (temCopia) {
                HorizontalDivider(color = Color(0xFFF1F5F9))
                LinhaInfo("Antes da última restauração", "Recuperar ›", Color(0xFF16284A)) {
                    fazer("Abrindo a cópia…") { previa = Backup.abrirCopiaAnterior(app) }
                }
            }
        }
        Text(
            "Desinstalar o app apaga as cópias do celular. O backup na pasta escolhida continua lá. " +
                "O arquivo não tem senha: quem abrir consegue ver suas contas.",
            fontSize = 11.sp, color = TextoSuave, lineHeight = 16.sp, modifier = Modifier.padding(horizontal = 20.dp),
        )
    }

    if (escolherOnde) {
        Dialogo(
            onDismissRequest = { escolherOnde = false },
            title = { Text("Onde guardar?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Onde("📁", "Pasta do celular", "Um arquivo por semana, guardando os 4 últimos.") {
                        escolherOnde = false
                        abrir { pasta.launch(null) }
                    }
                    Onde(
                        "☁️", "Google Drive",
                        "Um arquivo só, atualizado toda semana. Na tela seguinte, toque no menu ☰, escolha Drive e depois Salvar.",
                    ) {
                        escolherOnde = false
                        abrir { drive.launch("Ordinator-auto.ordinator") }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { escolherOnde = false }) { Text("Cancelar", color = TextoSuave) } },
        )
    }

    previa?.let { p ->
        Dialogo(
            onDismissRequest = { previa = null },
            title = { Text("Restaurar este backup?", fontSize = 19.sp, fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    Text(p.resumo.nome, fontSize = 13.sp, color = Color(0xFF334155))
                    Spacer(Modifier.height(12.dp))
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Fundo).padding(horizontal = 12.dp, vertical = 6.dp)) {
                        LinhaInfo("Contas", "${p.resumo.contas}", Color(0xFF334155))
                        HorizontalDivider(color = Linha)
                        LinhaInfo("Cobranças", "${p.resumo.cobrancas}", Color(0xFF334155))
                        HorizontalDivider(color = Linha)
                        LinhaInfo("Comprovantes", "${p.resumo.comprovantes}", Color(0xFF334155))
                        HorizontalDivider(color = Linha)
                        LinhaInfo("Feito em", ddmmaaaa(Backup.diaDe(p.resumo.feitoEm)), Color(0xFF334155))
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "⚠️ O que está no app agora será trocado pelo backup. Antes de trocar, o app guarda uma cópia do estado atual.",
                        fontSize = 12.sp, color = Laranja, fontWeight = FontWeight.SemiBold, lineHeight = 17.sp,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    previa = null
                    fazer("Restaurando…") {
                        Backup.restaurar(app, p)
                        temCopia = Backup.copiaAnterior(app).exists()
                        avisar("Backup restaurado ✅")
                    }
                }) { Text("Restaurar", fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { previa = null }) { Text("Cancelar", color = TextoSuave) } },
        )
    }
}

private fun diaCurto(dia: Long) = "${diaSemana(dia)}, ${ddmm(dia)}"

@Composable
private fun BotaoAlto(emoji: String, texto: String, cheio: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(14.dp)).background(if (cheio) Verde else Color.White)
            .then(if (cheio) Modifier else Modifier.border(1.dp, Linha, RoundedCornerShape(14.dp)))
            .clickable(onClick = onClick).padding(vertical = 14.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(emoji, fontSize = 22.sp)
        Text(texto, color = if (cheio) Color.White else Color(0xFF334155), fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun LinhaInfo(rotulo: String, valor: String, cor: Color, onClick: (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(rotulo, fontSize = 13.sp, color = Color(0xFF334155))
        Spacer(Modifier.width(12.dp))
        Text(valor, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = cor, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun Onde(emoji: String, titulo: String, detalhe: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Fundo).clickable(onClick = onClick).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(emoji, fontSize = 24.sp)
        Spacer(Modifier.width(12.dp))
        Column {
            Text(titulo, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Texto)
            Text(detalhe, fontSize = 12.sp, color = TextoSuave, lineHeight = 17.sp)
        }
    }
}

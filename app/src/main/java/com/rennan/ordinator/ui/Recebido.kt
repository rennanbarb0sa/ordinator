package com.rennan.ordinator.ui

import android.content.Context
import android.net.Uri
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rennan.ordinator.*
import kotlinx.coroutines.launch

/** Lê o código de um PDF ou foto (pelo tipo do arquivo). */
suspend fun lerArquivo(ctx: Context, uri: Uri): String? {
    val tipo = ctx.contentResolver.getType(uri) ?: ""
    return if (tipo.contains("pdf") || uri.toString().lowercase().endsWith(".pdf")) Leitor.pdf(ctx, uri) else Leitor.foto(ctx, uri)
}

/**
 * Fatura recebida por "Compartilhar → Ordinator". Se veio do aviso "Chegou sua conta nova",
 * já atualiza a conta certa; senão pergunta qual conta é.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolhaFatura(uri: Uri, fechar: () -> Unit, novaConta: (String) -> Unit) {
    val ctx = LocalContext.current
    var lendo by remember { mutableStateOf(true) }
    var bruto by remember { mutableStateOf<String?>(null) }
    var feita by remember { mutableStateOf<Conta?>(null) }
    var escolher by remember { mutableStateOf(false) }
    // Comprovante de pagamento (não tem código de barras): valores lidos no texto e resultado
    var comprovante by remember { mutableStateOf(false) }
    var valoresLidos by remember { mutableStateOf<List<Long>>(emptyList()) }
    var resultado by remember { mutableStateOf<String?>(null) }
    val escopo = rememberCoroutineScope()
    val ehPdf = remember(uri) { (ctx.contentResolver.getType(uri) ?: "").contains("pdf") || uri.toString().lowercase().endsWith(".pdf") }
    LaunchedEffect(comprovante) {
        if (comprovante) valoresLidos = Comprovantes.valores(Leitor.texto(ctx, uri, ehPdf))
    }

    LaunchedEffect(uri) {
        val lido = lerArquivo(ctx, uri)
        bruto = lido
        lendo = false
        if (lido == null) comprovante = true
        if (lido != null) {
            val alvo = Dados.serieAlvo?.let { Dados.abertaDaSerie(it) }
            Dados.serieAlvo = null
            if (alvo != null) feita = Dados.aplicarFatura(alvo.id, lido)
            if (feita == null) escolher = true
        }
    }

    ModalBottomSheet(onDismissRequest = fechar, containerColor = Fundo) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 28.dp).verticalScroll(rememberScrollState())) {
            Text(if (comprovante) "Comprovante recebido" else "Fatura recebida", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Texto)
            Spacer(Modifier.height(12.dp))
            when {
                resultado != null -> {
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(0xFFECFDF5))
                            .border(1.dp, Color(0xFF86EFAC), RoundedCornerShape(14.dp)).padding(14.dp),
                    ) { Text(resultado!!, fontWeight = FontWeight.Bold, color = Color(0xFF15803D), fontSize = 15.sp, lineHeight = 21.sp) }
                    Spacer(Modifier.height(12.dp))
                    BotaoGrande("Pronto", Verde, onClick = fechar)
                }
                comprovante -> {
                    val h = hoje()
                    val contas = Dados.visiveis(Dados.contas.collectAsState().value).filter { !it.paga }
                        .sortedWith(compareBy<Conta>({ it.valor !in valoresLidos }, { it.vencimento }))
                    val pessoas = Dados.cobrancas.collectAsState().value.filter { !it.quitada }
                    Text("Comprovante de pagamento 📎", color = Anil, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    if (valoresLidos.isNotEmpty()) {
                        Text("Valor no comprovante: ${valoresLidos.joinToString(" / ") { dinheiro(it) }}", color = TextoSuave, fontSize = 12.sp)
                    }
                    Spacer(Modifier.height(10.dp))
                    Text("Qual conta você pagou?", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Texto)
                    Spacer(Modifier.height(8.dp))
                    if (contas.isEmpty()) Text("Nenhuma conta em aberto.", color = TextoSuave, fontSize = 13.sp)
                    contas.forEach { c ->
                        Row(
                            Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(RoundedCornerShape(12.dp)).background(Color.White)
                                .clickable {
                                    escopo.launch {
                                        val nome = Comprovantes.guardar(ctx, uri)
                                        if (nome != null) {
                                            Dados.anexarComprovante(c.id, nome)
                                            resultado = "✓ ${c.nome} paga, com comprovante 📎\n${dinheiro(c.valor)}"
                                        }
                                    }
                                }
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icone(c.icone)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(c.nome, fontWeight = FontWeight.SemiBold, color = Texto)
                                Text(descricaoConta(c), fontSize = 12.sp, color = TextoSuave)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(dinheiro(c.valor), fontWeight = FontWeight.Bold, color = Texto)
                                if (c.valor in valoresLidos) Text("✓ mesmo valor", fontSize = 11.sp, color = Color(0xFF15803D), fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    if (pessoas.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        Text("Ou recebi de alguém (cobrança)", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Texto)
                        Spacer(Modifier.height(8.dp))
                        pessoas.forEach { p ->
                            val devido = p.aCobrar(h)
                            val valor = if (devido in valoresLidos) devido else valoresLidos.maxOrNull() ?: devido
                            Row(
                                Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(RoundedCornerShape(12.dp)).background(Color.White)
                                    .clickable {
                                        escopo.launch {
                                            val nome = Comprovantes.guardar(ctx, uri)
                                            if (nome != null) {
                                                Dados.registrarPagamento(p.id, valor, nome)
                                                resultado = "✓ Pagamento de ${p.primeiroNome} anotado 📎\n${dinheiro(valor)}"
                                            }
                                        }
                                    }
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Avatar(p.nome)
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(p.nome, fontWeight = FontWeight.SemiBold, color = Texto)
                                    Text(p.rotuloParcela(h).ifEmpty { p.descricao }, fontSize = 12.sp, color = TextoSuave)
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(dinheiro(valor), fontWeight = FontWeight.Bold, color = Texto)
                                    if (devido in valoresLidos) Text("✓ mesmo valor", fontSize = 11.sp, color = Color(0xFF15803D), fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
                lendo -> {
                    Text("Lendo o código de barras…", color = TextoSuave)
                    Spacer(Modifier.height(10.dp))
                    LinearProgressIndicator(Modifier.fillMaxWidth(), color = Verde)
                }
                bruto == null -> {
                    Text(
                        "Não achei o código de barras nem o Pix nesse arquivo. Tente o PDF original da fatura " +
                            "ou uma foto bem de perto do código.",
                        color = Color(0xFFB45309), lineHeight = 20.sp,
                    )
                    Spacer(Modifier.height(14.dp))
                    BotaoGrande("OK", Verde, onClick = fechar)
                }
                feita != null && !escolher -> {
                    val c = feita!!
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(0xFFECFDF5))
                            .border(1.dp, Color(0xFF86EFAC), RoundedCornerShape(14.dp)).padding(14.dp),
                    ) {
                        Text("✓ ${c.nome} atualizada", fontWeight = FontWeight.Bold, color = Color(0xFF15803D), fontSize = 15.sp)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "${dinheiro(c.valor)} · vence ${ddmmaaaa(c.vencimento)}\nValor exato · código pronto para copiar e pagar",
                            color = Color(0xFF166534), fontSize = 13.sp, lineHeight = 19.sp,
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    BotaoGrande("Pronto", Verde, onClick = fechar)
                    Spacer(Modifier.height(8.dp))
                    BotaoGrande("Era outra conta", Verde, contorno = true) { escolher = true }
                }
                else -> {
                    val b = bruto!!
                    val resumo = Boleto.ler(b)?.let { l ->
                        listOfNotNull(l.valor?.let { dinheiro(it) }, l.vencimento?.let { "vence ${ddmmaaaa(it)}" }, l.banco).joinToString(" · ")
                    } ?: Pix.ler(b)?.let { p -> listOfNotNull(p.valor?.let { dinheiro(it) }, p.recebedor).joinToString(" · ") } ?: ""
                    Text("Código lido ✓ $resumo", color = Verde, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Spacer(Modifier.height(10.dp))
                    Text("Qual conta é essa?", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Texto)
                    Spacer(Modifier.height(8.dp))
                    // Primeiro as que se repetem (luz, água...), depois as outras, todas em aberto.
                    val contas = Dados.visiveis(Dados.contas.collectAsState().value).filter { !it.paga }
                        .sortedWith(compareBy<Conta>({ it.tipo == Tipo.UNICA }, { it.vencimento }))
                    contas.forEach { c ->
                        Row(
                            Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(RoundedCornerShape(12.dp)).background(Color.White)
                                .clickable {
                                    feita = Dados.aplicarFatura(c.id, b)
                                    escolher = false
                                }
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icone(c.icone)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(c.nome, fontWeight = FontWeight.SemiBold, color = Texto)
                                Text(descricaoConta(c), fontSize = 12.sp, color = TextoSuave)
                            }
                            Text((if (c.estimado) "~" else "") + dinheiro(c.valor), fontWeight = FontWeight.Bold, color = Texto)
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    BotaoGrande("＋ Criar conta nova com esta fatura", Verde, contorno = true) { novaConta(b) }
                    Spacer(Modifier.height(8.dp))
                    BotaoGrande("📎 Na verdade é um comprovante (já paguei)", Anil, contorno = true) { comprovante = true }
                }
            }
        }
    }
}

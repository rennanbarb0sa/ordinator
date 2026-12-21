package com.rennan.ordinator.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rennan.ordinator.*
import kotlinx.coroutines.launch
import java.time.LocalDate

private val ICONES = listOf("💡", "💧", "📶", "💳", "🚗", "🏠", "📱", "🎓", "🏥", "🛒", "📺", "📄")

private enum class Entrada(val rotulo: String) { DIGITAR("✍️ Digitar"), BOLETO("📷 Boleto"), PIX("⚡ Pix") }

@Composable
fun TelaNovaConta(id: String?, voltar: () -> Unit, codigoInicial: String? = null) {
    val ctx = LocalContext.current
    val escopo = rememberCoroutineScope()
    val area = LocalClipboardManager.current
    val original = remember(id) { id?.let { Dados.conta(it) } }

    var entrada by remember { mutableStateOf(if (original?.forma == Forma.PIX) Entrada.PIX else if (original?.forma == Forma.BOLETO) Entrada.BOLETO else Entrada.DIGITAR) }
    var nome by remember { mutableStateOf(original?.nome ?: "") }
    var valor by remember { mutableStateOf(original?.let { valorCampo(it.valor) } ?: "") }
    var venc by remember { mutableLongStateOf(original?.vencimento ?: hoje()) }
    var tipo by remember { mutableStateOf(original?.tipo ?: Tipo.UNICA) }
    var parcela by remember { mutableStateOf(original?.parcela?.takeIf { it > 0 }?.toString() ?: "1") }
    var total by remember { mutableStateOf(original?.totalParcelas?.takeIf { it > 0 }?.toString() ?: "") }
    var icone by remember { mutableStateOf(original?.icone ?: "📄") }
    var forma by remember { mutableStateOf(original?.forma ?: Forma.OUTRO) }
    var codigo by remember { mutableStateOf(original?.codigo ?: "") }
    var textoCodigo by remember { mutableStateOf(original?.codigo ?: "") }
    var status by remember { mutableStateOf<String?>(null) }
    var autoValor by remember { mutableStateOf(false) }
    var autoVenc by remember { mutableStateOf(false) }
    var lendo by remember { mutableStateOf(false) }
    var escolherData by remember { mutableStateOf(false) }

    /** Recebe o que foi lido (câmera, foto, PDF ou colado) e preenche o que der. */
    fun aplicar(bruto: String?, silencioso: Boolean = false) {
        lendo = false
        if (bruto.isNullOrBlank()) {
            if (!silencioso) status = "Não encontrei um código. Tente de novo mais perto ou cole a linha."
            return
        }
        val t = bruto.trim()
        val pix = Pix.ler(t)
        if (pix != null) {
            forma = Forma.PIX; codigo = t; textoCodigo = t; entrada = Entrada.PIX
            pix.valor?.let { valor = valorCampo(it); autoValor = true }
            if (nome.isBlank()) pix.recebedor?.let { nome = it }
            status = "✓ Pix lido" + (pix.recebedor?.let { " — $it" } ?: "")
            return
        }
        val b = Boleto.ler(t)
        if (b != null) {
            forma = Forma.BOLETO; codigo = b.linha; textoCodigo = Boleto.formatar(b.linha); entrada = Entrada.BOLETO
            b.valor?.let { valor = valorCampo(it); autoValor = true }
            b.vencimento?.let { venc = it; autoVenc = true }
            if (nome.isBlank()) b.banco?.let { nome = "Boleto $it" }
            status = "✓ Código lido" + (b.banco?.let { " — $it" } ?: "") + if (b.vencimento == null) " · escolha o vencimento" else ""
            return
        }
        if (!silencioso) status = "Esse código não parece boleto nem Pix."
    }

    // Veio de uma fatura compartilhada: já preenche com o código lido.
    LaunchedEffect(codigoInicial) { if (codigoInicial != null) aplicar(codigoInicial) }

    val fotoLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) { lendo = true; escopo.launch { aplicar(Leitor.foto(ctx, uri)) } }
    }
    val pdfLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) { lendo = true; escopo.launch { aplicar(Leitor.pdf(ctx, uri)) } }
    }
    fun camera() { lendo = true; Leitor.camera(ctx) { aplicar(it) } }

    Column(Modifier.fillMaxSize()) {
        Cabecalho("", if (original == null) "Nova conta" else "Editar conta", voltar = voltar)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            Box(Modifier.padding(horizontal = 16.dp).padding(bottom = 14.dp)) {
                Opcoes(Entrada.entries.toList(), entrada, { it.rotulo }) { entrada = it; status = null }
            }

            when (entrada) {
                Entrada.DIGITAR -> {}
                Entrada.BOLETO -> Cartao {
                    Text("Leia o código de barras do boleto", fontWeight = FontWeight.SemiBold, color = Texto)
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BotaoLeitura("📷", "Câmera", Modifier.weight(1f)) { camera() }
                        BotaoLeitura("🖼️", "Foto", Modifier.weight(1f)) {
                            fotoLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        }
                        BotaoLeitura("📄", "PDF", Modifier.weight(1f)) { pdfLauncher.launch(arrayOf("application/pdf")) }
                    }
                    Spacer(Modifier.height(12.dp))
                    Campo(
                        "Ou cole / digite a linha digitável", textoCodigo,
                        { textoCodigo = it; if (it.count { ch -> ch.isDigit() } >= 44) aplicar(it, silencioso = true) },
                        teclado = KeyboardType.Number, dica = "00190.00009 01234...", linhas = 2,
                    )
                }
                Entrada.PIX -> Cartao {
                    Text("Pix copia e cola ou QR Code", fontWeight = FontWeight.SemiBold, color = Texto)
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BotaoLeitura("📋", "Colar", Modifier.weight(1f)) {
                            val t = area.getText()?.text
                            if (t.isNullOrBlank()) status = "A área de transferência está vazia." else aplicar(t)
                        }
                        BotaoLeitura("📷", "Ler QR", Modifier.weight(1f)) { camera() }
                        BotaoLeitura("🖼️", "Foto", Modifier.weight(1f)) {
                            fotoLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Campo(
                        "Código Pix", textoCodigo,
                        { textoCodigo = it; if (Pix.eh(it)) aplicar(it, silencioso = true) },
                        dica = "00020126...", linhas = 2,
                    )
                }
            }

            if (lendo) {
                LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 10.dp), color = Verde)
            }
            status?.let {
                Text(
                    it, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    color = if (it.startsWith("✓")) Verde else Color(0xFFB45309),
                    modifier = Modifier.padding(horizontal = 20.dp).padding(bottom = 10.dp),
                )
            }

            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Campo("Nome", nome, { nome = it }, dica = "Ex.: Conta de luz — Equatorial")
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Campo("Valor", valor, { valor = it; autoValor = false }, Modifier.weight(1f), KeyboardType.Decimal, auto = autoValor, dica = "0,00")
                    CampoBotao("Vencimento", ddmmaaaa(venc), Modifier.weight(1f), auto = autoVenc) { escolherData = true }
                }

                Column {
                    Text("Repetir", fontSize = 12.sp, color = TextoSuave, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    Opcoes(Tipo.entries.toList(), tipo, { it.rotulo }) { tipo = it }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        when (tipo) {
                            Tipo.UNICA -> "Paga uma vez só."
                            Tipo.FIXA -> "Mesmo valor todo mês, no mesmo dia (internet, aluguel, streaming)."
                            Tipo.VARIAVEL -> "Todo mês no mesmo dia; o app pede o valor novo (luz, água)."
                            Tipo.PARCELADA -> "Conta as parcelas e para na última (carro, financiamento)."
                        },
                        fontSize = 12.sp, color = TextoSuave,
                    )
                }
                if (tipo == Tipo.PARCELADA) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Campo("Esta é a parcela", parcela, { parcela = it.filter { c -> c.isDigit() } }, Modifier.weight(1f), KeyboardType.Number)
                        Campo("De quantas", total, { total = it.filter { c -> c.isDigit() } }, Modifier.weight(1f), KeyboardType.Number, dica = "48")
                    }
                }

                Column {
                    Text("Ícone", fontSize = 12.sp, color = TextoSuave, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    ICONES.chunked(6).forEach { linha ->
                        Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            linha.forEach { e ->
                                Box(
                                    Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(12.dp))
                                        .background(if (e == icone) Color(0xFFCCFBF1) else Color.White)
                                        .clickable { icone = e },
                                    contentAlignment = Alignment.Center,
                                ) { Text(e, fontSize = 20.sp) }
                            }
                        }
                    }
                }

                Text(
                    "🔔 Aviso ${Dados.ajustes.value.diasAntes} dias antes e todo dia se atrasar (muda em Ajustes).",
                    fontSize = 12.sp, color = TextoSuave,
                )

                BotaoGrande(if (original == null) "Salvar conta" else "Salvar alterações", Verde) {
                    val v = lerDinheiro(valor)
                    val p = parcela.toIntOrNull() ?: 1
                    val t = total.toIntOrNull() ?: 0
                    when {
                        nome.isBlank() -> Toast.makeText(ctx, "Coloque um nome", Toast.LENGTH_SHORT).show()
                        v == null || v <= 0 -> Toast.makeText(ctx, "Coloque o valor", Toast.LENGTH_SHORT).show()
                        tipo == Tipo.PARCELADA && (t < 1 || p < 1 || p > t) -> Toast.makeText(ctx, "Confira as parcelas", Toast.LENGTH_SHORT).show()
                        else -> {
                            val idConta = original?.id ?: novoId()
                            Dados.salvarConta(
                                Conta(
                                    id = idConta,
                                    serie = original?.serie ?: idConta,
                                    nome = nome.trim(),
                                    icone = icone,
                                    valor = v,
                                    vencimento = venc,
                                    dia = LocalDate.ofEpochDay(venc).dayOfMonth,
                                    tipo = tipo,
                                    parcela = if (tipo == Tipo.PARCELADA) p else 0,
                                    totalParcelas = if (tipo == Tipo.PARCELADA) t else 0,
                                    forma = forma,
                                    codigo = codigo,
                                    paga = original?.paga ?: false,
                                    pagaEm = original?.pagaEm ?: 0,
                                    estimado = false,
                                ),
                            )
                            voltar()
                        }
                    }
                }
            }
        }
    }

    if (escolherData) SeletorData(venc, { venc = it; autoVenc = false }) { escolherData = false }
}

@Composable
private fun BotaoLeitura(emoji: String, texto: String, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(14.dp)).background(Color(0xFF1E293B)).clickable(onClick = onClick).padding(vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(emoji, fontSize = 22.sp)
        Text(texto, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

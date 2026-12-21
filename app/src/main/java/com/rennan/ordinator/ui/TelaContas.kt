package com.rennan.ordinator.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rennan.ordinator.*
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter

@Composable
fun TelaContas(abrirConta: String?, aoAbrirConta: () -> Unit, editar: (String?) -> Unit) {
    val todas by Dados.contas.collectAsState()
    val contas = Dados.visiveis(todas)
    val ajustes by Dados.ajustes.collectAsState()
    val h = hoje()
    val mes = YearMonth.now()
    val fimMes = mes.atEndOfMonth().toEpochDay()

    val abertas = contas.filter { !it.paga }
    val vencidas = abertas.filter { it.vencimento < h }.sortedBy { it.vencimento }
    val proximas = abertas.filter { it.vencimento in h..(h + ajustes.diasAntes) }.sortedBy { it.vencimento }
    val depois = abertas.filter { it.vencimento > h + ajustes.diasAntes }.sortedBy { it.vencimento }
    val pagasMes = contas.filter { it.paga && YearMonth.from(LocalDate.ofEpochDay(it.pagaEm)) == mes }.sortedByDescending { it.pagaEm }
    val faltaMes = abertas.filter { it.vencimento <= fimMes }.sumOf { it.valor }

    var aberta by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(abrirConta) {
        if (abrirConta != null) {
            aberta = abrirConta
            aoAbrirConta()
        }
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(contentPadding = PaddingValues(bottom = 100.dp)) {
            item {
                val nome = ajustes.nome.trim().substringBefore(' ')
                Cabecalho(
                    sub = mes.format(DateTimeFormatter.ofPattern("MMMM yyyy", BR)).replaceFirstChar { it.titlecase(BR) },
                    titulo = if (nome.isBlank()) "Minhas contas" else "Olá, $nome 👋",
                )
                CartaoTotal(
                    "Falta pagar este mês", dinheiro(faltaMes),
                    listOfNotNull(
                        vencidas.size.takeIf { it > 0 }?.let { "🔴 $it vencida${if (it > 1) "s" else ""}" },
                        proximas.size.takeIf { it > 0 }?.let { "🟡 $it em ${ajustes.diasAntes} dias" },
                        pagasMes.size.takeIf { it > 0 }?.let { "✅ $it paga${if (it > 1) "s" else ""}" },
                    ),
                    Verde, VerdeClaro,
                )
            }
            if (contas.isEmpty()) item { Vazio("🧾", "Nenhuma conta ainda.\nToque no + para cadastrar a primeira.") }

            fun secao(titulo: String, extra: String, lista: List<Conta>) {
                if (lista.isEmpty()) return
                item { Secao(titulo, extra) }
                items(lista, key = { it.id }) { c -> LinhaConta(c, h, ajustes.diasAntes) { aberta = c.id } }
            }
            secao("Vencidas", "avisando todo dia", vencidas)
            secao("Próximos ${ajustes.diasAntes} dias", "", proximas)
            secao("Mais adiante", "", depois)
            secao("Pagas este mês", "", pagasMes)
        }

        FloatingActionButton(
            onClick = { editar(null) },
            containerColor = Verde,
            contentColor = Color.White,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp),
        ) { Icon(Icons.Filled.Add, "Nova conta") }
    }

    aberta?.let { id ->
        val c = contas.firstOrNull { it.id == id }
        if (c == null) aberta = null else FolhaConta(c, fechar = { aberta = null }, editar = { aberta = null; editar(c.id) })
    }
}

fun descricaoConta(c: Conta): String {
    val partes = mutableListOf<String>()
    partes += when {
        c.paga -> "Paga em ${ddmm(c.pagaEm)}"
        else -> "Vence ${ddmm(c.vencimento)}"
    }
    if (c.tipo == Tipo.PARCELADA && c.totalParcelas > 0) partes += "Parcela ${c.parcela}/${c.totalParcelas}"
    else if (c.tipo == Tipo.FIXA || c.tipo == Tipo.VARIAVEL) partes += "todo mês"
    when (c.forma) {
        Forma.BOLETO -> partes += "boleto"
        Forma.PIX -> partes += "Pix"
        Forma.OUTRO -> {}
    }
    return partes.joinToString(" · ")
}

@Composable
fun LinhaConta(c: Conta, h: Long, diasAntes: Int, onClick: () -> Unit) {
    val falta = c.vencimento - h
    val (estado, etiqueta) = when {
        c.paga -> Estado.PAGO to "paga"
        falta < 0 -> Estado.ATRASADO to "${dias(-falta)} atrasada"
        falta == 0L -> Estado.ATRASADO to "vence hoje"
        falta <= diasAntes -> Estado.PERTO to "em ${dias(falta)}"
        else -> Estado.NORMAL to ddmm(c.vencimento)
    }
    Item(
        estado = estado,
        titulo = c.nome,
        sub = descricaoConta(c),
        valor = (if (c.estimado && !c.paga) "~" else "") + dinheiro(c.valor),
        etiqueta = etiqueta,
        inicio = { Icone(c.icone) },
        onClick = onClick,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolhaConta(c: Conta, fechar: () -> Unit, editar: () -> Unit) {
    val ctx = LocalContext.current
    var novoValor by remember(c.id) { mutableStateOf(valorCampo(c.valor)) }
    var apagar by remember { mutableStateOf(false) }
    val escopo = rememberCoroutineScope()
    var lendo by remember { mutableStateOf(false) }
    val faturaLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            lendo = true
            escopo.launch {
                val lido = lerArquivo(ctx, uri)
                lendo = false
                val nova = lido?.let { Dados.aplicarFatura(c.id, it) }
                Toast.makeText(
                    ctx,
                    if (nova != null) "✓ ${dinheiro(nova.valor)} · vence ${ddmm(nova.vencimento)}" else "Não achei o código de barras nesse arquivo",
                    Toast.LENGTH_LONG,
                ).show()
            }
        }
    }

    ModalBottomSheet(onDismissRequest = fechar, containerColor = Fundo) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp).padding(bottom = 28.dp)) {
            Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icone(c.icone)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(c.nome, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Texto)
                    Text(descricaoConta(c), fontSize = 13.sp, color = TextoSuave)
                }
            }
            Spacer(Modifier.height(14.dp))
            Cartao {
                Row {
                    Column(Modifier.weight(1f)) {
                        Text(if (c.estimado) "Valor (estimado)" else "Valor", fontSize = 12.sp, color = TextoSuave)
                        Text(dinheiro(c.valor), fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = Texto)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("Vencimento", fontSize = 12.sp, color = TextoSuave)
                        Text(ddmmaaaa(c.vencimento), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Texto)
                        Text(diaSemana(c.vencimento), fontSize = 12.sp, color = TextoSuave)
                    }
                }
            }

            if (!c.paga && (c.estimado || c.tipo == Tipo.VARIAVEL)) {
                Row(Modifier.padding(horizontal = 16.dp).padding(bottom = 12.dp), verticalAlignment = Alignment.Bottom) {
                    Campo("Valor deste mês", novoValor, { novoValor = it }, Modifier.weight(1f), KeyboardType.Decimal, dica = "0,00")
                    Spacer(Modifier.width(10.dp))
                    Button(
                        onClick = {
                            val v = lerDinheiro(novoValor)
                            if (v != null && v > 0) {
                                Dados.salvarConta(c.copy(valor = v, estimado = false))
                                Toast.makeText(ctx, "Valor atualizado", Toast.LENGTH_SHORT).show()
                            }
                        },
                        modifier = Modifier.height(56.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Verde),
                    ) { Text("Salvar") }
                }
            }

            if (c.codigo.isNotBlank()) {
                Cartao {
                    Text(if (c.forma == Forma.PIX) "Pix copia e cola" else "Linha digitável", fontSize = 12.sp, color = TextoSuave)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        if (c.forma == Forma.BOLETO) Boleto.formatar(c.codigo) else c.codigo.take(90) + if (c.codigo.length > 90) "…" else "",
                        fontSize = 13.sp, fontFamily = FontFamily.Monospace, color = Texto, lineHeight = 18.sp,
                    )
                    Spacer(Modifier.height(10.dp))
                    BotaoGrande("📋 Copiar código", Verde, contorno = true) {
                        ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Código", c.codigo))
                        Toast.makeText(ctx, "Código copiado — cole no app do banco", Toast.LENGTH_SHORT).show()
                    }
                }
            }

            if (c.paga) {
                Cartao {
                    if (c.comprovante.isBlank()) {
                        Text("Anexar o comprovante? (opcional)", fontSize = 12.sp, color = TextoSuave, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(8.dp))
                        BotoesComprovante { nome ->
                            Dados.anexarComprovante(c.id, nome)
                            Toast.makeText(ctx, "Comprovante guardado 📎", Toast.LENGTH_SHORT).show()
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "Dica: no app do banco, em \"Compartilhar comprovante\", escolha Ordinator.",
                            fontSize = 11.sp, color = TextoSuave,
                        )
                    } else {
                        Text("Comprovante", fontSize = 12.sp, color = TextoSuave, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(8.dp))
                        CartaoComprovante(
                            c.comprovante, "Comprovante de pagamento",
                            "Pago em ${ddmm(c.pagaEm)} · ${dinheiro(c.valor)}",
                            "Comprovante: ${c.nome} — ${dinheiro(c.valor)}, pago em ${ddmmaaaa(c.pagaEm)}",
                            remover = {
                                Comprovantes.apagar(ctx, c.comprovante)
                                Dados.salvarConta(c.copy(comprovante = ""))
                            },
                        )
                    }
                }
            }
            val anteriores = if (c.tipo != Tipo.UNICA) Dados.pagasDaSerie(c).take(6) else emptyList()
            if (anteriores.isNotEmpty()) {
                Cartao {
                    Text("Pagamentos anteriores", fontSize = 12.sp, color = TextoSuave, fontWeight = FontWeight.SemiBold)
                    anteriores.forEach { a ->
                        val mes = LocalDate.ofEpochDay(a.vencimento).format(DateTimeFormatter.ofPattern("MMMM", BR)).replaceFirstChar { it.titlecase(BR) }
                        Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("$mes · ${dinheiro(a.valor)}", fontSize = 13.sp, color = Color(0xFF334155), modifier = Modifier.weight(1f))
                            if (a.comprovante.isNotBlank()) {
                                TextButton(onClick = { Comprovantes.ver(ctx, a.comprovante) }) { Text("📎 ver", color = Anil, fontWeight = FontWeight.Bold) }
                            } else {
                                Text("sem comprovante", fontSize = 12.sp, color = Color(0xFF94A3B8))
                            }
                        }
                    }
                }
            }

            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!c.paga) {
                    BotaoGrande(if (lendo) "Lendo a fatura…" else "📄 Ler fatura (PDF ou foto)", Verde, contorno = true) {
                        if (!lendo) faturaLauncher.launch(arrayOf("application/pdf", "image/*"))
                    }
                }
                if (c.paga) {
                    BotaoGrande("Desfazer pagamento", Verde, contorno = true) {
                        Comprovantes.apagar(ctx, c.comprovante)
                        Dados.salvarConta(c.copy(paga = false, pagaEm = 0, comprovante = ""))
                        fechar()
                    }
                } else {
                    BotaoGrande("✅ Já paguei", Verde) {
                        Dados.marcarPaga(c.id, true)
                        Toast.makeText(ctx, "Marcada como paga ✅", Toast.LENGTH_SHORT).show()
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BotaoGrande("✏️ Editar", Verde, Modifier.weight(1f), contorno = true, onClick = editar)
                    BotaoGrande("🗑️ Apagar", Verde, Modifier.weight(1f), contorno = true) { apagar = true }
                }
            }
        }
    }

    if (apagar) {
        val repete = c.tipo != Tipo.UNICA
        AlertDialog(
            onDismissRequest = { apagar = false },
            title = { Text("Apagar ${c.nome}?") },
            text = { Text(if (repete) "Esta conta se repete todo mês. Quer apagar só esta ou parar de repetir?" else "Não dá para desfazer.") },
            confirmButton = {
                TextButton(onClick = { Dados.apagarConta(c.id, proximas = repete); apagar = false; fechar() }) {
                    Text(if (repete) "Esta e as próximas" else "Apagar", color = Vermelho)
                }
            },
            dismissButton = {
                Row {
                    if (repete) TextButton(onClick = { Dados.apagarConta(c.id, proximas = false); apagar = false; fechar() }) { Text("Só esta") }
                    TextButton(onClick = { apagar = false }) { Text("Cancelar") }
                }
            },
        )
    }
}

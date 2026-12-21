package com.rennan.ordinator.ui

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.provider.ContactsContract
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rennan.ordinator.*

// ---------- Lista: quem me deve ----------

@Composable
fun TelaCobrancas(abrir: (String) -> Unit, cobrar: (String) -> Unit, nova: () -> Unit) {
    val lista by Dados.cobrancas.collectAsState()
    val h = hoje()
    val abertas = lista.filter { !it.quitada }
    val atrasados = abertas.filter { it.vencAtual < h }.sortedBy { it.vencAtual }
    val emAberto = abertas.filter { it.vencAtual >= h }.sortedBy { it.vencAtual }
    val quitados = lista.filter { it.quitada }.sortedByDescending { it.pagamentos.maxOfOrNull { p -> p.dia } ?: 0 }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(contentPadding = PaddingValues(bottom = 100.dp)) {
            item {
                Cabecalho("Cobranças", "A receber")
                CartaoTotal(
                    "Total que te devem", dinheiro(abertas.sumOf { it.falta }),
                    listOfNotNull(
                        atrasados.size.takeIf { it > 0 }?.let { "🔴 $it atrasado${if (it > 1) "s" else ""}" },
                        emAberto.size.takeIf { it > 0 }?.let { "🟡 $it em aberto" },
                        quitados.size.takeIf { it > 0 }?.let { "✅ $it quitado${if (it > 1) "s" else ""}" },
                    ),
                    Anil, AnilClaro,
                )
            }
            if (lista.isEmpty()) item { Vazio("🤝", "Ninguém te deve (ainda).\nToque no + para anotar quem te deve.") }

            fun secao(titulo: String, itens: List<Cobranca>) {
                if (itens.isEmpty()) return
                item { Secao(titulo) }
                items(itens, key = { it.id }) { c -> LinhaCobranca(c, h, { abrir(c.id) }, { cobrar(c.id) }) }
            }
            secao("Atrasados", atrasados)
            secao("Em aberto", emAberto)
            secao("Quitados", quitados)
        }
        FloatingActionButton(
            onClick = nova,
            containerColor = Anil,
            contentColor = Color.White,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp),
        ) { Icon(Icons.Filled.Add, "Nova cobrança") }
    }
}

@Composable
private fun LinhaCobranca(c: Cobranca, h: Long, abrir: () -> Unit, cobrar: () -> Unit) {
    val venc = c.vencAtual
    val atraso = h - venc
    val (estado, etiqueta) = when {
        c.quitada -> Estado.PAGO to "quitado"
        atraso > 0 -> Estado.ATRASADO to dias(atraso)
        atraso == 0L -> Estado.PERTO to "hoje"
        atraso >= -5 -> Estado.PERTO to "em ${dias(-atraso)}"
        else -> Estado.NORMAL to ddmm(venc)
    }
    val sub = buildString {
        if (c.descricao.isNotBlank()) append(c.descricao).append(" · ")
        if (!c.quitada && c.parcelado) append(c.rotuloParcela(h).replaceFirstChar { it.uppercase() }).append(" · ")
        append(if (c.quitada) "quitado" else if (atraso > 0) "era p/ ${ddmm(venc)}" else "combinado p/ ${ddmm(venc)}")
    }
    Item(
        estado = estado,
        titulo = c.nome,
        sub = sub,
        valor = dinheiro(if (c.quitada) c.valor else c.falta),
        etiqueta = etiqueta,
        inicio = { Avatar(c.nome) },
        onClick = abrir,
        whats = if (c.quitada) null else cobrar,
    )
}

// ---------- Ficha da pessoa ----------

@Composable
fun TelaPessoa(id: String, voltar: () -> Unit, cobrar: () -> Unit, editar: () -> Unit) {
    val ctx = LocalContext.current
    val lista by Dados.cobrancas.collectAsState()
    val c = lista.firstOrNull { it.id == id }
    if (c == null) {
        LaunchedEffect(Unit) { voltar() }
        return
    }
    val h = hoje()
    val atraso = (h - c.vencAtual).coerceAtLeast(0)
    var pagar by remember { mutableStateOf(false) }
    var apagar by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        Cabecalho("", "", voltar = voltar) {
            TextButton(onClick = editar) { Text("Editar", color = Anil) }
            TextButton(onClick = { apagar = true }) { Text("Apagar", color = Vermelho) }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            Column(Modifier.fillMaxWidth().padding(bottom = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Avatar(c.nome, 64)
                Spacer(Modifier.height(8.dp))
                Text(c.nome, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Texto)
                Text(c.telefone.ifBlank { "sem telefone" }, fontSize = 13.sp, color = TextoSuave)
                if (c.descricao.isNotBlank()) Text(c.descricao, fontSize = 13.sp, color = TextoSuave)
            }
            Cartao {
                Row {
                    Numero("Deve", dinheiro(c.falta), Texto, Modifier.weight(1f))
                    Numero("Já pagou", dinheiro(c.pago), Color(0xFF15803D), Modifier.weight(1f))
                    Numero(
                        if (c.quitada) "Situação" else "Atraso",
                        if (c.quitada) "Quitado" else if (atraso > 0) dias(atraso) else "em dia",
                        if (atraso > 0 && !c.quitada) Color(0xFFB91C1C) else Texto,
                        Modifier.weight(1f),
                    )
                }
            }

            if (c.parcelado) {
                val pagas = (0 until c.n).count { c.parcelaPaga(it) }
                Secao("Parcelas", "$pagas de ${c.n} pagas")
                Cartao {
                    LinearProgressIndicator(
                        progress = { pagas.toFloat() / c.n },
                        modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(6.dp)),
                        color = Anil,
                        trackColor = Color(0xFFE2E8F0),
                        drawStopIndicator = {},
                    )
                    Spacer(Modifier.height(6.dp))
                    (0 until c.n).forEach { i ->
                        val v = c.vencDaParcela(i)
                        val paga = c.parcelaPaga(i)
                        // Quanto já foi abatido desta parcela (pagamento parcial)
                        val antes = if (i == 0) 0L else c.acumulado(i - 1)
                        val parcial = (c.pago - antes).coerceIn(0, c.valorDaParcela(i))
                        val (est, txt) = when {
                            paga -> Estado.PAGO to "paga"
                            v < h -> Estado.ATRASADO to dias(h - v)
                            v == h -> Estado.PERTO to "hoje"
                            v - h <= 5 -> Estado.PERTO to "em ${dias(v - h)}"
                            else -> Estado.NORMAL to "em aberto"
                        }
                        Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier.size(30.dp).clip(RoundedCornerShape(9.dp)).background(est.fundo),
                                contentAlignment = Alignment.Center,
                            ) { Text("${i + 1}", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, color = est.texto) }
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(dinheiro(c.valorDaParcela(i)), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Texto)
                                Text(
                                    ddmmaaaa(v) + if (!paga && parcial > 0) " · já pagou ${dinheiro(parcial)}" else "",
                                    fontSize = 11.sp, color = TextoSuave,
                                )
                            }
                            Etiqueta(txt, est)
                        }
                    }
                }
            }

            Secao("Histórico")
            Cartao {
                val linhas = buildList {
                    add(
                        Triple(c.criadaEm, if (c.parcelado) {
                            "📝 Combinado ${dinheiro(c.valor)} em ${c.n}x de ${dinheiro(c.valorDaParcela(0))}"
                        } else {
                            "📝 Combinado ${dinheiro(c.valor)} para ${ddmm(c.vencimento)}"
                        }, ""),
                    )
                    c.pagamentos.forEach { add(Triple(it.dia, "✅ Pagou ${dinheiro(it.valor)}", it.comprovante)) }
                    c.eventos.forEach { add(Triple(it.dia, "💬 ${it.texto}", "")) }
                }.sortedBy { it.first }
                linhas.forEachIndexed { i, (dia, texto, comp) ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(texto, fontSize = 13.sp, color = Color(0xFF334155), modifier = Modifier.weight(1f))
                        if (comp.isNotBlank()) {
                            Text(
                                "📎 ver", fontSize = 13.sp, color = Anil, fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(end = 10.dp).clickable { Comprovantes.ver(ctx, comp) },
                            )
                        }
                        Text(ddmm(dia), fontSize = 13.sp, color = TextoSuave)
                    }
                    if (i < linhas.lastIndex) HorizontalDivider(color = Color(0xFFF1F5F9))
                }
            }

            if (!c.quitada) {
                Secao("Me lembrar de cobrar se atrasar")
                Box(Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
                    Opcoes(listOf(0, 1, 3, 7), c.lembrarCada, { if (it == 0) "Não" else if (it == 1) "Todo dia" else "A cada $it dias" }, Anil) {
                        Dados.salvarCobranca(c.copy(lembrarCada = it))
                    }
                }
                Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    BotaoGrande(
                        if (c.parcelado) "💬 Cobrar ${c.rotuloParcela(h)} pelo WhatsApp" else "💬 Cobrar pelo WhatsApp",
                        WhatsVerde, onClick = cobrar,
                    )
                    BotaoGrande("Registrar pagamento", Anil, contorno = true) { pagar = true }
                }
            }
        }
    }

    if (pagar) {
        var valor by remember { mutableStateOf(valorCampo(c.aCobrar(hoje()))) }
        var comp by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { if (comp.isNotBlank()) Comprovantes.apagar(ctx, comp); pagar = false },
            title = { Text("Quanto ${c.primeiroNome} pagou?") },
            text = {
                Column {
                    Campo("Valor", valor, { valor = it }, teclado = KeyboardType.Decimal)
                    Spacer(Modifier.height(12.dp))
                    if (comp.isBlank()) {
                        Text("Comprovante (opcional)", fontSize = 12.sp, color = TextoSuave, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(6.dp))
                        BotoesComprovante { comp = it }
                    } else {
                        Text("📎 Comprovante anexado", color = Color(0xFF15803D), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val v = lerDinheiro(valor)
                    if (v != null && v > 0) {
                        Dados.registrarPagamento(c.id, v, comp)
                        Toast.makeText(ctx, if (v >= c.falta) "Quitado! ✅" else "Pagamento anotado", Toast.LENGTH_SHORT).show()
                        pagar = false
                    }
                }) { Text("Salvar") }
            },
            dismissButton = { TextButton(onClick = { if (comp.isNotBlank()) Comprovantes.apagar(ctx, comp); pagar = false }) { Text("Cancelar") } },
        )
    }
    if (apagar) {
        AlertDialog(
            onDismissRequest = { apagar = false },
            title = { Text("Apagar ${c.nome}?") },
            text = { Text("O histórico some junto. Não dá para desfazer.") },
            confirmButton = { TextButton(onClick = { apagar = false; Dados.apagarCobranca(c.id); voltar() }) { Text("Apagar", color = Vermelho) } },
            dismissButton = { TextButton(onClick = { apagar = false }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun Numero(rotulo: String, valor: String, cor: Color, modifier: Modifier) {
    Column(modifier) {
        Text(rotulo, fontSize = 11.sp, color = TextoSuave)
        Text(valor, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = cor, maxLines = 1)
    }
}

// ---------- Mensagem de cobrança ----------

@Composable
fun TelaCobrar(id: String, voltar: () -> Unit) {
    val ctx = LocalContext.current
    val c = remember(id) { Dados.cobranca(id) }
    if (c == null) {
        LaunchedEffect(Unit) { voltar() }
        return
    }
    val ajustes by Dados.ajustes.collectAsState()
    var tom by remember { mutableStateOf(if (hoje() - c.vencAtual > 7) Tom.FIRME else Tom.NORMAL) }
    var comPix by remember { mutableStateOf(ajustes.chavePix.isNotBlank()) }
    var comValor by remember { mutableStateOf(true) }
    var comHistorico by remember { mutableStateOf(c.pago > 0) }
    var texto by remember { mutableStateOf("") }
    LaunchedEffect(tom, comPix, comValor, comHistorico, ajustes) {
        texto = WhatsApp.mensagem(c, tom, ajustes, comPix, comValor, comHistorico)
    }

    Column(Modifier.fillMaxSize()) {
        Cabecalho("", "Cobrar ${c.primeiroNome}", voltar = voltar)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            Text("Tom da mensagem", fontSize = 12.sp, color = TextoSuave, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            Opcoes(Tom.entries.toList(), tom, { it.rotulo }, Anil) { tom = it }

            Spacer(Modifier.height(14.dp))
            Text("Mensagem (pode editar)", fontSize = 12.sp, color = TextoSuave, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                value = texto,
                onValueChange = { texto = it },
                modifier = Modifier.fillMaxWidth(),
                minLines = 6,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    unfocusedContainerColor = Color(0xFFDCF8C6),
                    focusedContainerColor = Color(0xFFDCF8C6),
                    unfocusedBorderColor = Color.Transparent,
                ),
            )

            Spacer(Modifier.height(14.dp))
            Text("Incluir", fontSize = 12.sp, color = TextoSuave, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Marcador("Chave Pix", comPix, modifier = Modifier.weight(1f)) {
                    if (ajustes.chavePix.isBlank()) Toast.makeText(ctx, "Coloque sua chave Pix em Ajustes", Toast.LENGTH_SHORT).show()
                    comPix = !comPix
                }
                Marcador("Valor", comValor, modifier = Modifier.weight(1f)) { comValor = !comValor }
                Marcador("Já pago", comHistorico, modifier = Modifier.weight(1f)) { comHistorico = !comHistorico }
            }

            Spacer(Modifier.height(20.dp))
            BotaoGrande("💬 Abrir no WhatsApp", WhatsVerde) {
                WhatsApp.cobrar(ctx, c, texto)
                voltar()
            }
            Spacer(Modifier.height(8.dp))
            BotaoGrande("Copiar mensagem", Anil, contorno = true) {
                ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Cobrança", texto))
                Toast.makeText(ctx, "Mensagem copiada", Toast.LENGTH_SHORT).show()
            }
            Spacer(Modifier.height(12.dp))
            Text(
                if (c.telefone.isBlank()) "Sem telefone cadastrado: o WhatsApp vai pedir para escolher a conversa."
                else "O WhatsApp abre na conversa de ${c.primeiroNome} com a mensagem pronta — é só tocar em enviar.",
                fontSize = 12.sp, color = TextoSuave, lineHeight = 18.sp,
            )
        }
    }
}

// ---------- Cadastrar / editar quem me deve ----------

@Composable
fun TelaNovaCobranca(id: String?, voltar: () -> Unit) {
    val ctx = LocalContext.current
    val original = remember(id) { id?.let { Dados.cobranca(it) } }
    var nome by remember { mutableStateOf(original?.nome ?: "") }
    var telefone by remember { mutableStateOf(original?.telefone ?: "") }
    var descricao by remember { mutableStateOf(original?.descricao ?: "") }
    // Parcelado: o campo de valor é o de cada parcela; à vista: o total.
    var vezes by remember { mutableIntStateOf(original?.n ?: 1) }
    var vezesTexto by remember { mutableStateOf((original?.n ?: 1).let { if (it > 1) it.toString() else "4" }) }
    var valor by remember { mutableStateOf(original?.let { valorCampo(it.valorDaParcela(0)) } ?: "") }
    var venc by remember { mutableLongStateOf(original?.vencimento ?: (hoje() + 7)) }
    var lembrar by remember { mutableIntStateOf(original?.lembrarCada ?: 3) }
    var escolherData by remember { mutableStateOf(false) }

    val contato = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val uri = r.data?.data
        if (r.resultCode == Activity.RESULT_OK && uri != null) {
            runCatching {
                ctx.contentResolver.query(
                    uri,
                    arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER),
                    null, null, null,
                )?.use { cur ->
                    if (cur.moveToFirst()) {
                        if (nome.isBlank()) nome = cur.getString(0) ?: ""
                        telefone = cur.getString(1) ?: ""
                    }
                }
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        Cabecalho("", if (original == null) "Quem te deve" else "Editar cobrança", voltar = voltar)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            BotaoGrande("📇 Escolher dos contatos", Anil, contorno = true) {
                contato.launch(Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI))
            }
            Campo("Nome", nome, { nome = it }, dica = "Ex.: João")
            Campo("WhatsApp", telefone, { telefone = it }, teclado = KeyboardType.Phone, dica = "(96) 99999-9999")
            Campo("Do que é", descricao, { descricao = it }, dica = "Ex.: empréstimo, venda do celular")
            Column {
                Text("Como vai pagar", fontSize = 12.sp, color = TextoSuave, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                Opcoes(listOf(false, true), vezes > 1, { if (it) "Parcelado (todo mês)" else "De uma vez" }, Anil) { parc ->
                    vezes = if (parc) (vezesTexto.toIntOrNull() ?: 4).coerceAtLeast(2) else 1
                }
            }
            if (vezes > 1) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Campo(
                        "Quantas vezes", vezesTexto,
                        { t -> vezesTexto = t.filter { it.isDigit() }.take(2); vezesTexto.toIntOrNull()?.let { if (it >= 2) vezes = it } },
                        Modifier.weight(1f), KeyboardType.Number, dica = "4",
                    )
                    Campo("Valor de cada parcela", valor, { valor = it }, Modifier.weight(1f), KeyboardType.Decimal, dica = "200,00")
                }
                CampoBotao("1ª parcela em (as outras no mesmo dia, todo mês)", ddmmaaaa(venc)) { escolherData = true }
                val cada = lerDinheiro(valor) ?: 0
                if (cada > 0) {
                    val ultima = java.time.LocalDate.ofEpochDay(venc).plusMonths((vezes - 1).toLong()).toEpochDay()
                    Text(
                        "Total ${dinheiro(cada * vezes)} · $vezes parcelas de ${dinheiro(cada)}, de ${ddmmaaaa(venc)} a ${ddmmaaaa(ultima)}",
                        fontSize = 12.sp, color = Anil, fontWeight = FontWeight.SemiBold,
                    )
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Campo("Valor", valor, { valor = it }, Modifier.weight(1f), KeyboardType.Decimal, dica = "0,00")
                    CampoBotao("Combinado para", ddmmaaaa(venc), Modifier.weight(1f)) { escolherData = true }
                }
            }
            Column {
                Text("Me lembrar de cobrar se atrasar", fontSize = 12.sp, color = TextoSuave, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                Opcoes(listOf(0, 1, 3, 7), lembrar, { if (it == 0) "Não" else if (it == 1) "Todo dia" else "A cada $it" }, Anil) { lembrar = it }
            }
            Box(Modifier.clip(RoundedCornerShape(12.dp)).background(Color(0xFFEEF2FF)).padding(12.dp)) {
                Text(
                    if (vezes > 1) "🔔 No dia de cada parcela chega um aviso com o botão \"Cobrar no WhatsApp\", que abre a conversa com a mensagem pronta."
                    else "🔔 No dia combinado chega um aviso com o botão \"Cobrar no WhatsApp\", que abre a conversa com a mensagem pronta.",
                    fontSize = 12.sp, color = Color(0xFF3730A3), lineHeight = 18.sp,
                )
            }
            BotaoGrande(if (original == null) "Salvar" else "Salvar alterações", Anil) {
                val v = lerDinheiro(valor)
                when {
                    nome.isBlank() -> Toast.makeText(ctx, "Coloque o nome", Toast.LENGTH_SHORT).show()
                    v == null || v <= 0 -> Toast.makeText(ctx, "Coloque o valor", Toast.LENGTH_SHORT).show()
                    else -> {
                        val base = original ?: Cobranca(
                            id = novoId(), nome = "", telefone = "", descricao = "", valor = 0, vencimento = venc, criadaEm = hoje(),
                        )
                        Dados.salvarCobranca(
                            base.copy(
                                nome = nome.trim(), telefone = telefone.trim(), descricao = descricao.trim(),
                                valor = v * vezes, parcelas = vezes, vencimento = venc, lembrarCada = lembrar,
                            ),
                        )
                        voltar()
                    }
                }
            }
        }
    }
    if (escolherData) SeletorData(venc, { venc = it }) { escolherData = false }
}

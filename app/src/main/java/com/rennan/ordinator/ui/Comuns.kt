package com.rennan.ordinator.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ---------- Cores ----------
val Fundo = Color(0xFFF8FAFC)
val Texto = Color(0xFF0F172A)
val TextoSuave = Color(0xFF64748B)
val Linha = Color(0xFFE2E8F0)
val Verde = Color(0xFF0F766E)
val VerdeClaro = Color(0xFF14B8A6)
val Anil = Color(0xFF4338CA)
val AnilClaro = Color(0xFF6366F1)
val WhatsVerde = Color(0xFF25D366)
val Vermelho = Color(0xFFEF4444)
val Ambar = Color(0xFFF59E0B)
val Ok = Color(0xFF22C55E)

enum class Estado(val borda: Color, val fundo: Color, val texto: Color) {
    ATRASADO(Vermelho, Color(0xFFFEE2E2), Color(0xFFB91C1C)),
    PERTO(Ambar, Color(0xFFFEF3C7), Color(0xFFB45309)),
    PAGO(Ok, Color(0xFFDCFCE7), Color(0xFF15803D)),
    NORMAL(Linha, Color(0xFFF1F5F9), Color(0xFF475569)),
}

@Composable
fun Tema(conteudo: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = Verde,
            secondary = Anil,
            background = Fundo,
            surface = Color.White,
            onSurface = Texto,
        ),
        content = conteudo,
    )
}

/** true enquanto a tela de bloqueio cobre o app. */
val LocalTravado = compositionLocalOf { false }

/**
 * Janelas (diálogos e folhas) ficam por cima de tudo, até da tela de bloqueio. Estas duas fecham quando
 * o app trava e só voltam depois da digital, sem perder o que estava digitado.
 */
@Composable
fun Dialogo(
    onDismissRequest: () -> Unit,
    title: @Composable () -> Unit,
    text: @Composable () -> Unit,
    confirmButton: @Composable () -> Unit,
    dismissButton: (@Composable () -> Unit)? = null,
) {
    if (LocalTravado.current) return
    AlertDialog(
        onDismissRequest = onDismissRequest, title = title, text = text,
        confirmButton = confirmButton, dismissButton = dismissButton,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Folha(onDismissRequest: () -> Unit, containerColor: Color = Fundo, conteudo: @Composable ColumnScope.() -> Unit) {
    if (LocalTravado.current) return
    ModalBottomSheet(onDismissRequest = onDismissRequest, containerColor = containerColor, content = conteudo)
}

@Composable
fun Cabecalho(sub: String, titulo: String, voltar: (() -> Unit)? = null, acoes: @Composable RowScope.() -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().padding(start = if (voltar != null) 6.dp else 20.dp, end = 12.dp, top = 8.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (voltar != null) {
            IconButton(onClick = voltar) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar", tint = Texto) }
        }
        Column(Modifier.weight(1f)) {
            if (sub.isNotEmpty()) Text(sub, fontSize = 13.sp, color = TextoSuave)
            Text(titulo, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Texto, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        acoes()
    }
}

@Composable
fun CartaoTotal(rotulo: String, valor: String, chips: List<String>, cor1: Color, cor2: Color) {
    Column(
        Modifier
            .padding(horizontal = 16.dp)
            .padding(bottom = 12.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Brush.linearGradient(listOf(cor1, cor2)))
            .padding(18.dp),
    ) {
        Text(rotulo, color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp)
        Text(valor, color = Color.White, fontSize = 32.sp, fontWeight = FontWeight.ExtraBold)
        if (chips.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                chips.forEach {
                    Text(
                        it, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clip(RoundedCornerShape(20.dp)).background(Color.White.copy(alpha = 0.18f))
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
        }
    }
}

@Composable
fun Secao(titulo: String, extra: String = "") {
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 10.dp, bottom = 8.dp)) {
        Text(titulo, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color(0xFF334155), modifier = Modifier.weight(1f))
        if (extra.isNotEmpty()) Text(extra, fontSize = 12.sp, color = Color(0xFF94A3B8))
    }
}

@Composable
fun Etiqueta(texto: String, estado: Estado) {
    Text(
        texto, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = estado.texto,
        modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(estado.fundo).padding(horizontal = 7.dp, vertical = 2.dp),
    )
}

@Composable
fun Avatar(nome: String, tamanho: Int = 40) {
    val cores = listOf(0xFFF97316, 0xFF0EA5E9, 0xFFA855F7, 0xFF10B981, 0xFFEC4899, 0xFF64748B, 0xFFEAB308)
    val cor = Color(cores[(nome.hashCode() and 0x7FFFFFFF) % cores.size])
    Box(Modifier.size(tamanho.dp).clip(CircleShape).background(cor), contentAlignment = Alignment.Center) {
        Text(nome.trim().take(1).uppercase(), color = Color.White, fontWeight = FontWeight.Bold, fontSize = (tamanho * 0.4f).sp)
    }
}

@Composable
fun Icone(emoji: String) {
    Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFFF1F5F9)), contentAlignment = Alignment.Center) {
        Text(emoji, fontSize = 19.sp)
    }
}

@Composable
fun Item(
    estado: Estado,
    titulo: String,
    sub: String,
    valor: String,
    etiqueta: String,
    inicio: @Composable () -> Unit,
    onClick: () -> Unit,
    whats: (() -> Unit)? = null,
) {
    Row(
        Modifier
            .padding(horizontal = 16.dp)
            .padding(bottom = 8.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White)
            .clickable(onClick = onClick)
            .height(IntrinsicSize.Min),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(4.dp).fillMaxHeight().background(estado.borda))
        Spacer(Modifier.width(12.dp))
        Box(Modifier.padding(vertical = 12.dp)) { inicio() }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f).padding(vertical = 12.dp)) {
            Text(titulo, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Texto, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(sub, fontSize = 12.sp, color = TextoSuave, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Column(horizontalAlignment = Alignment.End, modifier = Modifier.padding(start = 8.dp, end = if (whats == null) 12.dp else 6.dp)) {
            Text(valor, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Texto)
            if (etiqueta.isNotEmpty()) {
                Spacer(Modifier.height(3.dp))
                Etiqueta(etiqueta, estado)
            }
        }
        if (whats != null) {
            BotaoWhats(whats)
            Spacer(Modifier.width(12.dp))
        }
    }
}

@Composable
fun BotaoWhats(onClick: () -> Unit) {
    Box(
        Modifier.size(38.dp).clip(RoundedCornerShape(11.dp)).background(WhatsVerde).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text("💬", fontSize = 17.sp) }
}

@Composable
fun Vazio(emoji: String, texto: String) {
    Column(Modifier.fillMaxWidth().padding(36.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(emoji, fontSize = 42.sp)
        Spacer(Modifier.height(8.dp))
        Text(texto, color = TextoSuave, fontSize = 14.sp, lineHeight = 20.sp)
    }
}

@Composable
fun Campo(
    rotulo: String,
    valor: String,
    aoMudar: (String) -> Unit,
    modifier: Modifier = Modifier,
    teclado: KeyboardType = KeyboardType.Text,
    auto: Boolean = false,
    dica: String = "",
    linhas: Int = 1,
) {
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(rotulo, fontSize = 12.sp, color = TextoSuave, fontWeight = FontWeight.SemiBold)
            if (auto) Text("  AUTO", fontSize = 10.sp, color = Verde, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(4.dp))
        OutlinedTextField(
            value = valor,
            onValueChange = aoMudar,
            modifier = Modifier.fillMaxWidth(),
            singleLine = linhas == 1,
            minLines = linhas,
            placeholder = { if (dica.isNotEmpty()) Text(dica, color = Color(0xFF94A3B8)) },
            keyboardOptions = KeyboardOptions(keyboardType = teclado),
            shape = RoundedCornerShape(12.dp),
            colors = OutlinedTextFieldDefaults.colors(
                unfocusedContainerColor = Color.White,
                focusedContainerColor = Color.White,
                unfocusedBorderColor = Linha,
            ),
        )
    }
}

/** Botão que parece um campo (para datas). */
@Composable
fun CampoBotao(rotulo: String, valor: String, modifier: Modifier = Modifier, auto: Boolean = false, onClick: () -> Unit) {
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(rotulo, fontSize = 12.sp, color = TextoSuave, fontWeight = FontWeight.SemiBold)
            if (auto) Text("  AUTO", fontSize = 10.sp, color = Verde, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(4.dp))
        Box(
            Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(12.dp)).background(Color.White)
                .border(1.dp, Linha, RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(horizontal = 16.dp),
            contentAlignment = Alignment.CenterStart,
        ) { Text(valor, fontSize = 16.sp, color = Texto) }
    }
}

/** Fileira de opções (só uma marcada). */
@Composable
fun <T> Opcoes(opcoes: List<T>, marcada: T, rotulo: (T) -> String, cor: Color = Verde, aoEscolher: (T) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Linha).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        opcoes.forEach { o ->
            val sel = o == marcada
            Box(
                Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(if (sel) Color.White else Color.Transparent)
                    .clickable { aoEscolher(o) }.padding(vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(rotulo(o), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = if (sel) cor else Color(0xFF475569), maxLines = 1)
            }
        }
    }
}

/** Opções liga/desliga (várias podem estar marcadas). */
@Composable
fun Marcador(texto: String, marcado: Boolean, cor: Color = Anil, modifier: Modifier = Modifier, aoTrocar: () -> Unit) {
    Box(
        modifier.clip(RoundedCornerShape(10.dp)).background(if (marcado) cor else Linha).clickable(onClick = aoTrocar)
            .padding(vertical = 9.dp, horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) { Text(texto, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = if (marcado) Color.White else Color(0xFF475569), maxLines = 1) }
}

@Composable
fun BotaoGrande(texto: String, cor: Color, modifier: Modifier = Modifier, contorno: Boolean = false, onClick: () -> Unit) {
    Box(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(if (contorno) Color.White else cor)
            .then(if (contorno) Modifier.border(1.dp, Linha, RoundedCornerShape(14.dp)) else Modifier)
            .clickable(onClick = onClick)
            .padding(vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(texto, color = if (contorno) Color(0xFF334155) else Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
    }
}

@Composable
fun Cartao(modifier: Modifier = Modifier, conteudo: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.padding(horizontal = 16.dp).padding(bottom = 12.dp).fillMaxWidth()
            .clip(RoundedCornerShape(16.dp)).background(Color.White).padding(14.dp),
        content = conteudo,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SeletorData(dia: Long, aoEscolher: (Long) -> Unit, aoFechar: () -> Unit) {
    val estado = rememberDatePickerState(initialSelectedDateMillis = dia * 86_400_000L)
    if (LocalTravado.current) return
    DatePickerDialog(
        onDismissRequest = aoFechar,
        confirmButton = {
            TextButton(onClick = {
                estado.selectedDateMillis?.let { aoEscolher(it / 86_400_000L) }
                aoFechar()
            }) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = aoFechar) { Text("Cancelar") } },
    ) { DatePicker(state = estado) }
}

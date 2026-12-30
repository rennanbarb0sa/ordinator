package com.rennan.ordinator.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rennan.ordinator.*
import java.time.YearMonth
import java.time.format.DateTimeFormatter

/** O mês inteiro com bolinhas nos dias de vencimento; tocar num dia mostra as contas dele. */
@Composable
fun TelaCalendario(editar: (String) -> Unit) {
    val ctx = LocalContext.current
    val todas by Dados.contas.collectAsState()
    val ajustes by Dados.ajustes.collectAsState()
    val h = hoje()
    val mesAtual = mesDe(h)
    // Meses de distância do mês atual (guardado para voltar no mesmo lugar ao trocar de aba).
    var salto by rememberSaveable { mutableIntStateOf(0) }
    var escolhido by rememberSaveable { mutableStateOf<Long?>(h) }
    var aberta by remember { mutableStateOf<String?>(null) }
    val mes = mesAtual.plusMonths(salto.toLong())
    val contas = remember(todas, mes) { contasDoMes(todas, mes) }
    val porDia = remember(contas) { contas.groupBy { it.vencimento } }

    fun irPara(novo: Int) {
        salto = novo
        // Já abre no primeiro dia com conta (no mês atual, em hoje).
        escolhido = if (novo == 0) h else contasDoMes(todas, mesAtual.plusMonths(novo.toLong())).firstOrNull()?.vencimento
    }

    fun estado(c: Conta) = when {
        c.paga -> Estado.PAGO
        c.vencimento <= h -> Estado.ATRASADO
        c.vencimento - h <= ajustes.diasAntes -> Estado.PERTO
        else -> Estado.NORMAL
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
        Cabecalho("Calendário", "Vencimentos")
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { irPara(salto - 1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Mês anterior", tint = TextoSuave) }
            Text(
                nomeDoMes(mes), fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Texto, textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).clickable { irPara(0) }.padding(vertical = 8.dp),
            )
            IconButton(onClick = { irPara(salto + 1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Próximo mês", tint = TextoSuave) }
        }

        Cartao {
            Row {
                listOf("D", "S", "T", "Q", "Q", "S", "S").forEach {
                    Text(
                        it, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = TextoSuave,
                        textAlign = TextAlign.Center, modifier = Modifier.weight(1f).padding(bottom = 4.dp),
                    )
                }
            }
            // A semana começa no domingo (value % 7: domingo = 0).
            val primeiro = mes.atDay(1)
            val inicio = primeiro.toEpochDay() - primeiro.dayOfWeek.value % 7
            val semanas = ((mes.atEndOfMonth().toEpochDay() - inicio) / 7 + 1).toInt()
            repeat(semanas) { s ->
                Row {
                    repeat(7) { d ->
                        val dia = inicio + s * 7 + d
                        Dia(
                            dia, doMes = mesDe(dia) == mes, hoje = dia == h, marcado = dia == escolhido,
                            pontos = if (mesDe(dia) == mes) porDia[dia].orEmpty().map { estado(it) } else emptyList(),
                            modifier = Modifier.weight(1f),
                        ) { escolhido = dia }
                    }
                }
            }
        }

        Row(Modifier.fillMaxWidth().padding(horizontal = 22.dp).padding(bottom = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Legenda(Estado.ATRASADO.ponto, "atrasada")
            Legenda(Estado.PERTO.ponto, "próxima")
            Legenda(Estado.NORMAL.ponto, "depois")
            Legenda(Estado.PAGO.ponto, "paga")
        }

        escolhido?.let { dia ->
            val doDia = porDia[dia].orEmpty()
            Secao(
                "${diaSemana(dia).replaceFirstChar { it.titlecase(BR) }}, ${ddmm(dia)}",
                if (doDia.isEmpty()) "nenhuma conta" else "${doDia.size} conta${if (doDia.size > 1) "s" else ""} · ${dinheiro(doDia.sumOf { it.valor })}",
            )
            doDia.forEach { c ->
                LinhaConta(c, h, ajustes.diasAntes) {
                    if (c.prevista) {
                        Toast.makeText(ctx, "Prevista: entra na lista quando a do mês anterior for paga ou vencer", Toast.LENGTH_LONG).show()
                    } else {
                        aberta = c.id
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
        }

        Cartao {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Total de ${nomeDoMes(mes).substringBefore(' ').lowercase(BR)}", fontSize = 13.sp, color = TextoSuave)
                    if (contas.any { it.prevista }) Text("com contas previstas", fontSize = 11.sp, color = TextoSuave)
                }
                Text(
                    (if (contas.any { it.estimado && !it.paga }) "~" else "") + dinheiro(contas.sumOf { it.valor }),
                    fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Texto,
                )
            }
        }
    }

    aberta?.let { id ->
        val c = Dados.visiveis(todas).firstOrNull { it.id == id }
        if (c == null) aberta = null else FolhaConta(c, fechar = { aberta = null }, editar = { aberta = null; editar(c.id) })
    }
}

fun nomeDoMes(mes: YearMonth): String =
    mes.format(DateTimeFormatter.ofPattern("MMMM yyyy", BR)).replaceFirstChar { it.titlecase(BR) }

@Composable
private fun Dia(
    dia: Long, doMes: Boolean, hoje: Boolean, marcado: Boolean, pontos: List<Estado>, modifier: Modifier, onClick: () -> Unit,
) {
    val forma = RoundedCornerShape(12.dp)
    val descricao = "${ddmm(dia)}${if (hoje) ", hoje" else ""}, ${if (pontos.isEmpty()) "nenhuma conta" else "${pontos.size} conta${if (pontos.size > 1) "s" else ""}"}"
    Column(
        modifier.height(44.dp).padding(horizontal = 1.dp).clip(forma)
            .background(if (hoje) Verde else Color.Transparent)
            .then(if (marcado && !hoje) Modifier.border(2.dp, Verde, forma) else Modifier)
            .then(
                if (doMes) Modifier.clickable(onClick = onClick).semantics { contentDescription = descricao; selected = marcado } else Modifier,
            ),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Text(
            "${java.time.LocalDate.ofEpochDay(dia).dayOfMonth}", fontSize = 14.sp, lineHeight = 18.sp,
            fontWeight = if (hoje) FontWeight.Bold else FontWeight.Normal,
            color = if (hoje) sobre(Verde) else if (doMes) Texto else TextoSuave.copy(alpha = 0.5f),
        )
        Row(Modifier.height(8.dp), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
            // No máximo 3 bolinhas, as mais urgentes primeiro. Hoje já tem fundo colorido: bolinha na cor do número.
            pontos.sorted().take(3).forEach { Box(Modifier.size(6.dp).clip(CircleShape).background(if (hoje) sobre(Verde) else it.ponto)) }
        }
    }
}

@Composable
private fun Legenda(cor: Color, texto: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(cor))
        Spacer(Modifier.width(4.dp))
        Text(texto, fontSize = 12.sp, color = TextoSuave)
    }
}

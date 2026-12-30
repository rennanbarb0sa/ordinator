package com.rennan.ordinator.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rennan.ordinator.*

/** Ajustes > Meu salário: do bruto para o líquido, ou só o líquido. */
@Composable
fun TelaSalario(voltar: () -> Unit) {
    val ctx = LocalContext.current
    val original = remember { Dados.ajustes.value.salario }
    var soLiquido by remember { mutableStateOf(original.soLiquido) }
    var bruto by remember { mutableStateOf(valorCampo(original.bruto)) }
    var dia by remember { mutableStateOf(original.dia.toString().padStart(2, '0')) }
    var dependentes by remember { mutableStateOf(original.dependentes.toString()) }
    var outros by remember { mutableStateOf(valorCampo(original.outros)) }
    var liquido by remember { mutableStateOf(if (original.soLiquido) valorCampo(original.liquidoInformado) else "") }
    var corrigido by remember { mutableLongStateOf(if (original.soLiquido) 0L else original.liquidoInformado) }
    var corrigir by remember { mutableStateOf(false) }

    val s = Salario(
        soLiquido = soLiquido,
        bruto = lerDinheiro(bruto)?.coerceAtLeast(0) ?: 0,
        dependentes = (dependentes.toIntOrNull() ?: 0).coerceIn(0, 20),
        outros = lerDinheiro(outros)?.coerceAtLeast(0) ?: 0,
        liquidoInformado = if (soLiquido) lerDinheiro(liquido)?.coerceAtLeast(0) ?: 0 else corrigido,
        dia = (dia.toIntOrNull() ?: 5).coerceIn(1, 31),
    )

    Column(Modifier.fillMaxSize()) {
        Cabecalho("Ajustes", "Meu salário", voltar)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            Box(Modifier.padding(horizontal = 16.dp).padding(bottom = 12.dp)) {
                Opcoes(listOf(false, true), soLiquido, { if (it) "Só sei o líquido" else "Sei o bruto" }) { soLiquido = it }
            }
            Cartao {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (soLiquido) {
                        Campo("Salário líquido", liquido, { liquido = it }, Modifier.weight(1f), KeyboardType.Decimal, dica = "0,00")
                    } else {
                        // Mudou a conta: o valor corrigido à mão não vale mais.
                        Campo("Salário bruto", bruto, { bruto = it; corrigido = 0 }, Modifier.weight(1f), KeyboardType.Decimal, dica = "0,00")
                    }
                    Campo("Cai todo dia", dia, { t -> dia = t.filter { it.isDigit() }.take(2) }, Modifier.weight(1f), KeyboardType.Number, dica = "05")
                }
                if (!soLiquido) {
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Campo(
                            "Dependentes", dependentes, { t -> dependentes = t.filter { it.isDigit() }.take(2); corrigido = 0 },
                            Modifier.weight(1f), KeyboardType.Number, dica = "0",
                        )
                        Campo("Outros descontos", outros, { outros = it; corrigido = 0 }, Modifier.weight(1f), KeyboardType.Decimal, dica = "0,00")
                    }
                }
            }

            if (!soLiquido && s.bruto > 0) {
                val c = Descontos.calcular(s.bruto, s.dependentes, s.outros)
                Cartao {
                    LinhaSalario("Salário bruto", dinheiro(c.bruto))
                    HorizontalDivider(color = Neutro)
                    LinhaSalario("INSS", "− ${dinheiro(c.inss)}", VermelhoTexto)
                    HorizontalDivider(color = Neutro)
                    LinhaSalario("Imposto de Renda", if (c.ir > 0) "− ${dinheiro(c.ir)}" else "isento", if (c.ir > 0) VermelhoTexto else VerdeOk)
                    HorizontalDivider(color = Neutro)
                    LinhaSalario("Outros descontos", if (c.outros > 0) "− ${dinheiro(c.outros)}" else dinheiro(0), if (c.outros > 0) VermelhoTexto else Texto)
                }
            }
            if (s.liquido > 0) {
                CartaoTotal(
                    if (!soLiquido && corrigido > 0) "Salário líquido (corrigido por você)" else "Salário líquido",
                    dinheiro(s.liquido), emptyList(), GrauContas, ValorTopo,
                )
            }
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!soLiquido && s.bruto > 0) {
                    if (corrigido > 0) {
                        BotaoGrande("Voltar ao valor calculado", Verde, contorno = true) { corrigido = 0 }
                    } else {
                        BotaoGrande("✏️ Corrigir o líquido à mão", Verde, contorno = true) { corrigir = true }
                    }
                    Text(
                        "Estimativa para carteira assinada, pela tabela de ${Descontos.ANO}. O valor certo é o do seu contracheque.",
                        fontSize = 12.sp, color = TextoSuave, lineHeight = 17.sp, modifier = Modifier.padding(4.dp),
                    )
                }
                BotaoGrande("Salvar", Verde) {
                    if (s.liquido <= 0) {
                        Toast.makeText(ctx, "Coloque o valor do salário", Toast.LENGTH_SHORT).show()
                    } else {
                        Dados.salvarAjustes(Dados.ajustes.value.copy(salario = s))
                        Toast.makeText(ctx, "Salário salvo", Toast.LENGTH_SHORT).show()
                        voltar()
                    }
                }
                if (original.cadastrado) {
                    BotaoGrande("🗑️ Remover salário", Verde, contorno = true) {
                        Dados.salvarAjustes(Dados.ajustes.value.copy(salario = Salario()))
                        voltar()
                    }
                }
            }
        }
    }

    if (corrigir) {
        var novo by remember { mutableStateOf(valorCampo(s.liquido)) }
        Dialogo(
            onDismissRequest = { corrigir = false },
            title = { Text("Quanto cai na conta?") },
            text = { Campo("Salário líquido", novo, { novo = it }, teclado = KeyboardType.Decimal, dica = "0,00") },
            confirmButton = {
                TextButton(onClick = {
                    val v = lerDinheiro(novo)
                    if (v != null && v > 0) {
                        corrigido = v
                        corrigir = false
                    }
                }) { Text("Usar este valor") }
            },
            dismissButton = { TextButton(onClick = { corrigir = false }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun LinhaSalario(rotulo: String, valor: String, cor: Color = Texto) {
    Row(Modifier.fillMaxWidth().padding(vertical = 9.dp)) {
        Text(rotulo, fontSize = 14.sp, color = Texto, modifier = Modifier.weight(1f))
        Text(valor, fontSize = 14.sp, color = cor)
    }
}

/** Na tela Contas: salário, quanto sobra depois das contas do mês e a barra pago / falta / sobra. */
@Composable
fun CartaoSalario(s: Salario, r: ResumoMes) {
    val sobra = s.liquido - r.pago - r.falta
    val corPago = if (Escuro) Ok else Verde
    val corFalta = if (Escuro) Ouro else Ambar
    Cartao {
        Row {
            Column(Modifier.weight(1f)) {
                Text("Salário líquido · dia ${s.dia.toString().padStart(2, '0')}", fontSize = 12.sp, color = TextoSuave)
                Text(dinheiro(s.liquido), fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = Texto)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(if (sobra >= 0) "Sobra depois das contas" else "Falta para as contas", fontSize = 12.sp, color = TextoSuave)
                Text(
                    dinheiro(kotlin.math.abs(sobra)), fontSize = 18.sp, fontWeight = FontWeight.ExtraBold,
                    color = if (sobra >= 0) VerdeOk else VermelhoTexto,
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(
            Modifier.fillMaxWidth().height(9.dp).clip(RoundedCornerShape(6.dp)).background(Linha),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            if (r.pago > 0) Box(Modifier.weight(r.pago.toFloat()).fillMaxHeight().background(corPago))
            if (r.falta > 0) Box(Modifier.weight(r.falta.toFloat()).fillMaxHeight().background(corFalta))
            if (sobra > 0) Spacer(Modifier.weight(sobra.toFloat()))
        }
        Spacer(Modifier.height(7.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Marca(corPago, "pago ${dinheiro(r.pago)}")
            Marca(corFalta, "falta ${dinheiro(r.falta)}")
            if (sobra > 0) Marca(Linha, "sobra")
        }
    }
}

@Composable
private fun Marca(cor: Color, texto: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(cor))
        Spacer(Modifier.width(4.dp))
        Text(texto, fontSize = 11.sp, color = TextoSuave, maxLines = 1)
    }
}

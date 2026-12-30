package com.rennan.ordinator.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rennan.ordinator.Comprovantes
import com.rennan.ordinator.EscopoApp
import kotlinx.coroutines.launch

/** Três botões: print/foto da galeria, PDF ou câmera. Devolve o nome do arquivo guardado no app. */
@Composable
fun BotoesComprovante(aoGuardar: (String) -> Unit) {
    val ctx = LocalContext.current
    var fotoPendente by remember { mutableStateOf<String?>(null) }
    val galeria = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u ->
        if (u != null) EscopoApp.launch { Comprovantes.guardar(ctx, u)?.let(aoGuardar) }
    }
    val pdf = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) EscopoApp.launch { Comprovantes.guardar(ctx, u)?.let(aoGuardar) }
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val nome = fotoPendente
        fotoPendente = null
        if (nome != null) {
            if (ok) aoGuardar(nome) else Comprovantes.apagar(ctx, nome)
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        BotaoEscuro("🖼️", "Print / foto", Modifier.weight(1f)) {
            galeria.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
        BotaoEscuro("📄", "PDF", Modifier.weight(1f)) { pdf.launch(arrayOf("application/pdf")) }
        BotaoEscuro("📷", "Câmera", Modifier.weight(1f)) {
            val (nome, uri) = Comprovantes.novaFoto(ctx)
            fotoPendente = nome
            camera.launch(uri)
        }
    }
}

@Composable
private fun BotaoEscuro(emoji: String, texto: String, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(14.dp)).background(Color(0xFF1E293B)).clickable(onClick = onClick).padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(emoji, fontSize = 20.sp)
        Text(texto, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** Comprovante guardado: miniatura + Ver / Enviar (e Trocar/Remover). */
@Composable
fun CartaoComprovante(nome: String, titulo: String, detalhe: String, textoEnvio: String, remover: (() -> Unit)? = null) {
    val ctx = LocalContext.current
    val mini = remember(nome) { Comprovantes.miniatura(ctx, nome) }
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(width = 60.dp, height = 80.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFFF1F5F9))
                    .border(1.dp, Linha, RoundedCornerShape(10.dp)).clickable { Comprovantes.ver(ctx, nome) },
                contentAlignment = Alignment.Center,
            ) {
                if (mini != null) {
                    Image(mini.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                } else {
                    Text("📄\nPDF", fontSize = 13.sp, color = TextoSuave)
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(titulo, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Texto)
                Text(detalhe, fontSize = 12.sp, color = TextoSuave)
                if (remover != null) {
                    Text("Remover", fontSize = 12.sp, color = Vermelho, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 4.dp).clickable(onClick = remover))
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(Linha).clickable { Comprovantes.ver(ctx, nome) }
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) { Text("Ver", fontWeight = FontWeight.Bold, color = Color(0xFF334155), fontSize = 13.sp) }
            Box(
                Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(WhatsVerde)
                    .clickable { Comprovantes.enviar(ctx, nome, textoEnvio) }.padding(vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) { Text("💬 Enviar", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 13.sp) }
        }
    }
}

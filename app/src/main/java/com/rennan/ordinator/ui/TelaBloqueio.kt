package com.rennan.ordinator.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rennan.ordinator.R

private val Marinho = Color(0xFF0F172A)
private val Dourado = Color(0xFFE7B84F)

/** Tela que cobre o app até a digital ser confirmada. */
@Composable
fun TelaBloqueio(onDesbloquear: () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .background(Marinho)
            // Engole os toques para nada do app por baixo responder.
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
            .systemBarsPadding()
            .padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.weight(1f))
        Box(
            Modifier.size(96.dp).clip(RoundedCornerShape(28.dp))
                .background(Brush.linearGradient(listOf(Color(0xFF244064), Color(0xFF142442)))),
            contentAlignment = Alignment.Center,
        ) {
            Image(painterResource(R.mipmap.ic_launcher_fg), null, Modifier.fillMaxSize())
        }
        Spacer(Modifier.height(16.dp))
        Text("Ordinator", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Text("Seus dados estão protegidos", color = Color(0xFF94A3B8), fontSize = 14.sp)
        Spacer(Modifier.weight(1f))
        Box(
            Modifier.size(88.dp).clip(CircleShape).border(2.dp, Dourado, CircleShape).clickable(onClick = onDesbloquear),
            contentAlignment = Alignment.Center,
        ) { Text("☝️", fontSize = 38.sp) }
        Spacer(Modifier.height(14.dp))
        Text("Toque para entrar com a digital", color = Color(0xFFCBD5E1), fontSize = 14.sp)
        Spacer(Modifier.height(36.dp))
        TextButton(onClick = onDesbloquear) {
            Text("Usar o PIN do celular", color = Dourado, fontWeight = FontWeight.SemiBold)
        }
        Text(
            "Desligue o bloqueio em Ajustes.",
            color = Color(0xFF64748B), fontSize = 12.sp, textAlign = TextAlign.Center,
            modifier = Modifier.padding(bottom = 28.dp),
        )
    }
}

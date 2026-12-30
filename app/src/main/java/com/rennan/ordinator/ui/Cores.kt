package com.rennan.ordinator.ui

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

/**
 * Modo escuro em uso? Quem decide é o [Tema] (Ajustes > Aparência). As cores abaixo leem este estado,
 * então as telas se redesenham sozinhas quando ele muda. Nunca guarde uma delas num `val` fora de uma tela.
 */
var Escuro by mutableStateOf(false)
    internal set

private fun par(claro: Long, escuro: Long) = Color(if (Escuro) escuro else claro)

val AzulMarinho = Color(0xFF16284A)
val Ouro = Color(0xFFE7B84F)

// ---------- Base ----------
val Fundo get() = par(0xFFF8FAFC, 0xFF0B1426)
/** Fundo dos cartões, campos e da barra de baixo. */
val Superficie get() = par(0xFFFFFFFF, 0xFF13213D)
val Texto get() = par(0xFF0F172A, 0xFFE8EDF5)
val Texto2 get() = par(0xFF334155, 0xFFCBD5E1)
val TextoSuave get() = par(0xFF64748B, 0xFF9FB0C7)
val TextoNeutro get() = par(0xFF475569, 0xFFCBD5E1)
val Linha get() = par(0xFFE2E8F0, 0xFF2A3B5C)
/** Fundo de ícones, etiquetas neutras e divisórias leves. */
val Neutro get() = par(0xFFF1F5F9, 0xFF1E2D4D)
val BotaoLeituraFundo get() = par(0xFF1E293B, 0xFF24365A)

// ---------- Destaques: verde no claro, dourado no escuro ----------
val Verde get() = par(0xFF0F766E, 0xFFE7B84F)
val VerdeFundo get() = par(0xFFCCFBF1, 0xFF463C24)
val Anil get() = par(0xFF4338CA, 0xFFA5B4FC)
val AnilFundo get() = par(0xFFE0E7FF, 0xFF2B2F5E)
val AnilAviso get() = par(0xFFEEF2FF, 0xFF1F2650)
val AnilTexto get() = par(0xFF3730A3, 0xFFC7D2FE)
val Destaque get() = par(0xFF16284A, 0xFFE7B84F)

/** Cor do texto em cima de um botão ou marcador pintado com [cor]. */
fun sobre(cor: Color) = if (Escuro && (cor == Verde || cor == Anil)) AzulMarinho else Color.White

// ---------- Situações ----------
val WhatsVerde = Color(0xFF25D366)
val WhatsBalao get() = par(0xFFDCF8C6, 0xFF1F4D3A)
val Vermelho get() = par(0xFFEF4444, 0xFFF87171)
val VermelhoTexto get() = par(0xFFB91C1C, 0xFFFCA5A5)
val Ambar = Color(0xFFF59E0B)
val Laranja get() = par(0xFFB45309, 0xFFFCD34D)
val Ok = Color(0xFF22C55E)
val VerdeOk get() = par(0xFF15803D, 0xFF4ADE80)
val OkFundo get() = par(0xFFECFDF5, 0xFF173B2C)
val OkBorda get() = par(0xFF86EFAC, 0xFF2F6B4F)

enum class Estado {
    ATRASADO, PERTO, PAGO, NORMAL;

    val borda get() = when (this) { ATRASADO -> Vermelho; PERTO -> Ambar; PAGO -> Ok; NORMAL -> Linha }
    /** Bolinha no calendário (a cor de linha some no fundo). */
    val ponto get() = if (this == NORMAL) Color(0xFF94A3B8) else borda
    val fundo get() = when (this) {
        ATRASADO -> par(0xFFFEE2E2, 0xFF4A2130)
        PERTO -> par(0xFFFEF3C7, 0xFF46391C)
        PAGO -> par(0xFFDCFCE7, 0xFF173B2C)
        NORMAL -> Neutro
    }
    val texto get() = when (this) {
        ATRASADO -> VermelhoTexto
        PERTO -> Laranja
        PAGO -> par(0xFF15803D, 0xFF86EFAC)
        NORMAL -> TextoNeutro
    }
}

// ---------- Cartão grande do topo ----------
val GrauContas get() = if (Escuro) listOf(Color(0xFF1E3A6E), AzulMarinho) else listOf(Color(0xFF0F766E), Color(0xFF14B8A6))
val GrauCobrancas get() = if (Escuro) listOf(Color(0xFF3B3A8F), Color(0xFF262A5E)) else listOf(Color(0xFF4338CA), Color(0xFF6366F1))
val ValorTopo get() = if (Escuro) Color(0xFFF5D27A) else Color.White

/** Cores dos componentes prontos do Android (diálogos, calendário, chaves...). */
internal fun esquema(escuro: Boolean): ColorScheme = if (escuro) {
    darkColorScheme(
        primary = Ouro, onPrimary = AzulMarinho,
        primaryContainer = Color(0xFF463C24), onPrimaryContainer = Color(0xFFF5D27A),
        secondary = Color(0xFFA5B4FC), onSecondary = AzulMarinho,
        secondaryContainer = Color(0xFF2B2F5E), onSecondaryContainer = Color(0xFFC7D2FE),
        background = Color(0xFF0B1426), onBackground = Color(0xFFE8EDF5),
        surface = Color(0xFF13213D), onSurface = Color(0xFFE8EDF5),
        surfaceVariant = Color(0xFF1E2D4D), onSurfaceVariant = Color(0xFF9FB0C7),
        surfaceContainerLowest = Color(0xFF0B1426), surfaceContainerLow = Color(0xFF13213D),
        surfaceContainer = Color(0xFF13213D), surfaceContainerHigh = Color(0xFF182848),
        surfaceContainerHighest = Color(0xFF24365A),
        outline = Color(0xFF6B7F9F), outlineVariant = Color(0xFF2A3B5C),
        error = Color(0xFFF87171), onError = Color(0xFF3B0A0A),
    )
} else {
    lightColorScheme(
        primary = Color(0xFF0F766E),
        secondary = Color(0xFF4338CA),
        background = Color(0xFFF8FAFC),
        surface = Color.White,
        onSurface = Color(0xFF0F172A),
    )
}

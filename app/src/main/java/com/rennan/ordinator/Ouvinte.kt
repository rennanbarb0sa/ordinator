package com.rennan.ordinator

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import java.time.LocalDate
import java.time.format.TextStyle

/**
 * Fica de olho nas notificações (e-mail, WhatsApp...) só para achar as das empresas marcadas em
 * Ajustes > Contas que chegam. Quando acha, avisa "Chegou sua conta nova". Nada é guardado.
 */
class Ouvinte : NotificationListenerService() {

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName == packageName) return
        Dados.iniciar(this)
        val a = Dados.ajustes.value
        if (!a.avisoContas) return
        val ex = sbn.notification.extras
        val texto = listOf(
            Notification.EXTRA_TITLE, Notification.EXTRA_TEXT, Notification.EXTRA_BIG_TEXT,
            Notification.EXTRA_SUB_TEXT, Notification.EXTRA_CONVERSATION_TITLE,
        ).mapNotNull { ex.getCharSequence(it)?.toString() }.joinToString(" ")
        if (texto.isBlank()) return
        val baixo = texto.lowercase(BR)
        val fonte = a.fontes.firstOrNull { f -> f.ativa && f.palavras.any { it.isNotBlank() && baixo.contains(it.lowercase(BR)) } } ?: return

        // Um aviso por empresa por dia (o e-mail costuma gerar mais de uma notificação).
        val prefs = getSharedPreferences("ouvinte", Context.MODE_PRIVATE)
        val hojeDia = hoje()
        if (prefs.getLong("ultimo_${fonte.id}", -1) == hojeDia) return
        prefs.edit().putLong("ultimo_${fonte.id}", hojeDia).apply()

        avisar(fonte, texto, sbn.notification.contentIntent)
    }

    private fun avisar(f: Fonte, texto: String, abrirOriginal: PendingIntent?) {
        val serie = Dados.serieDaFonte(f)
        val conta = serie?.let { Dados.abertaDaSerie(it) }
        val nomeConta = conta?.nome ?: when (f.icone) { "⚡" -> "conta de luz"; "💧" -> "conta de água"; else -> "conta" }
        // Se o aviso trouxer o valor no texto, mostra junto.
        val valor = Regex("""R\$\s?([\d.]+,\d{2})""").find(texto)?.groupValues?.get(1)
        val mes = LocalDate.now().month.getDisplayName(TextStyle.FULL, BR)
        val corpo = buildString {
            append(f.nome).append(" · ").append(mes)
            if (valor != null) append(" · R$ ").append(valor)
            append(". Toque em \"Atualizar conta\" e compartilhe o PDF da fatura com o Ordinator para pegar o valor certo.")
        }
        val n = 0x0FA0 + (f.id.hashCode() and 0xFF)
        val atualizar = PendingIntent.getActivity(
            this, n,
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra(EXTRA_SERIE, serie ?: "")
                .putExtra(EXTRA_FONTE, f.nome),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val b = NotificationCompat.Builder(this, Avisos.CANAL_CONTAS)
            .setSmallIcon(R.drawable.ic_notificacao)
            .setContentTitle("${f.icone} Chegou sua ${nomeConta.replaceFirstChar { it.lowercase(BR) }} nova")
            .setContentText(corpo)
            .setStyle(NotificationCompat.BigTextStyle().bigText(corpo))
            .setContentIntent(atualizar)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
        if (abrirOriginal != null) b.addAction(0, "Abrir e-mail", abrirOriginal)
        b.addAction(0, "Atualizar conta", atualizar)
        try {
            NotificationManagerCompat.from(this).notify(n, b.build())
        } catch (_: SecurityException) {
        }
    }

    companion object {
        const val EXTRA_SERIE = "serie_fatura"
        const val EXTRA_FONTE = "fonte_fatura"

        fun liberado(ctx: Context) = NotificationManagerCompat.getEnabledListenerPackages(ctx).contains(ctx.packageName)
    }
}

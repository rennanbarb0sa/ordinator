package com.rennan.ordinator

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Uma vez por dia (na hora escolhida nos Ajustes) o app confere as contas e cobranças e avisa:
 * - conta: X dias antes do vencimento, no dia (se ligado) e todo dia depois de vencida, até marcar paga
 * - cobrança: no dia combinado e, se atrasar, a cada N dias
 */
object Avisos {
    const val CANAL_CONTAS = "contas"
    const val CANAL_COBRANCAS = "cobrancas"
    const val CANAL_ATUALIZACAO = "atualizacao"

    const val DISPARAR = "com.rennan.ordinator.DISPARAR"
    const val PAGUEI = "com.rennan.ordinator.PAGUEI"
    const val COPIAR = "com.rennan.ordinator.COPIAR"
    const val ADIAR = "com.rennan.ordinator.ADIAR"

    const val EXTRA_ID = "id"
    const val EXTRA_COBRAR = "cobrar"
    const val EXTRA_PESSOA = "pessoa"
    const val EXTRA_ATUALIZAR = "atualizar"
    const val EXTRA_PAGAR = "pagar"
    const val EXTRA_ADIAR = "adiar"
    const val EXTRA_BACKUP = "backup"
    const val EXTRA_ABA = "aba"
    const val CANAL_BACKUP = "backup"

    fun criarCanais(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CANAL_CONTAS, "Contas a pagar", NotificationManager.IMPORTANCE_HIGH)
                .apply { description = "Vencimentos e contas atrasadas" },
        )
        nm.createNotificationChannel(
            NotificationChannel(CANAL_COBRANCAS, "Cobranças", NotificationManager.IMPORTANCE_HIGH)
                .apply { description = "Dia de cobrar quem te deve" },
        )
        nm.createNotificationChannel(
            NotificationChannel(CANAL_ATUALIZACAO, "Atualizações", NotificationManager.IMPORTANCE_DEFAULT)
                .apply { description = "Versão nova do Ordinator disponível" },
        )
        nm.createNotificationChannel(
            NotificationChannel(CANAL_BACKUP, "Backup", NotificationManager.IMPORTANCE_DEFAULT)
                .apply { description = "Quando o backup automático não consegue gravar" },
        )
    }

    /** Procura versão nova no GitHub; se achar, avisa. Tocar no aviso abre o app já na tela de atualizar. */
    suspend fun procurarAtualizacao(ctx: Context) {
        if (!Dados.ajustes.value.atualizarSozinho || !podeNotificar(ctx)) return
        val v = Atualizador.verificar() ?: return
        val b = NotificationCompat.Builder(ctx, CANAL_ATUALIZACAO)
            .setSmallIcon(R.drawable.ic_notificacao)
            .setContentTitle("Ordinator ${v.nome} disponível")
            .setContentText("Toque para atualizar")
            .setContentIntent(abrirApp(ctx, 7) { putExtra(EXTRA_ATUALIZAR, true) })
            .setAutoCancel(true)
        try {
            NotificationManagerCompat.from(ctx).notify(7, b.build())
        } catch (_: SecurityException) {
        }
    }

    /** Backup automático da semana; se não conseguir gravar, avisa. */
    suspend fun backupSemanal(ctx: Context) {
        if (Backup.executarAuto(ctx) || !podeNotificar(ctx)) return
        val b = NotificationCompat.Builder(ctx, CANAL_BACKUP)
            .setSmallIcon(R.drawable.ic_notificacao)
            .setContentTitle("O backup automático não foi feito")
            .setContentText("Toque para escolher de novo onde guardar")
            .setContentIntent(abrirApp(ctx, 8) { putExtra(EXTRA_BACKUP, true) })
            .setAutoCancel(true)
        try {
            NotificationManagerCompat.from(ctx).notify(8, b.build())
        } catch (_: SecurityException) {
        }
    }

    /** O celular está configurado para esconder o conteúdo das notificações na tela travada? */
    private fun celularEscondeConteudo(ctx: Context) = runCatching {
        Settings.Secure.getInt(ctx.contentResolver, "lock_screen_allow_private_notifications") == 0
    }.getOrDefault(false)

    /**
     * Mostra um aviso. Com o bloqueio ligado, a tela travada recebe só a versão discreta (sem nome nem valor).
     * O Android só troca pela discreta se o celular estiver configurado para esconder conteúdo; se não estiver
     * (ou não der para saber), sai só a discreta, para nome e valor nunca aparecerem na tela travada.
     */
    fun publicar(
        ctx: Context, n: Int, canal: String, titulo: String, corpo: String, discreto: String,
        abrir: PendingIntent, acoes: NotificationCompat.Builder.() -> Unit,
    ): Boolean {
        fun base(t: String, c: String) = NotificationCompat.Builder(ctx, canal)
            .setSmallIcon(R.drawable.ic_notificacao)
            .setContentTitle(t)
            .setContentText(c)
            .setContentIntent(abrir)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)

        val completa = base(titulo, corpo).setStyle(NotificationCompat.BigTextStyle().bigText(corpo)).apply(acoes)
        val aviso = if (Dados.ajustes.value.bloqueio) {
            val discreta = base(discreto, "Toque para ver (pede a digital)").addAction(0, "Abrir", abrir)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC).build()
            if (celularEscondeConteudo(ctx)) {
                completa.setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setPublicVersion(discreta).build()
            } else {
                discreta
            }
        } else {
            completa.build()
        }
        return try {
            NotificationManagerCompat.from(ctx).notify(n, aviso)
            true
        } catch (_: SecurityException) {
            false
        }
    }

    fun limpar(ctx: Context) = NotificationManagerCompat.from(ctx).cancelAll()

    /** O bloqueio foi ligado ou desligado: refaz os avisos que estão na tela com a privacidade nova. */
    fun refazer(ctx: Context) {
        val ativos = ctx.getSystemService(NotificationManager::class.java).activeNotifications.map { it.id }.toSet()
        limpar(ctx)
        if (ativos.isNotEmpty()) verificar(ctx, ativos)
    }

    /** Agenda o próximo aviso diário. */
    fun agendar(ctx: Context) {
        val hora = Dados.ajustes.value.horaAviso
        val agora = LocalDateTime.now()
        var alvo = agora.toLocalDate().atTime(hora, 0)
        if (!alvo.isAfter(agora)) alvo = alvo.plusDays(1)
        val ms = alvo.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val pi = PendingIntent.getBroadcast(
            ctx, 1,
            Intent(ctx, AvisoReceiver::class.java).setAction(DISPARAR),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        ctx.getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, ms, pi)
    }

    private fun podeNotificar(ctx: Context) =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun abrirApp(ctx: Context, codigo: Int, extras: Intent.() -> Unit = {}): PendingIntent =
        PendingIntent.getActivity(
            ctx, codigo,
            Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP).apply(extras),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    private fun acao(ctx: Context, acao: String, id: String, codigo: Int): PendingIntent =
        PendingIntent.getBroadcast(
            ctx, codigo,
            Intent(ctx, AvisoReceiver::class.java).setAction(acao).putExtra(EXTRA_ID, id),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    fun numero(id: String) = id.hashCode() and 0x0FFFFFFF

    /** Confere tudo e mostra os avisos de hoje (ou só os de [somente]). Retorna quantos avisos saíram. */
    fun verificar(ctx: Context, somente: Set<Int>? = null): Int {
        Dados.iniciar(ctx)
        Dados.atualizarRecorrentes()
        if (!podeNotificar(ctx)) return 0
        val a = Dados.ajustes.value
        val h = hoje()
        var total = 0

        for (c in Dados.visiveis(Dados.contas.value)) {
            if (c.paga || c.adiadoAte > h) continue
            val falta = c.vencimento - h
            val (titulo, texto, discreto) = when {
                falta < 0 -> Triple("⚠️ ${c.nome} está atrasada", "${dinheiro(c.valor)} · venceu há ${dias(-falta)}", "⚠️ 1 conta atrasada")
                falta == 0L && a.avisarNoDia -> Triple("📅 ${c.nome} vence hoje", dinheiro(c.valor), "📅 1 conta vence hoje")
                falta == a.diasAntes.toLong() -> Triple(
                    "📅 ${c.nome} vence em ${dias(falta)}",
                    "${dinheiro(c.valor)} · ${diaSemana(c.vencimento)}, ${ddmm(c.vencimento)}",
                    "📅 1 conta vence em ${dias(falta)}",
                )
                else -> continue
            }
            val n = numero(c.id)
            val corpo = if (c.estimado) "$texto · valor estimado, toque para atualizar" else texto
            if (somente != null && n !in somente) continue
            val saiu = publicar(
                ctx, n, CANAL_CONTAS, titulo, corpo, discreto,
                abrirApp(ctx, n) { putExtra(EXTRA_ID, c.id) },
            ) {
                if (c.codigo.isNotBlank()) addAction(0, "Copiar código", acao(ctx, COPIAR, c.id, n + 1))
                if (a.bloqueio) {
                    // Com o bloqueio ligado, mexer na conta passa pela digital: os botões abrem o app.
                    addAction(0, "Já paguei", abrirApp(ctx, n + 2) { putExtra(EXTRA_PAGAR, c.id) })
                    addAction(0, "Adiar 1 dia", abrirApp(ctx, n + 3) { putExtra(EXTRA_ADIAR, c.id) })
                } else {
                    addAction(0, "Já paguei", acao(ctx, PAGUEI, c.id, n + 2))
                    addAction(0, "Adiar 1 dia", acao(ctx, ADIAR, c.id, n + 3))
                }
            }
            if (saiu) total++
        }

        for (p in Dados.cobrancas.value) {
            if (p.quitada) continue
            val atraso = h - p.vencAtual
            // Alguma parcela em aberto vence hoje?
            val venceHoje = (0 until p.n).any { p.vencDaParcela(it) == h && !p.parcelaPaga(it) }
            val parcela = p.rotuloParcela(h).let { if (it.isEmpty()) "" else " · $it" }
            val (titulo, texto, discreto) = when {
                atraso > 0 && p.lembrarCada > 0 && atraso % p.lembrarCada == 0L ->
                    Triple(
                        "🤝 ${p.primeiroNome} está atrasado há ${dias(atraso)}",
                        "${dinheiro(p.aCobrar(h))}$parcela · era para ${ddmm(p.vencAtual)}",
                        "🤝 1 cobrança atrasada",
                    )
                venceHoje || atraso == 0L -> Triple(
                    "🤝 Hoje é o dia de cobrar ${p.primeiroNome}",
                    "${dinheiro(p.aCobrar(h))}$parcela${p.descricao.let { if (it.isBlank()) "" else " · $it" }}",
                    "🤝 1 cobrança para hoje",
                )
                else -> continue
            }
            val n = numero(p.id)
            if (somente != null && n !in somente) continue
            val saiu = publicar(
                ctx, n, CANAL_COBRANCAS, titulo, texto, discreto,
                abrirApp(ctx, n) { putExtra(EXTRA_PESSOA, p.id) },
            ) { addAction(0, "Cobrar no WhatsApp", abrirApp(ctx, n + 1) { putExtra(EXTRA_COBRAR, p.id) }) }
            if (saiu) total++
        }
        return total
    }
}

class AvisoReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        Dados.iniciar(ctx)
        val id = intent.getStringExtra(Avisos.EXTRA_ID)
        when (intent.action) {
            Avisos.DISPARAR -> {
                Avisos.verificar(ctx)
                Avisos.agendar(ctx)
                Widgets.atualizar(ctx)
                // Backup da semana e procura de atualização em segundo plano (precisa de internet, então não trava o aviso).
                val pendente = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        Avisos.backupSemanal(ctx)
                        Avisos.procurarAtualizacao(ctx)
                    } finally {
                        pendente.finish()
                    }
                }
            }
            Avisos.PAGUEI -> if (id != null) {
                Dados.marcarPaga(id, true)
                NotificationManagerCompat.from(ctx).cancel(Avisos.numero(id))
                Toast.makeText(ctx, "Marcada como paga ✅", Toast.LENGTH_SHORT).show()
            }
            Avisos.ADIAR -> if (id != null) {
                Dados.adiar(id)
                NotificationManagerCompat.from(ctx).cancel(Avisos.numero(id))
                Toast.makeText(ctx, "Te lembro amanhã", Toast.LENGTH_SHORT).show()
            }
            Avisos.COPIAR -> if (id != null) {
                val c = Dados.conta(id) ?: return
                ctx.getSystemService(ClipboardManager::class.java)
                    .setPrimaryClip(ClipData.newPlainText("Código", c.codigo))
                Toast.makeText(ctx, "Código copiado", Toast.LENGTH_SHORT).show()
            }
        }
    }
}

class InicioReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        Dados.iniciar(ctx)
        Avisos.agendar(ctx)
    }
}

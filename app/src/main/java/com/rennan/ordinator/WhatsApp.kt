package com.rennan.ordinator

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast

enum class Tom(val rotulo: String) { LEVE("😊 Leve"), NORMAL("🙂 Normal"), FIRME("😐 Firme") }

object WhatsApp {
    /** Número no formato do WhatsApp: (96) 99999-1234 -> 5596999991234. */
    fun numero(telefone: String): String {
        val d = telefone.filter { it.isDigit() }.trimStart('0')
        return if (d.length in 10..11) "55$d" else d
    }

    fun intent(telefone: String, texto: String): Intent {
        val n = numero(telefone)
        val url = if (n.isEmpty()) "https://wa.me/?text=${Uri.encode(texto)}" else "https://wa.me/$n?text=${Uri.encode(texto)}"
        return Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    /** Abre a conversa com a mensagem pronta (você só toca em enviar) e anota no histórico. */
    fun cobrar(ctx: Context, c: Cobranca, texto: String) {
        try {
            ctx.startActivity(intent(c.telefone, texto))
            Dados.registrarEvento(c.id, "Cobrança enviada")
        } catch (e: Exception) {
            Toast.makeText(ctx, "Não achei o WhatsApp neste celular", Toast.LENGTH_LONG).show()
        }
    }

    fun mensagem(
        c: Cobranca,
        tom: Tom,
        a: Ajustes,
        comPix: Boolean = true,
        comValor: Boolean = true,
        comHistorico: Boolean = false,
        hojeDia: Long = hoje(),
    ): String {
        val nome = c.primeiroNome.ifBlank { "tudo bem" }
        val venc = c.vencAtual
        val atraso = hojeDia - venc
        val parcela = c.rotuloParcela(hojeDia).let { if (it.isEmpty()) "" else " ($it)" }
        val valor = (if (comValor) " de ${dinheiro(c.aCobrar(hojeDia))}" else "") + parcela
        val sobre = c.descricao.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: ""
        val quando = when {
            atraso > 0 -> "que ficou pra dia ${ddmm(venc)}"
            atraso == 0L -> "que ficou pra hoje"
            else -> "que fica pra dia ${ddmm(venc)}"
        }
        val corpo = when (tom) {
            Tom.LEVE -> "Oi $nome, tudo bem? 😊 Só passando pra lembrar daquele valor$valor$sobre $quando. Quando der, me avisa!"
            Tom.NORMAL -> "Oi $nome, tudo bem? Passando pra lembrar daquele valor$valor$sobre $quando. Consegue acertar essa semana?"
            Tom.FIRME -> if (atraso > 0) {
                "Olá $nome. O pagamento$valor$sobre, combinado para ${ddmm(venc)}, está atrasado há ${dias(atraso)}. " +
                    "Preciso que você acerte até ${ddmm(hojeDia + 3)}."
            } else {
                "Olá $nome. Lembrando do pagamento$valor$sobre, combinado para ${ddmm(venc)}. Conto com você."
            }
        }
        val sb = StringBuilder(corpo)
        if (comHistorico && c.pago > 0) sb.append("\n\nJá recebi ${dinheiro(c.pago)}; falta ${dinheiro(c.falta)}.")
        if (comPix && a.chavePix.isNotBlank()) sb.append("\n\nPix: ${a.chavePix}")
        when (tom) {
            Tom.LEVE -> sb.append("\n\nObrigado!")
            Tom.NORMAL -> sb.append("\n\nValeu! 👊")
            Tom.FIRME -> if (a.nome.isNotBlank()) sb.append("\n\n${a.nome}")
        }
        return sb.toString()
    }
}

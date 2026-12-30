package com.rennan.ordinator

import android.content.Context

fun conta(id: String, nome: String, emDias: Long, comprovante: String = "", paga: Boolean = false) = Conta(
    id = id, serie = id, nome = nome, icone = "⚡", valor = 28740, vencimento = hoje() + emDias, dia = 1, tipo = Tipo.UNICA,
    codigo = "123", comprovante = comprovante, paga = paga, pagaEm = if (paga) hoje() else 0,
)

/** 2 contas (uma atrasada, uma paga com comprovante) e 1 cobrança para hoje (com comprovante). */
fun dadosDeTeste(ctx: Context, bloqueio: Boolean = false) {
    Comprovantes.arquivo(ctx, "comp_1.jpg").writeText("foto")
    Comprovantes.arquivo(ctx, "comp_2.pdf").writeText("pdf")
    Dados.substituir(
        Conteudo(
            listOf(conta("luz", "Conta de luz", -3), conta("agua", "Conta de água", -1, "comp_1.jpg", paga = true)),
            listOf(
                Cobranca(
                    id = "rai", nome = "Raimundo Silva", telefone = "", descricao = "", valor = 80000, vencimento = hoje(),
                    criadaEm = hoje(), pagamentos = listOf(Pagamento(20000, hoje(), "comp_2.pdf")),
                ),
            ),
            Ajustes(nome = "Rennan", atualizarSozinho = false),
        ),
    )
    Dados.salvarAjustes(Dados.ajustes.value.copy(bloqueio = bloqueio))
}

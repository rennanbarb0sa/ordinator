# Ordinator — contas a pagar e cobranças

App Android (Kotlin + Jetpack Compose). Seus dados ficam só no celular.

## O que faz

**Contas**
- Cadastro digitando, lendo o código de barras do boleto (câmera, foto ou PDF) ou o Pix copia e cola / QR Code
- Do boleto, o app tira valor, vencimento e banco; do Pix, valor e quem recebe
- Repetição: única, fixa (mesmo valor todo mês), valor muda (o app pede o valor novo) e parcelada (14/48… para na última)
- Tela inicial: falta pagar no mês, vencidas, próximos dias, mais adiante e pagas

**Avisos** (uma vez por dia, na hora escolhida)
- X dias antes do vencimento (padrão 5) e todo dia depois de vencida, até marcar paga
- Botões na notificação: Copiar código · Já paguei · Adiar 1 dia

**Cobranças**
- Quem te deve, quanto já pagou, histórico de pagamentos e cobranças
- No dia combinado: aviso com o botão "Cobrar no WhatsApp"
- Atrasou: lembra de novo todo dia, a cada 3 ou 7 dias (você escolhe)
- Mensagem pronta em 3 tons (leve, normal, firme), com valor e sua chave Pix; abre o seu WhatsApp e você só toca em enviar

**Backup** (Ajustes → Backup)
- Exportar e importar um arquivo `.ordinator` (zip com contas, cobranças, ajustes e comprovantes; sem senha)
- Automático toda semana: numa pasta do celular (guarda os 4 últimos) ou num arquivo do Google Drive
- Antes de restaurar, o app guarda uma cópia do estado atual

**Bloqueio com digital**
- Avisos na tela travada sem nome nem valor; "Já paguei" e "Adiar" abrem o app e pedem a digital
- Diálogos e folhas abertos fecham quando o app trava

## Gerar o APK

Cada envio para `main` roda o Actions ("Gerar APK", ~5 min) e publica o APK em **Releases**.
Precisa do segredo `ORDINATOR_SENHA_NOVA` (Settings → Secrets and variables → Actions).
A chave está cifrada em `assinatura/ordinator-2.jks.enc`; `linhagem.bin` prova que ela sucede a chave antiga.

## Testes

Cada envio para um ramo que não seja `main` roda o Actions ("Testar"): compila e testa backup, avisos e bloqueio num Android virtual.

## Limites honestos

- A leitura do boleto pela câmera usa o leitor do Google Play Services.
- Boleto de concessionária (luz, água) não traz o vencimento no código: escolha a data.
- O aviso diário usa alarme do Android que pode atrasar alguns minutos com economia de bateria.
- Lembretes seus por WhatsApp (bot) ficam para uma próxima versão.

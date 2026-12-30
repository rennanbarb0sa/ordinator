#!/usr/bin/env bash
# Assinatura do APK com troca de chave (APK Signature Scheme v3, Android 9+).
# A "linhagem" é a prova, assinada pela chave antiga, de que a nova é a sucessora dela. Com isso a versão
# nova instala por cima da antiga sem apagar os dados, e a chave antiga deixa de servir para atualizar o app.
# As senhas só chegam por variável de ambiente (segredos do GitHub); nunca aparecem no log.
set -euo pipefail
APKSIGNER="$(ls -d "$ANDROID_HOME"/build-tools/*/ | sort -V | tail -1)apksigner"

case "$1" in
  criar) # criar <chave.jks>   (senha em SENHA_NOVA)
    keytool -genkeypair -keystore "$2" -storetype PKCS12 -alias ordinator -keyalg RSA -keysize 4096 \
      -validity 36500 -dname "CN=Ordinator" -storepass:env SENHA_NOVA -keypass:env SENHA_NOVA
    ;;
  linhagem) # linhagem <antiga.jks> <nova.jks> <saida>   (senhas em SENHA_ANTIGA e SENHA_NOVA)
    "$APKSIGNER" rotate --out "$4" \
      --old-signer --ks "$2" --ks-key-alias ordinator --ks-pass env:SENHA_ANTIGA --key-pass env:SENHA_ANTIGA \
      --new-signer --ks "$3" --ks-key-alias ordinator --ks-pass env:SENHA_NOVA --key-pass env:SENHA_NOVA
    ;;
  assinar) # assinar <entrada.apk> <saida.apk> <nova.jks> <linhagem>   (senha em SENHA_NOVA)
    # O app exige Android 10, então basta a assinatura v3; assim a chave antiga não é mais necessária.
    "$APKSIGNER" sign --ks "$4" --ks-key-alias ordinator --ks-pass env:SENHA_NOVA --key-pass env:SENHA_NOVA \
      --lineage "$5" --rotation-min-sdk-version 28 --min-sdk-version 29 \
      --v1-signing-enabled false --v2-signing-enabled false --v3-signing-enabled true \
      --out "$3" "$2"
    "$APKSIGNER" verify --verbose --print-certs --min-sdk-version 29 "$3"
    ;;
  *) echo "uso: chave.sh criar|linhagem|assinar"; exit 2 ;;
esac

#!/usr/bin/env bash
# No emulador, com chaves de TESTE: a versão com chave nova entra por cima sem apagar os dados,
# e um APK assinado só com a chave antiga deixa de instalar por cima.
set -euxo pipefail
T=$(mktemp -d); APK=app/build/outputs/apk/debug/app-debug.apk; P=com.rennan.ordinator
export SENHA_ANTIGA=teste-antiga SENHA_NOVA=teste-nova
APKSIGNER="$(ls -d "$ANDROID_HOME"/build-tools/*/ | sort -V | tail -1)apksigner"
SENHA_NOVA=$SENHA_ANTIGA bash .github/chave.sh criar "$T/antiga.jks"
bash .github/chave.sh criar "$T/nova.jks"
bash .github/chave.sh linhagem "$T/antiga.jks" "$T/nova.jks" "$T/linhagem"
"$APKSIGNER" sign --ks "$T/antiga.jks" --ks-pass env:SENHA_ANTIGA --out "$T/antigo.apk" "$APK"
bash .github/chave.sh assinar "$APK" "$T/novo.apk" "$T/nova.jks" "$T/linhagem"

adb uninstall $P || true
adb install "$T/antigo.apk"
adb shell "run-as $P sh -c 'mkdir -p files && echo dados-de-antes > files/prova.txt'"
adb install -r "$T/novo.apk"
test "$(adb shell run-as $P cat files/prova.txt | tr -d '\r')" = dados-de-antes
# De novo com a nova por cima dela mesma (as próximas atualizações).
adb install -r "$T/novo.apk"
if adb install -r "$T/antigo.apk"; then echo "ERRO: a chave antiga ainda instala por cima"; exit 1; fi
test "$(adb shell run-as $P cat files/prova.txt | tr -d '\r')" = dados-de-antes
adb shell monkey -p $P -c android.intent.category.LAUNCHER 1
sleep 8
adb shell pidof $P
echo "TROCA DE CHAVE OK no Android $(adb shell getprop ro.build.version.release)"

#!/usr/bin/env bash
# No emulador: instala a 0.6.0 publicada e atualiza para o APK com a chave nova, sem perder dados.
set -euxo pipefail
P=com.rennan.ordinator; D=/data/data/$P/files
curl -fsSL -o "$RUNNER_TEMP/publicado.apk" https://github.com/rennanbarb0sa/ordinator/releases/download/v0.6.0-build7/Ordinator-0.6.0.apk
adb root; adb wait-for-device
adb install "$RUNNER_TEMP/publicado.apk"
adb shell monkey -p $P -c android.intent.category.LAUNCHER 1; sleep 8
adb shell "mkdir -p $D && echo dados-de-antes > $D/prova.txt"
adb install -r "$1"
test "$(adb shell cat $D/prova.txt | tr -d '\r')" = dados-de-antes
adb shell monkey -p $P -c android.intent.category.LAUNCHER 1; sleep 8
adb shell pidof $P
adb shell dumpsys package $P | grep versionCode
if adb install -r -d "$RUNNER_TEMP/publicado.apk"; then echo "ERRO: a chave antiga ainda instala por cima"; exit 1; fi
echo "TROCA REAL OK"

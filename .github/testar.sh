#!/usr/bin/env bash
# Uso: testar.sh CLASSE_DE_TESTE. Roda dentro do emulador do Actions: instala, testa e traz as capturas de tela.
set -u
adb shell mkdir -p /data/local/tmp/capturas /sdcard/Documents/Ordinator
adb shell settings put global hide_error_dialogs 1 # travadinhas do lançador do emulador
gradle connectedDebugAndroidTest --stacktrace -Pandroid.testInstrumentationRunnerArguments.class="com.rennan.ordinator.$1"
r=$?
adb pull /data/local/tmp/capturas capturas || mkdir -p capturas
adb logcat -d -s Ordinator:V AndroidRuntime:E TestRunner:V > capturas/log.txt
exit $r

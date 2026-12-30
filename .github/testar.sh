#!/usr/bin/env bash
# Roda dentro do emulador do Actions: instala, testa e traz as capturas de tela.
set -u
adb shell mkdir -p /data/local/tmp/capturas /sdcard/Documents/Ordinator
adb shell settings put global hide_error_dialogs 1 # travadinhas do lançador do emulador
gradle connectedDebugAndroidTest --stacktrace
r=$?
adb pull /data/local/tmp/capturas capturas || mkdir -p capturas
adb logcat -d -s Ordinator:V AndroidRuntime:E TestRunner:V > capturas/log.txt
exit $r

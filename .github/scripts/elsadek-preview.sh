#!/bin/bash
# Captura de la vista previa (sin publicar): instala la versión de prueba y saca la pantalla de inicio
# con el bar de volumen + clima, la barra de 4 botones y las cinco cajas del tablero.
set -x
mkdir -p capturas
P=com.elsadek.car.debug
A=$P/com.stradaos.launcher.Main
adb wait-for-device
adb root; sleep 3; adb wait-for-device
adb shell settings put global hide_error_dialogs 1
adb shell sysctl -w net.ipv6.conf.all.disable_ipv6=1 >/dev/null 2>&1
adb shell sysctl -w net.ipv6.conf.default.disable_ipv6=1 >/dev/null 2>&1
adb shell settings put global auto_time_zone 0
adb shell setprop persist.sys.timezone Africa/Cairo
adb shell cmd location set-location-enabled true || true
adb emu geo fix 31.2357 30.0444
adb install -r -g app/build/outputs/apk/debug/*.apk
adb shell pm grant $P android.permission.ACCESS_FINE_LOCATION || true
adb shell appops set $P SYSTEM_ALERT_WINDOW allow || true
adb logcat -c
adb shell am start -n $A --es prueba saltar; sleep 8
adb shell am start -n $A --es prueba barra; sleep 5
adb shell am start -n $A --es prueba aceite-demo; sleep 3
adb shell am start -n $A --es prueba clima-ya; sleep 14
adb shell am start -n $A --es prueba obd-demo; sleep 5
# 2.23.0.124: la barra de nueve accesos de Mohamed, tal cual (gancho de prueba), y una pista para la tarjeta de audio
adb shell am start -n $A --es prueba dock-elsadek; sleep 3
adb shell am start -n $A --es prueba pista-demo; sleep 6
adb exec-out screencap -p > capturas/1-inicio.png
sleep 2
adb exec-out screencap -p > capturas/2-inicio.png
adb logcat -d | grep -iE "elsadek|StradaOS|FATAL" | tail -20 > capturas/log.txt || true
ls -la capturas

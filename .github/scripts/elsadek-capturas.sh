#!/bin/bash
# Elsadek Car (versión de prueba): instala, abre y saca capturas del inicio, el viaje y el horario de oración.
set -x
mkdir -p capturas
P=com.elsadek.car.debug
A=$P/com.stradaos.launcher.Main
adb wait-for-device
# como en Egipto: hora de El Cairo y ubicación en El Cairo
adb root; sleep 3; adb wait-for-device
adb shell settings put global hide_error_dialogs 1
adb shell sysctl -w net.ipv6.conf.all.disable_ipv6=1 >/dev/null 2>&1   # la máquina de GitHub no tiene salida IPv6
adb shell sysctl -w net.ipv6.conf.default.disable_ipv6=1 >/dev/null 2>&1
adb shell settings put global auto_time_zone 0
adb shell setprop persist.sys.timezone Africa/Cairo
adb shell cmd location set-location-enabled true || true
adb emu geo fix 31.2357 30.0444
adb install -r -g app/build/outputs/apk/debug/*.apk
# 2.23.0.124: el emulador de GitHub conserva datos de pruebas anteriores; se borran para que la app arranque
# como una instalación nueva y se vea la barra por defecto de verdad.
adb shell pm clear $P >/dev/null 2>&1 || true
adb shell pm grant $P android.permission.ACCESS_FINE_LOCATION || true
adb logcat -c
shot() { sleep "$2"; adb exec-out screencap -p > "capturas/$1.png"; }
adb shell am start -n $A --es prueba saltar; sleep 8
adb shell am start -n $A --es prueba odo-demo; sleep 2
adb emu geo fix 31.2358 30.0445
# el clima a veces tarda en cargar: se pide otra vez justo antes de la foto para que la franja no salga vacía
adb shell am start -n $A --es prueba clima-ya; sleep 3
# 2.23.0.124: cancion de ejemplo justo antes de la foto, para que la tarjeta de audio salga con caratula,
# tiempo y barra de avance (el aviso se aplica al vuelo, sin cerrar la app)
adb shell am start -n $A --es prueba dock-elsadek; sleep 3
adb shell am start -n $A --es prueba pista-demo; shot 1-inicio 4
# 2.24: pantalla de aplicaciones (rejilla + widgets + tarjeta de música)
adb shell am start -n $A --es prueba apps; shot 40-apps 4
adb shell am start -n $A --es prueba apps-cerrar; sleep 2
# 2.24: al cerrar la pantalla nueva vuelve la clásica (mapa, OBD, barra de control): se comprueba que sigue igual
adb shell am start -n $A --es prueba pref:home_start=map; sleep 2
adb shell am start -n $A --es prueba apps-cerrar; sleep 2
adb shell am start -n $A --es prueba obd-demo; shot 41-clasico 4
adb shell am start -n $A --es prueba pref:home_start=panel; sleep 1
# معاينة سريعة: الرئيسية + التابلوه بأرقام تجريبية
adb shell am start -n $A --es prueba obd-demo; shot 36-obd-tres 4
# 2.23.0.129: las cinco casillas bajo el velocímetro (حرارة، فولت، حمل، rpm، زيت) leyendo de verdad
adb shell am start -n $A --es prueba obd-demo; shot 42-obd-cinco 4
# aviso de velocidad ligero: en ciudad (85 > 80) y en via rapida (125 > 120), antes de abrir dialogos
adb shell am start -n $A --es prueba velocidad:85; sleep 2; adb exec-out screencap -p > capturas/5-aviso-80.png; sleep 3
adb shell am start -n $A --es prueba velocidad:125; sleep 2; adb exec-out screencap -p > capturas/5-aviso-120.png; sleep 3
adb shell am start -n $A --es prueba viaje-demo; shot 2-viaje 5
adb shell am start -n $A --es prueba oracion; shot 3-oracion 5
adb shell input keyevent KEYCODE_BACK
adb shell am start -n $A --es prueba ajustes:1; shot 4-ajustes 6
# asistente de voz: saludo y aviso de velocidad (el texto queda en el registro como ElsadekVoz)
adb shell am start -n $A --es prueba saludo; sleep 8
adb shell am start -n $A --es prueba velocidad; sleep 4
adb shell am start -n $A --es prueba mant-demo; sleep 3
adb shell am start -n $A --es prueba via; sleep 25
Q='[out:json][timeout:20];way(around:1500,29.9890,31.2110)[highway~"^(motorway|trunk|motorway_link|trunk_link)$"];out tags geom;'
for U in https://overpass-api.de/api/interpreter https://overpass.private.coffee/api/interpreter https://maps.mail.ru/osm/tools/overpass/api/interpreter; do
  echo "$U: $(curl -s -m 40 -A 'ElsadekCar/1.0 (Android car launcher)' -o /dev/null -w '%{http_code} %{size_download}' -G --data-urlencode "data=$Q" $U)" >> capturas/overpass.txt
done
adb shell am start -n $A --es prueba ajustes:3; sleep 3
adb exec-out screencap -p > capturas/6-ajustes-voz-a.png
adb shell input swipe 640 600 640 150 300; sleep 2
adb exec-out screencap -p > capturas/6-ajustes-voz-b.png
# el carro «se durmió» 20 min: se adelanta el reloj y debe saludar solo (detector de suspensión)
adb shell am start -n $A --es prueba pref:greet_last=; sleep 2
J=$(TZ=Africa/Cairo date -d '+20 min' +%m%d%H%M%Y.%S); echo "salto a $J"
adb shell date "$J" || true
sleep 45
adb logcat -d | grep -E "arranque detectado|ElsadekVoz: (Buenos|صباح|مساء)" | tail -4 > capturas/arranque.txt
# comandos de voz (el texto como si lo hubiera reconocido Google)
adb shell am start -n $A --es prueba "'comando:الساعة كام'"; sleep 6
adb shell am start -n $A --es prueba "'comando:شغل إذاعة القرآن الكريم'"; sleep 25
adb shell am start -n $A --es prueba "'comando:وقف الراديو'"; sleep 4
adb shell am start -n $A --es prueba "'comando:افتح Chrome'"; sleep 6
adb exec-out screencap -p > capturas/10-comando-abrir.png
adb shell am start -n $A --es prueba inicio; sleep 3
echo "mapa egipto: $(curl -sI -m 30 https://download.mapsforge.org/maps/v5/africa/egypt.map | grep -iE '^HTTP|content-length' | tr -d '\r' | tr '\n' ' ')" > capturas/mapa.txt
# radio por internet: lista de Egipto, reproduce la primera y la ventana
adb shell am start -n $A --es prueba radio-demo; sleep 30
adb shell dumpsys media_session | grep -E "ElsadekRadio|state=PlaybackState" | head -6 > capturas/radio-sesion.txt
adb shell am start -n $A --es prueba inicio; shot 7a-radio-inicio 4
adb shell am start -n $A --es prueba radio; shot 7-radio 5
adb shell input keyevent KEYCODE_BACK
# cuadro del odómetro: los tres modos
adb shell am start -n $A --es prueba inicio; shot 11-odo-total 3
adb shell am start -n $A --es prueba pref:odo_view=1; shot 11-odo-viaje 3
adb shell am start -n $A --es prueba pref:odo_view=2; shot 11-odo-aceite 3
adb shell am start -n $A --es prueba pref:odo_view=0; sleep 2
# temas: «Azul marino y oro» en el inicio y la galería en Ajustes → Apariencia
adb shell am start -n $A --es prueba pref:palette=1; shot 8-tema-inicio 6
adb shell am start -n $A --es prueba ajustes:5; shot 9-temas 5
adb shell am start -n $A --es prueba pref:palette=0; sleep 3
# 2.24: خلفيات، أزرار عريضة، شعار العربية، وإشعار «قسّم الشاشة»
adb shell am start -n $A --es prueba inicio; shot 14-fondo-estrellas 4
adb shell am start -n $A --es prueba fondo:sunset; shot 14-fondo-atardecer 5
adb shell am start -n $A --es prueba fondo:aurora; shot 14-fondo-aurora 5
adb shell am start -n $A --es prueba fondo:stars; sleep 3
adb shell am start -n $A --es prueba dividir-aviso; sleep 2
adb shell cmd statusbar expand-notifications; shot 15-aviso-dividir 3
adb shell cmd statusbar collapse; sleep 1
adb shell am start -n $A --es prueba nav-buscar; shot 16-destino 5
adb shell input keyevent 4; sleep 1
# ── MoCar: cada idea con sus capturas ──
# 1) vuelo de la cámara hasta la flecha
adb shell am start -n $A --es prueba inicio; sleep 3
adb shell am start -n $A --es prueba volar; shot 17-volar-a 0.6
shot 17-volar-b 0.9
shot 17-volar-c 0.9
shot 17-volar-d 2.5
# 2) mover el mapa con el dedo, alfiler + «Empezar ruta», y «Elegir en el mapa» en «حدد وجهتك»
adb shell am start -n $A --es prueba inicio; sleep 3
adb shell input swipe 760 260 600 330 600; shot 18-mover 1.5
adb shell am start -n $A --es prueba alfiler; shot 18-alfiler 2
adb shell am start -n $A --es prueba nav-buscar; shot 18-destino-3-formas 4
adb shell input keyevent 4; sleep 1
# 3) la ruta no se calculó → «Reintentar» en el mismo lugar
adb shell am start -n $A --es prueba inicio; sleep 3
adb shell am start -n $A --es prueba ruta-falla; shot 19-reintentar 2
# 4) tablero cyber (números de prueba como con la pieza OBD)
adb shell am start -n $A --es prueba inicio; sleep 3
adb shell am start -n $A --es prueba cyber-demo; shot 20-cyber 3
# 4b) tablero con la pieza OBD: las tres cajas con número, y lo que se ve cuando falta una lectura
adb shell am start -n $A --es prueba obd-demo; shot 36-obd-tres 3
adb shell am start -n $A --es prueba obd-demo-parcial; shot 37-obd-parcial 3
adb shell am start -n $A --es prueba obd-demo-sin; shot 38-obd-sin 3
# 4c) ajustes → الشاشة الرئيسية → قطعة الكشف (OBD): الصفوف بقت ظاهرة من غير ما تختار قطعة
adb shell am start -n $A --es prueba ajustes:3; shot 39a-obd-inicio-ajustes 5
adb shell input swipe 640 620 640 120 400; sleep 2
adb shell input swipe 640 620 640 120 400; sleep 2
adb exec-out screencap -p > capturas/39-obd-ajustes.png
adb shell input swipe 640 620 640 160 400; sleep 2
adb exec-out screencap -p > capturas/39b-obd-ajustes.png
# قسم «قطعة الكشف (OBD)» كامل: نزول تدريجي بصور لحد ما الصفوف كلها تبان
adb shell am start -n $A --es prueba ajustes:3; sleep 4
for i in 1 2 3 4 5 6 7 8; do adb shell input swipe 640 600 640 300 900; sleep 1.2; adb exec-out screencap -p > capturas/39c-obd-$i.png; done
# 5) botones 3D grandes: «Volver a tu ubicación» amarillo en el mapa y «Volver al inicio» en los ajustes
adb shell am start -n $A --es prueba inicio; sleep 3
adb shell input swipe 760 260 560 330 600; shot 21-movido 1.5
adb shell input tap 410 315; shot 21-volver-ubicacion 2.5
adb shell am start -n $A --es prueba ajustes:2; shot 21-inicio-grande 4
# pantalla de فحص الكاميرا (diagnóstico de la cámara de reversa)
adb shell am start -n $A --es prueba camara-diag; shot 25-camara-diag 4
adb shell input keyevent KEYCODE_BACK; sleep 2   # cerrar el diálogo antes de las fotos del dock
# color de los azulejos: dos niveles (suave y fuerte) para elegir
adb shell am start -n $A --es prueba dock-color:1; sleep 4; adb exec-out screencap -p > capturas/26-dock-color-suave.png
adb shell am start -n $A --es prueba dock-color:2; sleep 4; adb exec-out screencap -p > capturas/26-dock-color-fuerte.png
adb shell am start -n $A --es prueba dock-color:0; sleep 3; adb exec-out screencap -p > capturas/26-dock-color-sin.png
# barra como la de Mohamed: azulejos de funciones mezclados con accesos directos a apps
adb shell am start -n $A --es prueba dock-mix; sleep 3
adb shell am start -n $A --es prueba dock-color:2; sleep 4; adb exec-out screencap -p > capturas/29-dock-mix.png
adb shell am start -n $A --es prueba dock-mix-off; sleep 2
adb shell am start -n $A --es prueba inicio; sleep 2
# 6) video dentro de la tarjeta del mapa (YouTube) y la tapa de seguridad andando
adb shell am start -n $A --es prueba video-yt; shot 22-video-youtube 14
adb shell am start -n $A --es prueba video-vel:60; shot 22-video-andando 2
adb shell am start -n $A --es prueba video-vel:0; sleep 1
adb shell am start -n $A --es prueba video-cerrar; sleep 2
# 7) hay versión nueva: ícono amarillo arriba
adb shell am start -n $A --es prueba actualizacion-demo; shot 23-actualizacion 2
adb shell am start -n $A --es prueba pref:upd_avail=; sleep 1
# 8) calibrar la velocidad (a 60 km/h simulados con el GPS del emulador)
adb shell am start -n $A --es prueba calibrar; sleep 2
adb shell input tap 760 330; adb shell input tap 760 330; shot 24-calibrar 2
adb shell input keyevent 4; sleep 1
# 9) el viaje sigue contando después de cerrar y volver: 12 km guardados + 3 km recorridos con la app cerrada
adb shell am start -n $A --es prueba viaje-vuelta; sleep 2; shot 25-viaje-antes 1
adb emu geo fix 31.2357 30.0444; sleep 2; adb emu geo fix 31.2358 30.0445; shot 25-viaje-vuelta 3
# 10) أماكني: بيت ماما، مزارع المصرية + اقتراح مكان بتركن فيه كتير
adb shell am start -n $A --es prueba mis-lugares; shot 26-mis-lugares 3
adb shell input keyevent 4; sleep 1
# 11) inicio limpio (sin ventanas encima): barra de arriba, tablero, mapa, música y botones
adb shell input keyevent 4; sleep 1; adb shell input keyevent 4; sleep 1
adb shell am start -n $A --es prueba inicio; shot 27-inicio-3d 5
# 12) modo de día (al sol): tema claro de alto contraste con el tablero y las cajas de arriba claras
adb shell am start -n $A --es prueba tema:claro; sleep 4
adb shell am start -n $A --es prueba cyber-demo; shot 28-dia 4
adb shell am start -n $A --es prueba tema:oscuro; sleep 3
adb logcat -d | grep -E "ElsadekVoz|voz:" | tail -30 > capturas/voz.txt
# viaje terminado → se sincroniza con Firebase (car_log_test en la versión de prueba)
adb shell am start -n $A --es prueba viaje-cerrar; sleep 20
DB=https://my-app-sync-11ad9-default-rtdb.europe-west1.firebasedatabase.app
curl -s "$DB/car_log_test.json" > capturas/firebase.json; cat capturas/firebase.json; echo
# se borra la prueba (las reglas no dejan vaciar una app entera: queda «probe» como ancla)
curl -s -X DELETE "$DB/car_log_test/docs.json" > /dev/null
curl -s -X DELETE "$DB/car_log_test/state.json" > /dev/null
adb shell am start -n $A --es prueba inicio; sleep 3
adb shell wm size 720x1280; adb shell wm density 240
adb shell am start -n $A --es prueba inicio; shot 5-vertical 10
adb shell wm size reset; adb shell wm density reset
# botones del marco: F5 → radio con Chrome delante (servicio de accesibilidad) y la prueba de teclas
adb shell settings put secure enabled_accessibility_services $P/com.stradaos.launcher.FrameKeys
adb shell settings put secure accessibility_enabled 1; sleep 3
adb shell am start -n $A --es prueba tecla:135=radio; sleep 2
adb shell am start -n com.android.chrome/com.google.android.apps.chrome.Main; sleep 5
adb shell input keyevent 135; sleep 5
adb shell dumpsys activity activities | grep -E "topResumedActivity" | head -2 > capturas/teclas-frente.txt
adb exec-out screencap -p > capturas/13-tecla-radio.png
adb shell input keyevent KEYCODE_BACK; sleep 2
adb shell am start -n $A --es prueba teclas; sleep 3
adb shell input keyevent 136; sleep 3
adb exec-out screencap -p > capturas/13-tecla-prueba.png
adb shell input keyevent KEYCODE_BACK; sleep 1
{ adb shell dumpsys accessibility | grep -iE "FrameKeys|Bound services|Enabled services" | head -6; adb logcat -d | grep -E "ElsadekKeys" | tail -12; adb shell dumpsys activity activities | grep -E "topResumedActivity|mResumedActivity" | head -3; } > capturas/teclas.txt 2>&1
# ── شريط التحكم العائم: رجوع، صوت، وقف، اللي بعده، سطوع وشاشة سودا — فوق أي تطبيق ──
adb shell appops set $P SYSTEM_ALERT_WINDOW allow
adb shell appops set $P WRITE_SETTINGS allow
adb shell settings put secure enabled_accessibility_services $P/com.stradaos.launcher.FrameKeys
adb shell settings put secure accessibility_enabled 1
adb shell am start -n $A --es prueba barra; sleep 4
adb shell am start -n $A --es prueba inicio; sleep 4
adb exec-out screencap -p > capturas/30-barra-inicio.png
adb shell am start -n com.android.chrome/com.google.android.apps.chrome.Main; sleep 8
adb exec-out screencap -p > capturas/31-barra-chrome.png
# الصف التاني (اللي قبله/بعده، السطوع، الشاشة السودا)
adb shell am start -n $A --es prueba barra-mas; sleep 4
adb exec-out screencap -p > capturas/31b-barra-mas.png
# الشاشة السودا: لازم الجهاز يفضل صاحي والصوت شغال
adb shell dumpsys media_session | grep -E "ElsadekRadio|state=PlaybackState" | head -4 > capturas/barra-media-antes.txt
adb shell am start -n $A --es prueba barra-negro; sleep 3
adb exec-out screencap -p > capturas/32-barra-negro.png
adb shell dumpsys media_session | grep -E "ElsadekRadio|state=PlaybackState" | head -4 > capturas/barra-media-negro.txt
{ adb shell dumpsys power | grep -E "mWakefulness=|Display Power" | head -3; adb shell dumpsys window | grep -E "mCurrentFocus" | head -2; } > capturas/barra-power.txt
# أول لمسة ترجّع الشاشة والشريط
adb shell input tap 640 400; sleep 3
adb exec-out screencap -p > capturas/32b-barra-vuelta.png
# شاشة الإذنين والإعدادين اللي بيفتحوهم
adb shell am start -n $A --es prueba barra-permiso; sleep 3
adb exec-out screencap -p > capturas/33-barra-permiso.png
adb shell input keyevent KEYCODE_BACK; sleep 1
adb shell am start -n $A --es prueba barra-ajustes; sleep 4
adb exec-out screencap -p > capturas/33b-barra-ajustes.png
adb shell input keyevent KEYCODE_BACK; sleep 2
adb shell am start -n $A --es prueba barra-sol-ajustes; sleep 4
adb exec-out screencap -p > capturas/33c-barra-ajustes-sol.png
adb shell input keyevent KEYCODE_BACK; sleep 2
# زرار الرجوع من الشريط فوق تطبيق تاني (خدمة المفاتيح شغالة) — الشريط في مكانه الافتراضي تحت في النص
adb shell am start -n $A --es prueba barra-menos; sleep 3
adb shell am start -n com.android.settings/.Settings; sleep 6
adb shell dumpsys activity activities | grep -E "topResumedActivity" | head -1 > capturas/barra-atras-antes.txt
adb shell input tap 473 653; sleep 4
adb shell dumpsys activity activities | grep -E "topResumedActivity" | head -1 > capturas/barra-atras-despues.txt
adb exec-out screencap -p > capturas/35-barra-atras.png
# سحب الشريط بعيد عن الزاوية (يتسحب بالإصبع ويفضل في مكانه)
adb shell am start -n $A --es prueba inicio; sleep 3
adb shell input swipe 640 490 320 320 700; sleep 2
adb exec-out screencap -p > capturas/34-barra-movida.png
adb shell am start -n $A --es prueba barra-off; sleep 2
adb shell am start -n $A --es prueba inicio; sleep 2
# pantalla dividida (al final: necesita reiniciar con las ventanas libres activadas)
adb shell settings put global enable_freeform_support 1
adb shell settings put global force_resizable_activities 1
adb reboot; adb wait-for-device
until [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = "1" ]; do sleep 3; done; sleep 20
adb shell am start -n $A --es prueba inicio; sleep 6
adb shell am start -n $A --es prueba dividir-demo; sleep 10
adb exec-out screencap -p > capturas/12-dividida.png
adb shell am start -n $A --es prueba inicio; sleep 3
adb shell am start -n $A --es prueba pref:split_ratio=33; sleep 2
# caso real: la app ya estaba abierta a pantalla completa (se cierran las ventanas y Chrome se abre normal antes)
adb shell am force-stop com.android.chrome; adb shell am force-stop com.android.settings; sleep 2
adb shell am start --windowingMode 1 -n com.android.chrome/com.google.android.apps.chrome.Main; sleep 6
adb shell am start -n $A --es prueba inicio; sleep 3
adb shell am start -n $A --es prueba dividir-demo; sleep 8
adb exec-out screencap -p > capturas/12-dividida-tercio.png
adb shell am stack list | grep -E "taskId=.*(chrome|settings)" > capturas/dividida-tercio.txt
{ adb logcat -d | grep -E "ElsadekSplit" | tail -3; adb shell am stack list; } > capturas/dividida.txt 2>&1
# 2.23.0.125: el teclado abierto no debe quedar debajo del bar flotante (Mohamed: «الشريط بيبوظ الكيبورد»)
# el servicio de accesibilidad tiene que estar activo ANTES: es el que ve la ventana del teclado
adb shell appops set $P SYSTEM_ALERT_WINDOW allow
adb shell settings put secure enabled_accessibility_services $P/com.stradaos.launcher.FrameKeys
adb shell settings put secure accessibility_enabled 1; sleep 6
adb shell dumpsys accessibility | grep -iE "FrameKeys|Bound services" | head -4 > capturas/teclado-servicio.txt
adb logcat -c
adb shell am start -n $A --es prueba barra; sleep 4
adb shell am start -n $A --es prueba teclado-demo; sleep 6
adb shell input text "12345"; sleep 3
adb exec-out screencap -p > capturas/40-teclado-propio.png
adb logcat -d | grep -E "ElsadekBar|ElsadekKeys" | tail -30 > capturas/teclado-log.txt
adb shell input keyevent KEYCODE_BACK; sleep 2
adb shell am start -n $A --es prueba inicio; sleep 3
# el caso real de Mohamed: marcar un número (fila 0 * #) con el bar flotante delante
adb shell am start -a android.intent.action.DIAL; sleep 6
adb shell input text "0123456789"; sleep 3
adb exec-out screencap -p > capturas/41-teclado-marcar.png
adb logcat -d | grep -E "ElsadekBar" | tail -20 > capturas/teclado-log-marcar.txt
adb shell input keyevent KEYCODE_BACK; sleep 2
adb logcat -d | grep -E "FATAL|AndroidRuntime" | tail -60 > capturas/errores.txt
adb shell dumpsys package $P | grep -E "versionName|firstInstall" > capturas/paquete.txt
adb shell dumpsys activity services $P | grep -E "ServiceRecord|isForeground" > capturas/servicio.txt
cat capturas/errores.txt
# 2.23.0.121: captura de la vista previa (aceite + clima en el bar + barra de 4 botones)
bash .github/scripts/elsadek-preview.sh || true

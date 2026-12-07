# Elsadek Car — diseño aprobado (mapa 3D + iconos)

Material de diseño aprobado por Mohamed el 7 de diciembre de 2026, para aplicarlo a la edición
«Elsadek Car» (build flavor `-Pelsadek`). Esta carpeta es solo referencia: nada de aquí se carga
todavía en la app.

## Qué hay aquí

| Archivo | Qué es |
|---|---|
| `screens/screen-dark.jpg` | La pantalla completa aprobada, tema oscuro (2400×1350). |
| `screens/screen-day.jpg` | La misma pantalla, tema de día con color (2400×1350). |
| `map/map-persp.png` | La tarjeta del mapa sola, tamaño real (1348×962), tema oscuro. |
| `map/map-persp-day.png` | La tarjeta del mapa sola, tema de día. |
| `icons/*.png` | Los iconos 3D (256 px, fondo transparente): radio, anghami, quran, youtube, settings, apps, tunez. |

El mapa está renderizado con un motor propio (z-buffer, sombra proyectada, ventanas iluminadas) a
partir de la red de calles real de Zagazig (OpenStreetMap) — 878 calles, 953 edificios. Cámara
aprobada: perspectiva desde atrás del coche, inclinación 30°, FOV 36°.

## Dónde toca el código (leído el 7/12/2026, rama `claude/determined-brown-tps9mo`)

### Mapa
- `app/src/main/java/com/stradaos/launcher/LiveMapView.java`
  - Línea ~533: `cam3d.rotateX(tilt)` — el «3D» actual es una **imagen de teselas OSM inclinada**
    con `android.graphics.Camera`. Por eso se ve plano: no hay volumen, solo una foto torcida.
- `app/src/main/java/com/stradaos/launcher/OfflineMap.java`
  - Línea ~302: `BUILDING = 9` — los edificios vienen como `W.ways` con `kind == BUILDING` y
    altura `z` (metros). **Ya hay datos vectoriales con altura**, así que se puede extruir de
    verdad sin descargar nada nuevo.
  - Líneas ~664-682: el «3D» actual de los edificios es un truco: se copia el polígono desplazado
    hacia abajo (`path.offset`) varias veces para simular la pared, más una sombra corrida. Eso es
    lo que hay que sustituir por una extrusión con perspectiva real (proyección de los vértices,
    caras ordenadas por profundidad, luz direccional y sombra sobre el suelo).

### Iconos
- `app/src/main/java/com/stradaos/launcher/Main.java`
  - Línea ~4050: `DOCK_FNS` — cada botón del dock es una función con su dibujo en
    `assets/ic/<clave>.png` (línea ~4255). Los iconos de apps reales (Anghami, Quran, YouTube) no
    vienen de ahí: se resuelven con `IconPack` / el icono del paquete.
  - `app/src/main/assets/ic/` — ahí viven los PNG actuales (glifos planos de Material).
- `app/src/main/java/com/stradaos/launcher/IconPack.java` — soporte de icon packs ADW/Nova
  (`appfilter.xml`). Es el camino limpio para los iconos de apps.

## Cómo se publica

`.github/workflows/elsadek.yml`: cualquier push a una rama `claude/**` compila
`./gradlew assembleRelease -Pelsadek` y publica en el release `elsadek-car`
(https://github.com/mohamedelsadek-elsadek/StradaOS/releases/download/elsadek-car/ElsadekCar.apk).
No hay Android SDK en el entorno local, así que la compilación siempre pasa por Actions.

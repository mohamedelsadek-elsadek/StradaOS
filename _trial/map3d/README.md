# Prueba MapLibre 3D (desechable)

App minima aparte (paquete com.stradaos.map3d) para ver como se ve el mapa 3D con MapLibre
en Android, sin tocar StradaOS. Estilo: OpenFreeMap «liberty» (gratis, sin cuenta ni clave).
Captura: /downloads/maplibre-3d-cairo.png (API 24 x86, emulador con GL por software).

Datos medidos el 14 dic 2026:
- MapLibre 13.8.0: exige minSdk 23 y arrastra AndroidX (fragment/activity/core). StradaOS es
  minSdk 16 y android.useAndroidX=false -> no se puede meter tal cual.
- MapLibre 13.x dibuja con Vulkan por defecto: en el emulador (swiftshader) cayo en
  VulkanRendererStrategy.onSurfaceCreated.
- MapLibre 11.5.1 (OpenGL) con minSdk 21 + useAndroidX=true: compila y dibuja bien; la captura
  es de esta version.

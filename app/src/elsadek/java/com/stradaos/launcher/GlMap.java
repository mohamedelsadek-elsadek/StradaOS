package com.stradaos.launcher;

import android.app.Activity;
import android.graphics.Color;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

/**
 * Mapa 3D de la edicion Elsadek Car: MapLibre (OpenGL) con el estilo libre OpenFreeMap «liberty»
 * (edificios extruidos, sin cuenta ni clave). Se abre encima de la pantalla y sigue la posicion del carro.
 * Vive en src/elsadek/java para que StradaOS normal se pueda compilar sin MapLibre.
 */
public class GlMap {

    private static View overlay;
    private static org.maplibre.android.maps.MapView mapView;
    private static org.maplibre.android.maps.MapLibreMap map;

    public static boolean open(final Activity act, final double lat, final double lon) {
        if (act == null || act.isFinishing()) return false;
        if (overlay != null) return true;
        try {
            org.maplibre.android.MapLibre.getInstance(act);
            final ViewGroup content = (ViewGroup) act.findViewById(android.R.id.content);
            final FrameLayout box = new FrameLayout(act);
            box.setBackgroundColor(0xFF0E1116);

            mapView = new org.maplibre.android.maps.MapView(act);
            mapView.onCreate(null);
            mapView.onStart();
            mapView.onResume();
            box.addView(mapView, new FrameLayout.LayoutParams(-1, -1));

            TextView close = new TextView(act);
            close.setText("\u2715");
            close.setTextColor(Color.WHITE);
            close.setTextSize(20);
            close.setGravity(Gravity.CENTER);
            android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
            g.setShape(android.graphics.drawable.GradientDrawable.OVAL);
            g.setColor(0xE0202228);
            g.setStroke(3, 0xCCFFFFFF);
            close.setBackground(g);
            FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(52, 52);
            clp.gravity = Gravity.TOP | Gravity.END;
            clp.topMargin = 16; clp.rightMargin = 16;
            close.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { close(); } });
            box.addView(close, clp);

            content.addView(box, new FrameLayout.LayoutParams(-1, -1));
            overlay = box;

            final boolean hasFix = !Double.isNaN(lat) && !Double.isNaN(lon);
            mapView.getMapAsync(new org.maplibre.android.maps.OnMapReadyCallback() {
                public void onMapReady(final org.maplibre.android.maps.MapLibreMap m) {
                    map = m;
                    m.setStyle("https://tiles.openfreemap.org/styles/liberty",
                        new org.maplibre.android.maps.Style.OnStyleLoaded() {
                            public void onStyleLoaded(org.maplibre.android.maps.Style st) {
                                m.setCameraPosition(new org.maplibre.android.camera.CameraPosition.Builder()
                                    .target(new org.maplibre.android.geometry.LatLng(hasFix ? lat : 30.0459, hasFix ? lon : 31.2357))
                                    .zoom(15.5).tilt(58).bearing(-20).build());
                                drawRoute(st);
                            }
                        });
                }
            });
            return true;
        } catch (Throwable e) {
            close();
            return false;
        }
    }

    /** Dibuja la ruta activa (Nav.active) como una linea azul sobre el mapa 3D. */
    private static void drawRoute(org.maplibre.android.maps.Style st) {
        try {
            Nav.Route r = Nav.active;
            if (st == null || r == null || r.pts == null || r.pts.length < 4) return;
            StringBuilder sb = new StringBuilder("{\"type\":\"Feature\",\"geometry\":{\"type\":\"LineString\",\"coordinates\":[");
            for (int i = 0; i + 1 < r.pts.length; i += 2) {
                if (i > 0) sb.append(',');
                sb.append('[').append(r.pts[i + 1]).append(',').append(r.pts[i]).append(']');
            }
            sb.append("]},\"properties\":{}}");
            st.addSource(new org.maplibre.android.style.sources.GeoJsonSource("strada-route", sb.toString()));
            org.maplibre.android.style.layers.LineLayer line =
                new org.maplibre.android.style.layers.LineLayer("strada-route-line", "strada-route");
            line.setProperties(
                org.maplibre.android.style.layers.PropertyFactory.lineColor("#2D7FF9"),
                org.maplibre.android.style.layers.PropertyFactory.lineWidth(7f),
                org.maplibre.android.style.layers.PropertyFactory.lineCap("round"),
                org.maplibre.android.style.layers.PropertyFactory.lineJoin("round"));
            st.addLayer(line);
        } catch (Throwable ignored) { }
    }

    /** Centra el mapa en la posicion nueva (si esta abierto). */
    public static void moveTo(final double lat, final double lon) {
        if (map == null || Double.isNaN(lat) || Double.isNaN(lon)) return;
        try {
            map.animateCamera(org.maplibre.android.camera.CameraUpdateFactory
                .newLatLngZoom(new org.maplibre.android.geometry.LatLng(lat, lon), 15.5), 600);
        } catch (Throwable ignored) { }
    }

    public static boolean isOpen() { return overlay != null; }

    public static void close() {
        try {
            if (mapView != null) { mapView.onPause(); mapView.onStop(); mapView.onDestroy(); }
        } catch (Throwable ignored) { }
        mapView = null; map = null;
        try {
            if (overlay != null && overlay.getParent() instanceof ViewGroup)
                ((ViewGroup) overlay.getParent()).removeView(overlay);
        } catch (Throwable ignored) { }
        overlay = null;
    }
}

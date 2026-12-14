package com.stradaos.map3d;

import android.app.Activity;
import android.os.Bundle;
import android.widget.FrameLayout;

public class MainActivity extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        FrameLayout root = new FrameLayout(this);
        org.maplibre.android.MapLibre.getInstance(this);
        org.maplibre.android.maps.MapView mv = new org.maplibre.android.maps.MapView(this);
        mv.onCreate(b);
        root.addView(mv, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
        mv.getMapAsync(new org.maplibre.android.maps.OnMapReadyCallback() {
            public void onMapReady(final org.maplibre.android.maps.MapLibreMap map) {
                map.setStyle("https://tiles.openfreemap.org/styles/liberty", new org.maplibre.android.maps.Style.OnStyleLoaded() {
                    public void onStyleLoaded(org.maplibre.android.maps.Style st) {
                        map.setCameraPosition(new org.maplibre.android.camera.CameraPosition.Builder()
                            .target(new org.maplibre.android.geometry.LatLng(30.0459, 31.2357))
                            .zoom(15.5).tilt(58).bearing(-20).build());
                    }
                });
            }
        });
    }
}

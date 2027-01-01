package com.stradaos.launcher;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;

public class Main extends Activity {

    static int RED = 0xFFFE3211;   // color de acento (configurable)
    static int BG = 0xFF15171C;
    static int CARD = 0xFF1E2128;
    static int INNER = 0xFF262A33;
    static int BTN = 0xFF2A2E37;
    static int DOCK = 0xFF0D0E11;
    static int TEXT = 0xFFF2F3F5;
    static int MUTED = 0xFF8B9099;
    static int SOFT = 0xFFC5C8CE;
    static int CIRCLE = 0xFF23262E;
    static int ICON = 0xFFFFFFFF;
    static boolean LIGHT;
    static int RED_DARK = 0xFF2A1416;

    static final String PKG_HUR = "com.andrerinas.headunitrevived";
    static final String PKG_WEB = "org.bromite.bromite";
    static final String ASSET_HUR = "apps/headunit-revived.apk";

    static final Locale ES = new Locale("es", "CO");

    // ranuras configurables: id, nombre, palabras clave en el nombre de la app, palabras clave en el paquete
    static final String[][] SLOTS = {
        {"radio", "Radio", "radio|fm|收音", "radio|fm"},
        {"bt", "Bluetooth", "bluetooth|bt|teléfono|telefono|phone", "bluetooth|.bt|btphone|btmusic"},
        {"cam", "Cámara", "cámara|camara|camera|avin|reversa|dvr", "avin|camera|dvr|backcar|reverse"},
        {"files", "Archivos", "archivo|explorador|gestor|file|files", "filemanager|fileexplorer|documentsui|file"},
        {"settings", "Ajustes", "", ""},
    };
    static final String[] SLOT_ICONS = {"radio", "bluetooth", "photo_camera", "folder", "settings"};

    private SharedPreferences prefs;
    private final Handler h = new Handler();
    private final List<ResolveInfo> apps = new ArrayList<ResolveInfo>();
    private final HashMap<String, Bitmap> iconCache = new HashMap<String, Bitmap>();

    private FrameLayout root;
    /** Vistas del dock (fondo + botones): se ocultan mientras el teclado está abierto (2.23.1, Mohamed). */
    private final java.util.ArrayList<View> dockViews = new java.util.ArrayList<View>();
    private boolean kbOn;
    /** Aviso desde las ventanas (Dlg): el teclado se abrió o se cerró. */
    interface ImeCb { void onIme(boolean on); }
    static ImeCb imeCb;
    private FrameLayout board;
    private FrameLayout drawer;
    private float s = 1f;
    private int builtW, builtH;
    /** Ancho extra (en unidades de 1024x600) en pantallas más anchas. */
    private float ex;
    // ── diseño del inicio (Bloque 2) ──
    /** Ancho de la barra lateral de botones (modo «Lateral»). */
    static final float RAIL = 96;
    private boolean sideDock, compactDock, playerLeft, showCar, showMap, railLeft, dockLabels, showPlayer, carSpeed, oilHome, noDock;
    private int dockCount = 7;
    /** Solo en la versión de prueba: barra forzada (gancho «dock-elsadek»), sin tocar las preferencias. */
    private static String[] dockOverride;
    /** Tamaño de la letra (2.19, Tinoyevski #18): multiplica todos los textos. 1 = el de siempre. */
    static float FONT = 1f;
    /** x donde empieza el área de tarjetas (con la barra lateral a la izquierda), alto de las tarjetas y arriba del dock. */
    private float ox, cardH = 380, dockTop = 456, boardH = 600;
    /** دوك الميديا الثابت تحت + صف التطبيقات فوقه */
    private float dockStrip = 0, dockRowH = 78, dockSlotW = 138, dockX0 = 38;
    /**
     * Diseño vertical (2.21, issue #17): pantallas en retrato tipo Tesla. El lienzo mide 720 de ancho y el alto que
     * tenga la pantalla: arriba el mapa grande, debajo la tarjeta del vehículo y el reproductor, y abajo la barra.
     * En horizontal mapY = rowY = 64 y mapH = cardH, o sea, todo queda como siempre.
     */
    private boolean vertical;
    private float mapY = 64, mapH = 380, rowY = 64;
    /** Vertical con solo la tarjeta del vehículo: flota sobre una esquina del mapa y los botones del mapa le dejan sitio. */
    private float insL, insR;
    private View carCard;
    /** Columnas: x de la tarjeta del vehículo, del mapa y del reproductor, y anchos del mapa y del reproductor. */
    private float carX = 16, mapX = 328, mapW = 420, audX = 760, audW = 248;
    private TextView topSpeedTv, topOilTv;
    private Gauge carGauge, mapGauge;
    private View mapGaugeBox;   // velocímetro del mapa en una esquina de abajo: baja junto con el panel
    private ImageView wifiIc, btIc;
    /** Reproductor vertical (tarjeta alta, p. ej. con la barra lateral): carátula y botones más grandes. */
    private boolean tallPlayer;
    /** Escala de 1024x600 para Ajustes, el cajón y sus ventanas: con la barra lateral el inicio se agranda, pero
     *  esas pantallas deben conservar su tamaño (en un S23 con barra lateral Ajustes quedaba cortado arriba). */
    private float uiS = 1f;
    static final int[] SIM_W = {0, 1024, 1280, 1920, 2000, 1280, 768, 1080, 768};
    static final int[] SIM_H = {0, 600, 720, 720, 1200, 480, 1024, 1920, 880};   // 8: tipo Tesla con barra de clima (casi cuadrada)

    private TextView weatherTv, weatherCityTv;
    private ImageView weatherIc;
    private LinearLayout weatherBox;
    private double wLat = Double.NaN, wLon = Double.NaN;
    /** Última ubicación conocida para calcular el amanecer y el atardecer del tema automático (#33). */
    private double sunLat = Double.NaN, sunLon = Double.NaN;
    private long weatherAt;
    private Weather.Now weatherNow;
    private LinearLayout panelWx, panelWxHours;
    private ImageView panelWxIc;
    private TextView panelWxTemp, panelWxDesc, panelWxHiLo;
    private FrameLayout settingsView;
    /** 2.24 (Elsadek Car): شاشة التطبيقات — شبكة مربعات كبيرة + ويدجت طقس/سرعة + كارت مشغل. */
    private FrameLayout appsScreen;
    private TextView appsClock, appsDate, appsWx, appsSpd, appsTitle, appsArtist;
    private Gauge panelGauge;
    private TextView appsWxCity;
    private ImageView appsArt;
    private View appsBarFill;
    private final TextView[] panelObd = new TextView[5];
    private String[] panelObdDemo;   // pruebas: los cinco números como si la pieza estuviera conectada
    private int settingsCat = -1;
    private TextView timeTv, dateTv, greetTv, speedTv, gpsTv, aaBtnTv, aaSubTv, trackTv, artistTv, carTv, chipTv;
    private NowPlaying nowPlaying;
    private Boolean playingState;
    private TextView sourceTv, timePosTv, mapTagTv, cpSubTv;
    private View mapTagBox, navSearchBtn, navHud, navLaneBox, topNavPill, goBtnView;
    private Nav.ManeuverView navTurnIc, topNavIc;
    private Nav.LaneStripView navLaneView;
    private TextView navDistTv, navStepTv, navEtaTv, speedSignTv, camBadgeTv, topNavDistTv;
    private final List<Nav.Place> pendingStops = new ArrayList<Nav.Place>();
    private LiveMapView liveMap;
    private MediaWatcher mediaWatcher;
    private boolean askedPerms;
    static final int SDK = android.os.Build.VERSION.SDK_INT;
    private PlayerArt playerArt;
    // estado de la pista
    private String curTitle, curArtist, curSource;
    private Bitmap curArt;
    private long durMs = -1, posBaseMs = 0, posBaseAt = 0;
    private boolean posKnown;
    private String curOrigin;
    private BtBridge bt;
    private View gpsDot;
    private ImageView playIc;

    private LocationManager lm;
    private long lastFix, lastFixAny, gpsStartAt;
    private boolean installing;

    // ───────────────────────── ciclo de vida ─────────────────────────

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Guard.install(this);
        Guard.startWatchdog();
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN, WindowManager.LayoutParams.FLAG_FULLSCREEN);
        getWindow().setBackgroundDrawable(new ColorDrawable(BG));
        prefs = getSharedPreferences("launcher", MODE_PRIVATE);
        // Elsadek Car: la primera vez arranca con la barra de colores y el velocímetro grande (todo se cambia en Ajustes)
        if (getResources().getBoolean(R.bool.extras_on) && !prefs.getBoolean("elsadek_init", false)) {
            SharedPreferences.Editor e = prefs.edit().putBoolean("elsadek_init", true);
            if (!prefs.contains("dock_style")) e.putString("dock_style", "color");
            if (!prefs.contains("speedo")) e.putInt("speedo", 2);
            // muchas pantallas de carro vienen en inglés de EE. UU. y «automático» las pondría en millas
            if (!prefs.contains("speed_unit")) e.putString("speed_unit", "kmh");
            e.apply();
        }
        if (getResources().getBoolean(R.bool.extras_on) && !prefs.getBoolean("elsadek_init2", false)) {
            SharedPreferences.Editor e = prefs.edit().putBoolean("elsadek_init2", true);
            if (prefs.getString("user_name", "").trim().length() == 0) e.putString("user_name", "محمد");
            e.apply();
        }
        if (getResources().getBoolean(R.bool.extras_on) && !prefs.getBoolean("elsadek_init3", false)) {
            // 2.24: أنغامي/يوتيوب بيفتحوا عادي والتقسيم بزرار، أزرار عريضة ملونة، خلفية نجوم، وشعار العربية
            SharedPreferences.Editor e = prefs.edit().putBoolean("elsadek_init3", true);
            e.putBoolean("split_on", false);
            if (!prefs.contains("conn_buttons")) e.putString("conn_buttons", "none");
            boolean custom = false;
            for (int k = 0; k < 10; k++) if (prefs.contains("dock_" + k)) custom = true;
            if (!custom) {
                String[] d = {"phone", "music", "radio", "netradio"};
                for (int k = 0; k < d.length; k++) e.putString("dock_" + k, "fn:" + d[k]);
                e.putInt("dock_count", d.length);
                e.putString("dock_style", "bar");
            }
            if (!prefs.contains("wallpaper")) e.putString("wallpaper", "stars");
            String cn = prefs.getString("car_name", "").trim();
            if (cn.length() == 0 || "Mi vehículo".equals(cn) || "مركبتي".equals(cn)) e.putString("car_name", "نيسان صني");
            if (!prefs.contains("car_brand")) e.putString("car_brand", "NISSAN");
            e.apply();
        }
        if (getResources().getBoolean(R.bool.extras_on) && !prefs.getBoolean("elsadek_init4", false)) {
            // 2.25: de día (del amanecer al atardecer, calculado con el GPS) tema claro que se lee al sol; de noche, el neón
            SharedPreferences.Editor e = prefs.edit().putBoolean("elsadek_init4", true);
            if ("dark".equals(prefs.getString("theme", "dark"))) e.putString("theme", "auto").putBoolean("auto_sun", true);
            e.apply();
        }
        if (getResources().getBoolean(R.bool.extras_on) && !prefs.getBoolean("elsadek_init7", false)) {
            // عداد العربية اللي جانب كلمة NISSAN: يبدأ من قراية العداد الحقيقية اللي قالها (١١ ديسمبر ٢٠٢٦)
            prefs.edit().putBoolean("elsadek_init7", true)
                .putFloat("odo_base_km", 480561f).putFloat("odo_gps_m", 0f).apply();
        }
        if (getResources().getBoolean(R.bool.extras_on) && !prefs.getBoolean("elsadek_init6", false)) {
            // 2.23.0.82: la barra de azulejos es la que Mohamed tiene que ver; se activa una vez sin tocar sus apps del dock
            prefs.edit().putBoolean("elsadek_init6", true).putString("dock_style", "bar").apply();
        }
        if (getResources().getBoolean(R.bool.extras_on) && !prefs.getBoolean("elsadek_init8", false)) {
            // 2.23.0.121 (Mohamed): la barra de abajo vuelve a ser la de siempre, cuatro botones:
            // teléfono, Anghami (el de música), radio y radio por internet. Sin navegación, división, ajustes ni Apps.
            SharedPreferences.Editor e = prefs.edit().putBoolean("elsadek_init8", true);
            for (int k = 0; k < 10; k++) e.remove("dock_" + k).remove("dock_" + k + "_name");
            String[] d8 = {"phone", "music", "radio", "netradio"};
            for (int k = 0; k < d8.length; k++) e.putString("dock_" + k, "fn:" + d8[k]);
            e.putInt("dock_count", d8.length);
            e.putString("dock_style", "bar");
            e.apply();
        }
        if (getResources().getBoolean(R.bool.extras_on) && !prefs.getBoolean("elsadek_init10", false)) {
            // 2.23.0.124 (Mohamed, 24 dic): el orden de la barra, cada app con su propia identidad:
            // إذاعة القرآن (en línea) · يوتيوب · Apps · راديو نت · راديو FM · أنغامي · Spotify
            SharedPreferences.Editor e = prefs.edit().putBoolean("elsadek_init10", true);
            for (int k = 0; k < 12; k++) e.remove("dock_" + k).remove("dock_" + k + "_name");
            // 2.23.0.124 (Mohamed, 24 dic, segunda respuesta): nueve accesos. Cámara, navegador y archivos salen de
            // la barra (siguen disponibles al mantener pulsado un botón o en Ajustes).
            String[] d9 = {"fn:quran", "app:com.google.android.youtube", "fn:apps", "fn:netradio", "fn:radio",
                "app:com.anghami", "app:com.spotify.music", "fn:bt", "fn:settings"};
            for (int k = 0; k < d9.length; k++) e.putString("dock_" + k, d9[k]);
            e.putInt("dock_count", d9.length);
            e.putString("dock_style", "bar");
            e.apply();
        }
        if (getResources().getBoolean(R.bool.extras_on) && !prefs.getBoolean("elsadek_init5", false)) {
            // 2.23.0.81: Mohamed eligió «fuerte»; lo aplicamos una vez también a quien tenía guardado el valor viejo (suave)
            prefs.edit().putBoolean("elsadek_init5", true).putInt("dock_color", 2).apply();
        }
        I18n.init(this, prefs);
        Updates.init(this);
        // شريط التحكم العائم (صوت ووقف فوق أي تطبيق): يشتغل مع الإقلاع لو محمد فعّله وواخد الصلاحية
        try { QuickBar.refresh(this); } catch (Throwable ignored) { }
        try { Extras.apiKey = getString(R.string.sync_key); } catch (Throwable ignored) { }
        NetRadio.onHome = new Runnable() { public void run() { try { renderTrack(); } catch (Throwable ignored) { } } };
        if (extrasOn()) {
            Voice.init(this);
            // la pantalla arrancó (carro encendido): saludo, si no hubo uno en los últimos 15 min
            if (!greetedProcess) { greetedProcess = true; carStarted("arranque"); }
            h.removeCallbacks(sleepWatch);
            h.postDelayed(sleepWatch, 20000);
            h.postDelayed(liveTick, 1000);
        }
        LiveMapView.headingUp = prefs.getBoolean("map_heading", false);
        lm = (LocationManager) getSystemService(LOCATION_SERVICE);
        if (getPackageName().endsWith(".debug") && getIntent() != null && "saltar".equals(getIntent().getStringExtra("prueba")))
            prefs.edit().putBoolean("setup_done", true).apply();
        migrateOrSetup();
        keyAction(getIntent());
        testHook(getIntent());
        applyTheme();
        applyAccent();

        root = new FrameLayout(this) {
            @Override
            protected void onSizeChanged(int w, int hh, int ow, int oh) {
                super.onSizeChanged(w, hh, ow, oh);
                if (w > 0 && hh > 0 && (w != builtW || hh != builtH)) {
                    builtW = w;
                    builtH = hh;
                    sizeStorm(w, hh);
                    final int fw = w, fh = hh;
                    post(new Runnable() { public void run() { build(fw, fh); } });
                }
            }
        };
        root.setBackgroundColor(BG);
        setContentView(root);
        imeCb = new ImeCb() { public void onIme(final boolean on) {
            runOnUiThread(new Runnable() { public void run() { imeChanged(on); } });
        } };
        try {
            Location ll = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER);
            if (ll == null) ll = lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER);
            if (ll != null) { wLat = ll.getLatitude(); wLon = ll.getLongitude(); }
        } catch (Throwable ignored) { }
        if (prefs.contains("sun_lat")) { sunLat = prefs.getFloat("sun_lat", 0); sunLon = prefs.getFloat("sun_lon", 0); }
        if (!Double.isNaN(wLat)) sunSpot(wLat, wLon);
        loadApps();
        startOdo();
        if ("internal".equals(prefs.getString("nav_app", null)) && Nav.restore(this)) LiveMapView.headingUp = true;
        // mapa sin conexión: aviso al terminar la descarga y, si quedó a medias (se apagó el carro), continuarla
        MapDownload.onFinish = new Runnable() { public void run() { onMapDownloadFinished(); } };
        if (MapDownload.paused(this) && !prefs.getBoolean("map_dl_user_paused", false)) {
            h.postDelayed(new Runnable() { public void run() { if (!isFinishing()) MapDownload.resume(Main.this); } }, 20000);
        }

        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_PACKAGE_ADDED);
        f.addAction(Intent.ACTION_PACKAGE_REMOVED);
        f.addAction(Intent.ACTION_PACKAGE_CHANGED);
        f.addDataScheme("package");
        registerReceiver(pkgReceiver, f);
        IntentFilter t = new IntentFilter(Intent.ACTION_TIME_TICK);
        t.addAction(Intent.ACTION_TIME_CHANGED);
        t.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        registerReceiver(timeReceiver, t);
        try {
            registerReceiver(usbReceiver, new IntentFilter("android.hardware.usb.action.USB_DEVICE_ATTACHED"));
        } catch (Throwable ignored) { }
        try {
            registerReceiver(usbOffReceiver, new IntentFilter("android.hardware.usb.action.USB_DEVICE_DETACHED"));
        } catch (Throwable ignored) { }
        nowPlaying = new NowPlaying(this, new NowPlaying.Listener() {
            public void onTrack(NowPlaying.Track t) { showTrack(t); }
        });
        try { nowPlaying.start(); } catch (Throwable ignored) { }
        NotifArt.listener = new NotifArt.Listener() {
            public void onAaNotification(final Bitmap art, final java.util.List<String> texts) {
                h.post(new Runnable() { public void run() { applyAaNotif(art, texts); } });
            }
        };
        if (SDK >= 21) {
            try {
                mediaWatcher = new MediaWatcher(this, new NowPlaying.Listener() {
                    public void onTrack(final NowPlaying.Track t) {
                        h.post(new Runnable() { public void run() { showTrack(t); } });
                    }
                });
                mediaWatcher.start();
            } catch (Throwable e) { mediaWatcher = null; }
        }
        bt = new BtBridge(this, new BtBridge.Listener() {
            public void onBtState(NowPlaying.Track t) { showTrack(t); }
        });
        clwBt = BtBridge.available(this);
        prefs.registerOnSharedPreferenceChangeListener(backupWatch);
        try {
            IntentFilter sf = new IntentFilter(Intent.ACTION_SCREEN_OFF);
            sf.addAction(Intent.ACTION_SCREEN_ON);
            registerReceiver(screenReceiver, sf);
        } catch (Throwable ignored) { }
        maybeBootApp();
        bt.onPhoneStarted = new Runnable() { public void run() { onPhoneStartedBt(); } };
        bt.onLost = new Runnable() { public void run() { btRouted = false; } };
        h.postDelayed(btTicker, 3000);
        try {
            IntentFilter bf = new IntentFilter("android.bluetooth.device.action.ACL_CONNECTED");
            bf.addAction("android.bluetooth.a2dp-sink.profile.action.CONNECTION_STATE_CHANGED");
            registerReceiver(btConnReceiver, bf);
        } catch (Throwable ignored) { }
    }

    // ───────────────────────── audio Bluetooth ─────────────────────────

    private boolean clwBt;
    /** true cuando «Audio Bluetooth» fue la última app de fuente al frente (el sistema le dio el sonido). */
    private boolean btRouted;
    private long lastBtConnect, lastBtOpen;
    /** Apps de fuente de fábrica: si pasan al frente, el sonido deja de ser Bluetooth. */
    static final String[] OTHER_SOURCES = {"com.clw.fmam", "com.clw.aux", "com.clw.dvd", "com.clw.video",
        "com.autochips.dvdplayer", "com.autochips.ipodplayer", "com.android.music", "com.clw.music", "com.clw.media"};

    /** Pantallas Clinkway: StradaOS pasa el sonido a Bluetooth cuando el celular empieza a sonar. */
    private boolean btAutoOn() {
        return clwBt && prefs.getBoolean("bt_auto3", false);
    }

    private final long startedAt = SystemClock.elapsedRealtime();

    /** Paquete de la app que está al frente (Android 4.x; en versiones nuevas puede venir vacío). */
    private String topPackage() {
        try {
            android.app.ActivityManager am = (android.app.ActivityManager) getSystemService(ACTIVITY_SERVICE);
            List<android.app.ActivityManager.RunningTaskInfo> t = am.getRunningTasks(1);
            if (t != null && !t.isEmpty() && t.get(0).topActivity != null) return t.get(0).topActivity.getPackageName();
        } catch (Throwable ignored) { }
        return null;
    }

    /** Sigue qué app de fuente estuvo al frente por última vez. */
    private void trackSource() {
        String top = topPackage();
        if (top == null) return;
        if (top.equals(BtBridge.PKG)) btRouted = true;
        else for (String p : OTHER_SOURCES) if (p.equals(top)) { if (btRouted) BtBridge.log("otra fuente al frente: " + top); btRouted = false; }
    }

    /** El celular empezó a sonar por Bluetooth. */
    private void onPhoneStartedBt() {
        if (!btAutoOn()) return;
        if (SystemClock.elapsedRealtime() - startedAt < 60000) { BtBridge.log("no se cambió: StradaOS acaba de arrancar"); return; }
        String top = topPackage();
        if (top != null && (top.contains("btphone") || top.contains("dialer") || top.contains("incallui"))) { BtBridge.log("no se cambió: llamada en curso"); return; }
        if ("Android Auto".equals(curSource) && aaRunning()) { BtBridge.log("no se cambió: Android Auto tiene el sonido"); return; }
        trackSource();
        if (btRouted) { BtBridge.log("el sonido ya es Bluetooth"); return; }
        openBtAudioApp(false);
    }

    /** Otras pantallas: al conectar el celular, abre un momento la app de música Bluetooth y vuelve. */
    private final BroadcastReceiver btConnReceiver = new BroadcastReceiver() {
        public void onReceive(Context c, Intent i) {
            String a = i.getAction();
            if (a != null && a.contains("CONNECTION_STATE_CHANGED")) {
                int st = -1;
                try { st = i.getIntExtra("android.bluetooth.profile.extra.STATE", -1); } catch (Throwable ignored) { }
                if (st != 2) return; // 2 = conectado
            }
            BtBridge.log("celular conectado por Bluetooth");
            if (clwBt) { if (bt != null && btAutoOn()) bt.connect(); return; }
            if (!prefs.getBoolean("bt_open_connect", false)) return;
            long now = SystemClock.elapsedRealtime();
            if (now - lastBtConnect < 20000) return;
            lastBtConnect = now;
            h.postDelayed(new Runnable() { public void run() { openBtAudioApp(false); } }, 4000);
        }
    };

    /** App de música Bluetooth de esta pantalla (la elegida o la que se detecta por el nombre). */
    private ComponentName btMusicApp() {
        String c = prefs.getString("btaudio", null);
        if (c != null) return ComponentName.unflattenFromString(c);
        ResolveInfo r = find("audio bluetooth|música bluetooth|musica bluetooth|bt music|bluetooth music|música bt|musica bt|a2dp",
                "btmusic|bt.music|bt_music|btaudio|a2dp|bluetoothmusic|music.bt");
        return r == null ? null : new ComponentName(r.activityInfo.packageName, r.activityInfo.name);
    }

    /** Abre la app de música Bluetooth un instante (para que tome el sonido) y regresa a donde estaba el usuario. */
    private void openBtAudioApp(boolean manual) {
        final String top = topPackage();
        if (!manual) {
            long now = SystemClock.elapsedRealtime();
            if (now - lastBtOpen < 15000) return;
            if (top != null && (top.contains("backcar") || top.contains("avin") || top.contains("camera") || top.contains("dvr"))) {
                BtBridge.log("no se abrió la app BT: cámara de reversa al frente"); return;
            }
            if (top == null && !hasWindowFocus()) { BtBridge.log("no se abrió la app BT: no sé qué app está al frente"); return; }
            if (settingsView != null && hasWindowFocus()) { BtBridge.log("no se abrió la app BT: ajustes abiertos"); return; }
            lastBtOpen = now;
        }
        // tarea a la que se vuelve después (otra app, por ejemplo Waze), o StradaOS
        int backTask = -1;
        try {
            android.app.ActivityManager am = (android.app.ActivityManager) getSystemService(ACTIVITY_SERVICE);
            List<android.app.ActivityManager.RunningTaskInfo> t = am.getRunningTasks(1);
            if (top != null && !top.equals(getPackageName()) && !top.equals(BtBridge.PKG) && t != null && !t.isEmpty()) backTask = t.get(0).id;
        } catch (Throwable ignored) { }
        final int back = backTask;
        ComponentName cn = btMusicApp();
        if (cn == null) {
            if (manual) { toast("Elige primero la app de música Bluetooth"); pickFor("btaudio", "Música Bluetooth"); }
            return;
        }
        try {
            Intent i = new Intent(Intent.ACTION_MAIN);
            i.addCategory(Intent.CATEGORY_LAUNCHER);
            i.setComponent(cn);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
            startActivity(i);
            btRouted = true;
            BtBridge.activations++;
            BtBridge.log("abierta " + cn.getPackageName() + " para tomar el sonido" + (back >= 0 ? " (luego vuelve a " + top + ")" : ""));
        } catch (Throwable e) {
            if (manual) toast("No se pudo abrir la app");
            return;
        }
        h.postDelayed(new Runnable() { public void run() {
            // si el usuario ya cambió de app, no lo movemos
            String now = topPackage();
            if (now != null && !now.equals(BtBridge.PKG) && !now.equals(btMusicApp() != null ? btMusicApp().getPackageName() : "")) {
                BtBridge.log("no se volvió: el usuario abrió " + now); return;
            }
            try {
                if (back >= 0) {
                    ((android.app.ActivityManager) getSystemService(ACTIVITY_SERVICE)).moveTaskToFront(back, 0);
                    return;
                }
            } catch (Throwable ignored) { }
            try {
                startActivity(new Intent(Main.this, Main.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT));
            } catch (Throwable ignored) { }
        }}, prefs.getInt("bt_return_ms", clwBt ? 2000 : 2500));
    }

    @Override
    protected void onDestroy() {
        try { unregisterReceiver(screenReceiver); } catch (Throwable ignored) { }
        try { prefs.unregisterOnSharedPreferenceChangeListener(backupWatch); } catch (Throwable ignored) { }
        try { unregisterReceiver(pkgReceiver); } catch (Exception ignored) { }
        try { unregisterReceiver(timeReceiver); } catch (Exception ignored) { }
        try { nowPlaying.stop(); } catch (Throwable ignored) { }
        try { unregisterReceiver(usbReceiver); } catch (Throwable ignored) { }
        try { unregisterReceiver(usbOffReceiver); } catch (Throwable ignored) { }
        try { bt.disconnect(); } catch (Throwable ignored) { }
        try { unregisterReceiver(btConnReceiver); } catch (Throwable ignored) { }
        h.removeCallbacks(btTicker);
        h.removeCallbacks(aaWait);
        try { if (mediaWatcher != null) mediaWatcher.stop(); } catch (Throwable ignored) { }
        try { lm.removeUpdates(odoListener); } catch (Throwable ignored) { }
        odoRunning = false;
        if (odoPending > 0) prefs.edit().putFloat("odo_gps_m", prefs.getFloat("odo_gps_m", 0) + odoPending).apply();
        Nav.shutdownTts();
        Guard.stopWatchdog();
        imeCb = null;
        super.onDestroy();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (homeFixing && SDK < 29) h.postDelayed(new Runnable() { public void run() { homeResult(); } }, 700);
        immersive();
        // شريط التحكم العائم: يتعلى فوق شريط التطبيقات وهو في شاشة العربية، ويشتغل أول ما الصلاحية تتاخد
        try {
            QuickBar.refresh(this);
            QuickBar.setHomeFront(true, (int) (dockTop * s));
        } catch (Throwable ignored) { }
        if (extrasOn() && !QuickBar.allowed(this) && !prefs.getBoolean("qbar_asked", false) && !getPackageName().endsWith(".debug")) {
            prefs.edit().putBoolean("qbar_asked", true).apply();
            h.postDelayed(new Runnable() { public void run() { try { if (!isFinishing()) showQuickBarPermission(); } catch (Throwable ignored) { } } }, 3000);
        }
        if (SDK >= 23 && !askedPerms) {
            askedPerms = true;
            try { Modern.ensurePermissions(this, 77); } catch (Throwable ignored) { }
        }
        if (mediaWatcher != null) mediaWatcher.start();
        guardUsb();
        maybeWeather();
        h.postDelayed(new Runnable() { public void run() { autoChecks(); } }, 4000);
        updateClock();
        refreshStates();
        // 2.24: la pantalla que abre (Ajustes → Pantalla de inicio → الشاشة الأولى)
        h.postDelayed(new Runnable() { public void run() {
            if ("map".equals(prefs.getString("home_start", "panel"))) closeAppsScreen();
            else if (appsScreen == null && root.getChildCount() > 0) showAppsScreen();
        } }, 700);
        startGps();
        h.postDelayed(ticker, 1000);
        h.removeCallbacks(progressTick);
        h.post(progressTick);
        applyAaNotif(NotifArt.lastArt, NotifArt.lastTexts);
        hideIdle();
        idleReset();
    }

    // ───────────────────────── pantalla en reposo (2.22, #27 / #28) ─────────────────────────
    // Tras X minutos sin tocar StradaOS, la pantalla se pone negra con la hora, la fecha y la velocidad.
    // Viene apagada (idle_on). Un toque la quita (ese toque no llega a lo de abajo).

    static final int[] IDLE_MIN = {1, 2, 5, 10, 15, 30};
    static final int[] IDLE_COLORS = {0xFFFFFFFF, 0, 0xFF9AA0A8, 0xFFFFB13B};   // 0 = color de acento
    private FrameLayout idleView;
    private TextView idleClock, idleDate, idleSpeedTv;
    private Gauge idleGauge;
    private boolean idleSwallow;

    private final Runnable idleRun = new Runnable() { public void run() { showIdle(); } };

    private void idleReset() {
        h.removeCallbacks(idleRun);
        if (prefs != null && prefs.getBoolean("idle_on", false))
            h.postDelayed(idleRun, prefs.getInt("idle_min", 2) * 60000L);
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        if (idleView != null || idleSwallow) {
            // el toque que despierta la pantalla no hace nada más
            if (e.getAction() == MotionEvent.ACTION_DOWN) { hideIdle(); idleSwallow = true; }
            if (e.getAction() == MotionEvent.ACTION_UP || e.getAction() == MotionEvent.ACTION_CANCEL) { idleSwallow = false; idleReset(); }
            return true;
        }
        if (e.getAction() == MotionEvent.ACTION_DOWN) idleReset();
        return super.dispatchTouchEvent(e);
    }

    private int idleColor() {
        int c = IDLE_COLORS[Math.max(0, Math.min(IDLE_COLORS.length - 1, prefs.getInt("idle_color", 0)))];
        return c == 0 ? RED : c;
    }

    private void showIdle() {
        if (root == null || idleView != null) return;
        float keep = s;
        s = uiS > 0 ? uiS : s;
        try { showIdle0(); } catch (Throwable ignored) { } finally { s = keep; }
    }

    private void showIdle0() {
        int col = idleColor();
        float f = new float[]{1f, 1.25f, 1.5f}[Math.max(0, Math.min(2, prefs.getInt("idle_size", 0)))];
        int sp = prefs.getInt("idle_speed", prefs.getInt("speedo", 0));   // 0 digital, 1 analógico, 2 mixto, 3 sin velocidad
        boolean speedOn = sp != 3 && prefs.getBoolean("car_speed", true);
        if (!vertical && speedOn) f = Math.min(f, 1.25f);   // en horizontal, hora + velocímetro lado a lado deben caber en 1024
        FrameLayout ov = new FrameLayout(this);
        ov.setBackgroundColor(Color.BLACK);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(vertical ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER);
        LinearLayout tc = new LinearLayout(this);
        tc.setOrientation(LinearLayout.VERTICAL);
        tc.setGravity(Gravity.CENTER);
        idleClock = tv("", 150 * f, col, false);
        idleClock.setGravity(Gravity.CENTER);
        idleDate = tv("", 30 * f, col, false);
        idleDate.setGravity(Gravity.CENTER);
        idleDate.setAlpha(0.7f);
        idleDate.setPadding(0, (int) (10 * s), 0, 0);
        tc.addView(idleClock, new LinearLayout.LayoutParams(-2, -2));
        tc.addView(idleDate, new LinearLayout.LayoutParams(-2, -2));
        box.addView(tc, new LinearLayout.LayoutParams(-2, -2));
        if (speedOn) {
            View speed;
            float gap = 56 * s;
            if (sp == 0) {
                LinearLayout sv = new LinearLayout(this);
                sv.setOrientation(LinearLayout.HORIZONTAL);
                sv.setGravity(Gravity.BOTTOM);
                idleSpeedTv = tv("--", 110 * f, col, true);
                TextView u = tv(useMph() ? "mph" : "km/h", 30 * f, col, false);
                u.setAlpha(0.7f);
                u.setPadding((int) (10 * s), 0, 0, (int) (14 * s * f));
                sv.addView(idleSpeedTv);
                sv.addView(u);
                speed = sv;
            } else {
                idleGauge = new Gauge(this, s * f);
                idleGauge.setColors(RED, col, (col & 0x00FFFFFF) | 0xB0000000);
                idleGauge.setUnit(useMph());
                idleGauge.setNumber(sp == 2);
                speed = idleGauge;
            }
            int gs = (int) (260 * s * f);
            LinearLayout.LayoutParams lp = sp == 0 ? new LinearLayout.LayoutParams(-2, -2) : new LinearLayout.LayoutParams(gs, gs);
            if (vertical) lp.topMargin = (int) gap; else lp.leftMargin = (int) (gap * 1.5f);
            box.addView(speed, lp);
        }
        ov.addView(box, new FrameLayout.LayoutParams(-1, -1));
        idleView = ov;
        root.addView(ov, new FrameLayout.LayoutParams(-1, -1));
        updateIdleClock();
        setGps(lastOk, lastKmh);
    }

    private void hideIdle() {
        if (idleView == null) return;
        try { root.removeView(idleView); } catch (Throwable ignored) { }
        idleView = null; idleClock = idleDate = idleSpeedTv = null; idleGauge = null;
    }

    private void updateIdleClock() {
        if (idleClock == null) return;
        Date now = new Date();
        String fmt = prefs.getString("clock", "auto");
        boolean h24 = "24".equals(fmt) || ("auto".equals(fmt) && android.text.format.DateFormat.is24HourFormat(this));
        idleClock.setText(I18n.sdf(h24 ? "HH:mm" : "h:mm").format(now));
        String d = I18n.sdf(I18n.datePattern()).format(now);
        idleDate.setText(d.substring(0, 1).toUpperCase(I18n.loc) + d.substring(1));
    }

    /** Android 6+: respuesta a la solicitud de permisos. */
    public void onRequestPermissionsResult(int req, String[] perms, int[] res) {
        if (req == REQ_VIDEO_FILES) { h.post(new Runnable() { public void run() { pickVideoFile(); } }); return; }
        if (req == REQ_STORAGE_W) {   // con o sin permiso se sigue (sin él, el mapa se guarda en la carpeta de la app)
            h.post(new Runnable() { public void run() { chooseMapToDownload(""); } });
            return;
        }
        if (req == REQ_STORAGE) {
            if (res.length > 0 && res[0] == android.content.pm.PackageManager.PERMISSION_GRANTED) pickMapFile();
            else toast("Sin permiso de almacenamiento no se pueden buscar mapas");
            return;
        }
        if (req == REQ_BACKUP_W) { h.post(new Runnable() { public void run() { backupSave0(); } }); return; }   // con o sin permiso se sigue
        if (req == REQ_BACKUP_R) { h.post(new Runnable() { public void run() { backupRestore0(); } }); return; }
        if (req != 77 && req != 78) return;
        try { lm.removeUpdates(odoListener); } catch (Throwable ignored) { }
        odoRunning = false;
        startOdo();
        stopGps();
        startGps();
        seedLastLocation();
        updateMapTag();
    }

    @Override
    protected void onPause() {
        super.onPause();
        try { QuickBar.setHomeFront(false, 0); } catch (Throwable ignored) { }
        if (extrasOn()) Extras.tripSave(prefs);   // لو أندرويد قفل البرنامج وهو ورا، الرحلة ما تخسرش آخر حتة
        h.removeCallbacks(idleRun);
        stopGps();
        h.removeCallbacks(ticker);
        h.removeCallbacks(progressTick);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) immersive();
    }

    /** Tema «Sistema»: la pantalla pasó a modo oscuro o claro (p. ej. al encender las luces): se cambia al instante. */
    @Override
    public void onConfigurationChanged(android.content.res.Configuration c) {
        super.onConfigurationChanged(c);
        try {
            if (prefs == null || !"system".equals(prefs.getString("theme", "dark")) || root == null) return;
            boolean was = LIGHT;
            applyTheme();
            if (was != LIGHT) { applyAccent(); rebuild(); }
        } catch (Throwable e) { Guard.log("Cambio de tema del sistema: " + e); }
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        closeDrawer();
        keyAction(i);
        testHook(i);
    }

    /**
     * Solo en la versión de prueba (paquete .debug): permite que las pruebas automáticas abran cada pantalla
     * sin tocar coordenadas. adb shell am start -n com.stradaos.launcher.debug/com.stradaos.launcher.Main --es prueba VALOR
     * VALOR: saltar (omite el asistente), inicio, ajustes:N, boton:N (menú del botón N), elegir:N (lista de apps del botón N),
     * cajon (todas las apps), musica (lista de música preferida), asistente, demo-barra (cambia los botones 3 y 4), idioma:es|en|pt|auto,
     * ultimo-aceite / ultimo-alto / unidad-aceite (recordatorio de aceite), ocultas / ocultar-demo / ocultar-limpiar (apps ocultas),
     * salir-fabrica (abre el launcher de fábrica), desactivar (apaga StradaOS; solo lo usa salida.yml),
     * diseno:izq|der|sinauto|conauto|normal|compacta|lateral|plegar|base (diseño del inicio), sim:5 (1280x480).
     */
    private void testHook(Intent i) {
        if (i == null || !getPackageName().endsWith(".debug")) return;
        final String v = i.getStringExtra("prueba");
        if (v == null) return;
        if ("saltar".equals(v)) {
            prefs.edit().putBoolean("setup_done", true).putBoolean("home_never", true).apply();
            try { if (wizardDlg != null) wizardDlg.dismiss(); } catch (Throwable ignored) { }
        }
        h.postDelayed(new Runnable() { public void run() {
            try {
                if (settingsView != null) closeSettings();
                closeDrawer();
                if ("viaje-demo".equals(v)) {   // Elsadek Car: viaje de ejemplo para las capturas
                    prefs.edit().putFloat("trip_m", 8800f).putLong("trip_s", 600).putLong("trip_t", System.currentTimeMillis())
                        .putFloat("last_trip_m", 32400f).putLong("last_trip_s", 2700).apply();
                    updateExtras();
                }
                else if ("apps".equals(v)) showAppsScreen();          // 2.24: شاشة التطبيقات (capturas)
                else if ("apps-cerrar".equals(v)) closeAppsScreen();
                else if ("oracion".equals(v)) showPrayerTrip();
                else if ("barra".equals(v)) {   // pruebas: شريط التحكم العائم فوق التطبيقات
                    prefs.edit().putBoolean("qbar_on", true).apply();
                    QuickBar.start(Main.this);
                }
                else if ("barra-permiso".equals(v)) showQuickBarPermission();
                else if ("barra-ajustes".equals(v)) openOverlaySettings();
                else if ("barra-sol-ajustes".equals(v)) openWriteSettings();
                else if ("barra-mas".equals(v)) { prefs.edit().putBoolean("qbar_more", true).apply(); QuickBar.stop(Main.this); QuickBar.start(Main.this); }
                else if ("barra-menos".equals(v)) { prefs.edit().putBoolean("qbar_more", false).apply(); QuickBar.stop(Main.this); QuickBar.start(Main.this); }
                else if ("barra-negro".equals(v)) QuickBar.blackNow();
                else if ("barra-off".equals(v)) { prefs.edit().putBoolean("qbar_on", false).apply(); QuickBar.stop(Main.this); }
                else if ("saludo".equals(v)) greet(true);
                else if ("radio".equals(v)) showRadio();
                else if ("odo-demo".equals(v)) {   // odómetro y aceite de ejemplo (como los de Mohamed)
                    prefs.edit().putFloat("odo_base_km", 479596f).putFloat("odo_gps_m", 0).putBoolean("oil_on", true)
                        .putFloat("oil_last_km", 477596f).putFloat("oil_interval_km", 5000f).remove("oil_warn_km").apply();
                    rebuild();
                }
                else if (v.startsWith("aceite-demo")) {   // pruebas: la caja del aceite en sus tres estados
                    float base = 480561f;
                    float since = v.endsWith("-cerca") ? 4600f : v.endsWith("-toca") ? 5200f : 2000f;
                    prefs.edit().putBoolean("oil_on", true).putFloat("odo_base_km", base).putFloat("odo_gps_m", 0)
                        .putFloat("oil_interval_km", 5000f).putFloat("oil_last_km", base - since).remove("oil_warn_km").apply();
                    rebuild();
                }
                else if ("odo".equals(v)) { prefs.edit().putString("car_slot", "odo").putInt("odo_view", 1).apply(); rebuild(); }
                else if (v.startsWith("park-demo")) {   // pruebas: tres lugares de aparcamiento guardados cerca
                    try {
                        double la = lastFixLoc != null ? lastFixLoc.getLatitude() : 30.5877;
                        double lo = lastFixLoc != null ? lastFixLoc.getLongitude() : 31.5020;
                        long now = System.currentTimeMillis();
                        org.json.JSONArray arr = new org.json.JSONArray();
                        arr.put(new org.json.JSONObject().put("n", "بيت ماما").put("a", la + 0.0042).put("o", lo - 0.0031).put("t", now - 40L * 60000L));
                        arr.put(new org.json.JSONObject().put("n", "الشغل").put("a", la - 0.0120).put("o", lo + 0.0085).put("t", now - 26L * 3600000L));
                        arr.put(new org.json.JSONObject().put("n", "الجامعة").put("a", la + 0.0210).put("o", lo + 0.0170).put("t", now - 3L * 24 * 3600000L));
                        prefs.edit().putString("park_saved", arr.toString()).apply();
                        parkOpenPanel();
                    } catch (Throwable ignored) { }
                }

                else if ("ruta-fake".equals(v)) {   // pruebas: camino recto sobre Charleston Rd para ver el estilo
                    Nav.Route rr = new Nav.Route();
                    int N = 40;
                    rr.pts = new double[N * 2];
                    rr.cumDistM = new double[N];
                    rr.segMaxSpeedKmh = new short[N - 1];
                    for (int i = 0; i < N; i++) {
                        rr.pts[i * 2] = 37.4225;
                        rr.pts[i * 2 + 1] = -122.0880 + i * (0.0100 / (N - 1));
                        rr.cumDistM[i] = i * (880.0 / (N - 1));
                        if (i < N - 1) rr.segMaxSpeedKmh[i] = 60;
                    }
                    rr.stepPtIdx = new int[]{0, 18, N - 1};
                    Nav.Step s1 = new Nav.Step();
                    s1.lat = rr.pts[18 * 2]; s1.lon = rr.pts[18 * 2 + 1];
                    s1.distM = 400; s1.durS = 40; s1.icon = 6;
                    s1.street = "Charleston Rd"; s1.instruction = "انحرف يسارًا";
                    Nav.Step s2 = new Nav.Step();
                    s2.lat = rr.pts[(N - 1) * 2]; s2.lon = rr.pts[(N - 1) * 2 + 1];
                    s2.distM = 480; s2.durS = 50; s2.icon = 9;
                    s2.street = "Demo"; s2.instruction = "وصلت";
                    rr.steps.add(s1); rr.steps.add(s2);
                    rr.totalDistM = 880; rr.totalDurS = 90;
                    rr.destName = "Demo"; rr.destLat = rr.pts[(N - 1) * 2]; rr.destLon = rr.pts[(N - 1) * 2 + 1];
                    rr.source = "demo";
                    prefs.edit().putString("nav_app", "internal").apply();   // si no, build() corta la ruta
                    Nav.active = rr; Nav.curPtIdx = 6; Nav.curStepIdx = 0;
                    Nav.remDistM = 600; Nav.remDurS = 70; Nav.distToStepM = 120;
                    rebuild();
                }
                else if ("ruta-demo".equals(v)) {   // pruebas: ruta real desde el coche hasta un punto cercano
                    Nav.Place dm = new Nav.Place();
                    dm.name = "Demo"; dm.lat = 37.4235; dm.lon = -122.0975;
                    startInternalNav(dm);
                }
                else if ("sin-foco".equals(v)) { prefs.edit().putBoolean("route_focus", false).apply(); rebuild(); }
                else if ("con-foco".equals(v)) { prefs.edit().putBoolean("route_focus", true).apply(); rebuild(); }
                else if ("dividir-demo".equals(v)) {   // emulador: Ajustes como «navegador» y Chrome como app de video
                    Intent ns = getPackageManager().getLaunchIntentForPackage("com.android.settings");
                    if (ns != null && ns.getComponent() != null) prefs.edit().putString("nav_app", ns.getComponent().flattenToString()).putString("split_apps", "com.android.chrome\n").apply();
                    android.util.Log.i("ElsadekSplit", "freeform=" + freeformOk(Main.this));
                    splitTest();
                }
                else if (v.startsWith("tecla:")) { String[] kv = v.substring(6).split("="); prefs.edit().putString("keymap_" + kv[0], kv.length > 1 ? kv[1] : "").apply(); }
                else if ("teclas".equals(v)) keyTest();
                else if (v.startsWith("comando:")) runCommand(v.substring(8));
                else if ("radio-demo".equals(v)) {   // la emisora egipcia más escuchada, 20 s después se anota cómo va
                    new Thread(new Runnable() { public void run() {
                        try {
                            final List<NetRadio.Station> l = NetRadio.fetch(null);
                            android.util.Log.i("ElsadekVoz", "radio lista " + l.size() + (l.isEmpty() ? "" : ", primera: " + l.get(0).name + " " + l.get(0).url));
                            if (!l.isEmpty()) h.post(new Runnable() { public void run() { NetRadio.play(Main.this, l.get(0)); } });
                        } catch (Throwable e) { android.util.Log.w("ElsadekVoz", "radio lista error " + e); }
                    }}).start();
                    h.postDelayed(new Runnable() { public void run() {
                        android.util.Log.i("ElsadekVoz", "radio estado " + NetRadio.state + " error " + NetRadio.lastError);
                    }}, 25000);
                }
                else if ("mant-demo".equals(v)) {   // mantenimiento de ejemplo: aceite hace 5200 km, frenos hace 31000 km, batería hace 31 meses
                    long now = System.currentTimeMillis();
                    String today = Extras.day(now), old = Extras.day(now - 31L * 30 * 86400000L);
                    String js = "{\"a\":{\"id\":\"a\",\"t\":\"fuel\",\"date\":\"" + today + "\",\"km\":60000,\"u\":1},"
                        + "\"b\":{\"id\":\"b\",\"t\":\"maint\",\"title\":\"تغيير زيت\",\"date\":\"" + Extras.day(now - 90L * 86400000L) + "\",\"km\":54800,\"u\":1},"
                        + "\"c\":{\"id\":\"c\",\"t\":\"maint\",\"title\":\"تيل فرامل\",\"date\":\"" + old + "\",\"km\":29000,\"u\":1},"
                        + "\"d\":{\"id\":\"d\",\"t\":\"maint\",\"title\":\"بطارية\",\"date\":\"" + old + "\",\"u\":1},"
                        + "\"e\":{\"id\":\"e\",\"t\":\"maint\",\"title\":\"ترصيص وزوايا\",\"date\":\"" + today + "\",\"km\":60000,\"u\":1}}";
                    String due = Extras.maintDue(prefs, js, now);
                    prefs.edit().putString("maint_due", due).apply();
                    android.util.Log.i("ElsadekVoz", "mantenimiento " + due);
                }
                else if ("via".equals(v)) {   // vía rápida cerca del anillo de El Cairo (prueba de Overpass)
                    Roads.at(29.9890, 31.2110);
                    h.postDelayed(new Runnable() { public void run() {
                        android.util.Log.i("ElsadekVoz", "via " + Roads.count() + " vias, aqui=" + Roads.at(29.9890, 31.2110) + ", lejos=" + Roads.at(30.0444, 31.2357));
                    }}, 20000);
                }
                else if ("velocidad".equals(v)) {   // aviso de velocidad simulado (3 lecturas a 130 km/h)
                    for (int k = 0; k < 3; k++) { Location f = new Location("gps"); f.setSpeed(130 / 3.6f); safetyStep(f); }
                }
                else if (v.startsWith("velocidad:")) {   // aviso de velocidad simulado: velocidad:85 (ciudad) o velocidad:125 (vía rápida)
                    float kmhF = Float.parseFloat(v.substring(10));
                    roadForce = kmhF > 100 ? 1 : 0;
                    overCount = 3; speedWarnAt = 0;
                    for (int k = 0; k < 3; k++) { Location f = new Location("gps"); f.setSpeed(kmhF / 3.6f); safetyStep(f); }
                    roadForce = -2;
                }
                else if ("viaje-cerrar".equals(v)) {   // termina el viaje de ejemplo y lo sincroniza (en car_log_test)
                    prefs.edit().putLong("trip_t", System.currentTimeMillis() - Extras.TRIP_GAP - 1000)
                        .putLong("trip_start", System.currentTimeMillis() - Extras.TRIP_GAP - 601000).apply();
                    updateExtras();
                }
                else if (v.startsWith("ajustes:")) showSettings(Integer.parseInt(v.substring(8)));
                else if (v.startsWith("boton:")) dockMenu(Integer.parseInt(v.substring(6)), null);
                else if (v.startsWith("elegir:")) pickDock(Integer.parseInt(v.substring(7)), null);
                else if ("cajon".equals(v)) openDrawer();
                else if ("ocultas".equals(v)) manageHidden(null);
                else if ("salir-fabrica".equals(v)) openFactoryLauncher();
                else if ("pista-demo".equals(v)) {
                    // canción de ejemplo con duración y posición, para ver la línea de tiempo en las capturas
                    curTitle = "Canción de prueba"; curArtist = "StradaOS"; curSource = "Bluetooth";
                    durMs = 215000; posBaseMs = 68000; posBaseAt = SystemClock.elapsedRealtime(); posKnown = true; playingState = false;
                    // carátula de ejemplo (degradado con una nota), sin portadas reales
                    int az = 400;
                    Bitmap art = Bitmap.createBitmap(az, az, Bitmap.Config.ARGB_8888);
                    android.graphics.Canvas cv = new android.graphics.Canvas(art);
                    android.graphics.Paint gp = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
                    gp.setShader(new android.graphics.LinearGradient(0, 0, az, az, 0xFFFF5A36, 0xFFB0124A, android.graphics.Shader.TileMode.CLAMP));
                    cv.drawRect(0, 0, az, az, gp);
                    Bitmap note = asset("ic/music_note.png");
                    if (note != null) cv.drawBitmap(note, null, new android.graphics.RectF(az * 0.3f, az * 0.3f, az * 0.7f, az * 0.7f), null);
                    curArt = art;
                    renderTrack();
                }
                else if ("tema:claro".equals(v) || "tema:oscuro".equals(v) || "tema:sistema".equals(v)) {
                    prefs.edit().putString("theme", "tema:claro".equals(v) ? "light" : "tema:sistema".equals(v) ? "system" : "dark").apply();
                    applyTheme(); applyAccent(); rebuild();
                }
                else if ("nav-buscar".equals(v)) openNavSearch();
                else if ("musica".equals(v)) openMusicSearch();
                else if (v.startsWith("fondo:")) {   // fondo:stars|sunset|aurora|none
                    prefs.edit().putString("wallpaper", v.substring(6)).apply();
                    applyTheme(); applyAccent(); rebuild();
                }
                else if ("dividir-aviso".equals(v)) splitHint("com.android.chrome");
                else if ("cyber-demo".equals(v) && cyberDash != null) {   // pruebas: números como con la pieza OBD
                    cyberDemoUntil = SystemClock.elapsedRealtime() + 20000;   // que el GPS y el reloj no lo borren
                    cyberDash.setObd(true, 2350, 89, 14.1f, 45);
                    cyberDash.setRange(412);   // pruebas: autonomía ya aprendida, para ver cómo queda la caja del combustible
                    cyberDash.setSpeed(78, true);
                    cyberDash.setTrip(true, "1:16", "32.6");
                }
                else if ("aceite-demo".equals(v)) {   // pruebas: aceite configurado (como lo tiene Mohamed), para la captura
                    prefs.edit().putBoolean("oil_on", true).putFloat("oil_last_km", 479000f)
                        .putFloat("oil_interval_km", 5000f).putFloat("odo_base_km", 480561f).apply();
                    rebuild();
                }
                else if ("obd-demo".equals(v) && cyberDash != null) {   // pruebas: las tres cajas con número (como con la pieza conectada)
                    cyberDemoUntil = SystemClock.elapsedRealtime() + 20000;
                    cyberDash.setObd(true, 820, 89, 14.1f, 38);
                    cyberDash.setObdMsg("", "", "", "");
                    cyberDash.setSpeedFromObd(true);
                    cyberDash.setRange(412);
                    cyberDash.setSpeed(14, true);
                    cyberDash.setTrip(true, "0:42", "9.8");
                    panelObdDemo(820, 89, 14.1f, 38);
                }
                else if ("obd-demo-parcial".equals(v) && cyberDash != null) {   // rpm sí · temperatura no soportada · gasolina sin dato
                    cyberDemoUntil = SystemClock.elapsedRealtime() + 20000;
                    cyberDash.setObd(true, 820, Integer.MIN_VALUE, 14.1f, -1);
                    cyberDash.setObdMsg("", I18n.t("No soportado"), "", I18n.t("Sin dato"));
                    cyberDash.setSpeed(14, true);
                    cyberDash.setTrip(true, "0:42", "9.8");
                }
                else if ("obd-demo-sin".equals(v) && cyberDash != null) {   // sin pieza elegida: lo que se veía en el carro
                    cyberDemoUntil = SystemClock.elapsedRealtime() + 20000;
                    cyberDash.setObd(false, -1, Integer.MIN_VALUE, Float.NaN, -1);
                    cyberDash.setObdMsg(I18n.t("Sin conectar"), I18n.t("Sin conectar"), I18n.t("Sin conectar"), I18n.t("Sin conectar"));
                    cyberDash.setSpeed(14, true);
                    cyberDash.setTrip(true, "0:42", "9.8");
                }
                else if ("video-yt".equals(v) && mapCardRef != null) { ensureVideoCard(); videoCard.openYoutube(); }
                else if (v.startsWith("video-vel:") && videoCard != null) {
                    videoTestKmh = Float.parseFloat(v.substring(10));   // el GPS del emulador dice 0 cada segundo
                    videoTestUntil = SystemClock.elapsedRealtime() + 15000;
                    videoCard.setSpeed(Float.parseFloat(v.substring(10)), prefs.getInt("video_limit", 15), "pause".equals(prefs.getString("video_moving", "audio")));
                }
                else if ("video-cerrar".equals(v)) { videoTestUntil = 0; closeVideo(); }
                else if ("actualizacion-demo".equals(v)) { prefs.edit().putString("upd_avail", "9.9.9").apply(); showUpdIcon(); }
                else if ("calibrar".equals(v)) speedCalib();
                else if ("mis-lugares".equals(v)) {   // pruebas: dos lugares míos + un sitio frecuente sin guardar
                    prefs.edit().putString("my_places", "[{\"k\":\"nav_p_mama\",\"n\":\"بيت ماما\"},{\"k\":\"nav_p_granja\",\"n\":\"مزارع المصرية\"}]")
                        .putString("park_spots", "[{\"a\":30.0610,\"o\":31.2200,\"n\":5,\"d\":\"2026-01-01\"}]").apply();
                    Nav.Place a1 = new Nav.Place(); a1.name = "بيت ماما"; a1.sub = "مدينة نصر"; a1.lat = 30.0561; a1.lon = 31.3301;
                    Nav.setSavedPlace(Main.this, "nav_p_mama", a1);
                    Nav.Place a2 = new Nav.Place(); a2.name = "مزارع المصرية"; a2.sub = "طريق مصر إسكندرية الصحراوي"; a2.lat = 30.1900; a2.lon = 30.9800;
                    Nav.setSavedPlace(Main.this, "nav_p_granja", a2);
                    openNavSearch(false);
                }
                else if ("viaje-vuelta".equals(v)) {   // pruebas: el viaje sigue tras cerrarse la app (3 km más al norte hace 4 min)
                    long now = System.currentTimeMillis();
                    Extras.tripForget();
                    prefs.edit().putFloat("trip_m", 12000f).putLong("trip_s", 1500).putLong("trip_t", now - 240000)
                        .putLong("trip_start", now - 35 * 60000L).putFloat("last_lat", 30.0174f).putFloat("last_lon", 31.2357f)
                        .putInt("odo_view", 1).apply();
                    updateOdoPanel();
                }
                else if ("ruta-falla".equals(v)) {   // pruebas: ruta sin red ni mapa → aparece «Reintentar»
                    Nav.Place pl = new Nav.Place(); pl.lat = wLat + 0.05; pl.lon = wLon + 0.05; pl.name = "Prueba";
                    showRetry(new ArrayList<Nav.Place>(java.util.Collections.singletonList(pl)), pl, false);
                    toast("No se pudo calcular la ruta");
                }
                else if ("alfiler".equals(v) && liveMap != null) {   // pruebas: alfiler 1/4 a la derecha y arriba del centro
                    liveMap.touchAt(liveMap.getWidth() * 0.72f, liveMap.getHeight() * 0.3f);
                    liveMap.pinAtTouch();
                }
                else if ("volar".equals(v) && liveMap != null) {   // pruebas: vuelo desde 8 km al noreste con zoom 11
                    liveMap.flyFrom(LiveMapView.worldX(wLon + 0.08), LiveMapView.worldY(wLat + 0.06), 11f);
                }
                else if (v.startsWith("nav-ir:")) {
                    // nav-ir:lat,lon,nombre — solo para capturas de la revisión
                    String[] a = v.substring(7).split(",");
                    Nav.Place pl = new Nav.Place();
                    pl.lat = Double.parseDouble(a[0]); pl.lon = Double.parseDouble(a[1]);
                    pl.name = a.length > 2 ? a[2] : "Destino";
                    android.util.Log.w("StradaNav", "nav-ir desde " + wLat + "," + wLon + " a " + v);
                    startInternalNav(pl);
                }
                else if ("reposo".equals(v)) h.postDelayed(new Runnable() { public void run() { showIdle(); } }, 1500);
                else if (v.startsWith("pref:") && v.indexOf('=') > 5) {
                    // pref:clave=valor (true/false, número o texto); «pref:clave=» la borra
                    String k = v.substring(5, v.indexOf('=')), val = v.substring(v.indexOf('=') + 1);
                    SharedPreferences.Editor e = prefs.edit();
                    if (val.length() == 0) e.remove(k);
                    else if ("true".equals(val) || "false".equals(val)) e.putBoolean(k, Boolean.parseBoolean(val));
                    else if (val.matches("-?\\d{1,9}")) e.putInt(k, Integer.parseInt(val));
                    else e.putString(k, val);
                    e.apply();
                    applyTheme(); applyAccent(); rebuild();
                }
                else if (v.startsWith("diseno:")) {
                    // diseno:izq|der|sinauto|conauto|normal|compacta|lateral|base  (base = como viene)
                    String d = v.substring(7);
                    SharedPreferences.Editor e = prefs.edit();
                    if ("izq".equals(d)) e.putString("player_side", "left");
                    else if ("der".equals(d)) e.putString("player_side", "right");
                    else if ("sinauto".equals(d)) e.putBoolean("show_car", false);
                    else if ("conauto".equals(d)) e.putBoolean("show_car", true);
                    else if ("normal".equals(d) || "compacta".equals(d) || "lateral".equals(d))
                        e.putString("dock_mode", "lateral".equals(d) ? "side" : "compacta".equals(d) ? "compact" : "normal");
                    else if ("plegar".equals(d)) e.putBoolean("aa_panel_open", false);
                    else if ("sinnombres".equals(d)) e.putBoolean("dock_labels", false);
                    else if ("railizq".equals(d) || "railder".equals(d)) e.putString("rail_side", "railizq".equals(d) ? "left" : "right");
                    else if ("siniconos".equals(d)) e.putBoolean("status_icons", false);
                    else if ("sinvelocidad".equals(d)) e.putBoolean("car_speed", false);
                    else if ("sinaceite".equals(d)) e.putBoolean("oil_home", false);
                    else if ("sinreproductor".equals(d)) e.putBoolean("show_player", false);
                    else if (d.startsWith("conexion-")) e.putString("conn_buttons", d.substring(9));
                    else if (d.startsWith("nav-")) e.putInt("nav_btn_size", Integer.parseInt(d.substring(4)));
                    else if ("navizq".equals(d)) e.putString("nav_btn_side", "left");
                    else if ("sinbarra".equals(d)) e.putString("dock_mode", "none");
                    else if (d.startsWith("velo-")) e.putInt("speedo", Integer.parseInt(d.substring(5)));
                    else if ("velomapa".equals(d)) e.putBoolean("map_gauge", true);
                    else if (d.startsWith("esquina-")) e.putString("map_gauge_corner", d.substring(8));
                    else if (d.startsWith("velotam-")) e.putInt("map_gauge_size", Integer.parseInt(d.substring(8)));
                    else if (d.startsWith("botones-")) e.putInt("dock_count", Integer.parseInt(d.substring(8)));
                    else if (d.startsWith("iconos-")) e.putInt("dock_icon_size", Integer.parseInt(d.substring(7)));
                    else if ("estiloapps".equals(d)) e.putString("dock_style", "apps");
                    else if (d.startsWith("letra-")) e.putInt("font_size", Integer.parseInt(d.substring(6)));
                    else if ("base".equals(d)) e.remove("player_side").remove("show_car").remove("dock_mode").remove("aa_panel_open")
                            .remove("dock_labels").remove("rail_side").remove("status_icons").remove("car_speed").remove("oil_home")
                            .remove("show_player").remove("conn_buttons").remove("nav_btn_size").remove("nav_btn_side")
                            .remove("dock_count").remove("dock_icon_size").remove("dock_style").remove("font_size")
                            .remove("speedo").remove("map_gauge").remove("map_gauge_corner").remove("map_gauge_size");
                    e.apply();
                    rebuild();
                }
                else if ("desactivar".equals(v) && !otherHomes().isEmpty()) disableSelf(otherHomes().get(0));   // solo instalador.yml
                else if ("musica".equals(v)) pickFor("music_app", "Música", null);
                else if ("asistente".equals(v)) wizard();
                else if (v.startsWith("idioma:")) setLanguage(v.substring(7));
                else if ("fijar-inicio".equals(v)) makeDefaultHome();
                else if (v.startsWith("sim:")) { prefs.edit().putInt("sim_screen", Integer.parseInt(v.substring(4))).apply(); rebuild(); }
                else if ("diag-mapa".equals(v)) showMapDiag();
                else if ("clima".equals(v)) showWeatherDetail();
                else if ("clima-ya".equals(v)) refreshWeatherNow();   // capturas: reintenta el clima ahora mismo
                else if ("camara-diag".equals(v)) camDiag();          // capturas: pantalla de فحص الكاميرا
                else if ("dock-elsadek".equals(v)) {   // pruebas: la barra de nueve accesos de Mohamed, tal cual
                    dockOverride = new String[]{"fn:quran", "app:com.google.android.youtube", "fn:apps",
                        "fn:netradio", "fn:radio", "app:com.anghami", "app:com.spotify.music", "fn:bt", "fn:settings"};
                    prefs.edit().putString("dock_style", "bar").apply();
                    rebuild();
                }
                else if ("teclado-demo".equals(v)) tecladoDemo();   // pruebas: campo de texto con el teclado abierto
                else if ("dock-mix".equals(v)) {   // capturas: barra como la de Mohamed, con accesos directos a apps mezclados
                    String[] pk = {"com.google.android.youtube", "com.android.chrome", "com.google.android.apps.photos"};
                    SharedPreferences.Editor e = prefs.edit().putString("dock_style", "bar").putInt("dock_count", 7);
                    String[] base = {"fn:radio", "fn:netradio", null, null, null, "fn:settings", "fn:apps"};
                    for (int k = 0; k < base.length; k++) {
                        String val = base[k];
                        if (val == null) {
                            try {
                                Intent li = getPackageManager().getLaunchIntentForPackage(pk[k - 2]);
                                if (li != null && li.getComponent() != null) val = "app:" + li.getComponent().flattenToString();
                            } catch (Throwable ignored) { }
                        }
                        if (val != null) e.putString("dock_" + k, val);
                    }
                    e.apply(); rebuild();
                }
                else if ("dock-mix-off".equals(v)) {
                    SharedPreferences.Editor e = prefs.edit().putString("dock_style", "bar").remove("dock_count");
                    for (int k = 0; k < 10; k++) e.remove("dock_" + k);
                    e.apply(); rebuild();
                }
                else if (v.startsWith("dock-color:")) { prefs.edit().putInt("dock_color", Integer.parseInt(v.substring(11))).apply(); rebuild(); }   // capturas: nivel de color de los azulejos
                else if (v.startsWith("vel:")) { float kv = Float.parseFloat(v.substring(4)); setGps(true, kv); }
                else if (v.startsWith("pack:")) { prefs.edit().putString("icon_pack", v.substring(5)).putString("dock_style", "apps").apply(); rebuild(); }
                else if ("demo-aceite".equals(v)) {
                    prefs.edit().putBoolean("oil_on", true).putFloat("odo_base_km", 44200).putFloat("odo_gps_m", 0)
                        .putFloat("oil_last_km", 40000).putFloat("oil_interval_km", 5000).putFloat("oil_snooze_km", 0).apply();
                    rebuild();
                }
                else if ("aviso-aceite".equals(v)) {
                    prefs.edit().putFloat("odo_base_km", 45100).putFloat("odo_gps_m", 0).putFloat("oil_snooze_km", 0).apply();
                    oilLater = false; rebuild(); oilAlert();
                }
                else if ("menu-aceite".equals(v)) oilMenu();
                else if ("demo-mant".equals(v)) {
                    long day = 86400000L, now2 = System.currentTimeMillis();
                    prefs.edit().putString("maint", "[{\"t\":\"air\",\"km\":15000,\"mo\":12,\"lkm\":31000,\"ld\":" + (now2 - 200 * day)
                        + "},{\"t\":\"insurance\",\"km\":0,\"mo\":12,\"ld\":" + (now2 - 350 * day) + "},{\"n\":\"Llantas nuevas\",\"km\":40000,\"mo\":0,\"lkm\":20000},{\"t\":\"wash\",\"km\":0,\"mo\":0,\"dd\":14,\"tu\":\"w\",\"ld\":"
                        + (now2 - 9 * day) + "}]").apply();
                    maintLater = false; rebuild();
                }
                else if ("aviso-mant".equals(v)) { maintLater = false; oilLater = false; maintAlert(); }
                else if ("menu-mant".equals(v)) taskMenu(0);
                else if ("tiempo-mant".equals(v)) askTime(I18n.t("¿Cada cuánto tiempo?"), 2, 'w', new TimeCb() { public void on(long n, char u) { } });
                else if ("ultimo-aceite".equals(v)) askLast(null);
                else if ("ultimo-alto".equals(v)) saveLast(odoKm() / 0.621371f, null);   // el caso del issue #7: el número en millas
                else if ("unidad-aceite".equals(v)) { prefs.edit().putString("speed_unit", "auto").apply(); askOilUnit(new Runnable() { public void run() { } }); }
                else if ("ocultar-demo".equals(v) && !apps.isEmpty()) {
                    java.util.HashSet<String> hs = new java.util.HashSet<String>();
                    hs.add(compKey(apps.get(0)));
                    if (apps.size() > 1) hs.add(compKey(apps.get(1)));
                    saveHidden(hs); closeDrawer(); openDrawer();
                }
                else if ("ocultar-limpiar".equals(v)) { prefs.edit().remove("hidden_apps").apply(); closeDrawer(); }
                else if (v.startsWith("rumbo:")) {
                    prefs.edit().putBoolean("map_heading", "1".equals(v.substring(6))).apply(); LiveMapView.headingUp = "1".equals(v.substring(6)); rebuild();
                    h.postDelayed(new Runnable() { public void run() {
                        if (liveMap == null) return;
                        Location l = new Location(LocationManager.GPS_PROVIDER);
                        l.setLatitude(4.6533); l.setLongitude(-74.0836); l.setBearing(45); l.setSpeed(12); l.setTime(System.currentTimeMillis());
                        feedMap(l);
                    }}, 1500);
                }
                else if (v.startsWith("mapa-archivo:")) {
                    prefs.edit().putString("map_file", v.substring(13)).apply();
                    LiveMapView.loadFile(Main.this); rebuild();
                }
                else if (v.startsWith("mapa-zoom:")) { if (liveMap != null) liveMap.setZoom(Integer.parseInt(v.substring(10))); }
                else if ("mapa-buscar".equals(v)) pickMapFile();
                else if ("mapa-diag".equals(v)) showMapDiag();
                else if (v.startsWith("mapa-lista")) chooseMapToDownload(v.length() > 11 ? v.substring(11) : "");
                else if (v.startsWith("mapa-descargar:")) { String pth = v.substring(15); MapDownload.start(Main.this, pth, pth.substring(pth.lastIndexOf('/') + 1)); }
                else if ("mapa-pausar".equals(v)) MapDownload.stop(false);
                else if ("mapa-continuar".equals(v)) MapDownload.resume(Main.this);
                else if ("mapa-mover".equals(v)) {
                    // 20 posiciones, una por segundo, a ~43 km/h hacia el noreste (para ver el movimiento suave)
                    final double la0 = !Double.isNaN(wLat) ? wLat : 6.2442, lo0 = !Double.isNaN(wLon) ? wLon : -75.5680;
                    for (int i = 0; i < 20; i++) {
                        final int n = i;
                        h.postDelayed(new Runnable() { public void run() {
                            Location l = new Location(LocationManager.GPS_PROVIDER);
                            l.setLatitude(la0 + n * 0.000085); l.setLongitude(lo0 + n * 0.000085);
                            l.setBearing(45); l.setSpeed(12); l.setTime(System.currentTimeMillis());
                            feedMap(l);
                        }}, i * 1000L);
                    }
                }
                else if (v.startsWith("unidad:")) { prefs.edit().putString("speed_unit", v.substring(7)).apply(); rebuild(); }
                else if ("odo-sim".equals(v)) {
                    // 300 posiciones a 25 m una de otra, una por segundo (90 km/h): deben sumar 7,5 km
                    float before = odoKm();
                    odoLast = null;
                    long t0 = System.currentTimeMillis();
                    float expect = 0;
                    Location prev = null;
                    for (int i = 0; i <= 300; i++) {
                        Location l = new Location(LocationManager.GPS_PROVIDER);
                        l.setLatitude(4.6 + i * 25 / 111320.0); l.setLongitude(-74.08); l.setTime(t0 + i * 1000L);
                        odoStep(l);
                        if (prev != null) expect += prev.distanceTo(l) / 1000f;
                        prev = l;
                    }
                    // un salto imposible (50 km en 1 s) no debe sumarse
                    Location j = new Location(LocationManager.GPS_PROVIDER);
                    j.setLatitude(5.05); j.setLongitude(-74.08); j.setTime(t0 + 301000L);
                    odoStep(j);
                    prefs.edit().putFloat("odo_gps_m", prefs.getFloat("odo_gps_m", 0) + odoPending).apply();
                    odoPending = 0;
                    updateOilBadge();
                    float got = odoKm() - before;
                    Guard.log("PRUEBA odo-sim: ok=" + (Math.abs(got - expect) < 0.05f && expect > 7) + " sumo=" + got + " esperado=" + expect);
                }
                else if ("verificar-apk".equals(v)) {
                    boolean own = verifyApk(new File(getPackageCodePath()));
                    boolean other = false;
                    try { other = verifyApk(new File(getPackageManager().getApplicationInfo("com.android.settings", 0).sourceDir)); } catch (Throwable ignored) { }
                    Guard.log("PRUEBA verificar-apk: propio=" + own + " otro=" + other);
                }
                else if ("aviso-inicio".equals(v)) askDefaultHome(null);
                // 2.21: ventanas propias, copia de seguridad
                else if ("diag-reproductor".equals(v)) showPlayerDiag();
                else if ("compat".equals(v)) showCompat();
                else if ("ayuda-bt".equals(v)) btHelp();
                else if ("fecha".equals(v)) pickDate("¿Cuándo fue la última vez?", 0, new LongCb() { public void on(long w) { } });
                else if ("hora".equals(v)) askDarkTime("dark_start", 18 * 60, "Oscuro desde");
                else if ("copia-guardar".equals(v)) backupSave0();
                else if ("copia-restaurar".equals(v)) backupRestore0();
                else if ("copia-prueba".equals(v)) {
                    // ida y vuelta: se guarda una copia, se cambian datos, se restaura y deben volver los de antes
                    prefs.edit().putString("car_name", "Carro de prueba").putFloat("odo_base_km", 12345.5f).putInt("accent", 0xFF2D7FF9).apply();
                    String json = Backup.build(Main.this);
                    File f = Backup.save(Main.this, Backup.primary(), "StradaOS-backup-prueba.json", json);
                    prefs.edit().putString("car_name", "Otro").putFloat("odo_base_km", 1f).remove("accent").putString("maint", "[]").apply();
                    String err = Backup.apply(Main.this, new String(Backup.readAll(new java.io.FileInputStream(f)), "UTF-8"));
                    boolean ok = err == null && "Carro de prueba".equals(prefs.getString("car_name", "")) && prefs.getFloat("odo_base_km", 0) == 12345.5f
                        && prefs.getInt("accent", 0) == 0xFF2D7FF9 && Backup.apply(Main.this, "{\"app\":\"otra\"}") != null;
                    int found = Backup.find(Main.this).size();
                    Guard.log("PRUEBA copia: ok=" + ok + " error=" + err + " archivo=" + f + " encontradas=" + found + " usb=" + Backup.removable(Main.this));
                    reloadAll();
                }
                else if ("demo-barra".equals(v) && !apps.isEmpty()) {
                    ResolveInfo r = apps.get(0);
                    prefs.edit().putString("dock_2", "fn:music")
                        .putString("dock_3", "app:" + new ComponentName(r.activityInfo.packageName, r.activityInfo.name).flattenToString())
                        .putString("dock_3_name", "Mi app").apply();
                    rebuild();
                }
                else if ("nav-demo".equals(v)) {
                    Nav.Route nr = new Nav.Route();
                    nr.pts = new double[]{4.6533, -74.0836, 4.6562, -74.0807, 4.6590, -74.0780, 4.6615, -74.0810};
                    nr.cumDistM = new double[]{0, 455, 895, 1330};
                    nr.totalDistM = 1330; nr.totalDurS = 180;
                    nr.destName = "Parque Simón Bolívar"; nr.destLat = 4.6615; nr.destLon = -74.0810;
                    Nav.Step s0 = new Nav.Step(); s0.lat = 4.6533; s0.lon = -74.0836; s0.icon = 0; s0.distM = 455; s0.street = "Av. Carrera 50"; s0.instruction = "Continúa por Av. Carrera 50";
                    Nav.Step s1 = new Nav.Step(); s1.lat = 4.6562; s1.lon = -74.0807; s1.icon = 6; s1.distM = 440; s1.street = "Calle 53"; s1.instruction = "Gira a la izquierda en Calle 53";
                    Nav.Step s2 = new Nav.Step(); s2.lat = 4.6615; s2.lon = -74.0810; s2.icon = 9; s2.distM = 0; s2.street = ""; s2.instruction = "Llegaste a tu destino";
                    nr.steps.add(s0); nr.steps.add(s1); nr.steps.add(s2);
                    nr.stepPtIdx = new int[]{0, 2, 3};
                    Nav.activate(nr);
                    LiveMapView.headingUp = true;
                    Location l = new Location(LocationManager.GPS_PROVIDER);
                    l.setLatitude(4.6540); l.setLongitude(-74.0829); l.setBearing(45); l.setSpeed(11); l.setTime(System.currentTimeMillis());
                    feedMap(l);
                    updateNavHud();
                }
            } catch (Throwable e) {
                Guard.log("Prueba «" + v + "» falló: " + e);
            }
        }}, 1500);
    }

    @Override
    public void onBackPressed() {
        if (appsScreen != null) { closeAppsScreen(); return; }
        if (settingsView != null) { closeSettings(); return; }
        closeDrawer(); // es la pantalla de inicio: atrás no la cierra
    }

    /**
     * Protección: si el tamaño de la ventana cambia una y otra vez (barras del sistema que aparecen y desaparecen
     * al pedir pantalla completa), StradaOS se reconstruiría sin parar. Tras 5 cambios en 6 s deja de pedir
     * pantalla completa y lo anota en el registro de fallos.
     */
    private void sizeStorm(int w, int hh) {
        long now = SystemClock.uptimeMillis();
        if (now - stormStart > 6000) { stormStart = now; stormCount = 0; }
        if (++stormCount >= 5 && !noImmersive) {
            noImmersive = true;
            Guard.log("La ventana cambió de tamaño " + stormCount + " veces en 6 s (último " + w + "x" + hh + "): se desactiva la pantalla completa.");
            try { getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_VISIBLE); } catch (Throwable ignored) { }
            try { getWindow().clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN); } catch (Throwable ignored) { }
        }
    }
    private long stormStart;
    private int stormCount;
    private boolean noImmersive;

    private void immersive() {
        if (noImmersive) return;
        // 2.21.1 (PR #26 de wsx79): «Ocultar la barra del sistema» esconde también la barra de navegación (abajo o
        // al costado, como la del Ottocast P3), igual que Waze a pantalla completa; deslizando desde el borde vuelve
        // un momento. Solo desde Android 4.4: antes no existe el modo inmersivo y la barra volvería encima al tocar.
        // 2.23.0.123 (Mohamed, 24 dic 2026): con el teclado abierto la barra de navegación se deja visible. Si se
        // esconde, el sistema cree que hay sitio hasta el borde y la última fila del teclado (0 * # ( ) =) queda
        // debajo de la barra del equipo.
        boolean navHide = !kbOn && prefs != null && prefs.getBoolean("hide_navbar", false);
        int nav = SDK >= 19 && navHide
                ? View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION : 0;
        try {
            getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_FULLSCREEN | nav | 0x00001000 /* IMMERSIVE_STICKY, API 19 */);
        } catch (Exception ignored) { }
        // Android 11+: la barra de navegación y la barra de tareas se esconden (o vuelven) con el método nuevo
        if (SDK >= 30) try { Bars.navigation(getWindow(), nav != 0); } catch (Throwable ignored) { }
    }

    /**
     * Teclado abierto (2.23.1, Mohamed): el dock de abajo se esconde y la barra del sistema también, para que la
     * última fila del teclado (la del cambio de idioma) quede libre. Al cerrarlo vuelve todo como estaba.
     */
    private void imeChanged(boolean on) {
        android.util.Log.i("ElsadekBar", "ime=" + on);
        if (kbOn == on) return;
        kbOn = on;
        dockShown(!on);
        // el bar flotante lo aparta el vigilante de FrameKeys (ve el teclado de cualquier app); aquí solo el dock
        try { immersive(); } catch (Throwable ignored) { }
    }

    /** Prueba (2.23.0.125): abre un campo de texto y el teclado, para ver que la última fila queda libre. */
    private void tecladoDemo() {
        final android.widget.EditText et = field();
        et.setSingleLine(true);
        et.setInputType(android.text.InputType.TYPE_CLASS_TEXT);
        et.setHint("اكتب هنا…");
        new TB(this, dlg()).setTitle("تجربة الكيبورد")
            .setMessage("الشريط السفلي لازم يختفي والصف الأخير من الكيبورد يبان كامل")
            .setView(et).setNegativeButton("Cerrar", null).show();
        et.postDelayed(new Runnable() { public void run() {
            try {
                et.requestFocus();
                android.view.inputmethod.InputMethodManager im =
                    (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
                im.showSoftInput(et, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
            } catch (Throwable ignored) { }
        } }, 800);
    }

    private void dockShown(boolean on) {
        for (int i = 0; i < dockViews.size(); i++) {
            View v = dockViews.get(i);
            if (v == null) continue;
            try { v.setVisibility(on ? View.VISIBLE : View.GONE); } catch (Throwable ignored) { }
        }
    }

    /**
     * Corrección del velocímetro (2.21.1, PR #26 de wsx79): «+3» o «-2» en la unidad que se muestra, «+5%» en
     * porcentaje, para que coincida con el tablero (que casi siempre marca un poco más que el GPS). Solo cambia el
     * número que se ve: el kilometraje y los mantenimientos siguen con la distancia real del GPS.
     */
    // ── «Calibrar la velocidad» (Elsadek Car): el número del programa al lado del tablero del carro ──
    static final String[] CALIB = {"0", "+3%", "+5%", "+7%", "+10%", "+15%"};

    private void speedCalib() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (20 * s);
        box.setPadding(pad, pad / 2, pad, 0);
        LinearLayout nums = new LinearLayout(this);
        nums.setGravity(Gravity.CENTER);
        final TextView app = tv("--", 54, CyberDash.CYAN, true), car = tv("--", 54, TEXT, true);
        final TextView appL = tv("StradaOS", 13, MUTED, false), carL = tv("Tablero del carro", 13, MUTED, false);
        final int[] carManual = {-1};
        for (int k = 0; k < 2; k++) {
            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setGravity(Gravity.CENTER);
            col.setBackground(round(INNER, 16));
            col.setPadding(pad, pad / 2, pad, pad / 2);
            TextView n = k == 0 ? app : car;
            n.setGravity(Gravity.CENTER);
            col.addView(k == 0 ? appL : carL);
            col.addView(n);
            if (k == 1) {   // sin la pieza OBD: el número del tablero se pone a mano con − y +
                LinearLayout pm = new LinearLayout(this);
                pm.setGravity(Gravity.CENTER);
                for (int q = 0; q < 2; q++) {
                    final int d = q == 0 ? -1 : 1;
                    TextView b = tv(q == 0 ? "−" : "+", 22, Color.WHITE, true);
                    b.setGravity(Gravity.CENTER);
                    b.setBackground(round(BTN, 12));
                    LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams((int) (52 * s), (int) (40 * s));
                    blp.leftMargin = blp.rightMargin = (int) (6 * s);
                    pm.addView(b, blp);
                    b.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                        if (carManual[0] < 0) carManual[0] = Math.round(lastOk ? lastKmh : 0);
                        carManual[0] = Math.max(0, carManual[0] + d);
                    }});
                    b.setOnLongClickListener(new View.OnLongClickListener() { public boolean onLongClick(View v) {
                        if (carManual[0] < 0) carManual[0] = Math.round(lastOk ? lastKmh : 0);
                        carManual[0] = Math.max(0, carManual[0] + d * 10); return true; }});
                }
                col.addView(pm);
            }
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, -2, 1);
            if (k == 0) clp.rightMargin = (int) (12 * s);
            nums.addView(col, clp);
        }
        box.addView(nums);
        final TextView match = tv("", 15, TEXT, true);
        match.setGravity(Gravity.CENTER);
        match.setPadding(0, (int) (10 * s), 0, (int) (6 * s));
        box.addView(match);
        LinearLayout btns = new LinearLayout(this);
        btns.setGravity(Gravity.CENTER);
        final TextView[] bv = new TextView[CALIB.length];
        for (int i = 0; i < CALIB.length; i++) {
            final String o = CALIB[i];
            bv[i] = tv(i == 0 ? "0%" : o, 15, TEXT, true);
            bv[i].setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, (int) (48 * s), 1);
            lp.leftMargin = lp.rightMargin = (int) (4 * s);
            btns.addView(bv[i], lp);
            bv[i].setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                prefs.edit().putString("speed_offset", o).apply();
            }});
        }
        box.addView(btns);
        TextView hint = tv("Maneja a velocidad pareja (60 o 80) y elige el porcentaje con el que los dos números quedan iguales.", 12, MUTED, false);
        hint.setSingleLine(false);
        hint.setPadding(0, (int) (10 * s), 0, (int) (8 * s));
        box.addView(hint);
        final Runnable[] tick = new Runnable[1];
        final AlertDialog d = new TB(this, dlg()).setTitle("Calibrar la velocidad").setView(box)
            .setPositiveButton("Listo", new DialogInterface.OnClickListener() { public void onClick(DialogInterface x, int w) { rebuild(); } })
            .create();
        tick[0] = new Runnable() { public void run() {
            if (!d.isShowing()) return;
            String cur = prefs.getString("speed_offset", "0");
            for (int i = 0; i < CALIB.length; i++) {
                boolean on = CALIB[i].equals(cur);
                bv[i].setBackground(round(on ? RED : BTN, 12));
                bv[i].setTextColor(on ? Color.WHITE : TEXT);
            }
            float g = lastOk ? (useMph() ? lastKmh * 0.621371f : lastKmh) : -1;
            int a = g < 0 ? -1 : Math.round(speedFix(g));
            app.setText(a < 0 ? "--" : String.valueOf(a));
            boolean obd = Obd.connected && Obd.speed >= 0;
            int c = obd ? Math.round(useMph() ? Obd.speed * 0.621371f : Obd.speed) : carManual[0];
            carL.setText(I18n.t(obd ? "Tablero (pieza OBD)" : "Tablero del carro"));
            car.setText(c < 0 ? "--" : String.valueOf(c));
            if (a < 0 || c < 0) { match.setText(I18n.t(a < 0 ? "Esperando señal GPS…" : "Pon con − y + lo que marca el tablero")); match.setTextColor(MUTED); }
            else if (Math.abs(a - c) <= 1) { match.setText("✓ " + I18n.t("Coinciden")); match.setTextColor(0xFF3DDC84); }
            else { match.setText(I18n.t(a < c ? "StradaOS marca menos: sube el porcentaje" : "StradaOS marca más: baja el porcentaje")); match.setTextColor(0xFFF2A61D); }
            h.postDelayed(this, 500);
        }};
        d.show();
        tick[0].run();
    }

    private float speedFix(float v) {
        if (v < 1) return v;
        String o = prefs.getString("speed_offset", "0").trim();
        try {
            if (o.endsWith("%")) v *= 1f + Float.parseFloat(o.substring(0, o.length() - 1).replace("+", "")) / 100f;
            else v += Float.parseFloat(o.replace("+", ""));
        } catch (NumberFormatException ignored) { }
        return Math.max(0, v);
    }

    static final String[] SPEED_OFFSETS = {"0", "+1", "+2", "+3", "+4", "+5", "+7", "+10", "-1", "-2", "-3",
        "+3%", "+5%", "+7%", "+10%", "-5%", "+15%"};

    /** Al conectar algo por USB: si aún no se eligió cómo conectar el celular y hay varias opciones, se pregunta. */
    private final BroadcastReceiver usbReceiver = new BroadcastReceiver() {
        public void onReceive(Context c, Intent i) {
            if (prefs.getString("conn_app", null) == null && prefs.getString("aa", null) == null && connCandidates().size() > 1 && hasWindowFocus())
                chooseConnection(null);
            else guardUsb();
        }
    };

    private int btPoll, usbTick, themeTick;
    private boolean usbWarned;

    /** Apps de espejo de fábrica que se adelantan a Open Headunit al conectar el celular por USB. */
    static final String[] USB_HOGS = {"net.easyconn", "com.carbit", "net.easyconn.carman"};
    static final java.util.HashSet<String> USB_HOG_SET = new java.util.HashSet<String>(java.util.Arrays.asList(USB_HOGS));

    private boolean processRunning(String pkg) {
        try {
            android.app.ActivityManager am = (android.app.ActivityManager) getSystemService(ACTIVITY_SERVICE);
            List<android.app.ActivityManager.RunningAppProcessInfo> ps = am.getRunningAppProcesses();
            if (ps == null) return false;
            for (android.app.ActivityManager.RunningAppProcessInfo p : ps)
                if (p.processName != null && (p.processName.equals(pkg) || p.processName.startsWith(pkg + ":"))) return true;
        } catch (Throwable ignored) { }
        return false;
    }

    /** Si EasyConnection quedó corriendo, la cierra; si vuelve, pide al usuario «Forzar detención». */
    private void guardUsb() {
        // Solo se vigila cuando el usuario eligió OTRA app para conectar el celular.
        String chosen = prefs.getString("conn_app", null);
        if (chosen == null && prefs.getString("aa", null) != null) {
            try { chosen = ComponentName.unflattenFromString(prefs.getString("aa", "")).getPackageName(); } catch (Throwable ignored) { }
        }
        if (chosen == null || USB_HOG_SET.contains(chosen) || prefs.getBoolean("allow_easyconn", false)) return;
        final android.app.ActivityManager am = (android.app.ActivityManager) getSystemService(ACTIVITY_SERVICE);
        for (final String pkg : USB_HOGS) {
            if (!installed(pkg) || !processRunning(pkg)) continue;
            // Silencioso: con los datos de EasyConnection borrados, Android Auto funciona aunque siga corriendo.
            try { am.killBackgroundProcesses(pkg); } catch (Throwable ignored) { }
        }
    }

    /** Bluetooth: sigue revisando aunque StradaOS esté detrás de otra app (Waze, Maps…). */
    private final Runnable btTicker = new Runnable() {
        public void run() {
            if (bt != null) {
                bt.setAutoCreate(btAutoOn());
                bt.connect();
                if (btAutoOn()) trackSource();
                if (bt.isConnected()) bt.poll(btAutoOn());
            }
            checkAaGone(false);
            h.postDelayed(this, 2000);
        }
    };

    private final Runnable ticker = new Runnable() {
        public void run() {
            if (lastFix > 0 && SystemClock.elapsedRealtime() - lastFix > 6000) setGps(false, 0);
            else if (lastFix == 0) setGps(false, 0);
            if (++usbTick % 5 == 0) guardUsb();
            if (bt != null && bt.isConnected() && (++btPoll % 3 == 0 || curTitle == null)) bt.refresh();
            updatePlayIcon();
            updateStatusIcons();
            odoObdStep();
            updateOdoHead();
            if (++themeTick % 30 == 0) {
                boolean was = LIGHT;
                applyTheme();
                if (was != LIGHT) { applyAccent(); rebuild(); }
                maybeWeather();
            }
            h.postDelayed(this, 2000);
        }
    };

    private final BroadcastReceiver timeReceiver = new BroadcastReceiver() {
        public void onReceive(Context c, Intent i) { updateClock(); }
    };

    private final BroadcastReceiver pkgReceiver = new BroadcastReceiver() {
        public void onReceive(Context c, Intent i) {
            loadApps();
            refreshStates();
        }
    };

    // ───────────────────────── construcción de la UI ─────────────────────────

    private void build(int W, int H) {
        dockViews.clear();
        if (kbOn) kbOn = false;   // al reconstruir, el estado del teclado se vuelve a detectar
        root.removeAllViews();
        // 2.24: la pantalla de inicio nueva se va con el árbol de vistas; el campo no debe quedarse apuntando a ella
        appsScreen = null; appsClock = null; appsDate = null; appsWx = null; appsSpd = null;
        appsTitle = null; appsArtist = null; panelGauge = null;
        for (int i = 0; i < panelObd.length; i++) panelObd[i] = null;   // 2.23.0.129: casillas OBD de la pantalla nueva
        idleView = null; idleClock = idleDate = idleSpeedTv = null; idleGauge = null;
        // versión de prueba: simular otra pantalla (p. ej. una ancha de 1920x720 en una tablet)
        int sim = getPackageName().endsWith(".debug") ? prefs.getInt("sim_screen", 0) : 0;
        if (sim > 0) {
            float r = SIM_W[sim] / (float) SIM_H[sim];
            int pw = 0, ph = 0;
            if (W / (float) H > r) { pw = (int) ((W - H * r) / 2); W = (int) (H * r); }
            else { ph = (int) ((H - W / r) / 2); H = (int) (W / r); }
            root.setPadding(pw, ph, pw, ph);
            root.setBackgroundColor(Color.BLACK);
            View bg = new View(this);
            bg.setBackgroundColor(BG);
            root.addView(bg, new FrameLayout.LayoutParams(-1, -1));
        } else {
            root.setPadding(0, 0, 0, 0);
            Bitmap wp = wallpaperBmp(W, H);
            if (wp != null) root.setBackground(new android.graphics.drawable.BitmapDrawable(getResources(), wp));
            else root.setBackgroundColor(BG);
        }
        // Diseño del inicio (Ajustes → Apariencia → Diseño del inicio)
        String dm = prefs.getString("dock_mode", "normal");
        sideDock = "side".equals(dm);
        compactDock = "compact".equals(dm);
        noDock = "none".equals(dm) || !prefs.getBoolean("dock_on", true);   // 2.19 (MIGSGx #12) + 2.24: interruptor «إظهار شريط التطبيقات»
        dockCount = Math.max(4, Math.min(10, prefs.getInt("dock_count", 7)));
        if (dockOverride != null) dockCount = dockOverride.length;   // pruebas: barra forzada por el gancho
        int fs = prefs.getInt("font_size", 1);
        FONT = fs == 0 ? 0.9f : fs == 2 ? 1.12f : fs == 3 ? 1.25f : 1f;
        playerLeft = "left".equals(prefs.getString("player_side", "right"));
        showCar = prefs.getBoolean("show_car", true);
        showMap = true;   // «ocultar el mapa» del PR #35 queda para más adelante
        if (Nav.active != null && !"internal".equals(prefs.getString("nav_app", null))) {
            Nav.stop(this);
            LiveMapView.headingUp = prefs.getBoolean("map_heading", false);
        }
        // 2.18: ocultar el reproductor (el mapa gana espacio), la velocidad y el servicio (carros sin GPS) y el aceite
        showPlayer = prefs.getBoolean("show_player", true);
        carSpeed = prefs.getBoolean("car_speed", true);
        oilHome = carSpeed && prefs.getBoolean("oil_home", true);
        // barra lateral: del lado del reproductor (como siempre) o fija a la izquierda / derecha (2.17, Druids07)
        String rs = prefs.getString("rail_side", "auto");
        railLeft = "left".equals(rs) || (!"right".equals(rs) && playerLeft);
        dockLabels = prefs.getBoolean("dock_labels", true);
        // Lienzo virtual: 1024x600. Con la barra lateral los botones salen de abajo y el lienzo queda más bajo
        // (1128x460): en pantallas bajas y anchas como 1280x480 todo se ve ~30 % más grande.
        // Diseño (2.22, Jorge Morales): Automático = vertical si la pantalla es al menos 20 % más alta que ancha (como
        // siempre). Las pantallas tipo Tesla con barra de clima de fábrica quedan casi cuadradas: ahí se puede forzar.
        boxW = W; boxH = H;
        // 2.22: Automático pasa a vertical desde 1,05·H (antes 1,2): en pantallas un poco más altas que anchas el diseño
        // horizontal queda chico en el medio (Jorge Morales). Quien ya tenía StradaOS con una pantalla así se queda en
        // horizontal (se guarda una sola vez); las instalaciones nuevas arrancan en vertical sin tocar Ajustes.
        if (!prefs.getBoolean("layout_mig_222", false)) {
            SharedPreferences.Editor me = prefs.edit().putBoolean("layout_mig_222", true);
            if (prefs.getBoolean("setup_done", false) && !prefs.contains("layout_mode") && H >= W * 1.05f && H < W * 1.2f)
                me.putString("layout_mode", "horizontal");
            me.apply();
        }
        String lmode = prefs.getString("layout_mode", "auto");
        vertical = "vertical".equals(lmode) ? canVertical(W, H) : !"horizontal".equals(lmode) && H >= W * 1.05f;
        if (vertical) sideDock = false;   // en vertical la barra va abajo (la lateral le quitaría ancho al mapa)
        // Vertical bajo (2.22, Jorge Morales: Tesla con barra de clima, ~768×880): menos de 900 de alto en el lienzo de
        // 720 de ancho. La barra de botones normal se vuelve compacta para que el mapa tenga espacio. Las verticales de
        // siempre (768×1024 = 960, 1080×1920 = 1280) no cambian.
        shortVertical = vertical && H / (W / 720f) < 900;
        if (shortVertical && !noDock) compactDock = true;
        float dw = 1024 + (sideDock ? RAIL + 8 : 0), dh = sideDock ? 460 : 600;
        s = Math.min(W / dw, H / dh);
        if (vertical) buildVerticalMetrics(W, H);
        else {
        // pantallas más anchas que el lienzo (p. ej. 12,3" 1920x720): el mapa del centro se queda con el espacio extra
        ex = Math.max(0f, W / s - dw);
        if (ex < 24) ex = 0;
        // con la barra lateral en pantallas que no son tan bajas (p. ej. 1024x600) las tarjetas crecen hasta llenar
        // el alto, en vez de dejar franjas vacías arriba y abajo
        if (sideDock && H / s > dh + 1) dh = H / s;
        uiS = Math.min(W / 1024f, H / 600f);
        boardH = dh;
        ox = sideDock && railLeft ? RAIL + 8 : 0;   // la barra lateral, por defecto del lado del reproductor (el del conductor)
        // compacta (2.17, Druids07): más baja que antes (500), con menos espacio arriba y abajo
        // دوك الميديا الثابت تحت (56 بكسل) وصف التطبيقات فوقه — الكروت بتفضل بنفس حجمها تقريبًا
        float dpx = getResources().getDisplayMetrics().density;
        dockStrip = Math.max(44f, 56f * dpx / Math.max(0.2f, s));
        if (sideDock || noDock) {
            dockStrip = 0;
            dockTop = sideDock ? dh : 600;
        } else {
            float dockY = dh - 12 - dockStrip;
            dockTop = dockY - 84;
        }
        cardH = sideDock ? dh - 80 : dockTop - 76;
        mapY = rowY = 64;
        mapH = cardH;
        insL = insR = 0;
        }
        if (vertical) dh = boardH;
        layoutColumns();
        getWindow().setBackgroundDrawable(new ColorDrawable(sim > 0 ? Color.BLACK : BG));
        board = new FrameLayout(this);
        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams((int) ((dw + ex) * s), (int) (dh * s));
        blp.gravity = Gravity.CENTER;
        root.addView(board, blp);

        if (!sideDock && !noDock) {
            // franja del dock a todo el ancho (aunque la pantalla no sea 1024x600)
            View dockBg = new View(this);
            dockBg.setBackgroundColor(DOCK);
            FrameLayout.LayoutParams dlp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    (int) (H - ((H - dh * s) / 2 + dockTop * s)) + 1);
            dlp.gravity = Gravity.BOTTOM;
            root.addView(dockBg, 0, dlp);
            dockViews.add(dockBg);
        }

        buildTop();
        buildCarCard();
        buildAaCard();
        buildAudioCard();
        if (!noDock) buildDock();
        if (!showMap) updateNavHud();
        // vertical con solo la tarjeta del vehículo: flota encima del mapa
        if (vertical && showCar && !showPlayer && carCard != null) carCard.bringToFront();

        drawer = null;
        settingsView = null;
        updateClock();
        refreshStates();
        updateStatusIcons();
        showWeather();
        if (settingsCat >= 0) showSettings(settingsCat);
    }

    /**
     * Columnas del inicio: tarjeta del vehículo (300), mapa (lo que sobra) y reproductor (248; 300 si no hay tarjeta
     * del vehículo). «Reproductor a la izquierda» las intercambia para dejarlo del lado del conductor.
     */
    /**
     * Medidas del diseño vertical. Lienzo de 720 de ancho (los textos quedan del mismo tamaño físico que en una
     * pantalla horizontal de 9") y tan alto como la pantalla. Se reparten así, de arriba abajo: barra de arriba (64),
     * mapa (lo que sobra), fila de tarjetas y barra de botones.
     */
    /** El diseño vertical cabe si la pantalla es casi cuadrada o más alta que ancha. */
    private static boolean canVertical(int W, int H) { return H >= W * 0.95f; }
    private int boxW, boxH;
    private boolean shortVertical;

    private void buildVerticalMetrics(int W, int H) {
        s = W / 720f;
        float dh = H / s;
        ex = 720 - 1024;   // negativo: lo que va pegado a la derecha se corre hacia adentro
        uiS = s;
        boardH = dh;
        ox = 0;
        float dockH = noDock ? 0 : compactDock ? 88 : 144;
        dockTop = dh - dockH;
        float avail = dockTop - 12 - 64;   // del borde de arriba del mapa al borde de abajo de las tarjetas
        mapY = 64;
        insL = insR = 0;
        if (!showMap) {
            mapH = 0;
            if (showCar && !showPlayer) {
                cardH = Math.min(440, avail);
                rowY = mapY + (avail - cardH) * 0.5f;
            } else {
                cardH = avail;
                rowY = mapY;
            }
        } else if (showCar && showPlayer && shortVertical) {
            // vertical bajo: tarjetas más bajas para que el mapa quede de un tamaño parecido al de ellas
            cardH = Math.max(330, Math.min(360, avail * 0.5f));
            mapH = avail - cardH - 12;
            rowY = mapY + mapH + 12;
        } else if (showCar && showPlayer) {
            // mapa arriba, y debajo el vehículo y el reproductor lado a lado
            cardH = Math.max(380, Math.min(470, avail * 0.38f));
            if (avail - cardH - 12 < 170) cardH = Math.max(300, avail - 12 - 170);
            mapH = avail - cardH - 12;
            rowY = mapY + mapH + 12;
        } else if (showPlayer) {
            // solo el reproductor: una franja ancha debajo del mapa
            cardH = 156;
            mapH = avail - cardH - 12;
            rowY = mapY + mapH + 12;
        } else if (showCar) {
            // solo el vehículo: el mapa ocupa todo y la tarjeta flota en una esquina de abajo
            mapH = avail;
            cardH = Math.min(380, avail - 24);
            rowY = mapY + mapH - 12 - cardH;
            if (playerLeft) insR = 312; else insL = 312;
        } else {
            mapH = avail;
            cardH = 380;
            rowY = mapY;
        }
    }

    private void layoutColumns() {
        if (!showMap) {
            mapX = 16; mapW = 0;
            if (vertical) {
                if (showCar && showPlayer) {
                    audW = 688 - 300 - 12;
                    carX = playerLeft ? 16 + audW + 12 : 16;
                    audX = playerLeft ? 16 : 16 + 300 + 12;
                } else {
                    audW = 688;
                    audX = 16;
                    carX = (720 - 300) * 0.5f;
                }
                return;
            }
            float content = 1024 + ex;
            float x0 = ox + 16;
            if (showCar && showPlayer) {
                float carW = 300;
                audW = Math.max(248, content - 32 - 12 - carW);
                carX = playerLeft ? x0 + audW + 12 : x0;
                audX = playerLeft ? x0 : x0 + carW + 12;
            } else if (showPlayer) {
                audW = content - 32;
                audX = x0;
                carX = x0;
            } else {
                audW = 248;
                audX = x0;
                carX = x0 + Math.max(0, (content - 32 - 300) * 0.5f);
            }
            return;
        }
        if (vertical) {
            mapX = 16;
            mapW = 688;
            if (showCar && showPlayer) {
                audW = 688 - 300 - 12;
                carX = playerLeft ? 16 + audW + 12 : 16;
                audX = playerLeft ? 16 : 16 + 300 + 12;
            } else {
                audW = 688;
                audX = 16;
                carX = playerLeft ? 16 + 688 - 12 - 300 : 16 + 12;
            }
            return;
        }
        float content = 1024 + ex;
        audW = showCar ? 248 : 300;
        float carW = showCar ? 300 : 0;
        float audSlot = showPlayer ? audW : 0;
        float leftW = playerLeft ? audSlot : carW, rightW = playerLeft ? carW : audSlot;
        float x0 = ox + 16;
        mapX = x0 + (leftW > 0 ? leftW + 12 : 0);
        mapW = content - 32 - leftW - rightW - (leftW > 0 ? 12 : 0) - (rightW > 0 ? 12 : 0);
        float rightX = mapX + mapW + 12;
        carX = playerLeft ? rightX : x0;
        audX = playerLeft ? x0 : rightX;
    }

    private void buildTop() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setBaselineAligned(true);
        timeTv = tv("", 30, TEXT, true);
        dateTv = tv("", 14, MUTED, false);
        dateTv.setPadding((int) (12 * s), 0, 0, 0);
        row.addView(timeTv);
        if (extrasOn() && !vertical) {   // hora grande con brillo y fecha en su caja (dos renglones: fecha y hijri)
            timeTv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 34 * s);
            timeTv.setShadowLayer(8 * s, 0, 0, (RED & 0x00FFFFFF) | 0x99000000);
            chipText(dateTv, "calendar_month", TOP_DATE);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(-2, -2);
            dlp.leftMargin = (int) (12 * s);
            dlp.gravity = Gravity.CENTER_VERTICAL;
            row.setBaselineAligned(false);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.addView(dateTv, dlp);
        } else
        row.addView(dateTv);
        topSpeedTv = null;
        if (!showCar && carSpeed && !prefs.getBoolean("map_gauge", false)) {
            // sin tarjeta del vehículo, la velocidad se muestra aquí
            topSpeedTv = tv("", 15, TEXT, true);
            topSpeedTv.setPadding((int) (16 * s), 0, 0, 0);
            row.addView(topSpeedTv);
        }
        topOilTv = null;
        topIconName = null;
        if (!showCar && oilHome) {
            // …y también el aceite (toca para abrir su menú), para que no se pierda al ocultar la tarjeta
            topOilTv = tv("", 13, TEXT, true);
            topOilTv.setBackground(round(CIRCLE, 12));
            topOilTv.setPadding((int) (10 * s), (int) (4 * s), (int) (12 * s), (int) (4 * s));
            setTopIcon("water_drop");
            topOilTv.setCompoundDrawablePadding((int) (6 * s));
            LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(-2, -2);
            olp.leftMargin = (int) (14 * s);
            row.addView(topOilTv, olp);
            topOilTv.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { badgeMenu(); } });
        }
        tripTv = null;
        if (extrasOn() && !vertical) {
            tripTv = topPill("location_on", TOP_TRIP);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(-2, -2);
            tlp.leftMargin = (int) (14 * s);
            row.addView(tripTv, tlp);
        }
        obdTv = null;
        if (extrasOn() && !vertical && prefs.getBoolean("obd_on", true) && prefs.getString("obd_mac", "").length() > 0) {
            obdTv = topPill("battery_charging_full", TOP_OBD);
            obdTv.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { obdTest(); } });
            LinearLayout.LayoutParams olp2 = new LinearLayout.LayoutParams(-2, -2);
            olp2.leftMargin = (int) (10 * s);
            row.addView(obdTv, olp2);
            obdShow();
        }
        LinearLayout pill = new LinearLayout(this);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        if (extrasOn() && !vertical) {
            pill.setBackground(chip3d(RED, 12 * s));
            pill.setPadding((int) (8 * s), (int) (5 * s), (int) (12 * s), (int) (10 * s));
        } else {
            pill.setBackground(round(CIRCLE, 14));
            pill.setPadding((int) (8 * s), (int) (4 * s), (int) (11 * s), (int) (4 * s));
        }
        FrameLayout pIcBox = new FrameLayout(this);
        pIcBox.setBackground(round(RED, 8));
        topNavIc = new Nav.ManeuverView(this);
        pIcBox.addView(topNavIc, new FrameLayout.LayoutParams(-1, -1));
        pill.addView(pIcBox, new LinearLayout.LayoutParams((int) (22 * s), (int) (22 * s)));
        topNavDistTv = tv("", 13, TEXT, true);
        topNavDistTv.setPadding((int) (7 * s), 0, 0, 0);
        pill.addView(topNavDistTv);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(-2, -2);
        plp.leftMargin = (int) (12 * s);
        plp.gravity = Gravity.CENTER_VERTICAL;
        pill.setVisibility(View.GONE);
        pill.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { openNavMenu(); } });
        topNavPill = pill;
        row.addView(pill, plp);
        // Elsadek Car: toda la barra de arriba es UNA fila (reloj/fecha a la izquierda, clima/prayer/mic a la
        // derecha, con un hueco elástico en medio). Antes eran dos bloques colocados a mano y se montaban.
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        if (extrasOn()) {
            // Give the trailing weather/controls their measured width first. The clock row takes the remainder.
            row.setClipChildren(true);
            row.setClipToPadding(true);
            topBar.addView(row, new LinearLayout.LayoutParams(0, -2, 1f));
        } else {
            topBar.addView(row);
            topBar.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
        }

        LinearLayout right = new LinearLayout(this);
        right.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        weatherBox = new LinearLayout(this);
        weatherBox.setGravity(Gravity.CENTER_VERTICAL);
        weatherIc = icon("cloud", 20);
        weatherBox.addView(weatherIc, new LinearLayout.LayoutParams((int) (20 * s), (int) (20 * s)));
        weatherTv = tv("", 15, TEXT, true);
        weatherTv.setPadding((int) (6 * s), 0, 0, 0);
        if (extrasOn()) {
            weatherTv.setEllipsize(null);
            if (android.os.Build.VERSION.SDK_INT >= 17) weatherTv.setTextDirection(View.TEXT_DIRECTION_LTR);
        }
        weatherBox.addView(weatherTv);
        weatherCityTv = tv("", 13, MUTED, false);
        weatherCityTv.setPadding((int) (6 * s), 0, (int) (10 * s), 0);
        weatherCityTv.setSingleLine(true);
        weatherCityTv.setEllipsize(android.text.TextUtils.TruncateAt.END);
        weatherCityTv.setMaxWidth((int) ((extrasOn() ? (vertical ? 142 : 183) : 104) * s));
        if (extrasOn()) {
            weatherCityTv.setSingleLine(false);
            weatherCityTv.setHorizontallyScrolling(false);
            weatherCityTv.setMaxLines(2);
            weatherCityTv.setIncludeFontPadding(true);
        }
        weatherBox.addView(weatherCityTv);
        View sep = new View(this);
        sep.setBackgroundColor(BTN);
        weatherBox.addView(sep, new LinearLayout.LayoutParams(Math.max(1, (int) s), (int) (18 * s)));
        if (!showCar || vertical) sep.setVisibility(View.GONE);   // sin saludo, sin separador
        if (vertical) {
            // en vertical no caben la ciudad ni el saludo: quedan la hora, la fecha corta, el clima y los íconos
            if (!extrasOn()) weatherCityTv.setVisibility(View.GONE);
            if (!showCar) dateTv.setVisibility(View.GONE);
        }
        if (extrasOn() && !vertical) {   // el clima también en su caja 3D, con letra más grande
            weatherBox.setBackground(chip3d(TOP_WEATHER, 12 * s));
            weatherBox.setPadding((int) (10 * s), (int) (5 * s), (int) (4 * s), (int) (10 * s));
            weatherTv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 18 * s);
            if (!LIGHT) weatherTv.setShadowLayer(3 * s, 0, 1.2f * s, 0xAA000000);
            weatherTv.setTextColor(LIGHT ? 0xFF05070C : Color.WHITE);
            weatherCityTv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 13.5f * s);
            weatherCityTv.setTextColor(LIGHT ? 0xFF2E3748 : 0xFFCFDCFF);
            weatherCityTv.setTypeface(Typeface.DEFAULT_BOLD);
            weatherIc.setColorFilter(LIGHT ? CyberDash.mixc(TOP_WEATHER, 0xFF000000, 0.35f) : TOP_WEATHER);
            ViewGroup.LayoutParams wl = weatherIc.getLayoutParams();
            wl.width = wl.height = (int) (24 * s);
            sep.setVisibility(View.GONE);
        }
        weatherBox.setVisibility(View.GONE);
        weatherBox.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { showWeatherDetail(); } });
        updIcon = null;
        if (extrasOn()) {   // hay versión nueva: círculo amarillo → descargar → instalar
            FrameLayout ub = big3dCircle("system_update", 34, 0xFFFFC21A, 0xFF3A2A00);
            if (android.os.Build.VERSION.SDK_INT >= 21) ub.setElevation(4 * s);
            LinearLayout.LayoutParams ulp = new LinearLayout.LayoutParams((int) (34 * s), (int) (34 * s));
            ulp.rightMargin = (int) (10 * s);
            right.addView(ub, ulp);
            ub.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { updIconTap(); } });
            updIcon = ub;
            showUpdIcon();
        }
        // Íconos de Wi-Fi y Bluetooth (2.17, Reinaldo y Daniel): ver si están activos sin abrir los ajustes
        wifiIc = null;
        btIc = null;
        if (prefs.getBoolean("status_icons", true)) {
            LinearLayout st = new LinearLayout(this);
            st.setGravity(Gravity.CENTER_VERTICAL);
            st.setPadding(0, 0, (int) (8 * s), 0);
            wifiIc = statusIcon(st, "wifi", new Runnable() { public void run() { toggleWifi(); } },
                new Runnable() { public void run() { openSettingsPage(Settings.ACTION_WIFI_SETTINGS, new Runnable() { public void run() { openSystemSettings(); } }); } });
            btIc = statusIcon(st, "bluetooth", new Runnable() { public void run() { toggleBt(); } },
                new Runnable() { public void run() {
                    if (clwBt) openSlot(1);
                    else openSettingsPage(Settings.ACTION_BLUETOOTH_SETTINGS, new Runnable() { public void run() { openSlot(1); } });
                } });
            right.addView(st);
        }
        prayerTv = null;
        if (extrasOn()) {
            TextView mic = tv("🎤", 15, TEXT, false);
            mic.setGravity(Gravity.CENTER);
            if (!vertical) {
                mic.setBackground(chip3d(RED, 14 * s));
                mic.setTextSize(TypedValue.COMPLEX_UNIT_PX, 18 * s);
                mic.setPadding((int) (12 * s), (int) (4 * s), (int) (12 * s), (int) (9 * s));
            } else {
                mic.setBackground(round(RED, 14));
                mic.setPadding((int) (10 * s), (int) (3 * s), (int) (10 * s), (int) (3 * s));
            }
            mic.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { listenCommand(); } });
            LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(-2, -2);
            mlp.rightMargin = (int) (10 * s);
            right.addView(mic, mlp);
            prayerTv = topPill("nights_stay", TOP_PRAY);
            LinearLayout.LayoutParams qlp = new LinearLayout.LayoutParams(-2, -2);
            qlp.rightMargin = (int) (12 * s);
            right.addView(prayerTv, qlp);
        }
        right.addView(weatherBox);
        greetTv = tv("", 15, SOFT, false);
        greetTv.setPadding((int) (14 * s), 0, 0, 0);
        right.addView(greetTv);
        // sin la tarjeta del vehículo, la velocidad y el aceite ocupan la barra de arriba: el saludo se oculta
        if (!showCar || vertical || prayerTv != null) greetTv.setVisibility(View.GONE);
        topBar.addView(right, new LinearLayout.LayoutParams(-2, -2));
        // Reserve a physical gap before the first separately placed icon, also when the dock is hidden.
        float topW = (noDock ? 914 : 964) + ex - 24 - 12;
        if (extrasOn()) place(board, topBar, ox + 24, 5, topW, 56);
        else place(board, topBar, ox + 24, 8, vertical ? 552 : 916 + ex, 54);
        if (noDock) {
            View appsBtn = circleIcon("apps", 40, 22, CIRCLE);
            place(board, appsBtn, ox + 914 + ex, 12, 40, 40);
            appsBtn.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { openDrawer(); } });
        }
        View gear = circleIcon("settings", 40, 22, CIRCLE);
        place(board, gear, ox + 964 + ex, 12, 40, 40);
        // 2.24: botón para volver a la pantalla de inicio nueva (rejilla + velocímetro + tarjetas)
        View homeBtn = circleIcon("apps", 40, 22, CIRCLE);
        place(board, homeBtn, ox + 920 + ex, 12, 40, 40);
        homeBtn.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { showAppsScreen(); } });
        gear.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { openSettings(); }
        });
        greetTv.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { openSettings(); }
        });
    }

    private ImageView statusIcon(LinearLayout parent, String name, final Runnable tap, final Runnable hold) {
        FrameLayout f = new FrameLayout(this);
        ImageView iv = icon(name, 20);
        iv.setTag(name);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams((int) (20 * s), (int) (20 * s));
        lp.gravity = Gravity.CENTER;
        f.addView(iv, lp);
        parent.addView(f, new LinearLayout.LayoutParams((int) (36 * s), (int) (32 * s)));
        f.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { tap.run(); } });
        f.setOnLongClickListener(new View.OnLongClickListener() { public boolean onLongClick(View v) { hold.run(); return true; } });
        return iv;
    }

    private void setStatusIcon(ImageView iv, int state, String on, String off, String connected) {
        View box = (View) iv.getParent();
        if (state < 0) { box.setVisibility(View.GONE); return; }
        box.setVisibility(View.VISIBLE);
        String name = state == 0 ? off : state == 2 ? connected : on;
        if (!name.equals(iv.getTag())) {
            iv.setImageBitmap(asset("ic/" + name + ".png"));
            iv.setTag(name);
        }
        iv.setAlpha(state == 2 ? 1f : 0.45f);
    }

    /** Arriba: Wi-Fi y Bluetooth (atenuado = encendido sin conexión; tachado = apagado). */
    private void updateStatusIcons() {
        if (wifiIc != null) setStatusIcon(wifiIc, wifiState(), "wifi", "wifi_off", "wifi");
        if (btIc != null) setStatusIcon(btIc, btState(), "bluetooth", "bluetooth_disabled", "bluetooth_connected");
    }

    private final Runnable statusRefresh = new Runnable() { public void run() { updateStatusIcons(); } };

    private android.net.wifi.WifiManager wifiMgr() {
        try { return (android.net.wifi.WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE); }
        catch (Throwable e) { return null; }
    }

    /** -1 sin Wi-Fi, 0 apagado, 1 encendido sin conexión, 2 conectado. */
    private int wifiState() {
        try {
            android.net.wifi.WifiManager wm = wifiMgr();
            if (wm == null) return -1;
            if (!wm.isWifiEnabled()) return 0;
            android.net.ConnectivityManager cm = (android.net.ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            android.net.NetworkInfo ni = cm != null ? cm.getNetworkInfo(android.net.ConnectivityManager.TYPE_WIFI) : null;
            return ni != null && ni.isConnected() ? 2 : 1;
        } catch (Throwable e) { return -1; }
    }

    /**
     * -1 sin Bluetooth, 0 apagado, 1 encendido sin celular, 2 celular conectado. En pantallas Clinkway el Bluetooth es
     * un módulo aparte de Android: el estado sale de su servicio (nunca «apagado»).
     */
    private int btState() {
        try {
            if (clwBt) {
                Boolean a = bt != null ? bt.a2dp() : null;
                return a != null && a ? 2 : 1;
            }
            android.bluetooth.BluetoothAdapter ad = android.bluetooth.BluetoothAdapter.getDefaultAdapter();
            if (ad == null) return -1;
            if (!ad.isEnabled()) return 0;
            for (int p : new int[]{2 /* A2DP */, 1 /* HEADSET */, 11 /* A2DP_SINK */, 16 /* HEADSET_CLIENT */}) {
                try { if (ad.getProfileConnectionState(p) == android.bluetooth.BluetoothProfile.STATE_CONNECTED) return 2; }
                catch (Throwable ignored) { }
            }
            return 1;
        } catch (Throwable e) { return -1; }
    }

    private void toggleWifi() {
        final android.net.wifi.WifiManager wm = wifiMgr();
        if (wm == null) return;
        final boolean on = wm.isWifiEnabled();
        if (on && wifiState() == 2) {
            new TB(this, dlg()).setTitle("¿Apagar el Wi-Fi?")
                .setMessage("La pantalla se queda sin internet (mapa en vivo, clima y actualizaciones).")
                .setPositiveButton("Apagar", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) { setWifi(wm, false); } })
                .setNegativeButton("Cancelar", null).show();
        } else setWifi(wm, !on);
    }

    private void setWifi(android.net.wifi.WifiManager wm, boolean v) {
        boolean ok = false;
        try { ok = wm.setWifiEnabled(v); } catch (Throwable ignored) { }
        if (!ok) {
            toast("Esta pantalla no deja cambiar el Wi-Fi desde otra app: abre sus ajustes");
            openSettingsPage(Settings.ACTION_WIFI_SETTINGS, new Runnable() { public void run() { openSystemSettings(); } });
        } else toast(v ? "Encendiendo el Wi-Fi…" : "Wi-Fi apagado");
        h.postDelayed(statusRefresh, 800);
        h.postDelayed(statusRefresh, 3000);
    }

    private void toggleBt() {
        if (clwBt) { openSlot(1); return; }
        final android.bluetooth.BluetoothAdapter ad;
        try { ad = android.bluetooth.BluetoothAdapter.getDefaultAdapter(); } catch (Throwable e) { return; }
        if (ad == null) return;
        final boolean on = ad.isEnabled();
        if (on && btState() == 2) {
            new TB(this, dlg()).setTitle("¿Apagar el Bluetooth?")
                .setMessage("Se desconecta el celular (música y llamadas).")
                .setPositiveButton("Apagar", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) { setBt(ad, false); } })
                .setNegativeButton("Cancelar", null).show();
        } else setBt(ad, !on);
    }

    private void setBt(android.bluetooth.BluetoothAdapter ad, boolean v) {
        boolean ok = false;
        try { ok = v ? ad.enable() : ad.disable(); } catch (Throwable ignored) { }
        if (!ok) {
            toast("Esta pantalla no deja cambiar el Bluetooth desde otra app: abre sus ajustes");
            openSettingsPage(Settings.ACTION_BLUETOOTH_SETTINGS, new Runnable() { public void run() { openSlot(1); } });
        } else toast(v ? "Encendiendo el Bluetooth…" : "Bluetooth apagado");
        h.postDelayed(statusRefresh, 800);
        h.postDelayed(statusRefresh, 3000);
    }

    /**
     * Abre una pantalla de los Ajustes de Android (Wi-Fi, Bluetooth). En Android 10+, si el launcher de fábrica no
     * muestra los Ajustes de Android, no se abren (lección de la TS10: quedaba todo en negro) y se usa la alternativa.
     */
    private void openSettingsPage(String action, Runnable fallback) {
        if (SDK >= 29) {
            boolean aospVisible = false;
            for (ResolveInfo r : apps) if ("com.android.settings".equals(r.activityInfo.packageName)) { aospVisible = true; break; }
            if (!aospVisible) { fallback.run(); return; }
        }
        try { startActivity(new Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
        catch (Throwable e) { fallback.run(); }
    }

    /** شعار العربية فوق كارت العربية: صورة من عند المستخدم، أو اسم الماركة في شارة. null = مخفي. */
    private View carBadge() {
        String mode = prefs.getString("car_logo", "text");
        if ("none".equals(mode)) return null;
        if ("img".equals(mode)) {
            Bitmap lg = null;
            try { lg = BitmapFactory.decodeFile(new File(getFilesDir(), "car_logo.png").getAbsolutePath()); } catch (Throwable ignored) { }
            if (lg != null) {
                ImageView iv = new ImageView(this);
                iv.setImageBitmap(lg);
                iv.setScaleType(ImageView.ScaleType.FIT_START);
                return iv;
            }
        }
        String brand = prefs.getString("car_brand", "NISSAN").trim();
        if (brand.length() == 0) return null;
        TextView t = tv(brand.toUpperCase(java.util.Locale.US), 12, Color.WHITE, true);
        if (android.os.Build.VERSION.SDK_INT >= 21) t.setLetterSpacing(0.2f);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFF2A2F3A, 0xFF0E1015});
        g.setCornerRadius(8 * s);
        g.setStroke(Math.max(1, (int) (1.5f * s)), RED);
        t.setBackground(g);
        t.setPadding((int) (10 * s), (int) (5 * s), (int) (10 * s), (int) (5 * s));
        return t;
    }

    private void carLogoMenu() {
        new TB(this, dlg()).setTitle("شعار العربية")
            .setItems(new String[]{"اسم الماركة: " + prefs.getString("car_brand", "NISSAN"), "صورة الشعار من عندك", "اخفي الشعار"}, new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    if (w == 0) {
                        prefs.edit().putString("car_logo", "text").apply();
                        edit("car_brand", "اسم الماركة (مثلًا NISSAN)", "NISSAN").run();
                    } else if (w == 1) pickImage(REQ_LOGO);
                    else { prefs.edit().putString("car_logo", "none").apply(); rebuild(); }
                }
            }).show();
    }

    private void buildCarCard() {
        final FrameLayout card = card(carX, rowY, 300, cardH, CARD);
        carCard = card;
        // barra de abajo compacta: la foto crece y la velocidad baja; sin velocidad (carros sin GPS) la foto llena el resto
        // 2.20: velocímetro analógico o mixto: el recuadro de la velocidad crece 70 y la foto se achica lo mismo
        final int speedo = carSpeed ? prefs.getInt("speedo", 0) : 0;
        // 2.20.1: el velocímetro analógico ocupa todo el ancho y el mantenimiento va debajo, dentro del arco
        // el recuadro y la foto quedan del tamaño de la 2.20; adentro, velocímetro centrado y barrita de mantenimiento abajo
        final float gx = speedo > 0 ? 70 : 0;
        final float dy = cardH - 380 + (carSpeed ? 0 : 130) - gx;
        carTv = tv(prefs.getString("car_name", "Mi vehículo"), 20, TEXT, true);
        // عداد العربية جانب كلمة الماركة: بيتحرك مع المسافة (GPS، ولما يغيب الـGPS من سرعة القطعة)
        odoHead = extrasOn() ? new OdoView(this, s) : null;
        View badge = extrasOn() ? carBadge() : null;
        if (badge instanceof TextView) {   // la marca ya está en la chapa: no repetirla en el nombre («NISSAN  Nissan»)
            String brand = prefs.getString("car_brand", "NISSAN").trim(), nm = carTv.getText().toString().trim();
            if (brand.length() > 0 && nm.toLowerCase(java.util.Locale.US).startsWith(brand.toLowerCase(java.util.Locale.US)))
                carTv.setText(nm.substring(brand.length()).trim());
        }
        if (badge != null) {
            place(card, carTv, 120, 16, 160, 26);
            if (badge instanceof ImageView) place(card, badge, 18, 10, 96, 36);
            else placeWrap(card, badge, 18, 14);
            badge.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { carLogoMenu(); } });
        } else place(card, carTv, 20, 16, 260, 26);
        // العداد بين شعار الماركة واسم العربية (الاسم في العربية بيتحاذى يمين، فالمساحة دي فاضية)
        if (odoHead != null) {
            place(card, odoHead, 96, 13, 186, 30);
            carTv.setVisibility(View.GONE);   // الشيب واخد مكان الاسم في الهيدر
        }
        TextView chip = tv(prefs.getString("car_tag", ""), 11, Color.WHITE, true);
        chipTv = chip;
        chip.setPadding((int) (8 * s), (int) (3 * s), (int) (8 * s), (int) (3 * s));
        chip.setBackground(round(RED, 8));
        chip.setVisibility(prefs.getString("car_tag", "").trim().length() == 0 ? View.GONE : View.VISIBLE);
        placeWrap(card, chip, 20, 46);

        Bitmap photo = CarPhoto.load(this);
        boolean odoSlot = extrasOn() && !"photo".equals(prefs.getString("car_slot", "odo"));
        odoBigTv = null;
        if (odoSlot) {
            buildOdoPanel(card, 18, 78, 264, 160 + dy);
        } else if (photo != null) {
            ImageView car = new ImageView(this);
            // 2.18: una foto con fondo (sin recortar) llena el recuadro con esquinas redondas; la recortada, como siempre
            boolean cutout = false;
            try { cutout = CarPhoto.hasTransparency(photo); } catch (Throwable ignored) { }
            if (cutout) car.setImageBitmap(photo);
            else car.setImageBitmap(CarPhoto.cardCrop(photo, (int) (264 * s), (int) ((160 + dy) * s), 16 * s));
            car.setScaleType(ImageView.ScaleType.FIT_CENTER);
            place(card, car, 18, 78, 264, 160 + dy);
            car.setOnLongClickListener(new View.OnLongClickListener() {
                public boolean onLongClick(View v) { photoMenu(); return true; }
            });
        } else {
            LinearLayout ph = new LinearLayout(this);
            ph.setOrientation(LinearLayout.VERTICAL);
            ph.setGravity(Gravity.CENTER);
            ph.setBackground(round(INNER, 16));
            ImageView ic = icon("directions_car", 72);
            ic.setAlpha(0.35f);
            ph.addView(ic, new LinearLayout.LayoutParams((int) (72 * s), (int) (72 * s)));
            TextView t = tv("Toca para poner la foto de tu vehículo", 12, MUTED, false);
            t.setSingleLine(false);   // con fuentes anchas (Samsung) se salía por la izquierda
            t.setMaxLines(2);
            t.setGravity(Gravity.CENTER);
            t.setPadding((int) (12 * s), (int) (6 * s), (int) (12 * s), 0);
            ph.addView(t, new LinearLayout.LayoutParams(-1, -2));
            if (152 + dy < 110) t.setVisibility(View.GONE);   // con el velocímetro analógico el recuadro es bajo
            place(card, ph, 18, 82, 264, 152 + dy);
            ph.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { pickPhoto(); }
            });
        }

        FrameLayout box = new FrameLayout(this);
        box.setBackground(round(INNER, 16));
        place(card, box, 12, 250 + dy, 276, 118 + gx);
        if (!carSpeed) box.setVisibility(View.GONE);   // se arma igual: setGps y el kilometraje siguen funcionando

        LinearLayout lbl = new LinearLayout(this);
        lbl.setGravity(Gravity.CENTER_VERTICAL);
        ImageView sp = icon("speed", 16);
        sp.setAlpha(0.6f);
        lbl.addView(sp, new LinearLayout.LayoutParams((int) (16 * s), (int) (16 * s)));
        TextView vl = tv("Velocidad", 13, MUTED, false);
        vl.setPadding((int) (6 * s), 0, 0, 0);
        lbl.addView(vl);
        placeWrap(box, lbl, 16, 12);

        LinearLayout g = new LinearLayout(this);
        g.setGravity(Gravity.CENTER_VERTICAL);
        gpsDot = new View(this);
        gpsDot.setBackground(round(MUTED, 4));
        g.addView(gpsDot, new LinearLayout.LayoutParams((int) (8 * s), (int) (8 * s)));
        gpsTv = tv("GPS", 11, MUTED, false);
        gpsTv.setPadding((int) (6 * s), 0, 0, 0);
        g.addView(gpsTv);
        g.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        place(box, g, 120, 12, 140, 18);

        LinearLayout sv = new LinearLayout(this);
        sv.setBaselineAligned(true);
        speedTv = tv("0", 56, TEXT, true);
        TextView kmh = tv(useMph() ? "mph" : "km/h", 15, MUTED, false);
        kmh.setPadding((int) (8 * s), 0, 0, 0);
        sv.addView(speedTv);
        sv.addView(kmh);
        placeWrap(box, sv, 16, 34);
        carGauge = null;
        if (speedo > 0) {
            lbl.setVisibility(View.GONE);
            sv.setVisibility(View.GONE);
            carGauge = new Gauge(this, s);
            carGauge.setColors(RED, TEXT, SOFT);
            carGauge.setUnit(useMph());
            carGauge.setNumber(speedo == 2);
            // Velocímetro centrado, lo más grande que quepa; debajo (afuera del velocímetro) la barrita del mantenimiento
            float bh = 118 + gx, barH = 32, gaugeH = oilHome ? bh - barH - 8 : bh - 6;
            carGauge.setCompact(true);
            place(box, carGauge, 4, 3, 268, gaugeH);
            g.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
            gpsTv.setTextSize(TypedValue.COMPLEX_UNIT_PX, gpsTv.getTextSize() * 10f / 11f);
            box.removeView(g);   // ya estaba puesto: se vuelve a poner en la esquina de arriba a la derecha, fuera del aro
            place(box, g, 178, 4, 90, 16);
            if (oilHome) buildOilStrip(box, 10, bh - barH - 6, 256, barH);
        }
        if (oilHome && speedo == 0) buildOilBadge(box, 0, 0);
        if (!oilHome) { oilValTv = null; oilBar = null; oilBarBg = null; oilLblTv = null; oilIc = null; }
        // Elsadek Car: tablero cyber encima de todo el cuerpo de la tarjeta (lo de abajo se sigue actualizando igual)
        cyberDash = null;
        if (extrasOn() && carSpeed && prefs.getBoolean("cyber_dash", true)) {
            cyberDash = new CyberDash(this, s);
            cyberDash.setUnit(useMph());
            // caja del aceite: un toque da el cambio por hecho (con confirmación), mantener pulsado abre los ajustes
            cyberDash.setOilTap(new CyberDash.OilTap() { public void onOil(boolean longPress) {
                if (longPress || !oilOn()) oilMenu(); else oilReset();   // 2.23.0.121: sin configurar, el toque abre los ajustes del aceite
            }});
            place(card, cyberDash, 10, 58, 280, cardH - 68);
            cyberDash.setOnLongClickListener(new View.OnLongClickListener() { public boolean onLongClick(View v) {
                new TB(Main.this, dlg()).setTitle("Tablero cyber")
                    .setItems(new String[]{I18n.t("Volver a la tarjeta normal"), I18n.t("Corregir la velocidad")}, new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface d, int w) {
                            if (w == 0) { prefs.edit().putBoolean("cyber_dash", false).apply(); rebuild(); }
                            else speedCalib();
                        }}).show();
                return true; }});
            updateCyber();
        }
        // Oculta: se arma igual (la velocidad y el aceite siguen actualizándose sin fallar) pero no se muestra.
        if (!showCar) board.removeView(card);
        setGps(false, 0);
    }

    // ───────────────────────── recordatorio de cambio de aceite ─────────────────────────
    // StradaOS no puede leer el odómetro del tablero, así que lo estima: el usuario escribe el kilometraje una vez
    // y StradaOS le suma la distancia recorrida que mide el GPS. Todo se guarda en km; se muestra en km o millas.

    private CyberDash cyberDash;

    /** Viaje, aceite y lo de la pieza OBD en el tablero cyber. */
    private long cyberDemoUntil;

    private void updateCyber() {
        if (cyberDash == null || SystemClock.elapsedRealtime() < cyberDemoUntil) return;
        long st = Extras.tripStartMs(prefs);
        if (st > 0) {
            long sec = Math.max(0, (System.currentTimeMillis() - st) / 1000);
            cyberDash.setTrip(true, String.format(java.util.Locale.US, "%d:%02d", sec / 3600, (sec / 60) % 60),
                String.format(java.util.Locale.US, "%.1f", toUnit(Extras.tripKm(prefs))));
        } else cyberDash.setTrip(false, "", "");
        if (oilOn() && prefs.contains("odo_base_km")) {
            float every = Math.max(1, prefs.getFloat("oil_interval_km", 5000)), left = oilNextKm() - odoKm(), fr = 1 - left / every;
            boolean due = Math.round(toUnit(left)) <= 0;
            float warnLeft = every - oilWarnKm();        // p. ej. 500 km antes del cambio se pone naranja
            cyberDash.setOil(Math.max(0, Math.min(1, fr)), I18n.t("Aceite"),
                due ? I18n.t("¡Cambiar!") : I18n.integer(Math.round(toUnit(left))),
                fr >= 1 ? CyberDash.HOT : left <= warnLeft ? CyberDash.WARN : CyberDash.GOLD);
        } else cyberDash.setOil(0f, I18n.t("Aceite"), I18n.t("Configurar"), CyberDash.GOLD);   // 2.23.0.121: la caja del aceite está siempre; sin configurar dice «اضبط»
        cyberDash.setObd(Obd.connected, Obd.rpm, Obd.coolant, Obd.volt, Obd.load);
        obdTileMsgs();
        fuelLearn();
        cyberDash.setRange(fuelRangeKm());
    }

    /**
     * Aprende el consumo real de la gasolina: cuántos km hace el carro por cada punto que baja el depósito
     * (PID 012F). No hace falta saber la capacidad del tanque: se cancela en la cuenta de la autonomía.
     * Solo cuenta bajadas normales (ni recargas ni saltos raros).
     */
    private void fuelLearn() {
        int f = Obd.fuel;
        if (!Obd.connected || f < 0 || f > 100) return;
        float km = odoKm();
        if (km <= 0) return;
        float lastKm = prefs.getFloat("fuel_last_km", -1);
        int lastPct = prefs.getInt("fuel_last_pct", -1);
        boolean moved = lastPct != f || lastKm < 0 || Math.abs(km - lastKm) > 0.02f;
        if (!moved) return;
        if (lastPct >= 0 && lastKm > 0 && km > lastKm) {
            int d = lastPct - f;
            float dkm = km - lastKm;
            if (d > 0 && d <= 20 && dkm > 0.05f && dkm < 60) {   // bajada normal en un tramo corto
                float lk = Math.min(8000, prefs.getFloat("fuel_learn_km", 0) + dkm);
                float ld = Math.min(30, prefs.getFloat("fuel_learn_drop", 0) + d / 100f);
                prefs.edit().putFloat("fuel_learn_km", lk).putFloat("fuel_learn_drop", ld).apply();
            }
        }
        prefs.edit().putInt("fuel_last_pct", f).putFloat("fuel_last_km", km).apply();
    }

    /** Autonomía estimada en km con lo aprendido; negativo = todavía no hay datos suficientes para mostrarla. */
    private float fuelRangeKm() {
        int f = Obd.fuel;
        if (!Obd.connected || f < 0) return -1;
        float km = prefs.getFloat("fuel_learn_km", 0), drop = prefs.getFloat("fuel_learn_drop", 0);
        if (drop < 0.03f || km < 20) return -1;   // menos de 3 puntos de depósito o menos de 20 km: mejor no enseñar nada
        return (f / 100f) * km / drop;
    }

    /**
     * Por qué falta una caja del tablero, para cada una por separado: sin pieza elegida, conectando,
     * lectura que la pieza no da, o lectura que la pieza da pero el carro no contesta.
     * Vacío = hay número (o la edición no lleva extras).
     */
    private String obdTileMsg(int pid) {
        if (!extrasOn() || !prefs.getBoolean("obd_on", true)) return "";
        if (prefs.getString("obd_mac", "").length() == 0) return I18n.t("Sin conectar");
        if (!Obd.connected) {
            // antes se quedaba en «بيتصل…» para siempre aunque la conexión fallara; ahora dice el motivo
            String st = Obd.status == null ? "" : Obd.status;
            if (st.indexOf("بلوتوث") >= 0) return I18n.t("El bluetooth está apagado");
            long down = obdDownSince == 0 ? 0 : SystemClock.elapsedRealtime() - obdDownSince;
            if (down > 20000) return I18n.t("Sin conectar");
            return I18n.t("Conectando…");
        }
        int st = Obd.state(pid);
        if (st == ObdProto.OK) return "";
        // الموتور مطفي: القطعة بترد «مفيش رد» على اللفات، والصفر هو القراية الصح مش رسالة غياب
        if (pid == ObdProto.P_RPM && st == ObdProto.NO_DATA) return "";
        if (pid == ObdProto.P_VOLT && Float.isNaN(Obd.volt)) return I18n.t("Sin dato");
        if (st == ObdProto.UNSUPPORTED) return I18n.t("No soportado");
        // الصني مابتديش مستوى الوقود ولا معدل الصرف على الـOBD: نقولها صريحة بدل «مفيش قراية» الغامضة
        if (pid == ObdProto.P_FUEL) return I18n.t("El carro no da gasolina");
        return I18n.t("Sin dato");
    }

    /** Las tres frases de las cajas del tablero (rpm, temperatura, gasolina). */
    private void obdTileMsgs() {
        if (cyberDash == null) return;
        cyberDash.setObdMsg(obdTileMsg(ObdProto.P_RPM), obdTileMsg(ObdProto.P_COOLANT),
            obdTileMsg(ObdProto.P_VOLT), obdTileMsg(ObdProto.P_LOAD));
    }

    private TextView oilValTv, oilLblTv;
    private ImageView oilIc;
    private View oilBar, oilBarBg;
    private Location odoLast;
    private float odoPending;
    private long odoSavedAt;
    private long odoFixAt;      // آخر قراية GPS اتقبلت في العداد
    private long odoObdAt;      // آخر مرة حسبنا مسافة من سرعة القطعة
    private OdoView odoHead;      // عداد العربية (3D) جانب كلمة الماركة

    /**
     * مسافة من سرعة القطعة لما الـGPS يغيب (نفق، ساتر، أو مفيش قمر): بنجمع السرعة × الزمن.
     * لو الـGPS شغال في آخر ١٠ ثواني مابنحسبش منها خالص عشان المسافة ماتتحسبش مرتين.
     */
    private void odoObdStep() {
        long now = SystemClock.elapsedRealtime();
        if (odoObdAt == 0) { odoObdAt = now; return; }
        long dt = now - odoObdAt;
        odoObdAt = now;
        if (dt <= 0 || dt > 8000) return;
        if (!odoNeeded()) return;
        if (odoFixAt > 0 && now - odoFixAt < 10000) return;
        if (!Obd.connected || Obd.speed < 3) return;
        odoPending += Obd.speed / 3.6f * (dt / 1000f);
        if (odoPending >= 200 || now - odoSavedAt > 60000) {
            prefs.edit().putFloat("odo_gps_m", prefs.getFloat("odo_gps_m", 0) + odoPending).apply();
            odoPending = 0;
            odoSavedAt = now;
            updateOilBadge();
        }
    }

    /** العداد الصغير اللي جانب كلمة الماركة. */
    private void updateOdoHead() {
        if (odoHead == null) return;
        odoHead.setValue(Math.round(toUnit(odoKm() + odoPending / 1000f)));
    }

    private float odoKm() { return prefs.getFloat("odo_base_km", 0) + prefs.getFloat("odo_gps_m", 0) / 1000f; }
    private boolean oilOn() { return prefs.getBoolean("oil_on", false); }
    /** Kilómetros recorridos a los que avisa: 500 km antes del cambio si nadie lo ha cambiado. */
    private float oilWarnKm() {
        float iv = Math.max(1, prefs.getFloat("oil_interval_km", 5000));
        return prefs.contains("oil_warn_km") ? prefs.getFloat("oil_warn_km", iv) : Math.max(0, iv - 500);
    }
    private float oilNextKm() { return prefs.getFloat("oil_last_km", 0) + prefs.getFloat("oil_interval_km", 5000); }
    private float toUnit(float km) { return useMph() ? km * 0.621371f : km; }
    private float fromUnit(float v) { return useMph() ? v / 0.621371f : v; }
    private String unit() { return useMph() ? "mi" : "km"; }
    private String fmtDist(float km) {
        return I18n.integer(Math.round(toUnit(km))) + " " + I18n.t(unit());
    }

    /** العربية وقفت: مكان الركنة يتسجل ويتبعت لـ «سجل العربية» على طول. */
    private final Runnable parkCheck = new Runnable() { public void run() {
        try {
            if (extrasOn() && Extras.parkNow(prefs)) Extras.sync(Main.this, prefs, getString(R.string.sync_db));
        } catch (Throwable ignored) { }
    }};

    /** Distancia medida por el GPS (también con StradaOS detrás de otras apps). */
    private final LocationListener odoListener = new LocationListener() {
        public void onLocationChanged(Location l) {
            if (extrasOn()) try {
                lastFixLoc = l;
                long wall = System.currentTimeMillis();
                if (lastFixWall > 0 && wall - lastFixWall > 10 * 60000L) carStarted("gps");
                lastFixWall = wall;
                boolean idleBefore = prefs.getLong("trip_t", 0) == 0 && Extras.tripStartMs(prefs) == 0;
                if (l.hasSpeed() && l.getSpeed() > 3f) {   // ماشية (> 11 كم/س)
                    long lm = prefs.getLong("last_move", 0);
                    if (lm > 0 && wall - lm > greetGap()) carStarted("movimiento");
                    if (wall - lm > 30000) prefs.edit().putLong("last_move", wall).apply();
                }
                Extras.tripStep(prefs, l); Extras.posStep(prefs, l); safetyStep(l); radarStep(l, Obd.connected && Obd.speed >= 0 ? Obd.speed : l.hasSpeed() ? l.getSpeed() * 3.6f : 0);
                h.removeCallbacks(parkCheck);
                h.postDelayed(parkCheck, 70000);   // دقيقة من غير قراية جديدة (الـ GPS بيسكت والعربية واقفة) = ركنت
                if (idleBefore && Extras.tripStartMs(prefs) > 0) {   // رحلة جديدة بدأت (بعد وقفة 20 دقيقة): أضمن علامة
                    Extras.diag(prefs, "رحلة جديدة بدأت");
                    carStarted("rihla");
                    prefs.edit().putInt("odo_view", 1).apply();   // المربع يقلب على عداد الرحلة
                }
                Extras.sync(Main.this, prefs, getString(R.string.sync_db));   // كمان والشاشة ورا تطبيق تاني
            } catch (Throwable ignored) { }
            try { odoStep(l); } catch (Throwable ignored) { }
        }
        public void onStatusChanged(String p, int st, Bundle e) { }
        public void onProviderEnabled(String p) { }
        public void onProviderDisabled(String p) { }
    };

    private void odoStep(Location l) {
        if (l == null) return;
        if (!odoNeeded()) return;
        if (l.hasAccuracy() && l.getAccuracy() > 40) return;
        if (odoLast == null) { odoLast = l; return; }
        float d = odoLast.distanceTo(l);
        float dt = Math.max(1, (l.getTime() - odoLast.getTime()) / 1000f);
        if (d < 20) return;                                 // ruido del GPS con el carro quieto
        if (d / dt > 70) { odoLast = l; return; }           // salto imposible (> 250 km/h): se descarta
        odoLast = l;
        odoPending += d;
        odoFixAt = SystemClock.elapsedRealtime();
        long now = SystemClock.elapsedRealtime();
        if (odoPending >= 200 || now - odoSavedAt > 60000) {
            prefs.edit().putFloat("odo_gps_m", prefs.getFloat("odo_gps_m", 0) + odoPending).apply();
            odoPending = 0;
            odoSavedAt = now;
            updateOilBadge();
        }
    }

    private boolean odoRunning;

    /** Solo escucha el GPS en segundo plano si el recordatorio está activo. */
    private void startOdo() {
        boolean want = odoNeeded();
        if (want && extrasOn()) KeepAlive.start(this); else KeepAlive.stop(this);   // GPS completo con otra app delante
        obdSync();
        if (want == odoRunning) return;
        try {
            if (want) lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 2000, 10, odoListener);
            else lm.removeUpdates(odoListener);
            odoRunning = want;
        } catch (Throwable ignored) { }
        odoLast = null;
    }

    private void buildOilBadge(FrameLayout box, float oy, float ox) {
        View sep = new View(this);
        sep.setBackgroundColor(BTN);
        place(box, sep, 166 + ox, 40 + oy, 1, 62);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        ImageView ic = icon("water_drop", 13);
        ic.setAlpha(0.6f);
        top.addView(ic, new LinearLayout.LayoutParams((int) (13 * s), (int) (13 * s)));
        TextView t = tv("Aceite", 11, MUTED, false);
        t.setPadding((int) (4 * s), 0, 0, 0);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        top.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        oilLblTv = t;
        oilIc = ic;
        col.addView(top);
        oilValTv = tv("", 14, TEXT, true);
        oilValTv.setPadding(0, (int) (5 * s), 0, (int) (6 * s));
        col.addView(oilValTv);
        FrameLayout bar = new FrameLayout(this);
        oilBarBg = bar;
        bar.setBackground(round(BTN, 2));
        oilBar = new View(this);
        bar.addView(oilBar, new FrameLayout.LayoutParams(0, -1));
        col.addView(bar, new LinearLayout.LayoutParams(-1, (int) (4 * s)));
        place(box, col, 176 + ox, 44 + oy, 88 - ox, 58);
        col.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { badgeMenu(); } });
        updateOilBadge();
    }

    /** Barrita del mantenimiento debajo del velocímetro analógico o mixto (2.20.1): ícono, nombre, lo que falta y la barra. */
    private void buildOilStrip(FrameLayout box, float x, float y, float w, float h) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setBackground(round(BTN, 9));
        col.setPadding((int) (10 * s), (int) (4 * s), (int) (10 * s), (int) (5 * s));
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        ImageView ic = icon("water_drop", 14);
        ic.setAlpha(0.7f);
        row.addView(ic, new LinearLayout.LayoutParams((int) (14 * s), (int) (14 * s)));
        TextView t = tv("Aceite", 12, MUTED, false);
        t.setPadding((int) (6 * s), 0, (int) (6 * s), 0);
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        row.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        oilLblTv = t;
        oilIc = ic;
        oilValTv = tv("", 13, TEXT, true);
        oilValTv.setSingleLine(true);
        row.addView(oilValTv, new LinearLayout.LayoutParams(-2, -2));
        col.addView(row, new LinearLayout.LayoutParams(-1, 0, 1));
        FrameLayout bar = new FrameLayout(this);
        oilBarBg = bar;
        bar.setBackground(round(CARD, 2));
        oilBar = new View(this);
        bar.addView(oilBar, new FrameLayout.LayoutParams(0, -1));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-1, (int) (3 * s));
        blp.topMargin = (int) (2 * s);
        col.addView(bar, blp);
        place(box, col, x, y, w, h);
        col.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { badgeMenu(); } });
        updateOilBadge();
    }

    private void updateOilBadge() {
        startOdo();
        updatePanelObd();   // 2.23.0.129: la casilla del aceite de la pantalla nueva vive del kilometraje
        // 2.20: con mantenimientos propios, el recuadro y la barra de arriba muestran el más próximo
        int ni = nearestMaint();
        badgeTask = ni;
        if (ni >= 0) { showTaskBadge(ni); return; }
        if (oilLblTv != null) { oilLblTv.setText(I18n.t("Aceite")); oilIc.setImageBitmap(asset("ic/water_drop.png")); }
        setTopIcon("water_drop");
        if (topOilTv != null) {
            float l = oilNextKm() - odoKm();
            float iv = Math.max(1, prefs.getFloat("oil_interval_km", 5000));
            if (!oilOn()) { topOilTv.setText(I18n.t("Aceite: configurar")); topOilTv.setTextColor(MUTED); }
            else if (Math.round(toUnit(l)) <= 0) { topOilTv.setText(I18n.t("¡Cambiar aceite!")); topOilTv.setTextColor(RED); }
            else { topOilTv.setText(I18n.t("Aceite: " + fmtDist(l))); topOilTv.setTextColor(l < iv * 0.1f ? RED : TEXT); }
        }
        if (oilValTv == null) return;
        if (!oilOn()) {
            oilValTv.setText(I18n.t("Configurar"));
            oilValTv.setTextColor(MUTED);
            oilBarBg.setVisibility(View.INVISIBLE);
            return;
        }
        float left = oilNextKm() - odoKm();
        float interval = Math.max(1, prefs.getFloat("oil_interval_km", 5000));
        oilBarBg.setVisibility(View.VISIBLE);
        if (Math.round(toUnit(left)) <= 0) {          // también si falta menos de medio km (no mostrar «0 km»)
            oilValTv.setText(I18n.t("¡Cambiar!"));
            oilValTv.setTextColor(RED);
        } else {
            oilValTv.setText(fmtDist(left));
            oilValTv.setTextColor(left < interval * 0.1f ? RED : TEXT);
        }
        final float used = Math.max(0, Math.min(1, 1 - left / interval));
        oilBarBg.post(new Runnable() { public void run() {
            ViewGroup.LayoutParams lp = oilBar.getLayoutParams();
            lp.width = Math.max((int) (2 * s), (int) (oilBarBg.getWidth() * used));
            oilBar.setLayoutParams(lp);
            oilBar.setBackground(round(used >= 0.9f ? RED : 0xFF2DBE6C, 2));
        }});
    }

    /** Toca el recuadro de aceite (o Ajustes → Tu vehículo). */
    private void oilMenu() {
        if (!oilOn()) { oilSetup(); return; }
        float left = oilNextKm() - odoKm();
        String head = I18n.t("Kilometraje estimado") + ": ≈ " + fmtDist(odoKm()) + "\n"
            + I18n.t("Próximo cambio") + ": " + fmtDist(oilNextKm());
        new TB(this, dlg())
            .setTitle("Cambio de aceite")
            .setMessage(head)
            .setItems(new String[]{"Ya hice el cambio de aceite", "Corregir el kilometraje actual", "Corregir el último cambio", "Cambiar cada cuánto se hace", "Desactivar el recordatorio"},
                new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
                    if (w == 0) oilDone();
                    else if (w == 1) askOdo(null);
                    else if (w == 2) askLast(null);
                    else if (w == 3) askInterval(null);
                    else { prefs.edit().putBoolean("oil_on", false).apply(); updateOilBadge(); if (settingsView != null) showSettings(settingsCat); }
                }})
            .setNegativeButton("Cerrar", null)
            .show();
    }

    /** Primera vez: kilometraje actual, cada cuánto y cuándo fue el último cambio. */
    private void oilSetup() {
        new TB(this, dlg())
            .setTitle("Recordatorio de cambio de aceite")
            .setMessage("StradaOS no puede leer el kilometraje del tablero del carro. Escríbelo una vez y StradaOS le irá sumando lo que recorras con el GPS, para avisarte cuando toque el cambio.\n\nDe vez en cuando puedes corregirlo con el valor real del tablero.")
            .setPositiveButton("Empezar", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
                askOilUnit(new Runnable() { public void run() {
                    askOdo(new Runnable() { public void run() {
                        askInterval(new Runnable() { public void run() {
                            askLast(new Runnable() { public void run() {
                                prefs.edit().putBoolean("oil_on", true).apply();
                                updateOilBadge();
                                toast(I18n.t("Próximo cambio") + ": " + fmtDist(oilNextKm()));
                                if (settingsView != null) showSettings(settingsCat);
                            }});
                        }});
                    }});
                }});
            }})
            .setNegativeButton("Cancelar", null)
            .show();
    }

    /**
     * Unidad del tablero. En automático se decide por el idioma del sistema y casi todas las pantallas chinas vienen en
     * inglés de EE. UU. (= millas): por eso, antes de pedir números, se pregunta una vez y queda fija (issue #7).
     */
    private void askOilUnit(final Runnable next) {
        if (!"auto".equals(prefs.getString("speed_unit", "auto"))) { next.run(); return; }
        new TB(this, dlg())
            .setTitle("¿Tu tablero marca kilómetros o millas?")
            .setItems(new String[]{"Kilómetros (km)", "Millas (mi)"}, new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
                prefs.edit().putString("speed_unit", w == 1 ? "mph" : "kmh").apply();
                next.run();
            }})
            .setNegativeButton("Cancelar", null)
            .show();
    }

    /** Kilometraje del último cambio de aceite, sin tocar el kilometraje actual. Avisa si queda por encima del actual. */
    private void askLast(final Runnable next) {
        float def = prefs.contains("oil_last_km") ? toUnit(prefs.getFloat("oil_last_km", 0)) : toUnit(odoKm());
        askNumber(I18n.t("¿A cuántos " + unit() + " fue el último cambio de aceite?"), def, new NumCb() { public void on(float v) {
            saveLast(fromUnit(v), next);
        }});
    }

    private void saveLast(final float km, final Runnable next) {
        final Runnable save = new Runnable() { public void run() {
            prefs.edit().putFloat("oil_last_km", km).putFloat("oil_snooze_km", 0).apply();
            updateOilBadge();
            if (next != null) next.run();
            else {
                toast(I18n.t("Próximo cambio") + ": " + fmtDist(oilNextKm()));
                if (settingsView != null) showSettings(settingsCat);
            }
        }};
        // Más de 100 km por encima del kilometraje actual: casi seguro es un error de unidad o de dígitos.
        if (prefs.contains("odo_base_km") && km > odoKm() + 100) {
            new TB(Main.this, dlg())
                .setTitle("Revisa el último cambio")
                .setMessage(I18n.t("El último cambio (" + fmtDist(km) + ") queda por encima del kilometraje actual (" + fmtDist(odoKm()) + "). ¿Lo escribiste en otra unidad?"))
                .setPositiveButton("Corregir", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) { askLast(next); } })
                .setNegativeButton("Guardar igual", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) { save.run(); } })
                .show();
        } else save.run();
    }

    private void askOdo(final Runnable next) {
        askNumber(I18n.t("Kilometraje actual del tablero") + " (" + unit() + ")", prefs.contains("odo_base_km") ? toUnit(odoKm()) : -1, new NumCb() { public void on(float v) {
            prefs.edit().putFloat("odo_base_km", fromUnit(v)).putFloat("odo_gps_m", 0).apply();
            odoPending = 0;
            updateOilBadge();
            if (next != null) next.run(); else if (settingsView != null) showSettings(settingsCat);
        }});
    }

    private void askInterval(final Runnable next) {
        final String[] opts = {"3,000", "5,000", "7,000", "10,000"};
        new TB(this, dlg())
            .setTitle(I18n.t("Cambiar cada cuánto se hace"))
            .setItems(opts, new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
                prefs.edit().putFloat("oil_interval_km", Float.parseFloat(opts[w].replace(",", ""))).putFloat("oil_snooze_km", 0).apply();
                updateOilBadge();
                if (next != null) next.run(); else if (settingsView != null) showSettings(settingsCat);
            }})
            .setNeutralButton("رقم آخر", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
                float def = prefs.contains("oil_interval_km") ? toUnit(prefs.getFloat("oil_interval_km", 5000)) : (useMph() ? 3000 : 5000);
                askNumber(I18n.t("¿Cada cuántos " + unit() + " cambias el aceite?"), def, new NumCb() { public void on(float v) {
                    if (v < 100) { toast("Escribe un número válido"); return; }
                    prefs.edit().putFloat("oil_interval_km", fromUnit(v)).putFloat("oil_snooze_km", 0).apply();
                    updateOilBadge();
                    if (next != null) next.run(); else if (settingsView != null) showSettings(settingsCat);
                }});
            }})
            .setNegativeButton(I18n.t("Cancelar"), null)
            .show();
    }

    /** «Ya lo hice»: confirma el kilometraje real y reinicia el conteo. */
    /** Un toque en la caja del aceite: el cambio está hecho; reinicia el contador en el kilometraje actual. */
    private void oilReset() {
        if (!oilOn() || !prefs.contains("odo_base_km")) { oilSetup(); return; }
        new TB(this, dlg())
            .setTitle(I18n.t("Cambio de aceite"))
            .setMessage(I18n.t("Kilometraje estimado") + ": " + fmtDist(odoKm()) + "\n"
                + I18n.t("Próximo cambio") + ": " + fmtDist(oilNextKm()))
            .setPositiveButton(I18n.t("Ya hice el cambio de aceite"), new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
                prefs.edit().putFloat("oil_last_km", odoKm()).putFloat("oil_snooze_km", 0).apply();
                updateOilBadge();
                toast(I18n.t("Próximo cambio") + ": " + fmtDist(oilNextKm()));
            }})
            .setNegativeButton(I18n.t("Cancelar"), null)
            .show();
    }

    private void oilDone() {
        askNumber(I18n.t("Kilometraje del tablero al hacer el cambio") + " (" + unit() + ")", toUnit(odoKm()), new NumCb() { public void on(float v) {
            float km = fromUnit(v);
            prefs.edit().putFloat("odo_base_km", km).putFloat("odo_gps_m", 0).putFloat("oil_last_km", km).putFloat("oil_snooze_km", 0).apply();
            odoPending = 0;
            updateOilBadge();
            toast(I18n.t("Próximo cambio") + ": " + fmtDist(oilNextKm()));
            if (settingsView != null) showSettings(settingsCat);
        }});
    }

    /** Aviso en el inicio cuando toca el cambio. «Aún no» lo vuelve a mostrar tras 100 km (60 mi). */
    private android.app.Dialog oilDlg;
    private static boolean oilLater;   // cerró el aviso sin elegir: se vuelve a mostrar la próxima vez que abra StradaOS

    private boolean oilAlert() {
        if (oilLater || (oilDlg != null && oilDlg.isShowing())) return false;
        if (!oilOn() || !prefs.contains("odo_base_km")) return false;
        float now = odoKm();
        float warnAt = prefs.getFloat("oil_last_km", 0) + oilWarnKm();
        if (now < Math.min(oilNextKm(), warnAt) || now < prefs.getFloat("oil_snooze_km", 0)) return false;
        boolean early = now < oilNextKm();
        if (!early) {   // ya toca: se recuerda una vez al día hasta que diga que lo cambió
            String today = Extras.day(System.currentTimeMillis());
            if (today.equals(prefs.getString("oil_alert_day", ""))) return false;
            prefs.edit().putString("oil_alert_day", today).apply();
        }
        oilDlg = new TB(this, dlg())
            .setTitle(early ? "Se acerca el cambio de aceite" : "Es hora del cambio de aceite")
            .setMessage((early ? I18n.f("Faltan unos %s para el cambio de aceite.", fmtDist(oilNextKm() - now))
                : I18n.t("El kilometraje estimado es ≈ " + fmtDist(now) + " y ya toca el cambio de aceite (cada " + fmtDist(prefs.getFloat("oil_interval_km", 5000)) + ")."))
                + "\n\n" + I18n.t("¿Ya lo hiciste?"))
            .setPositiveButton("Ya lo hice", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) { oilDone(); } })
            .setNegativeButton("Aún no", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
                if (early) prefs.edit().putFloat("oil_snooze_km", odoKm() + (useMph() ? 60 / 0.621371f : 100)).apply();
            }})
            .setOnCancelListener(new DialogInterface.OnCancelListener() { public void onCancel(DialogInterface d) { oilLater = true; } })
            .show();
        return true;
    }

    // ───────────────────────── mantenimientos a medida (2.20) ─────────────────────────
    // Tareas propias además del aceite: cada X km, cada N meses o lo que llegue primero. Se guardan como JSON en
    // «maint»: t (plantilla) o n (nombre propio), km (intervalo, 0 = no), mo (meses, 0 = no), lkm (km de la última
    // vez), ld (fecha de la última vez, ms), sz / sd (aviso pospuesto hasta ese km / esa fecha).
    // 2.20.1: también cada N días o semanas: dd (intervalo en días) y tu ("d" o "w"); en ese caso mo = 0.
    // Por meses se sigue guardando en «mo» como antes, así que lo ya configurado no cambia.
    // En las plantillas, la columna de tiempo es meses ("12") o lleva unidad ("2w" = cada 2 semanas, "10d").

    static final String[][] MAINT_TEMPLATES = {
        {"air", "Filtro de aire", "15000", "12", "air"},
        {"fuelfilter", "Filtro de combustible", "40000", "0", "filter_alt"},
        {"plugs", "Bujías", "30000", "0", "electric_bolt"},
        {"brakes", "Pastillas de freno", "25000", "0", "album"},
        {"brakefluid", "Líquido de frenos", "0", "24", "opacity"},
        {"coolant", "Refrigerante", "40000", "24", "severe_cold"},
        {"belt", "Correa de distribución", "60000", "60", "settings"},
        {"rotation", "Rotación de llantas", "10000", "0", "autorenew"},
        {"align", "Alineación y balanceo", "10000", "6", "tire_repair"},
        {"battery", "Revisión de la batería", "0", "12", "battery_charging_full"},
        {"ac", "Aire acondicionado", "0", "12", "ac_unit"},
        {"insurance", "Seguro obligatorio (SOAT)", "0", "12", "verified_user"},
        {"inspection", "Revisión técnico-mecánica", "0", "12", "fact_check"},
        {"wash", "Lavado", "0", "2w", "local_car_wash"},
    };
    /** Íconos para elegir al crear un mantenimiento. */
    static final String[] MAINT_ICONS = {"build", "car_repair", "oil_barrel", "air", "filter_alt", "electric_bolt", "album", "opacity",
        "severe_cold", "thermostat", "settings", "autorenew", "tire_repair", "battery_charging_full", "ac_unit", "lightbulb",
        "local_gas_station", "local_car_wash", "cleaning_services", "handyman", "verified_user", "fact_check", "water_drop", "speed"};
    private static final double MONTH_MS = 30.44 * 86400000d;
    private int badgeTask = -1;
    private static boolean maintLater;

    private List<org.json.JSONObject> maint() {
        List<org.json.JSONObject> out = new ArrayList<org.json.JSONObject>();
        try {
            org.json.JSONArray a = new org.json.JSONArray(prefs.getString("maint", "[]"));
            for (int i = 0; i < a.length(); i++) out.add(a.getJSONObject(i));
        } catch (Throwable ignored) { }
        return out;
    }

    private void saveMaint(List<org.json.JSONObject> l) {
        org.json.JSONArray a = new org.json.JSONArray();
        for (org.json.JSONObject o : l) a.put(o);
        prefs.edit().putString("maint", a.toString()).apply();
        updateOilBadge();
    }

    private String taskIcon(org.json.JSONObject o) {
        String ic = o.optString("ic", "");
        if (ic.length() > 0) return ic;
        String t = o.optString("t", "");
        for (String[] tp : MAINT_TEMPLATES) if (tp[0].equals(t)) return tp[4];
        return "build";
    }

    interface StrCb { void on(String v); }

    /** Cuadrícula de íconos de mantenimiento (2.20, Andrés): para reconocer cada uno sin leer. */
    private void pickIcon(String cur, final StrCb cb) {
        final android.app.AlertDialog[] dref = new android.app.AlertDialog[1];
        LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (16 * s);
        grid.setPadding(pad, pad / 2, pad, pad / 2);
        LinearLayout rowL = null;
        for (int i = 0; i < MAINT_ICONS.length; i++) {
            if (i % 6 == 0) { rowL = new LinearLayout(this); rowL.setGravity(Gravity.CENTER); grid.addView(rowL); }
            final String ic = MAINT_ICONS[i];
            FrameLayout cell = new FrameLayout(this);
            cell.setBackground(round(ic.equals(cur) ? RED : BTN, 14));
            ImageView iv = icon(ic, 26);
            if (ic.equals(cur)) iv.setColorFilter(Color.WHITE);
            FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams((int) (26 * s), (int) (26 * s));
            ilp.gravity = Gravity.CENTER;
            cell.addView(iv, ilp);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams((int) (52 * s), (int) (52 * s));
            lp.setMargins((int) (5 * s), (int) (5 * s), (int) (5 * s), (int) (5 * s));
            rowL.addView(cell, lp);
            cell.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                if (dref[0] != null) try { dref[0].dismiss(); } catch (Throwable ignored) { }
                cb.on(ic);
            }});
        }
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.addView(grid);
        dref[0] = new TB(this, dlg()).setTitle("Elige un ícono").setView(sv).setNegativeButton("Cancelar", null).show();
    }

    private String taskName(org.json.JSONObject o) {
        String n = o.optString("n", "");
        if (n.length() > 0) return n;
        String t = o.optString("t", "");
        for (String[] tp : MAINT_TEMPLATES) if (tp[0].equals(t)) return I18n.t(tp[1]);
        return I18n.t("Mantenimiento");
    }

    /** El odómetro estimado se necesita para el aceite o para alguna tarea por kilómetros. */
    private boolean odoNeeded() {
        if (oilOn() || extrasOn()) return true;
        for (org.json.JSONObject o : maint()) if (o.optDouble("km", 0) > 0) return true;
        return false;
    }

    private double taskKmLeft(org.json.JSONObject o) { return o.optDouble("lkm", 0) + o.optDouble("km", 0) - odoKm(); }
    private double taskDaysLeft(org.json.JSONObject o) {
        return (o.optLong("ld", 0) + taskDays(o) * 86400000d - System.currentTimeMillis()) / 86400000d;
    }

    /** Intervalo de tiempo en días (0 = no va por tiempo). */
    private double taskDays(org.json.JSONObject o) {
        double dd = o.optDouble("dd", 0);
        return dd > 0 ? dd : o.optDouble("mo", 0) * MONTH_MS / 86400000d;
    }
    /** Unidad con la que se configuró: 'd' días, 'w' semanas, 'm' meses. */
    private char taskUnit(org.json.JSONObject o) {
        if (o.optDouble("dd", 0) <= 0) return 'm';
        return "w".equals(o.optString("tu", "")) ? 'w' : 'd';
    }
    /** El número que escribió el usuario (en su unidad). */
    private long taskTimeN(org.json.JSONObject o) {
        char u = taskUnit(o);
        return Math.round(u == 'm' ? o.optDouble("mo", 0) : u == 'w' ? o.optDouble("dd", 0) / 7 : o.optDouble("dd", 0));
    }
    private void setTaskTime(org.json.JSONObject o, double n, char u) {
        try {
            o.remove("dd"); o.remove("tu");
            if (n <= 0) { o.put("mo", 0); return; }
            if (u == 'm') { o.put("mo", n); return; }
            o.put("mo", 0).put("dd", u == 'w' ? n * 7 : n).put("tu", String.valueOf(u));
        } catch (Throwable ignored) { }
    }
    /** Tiempo de una plantilla: "12" (meses), "2w" (semanas) o "10d" (días). */
    private void setTaskTime(org.json.JSONObject o, String tp) {
        char u = 'm';
        if (tp.endsWith("w") || tp.endsWith("d")) { u = tp.charAt(tp.length() - 1); tp = tp.substring(0, tp.length() - 1); }
        setTaskTime(o, Double.parseDouble(tp), u);
    }
    private static String timeText(long n, char u) {
        if (u == 'd') return n == 1 ? "cada día" : "cada " + n + " días";
        if (u == 'w') return n == 1 ? "cada semana" : "cada " + n + " semanas";
        return n == 1 ? "cada mes" : "cada " + n + " meses";
    }

    /** Qué tan cerca está (1 = recién hecho, 0 o menos = ya toca), por km o por fecha, lo que llegue primero. */
    private double taskFrac(org.json.JSONObject o) {
        double f = 9;
        double km = o.optDouble("km", 0), days = taskDays(o);
        if (km > 0 && prefs.contains("odo_base_km")) f = Math.min(f, taskKmLeft(o) / km);
        if (days > 0) f = Math.min(f, taskDaysLeft(o) / days);
        return f;
    }

    private String taskLeftText(org.json.JSONObject o) {
        double km = o.optDouble("km", 0), days = taskDays(o);
        boolean byKm = km > 0 && prefs.contains("odo_base_km");
        boolean useKm = byKm && (days <= 0 || taskKmLeft(o) / km <= taskDaysLeft(o) / days);
        if (taskFrac(o) <= 0) return I18n.t("¡Ya toca!");
        if (useKm) return fmtDist((float) taskKmLeft(o));
        long d = Math.round(Math.ceil(taskDaysLeft(o)));
        if (d >= 60) return I18n.t(I18n.integer(Math.round(d / 30.44)) + " meses");
        return I18n.t(I18n.integer(d) + (d == 1 ? " día" : " días"));
    }

    private String taskEvery(org.json.JSONObject o) {
        double km = o.optDouble("km", 0);
        String a = km > 0 ? I18n.t("Cada " + fmtDist((float) km)) : "";
        long tn = taskTimeN(o);
        String b = taskDays(o) > 0 ? I18n.t(timeText(tn, taskUnit(o)).replace(String.valueOf(tn), I18n.integer(tn))) : "";
        if (a.length() > 0 && b.length() > 0) return a + " · " + b + " " + I18n.t("(lo primero)");
        return a.length() > 0 ? a : b.length() > 0 ? Character.toUpperCase(b.charAt(0)) + b.substring(1) : "";
    }

    /**
     * El mantenimiento que más se acerca (índice), o -1 si es el aceite o no hay tareas. El aceite compite con la
     * misma medida (fracción que falta), así que sin tareas propias todo se ve exactamente como antes.
     */
    private int nearestMaint() {
        List<org.json.JSONObject> l = maint();
        if (l.isEmpty()) return -1;
        double best = oilOn() ? (oilNextKm() - odoKm()) / Math.max(1, prefs.getFloat("oil_interval_km", 5000)) : 99;
        int bi = -1;
        for (int i = 0; i < l.size(); i++) {
            double f = taskFrac(l.get(i));
            if (f < best) { best = f; bi = i; }
        }
        return bi;
    }

    /** Ícono de la píldora de arriba (aceite o el mantenimiento que se esté mostrando). */
    private String topIconName;
    private void setTopIcon(String name) {
        if (topOilTv == null || name.equals(topIconName) && topOilTv.getCompoundDrawables()[0] != null) return;
        topIconName = name;
        android.graphics.drawable.BitmapDrawable di = new android.graphics.drawable.BitmapDrawable(getResources(), asset("ic/" + name + ".png"));
        di.setBounds(0, 0, (int) (14 * s), (int) (14 * s));
        if (ICON != 0xFFFFFFFF) di.setColorFilter(ICON, android.graphics.PorterDuff.Mode.SRC_IN);
        topOilTv.setCompoundDrawables(di, null, null, null);
    }

    private void showTaskBadge(int i) {
        org.json.JSONObject o = maint().get(i);
        double f = taskFrac(o);
        String left = taskLeftText(o);
        boolean due = f <= 0, warn = f < 0.1;
        if (topOilTv != null) {
            setTopIcon(taskIcon(o));
            topOilTv.setText(due ? I18n.t("¡Toca: " + taskName(o) + "!") : taskName(o) + ": " + left);
            topOilTv.setTextColor(warn ? RED : TEXT);
        }
        if (oilValTv == null) return;
        oilLblTv.setText(taskName(o));
        oilIc.setImageBitmap(asset("ic/" + taskIcon(o) + ".png"));
        oilValTv.setText(left);
        oilValTv.setTextColor(warn ? RED : TEXT);
        oilBarBg.setVisibility(View.VISIBLE);
        final float used = (float) Math.max(0, Math.min(1, 1 - f));
        oilBarBg.post(new Runnable() { public void run() {
            ViewGroup.LayoutParams lp = oilBar.getLayoutParams();
            lp.width = Math.max((int) (2 * s), (int) (oilBarBg.getWidth() * used));
            oilBar.setLayoutParams(lp);
            oilBar.setBackground(round(used >= 0.9f ? RED : 0xFF2DBE6C, 2));
        }});
    }

    /** Toque en el recuadro del inicio: el aceite o el mantenimiento que se esté mostrando. */
    private void badgeMenu() {
        if (badgeTask >= 0 && badgeTask < maint().size()) taskMenu(badgeTask);
        else oilMenu();
    }

    /** Aviso en el inicio cuando toca una tarea. «Aún no»: otra vez en 100 km o en 7 días. */
    private boolean maintAlert() {
        if (maintLater || oilLater || (oilDlg != null && oilDlg.isShowing())) return false;
        final List<org.json.JSONObject> l = maint();
        long now = System.currentTimeMillis();
        for (int i = 0; i < l.size(); i++) {
            final org.json.JSONObject o = l.get(i);
            if (taskFrac(o) > 0) continue;
            if (o.optDouble("sz", 0) > odoKm() || o.optLong("sd", 0) > now) continue;
            final int idx = i;
            oilDlg = new TB(this, dlg())
                .setTitle(I18n.t("Es hora de: " + taskName(o)))
                .setMessage(I18n.t(taskEvery(o)) + "\n\n" + I18n.t("¿Ya lo hiciste?"))
                .setPositiveButton("Ya lo hice", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) { taskDone(idx, null); } })
                .setNegativeButton("Aún no", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
                    try {
                        List<org.json.JSONObject> l2 = maint();
                        org.json.JSONObject t = l2.get(idx);
                        t.put("sz", odoKm() + (useMph() ? 60 / 0.621371f : 100));
                        t.put("sd", System.currentTimeMillis() + 7 * 86400000L);
                        saveMaint(l2);
                    } catch (Throwable ignored) { }
                }})
                .setOnCancelListener(new DialogInterface.OnCancelListener() { public void onCancel(DialogInterface d) { maintLater = true; } })
                .show();
            return true;
        }
        return false;
    }

    /** Ajustes → Tu vehículo → Otros mantenimientos. */
    private void maintSection(LinearLayout body) {
        LinearLayout m = section(body, "Otros mantenimientos");
        List<org.json.JSONObject> l = maint();
        for (int i = 0; i < l.size(); i++) {
            final int idx = i;
            org.json.JSONObject o = l.get(i);
            rowIc(m, taskIcon(o), taskName(o), taskEvery(o), taskLeftText(o), new Runnable() { public void run() { taskMenu(idx); } });
        }
        rowIc(m, "add_circle", "Agregar mantenimiento", "Filtros, bujías, frenos, correa, SOAT… Avisa por kilómetros, por tiempo o lo que llegue primero", null,
            new Runnable() { public void run() { addTask(); } });
    }

    private void addTask() {
        final String[] names = new String[MAINT_TEMPLATES.length + 1];
        for (int i = 0; i < MAINT_TEMPLATES.length; i++) names[i] = I18n.t(MAINT_TEMPLATES[i][1]);
        names[MAINT_TEMPLATES.length] = I18n.t("Otro (escribe el nombre)");
        new TB(this, dlg()).raw()
            .setTitle(I18n.t("Agregar mantenimiento"))
            .setItems(names, new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
                final org.json.JSONObject o = new org.json.JSONObject();
                try {
                    if (w < MAINT_TEMPLATES.length) {
                        String[] tp = MAINT_TEMPLATES[w];
                        o.put("t", tp[0]).put("km", Double.parseDouble(tp[2]));
                        setTaskTime(o, tp[3]);
                        pickIcon(tp[4], new StrCb() { public void on(String ic) {
                            try { o.put("ic", ic); } catch (Throwable ignored) { }
                            taskSchedule(o, -1);
                        }});
                    } else {
                        askText(I18n.t("Nombre del mantenimiento"), "", new TextCb() { public void on(String v) {
                            if (v.trim().length() == 0) return;
                            try { o.put("n", v.trim()).put("km", 10000).put("mo", 12); } catch (Throwable ignored) { }
                            pickIcon("build", new StrCb() { public void on(String ic) {
                                try { o.put("ic", ic); } catch (Throwable ignored) { }
                                taskSchedule(o, -1);
                            }});
                        }});
                    }
                } catch (Throwable ignored) { }
            }})
            .setNegativeButton(I18n.t("Cancelar"), null)
            .show();
    }

    /** Cada cuánto: por km, por tiempo o lo que llegue primero; después, la última vez. idx = -1 si es nueva. */
    private void taskSchedule(final org.json.JSONObject o, final int idx) {
        final double km0 = o.optDouble("km", 0), mo0 = taskDays(o);
        final long n0 = taskTimeN(o);
        final char u0 = taskUnit(o);
        int sel = km0 > 0 && mo0 > 0 ? 2 : mo0 > 0 ? 1 : 0;
        String[] opts = {I18n.t("Por kilómetros"), I18n.t("Por tiempo"), I18n.t("Lo que llegue primero")};
        new TB(this, dlg()).raw()
            .setTitle(taskName(o))
            .setSingleChoiceItems(opts, sel, new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, final int w) {
                d.dismiss();
                final Runnable askMonths = new Runnable() { public void run() {
                    if (w == 0) { setTaskTime(o, 0, 'm'); taskLast(o, idx); return; }
                    askTime(I18n.t("¿Cada cuánto tiempo?"), mo0 > 0 ? n0 : 12, mo0 > 0 ? u0 : 'm', new TimeCb() { public void on(long n, char u) {
                        setTaskTime(o, n, u);
                        taskLast(o, idx);
                    }});
                }};
                if (w == 1) { try { o.put("km", 0); } catch (Throwable ignored) { } askMonths.run(); return; }
                final Runnable askKm = new Runnable() { public void run() {
                    askNumber(I18n.t("¿Cada cuántos " + unit() + "?"), km0 > 0 ? toUnit((float) km0) : (useMph() ? 6000 : 10000), new NumCb() { public void on(float v) {
                        if (v < 100) { toast("Escribe un número válido"); return; }
                        try { o.put("km", fromUnit(v)); } catch (Throwable ignored) { }
                        askMonths.run();
                    }});
                }};
                // las tareas por km necesitan el kilometraje del tablero (el mismo del aceite)
                if (!prefs.contains("odo_base_km")) {
                    new TB(Main.this, dlg())
                        .setTitle("Kilometraje del tablero")
                        .setMessage("StradaOS no puede leer el kilometraje del carro. Escríbelo una vez y StradaOS le suma lo que recorras con el GPS.")
                        .setPositiveButton("Escribirlo", new DialogInterface.OnClickListener() { public void onClick(DialogInterface dd, int ww) {
                            askOilUnit(new Runnable() { public void run() { askOdo(askKm); } });
                        }})
                        .setNegativeButton("Cancelar", null)
                        .show();
                } else askKm.run();
            }})
            .show();
    }

    /** Última vez: kilometraje (si va por km) y fecha (si va por tiempo). */
    private void taskLast(final org.json.JSONObject o, final int idx) {
        // En Android 4.x el selector de fecha avisa dos veces (al tocar Listo y al cerrarse): se guarda una sola vez
        final boolean[] saved = {false};
        final Runnable finish = new Runnable() { public void run() {
            if (saved[0]) return;
            saved[0] = true;
            try { o.remove("sz"); o.remove("sd"); } catch (Throwable ignored) { }
            List<org.json.JSONObject> l = maint();
            if (idx >= 0 && idx < l.size()) l.set(idx, o); else l.add(o);
            saveMaint(l);
            toast(taskName(o) + ": " + taskLeftText(o));
            if (settingsView != null) showSettings(settingsCat);
        }};
        final Runnable askDate = new Runnable() { public void run() {
            if (taskDays(o) <= 0) { finish.run(); return; }
            pickDate("¿Cuándo fue la última vez?", o.optLong("ld", 0), new LongCb() { public void on(long when) {
                try { o.put("ld", Math.min(System.currentTimeMillis(), when)); } catch (Throwable ignored) { }
                finish.run();
            }});
        }};
        if (o.optDouble("km", 0) > 0) {
            float def = o.has("lkm") ? toUnit((float) o.optDouble("lkm", 0)) : toUnit(odoKm());
            askNumber(I18n.t("¿A cuántos " + unit() + " fue la última vez?"), def, new NumCb() { public void on(float v) {
                try { o.put("lkm", fromUnit(v)); } catch (Throwable ignored) { }
                askDate.run();
            }});
        } else askDate.run();
    }

    private void taskMenu(final int idx) {
        final List<org.json.JSONObject> l = maint();
        if (idx < 0 || idx >= l.size()) return;
        final org.json.JSONObject o = l.get(idx);
        StringBuilder head = new StringBuilder(taskEvery(o));
        if (o.optDouble("km", 0) > 0) head.append("\n").append(I18n.t("Última vez")).append(": ").append(fmtDist((float) o.optDouble("lkm", 0)));
        if (taskDays(o) > 0 && o.optLong("ld", 0) > 0)
            head.append(o.optDouble("km", 0) > 0 ? " · " : "\n" + I18n.t("Última vez") + ": ").append(I18n.sdf("d MMM yyyy").format(new Date(o.optLong("ld", 0))));
        head.append("\n").append(taskFrac(o) <= 0 ? I18n.t("¡Ya toca!") : I18n.t("Faltan " + taskLeftText(o)));
        new TB(this, dlg())
            .setTitle(taskName(o))
            .setMessage(head.toString())
            .setItems(new String[]{"Ya lo hice", "Cambiar cada cuánto", "Corregir la última vez", "Cambiar el nombre", "Cambiar el ícono", "Borrar"},
                new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
                    if (w == 0) taskDone(idx, null);
                    else if (w == 1) taskSchedule(o, idx);
                    else if (w == 2) taskLast(o, idx);
                    else if (w == 3) askText(I18n.t("Nombre del mantenimiento"), taskName(o), new TextCb() { public void on(String v) {
                        if (v.trim().length() == 0) return;
                        try { o.put("n", v.trim()); } catch (Throwable ignored) { }
                        l.set(idx, o); saveMaint(l); if (settingsView != null) showSettings(settingsCat);
                    }});
                    else if (w == 4) pickIcon(taskIcon(o), new StrCb() { public void on(String ic) {
                        try { o.put("ic", ic); } catch (Throwable ignored) { }
                        l.set(idx, o); saveMaint(l); if (settingsView != null) showSettings(settingsCat);
                    }});
                    else new TB(Main.this, dlg())
                        .setTitle(I18n.t("¿Borrar «" + taskName(o) + "»?"))
                        .setPositiveButton("Borrar", new DialogInterface.OnClickListener() { public void onClick(DialogInterface dd, int ww) {
                            l.remove(idx); saveMaint(l); if (settingsView != null) showSettings(settingsCat);
                        }})
                        .setNegativeButton("Cancelar", null)
                        .show();
                }})
            .setNegativeButton("Cerrar", null)
            .show();
    }

    /** «Ya lo hice»: si va por km confirma el kilometraje; la fecha es hoy. */
    private void taskDone(final int idx, final Runnable next) {
        final List<org.json.JSONObject> l = maint();
        if (idx < 0 || idx >= l.size()) return;
        final org.json.JSONObject o = l.get(idx);
        final Runnable save = new Runnable() { public void run() {
            try { o.put("ld", System.currentTimeMillis()); o.remove("sz"); o.remove("sd"); } catch (Throwable ignored) { }
            l.set(idx, o);
            saveMaint(l);
            toast(taskName(o) + ": " + taskLeftText(o));
            if (settingsView != null) showSettings(settingsCat);
            if (next != null) next.run();
        }};
        if (o.optDouble("km", 0) > 0) {
            askNumber(I18n.t("Kilometraje del tablero al hacerlo") + " (" + unit() + ")", toUnit(odoKm()), new NumCb() { public void on(float v) {
                float km = fromUnit(v);
                try { o.put("lkm", km); } catch (Throwable ignored) { }
                // de paso corrige el kilometraje estimado con el real del tablero
                prefs.edit().putFloat("odo_base_km", km).putFloat("odo_gps_m", 0).apply();
                odoPending = 0;
                save.run();
            }});
        } else save.run();
    }

    interface NumCb { void on(float v); }

    /**
     * Campo de texto para las ventanas. La actividad usa un tema oscuro y las ventanas siguen el tema de StradaOS:
     * en modo claro el texto y la pista salían blancos sobre fondo blanco (visto en la 2.13 de prueba).
     */
    private android.widget.EditText field() {
        android.widget.EditText et = new android.widget.EditText(this);
        et.setTextColor(LIGHT ? 0xFF1A1A1A : Color.WHITE);
        et.setHintTextColor(LIGHT ? 0xFF7A808A : 0xFFA0A6B0);
        // 2.21: recuadro redondeado del color del tema (antes, la raya del sistema, distinta en cada Android)
        et.setBackground(round(INNER, 14));
        et.setPadding((int) (16 * s), (int) (12 * s), (int) (16 * s), (int) (12 * s));
        et.setTextSize(TypedValue.COMPLEX_UNIT_PX, 18 * s * FONT);
        return et;
    }

    interface TimeCb { void on(long n, char unit); }

    /** Número + unidad (días, semanas o meses) en un solo diálogo. */
    private void askTime(String title, long def, char unit, final TimeCb cb) {
        final android.widget.EditText et = field();
        et.setSingleLine(true);
        et.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        et.setText(String.valueOf(def));
        et.setSelection(et.getText().length());
        final android.widget.RadioGroup rg = new android.widget.RadioGroup(this);
        rg.setOrientation(LinearLayout.HORIZONTAL);
        final char[] units = {'d', 'w', 'm'};
        String[] names = {"Días", "Semanas", "Meses"};
        for (int i = 0; i < 3; i++) {
            android.widget.RadioButton rb = new android.widget.RadioButton(new android.view.ContextThemeWrapper(this,
                LIGHT ? android.R.style.Theme_DeviceDefault_Light : android.R.style.Theme_DeviceDefault));
            rb.setId(1000 + i);
            rb.setText(I18n.t(names[i]));
            rb.setTextColor(LIGHT ? 0xFF1A1A1A : Color.WHITE);
            rb.setTextSize(TypedValue.COMPLEX_UNIT_PX, 15 * s * FONT);
            rb.setPadding(rb.getPaddingLeft(), 0, (int) (14 * s), 0);
            rg.addView(rb, new android.widget.RadioGroup.LayoutParams(-2, -2));
            if (units[i] == unit) rb.setChecked(true);
        }
        if (rg.getCheckedRadioButtonId() == -1) rg.check(1002);
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (20 * s);
        wrap.setPadding(pad, pad / 2, pad, 0);
        wrap.addView(et, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
        rlp.topMargin = (int) (10 * s);
        wrap.addView(rg, rlp);
        new TB(this, dlg())
            .setTitle(title)
            .setView(wrap)
            .setPositiveButton("Guardar", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
                try {
                    long v = Long.parseLong(et.getText().toString().replaceAll("[^0-9]", ""));
                    int i = Math.max(0, Math.min(2, rg.getCheckedRadioButtonId() - 1000));
                    char u = units[i];
                    long maxV = u == 'd' ? 3650 : u == 'w' ? 520 : 240;
                    if (v < 1 || v > maxV) throw new NumberFormatException();
                    cb.on(v, u);
                } catch (Throwable e) { toast("Escribe un número válido"); }
            }})
            .setNegativeButton("Cancelar", null)
            .show();
    }

    private void askNumber(String title, float def, final NumCb cb) {
        final android.widget.EditText et = field();
        et.setSingleLine(true);
        et.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        if (def >= 0) { et.setText(String.valueOf(Math.round(def))); et.setSelection(et.getText().length()); }
        FrameLayout wrap = new FrameLayout(this);
        int pad = (int) (20 * s);
        wrap.setPadding(pad, pad / 2, pad, 0);
        wrap.addView(et);
        new TB(this, dlg())
            .setTitle(title)
            .setView(wrap)
            .setPositiveButton("Guardar", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
                try {
                    float v = Float.parseFloat(et.getText().toString().replaceAll("[^0-9]", ""));
                    if (v < 0 || v > 5000000) throw new NumberFormatException();
                    cb.on(v);
                } catch (Throwable e) { toast("Escribe un número válido"); }
            }})
            .setNegativeButton("Cancelar", null)
            .show();
    }

    private void buildAaCard() {
        if (!showMap) {
            liveMap = null; navHud = null; navTurnIc = null; navDistTv = null; navStepTv = null;
            navEtaTv = null; navLaneBox = null; navLaneView = null; speedSignTv = null; camBadgeTv = null;
            mapTagBox = null; mapTagTv = null; navSearchBtn = null; aaBtnTv = null; aaSubTv = null;
            cpSubTv = null; mapGauge = null; mapGaugeBox = null; panelWx = null;
            seedLastLocation();
            return;
        }
        FrameLayout card = new FrameLayout(this);
        place(board, card, mapX, mapY, mapW, mapH);
        // fondo decorativo mientras no hay GPS; encima, el mapa en vivo
        card.addView(new MapView(this, s, 20 * s), new FrameLayout.LayoutParams(-1, -1));
        if (!prefs.getBoolean("map_live", true)) { liveMap = null; seedLastLocation(); buildAaCardRest(card); return; }
        OfflineMap.NEON = extrasOn() && prefs.getBoolean("map_neon", true);
        LiveMapView.TILT = extrasOn() && prefs.getBoolean("map_3d", true);
        LiveMapView.BUILDINGS = extrasOn() && prefs.getBoolean("map_live_buildings", true);
        liveMap = new LiveMapView(this, s, 20 * s);
        // الخريطة بتملأ الكارت بالكامل، ولوحة الطقس/الأندرويد أوتو بتتعوّم فوق الجزء اللي تحتها.
        // قبل كده كان ارتفاع الخريطة «mapH − 96» بوحدات التصميم كأنها بكسلات (من غير ×s)، فالخريطة
        // كانت بتنتهي قبل اللوحة بمسافة، واللي يبان تحت الخريطة هو الخلفية المرسومة (MapView): الخريطة
        // كانت بتبان مقسومة لجزئين، وأكتر لما اللوحة تتقفل بالسحب لتحت. دلوقتي الخريطة واخدة الكارت كله،
        // واللوحة (لو موجودة) بتغطي الجزء اللي تحتها — مفيش أي فراغ تبان فيه الخلفية في أي حالة.
        card.addView(liveMap, new FrameLayout.LayoutParams(-1, -1));
        liveMap.setVisibility(View.INVISIBLE);
        liveMap.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { liveMap.cycleZoom(); }
        });
        liveMap.setOnLongClickListener(new View.OnLongClickListener() {
            public boolean onLongClick(View v) {
                // Elsadek Car: dejar presionado un punto pone el alfiler rojo y el botón verde «Empezar ruta»
                if (extrasOn() && liveMap.pinAtTouch()) return true;
                showMapDiag();
                return true;
            }
        });
        seedLastLocation();

        buildAaCardRest(card);
        if (extrasOn()) buildPinButton(card);
        if (extrasOn()) buildGoButton(card);
    }

    /** Botón verde debajo del alfiler: empezar la ruta a ese punto (con ✕ para quitarlo). */
    private void buildPinButton(FrameLayout card) {
        final LinearLayout box = new LinearLayout(this);
        box.setGravity(Gravity.CENTER_VERTICAL);
        TextView go = tv("Empezar ruta", 15, Color.WHITE, true);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFF4CD06A, 0xFF239B45});
        g.setCornerRadius(22 * s);
        g.setStroke(Math.max(1, (int) (1.5f * s)), 0xCCFFFFFF);
        go.setBackground(g);
        go.setPadding((int) (18 * s), (int) (10 * s), (int) (18 * s), (int) (10 * s));
        android.graphics.drawable.BitmapDrawable di = new android.graphics.drawable.BitmapDrawable(getResources(), asset("ic/navigation.png"));
        di.setBounds(0, 0, (int) (18 * s), (int) (18 * s));
        go.setCompoundDrawables(di, null, null, null);
        go.setCompoundDrawablePadding((int) (8 * s));
        if (android.os.Build.VERSION.SDK_INT >= 21) go.setElevation(8 * s);
        box.addView(go);
        TextView x = tv("✕", 16, Color.WHITE, true);
        x.setGravity(Gravity.CENTER);
        x.setBackground(round(0xE0202228, 18));
        LinearLayout.LayoutParams xlp = new LinearLayout.LayoutParams((int) (36 * s), (int) (36 * s));
        xlp.leftMargin = (int) (8 * s);
        box.addView(x, xlp);
        box.setVisibility(View.GONE);
        card.addView(box, new FrameLayout.LayoutParams(-2, -2));
        final LiveMapView lm = liveMap;
        lm.onPin = new Runnable() { public void run() {
            if (lm.pinSX < 0 || Double.isNaN(lm.pinLat)) { box.setVisibility(View.GONE); return; }
            box.setVisibility(View.VISIBLE);
            int bw = box.getWidth() > 0 ? box.getWidth() : (int) (200 * s);
            float tx = Math.max(6 * s, Math.min(lm.getWidth() - bw - 6 * s, lm.pinSX - bw / 2f));
            float ty = Math.min(lm.getHeight() - 52 * s, lm.pinSY + 10 * s);
            box.setTranslationX(tx);
            box.setTranslationY(ty);
            if (box.getWidth() == 0) box.post(this);
        }};
        go.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            Nav.Place p = new Nav.Place();
            p.lat = lm.pinLat; p.lon = lm.pinLon;
            p.name = I18n.t("Punto elegido en el mapa");
            lm.clearPin();
            lm.recenter();
            if (saveSlotKey != null && SystemClock.elapsedRealtime() - saveSlotAt < 300000) { handlePickedPlace(p, false, false); return; }
            startInternalNav(p);
        }});
        x.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { lm.clearPin(); } });
    }

    /** Casa/Trabajo: «Cambiar (buscar)» guarda el próximo lugar que se elija (búsqueda o alfiler) en vez de ir. */
    private String saveSlotKey;
    private long saveSlotAt;

    // ───────────────────────── «رايح فين» (Elsadek Car) ─────────────────────────
    // 2.23.1: panel de destinos, buscador de musica y teclado (Mohamed, 14 dic 2026)

    /** Boton 3D sobre el mapa: abre la lista de destinos (no un desplegable del sistema). */
    private void buildGoButton(FrameLayout card) {
        LinearLayout b = new LinearLayout(this);
        b.setGravity(Gravity.CENTER);
        b.setBackground(bar3d(0xFF2D7FF9, 20 * s));
        if (android.os.Build.VERSION.SDK_INT >= 21) b.setElevation(10 * s);
        TextView ic = tv("➤", 17, Color.WHITE, true);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(-2, -2);
        ilp.rightMargin = (int) (9 * s);
        b.addView(ic, ilp);
        b.addView(tv("رايح فين", 19, Color.WHITE, true));
        b.setPadding((int) (18 * s), (int) (11 * s), (int) (22 * s), (int) (14 * s));
        b.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { showGoPanel(); } });
        pressFx(b);
        goBtnView = b;
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.leftMargin = (int) (16 * s);
        lp.topMargin = (int) (64 * s);
        card.addView(b, lp);
    }

    private void closeGoPanel() {
        if (goPanel == null || root == null) return;
        try { root.removeView(goPanel); } catch (Throwable ignored) { }
        goPanel = null;
    }

    private void showGoPanel() {
        if (goPanel != null || root == null) return;
        FrameLayout scrim = new FrameLayout(this);
        scrim.setBackgroundColor(0xB3000000);
        scrim.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { closeGoPanel(); } });

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(round(0xF21A1D24, 24 * s));
        int pad = (int) (18 * s);
        card.setPadding(pad, pad, pad, pad);
        card.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { } });

        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(tv("رايح فين؟", 22, TEXT, true), new LinearLayout.LayoutParams(0, -2, 1f));
        TextView x = tv("✕", 18, TEXT, true);
        x.setGravity(Gravity.CENTER);
        x.setBackground(round(0x33FFFFFF, 18 * s));
        x.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { closeGoPanel(); } });
        head.addView(x, new LinearLayout.LayoutParams((int) (40 * s), (int) (40 * s)));
        card.addView(head);

        LinearLayout rows = new LinearLayout(this);
        rows.setOrientation(LinearLayout.VERTICAL);
        final Nav.Place home = Nav.savedPlace(this, "nav_home");
        rows.addView(goRow("البيت", home != null ? home.name : "حدّد مكان البيت", new Runnable() { public void run() {
            Nav.Place p = Nav.savedPlace(Main.this, "nav_home");
            if (p != null) startInternalNav(p); else homeSetup();
        } }));
        final Nav.Place work = Nav.savedPlace(this, "nav_work");
        rows.addView(goRow("العمل", work != null ? work.name : "حدّد مكان العمل", new Runnable() { public void run() {
            Nav.Place p = Nav.savedPlace(Main.this, "nav_work");
            if (p != null) startInternalNav(p);
            else { saveSlotKey = "nav_work"; saveSlotAt = SystemClock.elapsedRealtime();
                   toast("اختار مكان العمل: دبوس على الخريطة أو بحث"); openNavSearch(); }
        } }));
        for (final Nav.Place f : Nav.favorites(this)) {
            rows.addView(goRow(f.name, "المفضلة", new Runnable() { public void run() { startInternalNav(f); } }));
        }
        int shown = 0;
        for (final Nav.Place r : Nav.recents(this)) {
            if (shown++ >= 3) break;
            rows.addView(goRow(r.name, "آخر وجهة", new Runnable() { public void run() { startInternalNav(r); } }));
        }
        rows.addView(goRow("ابحث عن مكان", "اسم مكان أو عنوان", new Runnable() { public void run() { openNavSearch(); } }));
        rows.addView(goRow("تغيير موقع البيت", "دبوس، إحداثيات، أو موقع العربية", new Runnable() { public void run() { homeSetup(); } }));

        android.widget.ScrollView sc = new android.widget.ScrollView(this);
        sc.addView(rows, new FrameLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-1, 0, 1f);
        slp.topMargin = (int) (10 * s);
        card.addView(sc, slp);

        int vw = root.getWidth() > 0 ? root.getWidth() : (int) (1024 * s);
        int vh = root.getHeight() > 0 ? root.getHeight() : (int) (600 * s);
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(
                Math.min((int) (520 * s), vw - (int) (40 * s)), Math.min(vh - (int) (40 * s), (int) (420 * s)));
        clp.gravity = Gravity.CENTER;
        scrim.addView(card, clp);
        root.addView(scrim, new FrameLayout.LayoutParams(-1, -1));
        goPanel = scrim;
    }

    private LinearLayout goRow(String label, String sub, final Runnable action) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setBackground(round(0x26FFFFFF, 16 * s));
        r.setPadding((int) (16 * s), (int) (11 * s), (int) (14 * s), (int) (13 * s));
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.addView(tv(label, 19, TEXT, true));
        if (sub != null && sub.length() > 0) col.addView(tv(sub, 13, 0xFF9AA3B2, false));
        r.addView(col, new LinearLayout.LayoutParams(0, -2, 1f));
        r.addView(tv("‹", 22, 0xFF9AA3B2, false));
        r.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { closeGoPanel(); action.run(); } });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = (int) (8 * s);
        r.setLayoutParams(lp);
        return r;
    }

    /** Como se registra el sitio de casa: alfiler en el mapa, coordenadas a mano o la posicion del carro. */
    private void homeSetup() {
        final String[] opts = {"دبوس على الخريطة", "إدخال الإحداثيات", "استخدم موقع العربية"};
        new TB(this, dlg()).setTitle("موقع البيت")
            .setItems(opts, new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
                if (w == 0) {
                    saveSlotKey = "nav_home";
                    saveSlotAt = SystemClock.elapsedRealtime();
                    toast("اضغط مطولًا على الخريطة لحد ما الدبوس يظهر، وبعدين «Empezar ruta»");
                } else if (w == 1) homeManual();
                else homeFromCar();
            } }).show();
    }

    private void homeManual() {
        final android.widget.EditText la = field();
        la.setHint("خط العرض"); la.setSingleLine(true);
        final android.widget.EditText lo = field();
        lo.setHint("خط الطول"); lo.setSingleLine(true);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (16 * s);
        box.setPadding(pad, pad / 2, pad, 0);
        box.addView(la);
        box.addView(lo);
        new TB(this, dlg()).setTitle("إحداثيات البيت").setView(box)
            .setPositiveButton("حفظ", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
                try {
                    double a = Double.parseDouble(la.getText().toString().trim().replace(',', '.'));
                    double o = Double.parseDouble(lo.getText().toString().trim().replace(',', '.'));
                    if (Math.abs(a) > 90 || Math.abs(o) > 180) { toast("الإحداثيات غلط"); return; }
                    Nav.Place p = new Nav.Place();
                    p.lat = a; p.lon = o; p.name = "البيت";
                    Nav.setSavedPlace(Main.this, "nav_home", p);
                    toast("اتحفظ موقع البيت");
                } catch (Throwable e) { toast("الإحداثيات مش مفهومة"); }
            } })
            .setNegativeButton("إلغاء", null).show();
    }

    private void homeFromCar() {
        if (Double.isNaN(wLat) || Double.isNaN(wLon)) { toast("مفيش إشارة GPS دلوقتي"); return; }
        Nav.Place p = new Nav.Place();
        p.lat = wLat; p.lon = wLon; p.name = "البيت";
        Nav.setSavedPlace(this, "nav_home", p);
        toast("اتحفظ موقع البيت من مكان العربية");
    }

    // ───────────────────────── buscador de musica (Anghami dentro de la pantalla) ─────────────────────────

    private View musicPanel;
    private android.webkit.WebView musicWeb;

    /** Busca canciones dentro de nuestra pantalla (WebView en play.anghami.com) y abre la cancion en Anghami. */
    private void openMusicSearch() {
        if (musicPanel != null || root == null) return;
        FrameLayout scrim = new FrameLayout(this);
        scrim.setBackgroundColor(0xE6000000);
        scrim.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { closeMusicPanel(); } });

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(round(0xF21A1D24, 24 * s));
        int pad = (int) (18 * s);
        card.setPadding(pad, pad, pad, pad);
        card.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { } });

        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(tv("بحث الأغاني", 22, TEXT, true), new LinearLayout.LayoutParams(0, -2, 1f));
        TextView x = tv("✕", 18, TEXT, true);
        x.setGravity(Gravity.CENTER);
        x.setBackground(round(0x33FFFFFF, 18 * s));
        x.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { closeMusicPanel(); } });
        head.addView(x, new LinearLayout.LayoutParams((int) (40 * s), (int) (40 * s)));
        // Atajo a Anghami desde el propio buscador (es el reproductor que usa Mohamed)
        TextView anghamiBtn = tv("أنغامي", 15, Color.WHITE, true);
        anghamiBtn.setGravity(Gravity.CENTER);
        anghamiBtn.setBackground(bar3d(0xFF8B5CF6, 16 * s));
        anghamiBtn.setPadding((int) (14 * s), (int) (6 * s), (int) (14 * s), (int) (8 * s));
        anghamiBtn.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { closeMusicPanel(); openMusicApp(); } });
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(-2, -2);
        alp.rightMargin = (int) (10 * s);
        head.addView(anghamiBtn, alp);
        card.addView(head);

        if (!notifAccess()) {
            TextView noAcc = tv("لعرض الأغنية الشغالة: اسمح بالوصول إلى الإشعارات (اضغط هنا)", 13, 0xFFFFC857, false);
            noAcc.setPadding(0, (int) (8 * s), 0, 0);
            noAcc.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                try { startActivity(new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
                catch (Throwable e) { toast("مش لاقي شاشة الوصول إلى الإشعارات"); } } });
            card.addView(noAcc);
        }

        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        final android.widget.EditText q = field();
        q.setHint("اسم الأغنية أو الفنان");
        q.setSingleLine(true);
        row.addView(q, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView go = tv("بحث", 17, Color.WHITE, true);
        go.setGravity(Gravity.CENTER);
        go.setBackground(bar3d(0xFF2D7FF9, 16 * s));
        go.setPadding((int) (20 * s), (int) (10 * s), (int) (20 * s), (int) (12 * s));
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(-2, -2);
        glp.leftMargin = (int) (10 * s);
        row.addView(go, glp);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
        rlp.topMargin = (int) (12 * s);
        card.addView(row, rlp);

        musicWeb = new android.webkit.WebView(this);
        musicWeb.setBackgroundColor(0xFF12141A);
        try {
            musicWeb.getSettings().setJavaScriptEnabled(true);
            musicWeb.getSettings().setDomStorageEnabled(true);
            musicWeb.getSettings().setUserAgentString(musicWeb.getSettings().getUserAgentString());
        } catch (Throwable ignored) { }
        musicWeb.setWebViewClient(new android.webkit.WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(android.webkit.WebView v, String url) { return openInAnghami(url); }
            @Override public boolean shouldOverrideUrlLoading(android.webkit.WebView v, android.webkit.WebResourceRequest r) {
                return r != null && openInAnghami(r.getUrl().toString());
            }
        });
        LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(-1, 0, 1f);
        wlp.topMargin = (int) (10 * s);
        card.addView(musicWeb, wlp);

        int vw = root.getWidth() > 0 ? root.getWidth() : (int) (1024 * s);
        int vh = root.getHeight() > 0 ? root.getHeight() : (int) (600 * s);
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(
                Math.min((int) (720 * s), vw - (int) (40 * s)), Math.min(vh - (int) (30 * s), (int) (500 * s)));
        clp.gravity = Gravity.CENTER;
        scrim.addView(card, clp);
        root.addView(scrim, new FrameLayout.LayoutParams(-1, -1));
        musicPanel = scrim;

        go.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { musicSearch(q.getText().toString()); } });
        musicSearch("");
    }

    private void musicSearch(String text) {
        if (musicWeb == null) return;
        String t = text == null ? "" : text.trim();
        if (t.length() == 0) { musicWeb.loadUrl("https://play.anghami.com/"); return; }
        musicWeb.loadUrl("https://play.anghami.com/search?query=" + android.net.Uri.encode(t));
    }

    private void closeMusicPanel() {
        if (musicPanel == null || root == null) return;
        try { if (musicWeb != null) { musicWeb.stopLoading(); musicWeb.destroy(); } } catch (Throwable ignored) { }
        musicWeb = null;
        try { root.removeView(musicPanel); } catch (Throwable ignored) { }
        musicPanel = null;
    }

    /** true si la app puede leer las sesiones de musica (acceso a notificaciones concedido). */
    private boolean notifAccess() {
        if (MediaListener.connected) return true;
        try {
            String s = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
            return s != null && s.contains(new ComponentName(this, MediaListener.class).flattenToString());
        } catch (Throwable e) { return false; }
    }

    /** Si el enlace del WebView es una cancion/album/artista, se abre en la app de Anghami. */
    private boolean openInAnghami(String url) {
        if (url == null) return false;
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("play\\.anghami\\.com/(song|album|artist|playlist)/([A-Za-z0-9_\\-]+)").matcher(url);
        if (!m.find()) return false;
        String deep = "anghami://" + m.group(1) + "/" + m.group(2);
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(deep));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
            closeMusicPanel();
            return true;
        } catch (Throwable ignored) { }
        return false;
    }

    // mapa 3D (MapLibre) - la clase GlMap solo existe en la edicion Elsadek

    private boolean glMapAvailable() {
        try { Class.forName("com.stradaos.launcher.GlMap"); return true; } catch (Throwable e) { return false; }
    }

    private boolean openGlMap() {
        try {
            Class<?> c = Class.forName("com.stradaos.launcher.GlMap");
            Object r = c.getMethod("open", android.app.Activity.class, double.class, double.class)
                        .invoke(null, this, wLat, wLon);
            return Boolean.TRUE.equals(r);
        } catch (Throwable e) { return false; }
    }

    private void buildAaCardRest(FrameLayout card) {
        LinearLayout topRow = new LinearLayout(this);
        topRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout tag = new LinearLayout(this);
        tag.setGravity(Gravity.CENTER_VERTICAL);
        tag.setBackground(round((CARD & 0x00FFFFFF) | 0xE0000000, 12));
        tag.setPadding((int) (12 * s), (int) (7 * s), (int) (12 * s), (int) (7 * s));
        tag.addView(icon("my_location", 16), new LinearLayout.LayoutParams((int) (16 * s), (int) (16 * s)));
        mapTagTv = tv("Buscando GPS…", 13, TEXT, true);
        mapTagTv.setPadding((int) (8 * s), 0, 0, 0);
        tag.addView(mapTagTv);
        topRow.addView(tag);
        tag.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { fixGps(); }
        });

        LinearLayout goBtn = new LinearLayout(this);
        goBtn.setGravity(Gravity.CENTER_VERTICAL);
        goBtn.setBackground(round((CARD & 0x00FFFFFF) | 0xE0000000, 12));
        goBtn.setPadding((int) (10 * s), (int) (7 * s), (int) (12 * s), (int) (7 * s));
        ImageView goIc = icon("navigation", 16);
        goIc.setColorFilter(RED);
        goBtn.addView(goIc, new LinearLayout.LayoutParams((int) (16 * s), (int) (16 * s)));
        TextView goTv = tv(extrasOn() ? "حدد وجهتك" : "Ir a…", 13, TEXT, true);
        goTv.setPadding((int) (6 * s), 0, 0, 0);
        goBtn.addView(goTv);
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(-2, -2);
        glp.leftMargin = (int) (8 * s);
        topRow.addView(goBtn, glp);
        goBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { openNavSearch(); }
        });
        if (!prefs.getBoolean("map_live", true) || (!extrasOn() && !"internal".equals(prefs.getString("nav_app", null)))) goBtn.setVisibility(View.GONE);
        navSearchBtn = goBtn;
        // «3D»: mapa MapLibre (solo existe en la edicion Elsadek; en StradaOS normal el boton no aparece)
        if (extrasOn() && SDK >= 21 && glMapAvailable()) {
            LinearLayout m3 = new LinearLayout(this);
            m3.setGravity(Gravity.CENTER_VERTICAL);
            m3.setBackground(round((CARD & 0x00FFFFFF) | 0xE0000000, 12));
            m3.setPadding((int) (10 * s), (int) (7 * s), (int) (12 * s), (int) (7 * s));
            ImageView mi = icon("public", 16);
            mi.setColorFilter(RED);
            m3.addView(mi, new LinearLayout.LayoutParams((int) (16 * s), (int) (16 * s)));
            TextView mt = tv("3D", 13, TEXT, true);
            mt.setPadding((int) (6 * s), 0, 0, 0);
            m3.addView(mt);
            LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(-2, -2);
            mlp.leftMargin = (int) (8 * s);
            topRow.addView(m3, mlp);
            m3.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                if (!openGlMap()) toast("الخريطة 3D مش متاحة");
            } });
        }
        if (extrasOn()) {   // «P»: أماكن الركن المحفوظة
            LinearLayout pk = new LinearLayout(this);
            pk.setGravity(Gravity.CENTER_VERTICAL);
            pk.setBackground(round((CARD & 0x00FFFFFF) | 0xE0000000, 12));
            pk.setPadding((int) (11 * s), (int) (5 * s), (int) (11 * s), (int) (5 * s));
            TextView pt = tv("P", 17, RED, true);
            pk.addView(pt);
            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(-2, -2);
            plp.leftMargin = (int) (8 * s);
            topRow.addView(pk, plp);
            pk.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { parkOpenPanel(); } });
            pk.setOnLongClickListener(new View.OnLongClickListener() { public boolean onLongClick(View v) { parkSaveHere(); return true; } });
        }
        if (extrasOn()) {   // video dentro de esta tarjeta
            FrameLayout vb = new FrameLayout(this);
            vb.setBackground(round((CARD & 0x00FFFFFF) | 0xE0000000, 12));
            ImageView vi = icon("ondemand_video", 18);
            vi.setColorFilter(RED);
            FrameLayout.LayoutParams vlp = new FrameLayout.LayoutParams((int) (18 * s), (int) (18 * s));
            vlp.gravity = Gravity.CENTER;
            vb.addView(vi, vlp);
            LinearLayout.LayoutParams vblp = new LinearLayout.LayoutParams((int) (40 * s), (int) (32 * s));
            vblp.leftMargin = (int) (8 * s);
            topRow.addView(vb, vblp);
            vb.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { openVideo(); } });
        }
        // «Reintentar»: mismo lugar que «Elige tu destino», visible solo cuando la ruta falló
        retryBtn = tv("↻ " + I18n.t("Reintentar"), 14, Color.WHITE, true);
        retryBtn.setBackground(round(0xFFE8572A, 12));
        retryBtn.setPadding((int) (14 * s), (int) (7 * s), (int) (14 * s), (int) (7 * s));
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-2, -2);
        rlp.leftMargin = (int) (8 * s);
        topRow.addView(retryBtn, rlp);
        retryBtn.setVisibility(retryDest != null && extrasOn() ? View.VISIBLE : View.GONE);
        if (retryDest != null && extrasOn()) goBtn.setVisibility(View.GONE);
        retryBtn.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            if (retryDest == null) return;
            List<Nav.Place> st = retryStops != null ? retryStops : new ArrayList<Nav.Place>();
            Nav.Place d = retryDest;
            boolean a = retryAlt;
            showRetry(null, null, false);
            startRouteWithStops(st, d, a);
        }});
        retryBtn.setOnLongClickListener(new View.OnLongClickListener() { public boolean onLongClick(View v) {
            showRetry(null, null, false); return true; }});   // dejarlo presionado: olvidar ese destino
        mapTagBox = topRow;
        placeWrap(card, topRow, 16, 16);

        LinearLayout hud = new LinearLayout(this);
        hud.setOrientation(LinearLayout.HORIZONTAL);
        hud.setGravity(Gravity.CENTER_VERTICAL);
        hud.setBackground(round((CARD & 0x00FFFFFF) | 0xEB000000, 16));
        hud.setPadding((int) (10 * s), (int) (8 * s), (int) (10 * s), (int) (8 * s));
        FrameLayout turnBox = new FrameLayout(this);
        turnBox.setBackground(round(RED, 12));
        navTurnIc = new Nav.ManeuverView(this);
        turnBox.addView(navTurnIc, new FrameLayout.LayoutParams(-1, -1));
        hud.addView(turnBox, new LinearLayout.LayoutParams((int) (48 * s), (int) (48 * s)));
        LinearLayout hudMid = new LinearLayout(this);
        hudMid.setOrientation(LinearLayout.VERTICAL);
        hudMid.setPadding((int) (12 * s), 0, (int) (8 * s), 0);
        LinearLayout hudTop = new LinearLayout(this);
        hudTop.setGravity(Gravity.CENTER_VERTICAL);
        navDistTv = tv("", 19, TEXT, true);
        hudTop.addView(navDistTv, new LinearLayout.LayoutParams(0, -2, 1));
        navEtaTv = tv("", 12, MUTED, false);
        navEtaTv.setGravity(Gravity.RIGHT);
        navEtaTv.setPadding((int) (8 * s), (int) (2 * s), (int) (4 * s), (int) (2 * s));
        navEtaTv.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                boolean clock = !prefs.getBoolean("nav_eta_clock", false);
                prefs.edit().putBoolean("nav_eta_clock", clock).apply();
                updateNavHud();
                toast(clock ? "Mostrando hora de llegada" : "Mostrando tiempo restante");
            }
        });
        hudTop.addView(navEtaTv);
        hudMid.addView(hudTop);
        navStepTv = tv("", 13, SOFT, false);
        navStepTv.setSingleLine(false);
        navStepTv.setMaxLines(2);
        navStepTv.setPadding(0, (int) (2 * s), 0, 0);
        hudMid.addView(navStepTv);
        hud.addView(hudMid, new LinearLayout.LayoutParams(0, -2, 1));
        TextView stopBtn = tv("✕", 14, TEXT, true);
        stopBtn.setGravity(Gravity.CENTER);
        stopBtn.setBackground(round(BTN, 17));
        hud.addView(stopBtn, new LinearLayout.LayoutParams((int) (34 * s), (int) (34 * s)));
        stopBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { stopInternalNav(); }
        });
        hud.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { openNavMenu(); }
        });
        navHud = hud;
        place(card, hud, 12, 12, mapW - 24, 72);

        // 2.18: qué botones de conexión se ven (Reinaldo, MIGSGx #12). Con uno o ninguno, el clima usa el espacio libre.
        String cm = prefs.getString("conn_buttons", "both");
        boolean showAa = "both".equals(cm) || "aa".equals(cm), showCp = "both".equals(cm) || "cp".equals(cm);
        int nBtn = (showAa ? 1 : 0) + (showCp ? 1 : 0);
        boolean wx = false;   // 2.23.0.121 (Mohamed): el clima salió del mapa; ahora vive junto a los botones de volumen
        boolean hasPanel = nBtn > 0 || wx;
        // الكاميرا بتركز العربية في اللي بيبان من الخريطة، مش في الكارت كله (اللوحة بتغطي 96 تحت)
        LiveMapView.bottomInset = hasPanel && prefs.getBoolean("aa_panel_open", true) ? 96 * s : 0;
        final float panelY = hasPanel ? mapH - 96 : mapH, panelW = mapW - 24 - insL - insR;
        final FrameLayout panel = new FrameLayout(this);
        panel.setBackground(round((CARD & 0x00FFFFFF) | 0xEB000000, 16));
        place(card, panel, 12 + insL, panelY, panelW, 84);
        if (!hasPanel) panel.setVisibility(View.GONE);

        // botón redondo del navegador: tamaño, lado u oculto (Tinoyevski #18, Andrés). Normal = el de siempre.
        int nbSize = prefs.getInt("nav_btn_size", 0);   // 0 normal, 1 grande, 2 muy grande, 3 oculto
        float nb = nbSize == 1 ? 68 : nbSize == 2 ? 84 : 52;
        String nbSide = prefs.getString("nav_btn_side", "auto");
        boolean nbLeft = "left".equals(nbSide) || ("auto".equals(nbSide) && playerLeft);
        final View navBtn = circleIcon("map", nb, nb / 2, (CARD & 0x00FFFFFF) | 0xEB000000);
        place(card, navBtn, nbLeft ? 12 + insL : mapW - 12 - nb - insR, panelY - 12 - nb, nb, nb);
        if (nbSize == 3) navBtn.setVisibility(View.GONE);
        // Elsadek Car: «Volver a tu ubicación» — círculo amarillo 3D grande del otro lado del botón del navegador
        View recBtn = null;
        if (extrasOn() && liveMap != null) {
            float rb = 64;
            recBtn = big3dCircle("my_location", rb, 0xFFFFC21A, 0xFF3A2A00);
            place(card, recBtn, nbLeft ? mapW - 12 - rb - insR : 12 + insL, panelY - 12 - rb, rb, rb);
            recBtn.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                if (liveMap != null) { liveMap.clearPin(); liveMap.recenter(); }
            }});
        }
        // 2.20 (Daniel): mini velocímetro sobre el mapa cuando la tarjeta del vehículo está oculta
        mapGauge = null;
        boolean gaugeTopLeft = false;
        if (!showCar && carSpeed && prefs.getBoolean("map_gauge", false)) {
            FrameLayout gb = new FrameLayout(this);
            gb.setBackground(round((CARD & 0x00FFFFFF) | 0xE0000000, 66));
            mapGauge = new Gauge(this, s);
            mapGauge.setColors(RED, TEXT, SOFT);
            mapGauge.setUnit(useMph());
            mapGauge.setSmall(true);
            gb.addView(mapGauge, new FrameLayout.LayoutParams(-1, -1));
            // tamaño (pequeño/normal/grande) limitado para que en pantallas bajas no tape el mapa
            int gsz = prefs.getInt("map_gauge_size", 1);
            float gs = gsz == 0 ? 108 : gsz == 2 ? 160 : 132;
            gs = Math.min(gs, Math.min(mapH * 0.45f, mapW * 0.42f));
            gb.setBackground(round((CARD & 0x00FFFFFF) | 0xE0000000, gs / 2));
            // esquina: automático = arriba, en el lado contrario al botón del navegador (como antes)
            String corner = prefs.getString("map_gauge_corner", "auto");
            if ("auto".equals(corner)) corner = nbLeft ? "tr" : "tl";
            boolean gLeft = corner.endsWith("l"), gBottom = corner.startsWith("b");
            gaugeTopLeft = gLeft && !gBottom;
            float gx = gLeft ? 12 : mapW - 12 - gs, gy = 52;
            if (gBottom) gx = gLeft ? 12 + insL : mapW - 12 - gs - insR;
            if (gBottom) {
                gy = Math.max(52, panelY - 12 - gs);
                // abajo del mismo lado que el botón del navegador: se corre hacia adentro para no taparlo
                if (nbSize != 3 && gLeft == nbLeft) gx = gLeft ? 12 + insL + nb + 12 : mapW - 12 - gs - insR - nb - 12;
                mapGaugeBox = gb;
            } else mapGaugeBox = null;
            place(card, gb, gx, gy, gs, gs);
        } else mapGaugeBox = null;

        FrameLayout laneBox = new FrameLayout(this);
        laneBox.setBackground(round((CARD & 0x00FFFFFF) | 0xEB000000, 10));
        laneBox.setPadding((int) (6 * s), (int) (4 * s), (int) (6 * s), (int) (4 * s));
        navLaneView = new Nav.LaneStripView(this);
        navLaneView.setColors(TEXT, (MUTED & 0x00FFFFFF) | 0x66000000, BTN);
        laneBox.addView(navLaneView, new FrameLayout.LayoutParams(-1, -1));
        laneBox.setVisibility(View.GONE);
        navLaneBox = laneBox;
        float laneW = Math.min(184, Math.max(110, mapW - 140));
        place(card, laneBox, (mapW - laneW) * 0.5f, 92, laneW, 30);

        speedSignTv = tv("", 15, 0xFF181A1F, true);
        speedSignTv.setGravity(Gravity.CENTER);
        speedSignTv.setVisibility(View.GONE);
        float sdx = gaugeTopLeft ? mapW - 58 : 12;
        place(card, speedSignTv, sdx, 92, 46, 46);

        camBadgeTv = tv("", 11, Color.WHITE, true);
        camBadgeTv.setBackground(round(0xFFD92B2B, 10));
        camBadgeTv.setPadding((int) (8 * s), (int) (3 * s), (int) (8 * s), (int) (3 * s));
        camBadgeTv.setVisibility(View.GONE);
        placeWrap(card, camBadgeTv, gaugeTopLeft ? Math.max(12, mapW - 108) : 12, 144);

        updateNavHud();
        navBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { openNavApp(); }
        });
        navBtn.setOnLongClickListener(new View.OnLongClickListener() {
            public boolean onLongClick(View v) { pickFor("nav_app", "Navegación"); return true; }
        });

        float slotW = (panelW - 28) / 2, fullW = panelW - 20;
        View aa = null, cp = null;
        aaBtnTv = null; aaSubTv = null; cpSubTv = null;
        float x = 10;
        if (showAa) {
            aa = projButton("navigation", "Android Auto", RED, true);
            aaBtnTv = (TextView) aa.getTag();
            float w = nBtn == 2 || wx ? slotW : fullW;
            place(panel, aa, x, 10, w, 64);
            x += w + 8;
        }
        if (showCp) {
            cp = projButton("phone_iphone", "CarPlay", BTN, false);
            cpSubTv = (TextView) cp.getTag();
            float w = nBtn == 2 || wx ? slotW : fullW;
            place(panel, cp, x, 10, w, 64);
            x += w + 8;
        }
        aaSubTv = aaBtnTv;
        panelWx = null;
        // 2.23.0.121: la franja del clima ya no se dibuja dentro del mapa (ver QuickBar)

        // Android Auto / CarPlay plegables: una flechita los esconde para ver todo el mapa (Druids07, idea de Andrés).
        // Tocar o deslizar la flechita hacia arriba los muestra; hacia abajo (o deslizar los botones) los esconde.
        final FrameLayout handle = new FrameLayout(this);
        handle.setBackground(round((CARD & 0x00FFFFFF) | 0xEB000000, 11));
        final ImageView chev = icon("chevron_right", 18);
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams((int) (18 * s), (int) (18 * s));
        clp.gravity = Gravity.CENTER;
        handle.addView(chev, clp);
        place(card, handle, 12 + insL + (panelW - 64) / 2, panelY - 28, 64, 24);
        final float shift = 96 * s;
        View[] mv0 = mapGaugeBox != null ? new View[]{panel, navBtn, handle, mapGaugeBox} : new View[]{panel, navBtn, handle};
        if (recBtn != null) { mv0 = java.util.Arrays.copyOf(mv0, mv0.length + 1); mv0[mv0.length - 1] = recBtn; }
        final View[] moving = mv0;
        if (!hasPanel) handle.setVisibility(View.GONE);
        final boolean open0 = prefs.getBoolean("aa_panel_open", true);
        for (View v : moving) v.setTranslationY(open0 ? 0 : shift);
        chev.setRotation(open0 ? 90 : -90);
        final Runnable[] setOpen = new Runnable[2];   // [0] mostrar, [1] esconder
        for (int k = 0; k < 2; k++) {
            final boolean show = k == 0;
            setOpen[k] = new Runnable() { public void run() {
                prefs.edit().putBoolean("aa_panel_open", show).apply();
                for (View v : moving) v.animate().translationY(show ? 0 : shift).setDuration(220);
                chev.animate().rotation(show ? 90 : -90).setDuration(220);
                // اللوحة وهي مقفولة مش بتغطي حاجة: الخريطة تستعيد كامل الكارت
                LiveMapView.bottomInset = show && hasPanel ? 96 * s : 0;
                if (liveMap != null) liveMap.invalidate();
            }};
        }
        handle.setOnTouchListener(new View.OnTouchListener() {
            float y0;
            public boolean onTouch(View v, MotionEvent e) {
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) { y0 = e.getRawY(); return true; }
                if (e.getActionMasked() != MotionEvent.ACTION_UP) return true;
                float d = e.getRawY() - y0;
                boolean isOpen = prefs.getBoolean("aa_panel_open", true);
                if (d < -12 * s) setOpen[0].run();
                else if (d > 12 * s) setOpen[1].run();
                else setOpen[isOpen ? 1 : 0].run();
                return true;
            }
        });
        View.OnTouchListener swipeDown = new View.OnTouchListener() {
            float x0, y0;
            public boolean onTouch(View v, MotionEvent e) {
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) { x0 = e.getRawX(); y0 = e.getRawY(); return false; }
                if (e.getActionMasked() != MotionEvent.ACTION_UP) return false;
                float dx = e.getRawX() - x0, d = e.getRawY() - y0;
                if (d < 30 * s || d < 2 * Math.abs(dx)) return false;
                MotionEvent c = MotionEvent.obtain(e);
                c.setAction(MotionEvent.ACTION_CANCEL);
                v.onTouchEvent(c);   // que no abra Android Auto/CarPlay
                c.recycle();
                setOpen[1].run();
                return true;
            }
        };
        if (panelWx != null) panelWx.setOnTouchListener(swipeDown);
        if (aa != null) {
            aa.setOnTouchListener(swipeDown);
            aa.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { openAndroidAuto(); }
            });
            aa.setOnLongClickListener(new View.OnLongClickListener() {
                public boolean onLongClick(View v) { chooseConnection(null); return true; }
            });
        }
        if (cp != null) {
            cp.setOnTouchListener(swipeDown);
            cp.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { openCarPlay(); }
            });
            cp.setOnLongClickListener(new View.OnLongClickListener() {
                public boolean onLongClick(View v) { pickFor("carplay", "CarPlay"); return true; }
            });
        }
        updateMapTag();
        mapCardRef = card;
        if (videoCard != null && extrasOn()) {   // al reconstruir el inicio, el video sigue en la tarjeta nueva
            if (videoCard.getParent() != null) ((ViewGroup) videoCard.getParent()).removeView(videoCard);
            card.addView(videoCard, new FrameLayout.LayoutParams(-1, -1));
        }
    }

    // ───────────────────────── video en la tarjeta del mapa (Elsadek Car) ─────────────────────────
    static final int REQ_VIDEO_FILES = 86;
    private VideoCard videoCard;
    private float videoTestKmh;
    private long videoTestUntil;   // pruebas: velocidad fingida para el video (las capturas)
    private FrameLayout mapCardRef;
    /** Panel «رايح فين» abierto (null = cerrado). */
    private View goPanel;

    private void openVideo() {
        if (mapCardRef == null) { toast("Activa el mapa en la pantalla de inicio"); return; }
        new TB(this, dlg()).setTitle("Video")
            .setItems(new String[]{"YouTube", I18n.t("Videos de la memoria USB")}, new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    if (w == 0) { ensureVideoCard(); videoCard.openYoutube(); }
                    else pickVideoFile();
                }
            }).setNegativeButton("Cancelar", null).show();
    }

    private void ensureVideoCard() {
        if (videoCard != null) return;
        videoCard = new VideoCard(this, s, new VideoCard.Host() {
            public void closeVideo() { Main.this.closeVideo(); }
            public void pickVideoFile() { Main.this.pickVideoFile(); }
        });
        mapCardRef.addView(videoCard, new FrameLayout.LayoutParams(-1, -1));
        // los botones 3D del mapa tienen elevación: el video va encima de ellos
        if (android.os.Build.VERSION.SDK_INT >= 21) videoCard.setElevation(40 * s);
        videoCard.setSpeed(lastOk ? lastKmh : 0, prefs.getInt("video_limit", 15), "pause".equals(prefs.getString("video_moving", "audio")));
    }

    private void closeVideo() {
        if (videoCard == null) return;
        videoCard.destroy();
        if (videoCard.getParent() != null) ((ViewGroup) videoCard.getParent()).removeView(videoCard);
        videoCard = null;
    }

    private void pickVideoFile() {
        if (mapCardRef == null) return;
        if (android.os.Build.VERSION.SDK_INT >= 23
                && checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            if (!prefs.getBoolean("video_perm_asked", false)) {
                prefs.edit().putBoolean("video_perm_asked", true).apply();
                requestPermissions(new String[]{android.Manifest.permission.READ_EXTERNAL_STORAGE}, REQ_VIDEO_FILES);
                return;
            }
        }
        final ProgressDialogLite pd = new ProgressDialogLite("Buscando videos…");
        new Thread(new Runnable() { public void run() {
            final List<File> found = new ArrayList<File>();
            scanned.clear();
            File ext = android.os.Environment.getExternalStorageDirectory();
            for (String r : new String[]{ext.getAbsolutePath(), "/mnt", "/storage", "/udisk", "/mnt/usb_storage"}) scanVideos(new File(r), 5, found);
            Collections.sort(found, new Comparator<File>() { public int compare(File a, File b) { return a.getName().compareToIgnoreCase(b.getName()); } });
            runOnUiThread(new Runnable() { public void run() {
                pd.dismiss();
                if (found.isEmpty()) { toast("No encontré videos. Pon la memoria USB con videos (.mp4, .mkv…)"); return; }
                String[] names = new String[found.size()];
                for (int i = 0; i < names.length; i++) names[i] = found.get(i).getName();
                new TB(Main.this, dlg()).setTitle(I18n.t("Videos de la memoria USB") + " (" + names.length + ")")
                    .setItems(names, new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
                        ensureVideoCard();
                        videoCard.openFiles(found, w);
                    }}).setNegativeButton("Cancelar", null).show();
            }});
        }}).start();
    }

    private void scanVideos(File dir, int depth, List<File> out) {
        if (depth < 0 || dir == null || out.size() > 500) return;
        try { if (!scanned.add(dir.getCanonicalPath())) return; } catch (Throwable ignored) { }
        File[] fs = dir.listFiles();
        if (fs == null) return;
        for (File f : fs) {
            String n = f.getName().toLowerCase(ES);
            if (f.isFile() && !n.startsWith(".") && f.length() > 100000 && (n.endsWith(".mp4") || n.endsWith(".mkv") || n.endsWith(".avi")
                    || n.endsWith(".3gp") || n.endsWith(".webm") || n.endsWith(".mov") || n.endsWith(".m4v") || n.endsWith(".ts"))) out.add(f);
        }
        for (File f : fs) {
            String n = f.getName();
            if (f.isDirectory() && !n.startsWith(".") && !"Android".equals(n) && !"LOST.DIR".equals(n) && !"StradaDiag".equals(n)) scanVideos(f, depth - 1, out);
        }
    }

    /**
     * Clima en el panel del mapa (2.18, Reinaldo): ícono, temperatura, estado y máx/mín. A todo el ancho (sin botones
     * de conexión) también muestra las próximas horas. Tocarlo abre el detalle.
     */
    private void buildPanelWeather(FrameLayout panel, float x, float w, boolean wide) {
        LinearLayout b = new LinearLayout(this);
        b.setGravity(Gravity.CENTER_VERTICAL);
        b.setBackground(round(BTN, 14));
        b.setPadding((int) (12 * s), 0, (int) (10 * s), 0);
        panelWxIc = icon("cloud", 30);
        b.addView(panelWxIc, new LinearLayout.LayoutParams((int) (30 * s), (int) (30 * s)));
        panelWxTemp = tv("--°", 22, TEXT, true);
        panelWxTemp.setPadding((int) (8 * s), 0, (int) (8 * s), 0);
        b.addView(panelWxTemp);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        panelWxDesc = tv("Clima", 13, TEXT, true);
        panelWxHiLo = tv("", 11, MUTED, false);
        panelWxHiLo.setPadding(0, (int) (3 * s), 0, 0);
        col.addView(panelWxDesc);
        col.addView(panelWxHiLo);
        b.addView(col, new LinearLayout.LayoutParams(0, -2, 1));
        panelWxHours = null;
        if (wide) {
            panelWxHours = new LinearLayout(this);
            panelWxHours.setGravity(Gravity.CENTER_VERTICAL | Gravity.RIGHT);
            b.addView(panelWxHours, new LinearLayout.LayoutParams(-2, -1));
        }
        place(panel, b, x, 10, w, 64);
        b.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { showWeatherDetail(); } });
        panelWx = b;
        showPanelWeather();
    }

    private String deg(double t) { return I18n.integer(Math.round(t)) + "°"; }

    private String hourLabel(int hh) {
        String fmt = prefs.getString("clock", "auto");
        boolean h24 = "24".equals(fmt) || ("auto".equals(fmt) && android.text.format.DateFormat.is24HourFormat(this));
        Calendar c = Calendar.getInstance();
        c.set(Calendar.HOUR_OF_DAY, hh);
        c.set(Calendar.MINUTE, 0);
        return I18n.sdf(h24 ? "HH:mm" : "h a").format(c.getTime());
    }

    private void showPanelWeather() {
        if (panelWx == null) return;
        Weather.Now n = weatherNow;
        if (n == null) {
            panelWxIc.setImageBitmap(asset("ic/cloud.png"));
            panelWxTemp.setText("--°");
            panelWxDesc.setText(I18n.t("Clima"));
            panelWxHiLo.setText(I18n.t(Double.isNaN(wLat) ? "Esperando la ubicación…" : "Cargando…"));
            if (panelWxHours != null) panelWxHours.removeAllViews();
            return;
        }
        panelWxIc.setImageBitmap(asset("ic/" + Weather.icon(n.code, n.day) + ".png"));
        panelWxTemp.setText(deg(n.temp));
        panelWxDesc.setText(I18n.t(Weather.describe(n.code)));
        Weather.Day d = n.today();
        String hl = d != null ? I18n.t("Máx " + deg(d.hi) + " · Mín " + deg(d.lo)) : (n.city != null ? n.city : "");
        panelWxHiLo.setText(hl);
        if (panelWxHours != null) {
            panelWxHours.removeAllViews();
            for (int i = 1; i < n.hours.size() && i <= 3; i++) {
                Weather.Hour hr = n.hours.get(i);
                LinearLayout c = new LinearLayout(this);
                c.setOrientation(LinearLayout.VERTICAL);
                c.setGravity(Gravity.CENTER_HORIZONTAL);
                c.addView(tv(hourLabel(hr.hour), 10, MUTED, false));
                ImageView ic = icon(Weather.icon(hr.code, hr.day), 16);
                c.addView(ic, new LinearLayout.LayoutParams((int) (16 * s), (int) (16 * s)));
                c.addView(tv(deg(hr.temp), 12, TEXT, true));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams((int) (52 * s), -2);
                panelWxHours.addView(c, lp);
            }
        }
    }

    /** Probabilidad de lluvia con el ícono del paraguas (vacío si no va a llover). */
    private View rainView(int pct, float size, int gravity) {
        LinearLayout l = new LinearLayout(this);
        l.setGravity(gravity);
        if (pct > 0) {
            ImageView u = icon("umbrella", size);
            u.setAlpha(0.6f);
            l.addView(u, new LinearLayout.LayoutParams((int) (size * s), (int) (size * s)));
            TextView t = tv(I18n.integer(pct) + "%", size, MUTED, false);
            t.setPadding((int) (3 * s), 0, 0, 0);
            l.addView(t);
        } else l.addView(tv(" ", size, MUTED, false));
        return l;
    }

    /** Detalle del clima: ahora, próximas horas y los próximos días (tocando el clima de arriba o el del panel). */
    private void showWeatherDetail() {
        final Weather.Now n = weatherNow;
        if (!prefs.getBoolean("weather_on", true)) { toast("El clima está apagado en Ajustes → Mapa y clima"); return; }
        if (n == null) { toast(Double.isNaN(wLat) ? "Esperando la ubicación para el clima…" : "Cargando el clima…"); refreshWeatherNow(); return; }
        int pad = (int) (20 * s);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(pad, pad / 2, pad, pad / 2);

        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(icon(Weather.icon(n.code, n.day), 48), new LinearLayout.LayoutParams((int) (48 * s), (int) (48 * s)));
        TextView big = tv(deg(n.temp) + n.unit, 40, TEXT, true);
        big.setPadding((int) (14 * s), 0, (int) (16 * s), 0);
        head.addView(big);
        LinearLayout hc = new LinearLayout(this);
        hc.setOrientation(LinearLayout.VERTICAL);
        hc.addView(tv(Weather.describe(n.code), 17, TEXT, true));
        StringBuilder extra = new StringBuilder();
        if (!Double.isNaN(n.feels)) extra.append(I18n.t("Sensación " + deg(n.feels)));
        if (n.humidity >= 0) extra.append(extra.length() > 0 ? " · " : "").append(I18n.t("Humedad " + I18n.integer(n.humidity) + "%"));
        if (!Double.isNaN(n.wind)) extra.append(extra.length() > 0 ? " · " : "").append(I18n.t("Viento " + I18n.integer(Math.round(n.wind)) + " " + n.windUnit));
        TextView ex2 = tv(extra.toString(), 13, MUTED, false);
        ex2.setSingleLine(false);
        ex2.setPadding(0, (int) (4 * s), 0, 0);
        hc.addView(ex2);
        head.addView(hc, new LinearLayout.LayoutParams(0, -2, 1));
        if (extrasOn() && n.city != null && !n.city.trim().isEmpty()) {
            TextView city = tv(n.city.trim(), 17, TEXT, true);
            city.setSingleLine(false);
            city.setEllipsize(null);
            city.setIncludeFontPadding(true);
            city.setPadding(0, 0, 0, (int) (5 * s));
            box.addView(city, new LinearLayout.LayoutParams(-1, -2));
        }
        box.addView(head);

        if (!n.hours.isEmpty()) {
            TextView ht = tv("PRÓXIMAS HORAS", 11, MUTED, true);
            ht.setPadding(0, (int) (16 * s), 0, (int) (6 * s));
            box.addView(ht);
            android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(this);
            hs.setHorizontalScrollBarEnabled(false);
            LinearLayout hrow = new LinearLayout(this);
            for (int i = 0; i < n.hours.size(); i++) {
                Weather.Hour hr = n.hours.get(i);
                LinearLayout c = new LinearLayout(this);
                c.setOrientation(LinearLayout.VERTICAL);
                c.setGravity(Gravity.CENTER_HORIZONTAL);
                c.addView(tv(i == 0 ? I18n.t("Ahora") : hourLabel(hr.hour), 11, MUTED, false));
                c.addView(icon(Weather.icon(hr.code, hr.day), 22), new LinearLayout.LayoutParams((int) (22 * s), (int) (22 * s)));
                c.addView(tv(deg(hr.temp), 14, TEXT, true));
                c.addView(rainView(hr.rain, 10, Gravity.CENTER_HORIZONTAL));
                hrow.addView(c, new LinearLayout.LayoutParams((int) (64 * s), -2));
            }
            hs.addView(hrow);
            box.addView(hs);
        }
        if (n.days.size() > 1) {
            TextView dt = tv("PRÓXIMOS DÍAS", 11, MUTED, true);
            dt.setPadding(0, (int) (14 * s), 0, (int) (4 * s));
            box.addView(dt);
            java.text.SimpleDateFormat in = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US);
            for (int i = 0; i < n.days.size(); i++) {
                Weather.Day d = n.days.get(i);
                String name;
                if (i == 0) name = I18n.t("Hoy");
                else {
                    try { name = I18n.sdf("EEEE").format(in.parse(d.date)); } catch (Throwable e) { name = d.date; }
                    if (name.length() > 0) name = Character.toUpperCase(name.charAt(0)) + name.substring(1);
                }
                LinearLayout r = new LinearLayout(this);
                r.setGravity(Gravity.CENTER_VERTICAL);
                r.setPadding(0, (int) (4 * s), 0, (int) (4 * s));
                r.addView(tv(name, 14, TEXT, false), new LinearLayout.LayoutParams(0, -2, 1));
                r.addView(icon(Weather.icon(d.code, true), 20), new LinearLayout.LayoutParams((int) (20 * s), (int) (20 * s)));
                r.addView(rainView(d.rain, 12, Gravity.RIGHT | Gravity.CENTER_VERTICAL), new LinearLayout.LayoutParams((int) (64 * s), -2));
                TextView t = tv(deg(d.hi) + " / " + deg(d.lo), 14, TEXT, true);
                t.setGravity(Gravity.RIGHT);
                r.addView(t, new LinearLayout.LayoutParams((int) (100 * s), -2));
                box.addView(r);
            }
        }
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.addView(box);
        new TB(this, dlg())
            .setTitle(n.city != null ? n.city : I18n.t("Clima"))
            .setView(sv)
            .setPositiveButton("Cerrar", null)
            .show();
    }

    /** Botón de proyección: ícono + título + subtítulo (el subtítulo se guarda en getTag()). */
    private View projButton(String ic, String title, int color, boolean filled) {
        LinearLayout b = new LinearLayout(this);
        b.setGravity(Gravity.CENTER_VERTICAL);
        b.setBackground(round(color, 14));
        b.setPadding((int) (12 * s), 0, (int) (8 * s), 0);
        ImageView pic = icon(ic, 26);
        if (filled) pic.clearColorFilter();
        b.addView(pic, new LinearLayout.LayoutParams((int) (26 * s), (int) (26 * s)));
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding((int) (10 * s), 0, 0, 0);
        col.addView(tv(title, 15, filled ? Color.WHITE : TEXT, true));
        TextView sub = tv("", 11, filled ? 0xD9FFFFFF : MUTED, false);
        sub.setPadding(0, (int) (3 * s), 0, 0);
        col.addView(sub);
        b.addView(col, new LinearLayout.LayoutParams(-1, -2));
        b.setTag(sub);
        return b;
    }

    // ── mapa en vivo ──

    private void seedLastLocation() {
        Location best = null;
        for (String p : new String[]{LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, "passive"}) {
            try {
                Location l = lm.getLastKnownLocation(p);
                if (l != null && (best == null || l.getTime() > best.getTime())) best = l;
            } catch (Throwable ignored) { }
        }
        if (best != null) feedMap(best);
    }

    private void feedMap(Location l) {
        if (l != null) {
            wLat = l.getLatitude(); wLon = l.getLongitude();
            if (Nav.active != null) {
                Nav.onLocation(this, l, useMph(), new Runnable() {
                    public void run() {
                        if (Nav.active == null) {
                            LiveMapView.headingUp = prefs.getBoolean("map_heading", false);
                            toast("Llegaste a tu destino");
                        }
                        updateNavHud();
                        if (liveMap != null) liveMap.invalidate();
                    }
                });
                updateNavHud();
            }
        }
        if (liveMap == null || l == null) return;
        float kmh = l.hasSpeed() ? l.getSpeed() * 3.6f : 0;
        liveMap.setPosition(l.getLatitude(), l.getLongitude(), l.hasBearing() && kmh > 4 ? l.getBearing() : Float.NaN, kmh);
        liveMap.setVisibility(View.VISIBLE);
        updateMapTag();
    }

    /** km/h o mph: lo elegido, o mph en EE. UU., Reino Unido, Liberia y Birmania. */
    private boolean useMph() {
        String u = prefs.getString("speed_unit", "auto");
        if ("mph".equals(u)) return true;
        if ("kmh".equals(u)) return false;
        String c = java.util.Locale.getDefault().getCountry();
        return "US".equals(c) || "GB".equals(c) || "LR".equals(c) || "MM".equals(c);
    }

    /** 0 = bien (o buscando señal), 1 = StradaOS sin permiso de ubicación, 2 = ubicación del equipo apagada. */
    private int gpsState() {
        try {
            if (SDK >= 23 && checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return 1;
        } catch (Throwable ignored) { }
        try {
            boolean gps = lm.isProviderEnabled(LocationManager.GPS_PROVIDER);
            boolean net = false;
            try { net = lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER); } catch (Throwable ignored) { }
            if (!gps && !net) return 2;
        } catch (Throwable ignored) { }
        return 0;
    }

    /** Toca el letrero del mapa: pide el permiso o abre los ajustes de ubicación según la causa. */
    private void fixGps() {
        int st = gpsState();
        if (st == 1) {
            boolean asked = false;
            if (!prefs.getBoolean("loc_asked", false)) {
                try { asked = !Modern.ensurePermissions(this, 78); } catch (Throwable ignored) { }
            }
            if (!asked) {
                try {
                    startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    toast("Permisos → Ubicación → Permitir");
                } catch (Throwable e) { toast("Activa la ubicación para StradaOS en los ajustes de la pantalla"); }
            }
            prefs.edit().putBoolean("loc_asked", true).apply();
        } else if (st == 2) {
            try {
                startActivity(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                toast("Activa la ubicación (GPS)");
            } catch (Throwable e) { toast("Activa la ubicación (GPS) en los ajustes de la pantalla"); }
        } else {
            showMapDiag();
        }
    }

    /** Diagnóstico del mapa con la causa del GPS arriba. */
    private String mapDiag() {
        int st = gpsState();
        boolean gpsOn = false, netOn = false;
        try { gpsOn = lm.isProviderEnabled(LocationManager.GPS_PROVIDER); } catch (Throwable ignored) { }
        try { netOn = lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER); } catch (Throwable ignored) { }
        boolean hasGps = false;
        try { hasGps = lm.getProvider(LocationManager.GPS_PROVIDER) != null; } catch (Throwable ignored) { }
        long ago = lastFixAny > 0 ? (SystemClock.elapsedRealtime() - lastFixAny) / 1000 : -1;
        String head = "Permiso de ubicación: " + (st == 1 ? "NO (toca el letrero del mapa)" : "sí")
            + "\nGPS del equipo: " + (!hasGps ? "no encontrado" : gpsOn ? "encendido" : "apagado")
            + " · ubicación por red: " + (netOn ? "encendida" : "apagada")
            + "\nÚltima señal: " + (ago < 0 ? "ninguna desde que abrió StradaOS" : ago < 120 ? "hace " + ago + " s" : "hace " + (ago / 60) + " min")
            + (gpsStartAt > 0 ? "\nBuscando desde hace " + ((SystemClock.elapsedRealtime() - gpsStartAt) / 60000) + " min" : "");
        return I18n.lines(head + "\n\n" + (liveMap != null ? liveMap.diag() : "Mapa en vivo apagado"));
    }

    private void showMapDiag() {
        new TB(this, dlg()).diag().setTitle("Diagnóstico del mapa").setMessage(mapDiag()).setPositiveButton("OK", null).show();
    }

    private void updateMapTag() {
        if (mapTagTv == null) return;
        boolean live = lastFix > 0;
        int st = gpsState();
        if (!prefs.getBoolean("map_live", true)) mapTagTv.setText(I18n.t("Mapa en vivo apagado"));
        else if (!live && st == 1) mapTagTv.setText(I18n.t("Sin permiso de ubicación · toca aquí"));
        else if (!live && st == 2) mapTagTv.setText(I18n.t("Ubicación apagada · toca aquí"));
        else if (liveMap == null || !liveMap.hasFix())
            mapTagTv.setText(I18n.t(gpsStartAt > 0 && SystemClock.elapsedRealtime() - gpsStartAt > 180000 ? "Sin señal GPS · toca aquí" : "Buscando GPS…"));
        else if (liveMap.usingFile()) mapTagTv.setText(I18n.t(live ? "Mapa sin conexión" : "Sin señal GPS · mapa sin conexión"));
        else if (liveMap.offline()) mapTagTv.setText(I18n.t(live ? "En vivo · sin internet" : "Sin señal GPS ni internet"));
        else mapTagTv.setText(I18n.t(live ? "Mapa en vivo" : "Sin señal GPS · última posición"));
    }

    /** «رايح فين» baja cuando hay ruta: si no, el segundo renglón de la indicación le pasaba por debajo. */
    private void updateGoBtnPos() {
        if (goBtnView == null) return;
        ViewGroup.LayoutParams lp = goBtnView.getLayoutParams();
        if (!(lp instanceof FrameLayout.LayoutParams)) return;
        FrameLayout.LayoutParams f = (FrameLayout.LayoutParams) lp;
        int want = (int) ((Nav.active != null ? 92 : 64) * s);
        if (f.topMargin == want) return;
        f.topMargin = want;
        goBtnView.setLayoutParams(f);
    }

    private void updateNavHud() {
        Nav.Route r = Nav.active;
        boolean mph = useMph();
        Nav.Step st = Nav.currentStep();
        if (topNavPill != null) {
            boolean showPill = r != null && (!showMap || !prefs.getBoolean("map_live", true));
            topNavPill.setVisibility(showPill ? View.VISIBLE : View.GONE);
            if (showPill) {
                if (topNavIc != null) topNavIc.setIcon(st != null ? st.icon : 0);
                if (topNavDistTv != null) {
                    String td = Nav.rerouting ? I18n.t("Recalculando…")
                        : Nav.offlineOffRoute ? Nav.fmtStepDist(Nav.offRouteM, mph)
                        : Nav.fmtStepDist(Nav.distToStepM, mph);
                    topNavDistTv.setText(td);
                }
            }
        }
        if (navHud == null || mapTagBox == null) return;
        updateGoBtnPos();
        if (r == null) {
            navHud.setVisibility(View.GONE);
            if (navLaneBox != null) navLaneBox.setVisibility(View.GONE);
            if (speedSignTv != null) speedSignTv.setVisibility(View.GONE);
            if (camBadgeTv != null) camBadgeTv.setVisibility(View.GONE);
            mapTagBox.setVisibility(View.VISIBLE);
            return;
        }
        mapTagBox.setVisibility(View.GONE);
        navHud.setVisibility(View.VISIBLE);
        if (navTurnIc != null) navTurnIc.setIcon(st != null ? st.icon : 0);
        if (navEtaTv != null) {
            String eta = Nav.fmtEta(this, Nav.remDurS, Nav.remDistM, mph);
            if ("map".equals(r.source) && r.offline) eta = eta + " · " + I18n.t("aproximada");
            int dMin = (int) Math.round(Nav.trafficDelayS / 60.0);
            if (dMin >= 1) {
                eta = eta + " (+" + dMin + " min)";
                navEtaTv.setTextColor(dMin >= 8 ? RED : 0xFFF5A623);
            } else {
                navEtaTv.setTextColor(MUTED);
            }
            navEtaTv.setText(eta);
        }
        if (navLaneBox != null && navLaneView != null) {
            // guía de carriles: para una próxima versión (opcional, sin ajuste todavía)
            if (prefs.getBoolean("nav_lanes", false) && st != null && st.lanes != null && st.lanes.length > 0 && Nav.distToStepM <= 1200) {
                navLaneView.setLanes(st.lanes);
                navLaneBox.setVisibility(View.VISIBLE);
            } else {
                navLaneBox.setVisibility(View.GONE);
            }
        }
        if (speedSignTv != null) {
            if (Nav.curSpeedLimitKmh > 0 && prefs.getBoolean("nav_speed_alert", false)) {
                int val = mph ? Math.max(5, (int) (Math.round((Nav.curSpeedLimitKmh / 1.60934) / 5.0) * 5)) : Nav.curSpeedLimitKmh;
                GradientDrawable sg = new GradientDrawable();
                sg.setShape(GradientDrawable.OVAL);
                if (Nav.speedingAlert) {
                    sg.setColor(0xFFD92B2B);
                    speedSignTv.setTextColor(Color.WHITE);
                } else {
                    sg.setColor(0xFFFDFDFE);
                    sg.setStroke(Math.max(2, (int) (4 * s)), 0xFFD92B2B);
                    speedSignTv.setTextColor(0xFF181A1F);
                }
                speedSignTv.setBackground(sg);
                speedSignTv.setText(String.valueOf(val));
                speedSignTv.setVisibility(View.VISIBLE);
            } else {
                speedSignTv.setVisibility(View.GONE);
            }
        }
        if (camBadgeTv != null) {
            if (Nav.nearbyCamera != null && Nav.nearbyCameraDistM >= 0 && prefs.getBoolean("nav_speed_cams", false)) {
                camBadgeTv.setText(I18n.t("Radar") + " · " + Nav.fmtStepDist(Nav.nearbyCameraDistM, mph));
                camBadgeTv.setVisibility(View.VISIBLE);
            } else {
                camBadgeTv.setVisibility(View.GONE);
            }
        }
        String stepTxt = st != null && st.instruction != null ? I18n.t(st.instruction) : (r.destName != null ? r.destName : "");
        if (Nav.rerouting) {
            if (navDistTv != null) navDistTv.setText(I18n.t("Recalculando…"));
            if (navStepTv != null) navStepTv.setText(stepTxt);
        } else if (Nav.offlineOffRoute) {
            if (navDistTv != null) navDistTv.setText(Nav.fmtStepDist(Nav.offRouteM, mph));
            if (navStepTv != null) navStepTv.setText(I18n.t("Sin conexión · vuelve a la ruta"));
        } else {
            if (navDistTv != null) navDistTv.setText(Nav.fmtStepDist(Nav.distToStepM, mph));
            if (navStepTv != null) navStepTv.setText(stepTxt);
        }
    }

    private void buildAudioCard() {
        final FrameLayout card = card(audX, rowY, audW, cardH, CARD);
        if (extrasOn()) {
            GradientDrawable deck = new GradientDrawable(GradientDrawable.Orientation.TL_BR, LIGHT
                ? new int[]{0xFFF6F9FF, 0xFFE6ECF7, 0xFFD5DDEA}
                : new int[]{0xFF26334E, 0xFF151D30, 0xFF101622});
            deck.setCornerRadius(20 * s);
            deck.setStroke(Math.max(1, (int) (1.15f * s)), LIGHT ? 0xFFA4B2CA : 0xFF475A79);
            card.setBackground(deck);
        }
        // contenido centrado: la tarjeta es más ancha sin la del vehículo y más alta con la barra compacta
        final float dx = (audW - 248) / 2, dy = (cardH - 380) / 2;
        final TextView audioLbl = tv("AUDIO", 11, MUTED, true);
        placeWrap(card, audioLbl, 18, 14);
        // Elsadek Car: buscar musica sin abrir Anghami (mantener pulsada la tarjeta o el boton de la lupa)
        card.setOnLongClickListener(new View.OnLongClickListener() {
            public boolean onLongClick(View v) { openMusicSearch(); return true; } });
        TextView lupa = tv("\uD83D\uDD0D", 15, TEXT, true);
        lupa.setGravity(Gravity.CENTER);
        lupa.setBackground(round(0x33FFFFFF, 14 * s));
        lupa.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { openMusicSearch(); } });
        place(card, lupa, 18, cardH - 42, 30, 30);
        sourceTv = tv("", 11, RED, true);
        sourceTv.setGravity(Gravity.RIGHT);
        sourceTv.setSingleLine(true);
        sourceTv.setPadding(0, 0, (int) (4 * s), 0);   // la última letra en negrita se recortaba en Android 11
        place(card, sourceTv, 70, 14, audW - 88, 18);   // ancho de sobra: en Android 11 «BLUETOOTH» salía cortado
        playerArt = new PlayerArt(this, s, asset("ic/music_note.png"));
        playerArt.setFancy(extrasOn());
        // Tarjeta alta (barra lateral): diseño vertical que llena el alto en vez de dejar espacio vacío (Andrés, Picanto)
        tallPlayer = cardH - 380 >= 60 || shortVertical;   // vertical bajo: el mismo diseño, calculado con el alto real
        final View prev, play, next;
        if (vertical && cardH < 240) {
            // Franja ancha (vertical sin la tarjeta del vehículo): carátula a la izquierda, canción al centro y
            // botones grandes a la derecha
            tallPlayer = false;
            float A = cardH - 28, tx = 14 + A + 18, bs = 60, ps = 78, gap = 10;
            float bx = audW - 18 - (bs * 2 + ps + gap * 2), tw = bx - tx - 12;
            place(card, playerArt, 14, 14, A, A);
            card.removeView(audioLbl);
            card.removeView(sourceTv);
            sourceTv.setGravity(Gravity.LEFT);
            place(card, sourceTv, tx, 22, tw, 18);
            trackTv = tv("Nada sonando", 20, TEXT, true);
            place(card, trackTv, tx, 46, tw, 30);
            artistTv = tv("Radio, Bluetooth o USB", 14, MUTED, false);
            place(card, artistTv, tx, 80, tw, 22);
            timePosTv = tv("", 13, MUTED, false);
            place(card, timePosTv, tx, 108, tw, 20);
            prev = circleIcon("skip_previous", bs, bs / 2, BTN);
            play = circleIcon("play_arrow", ps, ps * 0.47f, RED);
            next = circleIcon("skip_next", bs, bs / 2, BTN);
            place(card, prev, bx, (cardH - bs) / 2, bs, bs);
            place(card, play, bx + bs + gap, (cardH - ps) / 2, ps, ps);
            place(card, next, bx + bs + gap + ps + gap, (cardH - bs) / 2, bs, bs);
        } else if (tallPlayer) {
            boolean big = audW >= 290, low = cardH < 380;
            float bs = low ? 52 : big ? 66 : 60, ps = low ? 66 : big ? 86 : 76, gap = big ? 12 : 10;
            float yb = cardH - (low ? 16 : 22) - ps;    // botones abajo
            float yt = yb - 18 - 18;                    // tiempo (el avance lo muestra el anillo de la carátula)
            float ya = yt - 6 - 20;                     // artista
            float yti = ya - 28;                        // canción
            float area = yti - 10 - 38;
            float A = Math.min(audW - 56, area);
            place(card, playerArt, (audW - A) / 2, 38 + (area - A) / 2, A, A);
            trackTv = tv("Nada sonando", 19, TEXT, true);
            trackTv.setGravity(Gravity.CENTER_HORIZONTAL);
            trackTv.setSingleLine(true);
            trackTv.setEllipsize(android.text.TextUtils.TruncateAt.END);
            place(card, trackTv, 18, yti, audW - 36, 26);
            artistTv = tv("Radio, Bluetooth o USB", 14, MUTED, false);
            artistTv.setGravity(Gravity.CENTER_HORIZONTAL);
            artistTv.setSingleLine(true);
            artistTv.setEllipsize(android.text.TextUtils.TruncateAt.END);
            place(card, artistTv, 18, ya, audW - 36, 20);
            timePosTv = tv("", 13, MUTED, false);
            timePosTv.setGravity(Gravity.CENTER_HORIZONTAL);
            place(card, timePosTv, 18, yt, audW - 36, 18);
            prev = circleIcon("skip_previous", bs, bs / 2, BTN);
            play = circleIcon("play_arrow", ps, ps * 0.47f, RED);
            next = circleIcon("skip_next", bs, bs / 2, BTN);
            float x0 = (audW - (bs * 2 + ps + gap * 2)) / 2;
            place(card, prev, x0, yb + (ps - bs) / 2, bs, bs);
            place(card, play, x0 + bs + gap, yb, ps, ps);
            place(card, next, x0 + bs + gap + ps + gap, yb + (ps - bs) / 2, bs, bs);
        } else if (extrasOn()) {
            // 2.23.0.124 (Mohamed, 24 dic 2026): la tarjeta de audio se dibuja como el reproductor de Anghami:
            // fondo oscuro con el violeta de la marca, carátula cuadrada con su linea de avance, canción, artista,
            // tiempo y los tres botones abajo.
            final int ANG = 0xFFA855F7;
            GradientDrawable deck = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xFF221A33, 0xFF14101F, 0xFF0C0A13});
            deck.setCornerRadius(20 * s);
            deck.setStroke(Math.max(1, (int) (1.2f * s)), 0x66A855F7);
            card.setBackground(deck);
            audioLbl.setText("anghami");
            audioLbl.setTextColor(ANG);
            sourceTv.setTextColor(ANG);
            playerArt.setFancy(true);
            playerArt.setAccent(ANG);
            float pad = 12;
            if (cardH >= audW * 1.15f) {
                // tarjeta alta (columna lateral): carátula arriba, textos centrados y botones abajo.
                // 2.23.0.124: todo en las mismas unidades que cardH/audW (place() ya multiplica por s); antes se
                // mezclaban y con s=1.2 el tiempo quedaba debajo del botón de play.
                float ps0 = Math.min(54, cardH * 0.30f);
                float room = cardH - 32 - 78 - ps0 - 16;          // alto que le queda a la carátula
                float A2 = Math.min(audW - 2 * pad, Math.max(60, room));
                place(card, playerArt, (audW - A2) / 2, 32, A2, A2);
                float ty = 32 + A2 + 12;
                trackTv = tv("Nada sonando", 18, 0xFFF2EDFF, true);
                trackTv.setGravity(Gravity.CENTER);
                trackTv.setSingleLine(true);
                trackTv.setEllipsize(TextUtils.TruncateAt.END);
                place(card, trackTv, 14, ty, audW - 28, 24);
                artistTv = tv("Radio, Bluetooth o USB", 13, 0xFFB9A9D6, false);
                artistTv.setGravity(Gravity.CENTER);
                artistTv.setSingleLine(true);
                artistTv.setEllipsize(TextUtils.TruncateAt.END);
                place(card, artistTv, 14, ty + 26, audW - 28, 20);
                timePosTv = tv("", 12, 0xFF8E7DB0, false);
                timePosTv.setGravity(Gravity.CENTER);
                place(card, timePosTv, 14, ty + 48, audW - 28, 18);
            } else {
                float A = Math.min(audW * 0.40f, cardH * 0.50f);
                place(card, playerArt, pad, 30, A, A);
                float tx = pad + A + 11, tw = audW - tx - pad;
                trackTv = tv("Nada sonando", 16, 0xFFF2EDFF, true);
                trackTv.setSingleLine(true);
                trackTv.setEllipsize(TextUtils.TruncateAt.END);
                place(card, trackTv, tx, 36, tw, 22);
                artistTv = tv("Radio, Bluetooth o USB", 12, 0xFFB9A9D6, false);
                artistTv.setSingleLine(true);
                artistTv.setEllipsize(TextUtils.TruncateAt.END);
                place(card, artistTv, tx, 59, tw, 18);
                timePosTv = tv("", 11, 0xFF8E7DB0, false);
                place(card, timePosTv, tx, 80, tw, 16);
            }
            float ps = Math.min(54, cardH * 0.30f), bs = ps * 0.72f, gap = 7;
            float x0 = (audW - (bs * 2 + ps + gap * 2)) / 2, yb = cardH - pad - ps;
            prev = circleIcon("skip_previous", bs, bs / 2, BTN);
            play = circleIcon("play_arrow", ps, ps * 0.46f, RED);
            next = circleIcon("skip_next", bs, bs / 2, BTN);
            place(card, prev, x0, yb + (ps - bs) / 2, bs, bs);
            place(card, play, x0 + bs + gap, yb, ps, ps);
            place(card, next, x0 + bs + gap + ps + gap, yb + (ps - bs) / 2, bs, bs);
            // 2.23.0.124: la lupa (buscar musica) va arriba a la derecha, junto a la etiqueta de la marca: así no
            // tapa ni el tiempo ni la fila de botones. La etiqueta de la fuente se acorta para dejarle sitio.
            FrameLayout.LayoutParams slp = (FrameLayout.LayoutParams) sourceTv.getLayoutParams();
            if (slp != null) slp.width = (int) ((audW - 118) * s);
            FrameLayout.LayoutParams llp = (FrameLayout.LayoutParams) lupa.getLayoutParams();
            if (llp != null) {
                llp.width = (int) (26 * s);
                llp.height = (int) (26 * s);
                llp.leftMargin = (int) ((audW - 40) * s);
                llp.topMargin = (int) (8 * s);
            }
        } else {
        // carátula un poco más chica y textos más arriba y más altos: con fuentes de sistema altas (Android 13+)
        // la última línea quedaba cortada contra el botón ▶ (issue #18)
        place(card, playerArt, 38 + dx, 32 + dy, 172, 172);
        trackTv = tv("Nada sonando", 17, TEXT, true);
        trackTv.setGravity(Gravity.CENTER);
        place(card, trackTv, 14, 210 + dy, audW - 28, 28);
        artistTv = tv("Radio, Bluetooth o USB", 13, MUTED, false);
        artistTv.setGravity(Gravity.CENTER);
        place(card, artistTv, 14, 240 + dy, audW - 28, 22);
        timePosTv = tv("", 12, MUTED, false);
        timePosTv.setGravity(Gravity.CENTER);
        place(card, timePosTv, 14, 264 + dy, audW - 28, 20);
        // botones más grandes (antes 52/64): se tocan mejor con el carro en marcha
        prev = circleIcon("skip_previous", 60, 30, BTN);
        play = circleIcon("play_arrow", 74, 36, RED);
        next = circleIcon("skip_next", 60, 30, BTN);
        place(card, prev, 20 + dx, 300 + dy, 60, 60);
        place(card, play, 87 + dx, 293 + dy, 74, 74);
        place(card, next, 168 + dx, 300 + dy, 60, 60);
        }
        if (extrasOn()) {
            int transport = LIGHT ? 0xFFD0DCED : 0xFF354866;
            boolean anghamiCard = !tallPlayer && !(vertical && cardH < 240);
            styleTransport((FrameLayout) prev, anghamiCard ? 0xFF3A2C55 : transport, Color.WHITE);
            styleTransport((FrameLayout) play, anghamiCard ? 0xFFA855F7 : RED, Color.WHITE);
            styleTransport((FrameLayout) next, anghamiCard ? 0xFF3A2C55 : transport, Color.WHITE);
            trackTv.setSingleLine(true);
            trackTv.setEllipsize(TextUtils.TruncateAt.END);
            artistTv.setSingleLine(true);
            artistTv.setEllipsize(TextUtils.TruncateAt.END);
        }
        playIc = (ImageView) ((FrameLayout) play).getChildAt(0);
        final View.OnClickListener goPrev = mediaClick(KeyEvent.KEYCODE_MEDIA_PREVIOUS), goNext = mediaClick(KeyEvent.KEYCODE_MEDIA_NEXT);
        prev.setOnClickListener(goPrev);
        play.setOnClickListener(mediaClick(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE));
        next.setOnClickListener(goNext);
        // deslizar sobre la tarjeta: ← siguiente canción, → anterior (como pasar páginas)
        card.setOnTouchListener(new View.OnTouchListener() {
            float x0, y0;
            public boolean onTouch(View v, MotionEvent e) {
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) { x0 = e.getX(); y0 = e.getY(); return false; }
                if (e.getActionMasked() != MotionEvent.ACTION_UP) return false;
                float dx = e.getX() - x0, dy = e.getY() - y0;
                if (Math.abs(dx) < 60 * s || Math.abs(dx) < 2 * Math.abs(dy)) return false;
                MotionEvent c = MotionEvent.obtain(e);
                c.setAction(MotionEvent.ACTION_CANCEL);
                v.onTouchEvent(c);   // que no cuente como toque (abrir la app) ni como toque largo
                c.recycle();
                final boolean nextSong = dx < 0;
                (nextSong ? goNext : goPrev).onClick(v);
                playerArt.animate().translationX((nextSong ? -24 : 24) * s).setDuration(120).withEndAction(new Runnable() {
                    public void run() { playerArt.animate().translationX(0).setDuration(160); }
                });
                return true;
            }
        });
        card.setOnLongClickListener(new View.OnLongClickListener() {
            public boolean onLongClick(View v) { showPlayerDiag(); return true; }
        });
        card.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { openMusicApp(); }
        });
        renderTrack();
        // Oculta (2.18): se arma igual (la música sigue actualizándose sin fallar) pero no se muestra
        if (!showPlayer) board.removeView(card);
    }

    private void buildWebCard() {
        FrameLayout card = card(760 + ex, 260, 248, 184, CARD);
        FrameLayout ic = new FrameLayout(this);
        ic.setBackground(round(RED_DARK, 16));
        ImageView g = icon("public", 30);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams((int) (30 * s), (int) (30 * s));
        lp.gravity = Gravity.CENTER;
        ic.addView(g, lp);
        place(card, ic, 18, 20, 56, 56);
        placeWrap(card, tv("Navegador", 18, TEXT, true), 18, 94);
        placeWrap(card, tv("Internet desde la pantalla", 12, MUTED, false), 18, 122);
        TextView arrow = tv("›", 26, RED, false);
        placeWrap(card, arrow, 214, 130);
        card.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { openBrowser(); }
        });
        card.setOnLongClickListener(new View.OnLongClickListener() {
            public boolean onLongClick(View v) { pickFor("web", "Navegador"); return true; }
        });
    }

    // ───────────────────────── barra inferior personalizable ─────────────────────────
    // Cada botón guarda en "dock_N" una app ("app:paquete/Actividad") o una función ("fn:id"), y en "dock_N_name"
    // un nombre propio opcional. Sin nada guardado, cada botón hace lo de siempre (DOCK_DEFAULT).

    static final String[] DOCK_DEFAULT = {"radio", "bt", "cam", "web", "files", "settings", "apps"};
    /** Funciones que puede tener un botón: id, nombre, ícono. */
    static final String[][] DOCK_FNS = {
        {"radio", "Radio", "radio"}, {"bt", "Bluetooth", "bluetooth"}, {"cam", "Cámara", "photo_camera"},
        {"music", "Música", "music_note"}, {"nav", "Navegación", "map"}, {"aa", "Android Auto", "navigation"},
        {"carplay", "CarPlay", "phone_iphone"}, {"web", "Navegador web", "public"}, {"files", "Archivos", "folder"},
        {"nav_home", "Ir a Casa", "location_on"}, {"nav_work", "Ir a Trabajo", "directions_car"},
        {"netradio", "Radio por internet", "radio"},
        {"phone", "Teléfono", "call"}, {"split", "Pantalla dividida", "vertical_split"}, {"video", "Video", "ondemand_video"},
        {"settings", "Ajustes", "settings"}, {"apps", "Apps", "apps"},
        {"quran", "Corán (en línea)", "mosque"},
    };

    /** Función de fábrica del botón i según la cantidad de botones: «Apps» siempre al final (2.19). Con 7, lo de siempre. */
    private String dockDefault(int i) {
        if (i == dockCount - 1) return "apps";
        if (i < 6) return DOCK_DEFAULT[i];
        String[] extra = {"music", "nav", "aa"};
        return extra[Math.min(extra.length - 1, i - 6)];
    }

    private String[] dockFn(String id) {
        for (String[] f : DOCK_FNS) if (f[0].equals(id)) return f;
        return DOCK_FNS[DOCK_FNS.length - 1];
    }

    /** Lo que hace el botón N: "app:…" o "fn:…". Si la app elegida ya no está instalada, vuelve a lo de siempre. */
    private String dockTarget(int i) {
        if (dockOverride != null && i >= 0 && i < dockOverride.length) return dockOverride[i];
        String t = prefs.getString("dock_" + i, null);
        if (t != null && t.startsWith("app:")) {
            String pkg = pkgOf(t.substring(4));
            if (pkg.length() > 0 && (installed(pkg) || BRAND_ICON.containsKey(pkg))) return t;
            t = null;
        }
        return t != null ? t : "fn:" + dockDefault(i);
    }

    private String dockName(int i) {
        String custom = prefs.getString("dock_" + i + "_name", "").trim();
        if (custom.length() > 0) return custom;
        String t = dockTarget(i);
        if (t.startsWith("app:")) {
            String comp = t.substring(4);
            String pkg = comp.contains("/") ? ComponentName.unflattenFromString(comp).getPackageName() : comp;
            String ar = APP_AR.get(pkg);
            return ar != null ? ar : labelOf(comp);
        }
        String id = t.substring(3);
        if ("music".equals(id)) return I18n.t("Anghami");   // 2.23.0.121: el botón abre Anghami y se llama así
        if ("quran".equals(id)) return "القرآن";   // 2.23.0.124: corto, para que quepa en la barra de nueve       // 2.23.0.124 (Mohamed): Corán en línea
        return "web".equals(id) ? "Navegador" : dockFn(id)[1];
    }

    /** Pack de íconos elegido (2.19); null = íconos de siempre. */
    private IconPack iconPack() {
        String p = prefs.getString("icon_pack", "");
        if (p.length() == 0) return null;
        IconPack ip = IconPack.get(this, p);
        if (ip == null && !installed(p)) prefs.edit().remove("icon_pack").apply();
        return ip;
    }

    /** Ícono de una app de la lista: el del pack si lo trae, si no el de siempre. */
    private Drawable iconOf(ResolveInfo r) {
        try {
            IconPack ip = iconPack();
            if (ip != null) {
                Drawable d = ip.icon(new ComponentName(r.activityInfo.packageName, r.activityInfo.name));
                if (d != null) return d;
            }
        } catch (Throwable ignored) { }
        return r.loadIcon(getPackageManager());
    }

    /**
     * Con «Íconos de las apps» (2.19, Reinaldo, Lucas Cacciola): la app que abre cada función (radio, Bluetooth,
     * cámara, archivos, navegación, música) con su propio ícono. null = se queda el ícono redondo de StradaOS.
     */
    private Drawable fnAppIcon(String id) {
        try {
            String saved = null;
            int slot = -1;
            if ("radio".equals(id)) slot = 0;
            else if ("bt".equals(id)) slot = 1;
            else if ("cam".equals(id)) slot = 2;
            else if ("files".equals(id)) slot = 3;
            else if ("nav".equals(id)) { saved = prefs.getString("nav_app", null); if ("internal".equals(saved)) saved = null; }
            else if ("music".equals(id)) saved = prefs.getString("music_app", null);
            else return null;
            if (slot >= 0) {
                saved = prefs.getString(SLOTS[slot][0], null);
                if (saved == null) {
                    ResolveInfo r = find(SLOTS[slot][2], SLOTS[slot][3]);
                    return r != null ? iconOf(r) : null;
                }
            }
            return saved != null ? appIcon(saved) : null;
        } catch (Throwable e) { return null; }
    }

    /** 2.23.0.121: el ícono de Anghami tal como está instalado en la pantalla; si no está, el logo incluido en la app. */
    private Drawable anghamiIcon() {
        try {
            android.content.pm.PackageManager pm = getPackageManager();
            Intent li = pm.getLaunchIntentForPackage("com.anghami");
            if (li != null && li.getComponent() != null) {
                Drawable d = appIcon(li.getComponent().flattenToString());
                if (d != null) return d;
            }
            return pm.getApplicationIcon("com.anghami");
        } catch (Throwable ignored) { }
        try { return new android.graphics.drawable.BitmapDrawable(getResources(), asset("ic/anghami.png")); }
        catch (Throwable e) { return null; }
    }

    private Drawable appIcon(String component) {
        try {
            IconPack ip = iconPack();
            if (ip != null) {
                Drawable d = ip.icon(ComponentName.unflattenFromString(component));
                if (d != null) return d;
            }
        } catch (Throwable ignored) { }
        try {
            return getPackageManager().getActivityIcon(ComponentName.unflattenFromString(component));
        } catch (Throwable e) {
            try { return getPackageManager().getApplicationIcon(ComponentName.unflattenFromString(component).getPackageName()); }
            catch (Throwable e2) { return null; }
        }
    }

    private void buildDock() {
        // tamaños según la barra: normal (como siempre), compacta (menos alta) o lateral (botones al costado)
        // 2.19: cantidad de botones (4 a 10) y tamaño de los íconos (Tinoyevski #18, MIGSGx #12). 7 y normal = lo de siempre.
        final int n = dockCount;
        // الصف بيمشي على 85% من عرض الشاشة في النص، وارتفاعه أقل عشان يبقى فوق دوك الميديا
        dockRowH = Math.min(84, boardH - dockTop - 4);
        if (!sideDock && !vertical) {
            float total = (1024 + ex) * 0.85f;
            dockSlotW = total / n;
            dockX0 = ((1024 + ex) - total) / 2f;
        } else {
            dockSlotW = n == 7 && !vertical ? 138 + ex / 6 : (948 + ex) / (float) n;
            dockX0 = 38;
        }
        int isz = prefs.getInt("dock_icon_size", 1);
        float ik = isz == 0 ? 0.82f : isz == 2 ? 1.2f : 1f;
        final float railX = railLeft ? 16 : 1016 + ex, step = (boardH - 24) / (float) n;
        float cs0 = (sideDock ? (dockLabels ? 40 : 48) : compactDock ? 50 : 54) * ik;
        if (sideDock) cs0 = Math.min(cs0, step - (dockLabels ? 18 : 6));
        if (!sideDock && !vertical && !compactDock) cs0 = Math.min(cs0, dockRowH - 34);          // que quepan en la barra lateral
        final float lblSize = sideDock ? 10 : compactDock ? 12 : 13, lblPad = sideDock ? 2 : compactDock ? 2 : 8;
        final boolean appStyle = "apps".equals(prefs.getString("dock_style", "circle"));
        final boolean colorStyle = "color".equals(prefs.getString("dock_style", "circle"));
        // botones a lo ancho: con 7 se usan las posiciones de siempre; con otra cantidad se reparten parejo
        final float slotW = dockSlotW, itemW = Math.min(120, slotW - 4);
        final float x0 = dockX0 + (slotW - itemW) / 2;
        if (vertical) cs0 = Math.min(cs0, slotW - 10);                            // con muchos botones, que no se monten
        final float cs = cs0;          // círculo
        if (sideDock) {
            View rail = new View(this);
            rail.setBackground(round(DOCK, 20));
            place(board, rail, railX, 12, RAIL, boardH - 24);
        }
        final boolean barStyle = "bar".equals(prefs.getString("dock_style", "circle")) && !sideDock;
        for (int i = 0; i < n; i++) {
            final int idx = i;
            String t = dockTarget(i);
            if (barStyle) { dockBar(i, t, n); continue; }
            LinearLayout b = new LinearLayout(this);
            dockViews.add(b);
            b.setOrientation(LinearLayout.VERTICAL);
            b.setGravity(Gravity.CENTER_HORIZONTAL);
            Drawable appIc = t.startsWith("app:") ? appIcon(t.substring(4)) : appStyle ? fnAppIcon(t.substring(3)) : null;
            if (appIc != null) {
                FrameLayout f = new FrameLayout(this);
                GradientDrawable g = new GradientDrawable();
                g.setShape(GradientDrawable.OVAL);
                g.setColor(colorStyle ? DOCK_COLORS[i % DOCK_COLORS.length] : CIRCLE);
                f.setBackground(g);
                ImageView iv = new ImageView(this);
                iv.setImageDrawable(appIc);
                iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams((int) (cs * 0.69f * s), (int) (cs * 0.69f * s));
                lp.gravity = Gravity.CENTER;
                f.addView(iv, lp);
                b.addView(f, new LinearLayout.LayoutParams((int) (cs * s), (int) (cs * s)));
                if (extrasOn()) glassBtn(f, colorStyle ? DOCK_COLORS[i % DOCK_COLORS.length] : 0xFF2B3A66, false);
            } else {
                String id = t.startsWith("fn:") ? t.substring(3) : dockDefault(i);
                // Azulejo 3D (Elsadek Car): si existe ic/t_<id>.png se dibuja entero, sin filtro de color y sin cristal encima.
                boolean tile = hasTile(id);
                FrameLayout ci;
                if (tile) {
                    ci = new FrameLayout(this);
                    ImageView iv = new ImageView(this);
                    iv.setImageBitmap(asset("ic/t_" + id + ".png"));
                    iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                    FrameLayout.LayoutParams tlp = new FrameLayout.LayoutParams((int) (cs * s), (int) (cs * s));
                    tlp.gravity = Gravity.CENTER;
                    ci.addView(iv, tlp);
                } else {
                    ci = circleIcon(dockFn(id)[2], cs, cs * 0.44f, colorStyle ? DOCK_COLORS[i % DOCK_COLORS.length] : CIRCLE);
                }
                b.addView(ci, new LinearLayout.LayoutParams((int) (cs * s), (int) (cs * s)));
                if (extrasOn() && !tile) glassBtn(ci, colorStyle ? DOCK_COLORS[i % DOCK_COLORS.length] : 0xFF2B3A66);
            }
            if (extrasOn()) pressFx(b);
            if (dockLabels) {
                TextView l = tv(dockName(i), lblSize, SOFT, false);
                l.setGravity(Gravity.CENTER_HORIZONTAL);
                l.setSingleLine(true);
                l.setEllipsize(android.text.TextUtils.TruncateAt.END);
                l.setPadding(0, (int) (lblPad * s), 0, 0);
                b.addView(l, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            } else {
                b.setGravity(Gravity.CENTER);   // sin nombres: el círculo queda centrado en la franja
            }
            if (sideDock) { b.setGravity(Gravity.CENTER); place(board, b, railX, 12 + step * i, RAIL, step); }
            else if (compactDock) { b.setGravity(Gravity.CENTER); place(board, b, x0 + slotW * i, dockTop + 4, itemW, boardH - dockTop - 8); }
            else place(board, b, x0 + slotW * i, dockTop + 2, itemW, dockRowH - 4);
            b.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { runDock(idx); }
            });
            b.setOnLongClickListener(new View.OnLongClickListener() {
                public boolean onLongClick(View v) { dockMenu(idx, null); return true; }
            });
        }
    }

    /** ألوان الأزرار: اللون الغالب في أيقونة كل زر، محسوب مرة واحدة ومتخزّن. */
    private final java.util.Map<String, Integer> tileAccents = new java.util.HashMap<String, Integer>();

    /** لون «روح» كل زر: لون الأيقونة نفسها (مختار بالعين لكل أيقونة، والافتراضي محسوب من الصورة). */
    private static final java.util.Map<String, Integer> TILE_COLORS = new java.util.HashMap<String, Integer>();
    static {
        TILE_COLORS.put("radio", 0xFFFF9A3D);      // برتقالي
        TILE_COLORS.put("netradio", 0xFFFF9A3D);
        TILE_COLORS.put("bt", 0xFF4FA3FF);         // أزرق
        TILE_COLORS.put("cam", 0xFF2FD6C8);        // تركواز
        TILE_COLORS.put("music", 0xFFA855F7);      // بنفسجي (أنغامي)
        TILE_COLORS.put("nav", 0xFFFF5B5B);        // أحمر (إبرة البوصلة)
        TILE_COLORS.put("nav_home", 0xFF34D399);
        TILE_COLORS.put("nav_work", 0xFF38BDF8);
        TILE_COLORS.put("aa", 0xFF34D399);         // أخضر (أندرويد أوتو)
        TILE_COLORS.put("carplay", 0xFF7DD3FC);
        TILE_COLORS.put("web", 0xFF3B82F6);
        TILE_COLORS.put("files", 0xFFFBBF24);      // كهرماني
        TILE_COLORS.put("phone", 0xFF22C55E);      // أخضر
        TILE_COLORS.put("split", 0xFF60A5FA);
        TILE_COLORS.put("video", 0xFFEF4444);      // أحمر يوتيوب
        TILE_COLORS.put("settings", 0xFF94A3B8);
        TILE_COLORS.put("apps", 0xFFA78BFA);
    }

    private int tileAccent(String id) {
        Integer c = tileAccents.get(id);
        if (c != null) return c;
        Integer fixed = TILE_COLORS.get(id);
        int col;
        if (fixed != null) col = fixed;
        else {
            col = 0xFF4FA3FF;
            try {
                android.graphics.Bitmap bm = asset("ic/t_" + id + ".png");
                if (bm != null) col = dominantColor(bm);
            } catch (Throwable ignored) { }
        }
        tileAccents.put(id, col);
        return col;
    }

    /** Color «alma» de un acceso directo: el dominante del icono real de la app. */
    private int appAccent(String component) {
        String key = "app:" + component;
        Integer c = tileAccents.get(key);
        if (c != null) return c;
        int col = 0xFF7DD3FC;
        Integer brand = BRAND_COLOR.get(pkgOf(component));
        if (brand != null && !installed(pkgOf(component))) return brand;
        try {
            Drawable d = appIcon(component);
            if (d != null) {
                android.graphics.Bitmap bm = android.graphics.Bitmap.createBitmap(64, 64, android.graphics.Bitmap.Config.ARGB_8888);
                android.graphics.Canvas cv = new android.graphics.Canvas(bm);
                d.setBounds(0, 0, 64, 64);
                d.draw(cv);
                col = dominantColor(bm);
            }
        } catch (Throwable ignored) { }
        tileAccents.put(key, col);
        return col;
    }

    /** متوسط البكسلات الملوّنة (مش الغامقة ولا البيضا) في نص الأيقونة، مرفوع الإضاءة عشان يبان. */
    private static int dominantColor(android.graphics.Bitmap bm) {
        int w = bm.getWidth(), h = bm.getHeight();
        long r = 0, g = 0, b = 0;
        int n = 0;
        int stepX = Math.max(1, w / 48), stepY = Math.max(1, h / 48);
        for (int y = h / 5; y < h * 4 / 5; y += stepY) {
            for (int x = w / 5; x < w * 4 / 5; x += stepX) {
                int px = bm.getPixel(x, y);
                if (((px >>> 24) & 255) < 200) continue;
                int rr = (px >> 16) & 255, gg = (px >> 8) & 255, bb = px & 255;
                int mx = Math.max(rr, Math.max(gg, bb)), mn = Math.min(rr, Math.min(gg, bb));
                if (mx < 70) continue;                                   // غامق
                if (mx == 0 || (mx - mn) / (float) mx < 0.22f) continue;  // رمادي أو أبيض
                r += rr; g += gg; b += bb; n++;
            }
        }
        if (n == 0) return 0xFF4FA3FF;
        int cr = (int) (r / n), cg = (int) (g / n), cb = (int) (b / n);
        int mx = Math.max(cr, Math.max(cg, cb));
        if (mx < 150 && mx > 0) {
            float k = 150f / mx;
            cr = Math.min(255, (int) (cr * k)); cg = Math.min(255, (int) (cg * k)); cb = Math.min(255, (int) (cb * k));
        }
        return 0xFF000000 | (cr << 16) | (cg << 8) | cb;
    }

    private static int withAlpha(int color, int a) { return ((a & 255) << 24) | (color & 0x00FFFFFF); }

    /** Mezcla dos colores: t=0 deja a, t=1 deja b. */
    private static int mixc(int a, int b, float t) {
        int ar = (a >> 16) & 255, ag = (a >> 8) & 255, ab = a & 255;
        int br = (b >> 16) & 255, bg = (b >> 8) & 255, bb = b & 255;
        return 0xFF000000 | ((int) (ar + (br - ar) * t) << 16) | ((int) (ag + (bg - ag) * t) << 8) | (int) (ab + (bb - ab) * t);
    }

    /** Elsadek Car: زرار عريض ملوّن (أيقونة واسم) بدل الدايرة. */
    private void dockBar(final int i, String t, int n) {
        float bw = dockSlotW, w = bw - 8, hgt = compactDock ? boardH - dockTop - 16 : Math.min(78, dockRowH - 4);
        float y = compactDock ? dockTop + 8 : dockTop + (dockRowH - hgt) / 2f;
        boolean wide = w >= 150;
        final String fnId = t.startsWith("fn:") ? t.substring(3) : dockDefault(i);
        final boolean appShortcut = t.startsWith("app:");
        // 2.23.0.121 (Mohamed): el botón de música se llama «أنغامي» y lleva el ícono real de la app Anghami
        final Drawable fnIcon = appShortcut ? null
            : ("music".equals(fnId) ? anghamiIcon()
            : "quran".equals(fnId) ? new android.graphics.drawable.BitmapDrawable(getResources(), asset("ic/mosque.png")) : null);
        boolean tile = !appShortcut && fnIcon == null && hasTile(fnId);
        // Azulejo 3D (Elsadek Car): llena todo el hueco del botón, con el nombre encima del azulejo abajo.
        // Los accesos directos a apps usan el mismo azulejo, con el icono real de la app dentro.
        float bh = (tile || appShortcut || fnIcon != null) ? Math.min(w, compactDock ? boardH - dockTop - 6 : dockRowH - 6) : hgt;
        ViewGroup b;
        if (tile || appShortcut || fnIcon != null) {
            FrameLayout fb = new FrameLayout(this);
            if (tile) {
                ImageView iv = new ImageView(this);
                iv.setImageBitmap(asset("ic/t_" + fnId + ".png"));
                iv.setScaleType(ImageView.ScaleType.FIT_XY);
                fb.addView(iv, new FrameLayout.LayoutParams(-1, -1));
            } else if (appShortcut) {
                // 2.23.0.122 (Mohamed): los accesos a apps se dibujan como los azulejos 3D — icono grande en el
                // centro, relieve (sombra + cara con degradado + brillo + borde) y el color de la marca.
                int acc = appAccent(t.substring(4));
                // si el icono es gris (muchas apps del sistema), el azulejo saldría apagado: color vivo de la paleta
                float mx = Math.max(Math.max((acc >> 16) & 255, (acc >> 8) & 255), acc & 255) / 255f;
                float mn = Math.min(Math.min((acc >> 16) & 255, (acc >> 8) & 255), acc & 255) / 255f;
                if (mx < 0.05f || (mx - mn) / Math.max(mx, 0.0001f) < 0.30f) acc = DOCK_COLORS[i % DOCK_COLORS.length];
                float rad = bh * 0.24f * s;
                View shadow = new View(this);
                GradientDrawable sh = new GradientDrawable();
                sh.setCornerRadius(rad);
                sh.setColor(withAlpha(mixc(acc, 0xFF000000, 0.75f), 0x88));
                FrameLayout.LayoutParams shp = new FrameLayout.LayoutParams(-1, -1);
                shp.topMargin = (int) (3 * s);
                fb.addView(shadow, shp);
                GradientDrawable face = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{mixc(acc, 0xFFFFFFFF, 0.55f), acc, mixc(acc, 0xFF000000, 0.52f)});
                face.setCornerRadius(rad);
                face.setStroke(Math.max(1, (int) (1.8f * s)), withAlpha(mixc(acc, 0xFFFFFFFF, 0.72f), 0xE6));
                fb.setBackground(face);
                View gloss = new View(this);
                GradientDrawable gl = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x4DFFFFFF, 0x00FFFFFF});
                gl.setCornerRadius(rad - 1.5f * s);
                gloss.setBackground(gl);
                FrameLayout.LayoutParams glp = new FrameLayout.LayoutParams(-1, (int) (bh * 0.46f));
                glp.topMargin = (int) (1.5f * s);
                fb.addView(gloss, glp);
                ImageView iv = new ImageView(this);
                Drawable dic = appIcon(t.substring(4));
                String bi = BRAND_ICON.get(pkgOf(t.substring(4)));
                if (dic != null) iv.setImageDrawable(dic);
                else if (bi != null) iv.setImageBitmap(asset(bi));
                else iv.setImageDrawable(appIcon(t.substring(4)));
                iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                int isz = (int) (bh * 0.58f);
                FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(isz, isz);
                ilp.gravity = Gravity.CENTER_HORIZONTAL | Gravity.TOP;
                ilp.topMargin = (int) (bh * 0.07f);
                fb.addView(iv, ilp);
            } else {
                GradientDrawable base = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFF2B3448, 0xFF0D1118});
                base.setCornerRadius(bh * 0.24f * s);
                base.setStroke(Math.max(1, (int) (1.2f * s)), 0x33FFFFFF);
                fb.setBackground(base);
                ImageView iv = new ImageView(this);
                iv.setImageDrawable(fnIcon);
                iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                int isz = (int) (bh * 0.46f);
                FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(isz, isz);
                ilp.gravity = Gravity.CENTER_HORIZONTAL | Gravity.TOP;
                ilp.topMargin = (int) (bh * 0.12f);
                fb.addView(iv, ilp);
            }
            // «روح» الزر: لون مستخرج من الأيقونة نفسها — خلفية داخلية شفافة وحافة، والقاعدة الغامقة زي ما هي
            final int lvl = prefs.getInt("dock_color", 2);
            if (lvl > 0 && !appShortcut) {
                int accent = appShortcut ? appAccent(t.substring(4)) : tileAccent(fnId);
                float rad = bh * 0.24f * s;
                View inner = new View(this);
                GradientDrawable gi = lvl >= 2
                        ? new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP,
                            new int[]{withAlpha(accent, 0xA6), withAlpha(accent, 0x58), 0x00000000})
                        : new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP,
                            new int[]{withAlpha(accent, 0x3C), 0x00000000});
                gi.setCornerRadius(rad);
                inner.setBackground(gi);
                fb.addView(inner, new FrameLayout.LayoutParams(-1, -1));
                View rim = new View(this);
                GradientDrawable gr = new GradientDrawable();
                gr.setCornerRadius(rad);
                gr.setColor(0x00000000);
                gr.setStroke(Math.max(1, (int) ((lvl >= 2 ? 2.6f : 1.6f) * s)), withAlpha(accent, lvl >= 2 ? 0xF2 : 0x66));
                rim.setBackground(gr);
                fb.addView(rim, new FrameLayout.LayoutParams(-1, -1));
            }
            TextView l = tv(dockName(i), 13f, Color.WHITE, true);
            l.setShadowLayer(3.5f * s, 0, 1.5f * s, 0xF0000000);
            l.setSingleLine(true);
            l.setEllipsize(android.text.TextUtils.TruncateAt.END);
            l.setGravity(Gravity.CENTER);
            FrameLayout.LayoutParams llp = new FrameLayout.LayoutParams(-1, -2);
            llp.gravity = Gravity.BOTTOM;
            llp.bottomMargin = (int) (13 * s);
            fb.addView(l, llp);
            if (extrasOn()) pressFx(fb);
            b = fb;
        } else {
            LinearLayout lb = new LinearLayout(this);
            lb.setOrientation(wide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
            lb.setGravity(Gravity.CENTER);
            int col = DOCK_COLORS[i % DOCK_COLORS.length];
            int light = 0xFF000000 | (Math.min(255, ((col >> 16) & 255) + 40) << 16) | (Math.min(255, ((col >> 8) & 255) + 40) << 8) | Math.min(255, (col & 255) + 40);
            if (extrasOn()) {
                lb.setBackground(bar3d(col, 16 * s));
                lb.setPadding((int) (6 * s), (int) (2 * s), (int) (6 * s), (int) (8 * s));
                pressFx(lb);
            } else {
                GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{light, col});
                g.setCornerRadius(16 * s);
                g.setStroke(Math.max(1, (int) s), 0x33FFFFFF);
                lb.setBackground(g);
                lb.setPadding((int) (6 * s), (int) (4 * s), (int) (6 * s), (int) (4 * s));
            }
            Drawable appIc = t.startsWith("app:") ? appIcon(t.substring(4)) : null;
            ImageView iv = new ImageView(this);
            if (appIc != null) iv.setImageDrawable(appIc);
            else if (fnIcon != null) iv.setImageDrawable(fnIcon);
            else {
                iv.setImageBitmap(asset("ic/" + dockFn(fnId)[2] + ".png"));
                iv.setColorFilter(Color.WHITE);
            }
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            int isz = (int) ((wide ? 28 : 30) * s);
            lb.addView(iv, new LinearLayout.LayoutParams(isz, isz));
            TextView l = tv(dockName(i), wide ? 15 : 13, Color.WHITE, true);
            if (extrasOn()) {   // letras e ícono con sombrita: se leen sobre cualquier color
                l.setShadowLayer(3 * s, 0, 1.5f * s, 0x99000000);
                if (android.os.Build.VERSION.SDK_INT >= 21) iv.setElevation(3 * s);
            }
            l.setSingleLine(true);
            l.setEllipsize(android.text.TextUtils.TruncateAt.END);
            l.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(-2, -2);
            if (wide) llp.leftMargin = (int) (8 * s); else llp.topMargin = (int) (3 * s);
            lb.addView(l, llp);
            b = lb;
        }
        dockViews.add(b);
        place(board, b, dockX0 + bw * i + 4, y - (bh - hgt) / 2f, w, bh);
        b.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { runDock(i); }
        });
        b.setOnLongClickListener(new View.OnLongClickListener() {
            public boolean onLongClick(View v) { dockMenu(i, null); return true; }
        });
    }

    private void runDock(int i) {
        String t = dockTarget(i);
        if (t.startsWith("app:")) {
            String comp = t.substring(4), pkg = pkgOf(comp);
            if (!installed(pkg)) { openStore(pkg); return; }   // 2.23.0.124: sin la app, se abre la tienda
            try {
                Intent it;
                if (comp.contains("/")) {
                    it = new Intent(Intent.ACTION_MAIN);
                    it.addCategory(Intent.CATEGORY_LAUNCHER);
                    it.setComponent(ComponentName.unflattenFromString(comp));
                } else {
                    it = getPackageManager().getLaunchIntentForPackage(pkg);
                    if (it == null) { openStore(pkg); return; }
                }
                it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
                startActivity(it);
            } catch (Throwable e) {
                openStore(pkg);
            }
            return;
        }
        runFn(t.substring(3));
    }

    private void runFn(String id) {
        if ("radio".equals(id)) openSlot(0);
        else if ("bt".equals(id)) openSlot(1);
        else if ("cam".equals(id)) openSlot(2);
        else if ("files".equals(id)) openSlot(3);
        else if ("settings".equals(id)) openSlot(4);
        else if ("web".equals(id)) openBrowser();
        else if ("music".equals(id)) openMusicApp();
        else if ("nav".equals(id)) openNavApp();
        else if ("aa".equals(id)) openAndroidAuto();
        else if ("carplay".equals(id)) openCarPlay();
        else if ("netradio".equals(id)) showRadio();
        else if ("phone".equals(id)) runKeyAction("phone");
        else if ("split".equals(id)) splitNow();
        else if ("video".equals(id)) openVideo();
        else if ("nav_home".equals(id)) navigateSavedSlot("nav_home", "Casa");
        else if ("nav_work".equals(id)) navigateSavedSlot("nav_work", "Trabajo");
        else if ("quran".equals(id)) playQuran();
        else if ("apps".equals(id)) showAppsScreen();
        else openDrawer();
    }

    /** 2.23.0.124: «إذاعة القرآن» del dock — pone una emisora del Corán al instante (por internet). */
    private void playQuran() {
        toast(I18n.t("Conectando…"));
        new Thread(new Runnable() {
            public void run() {
                try {
                    java.util.List<NetRadio.Station> l = NetRadio.fetchCategory("quran");
                    if (l == null || l.isEmpty()) throw new Exception("sin emisoras");
                    NetRadio.Station pick = l.get(0);
                    for (NetRadio.Station x : l) {
                        String n = arNorm(x.name);
                        if (n.contains("قران") || n.contains("quran") || n.contains("قرآن")) { pick = x; break; }
                    }
                    NetRadio.play(Main.this, pick);
                    runOnUiThread(new Runnable() { public void run() { renderTrack(); } });
                } catch (Throwable e) {
                    runOnUiThread(new Runnable() { public void run() { toast(I18n.t("No se pudo conectar")); } });
                }
            }
        }).start();
    }

    /** Abre la ficha de la app en la tienda (Play Store; si no hay, el navegador). */
    private void openStore(String pkg) {
        if (pkg == null || pkg.length() == 0) return;
        try {
            Intent it = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("market://details?id=" + pkg));
            it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(it);
            return;
        } catch (Throwable ignored) { }
        try {
            Intent it = new Intent(Intent.ACTION_VIEW,
                android.net.Uri.parse("https://play.google.com/store/apps/details?id=" + pkg));
            it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(it);
        } catch (Throwable e) {
            toast(I18n.t("Esta app no está instalada") + ": " + pkg);
        }
    }

    private static String arNorm(String t) {
        return t.replaceAll("[أإآ]", "ا").replace('ة', 'ه').replace('ى', 'ي').replaceAll("[\\u064B-\\u0652]", "").trim();
    }

    private void navigateSavedSlot(String key, String label) {
        Nav.Place p = Nav.savedPlace(this, key);
        if (p == null) {
            toast("Configura «" + label + "» primero en Navegación");
            if (prefs.getBoolean("map_live", true)) openNavSearch();
            return;
        }
        startInternalNav(p);
    }


    /** Menú del botón N: cambiar app o función, cambiar nombre, volver a lo de siempre. */
    private void dockMenu(final int i, final Runnable after) {
        final String def = dockFn(dockDefault(i))[1];
        new TB(this, dlg())
            .setTitle("Botón " + (i + 1) + " · " + dockName(i))
            .setItems(new String[]{"Cambiar app o función", "Cambiar el nombre", "Restablecer (" + ("web".equals(dockDefault(i)) ? "Navegador" : def) + ")"},
                new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        if (w == 0) pickDock(i, after);
                        else if (w == 1) renameDock(i, after);
                        else {
                            prefs.edit().remove("dock_" + i).remove("dock_" + i + "_name").apply();
                            toast("Botón restablecido");
                            dockChanged(after);
                        }
                    }
                })
            .setNegativeButton("Cerrar", null)
            .show();
    }

    private void dockChanged(Runnable after) {
        rebuild();
        if (after != null) after.run();
    }

    private void pickDock(final int i, final Runnable after) {
        final TargetCb save = new TargetCb() { public void on(String target) {
            prefs.edit().putString("dock_" + i, target).remove("dock_" + i + "_name").apply();
            toast("Guardado: " + dockName(i));
            dockChanged(after);
        }};
        final List<String[]> extra = new ArrayList<String[]>();
        extra.add(new String[]{"fns", "★  Funciones de StradaOS (Música, Navegación, Android Auto…)", "apps"});
        pickApp("¿Qué abre el botón " + (i + 1) + "?", extra, null, true, new TargetCb() { public void on(String target) {
            if (!"fns".equals(target)) { save.on(target); return; }
            List<String[]> fns = new ArrayList<String[]>();
            for (String[] f : DOCK_FNS) fns.add(new String[]{"fn:" + f[0], f[1], f[2]});
            pickApp("Función del botón " + (i + 1), fns, null, false, save);
        }});
    }

    private void renameDock(final int i, final Runnable after) {
        final android.widget.EditText et = field();
        et.setSingleLine(true);
        et.setText(dockName(i));
        et.setSelection(et.getText().length());
        FrameLayout wrap = new FrameLayout(this);
        int pad = (int) (20 * s);
        wrap.setPadding(pad, pad / 2, pad, 0);
        wrap.addView(et);
        new TB(this, dlg())
            .setTitle("Nombre del botón " + (i + 1) + " (vacío = el de la app)")
            .setView(wrap)
            .setPositiveButton("Guardar", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
                prefs.edit().putString("dock_" + i + "_name", et.getText().toString().trim()).apply();
                dockChanged(after);
            }})
            .setNegativeButton("Cancelar", null)
            .show();
    }

    interface TargetCb { void on(String target); }

    /**
     * Lista para elegir una app, con su ícono. `extra`: opciones fijas arriba ({valor, texto, ícono}).
     * `pin`: paquetes que van primero (p. ej. apps de navegación). Devuelve "app:paquete/Actividad" o el valor extra.
     */
    private void pickApp(String title, final List<String[]> extra, String[] pin, boolean withApps, final TargetCb cb) {
        final PackageManager pm = getPackageManager();
        final List<ResolveInfo> list = new ArrayList<ResolveInfo>();
        if (withApps) {
            if (pin != null) for (String p : pin) for (ResolveInfo r : apps) if (r.activityInfo.packageName.equals(p)) list.add(r);
            for (ResolveInfo r : apps) if (!list.contains(r)) list.add(r);
        }
        final int nx = extra == null ? 0 : extra.size();
        final HashMap<Integer, Drawable> icons = new HashMap<Integer, Drawable>();
        BaseAdapter ad = new BaseAdapter() {
            public int getCount() { return nx + list.size(); }
            public Object getItem(int pos) { return pos; }
            public long getItemId(int pos) { return pos; }
            public View getView(int pos, View cv, ViewGroup parent) {
                LinearLayout row = new LinearLayout(Main.this);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding((int) (20 * s), (int) (10 * s), (int) (20 * s), (int) (10 * s));
                TextView t;
                if (pos < nx) {
                    String[] e = extra.get(pos);
                    View ic = e[2] != null ? icon(e[2], 28) : new View(Main.this);
                    row.addView(ic, new LinearLayout.LayoutParams((int) (36 * s), (int) (28 * s)));
                    t = tv(e[1], 17, LIGHT ? 0xFF1A1A1A : Color.WHITE, true);
                } else {
                    ResolveInfo r = list.get(pos - nx);
                    Drawable d = icons.get(pos);
                    if (d == null) { try { d = iconOf(r); } catch (Throwable e) { d = null; } if (d != null) icons.put(pos, d); }
                    ImageView iv = new ImageView(Main.this);
                    iv.setImageDrawable(d);
                    iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                    row.addView(iv, new LinearLayout.LayoutParams((int) (36 * s), (int) (36 * s)));
                    t = tv(String.valueOf(r.loadLabel(pm)), 17, LIGHT ? 0xFF1A1A1A : Color.WHITE, false);
                }
                t.setPadding((int) (16 * s), 0, 0, 0);
                row.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
                return row;
            }
        };
        new TB(this, dlg())
            .setTitle(title)
            .setAdapter(ad, new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int which) {
                    if (which < nx) { cb.on(extra.get(which)[0]); return; }
                    ResolveInfo r = list.get(which - nx);
                    cb.on("app:" + new ComponentName(r.activityInfo.packageName, r.activityInfo.name).flattenToString());
                }
            })
            .setNegativeButton("Cancelar", null)
            .show();
    }

    // ── apps preferidas ──

    // Anghami va primero: es el reproductor de Mohamed (el boton «musica» del dock abre el primero instalado)
    static final String[] MUSIC_PKGS = {"com.anghami", "com.spotify.music", "in.krosbits.musicolet", "com.google.android.apps.youtube.music",
        "com.maxrave.simpmusic", "com.maxmpz.audioplayer", "org.videolan.vlc", "deezer.android.app", "com.amazon.mp3",
        "com.apple.android.music", "com.soundcloud.android", "com.google.android.youtube", "com.aspiro.tidal", "com.zionhuang.music",
        "it.vfsfitvnm.vimusic", "app.vitune.android", "com.kapp.youtube.final"};
    static final String[] NAV_PKGS = {"com.waze", "com.google.android.apps.maps", "com.google.android.apps.mapslite", "com.sygic.aura",
        "net.osmand", "net.osmand.plus", "app.organicmaps", "com.mapswithme.maps.pro", "com.here.app.maps", "ru.yandex.yandexnavi",
        "com.huawei.maps.app", "cz.seznam.mapy", "com.tomtom.gplay.navapp", "com.navitel", "com.magicearth.app"};

    private String firstInstalled(String[] pkgs) {
        for (String p : pkgs) if (getPackageManager().getLaunchIntentForPackage(p) != null) return p;
        return null;
    }

    /** Toca el reproductor: la app de música elegida; si no hay, la de la fuente que suena. */
    private void openMusicApp() {
        if (launchSaved("music_app")) return;
        if ("Android Auto".equals(curSource) && launchPkg(PKG_HUR)) return;
        if ("Bluetooth".equals(curSource)) { ComponentName cn = btMusicApp(); if (cn != null && launchComponent(cn)) return; }
        String p = firstInstalled(MUSIC_PKGS);
        if (p != null && launchPkg(p)) return;
        toast("Elige tu app de música");
        pickFor("music_app", "Música", null);
    }

    /** App de navegación elegida; si se elige integrada en el mapa, abre búsqueda/menú interno. */
    private void openNavApp() {
        String navPref = prefs.getString("nav_app", null);
        if (prefs.getBoolean("map_live", true) && "internal".equals(navPref)) {
            if (Nav.active != null) openNavMenu();
            else openNavSearch();
            return;
        }
        openExternalNavApp();
    }

    private void openExternalNavApp() {
        String navPref = prefs.getString("nav_app", null);
        if (navPref != null && !"internal".equals(navPref) && launchSaved("nav_app")) return;
        String p = firstInstalled(NAV_PKGS);
        if (p != null && launchPkg(p)) return;
        toast("Elige tu app de navegación");
        pickFor("nav_app", "Navegación", null);
    }

    private void openNavSearch() {
        openNavSearch(false);
    }

    private void openNavSearch(final boolean insertActive) {
        if (!prefs.getBoolean("map_live", true)) { toast("Activa el mapa en vivo en Ajustes → Mapa y clima"); return; }
        final android.app.AlertDialog[] dref = new android.app.AlertDialog[1];
        final boolean[] addStopMode = {false};
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (20 * s);
        wrap.setPadding(pad, pad / 2, pad, 0);

        final android.widget.EditText et = field();
        et.setSingleLine(true);
        et.setHint(I18n.t(insertActive ? "Buscar parada intermedia" : "Escribe una dirección o lugar"));
        et.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        et.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            public boolean onEditorAction(TextView v, int actionId, KeyEvent event) {
                if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
                        || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER && event.getAction() == KeyEvent.ACTION_DOWN)) {
                    if (dref[0] != null) try { dref[0].dismiss(); } catch (Throwable ignored) { }
                    searchNav(et.getText().toString(), insertActive, addStopMode[0]);
                    return true;
                }
                return false;
            }
        });
        wrap.addView(et, new LinearLayout.LayoutParams(-1, -2));

        android.widget.ScrollView sc = new android.widget.ScrollView(this);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(0, (int) (10 * s), 0, 0);

        if (!insertActive && !pendingStops.isEmpty()) {
            LinearLayout hdrRow = new LinearLayout(this);
            hdrRow.setGravity(Gravity.CENTER_VERTICAL);
            TextView stHdr = tv(I18n.t("PARADAS") + " (" + pendingStops.size() + ")", 11, RED, true);
            hdrRow.addView(stHdr, new LinearLayout.LayoutParams(0, -2, 1));
            TextView clrBtn = tv("Limpiar", 11, MUTED, true);
            clrBtn.setPadding((int) (8 * s), (int) (4 * s), (int) (4 * s), (int) (4 * s));
            clrBtn.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    pendingStops.clear();
                    if (dref[0] != null) try { dref[0].dismiss(); } catch (Throwable ignored) { }
                    openNavSearch(false);
                }
            });
            hdrRow.addView(clrBtn);
            body.addView(hdrRow);
            for (int i = 0; i < pendingStops.size(); i++) {
                final int stopIdx = i;
                Nav.Place st = pendingStops.get(i);
                LinearLayout sRow = new LinearLayout(this);
                sRow.setGravity(Gravity.CENTER_VERTICAL);
                sRow.setBackground(round(INNER, 10));
                sRow.setPadding((int) (12 * s), (int) (8 * s), (int) (12 * s), (int) (8 * s));
                TextView sTv = tv("", 13, TEXT, true);
                sTv.setText((i + 1) + ". " + st.name);
                sRow.addView(sTv, new LinearLayout.LayoutParams(0, -2, 1));
                TextView del = tv("✕", 13, MUTED, true);
                del.setPadding((int) (10 * s), (int) (2 * s), (int) (2 * s), (int) (2 * s));
                del.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        if (stopIdx < pendingStops.size()) pendingStops.remove(stopIdx);
                        if (dref[0] != null) try { dref[0].dismiss(); } catch (Throwable ignored) { }
                        openNavSearch(false);
                    }
                });
                sRow.addView(del);
                LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-1, -2);
                slp.topMargin = (int) (4 * s);
                slp.bottomMargin = (int) (4 * s);
                body.addView(sRow, slp);
            }
        }

        if (!insertActive) {
            final TextView addStopPill = tv("+ Añadir parada intermedia", 12, SOFT, true);
            addStopPill.setGravity(Gravity.CENTER);
            addStopPill.setBackground(round(INNER, 10));
            addStopPill.setPadding((int) (12 * s), (int) (7 * s), (int) (12 * s), (int) (7 * s));
            addStopPill.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    addStopMode[0] = !addStopMode[0];
                    addStopPill.setBackground(round(addStopMode[0] ? RED : INNER, 10));
                    addStopPill.setTextColor(addStopMode[0] ? Color.WHITE : SOFT);
                    addStopPill.setText(I18n.t(addStopMode[0] ? "Modo parada activo: elige una parada" : "+ Añadir parada intermedia"));
                }
            });
            LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(-1, -2);
            alp.bottomMargin = (int) (8 * s);
            body.addView(addStopPill, alp);
        }

        LinearLayout quickRow = new LinearLayout(this);
        quickRow.setOrientation(LinearLayout.HORIZONTAL);
        addQuickSlot(quickRow, "nav_home", "Casa", true, dref, insertActive, addStopMode);
        addQuickSlot(quickRow, "nav_work", "Trabajo", false, dref, insertActive, addStopMode);
        LinearLayout.LayoutParams qlp = new LinearLayout.LayoutParams(-1, -2);
        qlp.bottomMargin = (int) (8 * s);
        body.addView(quickRow, qlp);
        if (extrasOn()) addMyPlaceSlots(body, dref, insertActive, addStopMode);
        if (extrasOn() && !insertActive && liveMap != null) {
            // tercera forma: dejar presionado un punto del mapa (alfiler + «Empezar ruta»)
            TextView pick = tv("📍 " + I18n.t("Elegir en el mapa"), 13, TEXT, true);
            pick.setGravity(Gravity.CENTER);
            pick.setBackground(round(INNER, 10));
            pick.setPadding((int) (12 * s), (int) (9 * s), (int) (12 * s), (int) (9 * s));
            pick.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                if (dref[0] != null) try { dref[0].dismiss(); } catch (Throwable ignored) { }
                toast("Deja presionado el mapa para elegir un punto");
            }});
            LinearLayout.LayoutParams plp2 = new LinearLayout.LayoutParams(-1, -2);
            plp2.bottomMargin = (int) (8 * s);
            body.addView(pick, plp2);
        }


        if (LiveMapView.fileMap != null) {
            LinearLayout catRow = new LinearLayout(this);
            catRow.setOrientation(LinearLayout.HORIZONTAL);
            String[][] cats = {
                {"fuel", "Gasolina"},
                {"health", "Salud"},
                {"parking", "Parqueo"},
                {"food", "Comida"}
            };
            for (int i = 0; i < cats.length; i++) {
                final String cKey = cats[i][0];
                final String cLbl = cats[i][1];
                TextView pill = tv(cLbl, 12, TEXT, true);
                pill.setGravity(Gravity.CENTER);
                pill.setBackground(round(INNER, 10));
                pill.setPadding((int) (6 * s), (int) (8 * s), (int) (6 * s), (int) (8 * s));
                LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(0, -2, 1);
                if (i + 1 < cats.length) plp.rightMargin = (int) (6 * s);
                catRow.addView(pill, plp);
                pill.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        if (dref[0] != null) try { dref[0].dismiss(); } catch (Throwable ignored) { }
                        searchNavCategory(cKey, cLbl, insertActive, addStopMode[0]);
                    }
                });
            }
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-1, -2);
            clp.bottomMargin = (int) (6 * s);
            body.addView(catRow, clp);
        }

        addPlaceSection(body, "FAVORITOS", Nav.favorites(this), dref, insertActive, addStopMode);
        addPlaceSection(body, "RECIENTES", Nav.recents(this), dref, insertActive, addStopMode);

        sc.addView(body, new LinearLayout.LayoutParams(-1, -2));
        wrap.addView(sc, new LinearLayout.LayoutParams(-1, -2));

        TB b = new TB(this, dlg()).wide()
            .setTitle(insertActive ? "Añadir parada en ruta" : (!pendingStops.isEmpty() ? "Elegir destino final" : "¿A dónde vamos?"))
            .setView(wrap)
            .setPositiveButton("Buscar", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) { searchNav(et.getText().toString(), insertActive, addStopMode[0]); }
            })
            .setNegativeButton("Cancelar", null);
        if (!insertActive && Nav.active != null) {
            b.setNeutralButton("Detener", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) { stopInternalNav(); }
            });
        }
        dref[0] = b.show();
    }

    // ── Elsadek Car: «أماكني» زي البيت والشغل (بيت ماما، المزارع…) ──
    // my_places = [{k: مفتاح الحفظ nav_p_…, n: الاسم}]؛ المكان نفسه محفوظ زي البيت بـ Nav.setSavedPlace(k)

    // ── Elsadek Car: «أماكن الركن» — زر P في كارت الخريطة ──
    // park_saved = [{n: الاسم, a: lat, o: lon, t: وقت الحفظ بالمللي}]، الأحدث الأول، بحد أقصى 20

    private org.json.JSONArray parkSaved() {
        try { return new org.json.JSONArray(prefs.getString("park_saved", "[]")); } catch (Throwable e) { return new org.json.JSONArray(); }
    }

    private String parkAgo(long ms) {
        long min = Math.max(0, System.currentTimeMillis() - ms) / 60000L;
        if (min < 60) return "من " + Math.max(1, min) + " دقيقة";
        long hrs = min / 60;
        if (hrs < 24) return "من " + hrs + " ساعة";
        long days = hrs / 24;
        if (days == 1) return "من إمبارح";
        if (days < 30) return "من " + days + " يوم";
        return "من " + (days / 30) + " شهر";
    }

    /** المسافة من مكان الركن للمكان اللي إحنا فيه دلوقتي (فاضي لو مفيش GPS). */
    private String parkDist(double lat, double lon) {
        if (lastFixLoc == null) return "";
        float[] d = new float[1];
        Location.distanceBetween(lat, lon, lastFixLoc.getLatitude(), lastFixLoc.getLongitude(), d);
        return d[0] < 1000 ? Math.round(d[0]) + " م" : String.format(java.util.Locale.US, "%.1f كم", d[0] / 1000f);
    }

    private void parkSaveHere() {
        final Location l = lastFixLoc;
        if (l == null) { toast("مفيش GPS دلوقتي، استنى ثانية وجرب تاني"); return; }
        final String[] pre = new String[]{"البيت", "الشغل", "الجامعة", "اسم تاني"};
        new TB(this, dlg()).raw().setTitle("اسم مكان الركن")
            .setItems(pre, new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
                if (w == 3) askText("اسم مكان الركن", "", new TextCb() { public void on(String v) { parkSave(l, v); } });
                else parkSave(l, pre[w]);
            }}).setNegativeButton("إلغاء", null).show();
    }

    private void parkSave(Location l, String name) {
        name = name == null ? "" : name.trim();
        if (name.length() == 0) return;
        try {
            org.json.JSONArray old = parkSaved(), out = new org.json.JSONArray();
            org.json.JSONObject o = new org.json.JSONObject();
            o.put("n", name); o.put("a", l.getLatitude()); o.put("o", l.getLongitude()); o.put("t", System.currentTimeMillis());
            out.put(o);
            for (int i = 0; i < old.length() && out.length() < 20; i++) out.put(old.opt(i));
            prefs.edit().putString("park_saved", out.toString()).apply();
            toast("اتحفظ مكان الركن: " + name);
            parkOpenPanel();
        } catch (Throwable ignored) { }
    }

    private void parkDelete(int idx) {
        try {
            org.json.JSONArray old = parkSaved(), out = new org.json.JSONArray();
            for (int i = 0; i < old.length(); i++) if (i != idx) out.put(old.opt(i));
            prefs.edit().putString("park_saved", out.toString()).apply();
            parkOpenPanel();
        } catch (Throwable ignored) { }
    }

    private void parkGo(org.json.JSONObject o) {
        Nav.Place p = new Nav.Place();
        p.lat = o.optDouble("a"); p.lon = o.optDouble("o");
        p.name = o.optString("n");
        p.sub = String.format(java.util.Locale.US, "%.5f, %.5f", p.lat, p.lon);
        startInternalNav(p);
    }

    /** نافذة أماكن الركن: قائمة بالأسماء + الوقت + المسافة، ودوسة واحدة = مشوار ليها. */
    private void parkOpenPanel() {
        final org.json.JSONArray a = parkSaved();
        int n = a.length();
        String[] items = new String[n + 1];
        for (int i = 0; i < n; i++) {
            org.json.JSONObject o = a.optJSONObject(i);
            String dist = parkDist(o.optDouble("a"), o.optDouble("o"));
            items[i] = "P  " + o.optString("n") + "   ·   " + parkAgo(o.optLong("t")) + (dist.length() > 0 ? "   ·   " + dist : "");
        }
        items[n] = n == 0 ? "لسه مفيش أماكن محفوظة" : "🗑  امسح مكان محفوظ…";
        new TB(this, dlg()).raw().setTitle("أماكن الركن")
            .setItems(items, new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
                if (w < a.length()) { parkGo(a.optJSONObject(w)); return; }
                if (a.length() == 0) { parkSaveHere(); return; }
                parkAskDelete();
            }})
            .setPositiveButton("＋ احفظ مكان الركن الحالي", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) { parkSaveHere(); } })
            .setNegativeButton("إغلاق", null).show();
    }

    private void parkAskDelete() {
        final org.json.JSONArray a = parkSaved();
        String[] names = new String[a.length()];
        for (int i = 0; i < a.length(); i++) names[i] = a.optJSONObject(i).optString("n");
        new TB(this, dlg()).raw().setTitle("امسح أنهي مكان؟")
            .setItems(names, new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, final int w) {
                new TB(Main.this, dlg()).raw().setTitle("امسح «" + a.optJSONObject(w).optString("n") + "»؟")
                    .setPositiveButton("امسح", new DialogInterface.OnClickListener() { public void onClick(DialogInterface dd, int x) { parkDelete(w); } })
                    .setNegativeButton("إلغاء", null).show();
            }})
            .setNegativeButton("إلغاء", null).show();
    }

    private org.json.JSONArray myPlaces() {
        try { return new org.json.JSONArray(prefs.getString("my_places", "[]")); } catch (Throwable e) { return new org.json.JSONArray(); }
    }

    private String slotLabel(String key) {
        if ("nav_home".equals(key)) return I18n.t("Casa");
        if ("nav_work".equals(key)) return I18n.t("Trabajo");
        org.json.JSONArray a = myPlaces();
        for (int i = 0; i < a.length(); i++) if (key.equals(a.optJSONObject(i).optString("k"))) return a.optJSONObject(i).optString("n");
        return key;
    }

    private boolean isMyPlaceKey(String key) { return key != null && key.startsWith("nav_p_"); }

    /** Pone el nombre de la lista dentro del lugar guardado (así se ve igual en la ruta y en la voz). */
    private void saveSlot(String key, Nav.Place p) {
        if (isMyPlaceKey(key) && p != null) {
            Nav.Place q = new Nav.Place();
            q.lat = p.lat; q.lon = p.lon;
            q.name = slotLabel(key);
            q.sub = p.name != null && !p.name.equals(q.name) ? p.name : String.format(java.util.Locale.US, "%.5f, %.5f", p.lat, p.lon);
            p = q;
        }
        Nav.setSavedPlace(this, key, p);
        toast(I18n.t("Guardado en") + " " + slotLabel(key));
    }

    private void removeMyPlace(String key) {
        org.json.JSONArray a = myPlaces(), b = new org.json.JSONArray();
        for (int i = 0; i < a.length(); i++) if (!key.equals(a.optJSONObject(i).optString("k"))) b.put(a.opt(i));
        prefs.edit().putString("my_places", b.toString()).apply();
        Nav.setSavedPlace(this, key, null);
    }

    /** Agrega un nombre a «أماكني» y devuelve su clave (o null si ya existe / está vacío). */
    private String newMyPlace(String name) {
        name = name == null ? "" : name.trim();
        if (name.length() == 0) return null;
        org.json.JSONArray a = myPlaces();
        for (int i = 0; i < a.length(); i++)
            if (name.equals(a.optJSONObject(i).optString("n"))) { toast("Ya existe un lugar con ese nombre"); return null; }
        String k = "nav_p_" + Long.toString(System.currentTimeMillis(), 36);
        try { a.put(new org.json.JSONObject().put("k", k).put("n", name)); } catch (Throwable ignored) { }
        prefs.edit().putString("my_places", a.toString()).apply();
        return k;
    }

    /** Elegir de dónde sale el lugar: aquí, buscando o con el alfiler en el mapa. */
    private void chooseSlotSource(final String key, final boolean insertActive) {
        new TB(this, dlg()).raw().setTitle(slotLabel(key))
            .setItems(new String[]{I18n.t("Aquí donde estoy"), I18n.t("Cambiar (buscar)"), I18n.t("Elegir en el mapa")}, new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    if (w == 0) { if (saveCurrentGpsAs(key, slotLabel(key))) openNavSearch(insertActive); }
                    else {
                        saveSlotKey = key; saveSlotAt = SystemClock.elapsedRealtime();
                        if (w == 1) openNavSearch(false); else toast("Deja presionado el mapa para elegir un punto");
                    }
                }
            }).setNegativeButton("Cancelar", null).show();
    }

    private void addMyPlaceSlots(LinearLayout body, final android.app.AlertDialog[] dref, final boolean insertActive, final boolean[] addStopMode) {
        org.json.JSONArray a = myPlaces();
        int n = a.length() + 1;   // + «مكان جديد»
        LinearLayout row = null;
        for (int i = 0; i < n; i++) {
            if (i % 2 == 0) {
                row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
                rlp.bottomMargin = (int) (8 * s);
                body.addView(row, rlp);
            }
            boolean left = i % 2 == 0;
            if (i < a.length()) {
                org.json.JSONObject o = a.optJSONObject(i);
                addQuickSlot(row, o.optString("k"), o.optString("n"), left, dref, insertActive, addStopMode);
            } else {
                LinearLayout slot = new LinearLayout(this);
                slot.setOrientation(LinearLayout.VERTICAL);
                slot.setGravity(Gravity.CENTER);
                slot.setBackground(round(INNER, 12));
                slot.setPadding((int) (12 * s), (int) (9 * s), (int) (12 * s), (int) (9 * s));
                slot.addView(tv("+ " + I18n.t("Lugar nuevo"), 14, RED, true));
                TextView sub = tv(I18n.t("Casa de mamá, la granja…"), 11, MUTED, false);
                sub.setPadding(0, (int) (2 * s), 0, 0);
                slot.addView(sub);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
                if (left) lp.rightMargin = (int) (8 * s);
                row.addView(slot, lp);
                slot.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                    if (dref[0] != null) try { dref[0].dismiss(); } catch (Throwable ignored) { }
                    askText(I18n.t("Nombre del lugar"), "", new TextCb() { public void on(String name) {
                        String k = newMyPlace(name);
                        if (k != null) chooseSlotSource(k, insertActive);
                    }});
                }});
                if (left) row.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
            }
        }
        // sugerencia: un sitio donde se estaciona mucho y no está guardado
        final org.json.JSONObject sug = frequentSpot();
        if (sug != null) {
            LinearLayout box = new LinearLayout(this);
            box.setOrientation(LinearLayout.HORIZONTAL);
            box.setGravity(Gravity.CENTER_VERTICAL);
            box.setBackground(round(0x332DBE6C, 12));
            box.setPadding((int) (12 * s), (int) (8 * s), (int) (6 * s), (int) (8 * s));
            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.addView(tv("📍 " + I18n.t("Vas mucho a este lugar") + " (" + sug.optInt("n") + " " + I18n.t("días") + ")", 13, TEXT, true));
            col.addView(tv(I18n.t("Toca para ponerle nombre y guardarlo"), 11, SOFT, false));
            box.addView(col, new LinearLayout.LayoutParams(0, -2, 1));
            TextView no = tv("✕", 18, MUTED, true);
            no.setPadding((int) (12 * s), (int) (4 * s), (int) (12 * s), (int) (4 * s));
            box.addView(no);
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-1, -2);
            blp.bottomMargin = (int) (8 * s);
            body.addView(box, blp);
            box.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                if (dref[0] != null) try { dref[0].dismiss(); } catch (Throwable ignored) { }
                askText(I18n.t("Nombre del lugar"), "", new TextCb() { public void on(String name) {
                    String k = newMyPlace(name);
                    if (k == null) return;
                    Nav.Place p = new Nav.Place();
                    p.lat = sug.optDouble("a"); p.lon = sug.optDouble("o"); p.name = name.trim();
                    saveSlot(k, p);
                    openNavSearch(insertActive);
                }});
            }});
            no.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                spotIgnore(sug);
                if (dref[0] != null) try { dref[0].dismiss(); } catch (Throwable ignored) { }
                openNavSearch(insertActive);
            }});
        }
    }

    /** El sitio con más días estacionado (3 o más) que no está guardado ni descartado. */
    private org.json.JSONObject frequentSpot() {
        try {
            org.json.JSONArray a = new org.json.JSONArray(prefs.getString("park_spots", "[]"));
            List<Nav.Place> saved = new ArrayList<Nav.Place>();
            saved.add(Nav.savedPlace(this, "nav_home")); saved.add(Nav.savedPlace(this, "nav_work"));
            org.json.JSONArray m = myPlaces();
            for (int i = 0; i < m.length(); i++) saved.add(Nav.savedPlace(this, m.optJSONObject(i).optString("k")));
            org.json.JSONObject best = null;
            float[] d = new float[1];
            for (int i = 0; i < a.length(); i++) {
                org.json.JSONObject o = a.getJSONObject(i);
                if (o.optBoolean("x") || o.optInt("n") < 3) continue;
                boolean known = false;
                for (Nav.Place p : saved) {
                    if (p == null) continue;
                    Location.distanceBetween(p.lat, p.lon, o.getDouble("a"), o.getDouble("o"), d);
                    if (d[0] < 250) { known = true; break; }
                }
                if (!known && (best == null || o.optInt("n") > best.optInt("n"))) best = o;
            }
            return best;
        } catch (Throwable e) { return null; }
    }

    private void spotIgnore(org.json.JSONObject sug) {
        try {
            org.json.JSONArray a = new org.json.JSONArray(prefs.getString("park_spots", "[]"));
            for (int i = 0; i < a.length(); i++) {
                org.json.JSONObject o = a.getJSONObject(i);
                if (Math.abs(o.getDouble("a") - sug.getDouble("a")) < 1e-6 && Math.abs(o.getDouble("o") - sug.getDouble("o")) < 1e-6) o.put("x", true);
            }
            prefs.edit().putString("park_spots", a.toString()).apply();
        } catch (Throwable ignored) { }
    }

    private void addQuickSlot(LinearLayout parent, final String key, final String label, boolean leftMarginRight,
                              final android.app.AlertDialog[] dref, final boolean insertActive, final boolean[] addStopMode) {
        final Nav.Place saved = Nav.savedPlace(this, key);
        LinearLayout slot = new LinearLayout(this);
        slot.setOrientation(LinearLayout.VERTICAL);
        slot.setBackground(round(INNER, 12));
        slot.setPadding((int) (12 * s), (int) (9 * s), (int) (12 * s), (int) (9 * s));
        slot.addView(tv(label, 14, TEXT, true));
        TextView sub = tv("", 11, saved != null ? SOFT : MUTED, false);
        sub.setText(saved != null ? (isMyPlaceKey(key) && saved.sub != null && saved.sub.length() > 0 ? saved.sub : saved.name) : I18n.t("Toca para guardar GPS"));
        sub.setPadding(0, (int) (2 * s), 0, 0);
        slot.addView(sub);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
        if (leftMarginRight) lp.rightMargin = (int) (8 * s);
        parent.addView(slot, lp);
        slot.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (dref[0] != null) try { dref[0].dismiss(); } catch (Throwable ignored) { }
                if (saved != null) {
                    handlePickedPlace(saved, insertActive, addStopMode != null && addStopMode[0]);
                } else if (saveCurrentGpsAs(key, label)) {
                    openNavSearch(insertActive);
                }
            }
        });
        if (saved == null) {
            // todavía sin guardar: dejarlo presionado deja elegirlo con la búsqueda o el alfiler (no solo el GPS)
            slot.setOnLongClickListener(new View.OnLongClickListener() {
                public boolean onLongClick(View v) {
                    if (dref[0] != null) try { dref[0].dismiss(); } catch (Throwable ignored) { }
                    String[] it0 = isMyPlaceKey(key)
                        ? new String[]{I18n.t("Actualizar con GPS actual"), I18n.t("Cambiar (buscar)"), I18n.t("Cambiar el nombre"), I18n.t("Borrar")}
                        : new String[]{I18n.t("Actualizar con GPS actual"), I18n.t("Cambiar (buscar)")};
                    new TB(Main.this, dlg()).raw().setTitle(I18n.t(label))
                        .setItems(it0, new DialogInterface.OnClickListener() {
                            public void onClick(DialogInterface d, int w) {
                                if (w == 0) { if (saveCurrentGpsAs(key, label)) openNavSearch(insertActive); }
                                else if (w == 1) { saveSlotKey = key; saveSlotAt = SystemClock.elapsedRealtime(); openNavSearch(false); }
                                else if (w == 2) renameMyPlace(key, insertActive);
                                else { removeMyPlace(key); toast("Eliminado"); openNavSearch(insertActive); }
                            }
                        }).setNegativeButton("Cancelar", null).show();
                    return true;
                }
            });
        }
        if (saved != null) {
            slot.setOnLongClickListener(new View.OnLongClickListener() {
                public boolean onLongClick(View v) {
                    if (dref[0] != null) try { dref[0].dismiss(); } catch (Throwable ignored) { }
                    String[] items = isMyPlaceKey(key) ? new String[]{
                        I18n.t("Ir ahora"),
                        I18n.t("Añadir como parada"),
                        I18n.t("Actualizar con GPS actual"),
                        I18n.t("Cambiar (buscar)"),
                        I18n.t("Borrar"),
                        I18n.t("Cambiar el nombre")
                    } : new String[]{
                        I18n.t("Ir ahora"),
                        I18n.t("Añadir como parada"),
                        I18n.t("Actualizar con GPS actual"),
                        I18n.t("Cambiar (buscar)"),
                        I18n.t("Borrar")
                    };
                    new TB(Main.this, dlg()).raw()
                        .setTitle(I18n.t(label))
                        .setItems(items, new DialogInterface.OnClickListener() {
                            public void onClick(DialogInterface d, int w) {
                                if (w == 0) startInternalNav(saved);
                                else if (w == 1) handlePickedPlace(saved, insertActive, true);
                                else if (w == 2) { if (saveCurrentGpsAs(key, label)) openNavSearch(insertActive); }
                                else if (w == 3) { saveSlotKey = key; saveSlotAt = SystemClock.elapsedRealtime(); openNavSearch(false); }
                                else if (w == 5) renameMyPlace(key, insertActive);
                                else if (isMyPlaceKey(key)) { removeMyPlace(key); toast("Eliminado"); openNavSearch(insertActive); }
                                else {
                                    Nav.setSavedPlace(Main.this, key, null);
                                    toast("Eliminado");
                                    openNavSearch(insertActive);
                                }
                            }
                        })
                        .setNegativeButton("Cancelar", null)
                        .show();
                    return true;
                }
            });
        }
    }

    private void renameMyPlace(final String key, final boolean insertActive) {
        askText(I18n.t("Nombre del lugar"), slotLabel(key), new TextCb() { public void on(String name) {
            name = name.trim();
            if (name.length() == 0) return;
            org.json.JSONArray a = myPlaces();
            try {
                for (int i = 0; i < a.length(); i++) if (key.equals(a.getJSONObject(i).optString("k"))) a.getJSONObject(i).put("n", name);
            } catch (Throwable ignored) { }
            prefs.edit().putString("my_places", a.toString()).apply();
            Nav.Place p = Nav.savedPlace(Main.this, key);
            if (p != null) { p.name = name; Nav.setSavedPlace(Main.this, key, p); }
            openNavSearch(insertActive);
        }});
    }

    private boolean saveCurrentGpsAs(String key, String label) {
        if (Double.isNaN(wLat) || Double.isNaN(wLon)) seedLastLocation();
        if (Double.isNaN(wLat) || Double.isNaN(wLon)) {
            toast("Esperando señal GPS para guardar ubicación");
            return false;
        }
        Nav.Place p = new Nav.Place();
        p.name = I18n.t(label);
        p.sub = String.format(java.util.Locale.US, "%.5f, %.5f", wLat, wLon);
        p.lat = wLat;
        p.lon = wLon;
        saveSlot(key, p);
        return true;
    }

    private void addPlaceSection(LinearLayout body, String title, List<Nav.Place> items,
                                 final android.app.AlertDialog[] dref, final boolean insertActive, final boolean[] addStopMode) {
        if (items == null || items.isEmpty()) return;
        TextView hdr = tv(title, 11, MUTED, true);
        hdr.setPadding(0, (int) (8 * s), 0, (int) (6 * s));
        body.addView(hdr);
        for (int i = 0; i < items.size(); i++) {
            final Nav.Place p = items.get(i);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setBackground(round(INNER, 12));
            row.setPadding((int) (14 * s), (int) (10 * s), (int) (14 * s), (int) (10 * s));
            TextView nt = tv("", 15, TEXT, true);
            nt.setText(p.name);
            row.addView(nt);
            if (p.sub != null && p.sub.length() > 0) {
                TextView st = tv("", 12, MUTED, false);
                st.setText(p.sub);
                st.setPadding(0, (int) (2 * s), 0, 0);
                row.addView(st);
            }
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
            rlp.bottomMargin = (int) (6 * s);
            body.addView(row, rlp);
            row.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    if (dref[0] != null) try { dref[0].dismiss(); } catch (Throwable ignored) { }
                    handlePickedPlace(p, insertActive, addStopMode != null && addStopMode[0]);
                }
            });
            row.setOnLongClickListener(new View.OnLongClickListener() {
                public boolean onLongClick(View v) {
                    if (dref[0] != null) try { dref[0].dismiss(); } catch (Throwable ignored) { }
                    openPlaceOptions(p);
                    return true;
                }
            });
        }
    }

    private void openPlaceOptions(final Nav.Place p) {
        final boolean fav = Nav.isFavorite(this, p);
        String[] items = {
            I18n.t("Ir ahora"),
            I18n.t("Añadir como parada"),
            I18n.t(fav ? "Quitar de favoritos" : "Añadir a favoritos"),
            I18n.t("Guardar como Casa"),
            I18n.t("Guardar como Trabajo")
        };
        new TB(this, dlg()).raw()
            .setTitle(p.name)
            .setItems(items, new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    if (w == 0) startInternalNav(p);
                    else if (w == 1) handlePickedPlace(p, false, true);
                    else if (w == 2) {
                        boolean added = Nav.toggleFavorite(Main.this, p);
                        toast(added ? "Añadido a favoritos" : "Quitado de favoritos");
                    } else if (w == 3) {
                        Nav.setSavedPlace(Main.this, "nav_home", p);
                        toast("Guardado en Casa");
                    } else {
                        Nav.setSavedPlace(Main.this, "nav_work", p);
                        toast("Guardado en Trabajo");
                    }
                }
            })
            .setNegativeButton("Cerrar", null)
            .show();
    }

    private void handlePickedPlace(Nav.Place p, boolean insertActive, boolean asStop) {
        if (p == null) return;
        if (saveSlotKey != null) {
            String k = saveSlotKey;
            saveSlotKey = null;
            if (SystemClock.elapsedRealtime() - saveSlotAt < 300000) {
                saveSlot(k, p);
                openNavSearch(false);
                return;
            }
        }
        if (insertActive) {
            insertStopIntoActive(p);
            return;
        }
        if (asStop) {
            pendingStops.add(p);
            toast(I18n.t("Parada añadida") + ": " + p.name);
            openNavSearch(false);
            return;
        }
        startInternalNav(p);
    }

    private void insertStopIntoActive(Nav.Place stop) {
        Nav.Route cur = Nav.active;
        if (cur == null) { startInternalNav(stop); return; }
        List<Nav.Place> stops = new ArrayList<Nav.Place>();
        if (cur.waypoints != null) stops.addAll(cur.waypoints);
        stops.add(stop);
        Nav.Place dest = new Nav.Place();
        dest.name = cur.destName != null && cur.destName.length() > 0
                ? cur.destName : String.format(java.util.Locale.US, "%.5f, %.5f", cur.destLat, cur.destLon);
        dest.lat = cur.destLat;
        dest.lon = cur.destLon;
        stops.add(dest);
        startRouteWithStops(stops, dest, false);
    }

    private void searchNav(String query, final boolean insertActive, final boolean asStop) {
        final String q = query == null ? "" : query.trim();
        if (q.length() == 0) { toast("Escribe una dirección o lugar"); return; }
        toast("Buscando…");
        Nav.search(this, q, wLat, wLon, useMph(), new Nav.SearchCb() {
            public void onResult(List<Nav.Place> places, String error) {
                if (isFinishing()) return;
                if (places == null) { toast(error != null ? error : "No se pudo buscar"); return; }
                if (places.isEmpty()) { toast("No se encontraron resultados"); return; }
                String pfx = I18n.t(insertActive || asStop ? "Elegir parada" : "Resultados");
                showSearchResults(pfx + ": " + q, places, insertActive, asStop);
            }
        });
    }

    private void searchNavCategory(String cat, final String label, final boolean insertActive, final boolean asStop) {
        if (Double.isNaN(wLat) || Double.isNaN(wLon)) seedLastLocation();
        toast("Buscando…");
        Nav.searchCategory(cat, wLat, wLon, useMph(), new Nav.SearchCb() {
            public void onResult(List<Nav.Place> places, String error) {
                if (isFinishing()) return;
                if (places == null || places.isEmpty()) {
                    toast(error != null ? error : "No se encontraron resultados");
                    return;
                }
                String tit = insertActive || asStop ? I18n.t("Elegir parada") + " · " + I18n.t(label) : I18n.t(label);
                showSearchResults(tit, places, insertActive, asStop);
            }
        });
    }

    private void showSearchResults(String title, final List<Nav.Place> places, final boolean insertActive, final boolean asStop) {
        BaseAdapter ad = new BaseAdapter() {
            public int getCount() { return places.size(); }
            public Object getItem(int pos) { return places.get(pos); }
            public long getItemId(int pos) { return pos; }
            public View getView(int pos, View cv, ViewGroup parent) {
                Nav.Place p = places.get(pos);
                LinearLayout row = new LinearLayout(Main.this);
                row.setOrientation(LinearLayout.VERTICAL);
                row.setPadding((int) (22 * s), (int) (12 * s), (int) (22 * s), (int) (12 * s));
                TextView t = tv("", 16, TEXT, true);
                t.setText(p.name);
                row.addView(t);
                if (p.sub != null && p.sub.length() > 0) {
                    TextView sub = tv("", 13, MUTED, false);
                    sub.setText(p.sub);
                    sub.setPadding(0, (int) (2 * s), 0, 0);
                    row.addView(sub);
                }
                return row;
            }
        };
        new TB(Main.this, dlg()).raw()
            .setTitle(title)
            .setAdapter(ad, new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) { handlePickedPlace(places.get(w), insertActive, asStop); }
            })
            .setNegativeButton("Cancelar", null)
            .show();
    }

    private void startInternalNav(final Nav.Place dest) {
        List<Nav.Place> stops = new ArrayList<Nav.Place>(pendingStops.size() + 1);
        stops.addAll(pendingStops);
        stops.add(dest);
        boolean wantAlt = stops.size() == 1 && prefs.getBoolean("nav_alternatives", true);
        startRouteWithStops(stops, dest, wantAlt);
    }

    // ── «Reintentar» (Elsadek Car): si la ruta no se calculó, el botón «Elige tu destino» del mapa pasa a ser
    // «Reintentar» con el mismo destino y paradas: no hace falta volver a elegirlo. ──
    private TextView retryBtn;
    private List<Nav.Place> retryStops;
    private Nav.Place retryDest;
    private boolean retryAlt;

    private void showRetry(List<Nav.Place> stops, Nav.Place dest, boolean alt) {
        retryStops = stops == null ? null : new ArrayList<Nav.Place>(stops);
        retryDest = dest;
        retryAlt = alt;
        boolean on = dest != null && extrasOn();
        if (retryBtn != null) retryBtn.setVisibility(on ? View.VISIBLE : View.GONE);
        if (navSearchBtn != null && on) navSearchBtn.setVisibility(View.GONE);
        else if (!on) refreshStates();
    }

    private void startRouteWithStops(final List<Nav.Place> stops, final Nav.Place dest, boolean wantAlt) {
        final boolean wantAlt0 = wantAlt;
        if (Double.isNaN(wLat) || Double.isNaN(wLon)) seedLastLocation();
        if (Double.isNaN(wLat) || Double.isNaN(wLon)) {
            toast("Esperando señal GPS para calcular la ruta");
            return;
        }
        Nav.saveRecent(this, dest);
        if (Nav.active == null) Nav.savedHeadingUp = prefs.getBoolean("map_heading", false);
        toast("Calculando ruta…");
        Nav.fetchRoutes(this, wLat, wLon, stops, wantAlt && stops.size() == 1, new Nav.RoutesCb() {
            public void onRoutes(List<Nav.Route> routes, String error) {
                if (isFinishing()) return;
                if (routes == null || routes.isEmpty()) {
                    android.util.Log.w("StradaNav", "sin ruta: " + error);
                    toast(error != null ? error : "No se pudo calcular la ruta");
                    showRetry(stops, dest, wantAlt0);
                    return;
                }
                showRetry(null, null, false);
                pendingStops.clear();
                if (routes.size() == 1) activateChosenRoute(routes.get(0));
                else showRouteChooser(routes);
            }
        });
    }

    private void activateChosenRoute(Nav.Route r) {
        Nav.activate(this, r);
        Nav.announceStart(this, r);
        try {   // Elsadek Car: viaje de más de 50 km → dua del viaje completo, después del aviso de la ruta
            if (extrasOn() && prefs.getBoolean("dua_safar", true) && r.cumDistM[r.cumDistM.length - 1] > 50000)
                h.postDelayed(new Runnable() { public void run() { sayDuaSafar(); } }, 7000);
        } catch (Throwable ignored) { }
        LiveMapView.headingUp = true;
        updateNavHud();
        if (liveMap != null) { liveMap.invalidate(); liveMap.flyIntro(); }   // vuelo suave desde toda la ruta hasta la flecha
        if (!r.incidents.isEmpty()) {
            toast(r.incidents.size() + " " + I18n.t(r.incidents.size() == 1 ? "incidente en la ruta" : "incidentes en la ruta"));
        } else if ("cache".equals(r.source)) {
            toast("Ruta guardada (sin conexión)");
        } else if (r.offline) {
            toast("Ruta aproximada (mapa local sin conexión)");
        }
    }

    private void showRouteChooser(final List<Nav.Route> routes) {
        final Nav.Route prevActive = Nav.active;
        Nav.active = routes.get(0);
        Nav.altRoutes = new ArrayList<Nav.Route>(routes.subList(1, routes.size()));
        if (liveMap != null) liveMap.invalidate();

        final boolean mph = useMph();
        BaseAdapter ad = new BaseAdapter() {
            public int getCount() { return routes.size(); }
            public Object getItem(int pos) { return routes.get(pos); }
            public long getItemId(int pos) { return pos; }
            public View getView(int pos, View cv, ViewGroup parent) {
                Nav.Route rt = routes.get(pos);
                LinearLayout row = new LinearLayout(Main.this);
                row.setOrientation(LinearLayout.VERTICAL);
                row.setPadding((int) (22 * s), (int) (12 * s), (int) (22 * s), (int) (12 * s));
                TextView t = tv("", 16, pos == 0 ? RED : TEXT, true);
                t.setText(I18n.t("Ruta") + " " + (pos + 1) + (pos == 0 ? " · " + I18n.t("Más rápida") : ""));
                row.addView(t);
                String detail = Nav.fmtEta(Main.this, rt.totalDurS, rt.totalDistM, mph);
                int dMin = (int) Math.round(rt.trafficDelayS / 60.0);
                if (dMin >= 1) detail += " (+" + dMin + " min)";
                if (!rt.incidents.isEmpty()) {
                    detail += " · " + rt.incidents.size() + " " + I18n.t(rt.incidents.size() == 1 ? "incidente" : "incidentes");
                }
                TextView sub = tv("", 13, MUTED, false);
                sub.setText(detail);
                sub.setPadding(0, (int) (2 * s), 0, 0);
                row.addView(sub);
                return row;
            }
        };
        final boolean[] chosen = {false};
        new TB(Main.this, dlg()).raw()
            .setTitle(I18n.t("Elegir ruta"))
            .setAdapter(ad, new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    chosen[0] = true;
                    activateChosenRoute(routes.get(w));
                }
            })
            .setNegativeButton("Cancelar", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    if (!chosen[0]) {
                        Nav.active = prevActive;
                        Nav.altRoutes = null;
                        updateNavHud();
                        if (liveMap != null) liveMap.invalidate();
                    }
                }
            })
            .setOnCancelListener(new DialogInterface.OnCancelListener() {
                public void onCancel(DialogInterface d) {
                    if (!chosen[0]) {
                        Nav.active = prevActive;
                        Nav.altRoutes = null;
                        updateNavHud();
                        if (liveMap != null) liveMap.invalidate();
                    }
                }
            })
            .show();
    }

    private void showIncidentsDialog(Nav.Route r) {
        if (r == null || r.incidents.isEmpty()) return;
        LinearLayout lay = new LinearLayout(this);
        lay.setOrientation(LinearLayout.VERTICAL);
        lay.setPadding((int) (20 * s), (int) (8 * s), (int) (20 * s), (int) (8 * s));
        for (int i = 0; i < r.incidents.size(); i++) {
            Nav.Incident inc = r.incidents.get(i);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setBackground(round(INNER, 10));
            row.setPadding((int) (12 * s), (int) (9 * s), (int) (12 * s), (int) (9 * s));
            TextView t = tv("", 14, TEXT, true);
            t.setSingleLine(false);
            t.setText(inc.desc != null && inc.desc.length() > 0 ? inc.desc : Nav.incidentLabel(inc.category));
            row.addView(t);
            if (inc.delayS >= 60) {
                TextView sub = tv("", 12, 0xFFF5A623, false);
                sub.setText("+" + Math.round(inc.delayS / 60.0) + " min");
                sub.setPadding(0, (int) (2 * s), 0, 0);
                row.addView(sub);
            }
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
            rlp.bottomMargin = (int) (6 * s);
            lay.addView(row, rlp);
        }
        android.widget.ScrollView sc = new android.widget.ScrollView(this);
        sc.addView(lay);
        new TB(this, dlg()).wide()
            .setTitle("Incidentes en la ruta")
            .setView(sc)
            .setPositiveButton("Cerrar", null)
            .show();
    }

    private void stopInternalNav() {
        Nav.stop(this);
        LiveMapView.headingUp = prefs.getBoolean("map_heading", false);
        updateNavHud();
        if (liveMap != null) liveMap.invalidate();
    }

    private void openNavMenu() {
        final Nav.Route r = Nav.active;
        if (r == null) { openNavSearch(); return; }
        final boolean voice = prefs.getBoolean("nav_voice", true);
        final boolean clockEta = prefs.getBoolean("nav_eta_clock", false);
        final boolean heading = LiveMapView.headingUp;
        final Nav.Place curDest = new Nav.Place();
        curDest.name = r.destName != null && r.destName.length() > 0
                ? r.destName : String.format(java.util.Locale.US, "%.5f, %.5f", r.destLat, r.destLon);
        curDest.lat = r.destLat;
        curDest.lon = r.destLon;
        final boolean favNow = Nav.isFavorite(this, curDest);

        final java.util.List<String> labels = new java.util.ArrayList<String>();
        final java.util.List<Runnable> actions = new java.util.ArrayList<Runnable>();
        if (!r.incidents.isEmpty()) {
            labels.add(I18n.t("Incidentes en la ruta") + " (" + r.incidents.size() + ")");
            actions.add(new Runnable() { public void run() { showIncidentsDialog(r); } });
        }
        labels.add(I18n.t("Cambiar destino"));
        actions.add(new Runnable() { public void run() { openNavSearch(false); } });
        labels.add(I18n.t("Añadir parada en ruta"));
        actions.add(new Runnable() { public void run() { openNavSearch(true); } });
        labels.add(I18n.t(clockEta ? "Mostrar tiempo restante" : "Mostrar hora de llegada"));
        actions.add(new Runnable() {
            public void run() {
                prefs.edit().putBoolean("nav_eta_clock", !clockEta).apply();
                updateNavHud();
            }
        });
        labels.add(I18n.t(voice ? "Silenciar voz de guía" : "Activar voz de guía"));
        actions.add(new Runnable() {
            public void run() {
                prefs.edit().putBoolean("nav_voice", !voice).apply();
                toast(!voice ? "Voz activada" : "Voz silenciada");
            }
        });
        labels.add(I18n.t(heading ? "Vista Norte arriba" : "Vista en dirección de marcha"));
        actions.add(new Runnable() {
            public void run() {
                LiveMapView.headingUp = !heading;
                if (liveMap != null) liveMap.invalidate();
            }
        });
        labels.add(I18n.t("Recalcular ruta"));
        actions.add(new Runnable() {
            public void run() {
                List<Nav.Place> stops = new ArrayList<Nav.Place>();
                if (r.waypoints != null) stops.addAll(r.waypoints);
                stops.add(curDest);
                startRouteWithStops(stops, curDest, false);
            }
        });
        labels.add(I18n.t(favNow ? "Quitar de favoritos" : "Añadir a favoritos"));
        actions.add(new Runnable() {
            public void run() {
                boolean added = Nav.toggleFavorite(Main.this, curDest);
                toast(added ? "Añadido a favoritos" : "Quitado de favoritos");
            }
        });
        labels.add(I18n.t("Guardar como Casa"));
        actions.add(new Runnable() {
            public void run() {
                Nav.setSavedPlace(Main.this, "nav_home", curDest);
                toast("Guardado en Casa");
            }
        });
        labels.add(I18n.t("Guardar como Trabajo"));
        actions.add(new Runnable() {
            public void run() {
                Nav.setSavedPlace(Main.this, "nav_work", curDest);
                toast("Guardado en Trabajo");
            }
        });
        if (extrasOn()) {
            labels.add(I18n.t("Guardar en mis lugares"));
            actions.add(new Runnable() { public void run() {
                askText(I18n.t("Nombre del lugar"), "", new TextCb() { public void on(String name) {
                    String k = newMyPlace(name);
                    if (k != null) saveSlot(k, curDest);
                }});
            }});
        }
        labels.add(I18n.t("Abrir en otra app"));
        actions.add(new Runnable() { public void run() { openExternalNavApp(); } });
        labels.add(I18n.t("Detener navegación"));
        actions.add(new Runnable() { public void run() { stopInternalNav(); } });

        String title = r.destName != null && r.destName.length() > 0 ? r.destName : I18n.t("Navegación en el mapa");
        if ("cache".equals(r.source)) title = title + " (" + I18n.t("ruta guardada") + ")";
        else if (r.offline) title = title + " (" + I18n.t("sin conexión · aproximada") + ")";
        else if ("tomtom".equals(r.source)) title = title + " (" + I18n.t("con tráfico") + ")";
        new TB(this, dlg()).raw()
            .setTitle(title)
            .setItems(labels.toArray(new String[0]), new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    if (w >= 0 && w < actions.size()) actions.get(w).run();
                }
            })
            .setNegativeButton("Cerrar", null)
            .show();
    }

    private boolean launchComponent(ComponentName cn) {
        try {
            Intent i = new Intent(Intent.ACTION_MAIN);
            i.addCategory(Intent.CATEGORY_LAUNCHER);
            i.setComponent(cn);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
            startActivity(i);
            return true;
        } catch (Throwable e) { return false; }
    }

    private String autoLabel(String key, String[] pkgs, String none) {
        String c = prefs.getString(key, null);
        if ("nav_app".equals(key) && "internal".equals(c)) {
            return I18n.t("En el mapa de StradaOS");
        }
        if (c != null) return labelOf(c);
        String p = firstInstalled(pkgs);
        return p != null ? "Automático · " + labelOf(p) : none;
    }

    // ───────────────────────── helpers de UI ─────────────────────────

    private TextView tv(String t, float size, int color, boolean medium) {
        TextView v = new TextView(this);
        v.setText(I18n.t(t));
        v.setTextColor(color);
        v.setTextSize(TypedValue.COMPLEX_UNIT_PX, size * s * FONT);
        v.setIncludeFontPadding(false);
        v.setSingleLine(true);
        v.setEllipsize(TextUtils.TruncateAt.END);
        v.setTypeface(Typeface.create(medium ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL));
        return v;
    }

    private GradientDrawable round(int color, float r) {
        GradientDrawable d;
        if (look3d && Color.alpha(color) == 255) {
            // 3D: un poco más claro arriba, más oscuro abajo, y un borde claro fino (como luz desde arriba)
            d = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{shade(color, 0.10f), shade(color, -0.14f)});
            d.setStroke(Math.max(1, (int) (s * 0.8f)), shade(color, 0.22f));
        } else {
            d = new GradientDrawable();
            d.setColor(color);
            // كروت نص شفافة فوق الخلفية: حرف فاتح رفيع زي الإزاز
            if (color == CARD && Color.alpha(color) < 255) d.setStroke(Math.max(1, (int) s), 0x26FFFFFF);
        }
        d.setCornerRadius(r * s);
        return d;
    }

    /** Estilo 3D (Ajustes → Apariencia); en Elsadek Car arranca encendido. */
    static boolean look3d;

    /** f > 0 aclara hacia blanco, f < 0 oscurece hacia negro. */
    static int shade(int c, float f) {
        int a = Color.alpha(c), r = Color.red(c), g = Color.green(c), b = Color.blue(c);
        if (f >= 0) { r += (int) ((255 - r) * f); g += (int) ((255 - g) * f); b += (int) ((255 - b) * f); }
        else { r = (int) (r * (1 + f)); g = (int) (g * (1 + f)); b = (int) (b * (1 + f)); }
        return Color.argb(a, r, g, b);
    }

    private void place(ViewGroup parent, View v, float x, float y, float w, float hh) {
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams((int) (w * s), (int) (hh * s));
        lp.gravity = Gravity.TOP | Gravity.LEFT;
        lp.leftMargin = (int) (x * s);
        lp.topMargin = (int) (y * s);
        parent.addView(v, lp);
    }

    private void placeWrap(ViewGroup parent, View v, float x, float y) {
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2);
        lp.gravity = Gravity.TOP | Gravity.LEFT;
        lp.leftMargin = (int) (x * s);
        lp.topMargin = (int) (y * s);
        parent.addView(v, lp);
    }

    private FrameLayout card(float x, float y, float w, float hh, int color) {
        FrameLayout c = new FrameLayout(this);
        c.setBackground(round(color, 20));
        if (look3d && Color.alpha(color) == 255 && android.os.Build.VERSION.SDK_INT >= 21) c.setElevation(10 * s);
        place(board, c, x, y, w, hh);
        return c;
    }

    private ImageView icon(String name, float size) {
        ImageView v = new ImageView(this);
        v.setImageBitmap(asset("ic/" + name + ".png"));
        v.setScaleType(ImageView.ScaleType.FIT_CENTER);
        if (ICON != 0xFFFFFFFF) v.setColorFilter(ICON);
        return v;
    }

    /** Barra «Colores» (Elsadek Car): un color por botón, íconos blancos. */
    static final int[] DOCK_COLORS = {0xFF3FA34D, 0xFF8E44AD, 0xFFE8572A, 0xFF1FA2B8, 0xFF2D7FF9, 0xFF7CB342, 0xFF1E88E5,
        0xFFF2A61D, 0xFFD81B60, 0xFF5C6BC0};

    /** Botón redondo 3D grande (Elsadek Car): brillo arriba, sombra abajo, borde claro y el ícono en un color. */
    private FrameLayout big3dCircle(String icon, float d, int color, int iconColor) {
        FrameLayout f = new FrameLayout(this);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColors(new int[]{shade(color, 0.45f), color, shade(color, -0.35f)});
        g.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        g.setGradientCenter(0.36f, 0.26f);
        g.setGradientRadius(d * s * 0.9f);
        g.setStroke(Math.max(2, (int) (2.5f * s)), 0xE6FFFFFF);
        f.setBackground(g);
        if (android.os.Build.VERSION.SDK_INT >= 21) f.setElevation(12 * s);
        ImageView iv = new ImageView(this);
        iv.setImageBitmap(asset("ic/" + icon + ".png"));
        iv.setColorFilter(iconColor);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams((int) (d * 0.5f * s), (int) (d * 0.5f * s));
        lp.gravity = Gravity.CENTER;
        f.addView(iv, lp);
        return f;
    }

    private void styleTransport(FrameLayout button, int color, int ink) {
        button.setBackground(bar3d(color, 14 * s));
        ((ImageView) button.getChildAt(0)).setColorFilter(ink);
        pressFx(button);
    }

    /** Botón redondo de vidrio: luz arriba, sombra abajo, aro brillante y brillo en forma de media luna. */
    private void glassBtn(FrameLayout f, int color) { glassBtn(f, color, true); }

    private void glassBtn(FrameLayout f, int color, boolean whiteIcon) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColors(new int[]{shade(color, 0.5f), color, shade(color, -0.45f)});
        g.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        g.setGradientCenter(0.5f, 0.2f);
        g.setGradientRadius(Math.max(f.getLayoutParams() != null ? f.getLayoutParams().width : 0, (int) (60 * s)) * 0.95f);
        g.setStroke(Math.max(2, (int) (2 * s)), shade(color, 0.55f));
        GradientDrawable gloss = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x55FFFFFF, 0x00FFFFFF});
        gloss.setShape(GradientDrawable.OVAL);
        android.graphics.drawable.LayerDrawable ld = new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{g, gloss});
        int in = (int) (4 * s);
        ld.setLayerInset(1, in * 2, in, in * 2, in * 6);   // media luna de brillo arriba
        f.setBackground(ld);
        if (android.os.Build.VERSION.SDK_INT >= 21) { f.setElevation(12 * s); f.setTranslationZ(2 * s); }
        if (whiteIcon && f.getChildAt(0) instanceof ImageView) ((ImageView) f.getChildAt(0)).setColorFilter(0xFFFFFFFF);
    }

    /** Al tocarlo se hunde un poco (como un botón de verdad) y vuelve al soltarlo. */
    private void pressFx(final View b) {
        b.setOnTouchListener(new View.OnTouchListener() { public boolean onTouch(View v, MotionEvent e) {
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) v.animate().scaleX(0.93f).scaleY(0.93f).translationY(2 * s).setDuration(70).start();
            else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) v.animate().scaleX(1f).scaleY(1f).translationY(0).setDuration(140).start();
            return false;
        }});
    }

    /** Elsadek Car: fondo 3D de un botón ancho — sombra abajo, cara con degradado, brillo arriba y bisel de luz. */
    private Drawable bar3d(int col, float rad) {
        GradientDrawable shadow = new GradientDrawable();
        shadow.setColor(0x99000000);
        shadow.setCornerRadius(rad);
        GradientDrawable edge = new GradientDrawable();   // canto inferior más oscuro (el grosor del botón)
        edge.setColor(shade(col, -0.45f));
        edge.setCornerRadius(rad);
        GradientDrawable body = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            new int[]{shade(col, 0.42f), col, shade(col, -0.18f)});
        body.setCornerRadius(rad);
        body.setStroke(Math.max(1, (int) (1.2f * s)), shade(col, 0.55f));
        GradientDrawable gloss = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x66FFFFFF, 0x10FFFFFF});
        gloss.setCornerRadius(rad * 0.8f);
        android.graphics.drawable.LayerDrawable ld = new android.graphics.drawable.LayerDrawable(new Drawable[]{shadow, edge, body, gloss});
        int d = (int) (4 * s), e = (int) (2 * s);
        ld.setLayerInset(0, e, d + e, e, 0);          // sombra corrida abajo
        ld.setLayerInset(1, 0, d, 0, e);               // canto
        ld.setLayerInset(2, 0, 0, 0, d + e);           // cara
        ld.setLayerInset(3, d, e, d, 0);               // brillo (se recorta abajo con la cara)
        return ld;
    }

    private FrameLayout circleIcon(String name, float d, float ic, int color) {
        FrameLayout f = new FrameLayout(this);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        if (look3d) {
            // botón 3D: brillo arriba a la izquierda y sombra abajo
            g.setColors(new int[]{shade(color, 0.38f), color, shade(color, -0.32f)});
            g.setGradientType(GradientDrawable.RADIAL_GRADIENT);
            g.setGradientCenter(0.35f, 0.28f);
            g.setGradientRadius(d * s * 0.85f);
            g.setStroke(Math.max(1, (int) s), shade(color, 0.30f));
            if (android.os.Build.VERSION.SDK_INT >= 21) f.setElevation(7 * s);
        } else g.setColor(color);
        f.setBackground(g);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams((int) (ic * s), (int) (ic * s));
        lp.gravity = Gravity.CENTER;
        ImageView iv = icon(name, ic);
        if (color == RED) iv.clearColorFilter();
        else for (int c : DOCK_COLORS) if (c == color) { iv.clearColorFilter(); break; }
        f.addView(iv, lp);
        return f;
    }

    /** ¿Existe el azulejo 3D de este botón del dock? (assets/ic/t_<id>.png) */
    private boolean hasTile(String id) {
        try {
            java.io.InputStream in = getAssets().open("ic/t_" + id + ".png");
            in.close();
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private Bitmap asset(String path) {
        Bitmap b = iconCache.get(path);
        if (b != null) return b;
        try {
            InputStream in = getAssets().open(path);
            b = BitmapFactory.decodeStream(in);
            in.close();
            iconCache.put(path, b);
        } catch (Exception e) {
            b = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888);
        }
        return b;
    }

    private void toast(String m) {
        Toast.makeText(this, I18n.t(m), Toast.LENGTH_LONG).show();
    }

    // ───────────────────────── reloj, GPS, audio ─────────────────────────

    private void updateClock() {
        updateIdleClock();
        if (timeTv == null) return;
        Date now = new Date();
        String fmt = prefs.getString("clock", "auto");
        boolean h24 = "24".equals(fmt) || ("auto".equals(fmt) && android.text.format.DateFormat.is24HourFormat(this));
        timeTv.setText(I18n.sdf(h24 ? "HH:mm" : "h:mm a").format(now));
        String d = I18n.sdf(vertical ? "EEE d MMM" : I18n.datePattern()).format(now);
        String hj = extrasOn() && !vertical ? hijri(now.getTime()) : "";
        String d1 = d.substring(0, 1).toUpperCase(I18n.loc) + d.substring(1);
        if (extrasOn() && !vertical) dateTv.setText(twoLines(d1, hj));
        else dateTv.setText(d1 + (hj.length() > 0 ? " · " + hj : ""));
        int hr = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        String saludo = I18n.t(hr >= 5 && hr < 12 ? "Buenos días" : (hr >= 12 && hr < 19 ? "Buenas tardes" : "Buenas noches"));
        String nombre = prefs.getString("user_name", "").trim();
        greetTv.setText(nombre.length() > 0 ? saludo + ", " + nombre : saludo);
        if (appsClock != null) {
            appsClock.setText(timeTv.getText());
            appsDate.setText(dateTv.getText().toString().replace("\n", " · "));
        }
        updateExtras();
    }

    // ───────────────────────── Elsadek Car: horario de oración y resumen del viaje ─────────────────────────

    private TextView prayerTv, tripTv;

    // ───────────────────────── العداد مكان صورة العربية (Elsadek Car) ─────────────────────────
    private TextView odoBigTv, odoUnitTv, odoSubTv, odoTitleTv, oilTripTv;
    private View odoBar, odoBarBg;
    private final TextView[] odoTabs = new TextView[2];

    /** العداد: الرئيسي / عداد الرحلة (الزيت في شريطه تحت عداد السرعة). ضغطة = اللي بعده، ضغطة طويلة = صورة العربية بدله. */
    private void buildOdoPanel(FrameLayout card, float x, float y, float w, float hh) {
        FrameLayout p = new FrameLayout(this);
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{shade(INNER, -0.25f), shade(INNER, 0.06f)});
        bg.setCornerRadius(16 * s);
        bg.setStroke(Math.max(1, (int) s), shade(INNER, 0.18f));
        p.setBackground(bg);
        place(card, p, x, y, w, hh);
        LinearLayout tabs = new LinearLayout(this);
        tabs.setGravity(Gravity.CENTER);
        String[] tn = {"العداد", "الرحلة"};
        for (int i = 0; i < 2; i++) {
            odoTabs[i] = tv(tn[i], 11, MUTED, true);
            odoTabs[i].setPadding((int) (9 * s), (int) (3 * s), (int) (9 * s), (int) (3 * s));
            final int k = i;
            odoTabs[i].setOnClickListener(new View.OnClickListener() { public void onClick(View v) { prefs.edit().putInt("odo_view", k).apply(); updateOdoPanel(); } });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.leftMargin = (int) (3 * s);
            tabs.addView(odoTabs[i], lp);
        }
        place(p, tabs, 0, 6, w, 22);
        boolean roomy = hh >= 140;                      // في المساحة الصغيرة: من غير عنوان، والرقم أصغر
        odoTitleTv = tv("", 11, MUTED, false);
        odoTitleTv.setGravity(Gravity.CENTER);
        place(p, odoTitleTv, 0, 32, w, 16);
        if (!roomy) odoTitleTv.setVisibility(View.GONE);
        float numTop = roomy ? 50 : 29, numH = hh - numTop - 34;
        LinearLayout big = new LinearLayout(this);
        big.setGravity(Gravity.CENTER);
        big.setBaselineAligned(true);
        odoBigTv = tv("", Math.max(20, Math.min(36, numH * 0.72f)), TEXT, true);
        odoBigTv.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
        odoBigTv.setShadowLayer(10 * s, 0, 0, RED);   // توهج خفيف بلون التمييز
        odoBigTv.setLetterSpacing(0.04f);
        big.addView(odoBigTv);
        odoUnitTv = tv("", 13, MUTED, true);
        odoUnitTv.setPadding((int) (6 * s), 0, 0, 0);
        big.addView(odoUnitTv);
        place(p, big, 0, numTop, w, numH);
        odoBarBg = new View(this);
        odoBarBg.setBackground(round(shade(INNER, -0.3f), 4));
        place(p, odoBarBg, 22, hh - 31, w - 44, 6);
        odoBar = new View(this);
        odoBar.setBackground(round(RED, 4));
        place(p, odoBar, 22, hh - 31, 0, 6);
        odoSubTv = tv("", 11, SOFT, false);
        odoSubTv.setGravity(Gravity.CENTER);
        place(p, odoSubTv, 0, hh - 22, w, 17);
        // Elsadek Car: recordatorio de aceite también en la pestaña del viaje (una pastilla pequeña arriba a la derecha)
        oilTripTv = tv("", 9, 0xFF7BE3A8, true);
        oilTripTv.setGravity(Gravity.CENTER);
        oilTripTv.setBackground(round(0x33FFFFFF, 9 * s));
        oilTripTv.setSingleLine(true);
        place(p, oilTripTv, w - 66, 3, 62, 18);
        oilTripTv.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { oilMenu(); } });
        p.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            prefs.edit().putInt("odo_view", (prefs.getInt("odo_view", 0) + 1) % 2).apply(); updateOdoPanel(); } });
        p.setOnLongClickListener(new View.OnLongClickListener() { public boolean onLongClick(View v) {
            new TB(Main.this, dlg()).setTitle("Este cuadro")
                .setItems(new String[]{I18n.t("Mostrar la foto del vehículo"), I18n.t("Corregir el odómetro")}, new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w2) {
                    if (w2 == 0) { prefs.edit().putString("car_slot", "photo").apply(); rebuild(); } else showSettings(C_MAINT);
                }}).show();
            return true; } });
        updateOdoPanel();
    }

    /** كل ثانية: عداد الرحلة اللحظي وشارة الرحلة فوق. */
    private final Runnable liveTick = new Runnable() { public void run() {
        h.removeCallbacks(this);
        try {
            if (cyberDash != null) updateCyber();
            if (Extras.tripStartMs(prefs) > 0) {
                if (prefs.getInt("odo_view", 0) == 1) updateOdoPanel();
                if (tripTv != null) tripTv.setText(tripText(Extras.tripKm(prefs), Extras.tripMin(prefs)));
            }
        } catch (Throwable ignored) { }
        h.postDelayed(this, 1000);
    }};

    private void updateOdoPanel() {
        if (odoBigTv == null) return;
        int v = prefs.getInt("odo_view", 0) == 1 ? 1 : 0;
        for (int i = 0; i < 2; i++) {
            odoTabs[i].setTextColor(i == v ? Color.WHITE : MUTED);
            odoTabs[i].setBackground(i == v ? round(RED, 10) : null);
        }
        String unit = useMph() ? "ميل" : "كم";
        if (oilTripTv != null) {
            boolean showOil = v == 1 && oilOn() && prefs.contains("odo_base_km");
            oilTripTv.setVisibility(showOil ? View.VISIBLE : View.GONE);
            if (showOil) {
                float every = Math.max(1, prefs.getFloat("oil_interval_km", 5000)), left = oilNextKm() - odoKm();
                boolean due = Math.round(toUnit(left)) <= 0;
                oilTripTv.setText(due ? "الزيت: غيّره" : "الزيت " + I18n.integer(Math.round(toUnit(left))));
                oilTripTv.setTextColor(due ? 0xFFFF6B6B : left <= every - oilWarnKm() ? 0xFFFFC857 : 0xFF7BE3A8);
            }
        }
        java.text.NumberFormat nf = java.text.NumberFormat.getIntegerInstance(java.util.Locale.US);
        odoBar.setVisibility(View.GONE); odoBarBg.setVisibility(View.GONE);
        if (v == 0) {
            odoTitleTv.setText("إجمالي اللي العربية مشيته");
            if (!prefs.contains("odo_base_km")) { odoBigTv.setText("—"); odoUnitTv.setText(""); odoSubTv.setText("اضغط ضغطة طويلة وحط رقم العداد"); return; }
            odoBigTv.setText(nf.format(Math.round(toUnit(odoKm())))); odoUnitTv.setText(unit);
            odoSubTv.setText("تقديري: آخر قراية + المسافة بالـ GPS");
        } else if (v == 1) {
            float km = Extras.tripKm(prefs);            long st0 = Extras.tripStartMs(prefs);
            odoTitleTv.setText(st0 == 0 ? "مفيش رحلة دلوقتي" : "الرحلة الحالية");
            odoBigTv.setText(String.format(java.util.Locale.US, "%.2f", toUnit(km))); odoUnitTv.setText(unit);
            float lk = prefs.getFloat("last_trip_m", 0) / 1000f;
            if (st0 > 0) {   // ساعة الرحلة بالثواني من أول ما بدأت
                long sec = Math.max(0, (System.currentTimeMillis() - st0) / 1000);
                float hrs = Extras.tripMin(prefs) / 60f;
                odoSubTv.setText(String.format(java.util.Locale.US, "⏱ %d:%02d:%02d", sec / 3600, (sec / 60) % 60, sec % 60)
                    + (hrs > 0.05f ? "  ·  متوسط " + Math.round(km / hrs) : "")
                    + "  ·  دلوقتي " + (lastOk ? Math.round(speedFix(useMph() ? lastKmh * 0.621371f : lastKmh)) : "--") + " " + (useMph() ? "ميل/س" : "كم/س"));
            } else odoSubTv.setText(lk > 0 ? "آخر رحلة " + String.format(java.util.Locale.US, "%.1f", toUnit(lk)) + " " + unit : "");
        } else {
            odoTitleTv.setText("عداد الزيت");
            if (!oilOn() || !prefs.contains("odo_base_km")) { odoBigTv.setText("—"); odoUnitTv.setText(""); odoSubTv.setText("فعّل تذكير الزيت من الإعدادات ← الصيانة"); return; }
            float every = prefs.getFloat("oil_interval_km", 5000), since = odoKm() - prefs.getFloat("oil_last_km", 0), left = every - since;
            odoBigTv.setText(nf.format(Math.round(toUnit(Math.max(0, since))))); odoUnitTv.setText(unit);
            odoSubTv.setText(left > 0 ? "فاضل " + nf.format(Math.round(toUnit(left))) + " " + unit + " على التغيير" : "معاد التغيير عدّى!");
            odoBar.setVisibility(View.VISIBLE); odoBarBg.setVisibility(View.VISIBLE);
            float frac = Math.max(0, Math.min(1, since / every));
            int col = frac >= 1 ? 0xFFE3262F : frac >= oilWarnKm() / every ? 0xFFF2A61D : 0xFF2DBE6C;
            odoBar.setBackground(round(col, 4));
            ViewGroup.LayoutParams lp = odoBar.getLayoutParams();
            lp.width = (int) (odoBarBg.getLayoutParams().width * frac);
            odoBar.setLayoutParams(lp);
        }
    }
    // ───────────────────────── Pantalla dividida (Elsadek Car) ─────────────────────────
    // Al abrir Anghami, YouTube… desde el launcher: el navegador se abre del lado del conductor y la app del otro lado.
    // Usa ventanas con tamaño (freeform). Si la pantalla no las permite, abre la app y, si es de audio, el navegador delante.

    static final String[] SPLIT_PKGS = {"com.anghami", "com.google.android.youtube", "com.google.android.apps.youtube.music",
        "com.spotify.music", "deezer.android.app", "com.soundcloud.android", "com.netflix.mediaclient", "net.mbc.shahid",
        "com.watchit.vod", "app.revanced.android.youtube", "com.vanced.android.youtube", "com.zionhuang.music",
        "com.maxrave.simpmusic", "app.vitune.android"};
    static final java.util.List<String> SPLIT_AUDIO = java.util.Arrays.asList("com.anghami", "com.google.android.apps.youtube.music",
        "com.spotify.music", "deezer.android.app", "com.soundcloud.android", "com.zionhuang.music", "com.maxrave.simpmusic", "app.vitune.android");
    private boolean splitBusy;

    @Override
    public void startActivity(Intent i) {
        if (!splitBusy && i != null) {
            try { if (splitLaunch(i, false)) return; } catch (Throwable ignored) { }
        }
        super.startActivity(i);
    }

    private java.util.List<String> splitApps() {
        String s = prefs.getString("split_apps", null);
        if (s == null) return java.util.Arrays.asList(SPLIT_PKGS);
        java.util.List<String> out = new ArrayList<String>();
        for (String k : s.split("\n")) if (k.length() > 0) out.add(k);
        return out;
    }

    static boolean freeformOk(Context c) {
        if (android.os.Build.VERSION.SDK_INT < 24) return false;
        try { if (c.getPackageManager().hasSystemFeature(PackageManager.FEATURE_FREEFORM_WINDOW_MANAGEMENT)) return true; } catch (Throwable ignored) { }
        try { return Settings.Global.getInt(c.getContentResolver(), "enable_freeform_support", 0) != 0; } catch (Throwable e) { return false; }
    }

    /** El navegador elegido (o el primero instalado). null si es el de StradaOS (el mapa de la pantalla de inicio) o no hay. */
    private Intent splitNavIntent() {
        String c = prefs.getString("nav_app", null);
        if ("internal".equals(c)) return null;
        Intent n = null;
        ComponentName cn = c == null ? null : ComponentName.unflattenFromString(c);
        if (cn != null) {
            n = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(cn);
        } else {
            String p = firstInstalled(NAV_PKGS);
            if (p != null) n = getPackageManager().getLaunchIntentForPackage(p);
        }
        if (n != null) n.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        return n;
    }

    private Bundle splitOpts(android.graphics.Rect r) {
        android.app.ActivityOptions o = android.app.ActivityOptions.makeBasic();
        // Android 10+ ignora el tamaño si no se pide «ventana libre», y ese método es interno: HiddenApiBypass lo habilita
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            try { org.lsposed.hiddenapibypass.HiddenApiBypass.addHiddenApiExemptions("Landroid/app/ActivityOptions;"); } catch (Throwable ignored) { }
        }
        try {
            android.app.ActivityOptions.class.getMethod("setLaunchWindowingMode", int.class).invoke(o, 5);   // 5 = ventana libre
        } catch (Throwable e) { android.util.Log.w("ElsadekSplit", "setLaunchWindowingMode: " + e); }
        o.setLaunchBounds(r);
        return o.toBundle();
    }

    /** true si se encargó de abrir la app (dividida o con su alternativa). force: «Probar ahora». */
    private boolean splitLaunch(final Intent i, boolean force) {
        if (!extrasOn() || android.os.Build.VERSION.SDK_INT < 24) return false;
        String pkg = i.getComponent() != null ? i.getComponent().getPackageName() : i.getPackage();
        if (pkg == null || !splitApps().contains(pkg)) return false;
        prefs.edit().putString("split_last", pkg).apply();
        if (!force && !prefs.getBoolean("split_on", false)) { splitHint(pkg); return false; }
        final Intent nav = splitNavIntent();
        boolean internal = "internal".equals(prefs.getString("nav_app", null));
        if (nav == null && !internal) return false;
        if (nav != null && nav.getComponent() != null && pkg.equals(nav.getComponent().getPackageName())) return false;
        // el área útil: toda la pantalla menos las barras del sistema (estables: cuentan aunque estén escondidas)
        android.graphics.Point real = new android.graphics.Point(), sz = new android.graphics.Point();
        getWindowManager().getDefaultDisplay().getRealSize(real);
        getWindowManager().getDefaultDisplay().getSize(sz);
        int L = 0, T = 0, R = real.x, B = real.y;
        android.view.WindowInsets wi = android.os.Build.VERSION.SDK_INT >= 23 ? getWindow().getDecorView().getRootWindowInsets() : null;
        if (wi != null) {
            L = wi.getStableInsetLeft(); T = wi.getStableInsetTop(); R = real.x - wi.getStableInsetRight(); B = real.y - wi.getStableInsetBottom();
        } else {
            int sb = getResources().getIdentifier("status_bar_height", "dimen", "android");
            if (sb > 0) T = getResources().getDimensionPixelSize(sb);
            R = sz.x; B = sz.y;
        }
        if (R - L <= B - T) return false;   // pantalla vertical: no se divide
        String dg = "مقاس الشاشة " + real.x + "x" + real.y + " · المفيد " + sz.x + "x" + sz.y + " · المساحة " + L + "," + T + "-" + R + "," + B;
        if (!dg.equals(prefs.getString("split_dg", ""))) { prefs.edit().putString("split_dg", dg).apply(); Extras.diag(prefs, dg); }
        int media = (R - L) * prefs.getInt("split_ratio", 50) / 100;
        boolean navLeft = !"right".equals(prefs.getString("split_side", "left"));
        android.graphics.Rect navR = navLeft ? new android.graphics.Rect(L, T, R - media, B) : new android.graphics.Rect(L + media, T, R, B);
        android.graphics.Rect medR = navLeft ? new android.graphics.Rect(R - media, T, R, B) : new android.graphics.Rect(L, T, L + media, B);
        final boolean audio = SPLIT_AUDIO.contains(pkg);
        if (!freeformOk(this)) {
            if (!prefs.getBoolean("split_help", false)) {
                prefs.edit().putBoolean("split_help", true).apply();
                Extras.diag(prefs, "قسمة الشاشة: الشاشة مش بتدعمها");
                new TB(this, dlg()).setTitle("Pantalla dividida")
                    .setMessage(I18n.t("Esta pantalla no tiene activadas las ventanas libres. Para dividirla: Ajustes de Android → Opciones de desarrollador → «Habilitar ventanas de forma libre» y «Forzar actividades redimensionables», y reinicia. Mientras tanto, la música sigue sonando y el navegador queda delante."))
                    .setPositiveButton("OK", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) { splitFallback(i, nav, audio); } })
                    .setOnCancelListener(new DialogInterface.OnCancelListener() { public void onCancel(DialogInterface d) { splitFallback(i, nav, audio); } })
                    .show();
            } else splitFallback(i, nav, audio);
            return true;
        }
        splitBusy = true;
        try {
            if (nav != null) super.startActivity(nav, splitOpts(navR));
            super.startActivity(i, splitOpts(medR));
            if (!prefs.getBoolean("split_logged", false)) { prefs.edit().putBoolean("split_logged", true).apply(); Extras.diag(prefs, "قسمة الشاشة اشتغلت"); }
        } catch (Throwable e) {
            splitBusy = false;
            return false;
        } finally { splitBusy = false; }
        markUsed(pkg);
        return true;
    }

    /** Sin ventanas libres: abre la app; si es de audio, 2,5 s después el navegador (o el mapa de inicio) queda delante. */
    private void splitFallback(Intent i, final Intent nav, boolean audio) {
        splitBusy = true;
        try { super.startActivity(i); } catch (Throwable ignored) { } finally { splitBusy = false; }
        if (!audio) return;
        h.postDelayed(new Runnable() { public void run() {
            splitBusy = true;
            try {
                if (nav != null) Main.super.startActivity(nav);
                else Main.super.startActivity(new Intent(Main.this, Main.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT));
            } catch (Throwable ignored) { } finally { splitBusy = false; }
        }}, 2500);
    }

    private void pickSplitApps() {
        final java.util.List<String> pk = new ArrayList<String>();
        final java.util.List<String> nm = new ArrayList<String>();
        java.util.LinkedHashSet<String> cand = new java.util.LinkedHashSet<String>(java.util.Arrays.asList(SPLIT_PKGS));
        cand.addAll(java.util.Arrays.asList(MUSIC_PKGS));
        cand.addAll(splitApps());
        PackageManager pm = getPackageManager();
        for (String p : cand) {
            if (pm.getLaunchIntentForPackage(p) == null) continue;
            String l = p;
            try { l = pm.getApplicationLabel(pm.getApplicationInfo(p, 0)).toString(); } catch (Throwable ignored) { }
            pk.add(p); nm.add(l);
        }
        if (pk.isEmpty()) { toast("No hay apps de música o video instaladas"); return; }
        final java.util.List<String> cur = new ArrayList<String>(splitApps());
        final boolean[] on = new boolean[pk.size()];
        for (int k = 0; k < on.length; k++) on[k] = cur.contains(pk.get(k));
        new TB(this, dlg()).setTitle("Apps que dividen la pantalla")
            .setMultiChoiceItems(nm.toArray(new String[0]), on, new DialogInterface.OnMultiChoiceClickListener() {
                public void onClick(DialogInterface d, int w, boolean c) { on[w] = c; } })
            .setPositiveButton("OK", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
                StringBuilder b = new StringBuilder();
                for (String p : cur) if (!pk.contains(p)) b.append(p).append('\n');   // las no instaladas se quedan
                for (int k = 0; k < on.length; k++) if (on[k]) b.append(pk.get(k)).append('\n');
                prefs.edit().putString("split_apps", b.toString()).apply();
                showSettings(settingsCat);
            }}).show();
    }

    /** «Probar ahora»: la primera app de la lista que esté instalada. */
    /** زرار «قسّم الشاشة»: آخر برنامج أغاني/فيديو اتفتح (أنغامي، يوتيوب…) جنب الخريطة. */
    private void splitNow() {
        String last = prefs.getString("split_last", null);
        Intent i = last == null || !installed(last) ? null : getPackageManager().getLaunchIntentForPackage(last);
        if (i == null) { splitTest(); return; }
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        if (!splitLaunch(i, true)) toast("اختار برنامج الخريطة الأول من الإعدادات");
    }

    /** أنغامي اتفتح عادي (التقسيم مش أوتوماتيك): إشعار صغير من غير صوت، تدوس عليه يقسم الشاشة. */
    @SuppressWarnings("deprecation")
    private void splitHint(String pkg) {
        try {
            android.app.NotificationManager nm = (android.app.NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (android.os.Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel("elsadek_split") == null)
                nm.createNotificationChannel(new android.app.NotificationChannel("elsadek_split", "تقسيم الشاشة", android.app.NotificationManager.IMPORTANCE_LOW));
            Intent it = new Intent(this, Main.class).putExtra("key_action", "split")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            android.app.PendingIntent pi = android.app.PendingIntent.getActivity(this, 79, it,
                android.app.PendingIntent.FLAG_UPDATE_CURRENT | (android.os.Build.VERSION.SDK_INT >= 23 ? android.app.PendingIntent.FLAG_IMMUTABLE : 0));
            android.app.Notification.Builder b = android.os.Build.VERSION.SDK_INT >= 26
                ? new android.app.Notification.Builder(this, "elsadek_split") : new android.app.Notification.Builder(this);
            b.setSmallIcon(android.R.drawable.ic_menu_mapmode)
                .setContentTitle("قسّم الشاشة")
                .setContentText("دوس هنا: الخريطة على ناحيتك و" + labelOf(pkg) + " جنبها")
                .setContentIntent(pi).setAutoCancel(true);
            if (android.os.Build.VERSION.SDK_INT >= 26) b.setTimeoutAfter(15 * 60000L);
            nm.notify(79, b.build());
        } catch (Throwable e) { Guard.log("split hint: " + e); }
    }

    private void splitTest() {
        for (String p : splitApps()) {
            Intent i = getPackageManager().getLaunchIntentForPackage(p);
            if (i == null) continue;
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
            if (!splitLaunch(i, true)) toast("Elige primero la app de navegación");
            return;
        }
        toast("No hay apps de música o video instaladas");
    }

    // ───────────────────────── قطعة الكشف OBD (Elsadek Car) ─────────────────────────

    private TextView obdTv;
    private long obdEngAt, obdLowAt, obdChargeWarn = -3600000L, obdOverWarn = -3600000L, obdHotWarn = -3600000L;
    private long obdDownSince;   // desde cuándo la pieza no está conectada (para no decir «بيتصل…» para siempre)
    private boolean obdBattWarned;

    private void obdSync() {
        obdAutoPick();
        boolean want = extrasOn() && prefs.getBoolean("obd_on", true) && prefs.getString("obd_mac", "").length() > 0;
        Obd.onUpdate = new Runnable() { public void run() { obdShow(); obdAlerts(); } };
        if (want) Obd.start(prefs); else Obd.stop();
    }

    /**
     * Si no hay pieza elegida, se elige sola la que ya está emparejada en Bluetooth y cuyo nombre lo dice
     * (OBD, ELM, Vgate…). Antes, sin elegirla a mano, el tablero decía «غير متصلة» y la app no hablaba con la pieza.
     */
    @SuppressWarnings("MissingPermission")
    private boolean obdAutoPick() {
        if (!extrasOn()) return false;
        if (prefs.getString("obd_mac", "").length() > 0) return true;
        try {
            android.bluetooth.BluetoothAdapter ba = android.bluetooth.BluetoothAdapter.getDefaultAdapter();
            if (ba == null || !ba.isEnabled()) return false;
            for (android.bluetooth.BluetoothDevice d : ba.getBondedDevices()) {
                String n = String.valueOf(d.getName());
                if (!n.toUpperCase(java.util.Locale.US).matches(".*(OBD|ELM|VGATE|V-LINK|VLINK|KONNWEI|VEEPEAK|SCAN|ICAR).*")) continue;
                prefs.edit().putString("obd_mac", d.getAddress()).putString("obd_name", n).putBoolean("obd_on", true).apply();
                Extras.diag(prefs, "قطعة الكشف اتختارت لوحدها: " + n);
                return true;
            }
        } catch (Throwable e) { Guard.log("obd auto: " + e); }
        return false;
    }

    private void obdShow() {
        obdDownSince = Obd.connected ? 0 : (obdDownSince == 0 ? SystemClock.elapsedRealtime() : obdDownSince);
        if (cyberDash != null) {
            // con la pieza conectada, la velocidad del tablero cyber es la de la computadora del carro
            if (Obd.connected && Obd.speed >= 0) {
                cyberDash.setSpeed(useMph() ? Obd.speed * 0.621371f : Obd.speed, true);
                cyberDash.setSpeedFromObd(true);
            }
            cyberDash.setObd(Obd.connected, Obd.rpm, Obd.coolant, Obd.volt, Obd.load);
            obdTileMsgs();
            updatePanelObd();
            // تنبيهات حد السرعة بتشتغل على سرعة العربية كمان، مش بس لما الـGPS يبعت
            if (Obd.connected && Obd.speed >= 0 && lastFixLoc != null) safetyStep(lastFixLoc);
        }
        if (obdTv == null) return;
        String t;
        if (!Obd.connected) t = "OBD ✗";
        else {
            t = Float.isNaN(Obd.volt) ? "— V" : String.format(java.util.Locale.US, "%.1fV", Obd.volt);
            if (Obd.coolant != Integer.MIN_VALUE) t += " · " + Obd.coolant + "°";
        }
        obdTv.setText(t);
        boolean bad = Obd.connected && ((!Float.isNaN(Obd.volt) && Obd.rpm > 400 && (Obd.volt < 13.0f || Obd.volt > 15.0f)) || Obd.coolant >= 100);
        obdTv.setTextColor(bad ? 0xFFFF5A5A : TEXT);
    }

    private int obdLowN, obdOverN;   // قرايات ورا بعض بره المدى

    private void obdAlerts() {
        if (!Obd.connected) return;
        long now = SystemClock.elapsedRealtime();
        float v = Obd.volt; int c = Obd.coolant, r = Obd.rpm;
        if (r > 400) { if (obdEngAt == 0) obdEngAt = now; } else obdEngAt = 0;
        boolean eng = obdEngAt > 0 && now - obdEngAt > 60000;
        // التنبيه مايشتغلش على قراية واحدة غلط: لازم الشرط يفضل ٨ قرايات ورا بعض
        if (eng && !Float.isNaN(v) && v < 13.0f) obdLowN++; else obdLowN = 0;
        if (eng && !Float.isNaN(v) && v > 15.0f) obdOverN++; else obdOverN = 0;
        if (eng && !Float.isNaN(v) && v < 13.0f && obdLowN >= 8) {
            if (obdLowAt == 0) obdLowAt = now;
            if (now - obdLowAt > 30000 && now - obdChargeWarn > 30 * 60000L) {
                obdChargeWarn = now;
                obdSay("الدينامو مش بيشحن كويس، فولت البطارية " + String.format(java.util.Locale.US, "%.1f", v) + ". اكشف عليه في أقرب فرصة.", "تنبيه: الدينامو مش بيشحن (" + v + " فولت)");
            }
        } else obdLowAt = 0;
        if (eng && !Float.isNaN(v) && v > 15.0f && obdOverN >= 8 && now - obdOverWarn > 30 * 60000L) {
            obdOverWarn = now;
            obdSay("فيه شحن زيادة من الدينامو، الفولت " + String.format(java.util.Locale.US, "%.1f", v) + ". ده بيبوّظ البطارية، اكشف عليه.", "تنبيه: شحن زيادة (" + v + " فولت)");
        }
        if (c >= 105 && now - obdHotWarn > 10 * 60000L) {
            obdHotWarn = now;
            obdSay("حرارة الموتور عالية، " + c + " درجة. اقف على جنب وطفي التكييف.", "تنبيه: حرارة الموتور " + c + "°");
        } else if (c >= 100 && now - obdHotWarn > 20 * 60000L) {
            obdHotWarn = now;
            obdSay("حرارة الموتور بتعلى، " + c + " درجة. خلي بالك.", "حرارة الموتور " + c + "°");
        }
        if (r == 0 && !Float.isNaN(v) && v > 8 && v < 12.2f && !obdBattWarned) {
            obdBattWarned = true;
            obdSay("البطارية ضعيفة، الفولت " + String.format(java.util.Locale.US, "%.1f", v) + " قبل ما تدوّر.", "البطارية ضعيفة قبل التشغيل (" + v + " فولت)");
        }
    }

    // ───────────────────────── فحص الكاميرا الخلفية ─────────────────────────

    private final java.util.List<String> camRxLog = new java.util.ArrayList<String>();
    private final java.util.Map<String, String> camOpenRes = new java.util.concurrent.ConcurrentHashMap<String, String>();
    private BroadcastReceiver camRx;

    private static String hora(long ms) {
        return new java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(new java.util.Date(ms));
    }

    /**
     * فحص الكاميرا الخلفية: حقائق من العربية نفسها بدل التخمين — هل أندرويد شايف كاميرا وبأي ID،
     * إيه تطبيقات الكاميرا/الرجوع اللي في الشاشة، وإيه اللي بيطلع قدام وقت الرجوع.
     */
    private void camDiag() {
        if (camRx == null) {
            camRx = new BroadcastReceiver() {
                public void onReceive(Context c, Intent i) {
                    camRxLog.add(hora(System.currentTimeMillis()) + "  " + i.getAction());
                    while (camRxLog.size() > 20) camRxLog.remove(0);
                }
            };
            String[] acts = {"android.intent.action.REVERSE", "com.android.action.REVERSE", "com.microntek.reverse",
                    "android.intent.action.BACKCAR", "com.mcu.reverse", "com.stradaos.REVERSE",
                    "android.intent.action.REVERSING", "com.av.in.reverse", "android.intent.action.CAMERA_BUTTON"};
            for (String a : acts) { try { registerReceiver(camRx, new IntentFilter(a)); } catch (Throwable ignored) { } }
        }
        final TextView t = tv("", 12, TEXT, false);
        t.setSingleLine(false);
        t.setEllipsize(null);
        t.setTypeface(Typeface.MONOSPACE);
        t.setPadding((int) (14 * s), (int) (10 * s), (int) (14 * s), (int) (10 * s));
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.addView(t);
        final String[] last = {""};
        final AlertDialog d = new TB(this, dlg()).setTitle("فحص الكاميرا").setView(sv)
                .setPositiveButton("حفظ في ملف", new DialogInterface.OnClickListener() { public void onClick(DialogInterface dd, int w) {
                    String path = saveCamReport(last[0]);
                    toast(path == null ? "مش عارف أحفظ الملف" : "اتحفظ: " + path);
                    if (path != null) { last[0] = last[0] + "\nالملف: " + path; t.setText(last[0]); }
                }})
                .setNeutralButton("إذن الكاميرا", new DialogInterface.OnClickListener() { public void onClick(DialogInterface dd, int w) {
                    try {
                        if (android.os.Build.VERSION.SDK_INT < 23) { toast("الشاشة دي مش محتاجة إذن"); return; }
                        if (checkSelfPermission("android.permission.CAMERA") != PackageManager.PERMISSION_GRANTED)
                            requestPermissions(new String[]{"android.permission.CAMERA"}, 77);
                        else toast("الإذن ممنوح أصلاً");
                    } catch (Throwable e) { toast("مش عارف يطلب الإذن"); }
                }})
                .setNegativeButton("Cerrar", null).create();
        final Runnable tick = new Runnable() { public void run() {
            if (!d.isShowing()) return;
            last[0] = camReport();
            t.setText(last[0]);
            h.postDelayed(this, 1500);
        }};
        d.setOnDismissListener(new DialogInterface.OnDismissListener() { public void onDismiss(DialogInterface dd) {
            try { if (camRx != null) unregisterReceiver(camRx); } catch (Throwable ignored) { }
            camRx = null;
        }});
        d.show();
        h.post(tick);
    }

    private String camReport() {
        StringBuilder b = new StringBuilder();
        b.append("الشاشة: ").append(android.os.Build.MANUFACTURER).append(" / ").append(android.os.Build.MODEL)
                .append(" / ").append(android.os.Build.DEVICE).append('\n');
        b.append("أندرويد: ").append(android.os.Build.VERSION.RELEASE).append(" (API ").append(android.os.Build.VERSION.SDK_INT).append(")\n\n");

        b.append("١) كاميرات أندرويد:\n");
        boolean camOk = android.os.Build.VERSION.SDK_INT < 23;   // قبل أندرويد 6 الإذن بيبقى وقت التثبيت
        try { if (android.os.Build.VERSION.SDK_INT >= 23) camOk = checkSelfPermission("android.permission.CAMERA") == PackageManager.PERMISSION_GRANTED; } catch (Throwable ignored) { }
        b.append("   إذن الكاميرا: ").append(camOk ? "ممنوح" : "مرفوض (اضغط «إذن الكاميرا» تحت)").append('\n');
        try {
            if (android.os.Build.VERSION.SDK_INT < 21) throw new Exception("أندرويد أقدم من 5: مفيش Camera2، بنشوف التطبيقات بس");
            android.hardware.camera2.CameraManager cm = (android.hardware.camera2.CameraManager) getSystemService(Context.CAMERA_SERVICE);
            String[] ids = cm == null ? null : cm.getCameraIdList();
            if (ids == null || ids.length == 0) b.append("   ما فيش ولا كاميرا شايفها أندرويد\n");
            else for (String id : ids) {
                StringBuilder s2 = new StringBuilder("   id=").append(id);
                try {
                    android.hardware.camera2.CameraCharacteristics ch = cm.getCameraCharacteristics(id);
                    Integer f = ch.get(android.hardware.camera2.CameraCharacteristics.LENS_FACING);
                    Integer lv = ch.get(android.hardware.camera2.CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL);
                    s2.append("  اتجاه=").append(f == null ? "?" : f == 0 ? "خلفية" : f == 1 ? "أمامية" : f == 2 ? "خارجية (USB)" : String.valueOf(f));
                    s2.append("  مستوى=").append(lv == null ? "?" : String.valueOf(lv));
                    if (camOk) {
                        final String cid = id;
                        String prev = camOpenRes.get(cid);
                        if (prev == null) {
                            try {
                                camOpenRes.put(cid, "بتجرّب…");
                                cm.openCamera(cid, new android.hardware.camera2.CameraDevice.StateCallback() {
                                    public void onOpened(android.hardware.camera2.CameraDevice cd) {
                                        camOpenRes.put(cid, "أيوه بتفتح ✓");
                                        try { cd.close(); } catch (Throwable ignored) { }
                                    }
                                    public void onDisconnected(android.hardware.camera2.CameraDevice cd) {
                                        camOpenRes.put(cid, "اتفصلت بعد ما فتحت");
                                        try { cd.close(); } catch (Throwable ignored) { }
                                    }
                                    public void onError(android.hardware.camera2.CameraDevice cd, int err) {
                                        camOpenRes.put(cid, "لأ، خطأ " + err);
                                        try { cd.close(); } catch (Throwable ignored) { }
                                    }
                                }, h);
                            } catch (Throwable e) { camOpenRes.put(cid, "لأ (" + e.getClass().getSimpleName() + ")"); }
                        }
                        s2.append("  بتفتح=").append(camOpenRes.get(cid));
                    }
                } catch (Throwable e) { s2.append("  (خصائصها مش مقروءة: ").append(e.getClass().getSimpleName()).append(")"); }
                b.append(s2).append('\n');
            }
        } catch (Throwable e) { b.append("   الخطأ: ").append(e).append('\n'); }
        b.append('\n');

        b.append("٢) تطبيقات الكاميرا/الرجوع في الشاشة:\n");
        try {
            PackageManager pm = getPackageManager();
            int n = 0;
            for (android.content.pm.ApplicationInfo ai : pm.getInstalledApplications(0)) {
                String lab = String.valueOf(pm.getApplicationLabel(ai));
                String key = (ai.packageName + " " + lab).toLowerCase(java.util.Locale.US);
                if (!key.matches(".*(avin|camera|camara|dvr|backcar|reverse|reversa|recorder|dashcam|كاميرا|رجوع).*")) continue;
                if (ai.packageName.equals(getPackageName())) continue;
                n++;
                b.append("   ").append(ai.packageName).append(" | ").append(lab)
                        .append((ai.flags & android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0 ? " [نظام]" : " [مثبّت]");
                Intent li = pm.getLaunchIntentForPackage(ai.packageName);
                b.append(li == null || li.getComponent() == null ? " | مفيش واجهة" : " | " + li.getComponent().flattenToShortString()).append('\n');
            }
            if (n == 0) b.append("   ما فيش ولا واحد\n");
        } catch (Throwable e) { b.append("   الخطأ: ").append(e).append('\n'); }
        b.append('\n');

        b.append("٣) آخر التطبيقات اللي طلعت قدام (5 دقايق):\n");
        b.append(usageTail(5 * 60000L));
        b.append("   اللي قدام دلوقتي: ").append(String.valueOf(topPackage())).append("\n\n");

        b.append("٤) بثّات الرجوع اللي وصلت:\n");
        if (camRxLog.isEmpty()) b.append("   مفيش — يعني الشاشة بتحوّل على الكاميرا من غير ما تقول لأندرويد\n");
        else for (String x : camRxLog) b.append("   ").append(x).append('\n');
        return b.toString();
    }

    /** آخر التطبيقات اللي طلعت قدام من سجل الاستخدام (محتاج إذن «الوصول للاستخدام»). */
    private String usageTail(long ms) {
        StringBuilder b = new StringBuilder();
        try {
            if (android.os.Build.VERSION.SDK_INT < 21) return "   الشاشة أقدم من أندرويد 5: مفيش سجل استخدام\n";
            android.app.usage.UsageStatsManager us = (android.app.usage.UsageStatsManager) getSystemService("usagestats");
            if (us == null) return "   مفيش خدمة استخدام في الشاشة دي\n";
            long now = System.currentTimeMillis();
            android.app.usage.UsageEvents ev = us.queryEvents(now - ms, now);
            android.app.usage.UsageEvents.Event e = new android.app.usage.UsageEvents.Event();
            java.util.List<String> lines = new java.util.ArrayList<String>();
            String lastP = "";
            while (ev != null && ev.hasNextEvent()) {
                ev.getNextEvent(e);
                int ty = e.getEventType();
                boolean fg = ty == android.app.usage.UsageEvents.Event.MOVE_TO_FOREGROUND
                        || (android.os.Build.VERSION.SDK_INT >= 29 && ty == android.app.usage.UsageEvents.Event.ACTIVITY_RESUMED);
                if (!fg) continue;
                String pn = e.getPackageName();
                if (pn == null || pn.equals(lastP)) continue;
                lastP = pn;
                lines.add("   " + hora(e.getTimeStamp()) + "  " + pn);
                if (lines.size() > 25) lines.remove(0);
            }
            if (lines.isEmpty()) b.append("   مفيش — غالبًا محتاج إذن «الوصول للاستخدام» (إعدادات أندرويد ← التطبيقات ← وصول خاص ← الوصول للاستخدام)\n");
            for (String l : lines) b.append(l).append('\n');
        } catch (Throwable e) { b.append("   الخطأ: ").append(e).append('\n'); }
        return b.toString();
    }

    private String saveCamReport(String txt) {
        try {
            java.io.File dir = getExternalFilesDir(null);
            if (dir == null) dir = getFilesDir();
            java.io.File f = new java.io.File(dir, "camara.txt");
            java.io.FileOutputStream o = new java.io.FileOutputStream(f);
            o.write(txt.getBytes("UTF-8"));
            o.close();
            Extras.diag(prefs, "فحص الكاميرا اتحفظ: " + f.getAbsolutePath());
            return f.getAbsolutePath();
        } catch (Throwable e) { return null; }
    }

    private void obdSay(String voice, String diag) {
        Voice.init(this);
        Voice.say(voice);
        Extras.diag(prefs, diag);
    }

    @SuppressWarnings("MissingPermission")
    private void pickObd() {
        final List<String> macs = new ArrayList<String>(), names = new ArrayList<String>();
        try {
            android.bluetooth.BluetoothAdapter ba = android.bluetooth.BluetoothAdapter.getDefaultAdapter();
            if (ba != null) for (android.bluetooth.BluetoothDevice d : ba.getBondedDevices()) {
                String n = String.valueOf(d.getName());
                boolean likely = n.toUpperCase(java.util.Locale.US).matches(".*(OBD|ELM|VGATE|ICAR|V-LINK|VLINK|KONNWEI|VEEPEAK|SCAN).*");
                if (likely) { macs.add(0, d.getAddress()); names.add(0, "⭐ " + n); } else { macs.add(d.getAddress()); names.add(n); }
            }
        } catch (Throwable e) { Guard.log("obd: " + e); }
        TB b = new TB(this, dlg()).setTitle("اختار قطعة الكشف");
        if (macs.isEmpty()) b.setMessage("مفيش أجهزة متعمل لها «إقران». ركّب القطعة في العربية والكونتاكت مفتوح، وبعدين من بلوتوث أندرويد اعمل بحث واضغط عليها (الباسورد غالبًا 1234 أو 0000).");
        else b.setItems(names.toArray(new String[0]), new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
            prefs.edit().putString("obd_mac", macs.get(w)).putString("obd_name", names.get(w).replace("⭐ ", "")).putBoolean("obd_on", true).apply();
            Obd.stop();
            Extras.diag(prefs, "قطعة الكشف اتختارت: " + names.get(w).replace("⭐ ", ""));
            h.postDelayed(new Runnable() { public void run() { obdSync(); rebuild(); obdTest(); } }, 800);
        }});
        b.setNeutralButton("بلوتوث أندرويد", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
            try { startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Throwable ignored) { }
        }});
        b.setNegativeButton("Cerrar", null).show();
    }

    // ───────────────── تصحيح الفولت ─────────────────
    /** القطعة بتقيس كهربا مدخلها، فبتطلع فولت غلط. المستخدم بيدخل الحقيقي مرة واحدة وبنحسب الفرق. */
    private void voltCal() {
        final float raw = Obd.voltRaw;
        if (Float.isNaN(raw)) { toast("وصّل القطعة والعربية دايرة الأول، وبعدين عاير"); return; }
        final android.widget.EditText in = new android.widget.EditText(this);
        in.setInputType(android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
        in.setSingleLine(true);
        in.setHint(String.format(java.util.Locale.US, "%.1f", raw));
        new TB(this, dlg()).setTitle("تصحيح الفولت")
            .setMessage("القطعة بتقول دلوقتي " + String.format(java.util.Locale.US, "%.1f V", raw)
                + "\nاقرا الفولت الحقيقي من فولتميتر على البطارية واكتبه هنا (مثال: 14.5).")
            .setView(in).setNegativeButton("Cerrar", null)
            .setNeutralButton("امسح التصحيح", new DialogInterface.OnClickListener() { public void onClick(DialogInterface x, int w) {
                prefs.edit().remove("obd_volt_off").remove("obd_volt_cal").apply();
                toast("التصحيح اتمسح: الفولت بيتعرض زي ما القطعة بتقوله");
                rebuild();
            }})
            .setPositiveButton("ظبط", new DialogInterface.OnClickListener() { public void onClick(DialogInterface x, int w) {
                float real;
                try { real = Float.parseFloat(in.getText().toString().trim().replace(',', '.')); } catch (Exception e) { toast("اكتب رقم زي 14.5"); return; }
                if (real < 6 || real > 20) { toast("الرقم ده مش فولت بطارية"); return; }
                float off = real - raw;
                prefs.edit().putFloat("obd_volt_off", off).putBoolean("obd_volt_cal", true).apply();
                Extras.diag(prefs, "تصحيح الفولت: خام " + raw + " → حقيقي " + real + " (تصحيح " + off + ")");
                toast("اتظبط: تصحيح " + String.format(java.util.Locale.US, "%+.1f V", off));
                rebuild();
            }}).show();
    }

    // ───────────────── حاسبة التفويلة ─────────────────
    private static float num(String v) {
        try { return Float.parseFloat(v.trim()); } catch (Exception e) { return 0f; }
    }

    /** تفويلات محفوظة: «عداد,لترات,سعر اللتر,وقت» مفصولة بـ ; (أقدم الأول). */
    private java.util.List<String[]> fuelLog() {
        java.util.List<String[]> out = new java.util.ArrayList<String[]>();
        String raw = prefs.getString("fuel_log", "");
        if (raw.length() == 0) return out;
        for (String line : raw.split(";")) {
            String[] f = line.split(",");
            if (f.length == 4) out.add(f);
        }
        return out;
    }

    /** آخر كيلو/لتر محسوب، للعرض في صف الإعدادات. */
    private String fuelLastKml() {
        java.util.List<String[]> rows = fuelLog();
        if (rows.size() < 2) return "لسه مفيش";
        String[] a = rows.get(rows.size() - 2), b = rows.get(rows.size() - 1);
        float km = num(b[0]) - num(a[0]), lit = num(b[1]);
        return km > 0 && lit > 0 ? String.format(java.util.Locale.US, "%.1f كم/لتر", km / lit) : "لسه مفيش";
    }

    private void fuelCalc() {
        final TextView t = tv("", 13, TEXT, false);
        t.setSingleLine(false); t.setEllipsize(null);
        t.setPadding((int) (18 * s), (int) (10 * s), (int) (18 * s), (int) (10 * s));
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.addView(t);
        t.setText(fuelReport());
        new TB(this, dlg()).setTitle("حاسبة التفويلة").setView(sv).setNegativeButton("Cerrar", null)
            .setNeutralButton("امسح الكل", new DialogInterface.OnClickListener() { public void onClick(DialogInterface x, int w) {
                new TB(Main.this, dlg()).setTitle("امسح كل التفويلات؟").setMessage("ده بيمسح التاريخ كله، مفيش رجوع.")
                    .setNegativeButton("Cerrar", null)
                    .setPositiveButton("امسح", new DialogInterface.OnClickListener() { public void onClick(DialogInterface y, int z) {
                        prefs.edit().remove("fuel_log").apply(); toast("اتمسح"); rebuild();
                    }}).show();
            }})
            .setPositiveButton("تفويلة جديدة", new DialogInterface.OnClickListener() { public void onClick(DialogInterface x, int w) {
                fuelNew();
            }}).show();
    }

    private String fuelReport() {
        java.util.List<String[]> rows = fuelLog();
        if (rows.isEmpty())
            return "لسه مفيش تفويلات مسجلة.\n\nاضغط «تفويلة جديدة» واكتب: قراية العداد (كم)، اللترات اللي حطيتها، وسعر اللتر.\nالتطبيق يحسب كيلو/لتر، لتر لكل ١٠٠ كم، تكلفة الكيلو، والمتوسط الشهري.\n\nدي بديل مستوى الوقود: العربية مش بتدي مستوى الوقود على الـOBD، بس التفويلات بتقولك استهلاكك الحقيقي.";
        StringBuilder b = new StringBuilder();
        float tKm = 0, tL = 0, tCost = 0, mKm = 0, mL = 0, mCost = 0;
        java.util.Calendar now = java.util.Calendar.getInstance();
        int thisMonth = now.get(java.util.Calendar.MONTH), thisYear = now.get(java.util.Calendar.YEAR);
        java.text.SimpleDateFormat df = new java.text.SimpleDateFormat("dd/MM/yyyy", java.util.Locale.US);
        for (int i = rows.size() - 1; i >= 0; i--) {
            String[] f = rows.get(i);
            float odo = num(f[0]), lit = num(f[1]), pr = num(f[2]);
            long ts = (long) num(f[3]);
            b.append("• ").append(df.format(new java.util.Date(ts))).append(" — ").append(I18n.integer(Math.round(odo))).append(" كم · ")
                .append(String.format(java.util.Locale.US, "%.1f", lit)).append(" لتر");
            if (pr > 0) b.append(" · ").append(String.format(java.util.Locale.US, "%.2f", pr)).append(" ج/لتر");
            b.append('\n');
            if (i > 0) {
                float km = odo - num(rows.get(i - 1)[0]);
                if (km > 0 && lit > 0) {
                    float cost = pr > 0 ? lit * pr : 0;
                    b.append("     ").append(I18n.integer(Math.round(km))).append(" كم · ")
                        .append(String.format(java.util.Locale.US, "%.2f", km / lit)).append(" كم/لتر · ")
                        .append(String.format(java.util.Locale.US, "%.1f", lit * 100f / km)).append(" لتر/١٠٠كم");
                    if (cost > 0) b.append(" · ").append(I18n.integer(Math.round(cost))).append(" ج · ")
                        .append(String.format(java.util.Locale.US, "%.2f", cost / km)).append(" ج/كم");
                    b.append('\n');
                    tKm += km; tL += lit; tCost += cost;
                    java.util.Calendar c = java.util.Calendar.getInstance();
                    c.setTimeInMillis(ts);
                    if (c.get(java.util.Calendar.MONTH) == thisMonth && c.get(java.util.Calendar.YEAR) == thisYear) { mKm += km; mL += lit; mCost += cost; }
                }
            }
        }
        if (tKm > 0 && tL > 0) {
            b.append("\nالمتوسط كله: ").append(String.format(java.util.Locale.US, "%.2f", tKm / tL)).append(" كم/لتر · ")
                .append(String.format(java.util.Locale.US, "%.1f", tL * 100f / tKm)).append(" لتر/١٠٠كم");
            if (tCost > 0) b.append(" · ").append(String.format(java.util.Locale.US, "%.2f", tCost / tKm)).append(" ج/كم");
            b.append('\n');
        }
        if (mKm > 0 && mL > 0) {
            b.append("الشهر ده: ").append(I18n.integer(Math.round(mKm))).append(" كم · ")
                .append(String.format(java.util.Locale.US, "%.1f", mL)).append(" لتر · ")
                .append(String.format(java.util.Locale.US, "%.2f", mKm / mL)).append(" كم/لتر");
            if (mCost > 0) b.append(" · ").append(I18n.integer(Math.round(mCost))).append(" ج");
            b.append('\n');
        }
        return b.toString();
    }

    private void fuelNew() {
        java.util.List<String[]> rows = fuelLog();
        final float lastOdo = rows.isEmpty() ? 0 : num(rows.get(rows.size() - 1)[0]);
        LinearLayout ll = new LinearLayout(this);
        ll.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (16 * s);
        ll.setPadding(pad, pad, pad, pad);
        final android.widget.EditText odoIn = new android.widget.EditText(this), litIn = new android.widget.EditText(this), prIn = new android.widget.EditText(this);
        int it = android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL;
        odoIn.setInputType(it); litIn.setInputType(it); prIn.setInputType(it);
        odoIn.setHint(lastOdo > 0 ? "قراية العداد (آخر مرة " + I18n.integer(Math.round(lastOdo)) + ")" : "قراية العداد (كم)");
        litIn.setHint("اللترات اللي حطيتها");
        prIn.setHint("سعر اللتر (جنيه)");
        ll.addView(odoIn); ll.addView(litIn); ll.addView(prIn);
        new TB(this, dlg()).setTitle("تفويلة جديدة").setView(ll).setNegativeButton("Cerrar", null)
            .setPositiveButton("احسب", new DialogInterface.OnClickListener() { public void onClick(DialogInterface x, int w) {
                float odo = num(odoIn.getText().toString()), lit = num(litIn.getText().toString()), pr = num(prIn.getText().toString());
                if (odo <= 0) { toast("اكتب قراية العداد"); return; }
                if (lit <= 0) { toast("اكتب اللترات"); return; }
                if (lastOdo > 0 && odo <= lastOdo) { toast("قراية العداد لازم تكون أكبر من آخر قراية (" + I18n.integer(Math.round(lastOdo)) + " كم)"); return; }
                String line = String.format(java.util.Locale.US, "%.1f,%.2f,%.2f,%d", odo, lit, pr, System.currentTimeMillis());
                String raw = prefs.getString("fuel_log", "");
                raw = raw.length() == 0 ? line : raw + ";" + line;
                // بنسيب آخر ٤٠ تفويلة بس
                String[] all = raw.split(";");
                if (all.length > 40) {
                    StringBuilder nb = new StringBuilder();
                    for (int i = all.length - 40; i < all.length; i++) { if (nb.length() > 0) nb.append(';'); nb.append(all[i]); }
                    raw = nb.toString();
                }
                prefs.edit().putString("fuel_log", raw).apply();
                Extras.diag(prefs, "تفويلة: عداد " + odo + " · " + lit + " لتر · " + pr + " ج/لتر");
                rebuild();
                fuelCalc();
            }}).show();
    }

    /** مسح كل القرايات القياسية: المتاح والمش مدعوم، مع تقرير يتنسخ ويتبعت. */
    private void obdScan() {
        if (!Obd.connected) { toast("القطعة مش متواصلة: دوّر العربية واستنى ثواني"); return; }
        final TextView t = tv("", 13, TEXT, false);
        t.setSingleLine(false); t.setEllipsize(null);
        t.setPadding((int) (18 * s), (int) (10 * s), (int) (18 * s), (int) (10 * s));
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.addView(t);
        final AlertDialog d = new TB(this, dlg()).setTitle("كل القرايات اللي القطعة بتديها").setView(sv).setNegativeButton("Cerrar", null)
            .setNeutralButton("انسخ التقرير", new DialogInterface.OnClickListener() { public void onClick(DialogInterface x, int w) {
                try {
                    android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                    cm.setPrimaryClip(android.content.ClipData.newPlainText("OBD", t.getText()));
                    toast("اتنسخ — ابعته لمحمد على واتساب");
                } catch (Throwable e) { toast("مش عارف أنسخ"); }
            }}).create();
        final Runnable tick = new Runnable() { public void run() {
            if (!d.isShowing()) return;
            t.setText(Obd.scanText.length() == 0 ? "بيقرا…" : Obd.scanText);
            h.postDelayed(this, 700);
        }};
        Obd.scan();
        d.show();
        h.post(tick);
    }

    /** تجربة كل بروتوكولات ELM327 على العربية: البروتوكول الشغال، أو إن القطعة مش شايفة العربية. */
    private void obdSweep() {
        if (!Obd.connected) { toast("القطعة مش متواصلة: دوّر العربية واستنى ثواني"); return; }
        final TextView t = tv("", 13, TEXT, false);
        t.setSingleLine(false); t.setEllipsize(null);
        t.setPadding((int) (18 * s), (int) (10 * s), (int) (18 * s), (int) (10 * s));
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.addView(t);
        final AlertDialog d = new TB(this, dlg()).setTitle("تجربة كل البروتوكولات").setView(sv).setNegativeButton("Cerrar", null)
            .setNeutralButton("انسخ", new DialogInterface.OnClickListener() { public void onClick(DialogInterface x, int w) {
                try { ((android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(android.content.ClipData.newPlainText("OBD", t.getText())); toast("اتنسخ"); } catch (Throwable e) { toast("مش عارف أنسخ"); }
            }}).create();
        final Runnable tick = new Runnable() { public void run() {
            if (!d.isShowing()) return;
            t.setText(Obd.sweepText.length() == 0 ? "بيجرّب…" : Obd.sweepText);
            h.postDelayed(this, 800);
        }};
        Obd.sweep();
        d.show();
        h.post(tick);
    }

    /** أمر خام للقطعة: الرد حرفيًا زي ما رجع — أسرع طريقة نعرف بيها القطعة بتفهم ولا لأ. */
    private void obdRaw() {
        if (!Obd.connected) { toast("القطعة مش متواصلة: دوّر العربية واستنى ثواني"); return; }
        final android.widget.EditText in = new android.widget.EditText(this);
        in.setText("0100");
        in.setSingleLine(true);
        new TB(this, dlg()).setTitle("أمر للقطعة").setView(in).setNegativeButton("Cerrar", null)
            .setPositiveButton("ابعت", new DialogInterface.OnClickListener() { public void onClick(DialogInterface x, int w) {
                final String cmd = in.getText().toString().trim().toUpperCase(java.util.Locale.US).replace(" ", "");
                if (cmd.length() == 0) return;
                Obd.onPending = new Runnable() { public void run() {
                    Obd.onPending = null;
                    String r = Obd.pendingResult == null ? "مفيش رد" : Obd.pendingResult;
                    new TB(Main.this, dlg()).setTitle("رد القطعة على " + cmd).setMessage(r).setNegativeButton("Cerrar", null).show();
                    Extras.diag(prefs, "أمر يدوي " + cmd + " → " + r.replace('\n', ' '));
                }};
                toast("بيبعت " + cmd + "…");
                Obd.request(cmd);
            }}).show();
    }

    /** الحالة والأرقام وكل اللي بيتبعت ويتستقبل: يبيّن القطعة شغالة ولا مضروبة. */
    private void obdTest() {
        final TextView t = tv("", 13, TEXT, false);
        t.setSingleLine(false); t.setEllipsize(null);
        t.setPadding((int) (18 * s), (int) (10 * s), (int) (18 * s), (int) (10 * s));
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.addView(t);
        final AlertDialog d = new TB(this, dlg()).setTitle("اختبار قطعة الكشف").setView(sv).setNegativeButton("Cerrar", null)
            .setNeutralButton("انسخ التقرير", new DialogInterface.OnClickListener() { public void onClick(DialogInterface x, int w) {
                try {
                    android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                    cm.setPrimaryClip(android.content.ClipData.newPlainText("OBD", t.getText()));
                    toast("اتنسخ — ابعته لمحمد على واتساب");
                } catch (Throwable e) { toast("مش عارف أنسخ: " + e); }
            }}).create();
        final Runnable tick = new Runnable() { public void run() {
            if (!d.isShowing()) return;
            StringBuilder b = new StringBuilder();
            b.append("الحالة: ").append(Obd.status).append('\n');
            int fp = prefs.getInt("obd_proto", 0);
            b.append("الإعداد: ").append(fp == 0 ? "تلقائي" : "بروتوكول متفرض ATSP" + fp).append('\n');
            if (Obd.version.length() > 0) b.append("القطعة: ").append(Obd.version).append('\n');
            b.append(Obd.diagText());
            b.append("فولت البطارية: ").append(Float.isNaN(Obd.volt) ? "—" : String.format(java.util.Locale.US, "%.1f V", Obd.volt))
                .append(Obd.voltFromCar ? " (من كمبيوتر العربية 0142)" : Obd.voltCal ? " (معاير)" : " (من القطعة، مش معاير)").append('\n');
            b.append("حرارة الموتور: ").append(Obd.coolant == Integer.MIN_VALUE ? "—" : Obd.coolant + "°").append('\n');
            b.append("لفّات الموتور: ").append(Obd.rpm < 0 ? "—" : Obd.rpm == 0 ? "الموتور مطفي" : Obd.rpm + " لفة/دقيقة").append('\n');
            b.append("السرعة من العربية: ").append(Obd.speed < 0 ? "—" : Obd.speed + " كم/س").append("\n\n");
            b.append("لو الفولت ظاهر والموتور داير والحرارة «—» على طول: القطعة غالبًا مضروبة (بتقرا الفولت بس ومش بتكلم كمبيوتر العربية).\n\n");
            b.append(Obd.logText());
            t.setText(b.toString());
            h.postDelayed(this, 1000);
        }};
        d.show();
        h.post(tick);
    }

    static final java.util.Map<String, String> DTC_AR = new java.util.HashMap<String, String>();
    static {
        String[] m = {"P0300", "الموتور بيقطّع (بوجيه أو موبينة أو بخاخ) في أكتر من سلندر",
            "P0301", "سلندر 1 بيقطّع: بوجيه أو موبينة", "P0302", "سلندر 2 بيقطّع: بوجيه أو موبينة",
            "P0303", "سلندر 3 بيقطّع: بوجيه أو موبينة", "P0304", "سلندر 4 بيقطّع: بوجيه أو موبينة",
            "P0171", "الخلطة فقيرة (هوا كتير/بنزين قليل): تهريب هوا أو طرمبة أو فلتر بنزين",
            "P0172", "الخلطة غنية (بنزين كتير): بخاخ أو حساس هوا", "P0420", "الشكمان (الكتالايزر) ضعيف",
            "P0101", "حساس الهوا (MAF) محتاج تنضيف أو تغيير", "P0102", "حساس الهوا (MAF) إشارته ضعيفة",
            "P0113", "حساس حرارة الهوا", "P0117", "حساس حرارة المية", "P0118", "حساس حرارة المية",
            "P0128", "الموتور مش بيسخن لحرارته (بلف الحرارة/الترموستات)", "P0130", "حساس الأكسجين الأول",
            "P0133", "حساس الأكسجين الأول بطيء", "P0134", "حساس الأكسجين الأول", "P0136", "حساس الأكسجين التاني",
            "P0141", "سخان حساس الأكسجين التاني", "P0335", "حساس الكرنك", "P0340", "حساس الكامة",
            "P0011", "توقيت الكامة (زيت أو بلف التوقيت)", "P0016", "توقيت الكرنك والكامة مش متظبط",
            "P0500", "حساس السرعة", "P0505", "بلف الرلانتي (الهوا) محتاج تنضيف", "P0507", "الرلانتي عالي",
            "P0562", "فولت الكهربا قليل: الدينامو أو البطارية", "P0563", "فولت الكهربا عالي: منظم الدينامو",
            "P0620", "دايرة التحكم في الدينامو", "P0700", "عطل في الفتيس الأوتوماتيك",
            "P0442", "تهريب بسيط في بخار البنزين (غطا التانك؟)", "P0455", "تهريب كبير في بخار البنزين (غطا التانك؟)",
            "P0456", "تهريب صغير جدًا في بخار البنزين", "P0460", "حساس عوامة البنزين"};
        for (int i = 0; i < m.length; i += 2) DTC_AR.put(m[i], m[i + 1]);
    }

    private void obdDtc() {
        if (!Obd.connected) { toast("القطعة مش متوصلة: دوّر العربية واستنى ثواني"); obdTest(); return; }
        toast("بيقرا الأعطال…");
        Obd.onPending = new Runnable() { public void run() {
            Obd.onPending = null;
            List<String> codes = Obd.dtcs(Obd.pendingResult);
            StringBuilder b = new StringBuilder();
            if (codes.isEmpty()) b.append(Obd.pendingResult != null && Obd.pendingResult.toUpperCase(java.util.Locale.US).contains("NO DATA") || Obd.pendingResult != null && Obd.pendingResult.replaceAll("[^0-9A-Fa-f]", "").startsWith("43")
                ? "مفيش أعطال متسجلة ✓" : "القطعة مارجّعتش رد مفهوم: " + Obd.pendingResult);
            for (String c : codes) {
                String ar = DTC_AR.get(c);
                b.append(c).append(" — ").append(ar != null ? ar : "اسأل عليه الميكانيكي (اكتب الكود في جوجل)").append("\n\n");
            }
            Extras.diag(prefs, "فحص الأعطال: " + (codes.isEmpty() ? "مفيش" : android.text.TextUtils.join("، ", codes)));
            TB tb = new TB(Main.this, dlg()).setTitle("أعطال الموتور").setMessage(b.toString().trim()).setNegativeButton("Cerrar", null);
            if (!codes.isEmpty()) tb.setPositiveButton("امسح الأعطال", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
                new TB(Main.this, dlg()).setTitle("تمسح الأعطال؟").setMessage("امسحها بس بعد ما العطل يتصلح. لو لسه موجود، لمبة Check Engine هتنور تاني.")
                    .setPositiveButton("امسح", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d2, int w2) {
                        Obd.onPending = new Runnable() { public void run() { Obd.onPending = null; toast("اتمسحت"); Extras.diag(prefs, "الأعطال اتمسحت"); } };
                        Obd.request("04");
                    }}).setNegativeButton("Cerrar", null).show();
            }});
            tb.show();
        }};
        Obd.request("03");
    }

    // ───────────────────────── مفاتيح الفريم والطارة (Elsadek Car) ─────────────────────────

    static final String[] KEY_ACTIONS = {"", "home", "nav", "split", "music", "radio", "voice", "phone", "play", "next", "prev"};
    static final String[] KEY_ACTION_NAMES = {"ولا حاجة (سيبه للشاشة)", "الشاشة الرئيسية", "الخريطة", "الخريطة + الأغاني مقسومين",
        "برنامج الأغاني", "راديو الإنترنت", "الأوامر الصوتية 🎤", "التليفون", "تشغيل/إيقاف ⏯", "اللي بعده ⏭", "اللي قبله ⏮"};

    private String keyActionName(String a) {
        int i = java.util.Arrays.asList(KEY_ACTIONS).indexOf(a);
        return i >= 0 ? KEY_ACTION_NAMES[i] : a;
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        // مع خدمة المفاتيح شغالة، هي اللي بتشوف الزرار الأول
        if (extrasOn() && (!FrameKeys.running || FrameKeys.onTest != null)) {
            try { if (FrameKeys.handle(this, prefs, e, false)) return true; } catch (Throwable ignored) { }
        }
        return super.dispatchKeyEvent(e);
    }

    private void keyAction(Intent i) {
        final String a = i == null ? null : i.getStringExtra("key_action");
        if (a == null) return;
        i.removeExtra("key_action");
        h.post(new Runnable() { public void run() { runKeyAction(a); } });
    }

    private void runKeyAction(String a) {
        try {
            if ("home".equals(a)) return;   // ده كفاية: Main قدام
            if ("nav".equals(a)) openNavApp();
            else if ("split".equals(a)) splitNow();
            else if ("music".equals(a)) openMusicApp();
            else if ("radio".equals(a)) showRadio();
            else if ("voice".equals(a)) listenCommand();
            else if ("clima".equals(a)) showWeatherDetail();   // 2.23.0.121: toque en la franja del clima del bar
            else if ("phone".equals(a)) { if (!launchSaved("bt")) toast("اختار برنامج التليفون من زرار البلوتوث"); }
            else if ("play".equals(a) || "next".equals(a) || "prev".equals(a)) {
                sendMediaKey("next".equals(a) ? KeyEvent.KEYCODE_MEDIA_NEXT : "prev".equals(a) ? KeyEvent.KEYCODE_MEDIA_PREVIOUS : KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE);
                moveTaskToBack(true);   // يرجع للبرنامج اللي كان قدام
            }
        } catch (Throwable e) { Guard.log("tecla " + a + ": " + e); }
    }

    /** يستنى أي زرار، ويقول وصل ولا لأ، وبعدين تختار هو يعمل إيه. */
    private void keyTest() {
        final TextView msg = tv("اضغط أي زرار في الفريم أو الطارة…\n\nلو ضغطت ومحصلش حاجة هنا خلال 10 ثواني، يبقى الزرار مش واصل لأندرويد أصلًا، ومحتاج «تعلم مفاتيح اللوحة» من إعدادات المصنع بتاعة الشاشة.", 16, TEXT, false);
        msg.setPadding((int) (20 * s), (int) (16 * s), (int) (20 * s), (int) (8 * s));
        msg.setSingleLine(false); msg.setMaxLines(12); msg.setEllipsize(null);
        final AlertDialog d = new TB(this, dlg()).setTitle("اختبار الزراير").setView(msg).setNegativeButton("Cerrar", null).create();
        // الزرار بيروح للشباك المفتوح (مش للشاشة اللي وراه): من غير ده الاختبار مايشوفش حاجة لو خدمة المفاتيح مقفولة
        d.setOnKeyListener(new DialogInterface.OnKeyListener() { public boolean onKey(DialogInterface x, int code, KeyEvent e) {
            if (code == KeyEvent.KEYCODE_BACK) return false;
            try { return FrameKeys.handle(Main.this, prefs, e, false); } catch (Throwable t) { return false; }
        }});
        FrameKeys.onTest = new FrameKeys.KeyCb() { public void key(final int code) {
            h.post(new Runnable() { public void run() {
                FrameKeys.onTest = null;
                FrameKeys.seen(prefs, code);
                try { d.dismiss(); } catch (Throwable ignored) { }
                chooseKeyAction(code);
            }});
        }};
        d.setOnDismissListener(new DialogInterface.OnDismissListener() { public void onDismiss(DialogInterface x) { FrameKeys.onTest = null; } });
        d.show();
    }

    private void chooseKeyAction(final int code) {
        String cur = prefs.getString("keymap_" + code, "");
        new TB(this, dlg()).setTitle("وصل: " + FrameKeys.name(code))
            .setSingleChoiceItems(KEY_ACTION_NAMES, Math.max(0, java.util.Arrays.asList(KEY_ACTIONS).indexOf(cur)), new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface dd, int w) {
                    if (w == 0) prefs.edit().remove("keymap_" + code).apply(); else prefs.edit().putString("keymap_" + code, KEY_ACTIONS[w]).apply();
                    Extras.diag(prefs, "زرار " + FrameKeys.name(code) + " ← " + KEY_ACTION_NAMES[w]);
                    dd.dismiss();
                    if (settingsView != null && settingsCat > 0) showSettings(settingsCat);
                }}).show();
    }

    static final int REQ_VOICE = 4242;

    // ───────────────────────── أوامر صوتية (Elsadek Car) ─────────────────────────

    private void listenCommand() {
        try {
            Voice.stop();
            Intent i = new Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, "ar-EG")
                .putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, "قول مثلًا: شغّل إذاعة القرآن · الساعة كام · ودّيني البيت");
            startActivityForResult(i, REQ_VOICE);
        } catch (Throwable e) {
            toast("La pantalla no tiene reconocimiento de voz (instala o activa la app de Google)");
        }
    }

    /** عربي من غير تشكيل ولا اختلاف الهمزات، للمقارنة */
    static String norm(String x) {
        if (x == null) return "";
        x = x.replaceAll("[\\u064B-\\u0652\\u0640]", "").replace('أ', 'ا').replace('إ', 'ا').replace('آ', 'ا').replace('ة', 'ه').replace('ى', 'ي');
        return x.toLowerCase(java.util.Locale.ROOT).replaceAll("\\s+", " ").trim();
    }

    private void runCommand(String said) {
        android.util.Log.i("ElsadekVoz", "comando: " + said);
        final String c = norm(said);
        Voice.init(this);
        Calendar now = Calendar.getInstance();
        if (c.contains("ساعه") || c.contains("الوقت")) { Voice.say(Voice.timeWords(now.get(Calendar.HOUR_OF_DAY), now.get(Calendar.MINUTE))); return; }
        if (c.contains("دعاء")) { sayDuaSafar(); return; }
        if (c.contains("اذان") || c.contains("صلاه")) {
            double[] sp = prayerSpot(); int[] n = Extras.nextPrayer(sp[0], sp[1], now);
            Voice.say("أذان " + Voice.PRAYER_AR[n[0]] + " " + Voice.clockWords(n[2] / 60, n[2] % 60) + "، بعد " + Voice.durWords(n[1]));
            return;
        }
        if (c.contains("الجو") || c.contains("حراره") || c.contains("طقس")) {
            if (weatherNow == null) { Voice.say("مش عارف الجو دلوقتي، مفيش إنترنت"); return; }
            Weather.Day td = weatherNow.today();
            Voice.say("الجو " + Voice.sky(weatherNow.code) + "، والحرارة " + Math.round(weatherNow.temp) + (td != null ? "، والعظمى " + Math.round(td.hi) : ""));
            return;
        }
        if (c.contains("وقف") || c.contains("اسكت") || c.contains("اقفل الراديو") || c.contains("اقفل الاغاني")) {
            if (NetRadio.current != null) NetRadio.pause(this); else sendMediaKey(KeyEvent.KEYCODE_MEDIA_PAUSE);
            return;
        }
        if (extrasOn() && (c.contains("ودي") || c.contains("روح") || c.contains("وصل"))) {   // «وديني بيت ماما»
            org.json.JSONArray mp = myPlaces();
            String cn = arNorm(c), bestK = null; int bestL = 0;
            for (int i = 0; i < mp.length(); i++) {
                String nm = arNorm(mp.optJSONObject(i).optString("n"));
                if (nm.length() > bestL && (cn.contains(nm) || (nm.startsWith("ال") && cn.contains(nm.substring(2))))) { bestK = mp.optJSONObject(i).optString("k"); bestL = nm.length(); }
            }
            if (bestK != null) { navigateSavedSlot(bestK, slotLabel(bestK)); return; }
        }
        if (c.contains("البيت") && (c.contains("ودي") || c.contains("روح") || c.contains("وصل"))) { navigateSavedSlot("nav_home", "Casa"); return; }
        if (c.contains("الشغل") && (c.contains("ودي") || c.contains("روح") || c.contains("وصل"))) { navigateSavedSlot("nav_work", "Trabajo"); return; }
        if (c.startsWith("افتح ")) {
            String q = c.substring(5).trim();
            Intent li = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
            for (android.content.pm.ResolveInfo ri : getPackageManager().queryIntentActivities(li, 0)) {
                String lab = norm(String.valueOf(ri.loadLabel(getPackageManager())));
                if (q.length() > 1 && (lab.contains(q) || q.contains(lab))) {
                    startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                        .setClassName(ri.activityInfo.packageName, ri.activityInfo.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    return;
                }
            }
            Voice.say("مش لاقي تطبيق اسمه " + q);
            return;
        }
        if (c.contains("راديو") || c.contains("اذاعه") || c.contains("شغل") || c.contains("قران")) {
            final String q = c.replace("شغل", "").replace("لي", " ").replace("الراديو", "").replace("راديو", "").replace("اذاعه", "").trim();
            if (q.length() == 0) { if (!NetRadio.resume(this)) showRadio(); return; }
            for (NetRadio.Station st : NetRadio.favorites(prefs)) if (norm(st.name).contains(q) || q.contains(norm(st.name))) { NetRadio.play(this, st); return; }
            new Thread(new Runnable() { public void run() {
                NetRadio.Station best = null;
                try {
                    for (String src : new String[]{null, q}) {
                        for (NetRadio.Station st : NetRadio.fetch(src)) { String n = norm(st.name); if (n.contains(q) || q.contains(n)) { best = st; break; } }
                        if (best != null) break;
                    }
                } catch (Throwable ignored) { }
                final NetRadio.Station b = best;
                h.post(new Runnable() { public void run() {
                    if (b != null) NetRadio.play(Main.this, b);
                    else { Voice.say("مش لاقي محطة اسمها " + q); showRadio(); }
                }});
            }}).start();
            return;
        }
        Voice.say("مش فاهم. قول مثلًا: شغّل إذاعة القرآن، أو الساعة كام، أو ودّيني البيت");
    }

    // ───────────────────────── تنبيه الرادارات (من خريطة بلا نت) ─────────────────────────

    private volatile ArrayList<double[]> cams = new ArrayList<double[]>();
    private double camLat = Double.NaN, camLon = Double.NaN;
    private volatile boolean camLoading;
    private final java.util.HashSet<String> camWarned = new java.util.HashSet<String>();

    private void radarStep(Location l, float kmh) {
        if (!prefs.getBoolean("radar_on", true)) return;
        final OfflineMap fm = LiveMapView.fileMap;
        if (fm == null) return;
        final double la = l.getLatitude(), lo = l.getLongitude();
        if (!camLoading && (Double.isNaN(camLat) || Roads.dist(la, lo, camLat, camLon) > 1500)) {
            camLoading = true; camLat = la; camLon = lo;
            new Thread(new Runnable() { public void run() {
                try { ArrayList<double[]> c = fm.findSpeedCameras(la - 0.03, lo - 0.03, la + 0.03, lo + 0.03); if (c != null) cams = c; }
                catch (Throwable ignored) { } finally { camLoading = false; }
            }}).start();
        }
        if (kmh < 25) return;
        for (double[] c : cams) {
            double d = Roads.dist(la, lo, c[0], c[1]);
            String key = Math.round(c[0] * 1e4) + "," + Math.round(c[1] * 1e4);
            if (d > 1200) { camWarned.remove(key); continue; }
            if (d > 600 || camWarned.contains(key)) continue;
            if (l.hasBearing()) {   // قدامك بس، مش اللي عديته أو في الاتجاه التاني
                double br = Math.toDegrees(Math.atan2(Math.toRadians(c[1] - lo) * Math.cos(Math.toRadians(la)), Math.toRadians(c[0] - la)));
                double diff = Math.abs(((br - l.getBearing()) % 360 + 540) % 360 - 180);
                if (diff > 40) continue;
            }
            camWarned.add(key);
            int lim = (int) c[2];
            Voice.init(this);
            Voice.say("رادار بعد " + (Math.round(d / 50) * 50) + " متر" + (lim > 0 ? "، السرعة المسموحة " + lim : "")
                + (lim > 0 && kmh > lim ? "، هدّي السرعة" : ""));
            android.util.Log.i("ElsadekVoz", "radar " + Math.round(d) + " m lim " + lim);
        }
    }

    /** Fila con la fecha de vencimiento de un documento; tocar = elegir la fecha. El saludo avisa 14 días antes. */
    private void docRow(LinearLayout card, final String key, final String title) {
        String v = prefs.getString(key, "");
        int d = daysTo(v);
        String sub = v.length() == 0 ? I18n.t("Toca para poner la fecha de vencimiento")
            : d < 0 ? I18n.f("Venció hace %d días", -d) : I18n.f("Vence en %d días", d);
        row(card, title, sub, v.length() == 0 ? "—" : v, new Runnable() { public void run() {
            Calendar c = Calendar.getInstance();
            String cur = prefs.getString(key, "");
            if (cur.length() == 10) try {
                c.set(Integer.parseInt(cur.substring(0, 4)), Integer.parseInt(cur.substring(5, 7)) - 1, Integer.parseInt(cur.substring(8, 10)));
            } catch (Throwable ignored) { }
            new android.app.DatePickerDialog(Main.this, new android.app.DatePickerDialog.OnDateSetListener() {
                public void onDateSet(android.widget.DatePicker dp, int y, int m, int dd) {
                    prefs.edit().putString(key, String.format(java.util.Locale.US, "%04d-%02d-%02d", y, m + 1, dd)).putLong("sync_state_at", 0).apply();
                    showSettings(settingsCat);
                }
            }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show();
        }});
    }

    /** Días que faltan hasta yyyy-MM-dd (negativo = ya pasó); Integer.MAX_VALUE si no hay fecha. */
    private static int daysTo(String ymd) {
        if (ymd == null || ymd.length() != 10) return Integer.MAX_VALUE;
        try {
            Calendar t = Calendar.getInstance();
            t.set(Calendar.HOUR_OF_DAY, 12); t.set(Calendar.MINUTE, 0);
            Calendar d = (Calendar) t.clone();
            d.set(Integer.parseInt(ymd.substring(0, 4)), Integer.parseInt(ymd.substring(5, 7)) - 1, Integer.parseInt(ymd.substring(8, 10)));
            return (int) Math.round((d.getTimeInMillis() - t.getTimeInMillis()) / 86400000.0);
        } catch (Throwable e) { return Integer.MAX_VALUE; }
    }

    /** Ventana para entrar con la cuenta del carro en los programas de Mohamed. */
    private void carLogin() {
        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (20 * s);
        v.setPadding(pad, pad / 2, pad, 0);
        final android.widget.EditText em = field(), pw = field();
        em.setSingleLine(true); pw.setSingleLine(true);
        em.setHint("car@elsadek.app");
        em.setText(prefs.getString("fb_email", "car@elsadek.app"));
        em.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        pw.setHint(I18n.t("Contraseña"));
        pw.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        v.addView(em);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = (int) (10 * s);
        v.addView(pw, lp);
        new TB(this, dlg()).setTitle("Cuenta de tus programas").setView(v)
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Entrar", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
                // المسافات اللي بتيجي مع النسخ واللصق بتبوّظ الباسورد
                final String e = em.getText().toString().replaceAll("\\s+", "").toLowerCase(java.util.Locale.ROOT), p = pw.getText().toString().replaceAll("\\s+", "");
                toast("Entrando…");
                new Thread(new Runnable() { public void run() {
                    final String err = Extras.signIn(prefs, e, p);
                    h.post(new Runnable() { public void run() {
                        if (err == null) { toast("Listo: el carro entró con su cuenta"); Extras.sync(Main.this, prefs, getString(R.string.sync_db)); }
                        else toast(err);
                        if (settingsView != null) showSettings(settingsCat);
                    }});
                }}).start();
            }}).show();
    }

    /** Fecha hijri (Umm al-Qura, Android 7+): «27 جمادى الأولى». Vacío si no se puede. */
    static String hijri(long ms) {
        if (android.os.Build.VERSION.SDK_INT < 24) return "";
        try {
            android.icu.util.IslamicCalendar c = new android.icu.util.IslamicCalendar();
            c.setCalculationType(android.icu.util.IslamicCalendar.CalculationType.ISLAMIC_UMALQURA);
            c.setTimeInMillis(ms);
            String[] m = {"محرم", "صفر", "ربيع الأول", "ربيع الآخر", "جمادى الأولى", "جمادى الآخرة", "رجب", "شعبان", "رمضان", "شوال", "ذو القعدة", "ذو الحجة"};
            return c.get(android.icu.util.Calendar.DAY_OF_MONTH) + " " + m[c.get(android.icu.util.Calendar.MONTH)];
        } catch (Throwable e) { return ""; }
    }

    // ───────────────────────── radio por internet ─────────────────────────

    private List<NetRadio.Station> radioList = new ArrayList<NetRadio.Station>();
    private boolean radioEgypt;

    /** Logos de las emisoras: memoria + disco (cache/radio_logos), descargados en segundo plano. */
    private final android.util.LruCache<String, Bitmap> logoMem = new android.util.LruCache<String, Bitmap>(80);

    private void loadLogo(final String url, final ImageView iv) {
        iv.setTag(url);
        if (url == null || url.length() < 8) return;
        Bitmap m = logoMem.get(url);
        if (m != null) { iv.setImageBitmap(m); return; }
        new Thread(new Runnable() { public void run() {
            Bitmap bm = null;
            try {
                File dir = new File(getCacheDir(), "radio_logos"); dir.mkdirs();
                File f = new File(dir, Integer.toHexString(url.hashCode()) + ".img");
                byte[] data;
                if (f.exists() && f.length() > 0) {
                    data = new byte[(int) f.length()];
                    java.io.FileInputStream in = new java.io.FileInputStream(f); in.read(data); in.close();
                } else {
                    data = Net.get(url, 8000);
                    if (data.length > 600000) return;
                    java.io.FileOutputStream os = new java.io.FileOutputStream(f); os.write(data); os.close();
                }
                BitmapFactory.Options o = new BitmapFactory.Options(); o.inJustDecodeBounds = true;
                BitmapFactory.decodeByteArray(data, 0, data.length, o);
                int sc = 1; while (o.outWidth / sc > 192) sc *= 2;
                o = new BitmapFactory.Options(); o.inSampleSize = sc;
                bm = BitmapFactory.decodeByteArray(data, 0, data.length, o);
            } catch (Throwable ignored) { }
            final Bitmap fb = bm;
            if (fb != null) { logoMem.put(url, fb); h.post(new Runnable() { public void run() { if (url.equals(iv.getTag())) iv.setImageBitmap(fb); } }); }
        }}).start();
    }

    /** Ícono según el tipo de emisora (por nombre y etiquetas). */
    static String stationEmoji(NetRadio.Station x) {
        String t = norm(x.name + " " + (x.tags == null ? "" : x.tags));
        if (t.contains("قران") || t.contains("quran") || t.contains("islam") || t.contains("اسلام") || t.contains("دين") || t.contains("religio")
            || t.contains("عفاسي") || t.contains("مشاري") || t.contains("دوسري") || t.contains("مصطفي اسماعيل") || t.contains("عبد الباسط")
            || t.contains("عبدالباسط") || t.contains("منشاوي") || t.contains("حصري") || t.contains("تلاوه") || t.contains("قارئ") || t.contains("sudais") || t.contains("سديس")) return "🕌";
        if (t.contains("news") || t.contains("اخبار") || t.contains("بي بي سي") || t.contains("bbc") || t.contains("talk")) return "📰";
        if (t.contains("sport") || t.contains("رياض")) return "⚽";
        if (t.contains("kid") || t.contains("اطفال")) return "🧸";
        if (t.contains("kalth") || t.contains("كلثوم") || t.contains("tarab") || t.contains("طرب") || t.contains("classic")) return "🎻";
        if (t.contains("music") || t.contains("fm") || t.contains("pop") || t.contains("hits") || t.contains("اغاني")) return "🎵";
        return "📻";
    }

    /** Cuadro del logo: el logo de la emisora sobre blanco o, si no tiene, su ícono sobre un degradado de dos colores. */
    private FrameLayout logoBox(NetRadio.Station x, float size) {
        final FrameLayout f = new FrameLayout(this);
        int h0 = Math.abs(x.name.hashCode());
        int c1 = DOCK_COLORS[h0 % DOCK_COLORS.length], c2 = DOCK_COLORS[(h0 / 7 + 3) % DOCK_COLORS.length];
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{shade(c1, 0.15f), shade(c2, -0.25f)});
        g.setCornerRadius(size * 0.26f * s);
        g.setStroke(Math.max(1, (int) s), shade(c1, 0.35f));
        f.setBackground(g);
        if (android.os.Build.VERSION.SDK_INT >= 21) f.setElevation(4 * s);
        final TextView t = tv(stationEmoji(x), size * 0.46f, Color.WHITE, false);
        t.setGravity(Gravity.CENTER);
        t.setShadowLayer(6 * s, 0, 2 * s, 0x66000000);
        f.addView(t, new FrameLayout.LayoutParams(-1, -1));
        final ImageView iv = new ImageView(this) {
            @Override public void setImageBitmap(Bitmap bm) {
                super.setImageBitmap(bm);
                if (bm == null) return;
                // hay logo: plato blanco redondeado y el logo entero adentro
                GradientDrawable w = new GradientDrawable(); w.setColor(Color.WHITE); w.setCornerRadius(size * 0.26f * s);
                f.setBackground(w);
                t.setVisibility(View.GONE);
            }
        };
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int pad = (int) (size * 0.1f * s);
        iv.setPadding(pad, pad, pad, pad);
        f.addView(iv, new FrameLayout.LayoutParams(-1, -1));
        loadLogo(x.favicon, iv);
        return f;
    }

    /** Ecualizador animado (3 barras) mientras suena. */
    private View eqBars(final int color, float hgt) {
        final LinearLayout l = new LinearLayout(this);
        l.setGravity(Gravity.BOTTOM);
        final View[] bars = new View[3];
        for (int i = 0; i < 3; i++) {
            bars[i] = new View(this); bars[i].setBackground(round(color, 2));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams((int) (4 * s), (int) (hgt * s));
            lp.leftMargin = (int) (2 * s); l.addView(bars[i], lp);
        }
        final float[] ph = {0};
        final Runnable[] tick = new Runnable[1];
        tick[0] = new Runnable() { public void run() {
            if (l.getWindowToken() == null && ph[0] > 0) return;
            ph[0] += 1;
            for (int i = 0; i < 3; i++) bars[i].setScaleY(0.35f + 0.65f * (float) Math.abs(Math.sin(ph[0] * 0.55 + i * 1.3)));
            for (View b : bars) { b.setPivotY(hgt * s); }
            h.postDelayed(this, 120);
        }};
        h.post(tick[0]);
        return l;
    }

    private String radioCat = "fav";

    /** Ventana de la radio por internet: lo que suena con su logo, categorías y emisoras en tarjetas. */
    private void showRadio() {
        final LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding((int) (16 * s), (int) (2 * s), (int) (16 * s), (int) (4 * s));
        // ── lo que suena
        final LinearLayout now = new LinearLayout(this);
        now.setGravity(Gravity.CENTER_VERTICAL);
        now.setPadding((int) (10 * s), (int) (10 * s), (int) (12 * s), (int) (10 * s));
        GradientDrawable ng = new GradientDrawable(GradientDrawable.Orientation.RIGHT_LEFT, new int[]{RED_DARK, INNER});
        ng.setCornerRadius(16 * s);
        now.setBackground(ng);
        box.addView(now, new LinearLayout.LayoutParams(-1, -2));
        // ── categorías
        final String[][] cats = {{"fav", "⭐", "Favoritas"}, {"eg", "🇪🇬", "Egipto"}, {"quran", "🕌", "Corán"}, {"music", "🎵", "Música"}, {"news", "📰", "Noticias"}, {"world", "🌍", "Árabes"}};
        android.widget.HorizontalScrollView cs = new android.widget.HorizontalScrollView(this);
        cs.setHorizontalScrollBarEnabled(false);
        final LinearLayout catRow = new LinearLayout(this);
        cs.addView(catRow);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-1, -2);
        clp.topMargin = (int) (10 * s);
        box.addView(cs, clp);
        // ── búsqueda
        LinearLayout sr = new LinearLayout(this);
        sr.setGravity(Gravity.CENTER_VERTICAL);
        sr.setPadding((int) (12 * s), 0, (int) (4 * s), 0);
        sr.setBackground(round(INNER, 12));
        TextView mg = tv("🔍", 15, MUTED, false);
        sr.addView(mg);
        final android.widget.EditText q = new android.widget.EditText(this);
        q.setHint(I18n.t("Buscar emisora (nombre)"));
        q.setSingleLine(true);
        q.setBackground(null);
        q.setTextColor(TEXT); q.setHintTextColor(MUTED);
        q.setTextSize(TypedValue.COMPLEX_UNIT_PX, 15 * s * FONT);
        q.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        sr.addView(q, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-1, -2);
        slp.topMargin = (int) (8 * s);
        box.addView(sr, slp);
        final TextView info = tv("", 12, MUTED, false);
        info.setPadding((int) (4 * s), (int) (6 * s), 0, (int) (4 * s));
        box.addView(info);
        final LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.addView(list);
        box.addView(sv, new LinearLayout.LayoutParams(-1, (int) (300 * s)));

        final Runnable[] render = new Runnable[1];
        final Runnable[] load = new Runnable[1];
        render[0] = new Runnable() { public void run() {
            final NetRadio.Station c = NetRadio.current;
            final int st = NetRadio.state;
            // ── barra de lo que suena
            now.removeAllViews();
            if (c == null) {
                TextView e = tv("🎧  " + I18n.t("Nada sonando · elige una emisora"), 15, SOFT, true);
                now.addView(e, new LinearLayout.LayoutParams(0, (int) (52 * s), 1));
                e.setGravity(Gravity.CENTER_VERTICAL);
            } else {
                now.addView(logoBox(c, 52), new LinearLayout.LayoutParams((int) (52 * s), (int) (52 * s)));
                LinearLayout col = new LinearLayout(Main.this);
                col.setOrientation(LinearLayout.VERTICAL);
                col.setPadding((int) (12 * s), 0, (int) (8 * s), 0);
                col.addView(tv(c.name, 17, TEXT, true));
                LinearLayout stl = new LinearLayout(Main.this);
                stl.setGravity(Gravity.CENTER_VERTICAL);
                if (st == 2) { stl.addView(eqBars(RED, 12)); }
                TextView sx = tv(st == 1 ? "Conectando…" : st == 3 ? "No se pudo reproducir" : st == 0 ? "En pausa" : "En vivo", 12, st == 3 ? 0xFFE3262F : st == 2 ? RED : MUTED, true);
                sx.setPadding((int) (6 * s), 0, 0, 0);
                stl.addView(sx);
                col.addView(stl);
                now.addView(col, new LinearLayout.LayoutParams(0, -2, 1));
                FrameLayout pb = circleIcon(st == 2 || st == 1 ? "pause" : "play_arrow", 46, 24, RED);
                pb.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                    if (st == 2 || st == 1) NetRadio.pause(Main.this); else NetRadio.play(Main.this, c);
                    h.postDelayed(render[0], 300);
                }});
                now.addView(pb, new LinearLayout.LayoutParams((int) (46 * s), (int) (46 * s)));
                FrameLayout xb = circleIcon("arrow_back", 40, 18, BTN);
                ((ImageView) xb.getChildAt(0)).setImageBitmap(null);
                TextView xt = tv("✕", 16, TEXT, true); xt.setGravity(Gravity.CENTER);
                xb.addView(xt, new FrameLayout.LayoutParams(-1, -1));
                xb.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { NetRadio.stop(Main.this); h.postDelayed(render[0], 300); } });
                LinearLayout.LayoutParams xlp = new LinearLayout.LayoutParams((int) (40 * s), (int) (40 * s));
                xlp.leftMargin = (int) (8 * s);
                now.addView(xb, xlp);
            }
            // ── categorías
            catRow.removeAllViews();
            for (final String[] ct : cats) {
                boolean on = ct[0].equals(radioCat);
                TextView ch = tv(ct[1] + "  " + I18n.t(ct[2]), 14, on ? Color.WHITE : SOFT, true);
                ch.setPadding((int) (14 * s), (int) (8 * s), (int) (14 * s), (int) (8 * s));
                ch.setBackground(round(on ? RED : INNER, 18));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
                lp.rightMargin = (int) (8 * s);
                catRow.addView(ch, lp);
                ch.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                    radioCat = ct[0]; q.setText("");
                    if ("fav".equals(radioCat)) { info.setText(""); render[0].run(); } else load[0].run();
                }});
            }
            // ── tarjetas (2 por fila)
            list.removeAllViews();
            List<NetRadio.Station> show = "fav".equals(radioCat) ? NetRadio.favorites(prefs) : radioList;
            if (show.isEmpty()) {
                TextView e = tv("fav".equals(radioCat) ? "Todavía no tienes favoritas: toca «Egipto» o busca, y toca ☆ para guardarla" : "Cargando…", 14, MUTED, false);
                e.setSingleLine(false); e.setGravity(Gravity.CENTER);
                e.setPadding((int) (20 * s), (int) (30 * s), (int) (20 * s), 0);
                list.addView(e, new LinearLayout.LayoutParams(-1, -2));
            }
            LinearLayout row = null;
            for (int i = 0; i < show.size(); i++) {
                final NetRadio.Station x = show.get(i);
                if (i % 2 == 0) {
                    row = new LinearLayout(Main.this);
                    LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, -2);
                    rl.bottomMargin = (int) (8 * s);
                    list.addView(row, rl);
                }
                boolean playing = c != null && c.url.equals(x.url);
                boolean fav = NetRadio.isFav(prefs, x);
                LinearLayout card = new LinearLayout(Main.this);
                card.setGravity(Gravity.CENTER_VERTICAL);
                card.setPadding((int) (8 * s), (int) (8 * s), (int) (4 * s), (int) (8 * s));
                GradientDrawable cg = new GradientDrawable(); cg.setColor(playing ? RED_DARK : CARD); cg.setCornerRadius(14 * s);
                if (playing) cg.setStroke((int) (2 * s), RED);
                card.setBackground(cg);
                card.addView(logoBox(x, 46), new LinearLayout.LayoutParams((int) (46 * s), (int) (46 * s)));
                LinearLayout col = new LinearLayout(Main.this);
                col.setOrientation(LinearLayout.VERTICAL);
                col.setPadding((int) (10 * s), 0, (int) (2 * s), 0);
                TextView nm = tv(x.name, 14, playing ? RED : TEXT, true);
                col.addView(nm);
                String tg = x.tags == null ? "" : x.tags.split(",")[0].trim();
                String sub = (tg.length() > 0 ? tg : "") + (x.bitrate > 0 ? (tg.length() > 0 ? " · " : "") + x.bitrate + " kbps" : "");
                if (playing) { LinearLayout pl = new LinearLayout(Main.this); pl.setGravity(Gravity.CENTER_VERTICAL); pl.addView(eqBars(RED, 10));
                    TextView lv = tv("En vivo", 11, RED, true); lv.setPadding((int) (5 * s), 0, 0, 0); pl.addView(lv); col.addView(pl); }
                else if (sub.length() > 0) col.addView(tv(sub, 11, MUTED, false));
                card.addView(col, new LinearLayout.LayoutParams(0, -2, 1));
                final TextView star = tv(fav ? "★" : "☆", 22, fav ? 0xFFF2A61D : MUTED, false);
                star.setPadding((int) (8 * s), (int) (4 * s), (int) (8 * s), (int) (4 * s));
                card.addView(star);
                star.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { NetRadio.toggleFav(prefs, x); render[0].run(); } });
                card.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { NetRadio.play(Main.this, x); render[0].run(); } });
                LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(0, -2, 1);
                if (i % 2 == 0) cl.rightMargin = (int) (8 * s);
                row.addView(card, cl);
            }
            if (row != null && show.size() % 2 == 1) row.addView(new View(Main.this), new LinearLayout.LayoutParams(0, 1, 1));
        }};
        load[0] = new Runnable() { public void run() {
            final String query = q.getText().toString().trim();
            final String cat = query.length() > 0 ? "search" : radioCat;
            radioList = new ArrayList<NetRadio.Station>();
            info.setText(I18n.t("Cargando emisoras de radio-browser.info…"));
            render[0].run();
            new Thread(new Runnable() { public void run() {
                List<NetRadio.Station> got = null; String err = null;
                try { got = "search".equals(cat) ? NetRadio.fetch(query) : "eg".equals(cat) ? NetRadio.fetch(null) : NetRadio.fetchCategory(cat); }
                catch (Throwable e) { err = shortNetErr(String.valueOf(e)); }
                final List<NetRadio.Station> g = got; final String er = err;
                h.post(new Runnable() { public void run() {
                    if (g != null) { radioList = g; info.setText(I18n.f("%d emisoras", g.size())); }
                    else info.setText(I18n.t("No se pudo cargar la lista") + " (" + er + ")");
                    render[0].run();
                }});
            }}).start();
        }};
        q.setOnEditorActionListener(new TextView.OnEditorActionListener() { public boolean onEditorAction(TextView v, int a, KeyEvent e) {
            if (q.getText().toString().trim().length() > 0) { radioCat = "search"; load[0].run(); }
            return true;
        }});
        NetRadio.onChange = new Runnable() { public void run() { render[0].run(); } };
        if (NetRadio.favorites(prefs).isEmpty() && "fav".equals(radioCat)) radioCat = "eg";
        if ("fav".equals(radioCat)) render[0].run(); else load[0].run();
        new TB(this, dlg()).setTitle("Radio por internet").setView(box)
            .setPositiveButton("Cerrar", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) { NetRadio.onChange = null; } }).show();
    }

    private Main this_() { return this; }
    private static boolean greetedProcess;

    /** Pausa mínima entre saludos (Ajustes; por defecto 10 min). */
    private long greetGap() { return prefs.getInt("greet_gap", 10) * 60000L; }
    private long lastFixWall, watchWall, watchUp;

    /**
     * Muchas pantallas de carro no se apagan ni avisan «pantalla encendida»: se duermen (suspensión profunda) con el
     * carro apagado. Al despertar, el reloj de pared saltó pero uptimeMillis no (no cuenta el tiempo dormido).
     */
    private final Runnable sleepWatch = new Runnable() { public void run() {
        long w = System.currentTimeMillis(), u = SystemClock.uptimeMillis();
        if (watchWall > 0 && (w - watchWall) - (u - watchUp) > 5 * 60000L && extrasOn()) carStarted("despertar");
        watchWall = w; watchUp = u;
        h.removeCallbacks(this);
        h.postDelayed(this, 20000);
    }};

    /** El carro arrancó: saluda cuando el clima ya cargó (o a los 30 s), una sola vez aunque lleguen varias señales. */
    private void carStarted(final String why) {
        if (!extrasOn()) return;
        final long t0 = System.currentTimeMillis();
        if (t0 - prefs.getLong("greet_last", 0) < greetGap()) { Extras.diag(prefs, "علامة " + why + " (اترحّب من قريب)"); return; }
        Extras.diag(prefs, "اتعرف إن العربية دوّرت: " + why);
        String whyAr = "arranque".equals(why) ? "الشاشة اشتغلت" : "pantalla".equals(why) ? "الشاشة نوّرت" : "gps".equals(why) ? "الـ GPS رجع بعد غياب"
            : "movimiento".equals(why) ? "العربية اتحركت بعد وقفة" : "rihla".equals(why) ? "رحلة جديدة بدأت" : "الشاشة صحيت من النوم";
        prefs.edit().putString("greet_why", whyAr + " · " + new java.text.SimpleDateFormat("dd/MM HH:mm", java.util.Locale.US).format(new Date(t0))).apply();
        android.util.Log.i("ElsadekVoz", "arranque detectado: " + why);
        try { refreshWeatherNow(); } catch (Throwable ignored) { }
        h.postDelayed(new Runnable() { public void run() {
            if (weatherNow != null || System.currentTimeMillis() - t0 > 30000) greet(false);
            else h.postDelayed(this, 2000);
        }}, 6000);
    }

    /** Saludo al encender el carro (Elsadek Car). force = botón «escuchar ahora». */
    private void greet(boolean force) {
        try {
            long now = System.currentTimeMillis();
            if (!force && (!prefs.getBoolean("greet_on", true) || now - prefs.getLong("greet_last", 0) < greetGap())) return;
            Calendar c = Calendar.getInstance();
            int hr = c.get(Calendar.HOUR_OF_DAY), mi = c.get(Calendar.MINUTE);
            String day = Extras.day(now);
            boolean firstToday = !day.equals(prefs.getString("greet_day", ""));
            prefs.edit().putLong("greet_last", now).putString("greet_day", day).apply();
            Voice.init(this);
            StringBuilder t = new StringBuilder();
            String name = prefs.getString("user_name", "").trim();
            t.append(hr >= 4 && hr < 12 ? "صباح الخير" : "مساء الخير").append(name.length() > 0 ? " يا " + name : "").append(". ");
            t.append(Voice.timeWords(hr, mi)).append(". ");
            if (firstToday || force) {
                String d = new java.text.SimpleDateFormat("EEEE d MMMM", new Locale("ar")).format(c.getTime());
                StringBuilder dd = new StringBuilder();
                for (char ch : d.toCharArray()) dd.append(ch >= '\u0660' && ch <= '\u0669' ? (char) ('0' + ch - '\u0660') : ch);
                t.append("النهارده ").append(dd);
                String hj = hijri(now);
                if (hj.length() > 0) t.append("، ").append(hj);
                t.append(". ");
            }
            if (weatherNow != null) {
                t.append("الجو ").append(Voice.sky(weatherNow.code)).append("، ودرجة الحرارة دلوقتي ").append(Math.round(weatherNow.temp));
                Weather.Day td = weatherNow.today();
                if (td != null) t.append("، والعظمى النهارده ").append(Math.round(td.hi));
                t.append(". ");
                if (td != null && td.rain >= 40) t.append("واحتمال مطر ").append(td.rain).append(" في المية، خلي بالك من الطريق. ");
                boolean fog = weatherNow.code == 45 || weatherNow.code == 48;
                for (Weather.Hour x : weatherNow.hours) if (x.code == 45 || x.code == 48) fog = true;
                if (fog) t.append("فيه شبورة، هدّي السرعة وشغّل الفوانيس. ");
            }
            double[] sp = prayerSpot();
            int[] n = Extras.nextPrayer(sp[0], sp[1], c);
            t.append("أذان ").append(Voice.PRAYER_AR[n[0]]).append(" ").append(Voice.clockWords(n[2] / 60, n[2] % 60))
             .append("، بعد ").append(Voice.durWords(n[1])).append(". ");
            if (oilOn()) {
                float left = oilNextKm() - odoKm();
                float warnLeft = prefs.getFloat("oil_interval_km", 5000) - oilWarnKm();
                if (left <= 0) t.append("معاد تغيير الزيت عدّى، ياريت تغيره قريب. ");
                else if (left < Math.max(500, warnLeft)) t.append("باقي ").append(Math.round(left)).append(" كيلو على تغيير الزيت. ");
            }
            if (firstToday || force) {
                java.util.ArrayList<String[]> docs = new java.util.ArrayList<String[]>();
                docs.add(new String[]{prefs.getString("doc_car", ""), "رخصة العربية"});
                docs.add(new String[]{prefs.getString("doc_driver", ""), "رخصة القيادة"});
                docs.add(new String[]{prefs.getString("doc_ins", ""), "تأمين العربية"});
                try {
                    org.json.JSONArray xa = new org.json.JSONArray(prefs.getString("docs_extra", "[]"));
                    for (int k = 0; k < xa.length(); k++) docs.add(new String[]{xa.getJSONObject(k).optString("d"), xa.getJSONObject(k).optString("n")});
                } catch (Throwable ignored) { }
                for (String[] dk : docs) {
                    int dl = daysTo(dk[0]);
                    if (dl == Integer.MAX_VALUE) continue;
                    if (dl < 0) t.append(dk[1]).append(" خلصت من ").append(-dl).append(" يوم، جددها. ");
                    else if (dl == 0) t.append(dk[1]).append(" بتخلص النهارده. ");
                    else if (dl <= 14) t.append(dk[1]).append(" بتخلص بعد ").append(dl).append(" يوم. ");
                }
                try {
                    org.json.JSONArray md = new org.json.JSONArray(prefs.getString("maint_due", "[]"));
                    for (int k = 0; k < md.length() && k < 3; k++) t.append(md.getString(k)).append(" ");
                } catch (Throwable ignored) { }
            }
            if (firstToday) {
                float yk = yesterdayKm();
                if (yk >= 1) t.append("امبارح مشيت ").append(Math.round(yk)).append(" كيلو. ");
                if (c.get(Calendar.DAY_OF_WEEK) == Calendar.FRIDAY) t.append("جمعة مباركة، متنساش سورة الكهف والصلاة على النبي. ");
            }
            if (hr >= 0 && hr < 5) t.append("الوقت متأخر، لو حسيت بنعاس اركن وريّح شوية. ");
            t.append("متنساش حزام الأمان.");
            Voice.say(t.toString());
            Extras.diag(prefs, "اترحّب" + (Voice.arabicOk() ? "" : " (مفيش صوت عربي!)") + (weatherNow == null ? " من غير طقس" : ""));
            android.util.Log.i("ElsadekVoz", t.toString());
            String dm = prefs.getString("dua_mode", "daily");
            if ("always".equals(dm) || ("daily".equals(dm) && (firstToday || force))) {
                if (Voice.hasAsset(this, "voice/dua_rukub.mp3")) Voice.play("voice/dua_rukub.mp3");
                else Voice.say(Voice.DUA_RUKUB);
            }
        } catch (Throwable e) { Guard.log("saludo: " + e); }
    }

    private void sayDuaSafar() {
        Voice.init(this);
        if (Voice.hasAsset(this, "voice/dua_safar.mp3")) Voice.play("voice/dua_safar.mp3");
        else Voice.say(Voice.DUA_SAFAR);
    }

    private float yesterdayKm() {
        String y = Extras.day(System.currentTimeMillis() - 86400000L);
        float km = 0;
        try {
            org.json.JSONArray a = new org.json.JSONArray(prefs.getString("trip_log", "[]"));
            for (int i = 0; i < a.length(); i++) { org.json.JSONObject o = a.getJSONObject(i); if (y.equals(o.optString("date"))) km += o.optDouble("km", 0); }
        } catch (Throwable ignored) { }
        return km;
    }

    private int overCount;
    private long speedWarnAt, fatigueWarnAt;
    private View speedWarnView;   // aviso de velocidad ligero (Elsadek Car)
    private int roadForce = -2;   // pruebas: -2 sin forzar, 0 ciudad, 1 vía rápida
    private final Runnable speedWarnHide = new Runnable() { public void run() {
        try { if (speedWarnView != null && speedWarnView.getParent() instanceof ViewGroup) ((ViewGroup) speedWarnView.getParent()).removeView(speedWarnView); }
        catch (Throwable ignored) { }
        speedWarnView = null;
    } };

    /**
     * Aviso de velocidad: límite de ciudad o de vía rápida (motorway/trunk de OpenStreetMap; su maxspeed si lo tiene).
     * Sin saber la vía (sin internet) se usa el de vía rápida. 3 lecturas seguidas por encima; se repite a los 60 s.
     */
    private int roadLast = -1;
    private long roadLastAt = -3600000L;

    private Location lastFixLoc;

    private void safetyStep(Location l) {
        int hwLim = prefs.getInt("speed_limit", 120), cityLim = prefs.getInt("speed_city", extrasOn() ? 80 : 60);
        float kmh = l.hasSpeed() ? l.getSpeed() * 3.6f : 0;
        // con la pieza conectada manda la velocidad de la computadora del carro: es la que marca el tablero
        if (Obd.connected && Obd.speed >= 0) kmh = Obd.speed;
        long now = SystemClock.elapsedRealtime();
        int road = (hwLim > 0 || cityLim > 0) && (l.getLatitude() != 0 || l.getLongitude() != 0) ? Roads.at(l.getLatitude(), l.getLongitude()) : -1;
        // من غير نت أو الخدمة واقعة: آخر نوع طريق اتعرف في آخر 10 دقايق، وإلا حد الطريق السريع
        if (road >= 0) { roadLast = road; roadLastAt = now; } else if (now - roadLastAt < 10 * 60000L) road = roadLast;
        if (roadForce >= -1) road = roadForce;   // pruebas: fuerza ciudad (0) o vía rápida (1)
        int lim = road < 0 ? hwLim : road == 0 ? cityLim : road > 1 ? road : hwLim;
        if (lim > 0 && kmh > lim) {
            if (++overCount >= 3 && now - speedWarnAt > 20000) {
                speedWarnAt = now;
                final int k = Math.round(kmh), lm = lim;
                runOnUiThread(new Runnable() { public void run() { speedWarn(k, lm); } });
                android.util.Log.i("ElsadekVoz", "velocidad " + k + " limite " + lm + " via " + road);
                Extras.diag(prefs, "تنبيه سرعة " + k + " (الحد " + lm + (road < 0 ? "، نوع الطريق مش معروف" : road == 0 ? "، جوه البلد" : "") + ")");
            }
        } else if (lim == 0 || kmh < lim - 5) overCount = 0;
        if (prefs.getBoolean("fatigue_on", true) && Extras.tripMin(prefs) >= 120 && now - fatigueWarnAt > 60 * 60000L && kmh > 20) {
            fatigueWarnAt = now;
            Voice.init(this);
            Voice.say("بقالك " + Voice.durWords((int) Extras.tripMin(prefs)) + " سايق من غير راحة. ياريت تقف في أقرب استراحة وتريّح عشر دقايق.");
        }
    }

    /**
     * Aviso de velocidad ligero: solo el número y el límite, nada de voz ni diálogos.
     * Se dibuja encima de la pantalla y se quita solo a los 3,5 s; no toca el resto de la vista.
     */
    private void speedWarn(int kmh, int lim) {
        try {
            ViewGroup root = (ViewGroup) findViewById(android.R.id.content);
            if (root == null) return;
            if (speedWarnView != null) root.removeView(speedWarnView);
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.HORIZONTAL);
            card.setGravity(Gravity.CENTER_VERTICAL);
            GradientDrawable g = new GradientDrawable();
            g.setCornerRadius(16 * s);
            g.setColor(LIGHT ? 0xF2FFFFFF : 0xE60B1330);
            g.setStroke(Math.max(2, (int) (2 * s)), 0xFFFF3B30);
            card.setBackground(g);
            card.setPadding((int) (18 * s), (int) (6 * s), (int) (14 * s), (int) (10 * s));
            TextView sp = tv(String.valueOf(kmh), 34, LIGHT ? 0xFF05070C : 0xFFFFFFFF, true);
            sp.setGravity(Gravity.CENTER);
            card.addView(sp);
            // el límite, en un círculo rojo como el de las señales
            TextView lm = tv(String.valueOf(lim), 17, 0xFFFFFFFF, true);
            lm.setGravity(Gravity.CENTER);
            GradientDrawable ring = new GradientDrawable();
            ring.setShape(GradientDrawable.OVAL);
            ring.setColor(0xFFFF3B30);
            ring.setStroke(Math.max(2, (int) (2.5f * s)), 0xFFFFFFFF);
            lm.setBackground(ring);
            int d = (int) (40 * s);
            LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(d, d);
            lp2.leftMargin = (int) (12 * s);
            card.addView(lm, lp2);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
            lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
            lp.topMargin = (int) (56 * s);
            root.addView(card, lp);
            if (android.os.Build.VERSION.SDK_INT >= 21) card.setElevation(10 * s);
            speedWarnView = card;
            root.removeCallbacks(speedWarnHide);
            root.postDelayed(speedWarnHide, 3600);
        } catch (Throwable ignored) { }
    }

    /** Horario de oración y viaje: encendidos por defecto en Elsadek Car (R.bool.extras_on), apagados en StradaOS. */
    private boolean extrasOn() {
        return prefs.getBoolean("extras_on", getResources().getBoolean(R.bool.extras_on));
    }

    // ── Elsadek Car: la barra de arriba en cajas 3D (como las de rpm y aceite, pero más bajitas y largas) ──
    static final int TOP_DATE = 0xFF8E6BFF, TOP_TRIP = 0xFF39D98A, TOP_PRAY = 0xFFFFC23D, TOP_WEATHER = 0xFF2FC8FF, TOP_OBD = 0xFFFF8A3D;

    /** Caja en relieve con un color: sombra, canto, cara azul marino teñida del color, brillo arriba y borde de color. */
    private Drawable chip3d(int accent, float rad) {
        if (LIGHT) return chip3dDay(accent, rad);
        GradientDrawable shadow = new GradientDrawable();
        shadow.setColor(0x99000000);
        shadow.setCornerRadius(rad);
        GradientDrawable edge = new GradientDrawable();
        edge.setColor(CyberDash.mixc(0xFF050A1A, accent, 0.25f));
        edge.setCornerRadius(rad);
        GradientDrawable body = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            new int[]{CyberDash.mixc(0xFF1A2752, accent, 0.38f), CyberDash.mixc(0xFF0B1330, accent, 0.12f)});
        body.setCornerRadius(rad);
        body.setStroke(Math.max(1, (int) (1.4f * s)), (accent & 0x00FFFFFF) | 0xC8000000);
        GradientDrawable gloss = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x40FFFFFF, 0x00FFFFFF});
        gloss.setCornerRadius(rad * 0.8f);
        android.graphics.drawable.LayerDrawable ld = new android.graphics.drawable.LayerDrawable(new Drawable[]{shadow, edge, body, gloss});
        int d = (int) (3 * s), e = (int) (2 * s);
        ld.setLayerInset(0, e, d + e, e, 0);
        ld.setLayerInset(1, 0, d, 0, e);
        ld.setLayerInset(2, 0, 0, 0, d + e);
        ld.setLayerInset(3, (int) (3 * s), (int) (1.5f * s), (int) (3 * s), (int) ((d + e) * 2.6f));
        return ld;
    }

    /** De día: caja clara (blanco con un toque del color), canto y borde del color más oscuro, para leerse al sol. */
    private Drawable chip3dDay(int accent, float rad) {
        int dark = CyberDash.mixc(accent, 0xFF000000, 0.35f);
        GradientDrawable shadow = new GradientDrawable();
        shadow.setColor(0x40000000);
        shadow.setCornerRadius(rad);
        GradientDrawable edge = new GradientDrawable();
        edge.setColor(CyberDash.mixc(0xFFB8C2D4, dark, 0.45f));
        edge.setCornerRadius(rad);
        GradientDrawable body = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            new int[]{CyberDash.mixc(0xFFFFFFFF, accent, 0.16f), CyberDash.mixc(0xFFE9EEF5, accent, 0.10f)});
        body.setCornerRadius(rad);
        body.setStroke(Math.max(1, (int) (1.8f * s)), dark);
        GradientDrawable gloss = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x99FFFFFF, 0x00FFFFFF});
        gloss.setCornerRadius(rad * 0.8f);
        android.graphics.drawable.LayerDrawable ld = new android.graphics.drawable.LayerDrawable(new Drawable[]{shadow, edge, body, gloss});
        int d = (int) (3 * s), e = (int) (2 * s);
        ld.setLayerInset(0, e, d + e, e, 0);
        ld.setLayerInset(1, 0, d, 0, e);
        ld.setLayerInset(2, 0, 0, 0, d + e);
        ld.setLayerInset(3, (int) (3 * s), (int) (1.5f * s), (int) (3 * s), (int) ((d + e) * 2.6f));
        return ld;
    }

    /** Texto de una caja de arriba: letra grande y blanca con sombrita, ícono del color de la caja. */
    private void chipText(TextView t, String ic, int accent) {
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, 15.5f * s);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setTextColor(LIGHT ? 0xFF05070C : Color.WHITE);
        if (LIGHT) t.setShadowLayer(0, 0, 0, 0); else t.setShadowLayer(3 * s, 0, 1.2f * s, 0xAA000000);
        t.setSingleLine(false);   // fecha + hijri y oración + cuánto falta van en dos renglones
        t.setMaxLines(2);
        t.setEllipsize(null);
        t.setLineSpacing(0, 0.92f);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setBackground(chip3d(accent, 12 * s));
        t.setPadding((int) (10 * s), (int) (5 * s), (int) (14 * s), (int) (10 * s));
        if (ic != null) {
            android.graphics.drawable.BitmapDrawable di = new android.graphics.drawable.BitmapDrawable(getResources(), asset("ic/" + ic + ".png"));
            di.setBounds(0, 0, (int) (21 * s), (int) (21 * s));
            di.setColorFilter(LIGHT ? CyberDash.mixc(accent, 0xFF000000, 0.35f) : accent, android.graphics.PorterDuff.Mode.SRC_IN);
            t.setCompoundDrawables(di, null, null, null);
            t.setCompoundDrawablePadding((int) (8 * s));
        }
    }

    /** Dos renglones en una caja: arriba grande, abajo más chico y claro. */
    private CharSequence twoLines(String a, String b) {
        if (b == null || b.length() == 0) return a;
        android.text.SpannableString sp = new android.text.SpannableString(a + "\n" + b);
        int st = a.length() + 1;
        sp.setSpan(new android.text.style.RelativeSizeSpan(0.78f), st, sp.length(), 0);
        sp.setSpan(new android.text.style.ForegroundColorSpan(LIGHT ? 0xFF2E3748 : 0xFFCFDCFF), st, sp.length(), 0);
        sp.setSpan(new android.text.style.StyleSpan(Typeface.NORMAL), st, sp.length(), 0);
        return sp;
    }

    private TextView topPill(String ic, int accent) {
        TextView t = topPill(ic);
        if (extrasOn()) chipText(t, "nights_stay".equals(ic) ? "mosque" : ic, accent);
        return t;
    }

    private TextView topPill(String ic) {
        TextView t = tv("", 13, TEXT, true);
        t.setBackground(round(CIRCLE, 12));
        t.setPadding((int) (10 * s), (int) (4 * s), (int) (12 * s), (int) (4 * s));
        android.graphics.drawable.BitmapDrawable di = new android.graphics.drawable.BitmapDrawable(getResources(), asset("ic/" + ic + ".png"));
        di.setBounds(0, 0, (int) (14 * s), (int) (14 * s));
        di.setColorFilter(RED, android.graphics.PorterDuff.Mode.SRC_IN);
        t.setCompoundDrawables(di, null, null, null);
        t.setCompoundDrawablePadding((int) (6 * s));
        t.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { showPrayerTrip(); } });
        return t;
    }

    private double[] prayerSpot() {
        float la = prefs.getFloat("sun_lat", Float.NaN), lo = prefs.getFloat("sun_lon", Float.NaN);
        if (Float.isNaN(la) || Float.isNaN(lo)) return new double[]{Extras.CAIRO_LAT, Extras.CAIRO_LON, 0};
        return new double[]{la, lo, 1};
    }

    private String clockText(int minOfDay) {
        Calendar c = Calendar.getInstance();
        c.set(Calendar.HOUR_OF_DAY, minOfDay / 60);
        c.set(Calendar.MINUTE, minOfDay % 60);
        String fmt = prefs.getString("clock", "auto");
        boolean h24 = "24".equals(fmt) || ("auto".equals(fmt) && android.text.format.DateFormat.is24HourFormat(this));
        return I18n.sdf(h24 ? "HH:mm" : "h:mm a").format(c.getTime());
    }

    private String durText(long min) {
        if (min < 60) return I18n.f("%d min", (int) min);
        return I18n.f("%d h %d min", (int) (min / 60), (int) (min % 60));
    }

    private String tripText(float km, long min) {
        return String.format(I18n.num, "%.1f", toUnit(km)) + " " + I18n.t(unit()) + " · " + durText(min);
    }

    private void updateExtras() {
        if (prayerTv == null && tripTv == null) { updateOdoPanel(); return; }
        try {
            Extras.tripRollover(prefs, System.currentTimeMillis());
            if (extrasOn()) Extras.sync(this, prefs, getString(R.string.sync_db));
            if (prayerTv != null) {
                double[] sp = prayerSpot();
                Calendar nowP = Calendar.getInstance();
                int[] n = Extras.nextPrayer(sp[0], sp[1], nowP);
                // يوم الجمعة صلاة الظهر اسمها «الجمعة»
                String pname = Extras.prayerName(n[0], nowP);
                if (extrasOn() && !vertical)
                    prayerTv.setText(twoLines(pname + " " + clockText(n[2]), I18n.f("en %s", durText(n[1]))));
                else prayerTv.setText(pname + " " + clockText(n[2])
                    + (vertical ? "" : " · " + I18n.f("en %s", durText(n[1]))));
            }
            updateOdoPanel();
            if (tripTv != null) {
                float km = Extras.tripKm(prefs);
                tripTv.setText(km < 0.05f ? I18n.t("Sin viaje") : tripText(km, Extras.tripMin(prefs)));
            }
        } catch (Throwable e) { Guard.log("extras: " + e); }
    }

    /** Ventana con el horario de oración de hoy y el resumen del viaje. */
    private void showPrayerTrip() {
        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.VERTICAL);
        v.setPadding((int) (20 * s), (int) (6 * s), (int) (20 * s), (int) (6 * s));
        double[] sp = prayerSpot();
        Calendar now = Calendar.getInstance();
        int[] t = Extras.prayerTimes(sp[0], sp[1], now);
        int[] n = Extras.nextPrayer(sp[0], sp[1], now);
        int cur = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);
        for (int i = 0; i < 6; i++) {
            boolean next = i == n[0] && n[2] == t[i] && t[i] > cur;
            LinearLayout r = new LinearLayout(this);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setPadding((int) (14 * s), (int) (8 * s), (int) (14 * s), (int) (8 * s));
            if (next) r.setBackground(round(RED, 10));
            int col = next ? Color.WHITE : (i == 1 ? MUTED : TEXT);
            TextView a = tv(Extras.prayerName(i, now), 17, col, true);
            TextView b = tv(t[i] < 0 ? "--" : clockText(t[i]), 17, col, true);
            // en árabe el nombre va a la derecha y la hora a la izquierda
            boolean rtl = "ar".equals(I18n.lang);
            a.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            if (rtl) { r.addView(b); r.addView(a, new LinearLayout.LayoutParams(0, -2, 1)); }
            else { r.addView(a, new LinearLayout.LayoutParams(0, -2, 1)); r.addView(b); }
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
            rlp.bottomMargin = (int) (4 * s);
            v.addView(r, rlp);
        }
        TextView note = tv(sp[2] > 0 ? "Calculado sin internet con tu ubicación (método egipcio)"
            : "Aún sin ubicación GPS: calculado para El Cairo", 12, MUTED, false);
        note.setSingleLine(false);
        note.setPadding(0, (int) (6 * s), 0, (int) (14 * s));
        v.addView(note);

        TextView th = tv("Resumen del viaje", 17, TEXT, true);
        th.setPadding(0, (int) (4 * s), 0, (int) (8 * s));
        v.addView(th);
        float km = Extras.tripKm(prefs);
        v.addView(extrasRow("Viaje actual", km < 0.05f ? I18n.t("Sin viaje") : tripText(km, Extras.tripMin(prefs))));
        float lkm = prefs.getFloat("last_trip_m", 0) / 1000f;
        v.addView(extrasRow("Último viaje", lkm <= 0 ? I18n.t("Todavía no hay viajes") : tripText(lkm, prefs.getLong("last_trip_s", 0) / 60)));
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.addView(v);
        new TB(this, dlg()).setTitle("Horario de oración").setView(sv)
            .setNeutralButton("Dua del viaje", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) { sayDuaSafar(); } })
            .setPositiveButton("Cerrar", null).show();
    }

    private View extrasRow(String label, String value) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding((int) (14 * s), (int) (8 * s), (int) (14 * s), (int) (8 * s));
        r.setBackground(round(INNER, 10));
        TextView a = tv(label, 15, SOFT, false), b = tv(value, 15, TEXT, true);
        boolean rtl = "ar".equals(I18n.lang);
        a.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        if (rtl) { r.addView(b); r.addView(a, new LinearLayout.LayoutParams(0, -2, 1)); }
        else { r.addView(a, new LinearLayout.LayoutParams(0, -2, 1)); r.addView(b); }
        LinearLayout box = new LinearLayout(this);
        box.setPadding(0, 0, 0, (int) (6 * s));
        box.addView(r, new LinearLayout.LayoutParams(-1, -2));
        return box;
    }

    private final LocationListener gpsListener = new LocationListener() {
        public void onLocationChanged(Location l) {
            lastFix = SystemClock.elapsedRealtime();
            lastFixAny = lastFix;
            setGps(true, l.hasSpeed() ? l.getSpeed() * 3.6f : 0);
            feedMap(l);
            sunSpot(l.getLatitude(), l.getLongitude());
        }
        public void onStatusChanged(String p, int st, Bundle e) { }
        public void onProviderEnabled(String p) { }
        public void onProviderDisabled(String p) { setGps(false, 0); }
    };

    /** Ubicación por red (WiFi/datos): solo para ubicar el mapa mientras llega el GPS. */
    private final LocationListener netListener = new LocationListener() {
        public void onLocationChanged(Location l) { if (lastFix == 0) feedMap(l); }
        public void onStatusChanged(String p, int st, Bundle e) { }
        public void onProviderEnabled(String p) { }
        public void onProviderDisabled(String p) { }
    };

    private void startGps() {
        if (gpsStartAt == 0) gpsStartAt = SystemClock.elapsedRealtime();
        try {
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000, 0, gpsListener);
            try { lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 10000, 0, netListener); } catch (Throwable ignored) { }
        } catch (Exception e) {
            setGps(false, 0);
        }
    }

    private void stopGps() {
        try { lm.removeUpdates(gpsListener); } catch (Exception ignored) { }
        try { lm.removeUpdates(netListener); } catch (Exception ignored) { }
    }

    private float lastKmh;
    private boolean lastOk;

    private void setGps(boolean ok, float kmh) {
        lastKmh = kmh;
        lastOk = ok;
        if (idleView != null) {
            float iv = speedFix(useMph() ? kmh * 0.621371f : kmh);
            if (idleSpeedTv != null) idleSpeedTv.setText(ok ? String.valueOf(Math.round(kmh < 2 ? 0 : iv)) : "--");
            if (idleGauge != null) idleGauge.setSpeed(kmh < 2 ? 0 : iv, ok);
        }
        if (speedTv == null) return;
        if (!ok) lastFix = 0;
        float v = speedFix(useMph() ? kmh * 0.621371f : kmh);
        speedTv.setText(ok ? String.valueOf(Math.round(kmh < 2 ? 0 : v)) : "--");
        if (appsSpd != null) appsSpd.setText(speedTv.getText());
        if (panelGauge != null) panelGauge.setSpeed(kmh < 2 ? 0 : v, ok);
        if (carGauge != null) carGauge.setSpeed(kmh < 2 ? 0 : v, ok);
        if (cyberDash != null && !(Obd.connected && Obd.speed >= 0) && SystemClock.elapsedRealtime() >= cyberDemoUntil) {
            cyberDash.setSpeed(kmh < 2 ? 0 : v, ok);
            cyberDash.setSpeedFromObd(false);
        }
        if (videoCard != null) videoCard.setSpeed(SystemClock.elapsedRealtime() < videoTestUntil ? videoTestKmh : ok ? kmh : 0, prefs.getInt("video_limit", 15), "pause".equals(prefs.getString("video_moving", "audio")));
        if (mapGauge != null) mapGauge.setSpeed(kmh < 2 ? 0 : v, ok);
        if (topSpeedTv != null) topSpeedTv.setText((ok ? String.valueOf(Math.round(kmh < 2 ? 0 : v)) : "--") + " " + (useMph() ? "mph" : "km/h"));
        int gs = ok ? 0 : gpsState();
        gpsTv.setText(ok ? "GPS" : I18n.t(gs == 1 ? "Sin permiso" : gs == 2 ? "GPS apagado" : "Buscando GPS"));
        gpsDot.setBackground(round(ok ? 0xFF3DDC84 : MUTED, 4));
        updateMapTag();
    }

    private View.OnClickListener mediaClick(final int code) {
        return new View.OnClickListener() {
            public void onClick(View v) {
                int which = code == KeyEvent.KEYCODE_MEDIA_NEXT ? 1 : code == KeyEvent.KEYCODE_MEDIA_PREVIOUS ? -1 : 0;
                boolean done = false;
                if (NetRadio.current != null && curTitle == null || NetRadio.current != null && NetRadio.current.name.equals(curTitle)) {
                    // radio por internet: ▶/⏸ la detiene o la vuelve a poner; ⏮⏭ cambian de favorita
                    if (which == 0) { if (NetRadio.state == 2 || NetRadio.state == 1) NetRadio.pause(Main.this); else NetRadio.play(Main.this, NetRadio.current); }
                    else NetRadio.step(Main.this, which);
                    return;
                }

                if (mediaWatcher != null && "ms".equals(curOrigin)) {
                    try { done = mediaWatcher.command(which); } catch (Throwable ignored) { }
                }
                if (!done && which == 0) done = startMusicApp();
                if (!done && !sendBtCommand(code)) sendMediaKey(code);
                h.postDelayed(new Runnable() { public void run() { updatePlayIcon(); } }, 600);
            }
        };
    }

    /**
     * ▶ sin nada sonando ni ninguna app de música activa (Android 5+, issue #2): le pide reproducir a la app de música
     * preferida con su receptor de teclas multimedia y, si en 2,5 s no suena nada, la abre. En Android 4 no se usa:
     * ahí ▶ es lo que pasa el sonido de la radio al Bluetooth.
     */
    private boolean startMusicApp() {
        if (SDK < 21 || "Bluetooth".equals(curSource) || "Android Auto".equals(curSource)) return false;
        if (mediaWatcher != null && mediaWatcher.hasSession()) return false;
        final AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
        if (am.isMusicActive()) return false;
        String saved = prefs.getString("music_app", null);
        ComponentName cn = saved != null ? ComponentName.unflattenFromString(saved) : null;
        final String pkg = cn != null ? cn.getPackageName() : firstInstalled(MUSIC_PKGS);
        if (pkg == null) return false;
        long t = SystemClock.uptimeMillis();
        for (int a : new int[]{KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP}) {
            Intent i = new Intent(Intent.ACTION_MEDIA_BUTTON);
            i.setPackage(pkg);
            i.putExtra(Intent.EXTRA_KEY_EVENT, new KeyEvent(t, t, a, KeyEvent.KEYCODE_MEDIA_PLAY, 0));
            try { sendBroadcast(i); } catch (Throwable ignored) { }
        }
        h.postDelayed(new Runnable() { public void run() {
            if (am.isMusicActive()) return;
            if (!launchSaved("music_app")) launchPkg(pkg);
        }}, 2500);
        return true;
    }

    /** Si suena Bluetooth, controla directamente la app Bluetooth de fábrica (com.clw.btmusic). */
    private boolean sendBtCommand(int code) {
        if (!"Bluetooth".equals(curSource)) return false;
        if (bt != null && bt.command(code == KeyEvent.KEYCODE_MEDIA_NEXT ? 1 : code == KeyEvent.KEYCODE_MEDIA_PREVIOUS ? -1 : 0)) {
            h.postDelayed(new Runnable() { public void run() { if (bt != null) bt.refresh(); } }, 700);
            return true;
        }
        if (!clwBt) return false; // sin la app de Clinkway (issue #30)
        String a = code == KeyEvent.KEYCODE_MEDIA_NEXT ? "com.clw.btmusic.next"
                : code == KeyEvent.KEYCODE_MEDIA_PREVIOUS ? "com.clw.btmusic.previous" : "com.clw.btmusic.togglepause";
        try {
            Intent i = new Intent(a);
            i.setClassName("com.clw.btmusic", "com.clw.btmusic.BTPlaybackService");
            return startService(i) != null;
        } catch (Throwable e) {
            return false;
        }
    }

    private void sendMediaKey(int code) {
        long t = SystemClock.uptimeMillis();
        KeyEvent down = new KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0);
        KeyEvent up = new KeyEvent(t, t, KeyEvent.ACTION_UP, code, 0);
        AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
        try {
            java.lang.reflect.Method m = AudioManager.class.getMethod("dispatchMediaKeyEvent", KeyEvent.class);
            m.invoke(am, down);
            m.invoke(am, up);
            return;
        } catch (Throwable ignored) { }
        Intent i1 = new Intent(Intent.ACTION_MEDIA_BUTTON);
        i1.putExtra(Intent.EXTRA_KEY_EVENT, down);
        sendOrderedBroadcast(i1, null);
        Intent i2 = new Intent(Intent.ACTION_MEDIA_BUTTON);
        i2.putExtra(Intent.EXTRA_KEY_EVENT, up);
        sendOrderedBroadcast(i2, null);
    }

    private void updatePlayIcon() {
        if (playIc == null) return;
        AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
        boolean on = playingState != null ? playingState : am.isMusicActive();
        playIc.setImageBitmap(asset(on ? "ic/pause.png" : "ic/play_arrow.png"));
    }

    // ───────────────────────── pista en reproducción ─────────────────────────

    private void showTrack(NowPlaying.Track t) {
        long now = SystemClock.elapsedRealtime();
        boolean hasContent = t.title != null || t.artist != null;
        // Un aviso sin pista de otra fuente (p. ej. el sistema cuando entra la cámara de reversa)
        // no debe borrar ni pausar lo que muestra la fuente actual.
        if (curOrigin != null && !curOrigin.equals(t.origin) && !hasContent) return;
        // Con Android Auto conectado el celular manda la misma canción también por Bluetooth (AVRCP), a cada segundo
        // y a veces sin título (solo tiempo o estado). Mientras Android Auto sea la fuente, Bluetooth solo aporta
        // tiempo y estado: nunca cambia la etiqueta ni borra la pista. Antes esos avisos sin título ponían
        // «Bluetooth» y la notificación de Open Headunit volvía a poner «Android Auto»: la etiqueta titilaba.
        // Al quitar el cable, la canción de Bluetooth (cada 2 s) puede llegar antes que checkAaGone: antes cambiaba la
        // etiqueta a «Bluetooth» y la carátula de Android Auto se quedaba (Andrés, 16 nov.). Primero se hace la
        // desconexión completa (carátula fuera, registro, app Bluetooth) y después sigue lo de Bluetooth.
        if ("bt".equals(t.origin) && "Android Auto".equals(curSource) && !"rcc".equals(curOrigin) && !aaRunning())
            checkAaGone(false);
        boolean aaOwns = "rcc".equals(curOrigin) || ("Android Auto".equals(curSource) && aaRunning());
        // La canción vino de la notificación de Open Headunit (celular solo por cable, sin Bluetooth): lo que mande
        // Bluetooth con otro título es de otro celular o lo que la app Bluetooth recordaba. No lo reemplaza.
        // Excepción: Android Auto en pausa y el Bluetooth sí está sonando otra cosa.
        if ("aa".equals(curOrigin) && "bt".equals(t.origin) && aaRunning()
                && (t.clear || (t.title != null && !sameTitle(t.title, NotifArt.lastTitle)
                    && !textsMatch(NotifArt.lastTexts, t.title)))) {
            boolean aaPaused = Boolean.FALSE.equals(NotifArt.lastPlaying) || now - NotifArt.lastAt > 60000;
            if (t.clear || !aaPaused || !Boolean.TRUE.equals(t.playing)) return;
        }
        if (aaOwns && "bt".equals(t.origin)) {
            if (t.clear) return;
            if (t.polled && Boolean.FALSE.equals(t.playing)) t.playing = null; // estado local del servicio, no el real
            if (t.title == null || sameTitle(t.title, curTitle)) {
                t.title = null;
                t.source = null;
                t.artist = null;
                hasContent = false;
            } else if ("Android Auto".equals(curSource)) {
                // Canción nueva: la notificación de Open Headunit suele llegar un instante después.
                // Se mantiene «Android Auto» unos segundos; si no llega, pasa a Bluetooth.
                t.source = null;
                aaWaitTitle = t.title;
                h.removeCallbacks(aaWait);
                h.postDelayed(aaWait, 5000);
            }
        }
        if (hasContent && !t.clear) curOrigin = t.origin;
        if (t.clear) {
            curOrigin = null;
            curTitle = curArtist = curSource = null;
            curArt = null;
            durMs = -1;
            posKnown = false;
            playingState = false;
            renderTrack();
            return;
        }
        boolean newTrack = t.title != null && !t.title.equals(curTitle);
        if (newTrack) {
            posBaseMs = 0;
            posBaseAt = now;
            posKnown = true;
            durMs = -1;
            if (!t.artSet) curArt = null;
            // ¿La notificación de Open Headunit ya trae la carátula de esta canción?
            if (!t.artSet && NotifArt.lastArt != null && textsMatch(NotifArt.lastTexts, t.title) && aaRunning()) {
                curArt = NotifArt.lastArt;
                t.source = "Android Auto";
                aaWaitTitle = null;
                h.removeCallbacks(aaWait);
            }
        }
        if (t.title != null) curTitle = t.title;
        if (t.artist != null) curArtist = t.artist;
        if (t.source != null) curSource = t.source;
        if (t.durationMs > 0) durMs = t.durationMs;
        if (t.artSet) curArt = t.art;
        long pos = currentPos();
        if (t.positionMs >= 0) { pos = t.positionMs; posKnown = true; }
        if (t.playing != null) {
            playingState = t.playing;
        }
        posBaseMs = pos;
        posBaseAt = now;
        renderTrack();
    }

    /** Misma canción aunque una fuente la mande recortada o con otras mayúsculas. */
    private static boolean sameTitle(String a, String b) {
        if (a == null || b == null) return false;
        String x = a.trim().toLowerCase(ES), y = b.trim().toLowerCase(ES);
        if (x.equals(y)) return true;
        return Math.min(x.length(), y.length()) > 8 && (x.startsWith(y) || y.startsWith(x));
    }

    /**
     * Android Auto sigue conectado: Open Headunit corriendo y, además, el celular conectado por USB en modo
     * Android Auto (o, si nunca se vio por USB, p. ej. inalámbrico, una notificación de Open Headunit reciente).
     * Open Headunit sigue corriendo después de quitar el cable, así que el proceso solo no basta.
     * Se revisa cada 3 s como máximo.
     */
    private boolean aaRunning() {
        long now = SystemClock.elapsedRealtime();
        if (now - aaCheckedAt > 3000) {
            aaCheckedAt = now;
            boolean alive = processRunning(PKG_HUR);
            if (alive) {
                int usb = aaUsbState();
                if (usb == 1) aaUsbSeen = true;
                else if (usb == 0) alive = !aaUsbSeen && NotifArt.lastAt > 0 && now - NotifArt.lastAt < 15000;
            }
            aaRunningCached = alive;
        }
        return aaRunningCached;
    }

    /** 1 = hay un celular por USB en modo Android Auto (accesorio de Google), 0 = no hay, -1 = no se puede saber. */
    private int aaUsbState() {
        try {
            android.hardware.usb.UsbManager um = (android.hardware.usb.UsbManager) getSystemService(USB_SERVICE);
            if (um == null) return -1;
            java.util.HashMap<String, android.hardware.usb.UsbDevice> list = um.getDeviceList();
            if (list == null) return -1;
            for (android.hardware.usb.UsbDevice d : list.values())
                if (d.getVendorId() == 0x18D1 && d.getProductId() >= 0x2D00 && d.getProductId() <= 0x2D05) return 1;
            return 0;
        } catch (Throwable e) {
            return -1;
        }
    }
    private boolean aaUsbSeen;

    /**
     * Si Android Auto tenía la canción y se desconectó (se quitó el cable), la fuente pasa a Bluetooth y, si está
     * activado, abre un instante la app de música Bluetooth para que el sonido vuelva al Bluetooth.
     */
    private void checkAaGone(boolean now) {
        if (!"Android Auto".equals(curSource) || "rcc".equals(curOrigin)) return;
        if (now) aaCheckedAt = 0;
        if (aaRunning()) return;
        BtBridge.log("Android Auto se desconectó");
        aaWaitTitle = null;
        h.removeCallbacks(aaWait);
        if ("aa".equals(curOrigin)) {
            // La canción solo venía por Android Auto: se borra y entra lo que tenga Bluetooth (si hay).
            curOrigin = null;
            curTitle = curArtist = curSource = null;
            durMs = -1;
            posKnown = false;
            playingState = false;
        } else curSource = "Bluetooth";
        curArt = null;
        renderTrack();
        if (bt != null && bt.isConnected()) bt.refresh();
        if (prefs.getBoolean("aa_off_bt", true) && (clwBt || btMusicApp() != null)) {
            btRouted = false;
            openBtAudioApp(false);
        }
    }

    private final BroadcastReceiver usbOffReceiver = new BroadcastReceiver() {
        public void onReceive(Context c, Intent i) {
            h.postDelayed(new Runnable() { public void run() { checkAaGone(true); } }, 1500);
        }
    };
    private long aaCheckedAt;
    private boolean aaRunningCached;
    private String aaWaitTitle;

    /** Si la canción nueva no llegó por la notificación de Android Auto, la fuente pasa a Bluetooth. */
    private final Runnable aaWait = new Runnable() {
        public void run() {
            String w = aaWaitTitle;
            aaWaitTitle = null;
            if (w == null || !"Android Auto".equals(curSource) || !sameTitle(w, curTitle)) return;
            curSource = "Bluetooth";
            curArt = null;
            renderTrack();
        }
    };

    private static boolean textsMatch(java.util.List<String> texts, String title) {
        if (texts == null || title == null) return false;
        String tt = title.trim().toLowerCase(ES);
        for (String s : texts) {
            if (s == null) continue;
            String x = s.trim().toLowerCase(ES);
            if (x.equals(tt) || (tt.length() > 3 && x.contains(tt))) return true;
        }
        return false;
    }

    /**
     * Notificación de Open Headunit. Si es la canción que ya se muestra, pone la carátula (y «Android Auto»).
     * Si es otra canción y Android Auto está conectado, la notificación pasa a ser la fuente: es el caso del
     * celular conectado solo por cable, sin Bluetooth, donde el título nunca llega por Bluetooth.
     */
    private void applyAaNotif(Bitmap art, java.util.List<String> texts) {
        long now = SystemClock.elapsedRealtime();
        String nt = NotifArt.lastTitle;
        boolean fresh = nt != null && NotifArt.lastAt > 0 && now - NotifArt.lastAt < 15000;
        boolean match = curTitle != null && (sameTitle(nt, curTitle) || textsMatch(texts, curTitle));
        if (!match) {
            if (!fresh || "rcc".equals(curOrigin) || "ms".equals(curOrigin) || !aaRunning()) return;
            BtBridge.log("Android Auto: " + nt);
            curOrigin = "aa";
            curTitle = nt;
            curArtist = NotifArt.lastArtist;
            curSource = "Android Auto";
            curArt = art;
            durMs = NotifArt.lastDurMs > 0 ? NotifArt.lastDurMs : -1;
            posBaseMs = Math.max(0, NotifArt.lastPosMs);
            posBaseAt = now;
            posKnown = NotifArt.lastPosMs >= 0;
            if (NotifArt.lastPlaying != null) playingState = NotifArt.lastPlaying;
            aaWaitTitle = null;
            h.removeCallbacks(aaWait);
            renderTrack();
            return;
        }
        boolean own = "aa".equals(curOrigin);
        if (art == null && !own) return;
        // Al quitar el cable Open Headunit manda una última notificación: sin Android Auto no se pone su carátula.
        if (!aaRunning()) return;
        if (aaWaitTitle != null && sameTitle(aaWaitTitle, curTitle)) { aaWaitTitle = null; h.removeCallbacks(aaWait); }
        if (art != null) curArt = art;
        curSource = "Android Auto";
        if (own && fresh) {
            // Sin Bluetooth, el tiempo y el estado también salen de la notificación.
            if (curArtist == null && NotifArt.lastArtist != null) curArtist = NotifArt.lastArtist;
            if (NotifArt.lastDurMs > 0) durMs = NotifArt.lastDurMs;
            if (NotifArt.lastPosMs >= 0) { posBaseMs = NotifArt.lastPosMs; posBaseAt = now; posKnown = true; }
            if (NotifArt.lastPlaying != null) playingState = NotifArt.lastPlaying;
        }
        renderTrack();
    }

    private void showPlayerDiag() {
        String msg = "Fuente: " + (curOrigin != null ? curOrigin : "—") + " / " + (curSource != null ? curSource : "—")
                + "\nPista: " + curTitle + " — " + curArtist
                + "\nCarátula: " + (curArt != null ? curArt.getWidth() + "x" + curArt.getHeight() : "no")
                + "\n\nLector de notificaciones (accesibilidad): " + (NotifArt.running ? "ACTIVO" : "apagado")
                + "\nÚltima notificación de Open Headunit: " + (NotifArt.lastAt == 0 ? "ninguna"
                    : ((SystemClock.elapsedRealtime() - NotifArt.lastAt) / 1000) + " s, carátula "
                    + (NotifArt.lastArt != null ? "sí" : "no") + ", textos " + NotifArt.lastTexts
                    + "\n  leída: «" + NotifArt.lastTitle + "» — " + NotifArt.lastArtist
                    + " · " + (NotifArt.lastPosMs / 1000) + "/" + (NotifArt.lastDurMs / 1000) + " s · "
                    + (NotifArt.lastPlaying == null ? "estado ?" : NotifArt.lastPlaying ? "sonando" : "en pausa"))
                + "\nOpen Headunit corriendo: " + (processRunning(PKG_HUR) ? "sí" : "no")
                + " · celular por USB en modo Android Auto: " + (aaUsbState() == 1 ? "sí" : aaUsbState() == 0 ? "no" : "no se sabe")
                + "\nAndroid Auto conectado (para StradaOS): " + (aaRunning() ? "sí" : "no")
                + "\nApp Bluetooth conectada: " + (bt != null && bt.isConnected() ? "sí" : "no")
                + "\nAudio Bluetooth automático: " + (clwBt ? (btAutoOn() ? "activado" : "desactivado") : "no aplica (otra marca)")
                + (clwBt ? "" : "\nApp de música Bluetooth: " + (btMusicApp() != null ? btMusicApp().getPackageName() : "no encontrada")
                    + " · abrir al conectar: " + (prefs.getBoolean("bt_open_connect", false) ? "sí" : "no"))
                + "\nSonido en Bluetooth (estimado): " + (btRouted ? "sí" : "no") + " · app al frente: " + topPackage()
                + "\nActivaciones: " + BtBridge.activations
                + "\n\nEventos Bluetooth:\n" + BtBridge.logText();
        new TB(this, dlg()).diag()
            .setTitle("Diagnóstico del reproductor")
            .setMessage(msg)
            .setPositiveButton("OK", null)
            .setNeutralButton("Accesibilidad", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) { openAccessibility(); }
            })
            .show();
    }

    private void openAccessibility() {
        try {
            startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            toast("Activa «Carátula de Android Auto» (StradaOS)");
        } catch (Throwable e) {
            toast("No se pudo abrir Accesibilidad");
        }
    }

    private long currentPos() {
        long p = posBaseMs;
        if (playingState != null && playingState) p += SystemClock.elapsedRealtime() - posBaseAt;
        if (durMs > 0 && p > durMs) p = durMs;
        return p;
    }

    private static String fmt(long ms) {
        long sec = Math.max(0, ms / 1000);
        return (sec / 60) + ":" + (sec % 60 < 10 ? "0" : "") + (sec % 60);
    }

    private void renderTrack() {
        if (trackTv == null) return;
        // radio por internet de Elsadek Car: se muestra directo (no hace falta el acceso a notificaciones)
        NetRadio.Station rs = NetRadio.current;
        if (rs != null && (curTitle == null || "Radio por internet".equals(curArtist) || rs.name.equals(curTitle))) {
            trackTv.setText(rs.name);
            artistTv.setText(I18n.t(NetRadio.state == 1 ? "Conectando…" : NetRadio.state == 3 ? "No se pudo reproducir" : NetRadio.state == 0 ? "En pausa" : "Radio por internet"));
            sourceTv.setText(I18n.t("Radio por internet").toUpperCase(I18n.loc));
            timePosTv.setText("");
            playerArt.setArt(null);
            playerArt.setProgress(-1);
            playingState = NetRadio.state == 2;
            if (playIc != null) playIc.setImageBitmap(asset("ic/" + (NetRadio.state == 2 ? "pause" : "play_arrow") + ".png"));
            return;
        }
        if (curTitle == null && curArtist == null) {
            trackTv.setText(I18n.t("Nada sonando"));
            artistTv.setText(I18n.t("Radio, Bluetooth o USB"));
            sourceTv.setText("");
            timePosTv.setText("");
            playerArt.setArt(null);
            playerArt.setProgress(-1);
        } else {
            boolean aaOff = curSource != null && curSource.toLowerCase(ES).contains("headunit")
                    && ("Conectado".equalsIgnoreCase(curArtist) || "Connected".equalsIgnoreCase(curArtist));
            trackTv.setText(curTitle != null ? curTitle : (curSource != null ? I18n.t(curSource) : ""));
            artistTv.setText(aaOff ? I18n.t("Activa «Pista actual de AA» en Open Headunit") : (curArtist != null ? curArtist : ""));
            sourceTv.setText(curSource != null ? I18n.t(curSource).toUpperCase(I18n.loc) : "");
            playerArt.setArt(curArt);
            updateProgress();
        }
        if (playIc != null) {
            boolean on = playingState != null ? playingState
                    : ((AudioManager) getSystemService(AUDIO_SERVICE)).isMusicActive();
            playIc.setImageBitmap(asset(on ? "ic/pause.png" : "ic/play_arrow.png"));
        }
        if (appsTitle != null) {
            appsTitle.setText(curTitle != null ? curTitle : I18n.t("Nada sonando"));
            appsArtist.setText(curArtist != null ? curArtist : (curSource != null ? I18n.t(curSource) : ""));
            if (appsArt != null) {
                if (curArt != null) { appsArt.setImageBitmap(curArt); appsArt.setBackground(null); }
                else { appsArt.setImageDrawable(null); appsArt.setBackground(round(0xFF3A2C55, 10)); }
            }
        }
    }

    private void updateProgress() {
        if (appsBarFill != null) {   // 2.24: barra de avance de la pantalla de inicio nueva
            float frac = (durMs > 0 && posKnown) ? currentPos() / (float) durMs : 0f;
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) appsBarFill.getLayoutParams();
            lp.width = (int) (630 * s * Math.max(0f, Math.min(1f, frac)));
            appsBarFill.setLayoutParams(lp);
        }
        if (playerArt == null || (curTitle == null && curArtist == null)) return;
        if (durMs > 0 && posKnown) {
            long p = currentPos();
            playerArt.setProgress(p / (float) durMs);
            timePosTv.setText(fmt(p) + "  /  " + fmt(durMs));
        } else if (durMs > 0) {
            playerArt.setProgress(-1);
            timePosTv.setText(fmt(durMs));
        } else {
            playerArt.setProgress(-1);
            timePosTv.setText("");
        }
    }

    private final Runnable progressTick = new Runnable() {
        public void run() {
            updateProgress();
            h.postDelayed(this, 1000);
        }
    };

    // ───────────────────────── configuración ─────────────────────────

    private void openSettings() { showSettings(C_VEHICLE); }

    private void usbHelp() {
        new TB(this, dlg())
            .setTitle("«Ninguna aplic. funciona con este accesorio USB»")
            .setMessage("Ese aviso lo causa una app de espejo de fábrica (EasyConnection/CarbitLink) que toma el USB antes que la app que elegiste.\n\n1. Desconecta el celular.\n2. Ajustes → Aplicaciones → EasyConnection → «Borrar datos».\n3. Apaga y enciende el carro.\n4. En Open Headunit → USB, si tu celular aparece como «Ignorado», tócalo para permitirlo.")
            .setPositiveButton("Abrir EasyConnection", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    for (String p : USB_HOGS) if (installed(p)) {
                        try { startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + p)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Throwable ignored) { }
                        return;
                    }
                    toast("No hay apps de espejo instaladas");
                }
            })
            .setNegativeButton("Cerrar", null).show();
    }

    private void runDiag() {
        toast("Exportando… puede tardar un minuto");
        new Thread(new Runnable() {
            public void run() {
                final String r = Diag.export(Main.this);
                runOnUiThread(new Runnable() {
                    public void run() {
                        new TB(Main.this, dlg())
                            .setTitle("Diagnóstico listo")
                            .setMessage("Se guardó en:\n" + r + "\n\nCopia la carpeta StradaDiag a una memoria USB y adjúntala en un «issue» del repositorio de StradaOS en GitHub.")
                            .setPositiveButton("OK", null).show();
                    }
                });
            }
        }).start();
    }

    private String clockLabel() {
        String c = prefs.getString("clock", "auto");
        return "12".equals(c) ? "12 horas" : "24".equals(c) ? "24 horas" : "Automático";
    }

    private void chooseClock() {
        final String[] opts = {"Automático", "12 horas (a.m./p.m.)", "24 horas"};
        final String[] vals = {"auto", "12", "24"};
        new TB(this, dlg())
            .setTitle("Formato de hora")
            .setItems(opts, new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    prefs.edit().putString("clock", vals[w]).apply();
                    updateClock();
                }
            }).show();
    }

    interface TextCb { void on(String v); }

    /** Texto libre en una ventana (nombre de un mantenimiento, etc.). */
    private void askText(String title, String def, final TextCb cb) {
        final android.widget.EditText et = field();
        et.setSingleLine(true);
        et.setText(def);
        et.setSelection(et.getText().length());
        FrameLayout wrap = new FrameLayout(this);
        int pad = (int) (20 * s);
        wrap.setPadding(pad, pad / 2, pad, 0);
        wrap.addView(et);
        new TB(this, dlg())
            .setTitle(title)
            .setView(wrap)
            .setPositiveButton("Guardar", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) { cb.on(et.getText().toString()); }
            })
            .setNegativeButton("Cancelar", null)
            .show();
    }

    private void editText(final String key, String title, String def) {
        final android.widget.EditText et = field();
        et.setSingleLine(true);
        et.setText(prefs.getString(key, def));
        et.setSelection(et.getText().length());
        FrameLayout wrap = new FrameLayout(this);
        int pad = (int) (20 * s);
        wrap.setPadding(pad, pad / 2, pad, 0);
        wrap.addView(et);
        new TB(this, dlg())
            .setTitle(title)
            .setView(wrap)
            .setPositiveButton("Guardar", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    prefs.edit().putString(key, et.getText().toString().trim()).apply();
                    if ("city_manual".equals(key)) refreshWeatherNow();
                    if ("map_url".equals(key)) toast("Se aplicará al reiniciar StradaOS");
                    if ("tomtom_key".equals(key) || "traffic_url".equals(key)) {
                        if ("tomtom_key".equals(key) && et.getText().toString().trim().length() > 0) {
                            prefs.edit().putBoolean("map_traffic", true).apply();
                            toast("Tráfico en vivo activado");
                        }
                        LiveMapView.clearTrafficCache();
                        if (liveMap != null) liveMap.invalidate();
                    }
                    if ("extra_actions".equals(key)) {
                        try { nowPlaying.stop(); nowPlaying.start(); } catch (Throwable ignored) { }
                    }
                    builtW = 0;
                    build(root.getWidth(), root.getHeight());
                }
            })
            .setNegativeButton("Cancelar", null)
            .show();
    }

    // ───────────────────────── universal: asistente, color, foto, CarPlay ─────────────────────────

    static final String[] ACCENT_NAMES = {"StradaOS", "Rojo", "Naranja", "Amarillo", "Verde", "Turquesa", "Azul", "Morado", "Rosa", "Plata"};
    static final int[] ACCENT_COLORS = {0xFFFE3211, 0xFFE3262F, 0xFFFF7A1A, 0xFFF5B800, 0xFF2DBE6C, 0xFF14B8B0, 0xFF2F7CF6, 0xFF8E5CF7, 0xFFE8457C, 0xFF9AA3AF};
    static final String[] CARPLAY_PKGS = {"com.zjinnova.zlink", "com.zjinnova.zlink5", "com.autokit", "cn.manstep.phonemirrorBox",
            "cn.manstep.phonemirrorBox.nomap", "com.suding.speedplay", "com.tlink.carplay", "com.syu.carlink", "com.carlinkit.autokit"};

    private void rebuild() {
        builtW = 0;
        if (root.getWidth() > 0) build(root.getWidth(), root.getHeight());
    }

    private void applyAccent() {
        RED = prefs.getInt("accent", 0xFFFE3211);
        int r = (RED >> 16) & 255, g = (RED >> 8) & 255, b = RED & 255;
        int br = (BG >> 16) & 255, bgc = (BG >> 8) & 255, bb = BG & 255, pct = LIGHT ? 16 : 18;
        RED_DARK = 0xFF000000 | ((r * pct / 100 + br * (100 - pct) / 100) << 16) | ((g * pct / 100 + bgc * (100 - pct) / 100) << 8) | (b * pct / 100 + bb * (100 - pct) / 100);
    }

    /** Usuario que actualiza desde una versión anterior: conserva su carro. Usuario nuevo: asistente. */
    private void migrateOrSetup() {
        if (prefs.getBoolean("setup_done", false)) return;
        boolean upgrade = false;
        try {
            android.content.pm.PackageInfo pi = getPackageManager().getPackageInfo(getPackageName(), 0);
            upgrade = pi.lastUpdateTime - pi.firstInstallTime > 60000;
        } catch (Throwable ignored) { }
        if (upgrade) {
            prefs.edit().putBoolean("setup_done", true).apply();
        } else {
            h.postDelayed(new Runnable() { public void run() { wizard(); } }, 600);
        }
    }

    /** Cambia el idioma («auto», «es», «en», «pt», «it», «de», «ms», «ar») y reconstruye la pantalla. */
    private void setLanguage(String code) {
        prefs.edit().putString("lang", code).apply();
        I18n.set(this, "auto".equals(code) ? I18n.system() : code);
        rebuild();
    }

    /** Primer paso del asistente: idioma (preseleccionado el del sistema). */
    private void wizard() {
        int sel = Math.max(0, java.util.Arrays.asList(I18n.CODES).indexOf(I18n.lang));
        wizardDlg = new TB(this, dlg()).raw()
            .setTitle("Idioma · Language · Langue · Lingua · Sprache · Bahasa · Dil · اللغة")
            .setSingleChoiceItems(I18n.NAMES, sel, new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    d.dismiss();
                    setLanguage(I18n.CODES[w]);
                    wizardWelcome();
                }
            })
            .setCancelable(false)
            .show();
    }
    private android.app.Dialog wizardDlg;

    private void wizardWelcome() {
        new TB(this, dlg())
            .setTitle("Bienvenido a StradaOS")
            .setMessage("Vamos a dejar el launcher a tu gusto: tu nombre, tu vehículo, el color y la foto. Toma menos de un minuto y lo puedes cambiar después en el engranaje ⚙.")
            .setPositiveButton("Empezar", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    ask("user_name", "¿Cómo te llamas?", "", new Runnable() { public void run() {
                    ask("car_name", "Nombre del vehículo (ej.: Mazda 2, Spark GT)", "Mi vehículo", new Runnable() { public void run() {
                    ask("car_tag", "Etiqueta corta (versión o placa). Déjalo vacío si no quieres", "", new Runnable() { public void run() {
                    chooseAccent(new Runnable() { public void run() {
                    chooseFontSize(new Runnable() { public void run() {
                        prefs.edit().putBoolean("setup_done", true).apply();
                        rebuild();
                        reviewShortcuts(new Runnable() { public void run() {
                            if (!askDefaultHome(new Runnable() { public void run() { pickPhoto(); } })) pickPhoto();
                        } });
                    }});
                    }});
                    }});
                    }});
                    }});
                }
            })
            .setNegativeButton("Después", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) { prefs.edit().putBoolean("setup_done", true).apply(); }
            })
            .show();
    }

    // ── asistente: revisar qué app abre cada botón ──

    static final String[][] REVIEW = {{"radio", "Radio"}, {"bt", "Bluetooth"}, {"btaudio", "Música Bluetooth"}, {"cam", "Cámara"}, {"files", "Archivos"}, {"aa", "Android Auto"}};

    /** Qué app abre cada botón en esta pantalla: la elegida o la que StradaOS detectó. */
    private String shortcutLabel(String key) {
        String c = prefs.getString(key, null);
        if (c != null) return labelOf(c);
        if ("btaudio".equals(key)) { ComponentName cn = btMusicApp(); return cn != null ? "Automático · " + labelOf(cn.flattenToString()) : "No encontrada"; }
        if ("aa".equals(key)) {
            String p = prefs.getString("conn_app", null);
            if (p != null) return labelOf(p);
            List<String> cand = connCandidates();
            return cand.isEmpty() ? "No encontrada" : "Automático · " + labelOf(cand.get(0));
        }
        for (String[] sl : SLOTS) if (sl[0].equals(key)) {
            ResolveInfo r = find(sl[2], sl[3]);
            return r != null ? "Automático · " + r.loadLabel(getPackageManager()) : "No encontrada";
        }
        return "Automático";
    }

    /** Lista de botones con su app; tocar uno deja elegir otra. Funciona igual en cualquier versión de Android. */
    private void reviewShortcuts(final Runnable next) {
        final String[] items = new String[REVIEW.length];
        for (int i = 0; i < REVIEW.length; i++) items[i] = REVIEW[i][1] + "\n    → " + shortcutLabel(REVIEW[i][0]);
        new TB(this, dlg())
            .setTitle("¿Qué app abre cada botón?")
            .setItems(items, new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, final int w) {
                    pickFor(REVIEW[w][0], REVIEW[w][1], new Runnable() { public void run() { reviewShortcuts(next); } });
                }
            })
            .setCancelable(false)
            .setPositiveButton("Están bien", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) { refreshStates(); if (next != null) next.run(); }
            })
            .show();
    }

    private void ask(final String key, String title, String def, final Runnable next) {
        final android.widget.EditText et = field();
        et.setSingleLine(true);
        et.setText(prefs.getString(key, def));
        et.setSelection(et.getText().length());
        FrameLayout wrap = new FrameLayout(this);
        int pad = (int) (20 * s);
        wrap.setPadding(pad, pad / 2, pad, 0);
        wrap.addView(et);
        new TB(this, dlg())
            .setTitle(title)
            .setView(wrap)
            .setCancelable(false)
            .setPositiveButton("Siguiente", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    prefs.edit().putString(key, et.getText().toString().trim()).apply();
                    if (next != null) next.run();
                }
            })
            .show();
    }

    /** Asistente (2.19): tamaño de la letra. */
    private void chooseFontSize(final Runnable next) {
        String[] o = {I18n.t("Pequeña"), I18n.t("Normal"), I18n.t("Grande"), I18n.t("Muy grande")};
        new TB(this, dlg()).raw()
            .setTitle(I18n.t("Tamaño de la letra"))
            .setSingleChoiceItems(o, prefs.getInt("font_size", 1), new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
                d.dismiss();
                prefs.edit().putInt("font_size", w).apply();
                rebuild();
                next.run();
            }})
            .setCancelable(false)
            .show();
    }

    private void chooseAccent(final Runnable next) {
        new TB(this, dlg())
            .setTitle("Color de acento")
            .setAdapter(new BaseAdapter() {
                public int getCount() { return ACCENT_NAMES.length; }
                public Object getItem(int p) { return ACCENT_NAMES[p]; }
                public long getItemId(int p) { return p; }
                public View getView(int p, View cv, ViewGroup parent) {
                    LinearLayout row = new LinearLayout(Main.this);
                    row.setGravity(Gravity.CENTER_VERTICAL);
                    int pad = (int) (14 * s);
                    row.setPadding(pad * 2, pad, pad, pad);
                    View dot = new View(Main.this);
                    GradientDrawable g = new GradientDrawable();
                    g.setShape(GradientDrawable.OVAL);
                    g.setColor(ACCENT_COLORS[p]);
                    dot.setBackground(g);
                    row.addView(dot, new LinearLayout.LayoutParams((int) (28 * s), (int) (28 * s)));
                    TextView t = tv(ACCENT_NAMES[p], 17, TEXT, false);
                    t.setPadding(pad, 0, 0, 0);
                    row.addView(t);
                    return row;
                }
            }, new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    prefs.edit().putInt("accent", ACCENT_COLORS[w]).apply();
                    applyAccent();
                    if (next != null) next.run(); else rebuild();
                }
            })
            .setCancelable(next == null)
            .show();
    }

    // ── foto del vehículo ──

    private static final int REQ_PHOTO = 41;

    private void photoMenu() {
        final boolean has = CarPhoto.load(this) != null;
        String[] opts = has ? new String[]{"Elegir otra foto", "Quitar la foto"} : new String[]{"Elegir foto"};
        new TB(this, dlg())
            .setTitle("Foto del vehículo")
            .setItems(opts, new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    if (w == 0) pickPhoto();
                    else { CarPhoto.delete(Main.this); rebuild(); }
                }
            }).show();
    }

    private void pickPhoto() {
        new TB(this, dlg())
            .setTitle("¿De dónde sacamos la foto?")
            .setMessage("Consejo: usa una foto del carro de lado o de frente con fondo liso (blanco, gris o cielo). El fondo se quita solo.")
            .setPositiveButton("Memoria / USB", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) { browseImages(); }
            })
            .setNeutralButton("Galería", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    try {
                        Intent i = new Intent(Intent.ACTION_GET_CONTENT);
                        i.setType("image/*");
                        startActivityForResult(Intent.createChooser(i, "Elige la foto"), REQ_PHOTO);
                    } catch (Throwable e) { browseImages(); }
                }
            })
            .setNegativeButton("Cancelar", null)
            .show();
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_HOME) { homeResult(); return; }
        if (req == REQ_VOICE) {
            if (res == RESULT_OK && data != null) {
                ArrayList<String> r = data.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS);
                if (r != null && !r.isEmpty()) runCommand(r.get(0));
            }
            return;
        }
        if (req == REQ_BACKUP_CREATE || req == REQ_BACKUP_OPEN) {
            if (res == RESULT_OK && data != null && data.getData() != null) backupDocument(data.getData(), req == REQ_BACKUP_CREATE);
            return;
        }
        if (req == REQ_BG || req == REQ_LOGO) {
            if (res == RESULT_OK && data != null && data.getData() != null) saveImage(data.getData(), req == REQ_BG);
            return;
        }
        if (req != REQ_PHOTO || res != RESULT_OK || data == null || data.getData() == null) return;
        final Uri uri = data.getData();
        processPhoto(new CarPhoto.Opener() {
            public InputStream open() throws Exception { return getContentResolver().openInputStream(uri); }
        });
    }

    private void browseImages() {
        final ProgressDialogLite pd = new ProgressDialogLite("Buscando fotos…");
        new Thread(new Runnable() {
            public void run() {
                final List<File> found = new ArrayList<File>();
                File ext = android.os.Environment.getExternalStorageDirectory();
                String[] roots = {ext.getAbsolutePath(), "/mnt", "/storage", "/udisk", "/mnt/usb_storage"};
                for (String r : roots) scanImages(new File(r), 4, found);
                Collections.sort(found, new Comparator<File>() {
                    public int compare(File a, File b) { long x = b.lastModified() - a.lastModified(); return x > 0 ? 1 : x < 0 ? -1 : 0; }
                });
                runOnUiThread(new Runnable() {
                    public void run() {
                        pd.dismiss();
                        if (found.isEmpty()) {
                            toast("No encontré fotos (.jpg/.png). Cópialas a la memoria USB o a Download.");
                            return;
                        }
                        final int n = Math.min(found.size(), 80);
                        String[] names = new String[n];
                        for (int i = 0; i < n; i++) names[i] = found.get(i).getName() + "  ·  " + found.get(i).getParentFile().getName();
                        new TB(Main.this, dlg())
                            .setTitle("Elige la foto")
                            .setItems(names, new DialogInterface.OnClickListener() {
                                public void onClick(DialogInterface d, int w) {
                                    final File f = found.get(w);
                                    processPhoto(new CarPhoto.Opener() {
                                        public InputStream open() throws Exception { return new java.io.FileInputStream(f); }
                                    });
                                }
                            }).setNegativeButton("Cancelar", null).show();
                    }
                });
            }
        }).start();
    }

    private final java.util.HashSet<String> scanned = new java.util.HashSet<String>();

    private void scanImages(File dir, int depth, List<File> out) {
        if (depth < 0 || dir == null || out.size() > 400) return;
        try {
            String canon = dir.getCanonicalPath();
            if (!scanned.add(canon) && depth < 4) return;
        } catch (Throwable ignored) { }
        File[] fs = dir.listFiles();
        if (fs == null) return;
        for (File f : fs) {
            String n = f.getName().toLowerCase(ES);
            if (f.isFile() && (n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".png") || n.endsWith(".webp"))
                    && f.length() > 15000 && !n.startsWith(".")) out.add(f);
        }
        for (File f : fs) {
            String n = f.getName();
            if (f.isDirectory() && !n.startsWith(".") && !"Android".equals(n) && !"LOST.DIR".equals(n)
                    && !n.equalsIgnoreCase("thumbnails") && !"StradaDiag".equals(n)) scanImages(f, depth - 1, out);
        }
    }

    private void processPhoto(final CarPhoto.Opener opener) {
        // 2.18 (Andrés): ya no se quita el fondo solo; la foto se usa tal cual (derecha) y quitarlo es opcional
        final ProgressDialogLite pd = new ProgressDialogLite("Abriendo la foto…");
        new Thread(new Runnable() {
            public void run() {
                Bitmap src = null;
                String err = null;
                boolean already = false;
                try {
                    src = CarPhoto.decode(opener);
                    already = CarPhoto.hasTransparency(src);
                } catch (Throwable e) {
                    err = e.getMessage();
                }
                final Bitmap fsrc = src;
                final String ferr = err;
                final boolean falready = already;
                runOnUiThread(new Runnable() {
                    public void run() {
                        pd.dismiss();
                        if (fsrc == null) { toast("No se pudo abrir la imagen" + (ferr != null ? ": " + ferr : "")); return; }
                        previewPhoto(fsrc, null, 0, falready);
                    }
                });
            }
        }).start();
    }

    /**
     * Vista previa de la foto. Sin recortar: se guarda tal cual (achicada). «Quitar el fondo» es opcional y se puede
     * repetir con más fuerza; «Usar la foto original» vuelve a la foto completa.
     */
    private void previewPhoto(final Bitmap src, final Bitmap cut, final int strength, final boolean already) {
        final Bitmap shown = cut != null ? CarPhoto.fitToCard(cut) : already ? CarPhoto.fitToCard(src) : CarPhoto.scaled(src, 900);
        FrameLayout box = new FrameLayout(this);
        box.setBackgroundColor(CARD);
        int pad = (int) (16 * s);
        box.setPadding(pad, pad, pad, pad);
        ImageView iv = new ImageView(this);
        iv.setImageBitmap(shown);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        FrameLayout.LayoutParams ivlp = new FrameLayout.LayoutParams((int) (396 * s), (int) (240 * s));
        ivlp.gravity = Gravity.CENTER;   // en pantallas anchas la foto quedaba pegada a la izquierda
        box.addView(iv, ivlp);
        String title = already ? "La foto ya trae fondo transparente"
                : cut == null ? "Vista previa"
                : "Sin fondo · nivel " + (strength + 1) + " de 4" + (strength >= 2 ? " (también quita el reflejo del piso)" : "");
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.addView(box);
        final AlertDialog[] dref = new AlertDialog[1];
        if (cut != null) {
            // botón de verdad (no un letrero): volver a la foto completa
            TextView back = tv("Usar la foto original, con fondo", 14, TEXT, true);
            back.setGravity(Gravity.CENTER);
            back.setBackground(round(BTN, 12));
            back.setPadding(pad, (int) (12 * s), pad, (int) (12 * s));
            back.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                if (dref[0] != null) try { dref[0].dismiss(); } catch (Throwable ignored) { }
                previewPhoto(src, null, 0, false);
            }});
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.setMargins(pad, pad / 2, pad, 0);
            col.addView(back, lp);
        }
        AlertDialog.Builder b = new TB(this, dlg())
            .setTitle(title)
            .setView(col)
            .setPositiveButton("Usar esta", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    if (CarPhoto.save(Main.this, shown)) { toast("Foto guardada"); rebuild(); }
                    else toast("No se pudo guardar la foto");
                }
            })
            .setNegativeButton("Cancelar", null);
        if (!already && strength < 3) {
            b.setNeutralButton(cut == null ? "Quitar el fondo" : "Quitar más fondo", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    final int next = cut == null ? 1 : strength + 1;
                    final ProgressDialogLite pd = new ProgressDialogLite("Quitando el fondo…");
                    new Thread(new Runnable() {
                        public void run() {
                            Bitmap c2 = null;
                            try { c2 = CarPhoto.removeBackground(src, next); } catch (Throwable ignored) { }
                            final Bitmap fc2 = c2;
                            runOnUiThread(new Runnable() {
                                public void run() {
                                    pd.dismiss();
                                    if (fc2 == null && cut == null) { toast("No se detectó un fondo liso: se usa la foto tal cual"); previewPhoto(src, null, 0, false); }
                                    else previewPhoto(src, fc2 != null ? fc2 : cut, fc2 != null ? next : strength, false);
                                }
                            });
                        }
                    }).start();
                }
            });
        }
        dref[0] = b.show();
    }

    /** Diálogo de espera simple (compatible con Android 4.1). */
    private class ProgressDialogLite {
        private final AlertDialog d;
        ProgressDialogLite(String msg) {
            LinearLayout l = new LinearLayout(Main.this);
            l.setGravity(Gravity.CENTER_VERTICAL);
            int pad = (int) (22 * s);
            l.setPadding(pad, pad, pad, pad);
            l.addView(new android.widget.ProgressBar(Main.this));
            TextView t = tv(msg, 16, TEXT, false);
            t.setPadding(pad, 0, 0, 0);
            l.addView(t);
            d = new TB(Main.this, dlg()).setView(l).setCancelable(false).create();
            d.show();
        }
        void dismiss() { try { d.dismiss(); } catch (Throwable ignored) { } }
    }

    // ── CarPlay (requiere adaptador USB con su app) ──

    /** App de proyección integrada en la pantalla (ZLink, CarLink, TLink, AutoKit…): suele manejar Android Auto y CarPlay. */
    private String nativeProjectionApp() {
        for (String p : CARPLAY_PKGS) if (installed(p)) return p;
        ResolveInfo r = find("carplay|zlink|carlink|autokit|tlink|speedplay", "carplay|zlink|carlink|autokit|tlink");
        // EasyConnection/Carbit es solo espejo de pantalla: no es Android Auto ni CarPlay
        if (r != null && r.activityInfo.packageName.startsWith("net.easyconn")) return null;
        return r != null ? r.activityInfo.packageName : null;
    }

    private String carPlayApp() {
        String saved = prefs.getString("carplay", null);
        if (saved != null) return saved;
        return nativeProjectionApp();
    }

    /** Nombre visible de un paquete o de un componente guardado. */
    /** 2.23.0.122 (Mohamed): nombre en árabe para las apps cuyo nombre viene en latín. */
    /** 2.23.0.124 (Mohamed): marca de cada app conocida (color y logo propios), para que el azulejo tenga su
     *  identidad aunque la app no esté instalada todavía (o en el simulador). */
    static final java.util.Map<String, Integer> BRAND_COLOR = new java.util.HashMap<String, Integer>();
    static final java.util.Map<String, String> BRAND_ICON = new java.util.HashMap<String, String>();
    static {
        BRAND_COLOR.put("com.google.android.youtube", 0xFFFF0033);
        BRAND_COLOR.put("com.google.android.apps.youtube.music", 0xFFFF0000);
        BRAND_COLOR.put("com.anghami", 0xFF7C3AED);
        BRAND_COLOR.put("com.spotify.music", 0xFF1DB954);
        BRAND_ICON.put("com.google.android.youtube", "ic/youtube.png");
        BRAND_ICON.put("com.google.android.apps.youtube.music", "ic/youtube.png");
        BRAND_ICON.put("com.anghami", "ic/anghami.png");
        BRAND_ICON.put("com.spotify.music", "ic/spotify.png");
    }

    /** Paquete de un destino «app:…» que puede venir como paquete suelto o como paquete/actividad. */
    static String pkgOf(String comp) {
        if (comp == null) return "";
        int k = comp.indexOf('/');
        return k > 0 ? comp.substring(0, k) : comp;
    }

    private static final java.util.Map<String, String> APP_AR = new java.util.HashMap<String, String>();
    static {
        APP_AR.put("com.anghami", "أنغامي");
        APP_AR.put("com.google.android.youtube", "يوتيوب");
        APP_AR.put("com.google.android.apps.youtube.music", "يوتيوب ميوزيك");
        APP_AR.put("com.spotify.music", "سبوتيفاي");
        APP_AR.put("com.google.android.apps.maps", "خرايط جوجل");
        APP_AR.put("com.waze", "ويز");
    }

    private String labelOf(String pkgOrComponent) {
        try {
            String pkg = pkgOrComponent.contains("/") ? ComponentName.unflattenFromString(pkgOrComponent).getPackageName() : pkgOrComponent;
            PackageManager pm = getPackageManager();
            return String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)));
        } catch (Throwable e) {
            return "App elegida";
        }
    }

    private void openCarPlay() {
        if (launchSaved("carplay")) return;
        String p = nativeProjectionApp();
        if (p != null && launchPkg(p)) return;
        new TB(this, dlg())
            .setTitle("Apple CarPlay")
            .setMessage("CarPlay necesita un chip de autenticación de Apple dentro del equipo, así que no se puede activar solo con una app.\n\n• Si tu pantalla trae CarPlay integrado, deja presionado este botón y elige su app (ZLink, CarLink, TLink…).\n• Si no, puedes usar un adaptador CarPlay USB para pantallas Android (tipo Carlinkit/AutoKit): instala su app y este botón la abrirá.")
            .setPositiveButton("Entendido", null)
            .setNeutralButton("Elegir app", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) { pickFor("carplay", "CarPlay"); }
            }).show();
    }

    // ───────────────────────── tema (oscuro / claro / automático) ─────────────────────────

    static int dlg() { return LIGHT ? AlertDialog.THEME_DEVICE_DEFAULT_LIGHT : AlertDialog.THEME_DEVICE_DEFAULT_DARK; }

    private void applyTheme() {
        look3d = prefs.getBoolean("look3d", getResources().getBoolean(R.bool.extras_on));
        String mode = prefs.getString("theme", "dark");
        LIGHT = "light".equals(mode)
                || ("auto".equals(mode) && !darkHours())
                || ("system".equals(mode) && !systemNight());
        if (LIGHT) {
            BG = 0xFFE9ECF1; CARD = 0xFFFFFFFF; INNER = 0xFFF1F3F7; BTN = 0xFFE2E6EC; DOCK = 0xFFDDE1E8;
            TEXT = 0xFF14161B; MUTED = 0xFF6B7280; SOFT = 0xFF3A404C; CIRCLE = 0xFFFFFFFF; ICON = 0xFF2B303A;
            if (getResources().getBoolean(R.bool.extras_on)) {
                // Elsadek Car de día (al sol): más contraste — letra casi negra y gris más oscuro
                BG = 0xFFD9E0EB; INNER = 0xFFEDF1F7; TEXT = 0xFF05070C; MUTED = 0xFF3B4352; SOFT = 0xFF1C222D; ICON = 0xFF111722;
                int[] dg = dayBg();
                if (dg != null) { BG = dg[0]; DOCK = 0x4DFFFFFF; }   // الشريط اللي تحت شفاف عشان اللون يبان
            }
        } else {
            BG = 0xFF15171C; CARD = 0xFF1E2128; INNER = 0xFF262A33; BTN = 0xFF2A2E37; DOCK = 0xFF0D0E11;
            TEXT = 0xFFF2F3F5; MUTED = 0xFF8B9099; SOFT = 0xFFC5C8CE; CIRCLE = 0xFF23262E; ICON = 0xFFFFFFFF;
            int t = prefs.getInt("palette", 0);   // temas de colores (modo oscuro): fondo, tarjetas, botones…
            if (t > 0 && t < THEMES.length) {
                int[] c = (int[]) THEMES[t][1];
                BG = c[0]; CARD = c[1]; INNER = c[2]; BTN = c[3]; DOCK = c[4]; CIRCLE = c[5]; MUTED = c[6]; SOFT = c[7];
            }
            // Elsadek Car: مع خلفية، الكروت والشريط نص شفافين عشان الخلفية تبان
            if (wallpaperOn()) { CARD = (CARD & 0x00FFFFFF) | 0xC8000000; DOCK = (DOCK & 0x00FFFFFF) | 0x8C000000; }
        }
    }

    private boolean wallpaperOn() {
        return extrasOn() && !"none".equals(prefs.getString("wallpaper", "none"));
    }

    private String wpKey;
    private Bitmap wpBmp;

    // Elsadek Car: لون خفيف لخلفية النهار (تدرّج هادي بين لونين)
    static final String[] DAY_BG_KEYS = {"sky", "mint", "lav", "peach", "grey"};
    static final String[] DAY_BG_NAMES = {"سماوي", "نعناعي", "بنفسجي فاتح", "خوخي", "رمادي"};
    static final int[][] DAY_BG = {{0xFFD6E8FA, 0xFFE6E0F7}, {0xFFD4F0E4, 0xFFDDEBF8}, {0xFFE4DCF7, 0xFFF4DEEA}, {0xFFFBE3D2, 0xFFF5DDE6}, null};

    private int[] dayBg() {
        if (!extrasOn()) return null;
        int i = java.util.Arrays.asList(DAY_BG_KEYS).indexOf(prefs.getString("day_bg", "sky"));
        return i < 0 ? DAY_BG[0] : DAY_BG[i];
    }

    private Bitmap wallpaperBmp(int w, int h) {
        if (LIGHT) {
            int[] dg = dayBg();
            if (dg == null) return null;
            String key = "day" + dg[0] + w + "x" + h;
            if (key.equals(wpKey)) return wpBmp;
            Bitmap b = Bitmap.createBitmap(Math.max(1, w / 4), Math.max(1, h / 4), Bitmap.Config.ARGB_8888);
            android.graphics.Canvas cv = new android.graphics.Canvas(b);
            android.graphics.Paint gp = new android.graphics.Paint();
            gp.setShader(new android.graphics.LinearGradient(0, 0, b.getWidth(), b.getHeight(), dg[0], dg[1], android.graphics.Shader.TileMode.CLAMP));
            cv.drawRect(0, 0, b.getWidth(), b.getHeight(), gp);
            wpBmp = b; wpKey = key;
            return b;
        }
        if (!wallpaperOn()) return null;
        String kind = prefs.getString("wallpaper", "none");
        String key = kind + w + "x" + h + "/" + prefs.getLong("wallpaper_t", 0);
        if (key.equals(wpKey)) return wpBmp;
        try { wpBmp = Wallpaper.make(kind, w, h, new File(getFilesDir(), "bg.jpg")); }
        catch (Throwable e) { wpBmp = null; Guard.log("fondo: " + e); }
        wpKey = key;
        return wpBmp;
    }

    static final int REQ_BG = 91, REQ_LOGO = 92;

    private void pickImage(int req) {
        try {
            Intent i = new Intent(Intent.ACTION_GET_CONTENT);
            i.setType("image/*");
            i.addCategory(Intent.CATEGORY_OPENABLE);
            startActivityForResult(Intent.createChooser(i, "اختار الصورة"), req);
        } catch (Throwable e) { toast("مفيش برنامج صور على الشاشة"); }
    }

    /** الصورة اللي اتختارت: خلفية (bg.jpg) أو شعار العربية (car_logo.png). */
    private void saveImage(final Uri uri, final boolean bg) {
        toast("بيجهّز الصورة…");
        new Thread(new Runnable() { public void run() {
            String err = null;
            try {
                Bitmap b = CarPhoto.decode(new CarPhoto.Opener() {
                    public InputStream open() throws Exception { return getContentResolver().openInputStream(uri); }
                });
                if (!bg && b.getHeight() > 160) b = Bitmap.createScaledBitmap(b, Math.max(1, b.getWidth() * 160 / b.getHeight()), 160, true);
                FileOutputStream o = new FileOutputStream(new File(getFilesDir(), bg ? "bg.jpg" : "car_logo.png"));
                b.compress(bg ? Bitmap.CompressFormat.JPEG : Bitmap.CompressFormat.PNG, 88, o);
                o.close();
            } catch (Throwable e) { err = String.valueOf(e.getMessage()); }
            final String fe = err;
            runOnUiThread(new Runnable() { public void run() {
                if (fe != null) { toast("الصورة مافتحتش: " + fe); return; }
                SharedPreferences.Editor e = prefs.edit().putLong("wallpaper_t", System.currentTimeMillis());
                if (bg) e.putString("wallpaper", "photo"); else e.putString("car_logo", "img");
                e.apply();
                applyTheme(); applyAccent(); rebuild();
                if (settingsView != null) showSettings(settingsCat);
            }});
        }}).start();
    }

    /**
     * Temas (modo oscuro). Cada uno: nombre, {fondo, tarjeta, interior, botón, barra, círculo, texto apagado, texto suave}
     * y su color de acento (se pone al elegir el tema; después se puede cambiar).
     */
    static final Object[][] THEMES = {
        {"Clásico", new int[]{0xFF15171C, 0xFF1E2128, 0xFF262A33, 0xFF2A2E37, 0xFF0D0E11, 0xFF23262E, 0xFF8B9099, 0xFFC5C8CE}, 0xFFFE3211},
        {"Azul marino y oro", new int[]{0xFF0B1426, 0xFF121E36, 0xFF1A2846, 0xFF1F2F52, 0xFF070D1A, 0xFF16233F, 0xFF8A97B3, 0xFFC6CFE0}, 0xFFF2A61D},
        {"Negro carbono", new int[]{0xFF000000, 0xFF0F0F10, 0xFF181819, 0xFF1F1F21, 0xFF000000, 0xFF141415, 0xFF85878C, 0xFFC2C4C9}, 0xFFE3262F},
        {"Esmeralda", new int[]{0xFF0A1714, 0xFF10231E, 0xFF172E27, 0xFF1C372F, 0xFF050F0C, 0xFF13281F, 0xFF86A398, 0xFFC3D6CE}, 0xFF2DBE6C},
        {"Vino", new int[]{0xFF180D11, 0xFF241318, 0xFF2F1A21, 0xFF381F28, 0xFF0E070A, 0xFF29161C, 0xFFA48C93, 0xFFD9C7CC}, 0xFFE8457C},
        {"Noche violeta", new int[]{0xFF110E1D, 0xFF1A162C, 0xFF231E39, 0xFF2A2444, 0xFF090713, 0xFF1E1932, 0xFF958DB0, 0xFFCFC9E2}, 0xFF8E5CF7},
        {"Grafito y azul", new int[]{0xFF1B1E23, 0xFF252930, 0xFF2F343C, 0xFF373D46, 0xFF131519, 0xFF2B2F37, 0xFF8F959F, 0xFFC9CDD4}, 0xFF2F7CF6},
        {"Arena del desierto", new int[]{0xFF1A1610, 0xFF262017, 0xFF30291E, 0xFF393024, 0xFF100D09, 0xFF2B241A, 0xFFA69A86, 0xFFDBD0BE}, 0xFFFF7A1A},
    };

    /** Guarda la ubicación para el amanecer/atardecer solo si cambió bastante (~25 km): no escribe a cada lectura. */
    private void sunSpot(double la, double lo) {
        if (!Double.isNaN(sunLat) && Math.abs(la - sunLat) < 0.25 && Math.abs(lo - sunLon) < 0.25) return;
        sunLat = la; sunLon = lo;
        prefs.edit().putFloat("sun_lat", (float) la).putFloat("sun_lon", (float) lo).apply();
    }

    /**
     * Minutos del día (hora local) de la salida [0] y la puesta [1] del sol, sin internet (fórmulas de NOAA,
     * error de 1–2 min). null si ese día no sale o no se pone (zonas polares).
     */
    static int[] sunTimes(double lat, double lon, Calendar c) {
        double g = 2 * Math.PI / 365.0 * (c.get(Calendar.DAY_OF_YEAR) - 1);
        double eqt = 229.18 * (0.000075 + 0.001868 * Math.cos(g) - 0.032077 * Math.sin(g) - 0.014615 * Math.cos(2 * g) - 0.040849 * Math.sin(2 * g));
        double decl = 0.006918 - 0.399912 * Math.cos(g) + 0.070257 * Math.sin(g) - 0.006758 * Math.cos(2 * g)
                + 0.000907 * Math.sin(2 * g) - 0.002697 * Math.cos(3 * g) + 0.00148 * Math.sin(3 * g);
        double la = Math.toRadians(lat);
        double cosH = Math.cos(Math.toRadians(90.833)) / (Math.cos(la) * Math.cos(decl)) - Math.tan(la) * Math.tan(decl);
        if (cosH > 1 || cosH < -1) return null;
        double ha = Math.toDegrees(Math.acos(cosH));
        double tz = (c.get(Calendar.ZONE_OFFSET) + c.get(Calendar.DST_OFFSET)) / 60000.0;
        int rise = (int) Math.round(720 - 4 * (lon + ha) - eqt + tz), set = (int) Math.round(720 - 4 * (lon - ha) - eqt + tz);
        return new int[]{((rise % 1440) + 1440) % 1440, ((set % 1440) + 1440) % 1440};
    }

    /** Amanecer y atardecer de hoy si el modo automático los usa y ya hay ubicación; si no, null (horas fijas). */
    private int[] sunToday() {
        if (!prefs.getBoolean("auto_sun", false) || Double.isNaN(sunLat)) return null;
        return sunTimes(sunLat, sunLon, Calendar.getInstance());
    }

    /** Modo automático: ¿estamos en el horario oscuro? (por defecto de 6 p. m. a 6 a. m., como siempre). */
    private boolean darkHours() {
        Calendar c = Calendar.getInstance();
        int m = c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE);
        int a = prefs.getInt("dark_start", 18 * 60), b = prefs.getInt("dark_end", 6 * 60);
        int[] sun = sunToday();
        if (sun != null) { a = sun[1]; b = sun[0]; }
        if (a == b) return false;
        return a < b ? (m >= a && m < b) : (m >= a || m < b);
    }

    /** Modo «Sistema»: sigue el modo oscuro de la pantalla (algunas lo activan al encender las luces del carro). */
    private boolean systemNight() {
        try {
            return (getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                    == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        } catch (Throwable e) { return false; }
    }

    /** Hora del día (minutos) con el formato elegido en Ajustes → Reloj. */
    private String fmtMinutes(int m) {
        String fmt = prefs.getString("clock", "auto");
        boolean h24 = "24".equals(fmt) || ("auto".equals(fmt) && android.text.format.DateFormat.is24HourFormat(this));
        Calendar c = Calendar.getInstance();
        c.set(Calendar.HOUR_OF_DAY, m / 60);
        c.set(Calendar.MINUTE, m % 60);
        return I18n.sdf(h24 ? "HH:mm" : "h:mm a").format(c.getTime());
    }

    private void askDarkTime(final String key, int def, String title) {
        int cur = prefs.getInt(key, def);
        String fmt = prefs.getString("clock", "auto");
        boolean h24 = "24".equals(fmt) || ("auto".equals(fmt) && android.text.format.DateFormat.is24HourFormat(this));
        pickTime(title, cur, h24, new IntCb() { public void on(int minutes) {
            prefs.edit().putInt(key, minutes).apply();
            boolean was = LIGHT;
            applyTheme();
            if (was != LIGHT) { applyAccent(); rebuild(); }
            showSettings(settingsCat);
        }});
    }

    interface LongCb { void on(long v); }

    /**
     * Columna «▲ valor ▼» para elegir un número con el dedo (ventanas de hora y fecha, 2.21). Mantener presionado
     * repite. Reemplaza a los selectores del sistema, que cambian con cada versión de Android y no siguen el tema.
     */
    private LinearLayout stepper(final Runnable up, final Runnable down, TextView value, float w) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        for (int k = 0; k < 2; k++) {
            final Runnable act = k == 0 ? up : down;
            final FrameLayout b = circleIcon("chevron_right", 50, 26, BTN);
            b.getChildAt(0).setRotation(k == 0 ? -90 : 90);
            b.setOnTouchListener(new View.OnTouchListener() {
                final Runnable rep = new Runnable() { public void run() {
                    if (b.getWindowToken() == null) return;   // la ventana se cerró con el dedo puesto
                    act.run();
                    h.postDelayed(this, 110);
                }};
                public boolean onTouch(View v, MotionEvent e) {
                    int a = e.getActionMasked();
                    if (a == MotionEvent.ACTION_DOWN) { act.run(); h.postDelayed(rep, 450); v.setAlpha(0.6f); }
                    else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) { h.removeCallbacks(rep); v.setAlpha(1f); }
                    return true;
                }
            });
            if (k == 1) col.addView(value, new LinearLayout.LayoutParams((int) (w * s), (int) (58 * s)));
            col.addView(b, new LinearLayout.LayoutParams((int) (50 * s), (int) (50 * s)));
        }
        return col;
    }

    /** Ventana para elegir una hora del día (devuelve los minutos desde la medianoche). Los minutos van de 5 en 5. */
    private void pickTime(String title, int minutes, final boolean h24, final IntCb cb) {
        final int[] v = {Math.max(0, Math.min(23, minutes / 60)), Math.max(0, Math.min(55, (minutes % 60) / 5 * 5))};
        final TextView hv = tv("", 34, TEXT, true), mv = tv("", 34, TEXT, true);
        hv.setGravity(Gravity.CENTER);
        mv.setGravity(Gravity.CENTER);
        final Runnable show = new Runnable() { public void run() {
            hv.setText(h24 ? String.format(Locale.US, "%02d", v[0]) : ((v[0] + 11) % 12 + 1) + (v[0] < 12 ? " AM" : " PM"));
            mv.setText(String.format(Locale.US, "%02d", v[1]));
        }};
        show.run();
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER);
        row.setPadding(0, (int) (6 * s), 0, (int) (2 * s));
        row.addView(stepper(new Runnable() { public void run() { v[0] = (v[0] + 1) % 24; show.run(); } },
            new Runnable() { public void run() { v[0] = (v[0] + 23) % 24; show.run(); } }, hv, h24 ? 110 : 170));
        TextView colon = tv(":", 34, MUTED, true);
        colon.setGravity(Gravity.CENTER);
        row.addView(colon, new LinearLayout.LayoutParams((int) (28 * s), -2));
        row.addView(stepper(new Runnable() { public void run() { v[1] = (v[1] + 5) % 60; show.run(); } },
            new Runnable() { public void run() { v[1] = (v[1] + 55) % 60; show.run(); } }, mv, 110));
        new TB(this, dlg())
            .setTitle(title)
            .setView(row)
            .setPositiveButton("Guardar", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) { cb.on(v[0] * 60 + v[1]); } })
            .setNegativeButton("Cancelar", null)
            .show();
    }

    /** Ventana para elegir una fecha (día, mes y año) que no pase de hoy. */
    private void pickDate(String title, long when, final LongCb cb) {
        final Calendar c = Calendar.getInstance();
        if (when > 0) c.setTimeInMillis(when);
        c.set(Calendar.HOUR_OF_DAY, 12);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        String[] names;
        try { names = new java.text.DateFormatSymbols(I18n.loc).getShortMonths(); } catch (Throwable e) { names = null; }
        final String[] months = names;
        final TextView dv = tv("", 32, TEXT, true), mv = tv("", 26, TEXT, true), yv = tv("", 32, TEXT, true);
        final TextView[] tvs = {dv, mv, yv};
        for (TextView t : tvs) t.setGravity(Gravity.CENTER);
        final Runnable show = new Runnable() { public void run() {
            long now = System.currentTimeMillis();
            if (c.getTimeInMillis() > now) c.setTimeInMillis(now);
            if (c.get(Calendar.YEAR) < 1990) c.set(Calendar.YEAR, 1990);
            int m = c.get(Calendar.MONTH);
            dv.setText(String.valueOf(c.get(Calendar.DAY_OF_MONTH)));
            mv.setText(months != null && m < months.length && months[m].length() > 0 ? months[m].replace(".", "") : String.valueOf(m + 1));
            yv.setText(String.valueOf(c.get(Calendar.YEAR)));
        }};
        show.run();
        final int[] fields = {Calendar.DAY_OF_MONTH, Calendar.MONTH, Calendar.YEAR};
        final float[] widths = {96, 120, 124};
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER);
        row.setPadding(0, (int) (6 * s), 0, (int) (2 * s));
        // en inglés el mes va primero (Nov 14 2026); en los demás idiomas, el día
        int[] order = "en".equals(I18n.lang) ? new int[]{1, 0, 2} : new int[]{0, 1, 2};
        for (final int i : order) {
            LinearLayout col = stepper(new Runnable() { public void run() { c.add(fields[i], 1); show.run(); } },
                new Runnable() { public void run() { c.add(fields[i], -1); show.run(); } }, tvs[i], widths[i]);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.leftMargin = lp.rightMargin = (int) (6 * s);
            row.addView(col, lp);
        }
        new TB(this, dlg())
            .setTitle(title)
            .setView(row)
            .setPositiveButton("Guardar", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) { cb.on(c.getTimeInMillis()); } })
            .setNegativeButton("Cancelar", null)
            .show();
    }

    // ───────────────────────── clima ─────────────────────────

    private void maybeWeather() {
        if (!prefs.getBoolean("weather_on", true) || Double.isNaN(wLat)) { showWeather(); return; }
        if (SystemClock.elapsedRealtime() - weatherAt < 30 * 60 * 1000L && weatherNow != null) return;
        weatherAt = SystemClock.elapsedRealtime();
        Weather.fetch(this, wLat, wLon, new Weather.Listener() {
            public void onWeather(final Weather.Now n, String err) {
                h.post(new Runnable() { public void run() {
                    if (n != null) weatherNow = n; else weatherAt = SystemClock.elapsedRealtime() - 25 * 60 * 1000L; // reintenta en 5 min
                    showWeather();
                    updateAppsWx();
                }});
            }
        });
    }

    private void refreshWeatherNow() { weatherAt = 0; weatherNow = null; maybeWeather(); }

    /** El nombre que da el GPS puede ser larguísimo («الظهر الصحراوي الصالحة الجديدة») y se comía la barra
     *  de arriba: en la barra van solo las dos primeras palabras. */
    static String shortCity(String c) {
        if (c == null) return "";
        String t = c.trim();
        if (t.length() > 16) {
            int n = 0, cut = -1;
            for (int i = 0; i < t.length(); i++) if (t.charAt(i) == ' ' && ++n == 2) { cut = i; break; }
            if (cut > 0) t = t.substring(0, cut);
        }
        if (t.length() > 18) t = t.substring(0, 18) + "…";
        return t;
    }

    private void showWeather() {
        showPanelWeather();
        // 2.23.0.121 (Mohamed): la franja del clima vive en el bar de los botones de volumen (QuickBar)
        try {
            if (prefs.getBoolean("weather_on", true) && weatherNow != null)
                QuickBar.setWeather(Math.round(weatherNow.temp) + "°", I18n.t(Weather.describe(weatherNow.code)));
            else QuickBar.setWeather("", "");
        } catch (Throwable ignored) { }
        if (weatherBox == null) return;
        if (!prefs.getBoolean("weather_on", true) || weatherNow == null) { weatherBox.setVisibility(View.GONE); return; }
        weatherBox.setVisibility(View.VISIBLE);
        weatherIc.setImageBitmap(asset("ic/" + Weather.icon(weatherNow.code, weatherNow.day) + ".png"));
        weatherTv.setText(Math.round(weatherNow.temp) + "°" + weatherNow.unit);
        // el geocoder a veces devuelve el nombre vacío: sin ciudad se pone el estado del cielo, no un hueco
        String wc = weatherNow.city;
        String label = wc != null && !wc.trim().isEmpty() ? wc.trim() : I18n.t(Weather.describe(weatherNow.code));
        weatherCityTv.setText(extrasOn() ? label : shortCity(label));
        if (extrasOn()) weatherBox.setContentDescription(label + ", " + weatherTv.getText());
    }

    // ───────────────────────── panel de ajustes ─────────────────────────

    interface IntCb { void on(int i); }

    // 2.20: Ajustes reordenados (Andrés): cada opción en el apartado donde uno la busca
    static final String[] CAT_NAMES = {"Volver al inicio", "Tu vehículo", "Mantenimientos", "Pantalla de inicio", "Barra de apps", "Apariencia",
        "Conexión", "Mapa y clima", "Música", "Sistema", "Acerca de"};
    static final String[] CAT_ICONS = {"arrow_back", "directions_car", "car_repair", "dehaze", "apps", "palette", "usb", "map", "music_note", "tune", "info"};
    static final int C_VEHICLE = 1, C_MAINT = 2, C_HOME = 3, C_DOCK = 4, C_LOOK = 5, C_CONN = 6, C_MAP = 7, C_MUSIC = 8, C_SYS = 9, C_ABOUT = 10;

    private android.widget.ScrollView settingsScroll;
    private int settingsScrollCat = -1;
    private int settingsPendingY = -1;   // posición por restaurar en una página que aún no se ha acomodado

    private void closeSettings() {
        settingsCat = -1;
        settingsScroll = null; settingsScrollCat = -1; settingsPendingY = -1;
        if (settingsView != null) { root.removeView(settingsView); settingsView = null; }
    }

    private void showSettings(int cat) {
        float keep = s;
        s = uiS;
        try { showSettings0(cat); } finally { s = keep; }
    }

    private void showSettings0(int cat) {
        if (cat == 0) { closeSettings(); return; }
        // al cambiar un ajuste se redibuja la página: que se quede donde estaba, no que vuelva arriba
        // (algunos ajustes redibujan dos veces seguidas: la segunda vez la página anterior aún no se acomodó y su
        // posición sigue pendiente; se usa esa y no un 0)
        final int keepY = settingsScroll == null || settingsScrollCat != cat ? 0
                : settingsPendingY >= 0 ? settingsPendingY : settingsScroll.getScrollY();
        settingsPendingY = keepY > 0 ? keepY : -1;
        settingsCat = cat;
        if (settingsView != null) root.removeView(settingsView);
        settingsView = new FrameLayout(this);
        settingsView.setBackgroundColor(BG);
        settingsView.setClickable(true);
        root.addView(settingsView, new FrameLayout.LayoutParams(-1, -1));

        FrameLayout panel = new FrameLayout(this);
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams((int) ((vertical ? 720 : 1024) * s), (int) ((vertical ? boardH : 600) * s));
        plp.gravity = Gravity.CENTER;
        settingsView.addView(panel, plp);

        if (vertical) settingsTabs(panel, cat);
        else {
        // barra lateral
        LinearLayout side = new LinearLayout(this);
        side.setOrientation(LinearLayout.VERTICAL);
        side.setPadding((int) (10 * s), (int) (12 * s), (int) (10 * s), (int) (12 * s));
        android.widget.ScrollView sideSc = new android.widget.ScrollView(this);
        sideSc.setVerticalScrollBarEnabled(false);
        sideSc.setBackground(round(CARD, 20));
        sideSc.addView(side, new FrameLayout.LayoutParams(-1, -2));
        place(panel, sideSc, 16, 16, 240, 568);
        LinearLayout brand = new LinearLayout(this);
        brand.setGravity(Gravity.CENTER_VERTICAL);
        brand.setPadding((int) (8 * s), 0, 0, (int) (8 * s));
        ImageView logo = new ImageView(this);
        logo.setImageBitmap(asset("logo.png"));
        brand.addView(logo, new LinearLayout.LayoutParams((int) (30 * s), (int) (30 * s)));
        TextView bt = tv("StradaOS", 18, TEXT, true);
        bt.setPadding((int) (10 * s), 0, 0, 0);
        brand.addView(bt);
        side.addView(brand);
        for (int i = 0; i < CAT_NAMES.length; i++) {
            final int idx = i;
            boolean sel = i == cat;
            LinearLayout it = new LinearLayout(this);
            it.setGravity(Gravity.CENTER_VERTICAL);
            it.setPadding((int) (12 * s), 0, (int) (8 * s), 0);
            if (sel) it.setBackground(round(RED_DARK, 12));
            boolean bigHome = i == 0 && extrasOn();   // Elsadek Car: «Volver al inicio» grande y 3D, de un toque
            ImageView ic = icon(bigHome ? "home" : CAT_ICONS[i], bigHome ? 26 : 20);
            if (sel) ic.setColorFilter(RED);
            else if (ICON == 0xFFFFFFFF) ic.setAlpha(0.7f);
            if (bigHome) { ic.setColorFilter(Color.WHITE); ic.setAlpha(1f); }
            it.addView(ic, new LinearLayout.LayoutParams((int) ((bigHome ? 26 : 20) * s), (int) ((bigHome ? 26 : 20) * s)));
            TextView lt = tv(CAT_NAMES[i], bigHome ? 17 : 14, bigHome ? Color.WHITE : sel ? RED : SOFT, sel || bigHome);
            lt.setPadding((int) (12 * s), 0, 0, 0);
            it.addView(lt);
            if (bigHome) {
                GradientDrawable hg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{shade(RED, 0.25f), RED, shade(RED, -0.3f)});
                hg.setCornerRadius(16 * s);
                hg.setStroke(Math.max(1, (int) (1.5f * s)), shade(RED, 0.45f));
                it.setBackground(hg);
                if (android.os.Build.VERSION.SDK_INT >= 21) it.setElevation(6 * s);
            }
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(-1, (int) ((bigHome ? 58 : 40) * s));
            ilp.bottomMargin = (int) (3 * s);
            side.addView(it, ilp);
            if (i == 0) {
                View d = new View(this);
                d.setBackgroundColor(BTN);
                LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(-1, Math.max(1, (int) s));
                dl.topMargin = (int) (2 * s);
                dl.bottomMargin = (int) (8 * s);
                side.addView(d, dl);
            }
            it.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { showSettings(idx); }
            });
        }
        }

        // contenido
        // La posición anterior se pone durante el acomodo (onLayout), antes del primer dibujo: si se pusiera después
        // (con post), se vería un cuadro con la página arriba y luego el salto a su sitio (un parpadeo).
        final android.widget.ScrollView sc = new android.widget.ScrollView(this) {
            private boolean restored = keepY <= 0;
            @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
                super.onLayout(changed, l, t, r, b);
                if (!restored && getChildCount() > 0 && getChildAt(0).getHeight() > 0) {
                    restored = true;
                    scrollTo(0, keepY);   // ScrollView lo limita solo si la página quedó más corta
                    if (settingsScroll == this) settingsPendingY = -1;
                }
            }
        };
        sc.setVerticalScrollBarEnabled(false);
        if (vertical) place(panel, sc, 16, 84, 688, boardH - 96);
        else place(panel, sc, 272, 16, 736, 568);
        settingsScroll = sc; settingsScrollCat = cat;
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding((int) (8 * s), (int) (6 * s), (int) (8 * s), (int) (24 * s));
        sc.addView(body, new FrameLayout.LayoutParams(-1, -2));
        TextView title = tv(CAT_NAMES[cat], 24, TEXT, true);
        title.setPadding((int) (4 * s), 0, 0, (int) (14 * s));
        body.addView(title);

        switch (cat) {
            case C_VEHICLE: catVehicle(body); break;
            case C_MAINT: catMaint(body); break;
            case C_HOME: catHome(body); break;
            case C_DOCK: catDock(body); break;
            case C_LOOK: catLook(body); break;
            case C_CONN: catConnection(body); break;
            case C_MAP: catMapWeather(body); break;
            case C_MUSIC: catMusic(body); break;
            case C_SYS: catSystem(body); break;
            case C_ABOUT: catAbout(body); break;
        }
    }

    /** Ajustes en vertical: las categorías van arriba, en una fila que se desliza, con la elegida a la vista. */
    private void settingsTabs(FrameLayout panel, final int cat) {
        final LinearLayout tabs = new LinearLayout(this);
        tabs.setGravity(Gravity.CENTER_VERTICAL);
        final View[] chosen = new View[1];
        for (int i = 0; i < CAT_NAMES.length; i++) {
            final int idx = i;
            boolean sel = i == cat;
            LinearLayout it = new LinearLayout(this);
            it.setGravity(Gravity.CENTER_VERTICAL);
            it.setPadding((int) (14 * s), 0, (int) (16 * s), 0);
            it.setBackground(round(sel ? RED_DARK : CARD, 16));
            ImageView ic = icon(CAT_ICONS[i], 20);
            if (sel) ic.setColorFilter(RED);
            else if (ICON == 0xFFFFFFFF) ic.setAlpha(0.7f);
            it.addView(ic, new LinearLayout.LayoutParams((int) (20 * s), (int) (20 * s)));
            if (i > 0) {   // «Volver al inicio» es solo la flecha
                TextView lt = tv(CAT_NAMES[i], 14, sel ? RED : SOFT, sel);
                lt.setPadding((int) (10 * s), 0, 0, 0);
                it.addView(lt);
            }
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(-2, (int) (48 * s));
            ilp.rightMargin = (int) (8 * s);
            tabs.addView(it, ilp);
            if (sel) chosen[0] = it;
            it.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { showSettings(idx); }
            });
        }
        // la categoría elegida se deja a la vista durante el acomodo, antes de dibujar (sin salto)
        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(this) {
            private boolean placed;
            @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
                super.onLayout(changed, l, t, r, b);
                if (!placed && chosen[0] != null && chosen[0].getWidth() > 0) {
                    placed = true;
                    scrollTo(Math.max(0, chosen[0].getLeft() - (getWidth() - chosen[0].getWidth()) / 2), 0);
                }
            }
        };
        hs.setHorizontalScrollBarEnabled(false);
        hs.addView(tabs, new FrameLayout.LayoutParams(-2, -1));
        place(panel, hs, 16, 18, 688, 52);
    }

    // ── piezas de diseño ──

    private LinearLayout section(LinearLayout body, String name) {
        TextView h2 = tv(I18n.t(name).toUpperCase(I18n.loc), 11, MUTED, true);
        h2.setPadding((int) (6 * s), (int) (10 * s), 0, (int) (8 * s));
        body.addView(h2);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(round(CARD, 16));
        card.setPadding((int) (18 * s), (int) (4 * s), (int) (18 * s), (int) (4 * s));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = (int) (10 * s);
        body.addView(card, lp);
        return card;
    }

    private LinearLayout rowBase(LinearLayout card, String title, String sub) {
        if (card.getChildCount() > 0) {
            View d = new View(this);
            d.setBackgroundColor(BTN);
            card.addView(d, new LinearLayout.LayoutParams(-1, Math.max(1, (int) s)));
        }
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, (int) (12 * s), 0, (int) (12 * s));
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        // separación con el control de la derecha: con letra XL el texto quedaba pegado a los botones (2.19)
        col.setPadding(0, 0, (int) (16 * s), 0);
        TextView t = tv(title, 15, TEXT, true);
        t.setSingleLine(false);
        col.addView(t);
        if (sub != null && sub.length() > 0) {
            TextView st = tv(sub, 12, MUTED, false);
            st.setSingleLine(false);
            st.setPadding(0, (int) (3 * s), 0, 0);
            col.addView(st);
        }
        r.addView(col, new LinearLayout.LayoutParams(0, -2, 1f));
        card.addView(r, new LinearLayout.LayoutParams(-1, -2));
        return r;
    }

    private void row(LinearLayout card, String title, String sub, String value, final Runnable onClick) {
        LinearLayout r = rowBase(card, title, sub);
        if (value != null) {
            TextView v = tv(value, 14, MUTED, false);
            v.setGravity(Gravity.RIGHT);
            v.setPadding((int) (12 * s), 0, (int) (4 * s), 0);
            r.addView(v, new LinearLayout.LayoutParams((int) (220 * s), -2));
        }
        if (onClick != null) {
            ImageView ch = icon("chevron_right", 20);
            ch.setAlpha(0.6f);
            r.addView(ch, new LinearLayout.LayoutParams((int) (20 * s), (int) (20 * s)));
            r.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { onClick.run(); } });
        }
    }

    /** Fila que muestra la opción elegida y abre una lista para cambiarla (cuando las opciones no caben en botones). */
    private void choice(LinearLayout card, final String title, String sub, final String[] opts, final int sel, final IntCb cb) {
        row(card, title, sub, I18n.t(opts[Math.max(0, Math.min(opts.length - 1, sel))]), new Runnable() { public void run() {
            String[] tr = new String[opts.length];
            for (int i = 0; i < opts.length; i++) tr[i] = I18n.t(opts[i]);
            new TB(Main.this, dlg()).raw()
                .setTitle(I18n.t(title))
                .setSingleChoiceItems(tr, sel, new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
                    d.dismiss();
                    cb.on(w);
                }})
                .show();
        }});
    }

    private void segmented(LinearLayout card, String title, String sub, String[] opts, int sel, final IntCb cb) {
        LinearLayout r = rowBase(card, title, sub);
        LinearLayout g = new LinearLayout(this);
        g.setBackground(round(BTN, 18));
        int p = (int) (3 * s);
        g.setPadding(p, p, p, p);
        for (int i = 0; i < opts.length; i++) {
            final int idx = i;
            TextView o = tv(opts[i], 13, i == sel ? Color.WHITE : SOFT, i == sel);
            o.setGravity(Gravity.CENTER);
            // en Android 11+ la «o» final salía cortada («Clarc»): un espacio al final le da aire a la última letra
            o.setText(o.getText() + " ");
            o.setEllipsize(null);
            o.setPadding((int) (15 * s), (int) (7 * s), (int) (12 * s), (int) (7 * s));
            if (i == sel) o.setBackground(round(RED, 15));
            o.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { cb.on(idx); } });
            g.addView(o);
        }
        r.addView(g);
    }

    private void toggle(LinearLayout card, String title, String sub, final boolean on, final IntCb cb) {
        LinearLayout r = rowBase(card, title, sub);
        FrameLayout sw = new FrameLayout(this);
        sw.setBackground(round(on ? RED : BTN, 14));
        View knob = new View(this);
        GradientDrawable k = new GradientDrawable();
        k.setShape(GradientDrawable.OVAL);
        k.setColor(Color.WHITE);
        knob.setBackground(k);
        FrameLayout.LayoutParams klp = new FrameLayout.LayoutParams((int) (22 * s), (int) (22 * s));
        klp.gravity = (on ? Gravity.RIGHT : Gravity.LEFT) | Gravity.CENTER_VERTICAL;
        klp.leftMargin = klp.rightMargin = (int) (3 * s);
        sw.addView(knob, klp);
        r.addView(sw, new LinearLayout.LayoutParams((int) (50 * s), (int) (28 * s)));
        r.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { cb.on(on ? 0 : 1); } });
    }

    private String appLabel(String key, String def) {
        String c = prefs.getString(key, null);
        return c == null ? def : labelOf(c);
    }

    private Runnable edit(final String key, final String title, final String def) {
        return new Runnable() { public void run() { editText(key, title, def); } };
    }

    // ── categorías ──

    private void catVehicle(LinearLayout body) {
        LinearLayout c = section(body, "Datos");
        row(c, "Tu nombre", "Aparece en el saludo de la pantalla de inicio", prefs.getString("user_name", ""), edit("user_name", "Tu nombre", ""));
        row(c, "Nombre del vehículo", null, prefs.getString("car_name", "Mi vehículo"), edit("car_name", "Nombre del vehículo", "Mi vehículo"));
        row(c, "Etiqueta", "Versión o placa. Déjala vacía para ocultarla", prefs.getString("car_tag", ""), edit("car_tag", "Etiqueta (vacío para ocultarla)", ""));
        if (extrasOn()) {
            String lm = prefs.getString("car_logo", "text");
            row(c, "شعار العربية", "فوق كارت العربية: اسم الماركة أو صورة الشعار",
                "none".equals(lm) ? "مخفي" : "img".equals(lm) ? "صورة" : prefs.getString("car_brand", "NISSAN"),
                new Runnable() { public void run() { carLogoMenu(); } });
        }
        if (extrasOn()) {
            LinearLayout acc = section(body, "Cuenta de tus programas");
            final String em = prefs.getString("fb_email", "");
            row(acc, em.length() > 0 ? "Conectada" : "Sin conectar",
                em.length() > 0 ? em : "Entra una vez con la cuenta del carro (car@elsadek.app) para que los viajes y el lugar de estacionamiento lleguen protegidos a «سجل العربية»",
                em.length() > 0 ? "Salir" : "Entrar", new Runnable() { public void run() {
                    if (em.length() > 0) { Extras.signOut(prefs); showSettings(settingsCat); } else carLogin();
                }});
            LinearLayout docs = section(body, "Documentos");
            docRow(docs, "doc_car", "Licencia del vehículo");
            docRow(docs, "doc_driver", "Licencia de conducir");
            docRow(docs, "doc_ins", "Seguro del carro");
            try {
                org.json.JSONArray xa = new org.json.JSONArray(prefs.getString("docs_extra", "[]"));
                for (int k = 0; k < xa.length(); k++) {
                    String dd = xa.getJSONObject(k).optString("d"); int dl = daysTo(dd);
                    row(docs, xa.getJSONObject(k).optString("n"), dl == Integer.MAX_VALUE ? null : dl < 0 ? I18n.f("Venció hace %d días", -dl) : I18n.f("Vence en %d días", dl), dd, null);
                }
            } catch (Throwable ignored) { }
        }
        LinearLayout f = section(body, "Foto");
        if (extrasOn()) segmented(f, "En el cuadro del vehículo", null, new String[]{"Odómetro", "Foto"}, "photo".equals(prefs.getString("car_slot", "odo")) ? 1 : 0, new IntCb() { public void on(int i) {
            prefs.edit().putString("car_slot", i == 1 ? "photo" : "odo").apply(); rebuild(); showSettings(settingsCat); }});
        row(f, "Foto del vehículo", "Se usa tal cual; si quieres, le puedes quitar el fondo", CarPhoto.load(this) != null ? "Configurada" : "Sin foto",
            new Runnable() { public void run() { photoMenu(); } });
        LinearLayout un = section(body, "Unidades");
        String su = prefs.getString("speed_unit", "auto");
        segmented(un, "Velocidad", "Automático: mph en EE. UU. y Reino Unido", new String[]{"Auto", "km/h", "mph"}, "kmh".equals(su) ? 1 : "mph".equals(su) ? 2 : 0,
            new IntCb() { public void on(int i) {
                prefs.edit().putString("speed_unit", i == 1 ? "kmh" : i == 2 ? "mph" : "auto").apply(); rebuild(); showSettings(settingsCat);
            }});
        final String unitLbl = useMph() ? " mph" : " km/h";
        String[] offLbl = new String[SPEED_OFFSETS.length];
        for (int i = 0; i < offLbl.length; i++)
            offLbl[i] = i == 0 ? I18n.t("Ninguna") : SPEED_OFFSETS[i].endsWith("%") ? SPEED_OFFSETS[i].replace("%", " %") : SPEED_OFFSETS[i] + unitLbl;
        choice(un, "Corrección del velocímetro", "Suma o resta a la velocidad del GPS para que coincida con el tablero de tu carro",
            offLbl, Math.max(0, java.util.Arrays.asList(SPEED_OFFSETS).indexOf(prefs.getString("speed_offset", "0"))), new IntCb() { public void on(int i) {
                prefs.edit().putString("speed_offset", SPEED_OFFSETS[i]).apply(); rebuild(); showSettings(settingsCat);
            }});
        if (extrasOn()) row(un, "Calibrar la velocidad", "El número de StradaOS al lado del tablero del carro, hasta que coincidan", null,
            new Runnable() { public void run() { speedCalib(); } });
        LinearLayout mt = section(body, "Mantenimientos");
        row(mt, "Aceite, filtros, SOAT y más", "Ahora están en su propia sección", null, new Runnable() { public void run() { showSettings(C_MAINT); } });
    }

    /** Mantenimientos (2.20): el kilometraje, el aceite de siempre (sin perder lo configurado) y los demás. */
    private void catMaint(LinearLayout body) {
        LinearLayout k = section(body, "Kilometraje");
        if (prefs.contains("odo_base_km"))
            rowIc(k, "speed", "Kilometraje actual", "Estimado con el GPS. Corrígelo con el del tablero cuando quieras", "≈ " + fmtDist(odoKm()),
                new Runnable() { public void run() { askOdo(null); } });
        else
            rowIc(k, "speed", "Kilometraje del tablero", "Escríbelo una vez y StradaOS le suma lo que recorras con el GPS", I18n.t("Configurar"),
                new Runnable() { public void run() { askOilUnit(new Runnable() { public void run() { askOdo(null); } }); } });
        LinearLayout o = section(body, "Cambio de aceite");
        toggle(o, "Recordatorio de cambio de aceite", "Avisa cuando toca el cambio", oilOn(), new IntCb() { public void on(int i) {
            if (i == 1 && !prefs.contains("odo_base_km")) { oilSetup(); return; }
            prefs.edit().putBoolean("oil_on", i == 1).apply(); updateOilBadge(); showSettings(settingsCat);
        }});
        if (oilOn()) {
            row(o, "Cada cuánto", null, fmtDist(prefs.getFloat("oil_interval_km", 5000)), new Runnable() { public void run() { askInterval(null); } });
            row(o, "Último cambio", "Kilometraje del tablero cuando se hizo", fmtDist(prefs.getFloat("oil_last_km", 0)), new Runnable() { public void run() { askLast(null); } });
            row(o, "Próximo cambio", null, fmtDist(oilNextKm()), new Runnable() { public void run() { oilMenu(); } });
            row(o, "Ya hice el cambio de aceite", null, null, new Runnable() { public void run() { oilDone(); } });
        }
        addIcon(o, 0, "oil_barrel");
        maintSection(body);
        LinearLayout h = section(body, "En el inicio");
        if (carSpeed)
            toggle(h, "Mantenimiento en el inicio", "Junto a la velocidad se ve el más próximo (el aceite u otro). Los avisos siguen saliendo aunque lo ocultes",
                prefs.getBoolean("oil_home", true), new IntCb() { public void on(int i) {
                    prefs.edit().putBoolean("oil_home", i == 1).apply(); rebuild();
                }});
        else
            row(h, "Mantenimiento en el inicio", "Se muestra junto a la velocidad: activa «Velocidad y servicio» en Pantalla de inicio", null,
                new Runnable() { public void run() { showSettings(C_HOME); } });
    }

    /** Ícono al comienzo de la fila «n» de una tarjeta de Ajustes (las filas van separadas por líneas). */
    private void addIcon(LinearLayout card, int rowIndex, String ic) {
        try {
            int seen = -1;
            for (int i = 0; i < card.getChildCount(); i++) {
                View v = card.getChildAt(i);
                if (!(v instanceof LinearLayout)) continue;
                if (++seen != rowIndex) continue;
                ImageView iv = icon(ic, 22);
                iv.setColorFilter(RED);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams((int) (22 * s), (int) (22 * s));
                lp.rightMargin = (int) (14 * s);
                ((LinearLayout) v).addView(iv, 0, lp);
                return;
            }
        } catch (Throwable ignored) { }
    }

    private void rowIc(LinearLayout card, String ic, String title, String sub, String value, Runnable onClick) {
        int before = 0;
        for (int i = 0; i < card.getChildCount(); i++) if (card.getChildAt(i) instanceof LinearLayout) before++;
        row(card, title, sub, value, onClick);
        addIcon(card, before, ic);
    }

    private void catLook(LinearLayout body) {
        LinearLayout c = section(body, "Tema");
        String t = prefs.getString("theme", "dark");
        final String[] themes = {"dark", "light", "auto", "system"};
        segmented(c, "Modo", "Auto: por horario. Sistema: sigue el modo oscuro de la pantalla (algunas lo cambian al encender las luces)",
            new String[]{"Oscuro", "Claro", "Auto", "Sistema"},
            Math.max(0, java.util.Arrays.asList(themes).indexOf(t)), new IntCb() { public void on(int i) {
                prefs.edit().putString("theme", themes[i]).apply();
                applyTheme(); applyAccent(); rebuild(); showSettings(settingsCat);
            }});
        if ("auto".equals(t)) {
            final boolean sunOn = prefs.getBoolean("auto_sun", false);
            segmented(c, "Horario", "Amanecer y atardecer: se calcula con el GPS, sin internet", new String[]{"Horas fijas", "Amanecer y atardecer"},
                sunOn ? 1 : 0, new IntCb() { public void on(int i) {
                    prefs.edit().putBoolean("auto_sun", i == 1).apply();
                    applyTheme(); applyAccent(); rebuild(); showSettings(settingsCat);
                }});
            int[] sun = sunToday();
            if (sunOn && sun != null) {
                row(c, "Hoy", I18n.t("Amanecer") + " " + fmtMinutes(sun[0]) + " · " + I18n.t("Atardecer") + " " + fmtMinutes(sun[1])
                    + " · " + I18n.t("oscuro desde el atardecer hasta el amanecer"), null, null);
            } else {
                if (sunOn) row(c, "Esperando la ubicación del GPS", "Mientras tanto usa las horas fijas", "", null);
                row(c, "Oscuro desde", null, fmtMinutes(prefs.getInt("dark_start", 18 * 60)), new Runnable() { public void run() {
                    askDarkTime("dark_start", 18 * 60, "Oscuro desde");
                }});
                row(c, "Claro desde", null, fmtMinutes(prefs.getInt("dark_end", 6 * 60)), new Runnable() { public void run() {
                    askDarkTime("dark_end", 6 * 60, "Claro desde");
                }});
            }
        }
        LinearLayout s3d = section(body, "Estilo 3D");
        toggle(s3d, "Tarjetas y botones en 3D", "Relieve, brillo y sombra", look3d, new IntCb() { public void on(int i) {
            prefs.edit().putBoolean("look3d", i == 1).apply(); applyTheme(); rebuild(); }});
        if (extrasOn()) {
            LinearLayout wps = section(body, "الخلفية");
            choice(wps, "لون خلفية النهار", "لون خفيف ورا الكروت في الوضع الفاتح",
                DAY_BG_NAMES, Math.max(0, java.util.Arrays.asList(DAY_BG_KEYS).indexOf(prefs.getString("day_bg", "sky"))), new IntCb() { public void on(int i) {
                    prefs.edit().putString("day_bg", DAY_BG_KEYS[i]).apply();
                    applyTheme(); applyAccent(); rebuild(); showSettings(settingsCat);
                }});
            String wk = prefs.getString("wallpaper", "none");
            choice(wps, "خلفية الشاشة الرئيسية", LIGHT ? "بتبان في الوضع الداكن بس" : "بتبان ورا الكروت والأزرار",
                Wallpaper.NAMES, Math.max(0, java.util.Arrays.asList(Wallpaper.KEYS).indexOf(wk)), new IntCb() { public void on(int i) {
                    if (i == 4) { pickImage(REQ_BG); return; }
                    prefs.edit().putString("wallpaper", Wallpaper.KEYS[i]).apply();
                    applyTheme(); applyAccent(); rebuild(); showSettings(settingsCat);
                }});
        }
        LinearLayout th = section(body, "Temas");
        LinearLayout thr = rowBase(th, "Tema de colores", LIGHT ? "En modo claro se usa el tema claro; los temas son para el modo oscuro" : "Fondo, tarjetas, botones y acento. Después puedes cambiar el acento");
        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout cards = new LinearLayout(this);
        int curT = prefs.getInt("palette", 0);
        for (int i = 0; i < THEMES.length; i++) {
            final int ti = i;
            final int[] pc = (int[]) THEMES[i][1];
            final int acc = (Integer) THEMES[i][2];
            LinearLayout cell = new LinearLayout(this);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER_HORIZONTAL);
            FrameLayout pv = new FrameLayout(this);   // miniatura: fondo, dos tarjetas, barra y acento
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(pc[0]); bg.setCornerRadius(10 * s);
            if (i == curT) bg.setStroke((int) (3 * s), RED);
            pv.setBackground(bg);
            View c1 = new View(this); c1.setBackground(round(pc[1], 5));
            FrameLayout.LayoutParams l1 = new FrameLayout.LayoutParams((int) (40 * s), (int) (34 * s)); l1.leftMargin = (int) (8 * s); l1.topMargin = (int) (8 * s);
            pv.addView(c1, l1);
            View c2 = new View(this); c2.setBackground(round(pc[1], 5));
            FrameLayout.LayoutParams l2 = new FrameLayout.LayoutParams((int) (40 * s), (int) (34 * s)); l2.leftMargin = (int) (52 * s); l2.topMargin = (int) (8 * s);
            pv.addView(c2, l2);
            View dk = new View(this); dk.setBackgroundColor(pc[4]);
            FrameLayout.LayoutParams l3 = new FrameLayout.LayoutParams(-1, (int) (14 * s)); l3.gravity = Gravity.BOTTOM;
            pv.addView(dk, l3);
            View ac = new View(this);
            GradientDrawable ag = new GradientDrawable(); ag.setShape(GradientDrawable.OVAL); ag.setColor(acc); ac.setBackground(ag);
            FrameLayout.LayoutParams l4 = new FrameLayout.LayoutParams((int) (14 * s), (int) (14 * s)); l4.leftMargin = (int) (21 * s); l4.topMargin = (int) (18 * s);
            pv.addView(ac, l4);
            cell.addView(pv, new LinearLayout.LayoutParams((int) (100 * s), (int) (64 * s)));
            TextView nm = tv((String) THEMES[i][0], 12, i == curT ? TEXT : SOFT, i == curT);
            nm.setGravity(Gravity.CENTER);
            nm.setPadding(0, (int) (5 * s), 0, 0);
            cell.addView(nm, new LinearLayout.LayoutParams((int) (108 * s), -2));
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-2, -2);
            clp.rightMargin = (int) (10 * s);
            cards.addView(cell, clp);
            cell.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                SharedPreferences.Editor e = prefs.edit().putInt("palette", ti).putInt("accent", acc);
                if (LIGHT && !"system".equals(prefs.getString("theme", "dark"))) e.putString("theme", "dark");   // un tema se ve en modo oscuro
                e.apply();
                applyTheme(); applyAccent(); rebuild();
            }});
        }
        hs.addView(cards);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(-1, -2);
        hlp.topMargin = (int) (10 * s);
        ((LinearLayout) thr.getParent()).addView(hs, ((LinearLayout) thr.getParent()).indexOfChild(thr) + 1, hlp);
        LinearLayout a = section(body, "Color de acento");
        LinearLayout r = rowBase(a, "Color", "Botones, anillo del reproductor, ruta y etiquetas");
        LinearLayout dots = new LinearLayout(this);
        int cur = prefs.getInt("accent", 0xFFFE3211);
        for (int i = 0; i < ACCENT_COLORS.length; i++) {
            final int col = ACCENT_COLORS[i];
            View d = new View(this);
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            g.setColor(col);
            if (col == cur) g.setStroke((int) (3 * s), TEXT);
            d.setBackground(g);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams((int) (28 * s), (int) (28 * s));
            lp.leftMargin = (int) (8 * s);
            dots.addView(d, lp);
            d.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                prefs.edit().putInt("accent", col).apply(); applyAccent(); rebuild();
            }});
        }
        r.addView(dots);
        LinearLayout tx = section(body, "Texto");
        segmented(tx, "Tamaño de la letra", "Para leer mejor de lejos o que quepa más", new String[]{"S", "M", "L", "XL"}, prefs.getInt("font_size", 1), new IntCb() { public void on(int i) {
            prefs.edit().putInt("font_size", i).apply(); rebuild(); showSettings(settingsCat);
        }});
        LinearLayout ic = section(body, "Íconos");
        String dstyle = prefs.getString("dock_style", "circle");
        segmented(ic, "Íconos de la barra", "Apps: el ícono de la app que abre cada botón (radio, cámara…). Colores: un color por botón",
                extrasOn() ? new String[]{"StradaOS", "Apps", "Colores", "أزرار عريضة"} : new String[]{"StradaOS", "Apps", "Colores"},
                "apps".equals(dstyle) ? 1 : "color".equals(dstyle) ? 2 : "bar".equals(dstyle) ? 3 : 0, new IntCb() { public void on(int i) {
            prefs.edit().putString("dock_style", i == 1 ? "apps" : i == 2 ? "color" : i == 3 ? "bar" : "circle").apply(); rebuild(); showSettings(settingsCat);
        }});
        final List<String[]> packs = IconPack.installed(this);
        String curPack = prefs.getString("icon_pack", "");
        String curLabel = I18n.t("Ninguno");
        for (String[] pk : packs) if (pk[0].equals(curPack)) curLabel = pk[1];
        segmented(ic, "لون الأزرار", "لون خفيف من كل أيقونة على شكل توهّج وحافة، والقاعدة الغامقة زي ما هي",
                new String[]{"بدون", "هادية", "أقوى"}, Math.max(0, Math.min(2, prefs.getInt("dock_color", 2))), new IntCb() { public void on(int i) {
            prefs.edit().putInt("dock_color", i).apply(); rebuild(); showSettings(settingsCat);
        }});
        row(ic, "Pack de íconos", packs.isEmpty() ? "Instala uno (los de Nova o ADW sirven) y elígelo aquí" : "Cambia los íconos de la barra y del cajón de apps",
            curLabel, new Runnable() { public void run() {
                if (packs.isEmpty()) { toast("No hay packs de íconos instalados"); return; }
                String[] names = new String[packs.size() + 1];
                names[0] = I18n.t("Ninguno (íconos de siempre)");
                int sel = 0;
                String cp = prefs.getString("icon_pack", "");
                for (int i = 0; i < packs.size(); i++) { names[i + 1] = packs.get(i)[1]; if (packs.get(i)[0].equals(cp)) sel = i + 1; }
                new TB(Main.this, dlg()).raw()
                    .setTitle(I18n.t("Pack de íconos"))
                    .setSingleChoiceItems(names, sel, new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
                        d.dismiss();
                        if (w == 0) prefs.edit().remove("icon_pack").apply();
                        else {
                            String pk = packs.get(w - 1)[0];
                            IconPack ip = IconPack.get(Main.this, pk);
                            if (ip == null) { toast("Ese pack no trae la lista de íconos (appfilter)"); return; }
                            prefs.edit().putString("icon_pack", pk).apply();
                            if (!"apps".equals(prefs.getString("dock_style", "circle"))) prefs.edit().putString("dock_style", "apps").apply();
                            toast(I18n.t("Pack listo: {} íconos").replace("{}", String.valueOf(ip.size())));
                        }
                        rebuild(); showSettings(settingsCat);
                    }})
                    .show();
            }});
    }

    /** Pantalla de inicio: qué tarjetas se ven, el mapa y la barra de arriba. */
    private void catHome(LinearLayout body) {
        if (extrasOn()) {   // Elsadek Car: primero, para encontrarlo fácil
            LinearLayout sp = section(body, "Pantalla dividida");
            toggle(sp, "Navegador al lado de la música", "Al abrir Anghami, YouTube… el navegador se abre de tu lado y la app del otro lado",
                prefs.getBoolean("split_on", false), new IntCb() { public void on(int i) {
                prefs.edit().putBoolean("split_on", i == 1).apply(); showSettings(settingsCat); }});
            int sr = prefs.getInt("split_ratio", 50);
            segmented(sp, "Espacio de la app de música o video", null, new String[]{"Un tercio", "La mitad", "Dos tercios"}, sr <= 34 ? 0 : sr >= 66 ? 2 : 1, new IntCb() { public void on(int i) {
                prefs.edit().putInt("split_ratio", i == 0 ? 33 : i == 2 ? 67 : 50).apply(); showSettings(settingsCat); }});
            segmented(sp, "El navegador va", null, new String[]{"A la izquierda (conductor)", "A la derecha"}, "right".equals(prefs.getString("split_side", "left")) ? 1 : 0, new IntCb() { public void on(int i) {
                prefs.edit().putString("split_side", i == 1 ? "right" : "left").apply(); showSettings(settingsCat); }});
            row(sp, "Apps que dividen la pantalla", null, null, new Runnable() { public void run() { pickSplitApps(); } });
            row(sp, "App de navegación preferida", null, autoLabel("nav_app", NAV_PKGS, "Toca para elegir"), new Runnable() { public void run() { pickFor("nav_app", "Navegación"); } });
            row(sp, freeformOk(this) ? "La pantalla permite dividirse" : "La pantalla todavía no permite dividirse",
                freeformOk(this) ? null : "Ajustes de Android → Opciones de desarrollador → «Habilitar ventanas de forma libre» y «Forzar actividades redimensionables», y reinicia", null, null);
            row(sp, "Probar ahora", null, null, new Runnable() { public void run() { splitTest(); } });
            LinearLayout ob = section(body, "قطعة الكشف (OBD)");
            String om = prefs.getString("obd_mac", "");
            row(ob, "اختار القطعة", "قطعة ELM327 أو Vgate في فيشة الـ OBD. اعملها «إقران» الأول من بلوتوث أندرويد (الباسورد غالبًا 1234 أو 0000)",
                om.length() == 0 ? "اضغط للاختيار" : prefs.getString("obd_name", om), new Runnable() { public void run() { pickObd(); } });
            toggle(ob, "قراية القطعة وتنبيهاتها", "فولت البطارية وشحن الدينامو وحرارة الموتور، مع تنبيه بالصوت", prefs.getBoolean("obd_on", true), new IntCb() { public void on(int i) {
                prefs.edit().putBoolean("obd_on", i == 1).apply(); obdSync(); rebuild(); }});
            row(ob, "اختبار القطعة", Obd.status, null, new Runnable() { public void run() { obdTest(); } });
            // البروتوكول: تلقائي في الأصل، ومتفرض لو القطعة مش لاقية العربية لوحدها
            final int[] PROTOS = {0, 3, 5, 6, 7, 1, 2};
            String[] PNAMES = {"تلقائي", "ISO 9141-2", "KWP سريع", "CAN 11/500", "CAN 29/500", "J1850 PWM", "J1850 VPW"};
            int cur = prefs.getInt("obd_proto", 0), psel = 0;
            for (int i = 0; i < PROTOS.length; i++) if (PROTOS[i] == cur) psel = i;
            choice(ob, "بروتوكول القطعة", "سيبها «تلقائي» إلا لو القطعة مش عارفة تلاقي العربية، أو جرّب «جرّب كل البروتوكولات» تحت", PNAMES, psel, new IntCb() { public void on(int i) {
                prefs.edit().putInt("obd_proto", PROTOS[i]).apply();
                Extras.diag(prefs, "بروتوكول القطعة اتظبط: ATSP" + PROTOS[i]);
                Obd.stop(); obdSync(); rebuild();
            }});
            row(ob, "جرّب كل البروتوكولات", "بيلف على بروتوكولات ELM327 ويسأل كل واحد: بيقول البروتوكول الشغال، أو إن القطعة مش شايفة العربية", null, new Runnable() { public void run() { obdSweep(); } });
            row(ob, "امسح كل القرايات", "بيبعت كل القرايات القياسية المهمة ويقول: متاح (بالقيمة) / مش مدعوم / مفيش رد — وتقرير تنسخه", null, new Runnable() { public void run() { obdScan(); } });
            row(ob, "أمر يدوي للقطعة", "تبعت أمر زي 0100 أو ATI وتشوف رد القطعة حرفيًا", null, new Runnable() { public void run() { obdRaw(); } });
            // الفولت: القطعة بتقيس كهربا مدخلها هي (بتطلع غلط في النسخ المقلدة) — المستخدم بيعايرها بفولتميتر مرة واحدة
            row(ob, "تصحيح الفولت", "القطعة بتقول فولت غلط؟ اقرا الحقيقي من فولتميتر على البطارية واكتبه هنا مرة واحدة، والتطبيق يطرح الفرق من كل قراية",
                Obd.voltFromCar ? "من الكمبيوتر (0142) — مش محتاج تصحيح"
                    : prefs.getBoolean("obd_volt_cal", false) ? String.format(java.util.Locale.US, "%+.1f V", prefs.getFloat("obd_volt_off", 0f)) : "مش معاير",
                new Runnable() { public void run() { voltCal(); } });
            row(ob, "حاسبة التفويلة (بنزين)", "بديل مستوى الوقود اللي العربية مش بتديه: كيلو/لتر ولتر/١٠٠ كم وتكلفة الكيلو من تفويلاتك",
                fuelLastKml(), new Runnable() { public void run() { fuelCalc(); } });
            // اللي القطعة نفسها بتقول إنها بتديه — مش تخمين: لو قراية مش موجودة بتظهر هنا ناقصة
            row(ob, "القراءات اللي بتديها القطعة", "لفّات الموتور وحرارته والسرعة والوقود — اللي العربية بترد عليه فعلاً",
                Obd.pidsText.length() == 0 ? "—" : Obd.pidsText, null);
            if (om.length() > 0) row(ob, "افحص أعطال الموتور (Check Engine)", "بيقرا الأعطال المتسجلة في كمبيوتر العربية ويقولها بالعربي", null, new Runnable() { public void run() { obdDtc(); } });
            LinearLayout cm = section(body, "الكاميرا الخلفية");
            row(cm, "فحص الكاميرا", "افتحه وارجع بالعربية مرة واحدة: بيقول إذا كانت الشاشة شايفة كاميرا، وإيه التطبيق اللي بيطلع قدام وقت الرجوع",
                null, new Runnable() { public void run() { camDiag(); } });
            LinearLayout fk = section(body, "مفاتيح الفريم والطارة");
            row(fk, FrameKeys.running ? "خدمة المفاتيح شغالة ✓" : "شغّل خدمة المفاتيح",
                FrameKeys.running ? "الزراير بتشتغل حتى والخرايط أو أنغامي قدام" : "مرة واحدة: إعدادات أندرويد ← إمكانية الوصول (Accessibility) ← «مفاتيح الفريم والطارة» ← تشغيل. من غيرها الزراير بتشتغل بس والشاشة الرئيسية قدام",
                null, new Runnable() { public void run() {
                    try { startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Throwable e) { toast("No se pudo abrir"); }
                }});
            row(fk, "اختبار الزراير وتظبيطها", "اضغط أي زرار في الفريم أو الطارة واختار هو يعمل إيه", null, new Runnable() { public void run() { keyTest(); } });
            for (String k : prefs.getAll().keySet()) {
                if (!k.startsWith("keymap_")) continue;
                final int code; try { code = Integer.parseInt(k.substring(7)); } catch (Throwable e) { continue; }
                String a0 = prefs.getString(k, "");
                if (a0.length() == 0) continue;
                row(fk, FrameKeys.name(code), "← " + keyActionName(a0), null, new Runnable() { public void run() { chooseKeyAction(code); } });
            }
        }
        if (boxW > 0 && canVertical(boxW, boxH)) {
            // Solo en pantallas casi cuadradas o verticales (en las horizontales no tiene sentido).
            final String[] lk = {"auto", "horizontal", "vertical"};
            LinearLayout ds = section(body, "Diseño");
            segmented(ds, "Diseño de la pantalla", "Automático: según la forma de la pantalla. Elige Vertical si tu pantalla es vertical y se ve chica en el medio",
                new String[]{"Automático", "Horizontal", "Vertical"},
                Math.max(0, java.util.Arrays.asList(lk).indexOf(prefs.getString("layout_mode", "auto"))), new IntCb() { public void on(int i) {
                    prefs.edit().putString("layout_mode", lk[i]).apply(); rebuild();
                }});
        }
        LinearLayout lay = section(body, "Tarjetas");
        segmented(lay, "Reproductor de música", "Ponlo del lado del conductor para tenerlo a la mano", new String[]{"Derecha", "Izquierda"},
            playerLeft ? 1 : 0, new IntCb() { public void on(int i) {
                prefs.edit().putString("player_side", i == 1 ? "left" : "right").apply(); rebuild();
            }});
        toggle(lay, "Tarjeta del reproductor", "Si la ocultas, el mapa gana espacio", showPlayer, new IntCb() { public void on(int i) {
            prefs.edit().putBoolean("show_player", i == 1).apply(); rebuild();
        }});
        toggle(lay, "Tarjeta del vehículo", "Si la ocultas, la velocidad pasa arriba y el mapa y el reproductor ganan espacio", showCar, new IntCb() { public void on(int i) {
            prefs.edit().putBoolean("show_car", i == 1).apply(); rebuild();
        }});
        toggle(lay, "Velocidad y servicio", "En la tarjeta del vehículo (o arriba si la ocultas). Apágalo si tu carro o pantalla no tiene GPS: la foto ocupa ese espacio",
            carSpeed, new IntCb() { public void on(int i) {
                prefs.edit().putBoolean("car_speed", i == 1).apply(); rebuild();
            }});
        if (carSpeed && showCar) {
            segmented(lay, "Velocímetro", "En la tarjeta del vehículo. Toma el color de acento", new String[]{"Digital", "Analógico", "Mixto"},
                prefs.getInt("speedo", 0), new IntCb() { public void on(int i) {
                    prefs.edit().putInt("speedo", i).apply(); rebuild();
                }});
            if (extrasOn()) toggle(lay, "Tablero cyber", "Neón azul y verde: velocidad grande, rpm, temperatura y gasolina (de la pieza OBD)",
                prefs.getBoolean("cyber_dash", true), new IntCb() { public void on(int i) {
                    prefs.edit().putBoolean("cyber_dash", i == 1).apply(); rebuild(); showSettings(settingsCat); }});
        }
        LinearLayout mp = section(body, "Mapa");
        final String[] connKeys = {"both", "aa", "cp", "none"};
        choice(mp, "Botones de conexión", "Con uno o ninguno, el mapa ocupa todo el espacio libre",
            new String[]{"Android Auto y CarPlay", "Solo Android Auto", "Solo CarPlay", "Ninguno"},
            Math.max(0, java.util.Arrays.asList(connKeys).indexOf(prefs.getString("conn_buttons", "both"))), new IntCb() { public void on(int i) {
                prefs.edit().putString("conn_buttons", connKeys[i]).apply(); rebuild();
            }});
        final int nbSize = prefs.getInt("nav_btn_size", 0);
        choice(mp, "Botón del navegador", "El botón redondo del mapa que abre tu app de navegación",
            new String[]{"Normal", "Grande", "Muy grande", "Oculto"}, nbSize, new IntCb() { public void on(int i) {
                prefs.edit().putInt("nav_btn_size", i).apply(); rebuild();
            }});
        if (nbSize != 3) {
            final String[] sideKeys = {"auto", "left", "right"};
            segmented(mp, "Lado del botón del navegador", "Automático: del lado del reproductor (el del conductor)",
                new String[]{"Automático", "Izquierda", "Derecha"},
                Math.max(0, java.util.Arrays.asList(sideKeys).indexOf(prefs.getString("nav_btn_side", "auto"))), new IntCb() { public void on(int i) {
                    prefs.edit().putString("nav_btn_side", sideKeys[i]).apply(); rebuild();
                }});
        }
        if (carSpeed && !showCar) {
            final boolean mg = prefs.getBoolean("map_gauge", false);
            toggle(mp, "Velocímetro sobre el mapa", "Redondo, en una esquina del mapa (en vez de la velocidad de arriba)", mg, new IntCb() { public void on(int i) {
                prefs.edit().putBoolean("map_gauge", i == 1).apply(); rebuild();
            }});
            if (mg) {
                final String[] corners = {"auto", "tl", "tr", "bl", "br"};
                choice(mp, "Esquina del velocímetro", "Automático: arriba, en el lado contrario al botón del navegador",
                    new String[]{"Automático", "Arriba a la izquierda", "Arriba a la derecha", "Abajo a la izquierda", "Abajo a la derecha"},
                    Math.max(0, java.util.Arrays.asList(corners).indexOf(prefs.getString("map_gauge_corner", "auto"))), new IntCb() { public void on(int i) {
                        prefs.edit().putString("map_gauge_corner", corners[i]).apply(); rebuild();
                    }});
                segmented(mp, "Tamaño del velocímetro", "En pantallas bajas se limita para no tapar el mapa", new String[]{"Pequeño", "Normal", "Grande"},
                    prefs.getInt("map_gauge_size", 1), new IntCb() { public void on(int i) {
                        prefs.edit().putInt("map_gauge_size", i).apply(); rebuild();
                    }});
            }
        }
        LinearLayout top = section(body, "Barra de arriba");
        if (extrasOn()) {
            LinearLayout va = section(body, "Asistente de voz");
            toggle(va, "Saludo al encender el carro", "Hora, clima, próximo adhan, recordatorios y dua del vehículo", prefs.getBoolean("greet_on", true), new IntCb() { public void on(int i) {
                prefs.edit().putBoolean("greet_on", i == 1).apply(); showSettings(settingsCat); }});
            int gg = prefs.getInt("greet_gap", 10);
            segmented(va, "Saludar después de una parada de", null, new String[]{"5 min", "10 min", "20 min", "1 h"}, gg <= 5 ? 0 : gg <= 10 ? 1 : gg <= 20 ? 2 : 3, new IntCb() { public void on(int i) {
                prefs.edit().putInt("greet_gap", i == 0 ? 5 : i == 1 ? 10 : i == 2 ? 20 : 60).apply(); showSettings(settingsCat); }});
            String dm2 = prefs.getString("dua_mode", "daily");
            segmented(va, "Dua del vehículo", null, new String[]{"No", "Una vez al día", "Cada vez"}, "off".equals(dm2) ? 0 : "always".equals(dm2) ? 2 : 1, new IntCb() { public void on(int i) {
                prefs.edit().putString("dua_mode", i == 0 ? "off" : i == 2 ? "always" : "daily").apply(); showSettings(settingsCat); }});
            toggle(va, "Dua del viaje completo", "Al empezar una ruta de más de 50 km con la navegación de StradaOS", prefs.getBoolean("dua_safar", true), new IntCb() { public void on(int i) {
                prefs.edit().putBoolean("dua_safar", i == 1).apply(); showSettings(settingsCat); }});
            int cl = prefs.getInt("speed_city", extrasOn() ? 80 : 60);
            segmented(va, "Velocidad máxima en la ciudad", "Aviso con voz. Sabe si vas por autopista con OpenStreetMap (usa internet; envía tu posición aproximada)",
                new String[]{"No", "60", "80", "100"}, cl == 0 ? 0 : cl == 80 ? 2 : cl == 100 ? 3 : 1, new IntCb() { public void on(int i) {
                prefs.edit().putInt("speed_city", i == 0 ? 0 : i == 2 ? 80 : i == 3 ? 100 : 60).apply(); showSettings(settingsCat); }});
            int lim = prefs.getInt("speed_limit", 120);
            segmented(va, "Velocidad máxima en autopista", "Si la vía tiene su límite en el mapa, se usa ese. Sin internet se usa este", new String[]{"No", "100", "120", "140"}, lim == 0 ? 0 : lim == 100 ? 1 : lim == 140 ? 3 : 2, new IntCb() { public void on(int i) {
                prefs.edit().putInt("speed_limit", i == 0 ? 0 : i == 1 ? 100 : i == 3 ? 140 : 120).apply(); showSettings(settingsCat); }});
            toggle(va, "Aviso de radares", LiveMapView.fileMap != null ? "Avisa 600 m antes de un radar que esté adelante (del mapa sin conexión)" : "Necesita el mapa sin conexión: Ajustes → Mapa y clima → Descargar el mapa de Egipto",
                prefs.getBoolean("radar_on", true), new IntCb() { public void on(int i) {
                prefs.edit().putBoolean("radar_on", i == 1).apply(); showSettings(settingsCat); }});
            toggle(va, "Aviso de cansancio", "Después de 2 horas manejando sin parar te sugiere descansar", prefs.getBoolean("fatigue_on", true), new IntCb() { public void on(int i) {
                prefs.edit().putBoolean("fatigue_on", i == 1).apply(); showSettings(settingsCat); }});
            String gw = prefs.getString("greet_why", "");
            if (gw.length() > 0) row(va, "Último saludo automático", gw, null, null);
            row(va, "Escuchar el saludo ahora", Voice.arabicOk() ? null : "Si no se oye: Ajustes de Android → Texto a voz → instala la voz árabe", null,
                new Runnable() { public void run() { greet(true); } });
        }
        toggle(top, "Horario de oración y resumen del viaje", "Arriba: el próximo adhan y lo recorrido en este viaje. Toca para ver el horario completo",
            extrasOn(), new IntCb() { public void on(int i) {
                prefs.edit().putBoolean("extras_on", i == 1).apply(); startOdo(); rebuild();
            }});
        toggle(top, "Íconos de Wi-Fi y Bluetooth", "Arriba, junto al clima. Toca para encender o apagar; déjalo presionado para abrir sus ajustes",
            prefs.getBoolean("status_icons", true), new IntCb() { public void on(int i) {
                prefs.edit().putBoolean("status_icons", i == 1).apply(); rebuild();
            }});
        String ck = prefs.getString("clock", "auto");
        segmented(top, "Formato de hora", null, new String[]{"Auto", "12 h", "24 h"}, "12".equals(ck) ? 1 : "24".equals(ck) ? 2 : 0,
            new IntCb() { public void on(int i) {
                prefs.edit().putString("clock", i == 1 ? "12" : i == 2 ? "24" : "auto").apply(); updateClock(); showSettings(settingsCat);
            }});
        // 2.22: pantalla en reposo (#27, #28), apagada por defecto
        LinearLayout idl = section(body, "Pantalla en reposo");
        final boolean idleOn = prefs.getBoolean("idle_on", false);
        toggle(idl, "Pantalla en reposo", "Si no tocas la pantalla un rato, se pone negra con la hora, la fecha y la velocidad. Un toque la quita",
            idleOn, new IntCb() { public void on(int i) {
                prefs.edit().putBoolean("idle_on", i == 1).apply(); idleReset(); showSettings(settingsCat);
            }});
        if (idleOn) {
            String[] mins = new String[IDLE_MIN.length];
            int mSel = 1;
            for (int i = 0; i < IDLE_MIN.length; i++) {
                mins[i] = I18n.t(IDLE_MIN[i] == 1 ? "1 minuto" : IDLE_MIN[i] + " minutos");
                if (IDLE_MIN[i] == prefs.getInt("idle_min", 2)) mSel = i;
            }
            choice(idl, "Después de", "Tiempo sin tocar la pantalla", mins, mSel, new IntCb() { public void on(int i) {
                prefs.edit().putInt("idle_min", IDLE_MIN[i]).apply(); idleReset(); showSettings(settingsCat);
            }});
            choice(idl, "Velocidad", "Con el diseño de velocímetro que prefieras", new String[]{"Digital", "Analógico", "Mixto", "Sin velocidad"},
                prefs.getInt("idle_speed", prefs.getInt("speedo", 0)), new IntCb() { public void on(int i) {
                    prefs.edit().putInt("idle_speed", i).apply(); showSettings(settingsCat);
                }});
            segmented(idl, "Tamaño", null, new String[]{"Normal", "Grande", "Muy grande"}, prefs.getInt("idle_size", 0), new IntCb() { public void on(int i) {
                prefs.edit().putInt("idle_size", i).apply(); showSettings(settingsCat);
            }});
            choice(idl, "Color de la letra", null, new String[]{"Blanco", "Color de acento", "Gris suave", "Ámbar"},
                prefs.getInt("idle_color", 0), new IntCb() { public void on(int i) {
                    prefs.edit().putInt("idle_color", i).apply(); showSettings(settingsCat);
                }});
            row(idl, "Ver ahora", "Toca la pantalla para volver", null, new Runnable() { public void run() { showIdle(); } });
        }
        if (SDK >= 19) {
            LinearLayout scr = section(body, "Pantalla completa");
            toggle(scr, "Ocultar la barra del sistema", "Esconde también la barra de navegación de tu pantalla (abajo o al costado). Desliza desde el borde para verla un momento",
                prefs.getBoolean("hide_navbar", false), new IntCb() { public void on(int i) {
                    prefs.edit().putBoolean("hide_navbar", i == 1).apply();
                    noImmersive = false; stormCount = 0;
                    immersive(); rebuild(); showSettings(settingsCat);
                }});
        }
    }

    private void catConnection(LinearLayout body) {
        LinearLayout c = section(body, "Celular");
        String chosen = prefs.getString("conn_app", null);
        row(c, "Cómo conectar el celular", "La app que se abre al conectar por USB", chosen != null ? labelOf(chosen) : "Preguntar",
            new Runnable() { public void run() { chooseConnection(null); } });
        row(c, "App de Android Auto", "Botón naranja de la tarjeta central", appLabel("aa", "Automática"),
            new Runnable() { public void run() { pickFor("aa", "Android Auto"); } });
        row(c, "App de CarPlay", "Requiere pantalla con CarPlay o un adaptador", appLabel("carplay", carPlayApp() != null ? labelOf(carPlayApp()) : "Ninguna"),
            new Runnable() { public void run() { pickFor("carplay", "CarPlay"); } });
        LinearLayout hl = section(body, "Ayuda");
        row(hl, "El celular dice «Ninguna aplic. funciona…»", "Cómo evitar que EasyConnection tome el USB", null,
            new Runnable() { public void run() { usbHelp(); } });
    }

    /** Barra de apps: cómo se ve la barra, qué abre cada botón y el cajón. */
    private void catDock(LinearLayout body) {
        LinearLayout lay = section(body, "Diseño de la barra");
        segmented(lay, "Barra de botones", "Lateral: los botones van al costado y todo se ve más grande en pantallas bajas como 1280×480. Oculta: el botón Apps va arriba", new String[]{"Normal", "Compacta", "Lateral", "Oculta"},
            noDock ? 3 : sideDock ? 2 : compactDock ? 1 : 0, new IntCb() { public void on(int i) {
                prefs.edit().putString("dock_mode", i == 3 ? "none" : i == 2 ? "side" : i == 1 ? "compact" : "normal").apply(); rebuild();
            }});
        toggle(lay, "إظهار شريط التطبيقات", "الشريط اللي تحت فيه تطبيقاتك (يختفي من الشاشة الرئيسية والخريطة)", prefs.getBoolean("dock_on", true), new IntCb() { public void on(int i) {
            prefs.edit().putBoolean("dock_on", i == 1).apply(); rebuild(); showSettings(settingsCat);
        }});
        segmented(lay, "الشاشة الأولى", "اللي تفتح أول ما العربية تشتغل", new String[]{"الرئيسية الجديدة", "الخريطة"},
            "map".equals(prefs.getString("home_start", "panel")) ? 1 : 0, new IntCb() { public void on(int i) {
                prefs.edit().putString("home_start", i == 1 ? "map" : "panel").apply(); rebuild();
            }});
        if (!noDock) {
            if (sideDock) {
                String rs = prefs.getString("rail_side", "auto");
                segmented(lay, "Lado de la barra lateral", "Automático: del lado del reproductor", new String[]{"Automático", "Izquierda", "Derecha"},
                    "left".equals(rs) ? 1 : "right".equals(rs) ? 2 : 0, new IntCb() { public void on(int i) {
                        prefs.edit().putString("rail_side", i == 1 ? "left" : i == 2 ? "right" : "auto").apply(); rebuild();
                    }});
            }
            toggle(lay, "Nombres de los botones", "Debajo de cada ícono de la barra", dockLabels, new IntCb() { public void on(int i) {
                prefs.edit().putBoolean("dock_labels", i == 1).apply(); rebuild();
            }});
            final String[] counts = {"4", "5", "6", "7", "8", "9", "10"};
            choice(lay, "Cantidad de botones", "«Apps» siempre queda al final", counts, dockCount - 4, new IntCb() { public void on(int i) {
                prefs.edit().putInt("dock_count", i + 4).apply(); rebuild(); showSettings(settingsCat);
            }});
            segmented(lay, "Tamaño de los íconos", null, new String[]{"Pequeño", "Normal", "Grande"}, prefs.getInt("dock_icon_size", 1), new IntCb() { public void on(int i) {
                prefs.edit().putInt("dock_icon_size", i).apply(); rebuild(); showSettings(settingsCat);
            }});
            LinearLayout c = section(body, "Botones (déjalos presionados en el inicio para cambiarlos)");
        for (int i = 0; i < dockCount; i++) {
            final int idx = i;
            String t = dockTarget(i);
            String what = t.startsWith("app:") ? "App: " + labelOf(t.substring(4)) : "Función: " + ("web".equals(t.substring(3)) ? "Navegador web" : dockFn(t.substring(3))[1]);
            row(c, "Botón " + (i + 1) + " · " + dockName(i), what, null, new Runnable() { public void run() {
                dockMenu(idx, new Runnable() { public void run() { if (settingsView != null) showSettings(settingsCat); } });
            }});
        }
        row(c, "Revisar todos los botones", "Lista rápida de qué abre cada uno, como en el asistente", null, new Runnable() { public void run() {
            reviewShortcuts(new Runnable() { public void run() { if (settingsView != null) showSettings(settingsCat); } });
        }});
        }
        LinearLayout fa = section(body, "Apps de cada función");
        String[][] items = {{"radio", "Radio"}, {"bt", "Bluetooth"}, {"cam", "Cámara"}, {"web", "Navegador web"}, {"files", "Archivos"}};
        for (final String[] it : items) {
            row(fa, it[1], null, "web".equals(it[0]) ? appLabel(it[0], "Automático") : shortcutLabel(it[0]), new Runnable() { public void run() { pickFor(it[0], it[1]); } });
        }
        row(fa, "Música Bluetooth", "La app que hace sonar el Bluetooth (se usa para pasar el sonido)", shortcutLabel("btaudio"), new Runnable() { public void run() { pickFor("btaudio", "Música Bluetooth"); } });
        LinearLayout dw = section(body, "Cajón de apps");
        int nh = hiddenApps().size();
        row(dw, "Apps ocultas", "No se ven en el cajón, pero siguen instaladas y se pueden poner en los botones", nh == 0 ? I18n.t("Ninguna") : String.valueOf(nh),
            new Runnable() { public void run() { manageHidden(new Runnable() { public void run() { if (settingsView != null) showSettings(settingsCat); } }); } });
        LinearLayout r = section(body, "Restablecer");
        row(r, "Restablecer accesos", "La barra vuelve a lo de siempre y se buscan las apps de fábrica", null, new Runnable() { public void run() {
            SharedPreferences.Editor e = prefs.edit();
            for (String k : new String[]{"radio", "bt", "cam", "files", "settings", "aa", "web", "carplay", "music_app", "nav_app"}) e.remove(k);
            for (int i = 0; i < 10; i++) e.remove("dock_" + i).remove("dock_" + i + "_name");
            e.apply();
            toast("Accesos restablecidos");
            refreshStates();
            rebuild();
            showSettings(settingsCat);
        }});
    }

    private void catMapWeather(LinearLayout body) {
        LinearLayout w = section(body, "Clima");
        toggle(w, "Mostrar el clima", "Arriba, junto al saludo (necesita internet)", prefs.getBoolean("weather_on", true), new IntCb() { public void on(int i) {
            prefs.edit().putBoolean("weather_on", i == 1).apply(); refreshWeatherNow(); showSettings(settingsCat);
        }});
        segmented(w, "Unidad", null, new String[]{"°C", "°F"}, "F".equals(prefs.getString("temp_unit", "C")) ? 1 : 0, new IntCb() { public void on(int i) {
            prefs.edit().putString("temp_unit", i == 1 ? "F" : "C").apply(); refreshWeatherNow(); showSettings(settingsCat);
        }});
        String manual = prefs.getString("city_manual", "");
        row(w, "Ciudad", "Vacío = automática por GPS", manual.length() > 0 ? manual : (weatherNow != null && weatherNow.city != null ? weatherNow.city + " (GPS)" : "Automática"),
            edit("city_manual", "Ciudad (vacío = automática por GPS)", ""));
        LinearLayout mo = section(body, "Mapa");
        LinearLayout ml = mo, nv = mo;
        segmented(mo, "El mapa apunta", "Según tu dirección: gira con el carro mientras te mueves", new String[]{"Norte arriba", "Según tu dirección"},
            prefs.getBoolean("map_heading", false) ? 1 : 0, new IntCb() { public void on(int i) {
                prefs.edit().putBoolean("map_heading", i == 1).apply(); LiveMapView.headingUp = i == 1;
                if (liveMap != null) liveMap.invalidate(); showSettings(settingsCat);
            }});
        toggle(ml, "Mapa en vivo", "Apágalo si la pantalla va lenta: queda un mapa de adorno y el velocímetro sigue funcionando", prefs.getBoolean("map_live", true), new IntCb() { public void on(int i) {
            prefs.edit().putBoolean("map_live", i == 1).apply(); rebuild(); showSettings(settingsCat);
        }});
        row(nv, "App de navegación preferida", "Se abre con el botón del mapa (Waze, Maps, OsmAnd… o integrada en el mapa)", autoLabel("nav_app", NAV_PKGS, "Toca para elegir"),
            new Runnable() { public void run() { pickFor("nav_app", "Navegación"); } });
        final boolean navIn = "internal".equals(prefs.getString("nav_app", null));
        if (navIn) {
            toggle(nv, "Voz de navegación", "Indicaciones paso a paso habladas durante el recorrido", prefs.getBoolean("nav_voice", true), new IntCb() { public void on(int i) {
                prefs.edit().putBoolean("nav_voice", i == 1).apply(); showSettings(settingsCat);
            }});
            toggle(nv, "Tráfico en vivo", "Muestra congestión en el mapa y evita trancones (usa clave gratis de TomTom)", prefs.getBoolean("map_traffic", false), new IntCb() { public void on(int i) {
                prefs.edit().putBoolean("map_traffic", i == 1).apply();
                LiveMapView.clearTrafficCache();
                if (liveMap != null) liveMap.invalidate();
                showSettings(settingsCat);
            }});
            String ttKey = prefs.getString("tomtom_key", "").trim();
            row(nv, "Clave gratis de TomTom", "Para capas de tráfico y rutas con tráfico (regístrate gratis en developer.tomtom.com)",
                ttKey.length() > 0 ? "Configurada" : "Ninguna",
                edit("tomtom_key", "Clave API gratis de TomTom", ""));
        }
        LinearLayout m = mo;
        segmented(m, "Brillo del mapa", "Solo en modo oscuro", new String[]{"Bajo", "Medio", "Alto"}, prefs.getInt("map_bright", 1), new IntCb() { public void on(int i) {
            prefs.edit().putInt("map_bright", i).apply(); rebuild();
        }});
        if (extrasOn()) {
            toggle(m, "Mapa neón", "Azul marino con calles de colores y edificios en 3D", prefs.getBoolean("map_neon", true), new IntCb() { public void on(int i) {
                prefs.edit().putBoolean("map_neon", i == 1).apply(); LiveMapView.clearMem(); rebuild();
            }});
            toggle(m, "Mapa en 3D", "El mapa inclinado, como en la navegación del celular", prefs.getBoolean("map_3d", true), new IntCb() { public void on(int i) {
                prefs.edit().putBoolean("map_3d", i == 1).apply(); rebuild();
            }});
            toggle(m, "مباني مجسّمة على الخريطة المباشرة", "بتظهر لما الخريطة تكون مائلة ومقرّبة وفيه بيانات مباني من OpenFreeMap", prefs.getBoolean("map_live_buildings", true), new IntCb() { public void on(int i) {
                prefs.edit().putBoolean("map_live_buildings", i == 1).apply(); rebuild();
            }});
        }
        if (navIn) {
            LinearLayout nvp = section(body, "Navegación");
            toggle(nvp, "Evitar peajes", "Intenta evitar vías de peaje al calcular la ruta", prefs.getBoolean("nav_avoid_tolls", false), new IntCb() { public void on(int i) {
                prefs.edit().putBoolean("nav_avoid_tolls", i == 1).apply(); showSettings(settingsCat);
            }});
            toggle(nvp, "Evitar autopistas", "Intenta evitar autopistas o vías rápidas", prefs.getBoolean("nav_avoid_motorways", false), new IntCb() { public void on(int i) {
                prefs.edit().putBoolean("nav_avoid_motorways", i == 1).apply(); showSettings(settingsCat);
            }});
            toggle(nvp, "Rutas alternativas", "Muestra 2 o 3 opciones de ruta antes de iniciar", prefs.getBoolean("nav_alternatives", true), new IntCb() { public void on(int i) {
                prefs.edit().putBoolean("nav_alternatives", i == 1).apply(); showSettings(settingsCat);
            }});
            toggle(nvp, "Mostrar hora de llegada", "Muestra la hora estimada en lugar del tiempo restante", prefs.getBoolean("nav_eta_clock", false), new IntCb() { public void on(int i) {
                prefs.edit().putBoolean("nav_eta_clock", i == 1).apply(); updateNavHud(); showSettings(settingsCat);
            }});
        }
        LinearLayout off = section(body, "Mapa sin conexión");
        LiveMapView.loadFile(this);
        String mf = prefs.getString("map_file", "");
        row(off, "Archivo del mapa", "Un archivo .map (p. ej. colombia.map) en la memoria de la pantalla o en una USB: el mapa se ve sin internet",
            mf.length() == 0 ? "Ninguno" : LiveMapView.fileMap != null ? new File(mf).getName() : "Error",
            new Runnable() { public void run() { pickMapFile(); } });
        if (mf.length() > 0) {
            row(off, LiveMapView.fileMap != null ? LiveMapView.fileMap.describe() : I18n.t("No se pudo abrir: " + LiveMapView.fileErr),
                "Toca para dejar de usarlo o borrarlo", null, new Runnable() { public void run() { mapFileOptions(); } });
        }
        if (extrasOn() && !new File(prefs.getString("map_file", "")).getName().equals("egypt.map"))
            row(off, "Descargar el mapa de Egipto", "Una sola vez (unos 200 MB, mejor con WiFi). Después: mapa sin internet en el desierto y avisos de radares", null,
                new Runnable() { public void run() {
                    if (MapDownload.running) { downloadOptions(); return; }
                    MapDownload.start(Main.this, "africa/egypt.map", "مصر");
                    toast("Descargando el mapa de Egipto…");
                    refreshDownloadStatus();
                }});
        row(off, "Descargar un mapa", "Elige tu país: se descarga gratis de OpenStreetMap (mapsforge) y se usa sin internet", null,
            new Runnable() { public void run() {
                if (MapDownload.running || MapDownload.paused(Main.this)) downloadOptions(); else chooseMapToDownload("");
            }});
        dlStatusTv = tv("", 13, RED, true);
        dlStatusTv.setPadding((int) (18 * s), (int) (4 * s), (int) (18 * s), (int) (12 * s));
        off.addView(dlStatusTv);
        refreshDownloadStatus();
        row(off, "¿Dónde consigo el mapa?", "Mapas gratis de OpenStreetMap por país", null, new Runnable() { public void run() { mapHowTo(); } });
        m = section(body, "Avanzado");
        row(m, "Diagnóstico del mapa", "Fuentes probadas y errores", null, new Runnable() { public void run() {
            new TB(Main.this, dlg()).setTitle("Diagnóstico del mapa")
                .setMessage(mapDiag()).setPositiveButton("OK", null).show();
        }});
        row(m, "Fuente del mapa (avanzado)", "URL propia con {z}/{x}/{y}", prefs.getString("map_url", "").length() > 0 ? "Personalizada" : "Automática",
            edit("map_url", "URL de teselas {z}/{x}/{y} (vacío = automático)", ""));
        if (navIn) {
            row(m, "Capa de tráfico propia (avanzado)", "URL transparente de tráfico con {z}/{x}/{y}", prefs.getString("traffic_url", "").trim().length() > 0 ? "Personalizada" : "Automática",
                edit("traffic_url", "URL capa de tráfico {z}/{x}/{y} (vacío = automático)", ""));
            row(m, "Servidor de rutas OSRM (avanzado)", "URL propia compatible con OSRM (vacío = automático)",
                prefs.getString("nav_route_url", "").trim().length() > 0 ? "Personalizada" : "Automática",
                edit("nav_route_url", "URL servidor OSRM (vacío = automático)", ""));
            toggle(m, "Compatibilidad TLS en rutas", "Para radios antiguas donde falle el HTTPS de rutas o búsqueda",
                prefs.getBoolean("nav_tls_compat", false), new IntCb() { public void on(int i) {
                    prefs.edit().putBoolean("nav_tls_compat", i == 1).apply(); showSettings(settingsCat);
                }});
        }
    }

    private TextView dlStatusTv;
    private final Runnable dlTicker = new Runnable() { public void run() { refreshDownloadStatus(); } };

    /** Muestra el avance de la descarga debajo de «Descargar un mapa» (se actualiza cada segundo). */
    private void refreshDownloadStatus() {
        h.removeCallbacks(dlTicker);
        if (dlStatusTv == null || settingsView == null || dlStatusTv.getParent() == null) return;
        String st = MapDownload.status(this);
        dlStatusTv.setText(st == null ? "" : st);
        dlStatusTv.setVisibility(st == null ? View.GONE : View.VISIBLE);
        if (MapDownload.running) h.postDelayed(dlTicker, 1000);
    }

    /** Lista de continentes / países del servidor de mapas. */
    private boolean askedWrite;

    private void chooseMapToDownload(final String folder) {
        // Android 6–9: permiso para guardar en Download/StradaOS (se pide una sola vez). Android 10+ no lo tiene para
        // StradaOS: el mapa va a la carpeta propia de la app, sin pedir nada.
        if (folder.length() == 0 && SDK >= 23 && SDK <= 28 && !askedWrite
                && checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            askedWrite = true;
            requestPermissions(new String[]{android.Manifest.permission.WRITE_EXTERNAL_STORAGE}, REQ_STORAGE_W);
            return;
        }
        toast("Cargando la lista de mapas…");
        new Thread(new Runnable() { public void run() {
            Net.init(Main.this);
            java.util.List<MapDownload.Entry> list = null;
            String err = null;
            try { list = MapDownload.list(folder); } catch (Throwable e) { err = e instanceof java.net.UnknownHostException ? I18n.t("sin internet") : String.valueOf(e.getMessage()); }
            final java.util.List<MapDownload.Entry> fl = list;
            final String fe = err;
            h.post(new Runnable() { public void run() {
                if (isFinishing()) return;
                if (fl == null) {
                    new TB(Main.this, dlg()).setTitle("No se pudo cargar la lista de mapas")
                        .setMessage(fe + "\n\n" + I18n.t("Revisa la conexión a internet e inténtalo de nuevo."))
                        .setPositiveButton("OK", null).show();
                    return;
                }
                showMapList(folder, fl);
            }});
        }}).start();
    }

    private void showMapList(final String folder, final java.util.List<MapDownload.Entry> list) {
        String[] items = new String[list.size()];
        java.text.DateFormat df = I18n.latin(java.text.DateFormat.getDateInstance(java.text.DateFormat.SHORT, I18n.loc));
        for (int i = 0; i < items.length; i++) {
            MapDownload.Entry e = list.get(i);
            if (e.dir) items[i] = e.name + (folder.length() > 0 ? "  ·  " + I18n.t("por regiones") : "") + "  ›";
            else {
                String date = e.date;
                try { date = df.format(new SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(e.date)); } catch (Throwable ignored) { }
                items[i] = e.name + "  ·  " + MapDownload.mb(e.size) + "  ·  " + date;
            }
        }
        android.app.AlertDialog.Builder b = new TB(this, dlg()).setTitle(folder.length() == 0 ? "Elige el continente" : "Elige el mapa")
            .setItems(items, new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
                MapDownload.Entry e = list.get(w);
                if (e.dir) chooseMapToDownload(e.path); else confirmDownload(e);
            }});
        b.setNegativeButton("Cancelar", null);
        b.show();
    }

    private void confirmDownload(final MapDownload.Entry e) {
        File dir = MapDownload.folder(this);
        long free = MapDownload.free(dir.getParentFile() != null && !dir.exists() ? dir.getParentFile() : dir);
        String where = dir.getAbsolutePath().replace(android.os.Environment.getExternalStorageDirectory().getAbsolutePath(), I18n.t("memoria"));
        String msg = I18n.t("Tamaño") + ": " + MapDownload.mb(e.size) + "\n" + I18n.t("Se guarda en") + ": " + where
            + (free >= 0 ? "\n" + I18n.t("Espacio libre") + ": " + MapDownload.mb(free) : "")
            + "\n\n" + I18n.t("Usa datos: mejor con WiFi o un plan amplio. Puedes seguir usando la pantalla; si se corta la señal o la apagas, la descarga continúa después.");
        boolean noRoom = free >= 0 && free < e.size + 20L * 1024 * 1024;
        android.app.AlertDialog.Builder b = new TB(this, dlg()).setTitle(I18n.t("Descargar") + " " + e.name).setMessage(noRoom ? msg + "\n\n⚠ " + I18n.t("No hay espacio suficiente en la memoria.") : msg)
            .setNegativeButton("Cancelar", null);
        if (!noRoom) b.setPositiveButton("Descargar", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
            prefs.edit().putBoolean("map_dl_user_paused", false).apply();
            MapDownload.start(Main.this, e.path, e.name);
            toast("Descargando el mapa… puedes seguir usando la pantalla");
            refreshDownloadStatus();
        }});
        b.show();
    }

    /** Descarga en curso o en pausa: pausar, continuar o cancelar. */
    private void downloadOptions() {
        final boolean run = MapDownload.running;
        android.app.AlertDialog.Builder b = new TB(this, dlg()).setTitle(run ? "Descarga en curso" : "Descarga en pausa").setMessage(MapDownload.status(this));
        if (run) b.setPositiveButton("Pausar", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
            prefs.edit().putBoolean("map_dl_user_paused", true).apply();
            MapDownload.stop(false);
        }});
        else b.setPositiveButton("Continuar", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
            prefs.edit().putBoolean("map_dl_user_paused", false).apply();
            MapDownload.resume(Main.this);
            refreshDownloadStatus();
        }});
        b.setNeutralButton("Cancelar descarga", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
            if (MapDownload.running) MapDownload.stop(true);
            else {
                String dest = prefs.getString("map_dl_dest", "");
                if (dest.length() > 0) new File(dest + ".part").delete();
                prefs.edit().remove("map_dl_path").remove("map_dl_name").remove("map_dl_dest").remove("map_dl_etag").remove("map_dl_total").apply();
                MapDownload.error = null;
            }
            toast("Descarga cancelada");
            if (settingsView != null) { rebuild(); showSettings(settingsCat); }
        }});
        b.setNegativeButton("Cerrar", null);
        b.show();
    }

    /** Mapa en uso: dejar de usarlo o, si lo descargó StradaOS, borrarlo. */
    private void mapFileOptions() {
        final File f = new File(prefs.getString("map_file", ""));
        File dir = MapDownload.folder(this);
        boolean ours = f.getParentFile() != null && f.getParentFile().equals(dir);
        android.app.AlertDialog.Builder b = new TB(this, dlg()).setTitle(f.getName())
            .setMessage(ours ? "Este mapa lo descargó StradaOS. Puedes dejar de usarlo o borrarlo para liberar espacio." : "Puedes dejar de usar este mapa (el archivo no se borra).")
            .setPositiveButton("Dejar de usarlo", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
                prefs.edit().remove("map_file").apply();
                LiveMapView.loadFile(Main.this);
                toast("Mapa sin conexión quitado");
                rebuild(); showSettings(settingsCat);
            }})
            .setNegativeButton("Cancelar", null);
        if (ours) b.setNeutralButton("Borrar el archivo", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
            prefs.edit().remove("map_file").apply();
            LiveMapView.loadFile(Main.this);
            f.delete();
            toast("Mapa borrado");
            rebuild(); showSettings(settingsCat);
        }});
        b.show();
    }

    /** Fin de una descarga (correcta o con error). */
    private void onMapDownloadFinished() {
        if (MapDownload.error != null) {
            toast(I18n.t("Descarga en pausa") + ": " + MapDownload.error);
        } else if (MapDownload.finishedOk && LiveMapView.fileMap != null) {
            MapDownload.finishedOk = false;
            toast("Mapa descargado y listo: " + LiveMapView.fileMap.file.getName());
            rebuild();
            if (settingsView != null) showSettings(settingsCat);
            return;
        }
        refreshDownloadStatus();
    }

    /** Ayuda: de dónde bajar un mapa .map y dónde ponerlo. */
    private void mapHowTo() {
        new TB(this, dlg()).setTitle("Mapa sin conexión")
            .setMessage("1. En un computador o celular, descarga el mapa de tu país (formato mapsforge, gratis):\ndownload.mapsforge.org/maps/v5\n\nColombia:\ndownload.mapsforge.org/maps/v5/south-america/colombia.map\n\n2. Cópialo a una memoria USB o a la carpeta Download de la pantalla.\n\n3. En Ajustes → Mapa y clima → Mapa sin conexión, toca «Archivo del mapa» y elígelo.\n\nEl mapa se usa en el inicio incluso con internet. Para actualizarlo, descarga uno nuevo y reemplaza el archivo.")
            .setPositiveButton("OK", null).show();
    }

    private static final int REQ_STORAGE = 79, REQ_STORAGE_W = 80;

    /** Busca archivos .map en la memoria y en las USB, y deja elegir uno. */
    private void pickMapFile() {
        if (SDK >= 23 && checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.READ_EXTERNAL_STORAGE}, REQ_STORAGE);
            return;
        }
        toast("Buscando mapas…");
        new Thread(new Runnable() { public void run() {
            final java.util.List<File> found = findMapFiles();
            h.post(new Runnable() { public void run() { showMapFiles(found); } });
        }}).start();
    }

    private void showMapFiles(final java.util.List<File> found) {
        if (isFinishing()) return;
        if (found.isEmpty()) {
            new TB(this, dlg()).setTitle("No se encontró ningún mapa")
                .setMessage("No hay archivos .map en la memoria de la pantalla ni en las USB conectadas. Toca «Cómo conseguirlo» para ver de dónde bajarlo.")
                .setPositiveButton("Cómo conseguirlo", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) { mapHowTo(); } })
                .setNegativeButton("Cerrar", null).show();
            return;
        }
        String[] items = new String[found.size()];
        for (int i = 0; i < items.length; i++) {
            File f = found.get(i);
            items[i] = f.getName() + "  ·  " + (f.length() / (1024 * 1024)) + " MB\n" + f.getParent();
        }
        new TB(this, dlg()).setTitle("Elige el mapa")
            .setItems(items, new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
                File f = found.get(w);
                prefs.edit().putString("map_file", f.getAbsolutePath()).apply();
                LiveMapView.loadFile(Main.this);
                if (LiveMapView.fileMap == null) {
                    prefs.edit().remove("map_file").apply();
                    new TB(Main.this, dlg()).setTitle("No se pudo usar este archivo")
                        .setMessage(LiveMapView.fileErr + "\n\n" + I18n.t("Debe ser un mapa de mapsforge (.map) copiado completo."))
                        .setPositiveButton("OK", null).show();
                    return;
                }
                toast("Mapa sin conexión listo: " + f.getName());
                rebuild();
                if (settingsView != null) showSettings(settingsCat);
            }})
            .setNegativeButton("Cancelar", null).show();
    }

    /** Archivos .map de más de 1 MB en la memoria interna, tarjetas y USB (hasta 4 carpetas de profundidad). */
    private java.util.List<File> findMapFiles() {
        java.util.LinkedHashSet<String> roots = new java.util.LinkedHashSet<String>();
        roots.add(android.os.Environment.getExternalStorageDirectory().getAbsolutePath());
        String sec = System.getenv("SECONDARY_STORAGE");
        if (sec != null) for (String r : sec.split(":")) if (r.length() > 0) roots.add(r);
        roots.add("/storage");
        roots.add("/mnt");
        java.util.ArrayList<File> out = new java.util.ArrayList<File>();
        java.util.HashSet<String> seen = new java.util.HashSet<String>();
        int[] budget = {4000};
        for (String r : roots) scanMaps(new File(r), 0, out, seen, budget);
        java.util.Collections.sort(out, new java.util.Comparator<File>() {
            public int compare(File a, File b) { return a.getName().compareToIgnoreCase(b.getName()); }
        });
        return out;
    }

    private void scanMaps(File d, int depth, java.util.List<File> out, java.util.Set<String> seen, int[] budget) {
        if (depth > 4 || budget[0]-- <= 0) return;
        String canon;
        try { canon = d.getCanonicalPath(); } catch (Throwable e) { return; }
        if (!seen.add(canon)) return;
        File[] fs;
        try { fs = d.listFiles(); } catch (Throwable e) { return; }
        if (fs == null) return;
        for (File f : fs) {
            String n = f.getName();
            if (n.startsWith(".")) continue;
            if (f.isDirectory()) {
                if (n.equals("Android") || n.equals("obb") || n.equals("asec") || n.equals("secure") || n.equals("runtime")) continue;
                scanMaps(f, depth + 1, out, seen, budget);
            } else if (n.toLowerCase(java.util.Locale.US).endsWith(".map") && f.length() > 1024 * 1024) {
                String c;
                try { c = f.getCanonicalPath(); } catch (Throwable e) { c = f.getAbsolutePath(); }
                if (seen.add(c)) out.add(f);
            }
        }
    }

    private void catMusic(LinearLayout body) {
        if (extrasOn()) {
            LinearLayout vs = section(body, "Video en la tarjeta del mapa");
            final String[] vm = {"audio", "pause"};
            choice(vs, "Con el carro andando", "Por seguridad la imagen no se ve manejando",
                new String[]{I18n.t("Solo sonido"), I18n.t("Pausar el video")}, "pause".equals(prefs.getString("video_moving", "audio")) ? 1 : 0,
                new IntCb() { public void on(int i) { prefs.edit().putString("video_moving", vm[i]).apply(); showSettings(settingsCat); }});
            final int[] lims = {5, 10, 15, 20, 30};
            String[] ln = new String[lims.length];
            int li = 2;
            for (int i = 0; i < lims.length; i++) { ln[i] = lims[i] + " km/h"; if (lims[i] == prefs.getInt("video_limit", 15)) li = i; }
            choice(vs, "Desde qué velocidad", null, ln, li, new IntCb() { public void on(int i) {
                prefs.edit().putInt("video_limit", lims[i]).apply(); showSettings(settingsCat); }});
        }
        LinearLayout ma = section(body, "App de música");
        row(ma, "App de música preferida", "Se abre al tocar el reproductor del inicio", autoLabel("music_app", MUSIC_PKGS, "Toca para elegir"),
            new Runnable() { public void run() { pickFor("music_app", "Música"); } });
        LinearLayout c = section(body, "Pista en reproducción");
        row(c, "Carátula de Android Auto", "Lee la notificación de Open Headunit (accesibilidad)", NotifArt.running ? "Activada" : "Desactivada",
            new Runnable() { public void run() { openAccessibility(); } });
        if (SDK >= 18) row(c, "Música de cualquier app", "Android 5+: acceso a notificaciones", MediaListener.connected ? "Activado" : "Desactivado",
            new Runnable() { public void run() {
                try { startActivity(new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
                catch (Throwable e) { toast("No se pudo abrir el ajuste"); }
            }});
        row(c, "Diagnóstico del reproductor", "Fuente activa, lector de notificaciones y Bluetooth", null, new Runnable() { public void run() { showPlayerDiag(); } });
        LinearLayout b = section(body, "Audio Bluetooth");
        row(b, "¿La música Bluetooth se corta o no aparece?", "Qué hacer en cada caso", null, new Runnable() { public void run() { btHelp(); } });
        toggle(b, "Volver al Bluetooth al desconectar Android Auto", "Al quitar el cable, abre un instante la app de música Bluetooth para que el sonido siga por Bluetooth",
            prefs.getBoolean("aa_off_bt", true), new IntCb() { public void on(int i) {
                prefs.edit().putBoolean("aa_off_bt", i == 1).apply(); showSettings(settingsCat);
            }});
        if (clwBt) {
            row(b, "Escuchar el Bluetooth", "En esta pantalla, toca ▶ en el inicio: StradaOS pasa el sonido a Bluetooth (por ejemplo, si venías de la radio)", null, null);
            toggle(b, "Pasar a Bluetooth al dar play en el celular (en prueba)", "Abre un instante «Audio Bluetooth» y vuelve. En algunas pantallas no detecta el play del celular",
                prefs.getBoolean("bt_auto3", false), new IntCb() { public void on(int i) {
                    prefs.edit().putBoolean("bt_auto3", i == 1).apply(); showSettings(settingsCat);
                }});
            row(b, "Probar ahora", "Abre «Audio Bluetooth» un instante y vuelve al inicio", null,
                new Runnable() { public void run() { closeSettings(); openBtAudioApp(true); } });
        } else {
            toggle(b, "Abrir la app de música Bluetooth al conectar el celular", "Para pantallas que solo dejan sonar el Bluetooth con su app abierta: la abre un momento y vuelve al inicio",
                prefs.getBoolean("bt_open_connect", false), new IntCb() { public void on(int i) {
                    prefs.edit().putBoolean("bt_open_connect", i == 1).apply(); showSettings(settingsCat);
                }});
            ComponentName cn = btMusicApp();
            row(b, "App de música Bluetooth", "La que hace sonar el Bluetooth en esta pantalla",
                cn != null ? labelOf(cn.flattenToString()) : "No encontrada",
                new Runnable() { public void run() { pickFor("btaudio", "Música Bluetooth"); } });
            segmented(b, "Tiempo antes de volver al inicio", "Súbelo si el audio se corta al volver", new String[]{"1,5 s", "2,5 s", "4 s"},
                prefs.getInt("bt_return_ms", 2500) <= 1500 ? 0 : prefs.getInt("bt_return_ms", 2500) >= 4000 ? 2 : 1, new IntCb() { public void on(int i) {
                    prefs.edit().putInt("bt_return_ms", i == 0 ? 1500 : i == 2 ? 4000 : 2500).apply(); showSettings(settingsCat);
                }});
            row(b, "Probar ahora", "Abre la app de música Bluetooth y vuelve al inicio", null,
                new Runnable() { public void run() { closeSettings(); openBtAudioApp(true); } });
        }
        LinearLayout a = section(body, "Avanzado");
        row(a, "Avisos extra de música", "Nombres de avisos (broadcast) de otros equipos", prefs.getString("extra_actions", "").length() > 0 ? "Configurados" : "Ninguno",
            edit("extra_actions", "Acciones de aviso extra (separadas por coma)", ""));
    }

    /**
     * شريط التحكم العائم: صلاحية واحدة بس محتاجة، «العرض فوق التطبيقات».
     * جملة واحدة بالمصري وبزرار واحد يوديه لإعداد أندرويد.
     */
    private void showQuickBarPermission() {
        boolean ov = QuickBar.allowed(this), bw = QuickBar.canWrite(this);
        new TB(this, dlg())
            .setTitle("إذنين صغيرين")
            .setMessage("عشان الشريط يبان فوق يوتيوب والخريطة: «العرض فوق التطبيقات». وعشان زراير السطوع: «تعديل إعدادات النظام». دوس على اللي ناقص، فعّل «السماح»، وارجع هنا.")
            .setPositiveButton(ov ? "العرض فوق التطبيقات ✓" : "العرض فوق التطبيقات", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
                openOverlaySettings();
            }})
            .setNeutralButton(bw ? "السطوع ✓" : "السطوع", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
                openWriteSettings();
            }})
            .setNegativeButton("بعدين", null)
            .show();
    }

    private void openWriteSettings() {
        if (SDK < 23) return;
        try {
            startActivity(new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + getPackageName())));
        } catch (Throwable e) {
            try { startActivity(new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS)); } catch (Throwable ignored) { }
        }
    }

    private void openOverlaySettings() {
        if (SDK < 23) return;
        try {
            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())));
        } catch (Throwable e) {
            try { startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)); } catch (Throwable ignored) { }
        }
    }

    private void catSystem(LinearLayout body) {
        // شريط التحكم العائم (2.25): زراير الشاشة اللي تحت ميتة، فالصوت والوقف من هنا فوق أي تطبيق
        LinearLayout qb = section(body, "شريط التحكم");
        final boolean qbOn = QuickBar.enabled(this);
        toggle(qb, "الشريط العائم", "رجوع، صوت أعلى وأوطى، وقف/تشغيل، اللي بعده، سطوع وشاشة سودا — فوق يوتيوب والخريطة وأي تطبيق", qbOn, new IntCb() { public void on(int i) {
            prefs.edit().putBoolean("qbar_on", i == 1).apply();
            if (i == 1 && !QuickBar.allowed(Main.this)) { showQuickBarPermission(); return; }
            QuickBar.refresh(Main.this);
            showSettings(settingsCat);
        }});
        row(qb, "صلاحية العرض فوق التطبيقات", QuickBar.allowed(this) ? "مفعّلة ✓" : "مش مفعّلة · دوس هنا واسمح", null, new Runnable() { public void run() {
            showQuickBarPermission();
        }});
        row(qb, "صلاحية السطوع", QuickBar.canWrite(this) ? "مفعّلة ✓" : "مش مفعّلة · دوس هنا واسمح", null, new Runnable() { public void run() {
            showQuickBarPermission();
        }});
        row(qb, "زرار الرجوع", FrameKeys.running ? "شغال ✓" : "محتاج تفعيل خدمة المفاتيح · دوس هنا", null, new Runnable() { public void run() {
            try { startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Throwable e) { toast("مش قادر أفتح الإعدادات"); }
        }});
        row(qb, "رجّع الشريط لمكانه", "لو سحبته بعيد أو ضاع من الشاشة", null, new Runnable() { public void run() {
            prefs.edit().remove("qbar_x").remove("qbar_y").apply();
            QuickBar.stop(Main.this);
            QuickBar.start(Main.this);
            toast("الشريط رجع لمكانه");
        }});
        LinearLayout lg = section(body, "Idioma");
        String lpref = I18n.pref(prefs);
        int li = java.util.Arrays.asList(I18n.CODES).indexOf(lpref);
        row(lg, "Idioma", "Automático: el del sistema", li >= 0 ? I18n.NAMES[li] : I18n.t("Automático"), new Runnable() { public void run() {
            final String[] opts = new String[I18n.NAMES.length + 1];
            opts[0] = I18n.t("Automático");
            System.arraycopy(I18n.NAMES, 0, opts, 1, I18n.NAMES.length);
            int sel = java.util.Arrays.asList(I18n.CODES).indexOf(I18n.pref(prefs)) + 1;
            new TB(Main.this, dlg()).raw()
                .setTitle(I18n.t("Idioma"))
                .setSingleChoiceItems(opts, sel, new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
                    d.dismiss();
                    setLanguage(w == 0 ? "auto" : I18n.CODES[w - 1]);
                    showSettings(settingsCat);
                }})
                .show();
        }});
        LinearLayout bk = section(body, "Copia de seguridad");
        long lastBk = prefs.getLong("backup_last", 0);
        row(bk, "Guardar una copia", "Ajustes, mantenimientos, kilometraje y la foto del vehículo en un archivo, en la pantalla o en una USB. Nada se sube a internet",
            lastBk > 0 ? I18n.sdf("d MMM, HH:mm").format(new Date(lastBk)) : null, new Runnable() { public void run() { backupSave(); } });
        row(bk, "Restaurar una copia", "Recupera todo después de restablecer la pantalla, o pásalo a otra pantalla", null, new Runnable() { public void run() { backupRestore(); } });
        toggle(bk, "Copia automática", "Cada vez que cambias algo se actualiza una copia en la pantalla y en la USB que esté conectada", prefs.getBoolean("backup_auto", false), new IntCb() { public void on(int i) {
            prefs.edit().putBoolean("backup_auto", i == 1).apply();
            if (i == 1) { h.removeCallbacks(autoBackup); h.postDelayed(autoBackup, 500); }
            showSettings(settingsCat);
        }});
        LinearLayout hm = section(body, "Al encender");
        final boolean def = isDefaultHome();
        row(hm, "Launcher predeterminado", "La que aparece al encender y al tocar Inicio", def ? "StradaOS ✓" : "Otra · toca para cambiar", new Runnable() { public void run() {
            if (isDefaultHome()) homeHelp(); else makeDefaultHome();
        }});
        toggle(hm, "Abrir StradaOS al encender", "Para pantallas que siempre arrancan en su menú de fábrica (Android 4 a 9)", prefs.getBoolean("boot_open", false), new IntCb() { public void on(int i) {
            prefs.edit().putBoolean("boot_open", i == 1).apply(); showSettings(settingsCat);
        }});
        // 2.21 (rvilonen-spec, #15): abrir una app al encender (la radio, para que empiece a sonar) y volver al inicio
        String bootApp = prefs.getString("boot_app", "");
        row(hm, "Abrir una app al encender", "StradaOS la abre un momento al arrancar (por ejemplo la radio, para que empiece a sonar) y vuelve al inicio",
            bootApp.length() > 0 ? labelOf(bootApp) : I18n.t("Ninguna"), new Runnable() { public void run() {
                List<String[]> extra = new ArrayList<String[]>();
                extra.add(new String[]{"none", "Ninguna", null});
                pickApp("Abrir una app al encender", extra, null, true, new TargetCb() { public void on(String t) {
                    if (t.startsWith("app:")) prefs.edit().putString("boot_app", t.substring(4)).apply();
                    else prefs.edit().remove("boot_app").apply();
                    showSettings(settingsCat);
                }});
            }});
        // Salidas (issue #9): una pantalla Android 11 quedó atrapada en StradaOS tras elegirlo como launcher desde su
        // modo fábrica (toda app, incluso la ventana de desinstalar, se abría y volvía a StradaOS).
        LinearLayout out = section(body, "Salir de StradaOS");
        row(out, "Abrir el launcher de fábrica", "Sale de StradaOS sin desinstalarlo", null, new Runnable() { public void run() { openFactoryLauncher(); } });
        row(out, "Desactivar StradaOS", "Si la pantalla quedó atrapada en StradaOS: se apaga solo, sin ventanas de Android", null, new Runnable() { public void run() { confirmDisableSelf(); } });
        row(out, "Desinstalar StradaOS", "Android pide confirmar", null, new Runnable() { public void run() { uninstallSelf(); } });
        if (getPackageName().endsWith(".debug")) {
            LinearLayout sm = section(body, "Versión de prueba");
            choice(sm, "Simular pantalla", "Para probar otros tamaños en una tablet o celular", new String[]{"Real", "1024×600", "1280×720", "1920×720", "2000×1200", "1280×480", "768×1024", "1080×1920"},
                prefs.getInt("sim_screen", 0), new IntCb() { public void on(int i) {
                    prefs.edit().putInt("sim_screen", i).apply(); rebuild(); showSettings(settingsCat);
                }});
        }
        LinearLayout c = section(body, "Equipo");
        row(c, "Ajustes del equipo", "Los ajustes de la pantalla (los de la marca si los tiene)", null, new Runnable() { public void run() {
            openSystemSettings();
        }});
        row(c, "Asistente de configuración inicial", "Nombre, vehículo, color y foto", null, new Runnable() { public void run() { closeSettings(); wizard(); } });
        LinearLayout k = section(body, "Compatibilidad");
        row(k, "Qué funciona en esta pantalla", "Cada función, desde qué Android sirve y su estado aquí", null, new Runnable() { public void run() { showCompat(); } });
        LinearLayout d = section(body, "Soporte");
        row(d, "Exportar diagnóstico", "Guarda información de las apps de audio en la memoria interna", null, new Runnable() { public void run() { runDiag(); } });
    }

    // ───────────────────────── copia de seguridad (2.21) ─────────────────────────
    // Idea de ashoksoft (Reddit): su pantalla hay que restablecerla de fábrica cada tanto y perdía el cambio de aceite,
    // el seguro y los mantenimientos. Todo va a un archivo en la memoria de la pantalla o en una USB; nada a la nube.

    private static final int REQ_BACKUP_W = 81, REQ_BACKUP_R = 82, REQ_BACKUP_CREATE = 83, REQ_BACKUP_OPEN = 84;
    private boolean askedBackupRead;

    /** Selector de archivos de Android (4.4+), para guardar o abrir la copia en cualquier carpeta o memoria. */
    private Intent backupDocIntent(boolean create) {
        if (SDK < 19) return null;
        Intent i = new Intent(create ? "android.intent.action.CREATE_DOCUMENT" : "android.intent.action.OPEN_DOCUMENT");
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType(create ? "application/json" : "*/*");
        if (create) i.putExtra(Intent.EXTRA_TITLE, Backup.name());
        try { return getPackageManager().resolveActivity(i, 0) != null ? i : null; } catch (Throwable e) { return null; }
    }

    private void backupSave() {
        // Android 6 a 9: permiso para escribir en la memoria (en Android 10+ se usa el selector de archivos)
        if (SDK >= 23 && SDK <= 28 && checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.WRITE_EXTERNAL_STORAGE}, REQ_BACKUP_W);
            return;
        }
        backupSave0();
    }

    private void backupSave0() {
        if (isFinishing()) return;
        final List<File> roots = new ArrayList<File>();
        final List<String> items = new ArrayList<String>();
        roots.add(Backup.primary());
        items.add(I18n.t("Memoria de la pantalla") + "\n" + new File(Backup.primary(), "StradaOS").getAbsolutePath());
        for (File u : Backup.removable(this)) {
            roots.add(u);
            items.add(I18n.t("Memoria USB") + "  ·  " + u.getName() + "\n" + u.getAbsolutePath());
        }
        final Intent doc = backupDocIntent(true);
        if (doc != null) items.add(I18n.t("Elegir otra carpeta…"));
        if (items.size() == 1) { backupWrite(roots.get(0)); return; }
        new TB(this, dlg()).raw().wide()
            .setTitle(I18n.t("¿Dónde guardar la copia?"))
            .setItems(items.toArray(new String[0]), new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
                if (w < roots.size()) backupWrite(roots.get(w));
                else try { startActivityForResult(doc, REQ_BACKUP_CREATE); } catch (Throwable e) { toast("No se pudo abrir el selector de archivos"); }
            }})
            .setNegativeButton(I18n.t("Cancelar"), null)
            .show();
    }

    private void backupWrite(final File root) {
        new Thread(new Runnable() { public void run() {
            File f = null;
            String err = null;
            try { f = Backup.save(Main.this, root, Backup.name(), Backup.build(Main.this)); }
            catch (Throwable e) { err = String.valueOf(e.getMessage() != null ? e.getMessage() : e); }
            final File ff = f;
            final String fe = err;
            h.post(new Runnable() { public void run() { backupSaved(ff != null ? ff.getAbsolutePath() : null, fe, root.equals(Backup.primary())); } });
        }}).start();
    }

    private void backupSaved(String where, String err, boolean onScreen) {
        if (isFinishing()) return;
        if (where == null) {
            new TB(this, dlg()).raw()
                .setTitle(I18n.t("No se pudo guardar la copia"))
                .setMessage(I18n.t("Esa memoria no dejó escribir el archivo. Prueba con otra memoria o con «Elegir otra carpeta…».") + "\n\n" + err)
                .setPositiveButton("OK", null).show();
            return;
        }
        prefs.edit().putLong("backup_last", System.currentTimeMillis()).apply();
        new TB(this, dlg()).raw()
            .setTitle(I18n.t("Copia guardada"))
            .setMessage(I18n.t("Se guardó en:") + "\n" + where + (onScreen
                ? "\n\n" + I18n.t("Al restablecer la pantalla de fábrica también se puede borrar su memoria: guarda otra copia en una USB para tenerla a salvo.")
                : ""))
            .setPositiveButton("OK", null).show();
        if (settingsView != null) showSettings(settingsCat);
    }

    /** Guardar o abrir la copia con el selector de archivos de Android. */
    private void backupDocument(final Uri uri, final boolean create) {
        new Thread(new Runnable() { public void run() {
            String text = null, err = null;
            try {
                if (create) Backup.write(getContentResolver().openOutputStream(uri), Backup.build(Main.this));
                else text = new String(Backup.readAll(getContentResolver().openInputStream(uri)), "UTF-8");
            } catch (Throwable e) { err = String.valueOf(e.getMessage() != null ? e.getMessage() : e); }
            final String ft = text, fe = err;
            h.post(new Runnable() { public void run() {
                if (isFinishing()) return;
                if (fe != null) {
                    new TB(Main.this, dlg()).raw().setTitle(I18n.t(create ? "No se pudo guardar la copia" : "No se pudo leer el archivo"))
                        .setMessage(fe).setPositiveButton("OK", null).show();
                } else if (create) {
                    prefs.edit().putLong("backup_last", System.currentTimeMillis()).apply();
                    toast("Copia guardada");
                    if (settingsView != null) showSettings(settingsCat);
                } else confirmRestore(ft);
            }});
        }}).start();
    }

    private void backupRestore() {
        if (SDK >= 23 && !askedBackupRead && checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            askedBackupRead = true;
            requestPermissions(new String[]{android.Manifest.permission.READ_EXTERNAL_STORAGE}, REQ_BACKUP_R);
            return;
        }
        backupRestore0();
    }

    private void backupRestore0() {
        if (isFinishing()) return;
        toast("Buscando copias…");
        new Thread(new Runnable() { public void run() {
            final List<Backup.Info> found = Backup.find(Main.this);
            h.post(new Runnable() { public void run() { showBackups(found); } });
        }}).start();
    }

    private void showBackups(final List<Backup.Info> found) {
        if (isFinishing()) return;
        final Intent doc = backupDocIntent(false);
        if (found.isEmpty() && doc == null) {
            new TB(this, dlg())
                .setTitle("No se encontró ninguna copia")
                .setMessage("No hay copias de StradaOS en la memoria de la pantalla ni en las USB conectadas. El archivo se llama «StradaOS-backup» y termina en .json.")
                .setPositiveButton("OK", null).show();
            return;
        }
        List<String> items = new ArrayList<String>();
        java.text.DateFormat df = I18n.sdf("d MMM yyyy, HH:mm");
        for (Backup.Info i : found) {
            items.add(df.format(new Date(i.created)) + "  ·  StradaOS " + i.version
                + (Backup.AUTO.equals(i.file.getName()) ? "  ·  " + I18n.t("automática") : "") + "\n" + i.file.getParent());
        }
        if (doc != null) items.add(I18n.t("Buscar el archivo…"));
        new TB(this, dlg()).raw().wide()
            .setTitle(I18n.t(found.isEmpty() ? "No se encontró ninguna copia" : "Elige la copia"))
            .setItems(items.toArray(new String[0]), new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
                if (w >= found.size()) {
                    try { startActivityForResult(doc, REQ_BACKUP_OPEN); } catch (Throwable e) { toast("No se pudo abrir el selector de archivos"); }
                    return;
                }
                try { confirmRestore(new String(Backup.readAll(new java.io.FileInputStream(found.get(w).file)), "UTF-8")); }
                catch (Throwable e) { toast("No se pudo leer el archivo"); }
            }})
            .setNegativeButton(I18n.t("Cancelar"), null)
            .show();
    }

    private void confirmRestore(final String json) {
        Backup.Info i = json == null ? null : Backup.peek(json);
        if (i == null) {
            new TB(this, dlg()).setTitle("No se pudo restaurar")
                .setMessage("Este archivo no es una copia de seguridad de StradaOS").setPositiveButton("OK", null).show();
            return;
        }
        String when = i.created > 0 ? I18n.sdf("d MMM yyyy, HH:mm").format(new Date(i.created)) : "—";
        String msg = I18n.t("Copia del") + " " + when + "  ·  StradaOS " + i.version
            + (i.device.length() > 0 ? "\n" + I18n.t("Pantalla:") + " " + i.device : "")
            + "\n" + I18n.t("Ajustes guardados:") + " " + i.settings + (i.photo ? "  ·  " + I18n.t("con la foto del vehículo") : "")
            + "\n\n" + I18n.t("Se reemplaza toda la configuración actual de StradaOS por la de la copia.");
        new TB(this, dlg()).raw()
            .setTitle(I18n.t("¿Restaurar esta copia?"))
            .setMessage(msg)
            .setPositiveButton(I18n.t("Restaurar"), new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
                String err = Backup.apply(Main.this, json);
                if (err != null) {
                    new TB(Main.this, dlg()).setTitle("No se pudo restaurar").setMessage(err).setPositiveButton("OK", null).show();
                    return;
                }
                reloadAll();
                toast("Copia restaurada");
            }})
            .setNegativeButton(I18n.t("Cancelar"), null)
            .show();
    }

    /** Después de restaurar: idioma, tema, color, odómetro y pantalla se vuelven a armar con lo restaurado. */
    private void reloadAll() {
        I18n.init(this, prefs);
        LiveMapView.headingUp = prefs.getBoolean("map_heading", false);
        applyTheme();
        applyAccent();
        try { lm.removeUpdates(odoListener); } catch (Throwable ignored) { }
        odoRunning = false;
        startOdo();
        weatherAt = 0;
        rebuild();
        maybeWeather();
    }

    /** Copia automática: se actualiza poco después de cada cambio (y cada media hora si solo avanzó el kilometraje). */
    private long backupDue;
    private final Runnable autoBackup = new Runnable() { public void run() {
        backupDue = 0;
        if (!prefs.getBoolean("backup_auto", false)) return;
        new Thread(new Runnable() { public void run() {
            if (Backup.auto(Main.this) > 0) prefs.edit().putLong("backup_last", System.currentTimeMillis()).apply();
        }}).start();
    }};
    private final SharedPreferences.OnSharedPreferenceChangeListener backupWatch = new SharedPreferences.OnSharedPreferenceChangeListener() {
        public void onSharedPreferenceChanged(SharedPreferences sp, String key) {
            if (key == null || Backup.skip(key) || !sp.getBoolean("backup_auto", false)) return;
            long delay = "odo_gps_m".equals(key) ? 30 * 60000L : 8000L, due = SystemClock.uptimeMillis() + delay;
            if (backupDue != 0 && backupDue <= due) return;   // ya hay una programada para antes
            backupDue = due;
            h.removeCallbacks(autoBackup);
            h.postDelayed(autoBackup, delay);
        }
    };

    // ───────────────────────── app al encender (2.21, #15) ─────────────────────────

    private static boolean bootAppDone;

    /**
     * Abre la app elegida un momento y vuelve al inicio. Solo al encender la pantalla (los primeros minutos desde
     * que arrancó Android): si StradaOS se reinicia más tarde (una actualización, un cierre) no se abre nada.
     */
    private void maybeBootApp() {
        if (bootAppDone) return;
        bootAppDone = true;
        if (SystemClock.elapsedRealtime() > 4 * 60000L) return;
        runBootApp(2000);
    }

    /**
     * Muchas pantallas no se apagan del todo con el carro: se duermen. Al despertar después de un buen rato
     * (el carro estuvo apagado) también cuenta como «encender», si StradaOS es lo que está a la vista.
     */
    private long screenOffAt;
    private final BroadcastReceiver screenReceiver = new BroadcastReceiver() {
        public void onReceive(Context c, Intent i) {
            if (Intent.ACTION_SCREEN_OFF.equals(i.getAction())) {
                screenOffAt = SystemClock.elapsedRealtime();
                h.removeCallbacks(parkCheck); parkCheck.run();   // العربية اتطفت: مكان الركنة دلوقتي
                Obd.stop();
                return;
            }
            obdSync();
            if (screenOffAt > 0 && SystemClock.elapsedRealtime() - screenOffAt > 5 * 60000L && hasWindowFocus()) runBootApp(1500);
            if (screenOffAt > 0 && SystemClock.elapsedRealtime() - screenOffAt > 10 * 60000L && extrasOn()) carStarted("pantalla");
            screenOffAt = 0;
        }
    };

    private void runBootApp(long delay) {
        final String comp = prefs.getString("boot_app", "");
        if (comp.length() == 0 || !prefs.getBoolean("setup_done", false)) return;
        h.postDelayed(new Runnable() { public void run() {
            if (isFinishing()) return;
            final ComponentName cn = ComponentName.unflattenFromString(comp);
            if (cn == null || !launchComponent(cn)) return;
            h.postDelayed(new Runnable() { public void run() {
                // si el usuario ya abrió otra cosa, no se le quita
                String now = topPackage();
                if (now != null && !now.equals(cn.getPackageName()) && !now.equals(getPackageName())) return;
                try {
                    startActivity(new Intent(Main.this, Main.class)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT));
                } catch (Throwable ignored) { }
            }}, 3500);
        }}, delay);
    }

    /** Tabla de compatibilidad: qué función sirve desde qué Android o marca de pantalla, y cómo está aquí. */
    private void showCompat() {
        StringBuilder b = new StringBuilder();
        b.append(I18n.t("Esta pantalla:")).append(" Android ").append(android.os.Build.VERSION.RELEASE).append(" (API ").append(SDK).append(")")
         .append(" · ").append(android.os.Build.MANUFACTURER).append(" ").append(android.os.Build.MODEL).append("\n");
        // «Android 8.1» → «8.1» (antes se comparaba con la palabra «Android» y el aviso salía en todas las pantallas)
        if (!android.os.Build.VERSION.RELEASE.startsWith(androidName(SDK).replace("Android ", "").replace("W", "").replace("L", "")))
            b.append(I18n.t("Ojo: la pantalla dice Android " + android.os.Build.VERSION.RELEASE + ", pero por dentro es " + androidName(SDK) + ".")).append("\n");
        b.append("\n");
        compatLine(b, "Inicio, mapa, clima, velocímetro", "Android 4.1+", true, null);
        compatLine(b, "Pista y carátula por Bluetooth", "Android 4.1+", true, clwBt ? "app Bluetooth de fábrica detectada" : "depende de la marca");
        compatLine(b, "Botón ▶ del inicio pasa el sonido a Bluetooth", "Pantallas Clinkway / Autochips", clwBt, clwBt ? "funciona aunque vengas de la radio" : "en otras marcas: «Abrir la app de música Bluetooth al conectar»");
        compatLine(b, "Pasar a Bluetooth al dar play en el celular (en prueba)", "Pantallas Clinkway / Autochips", clwBt, clwBt ? (btAutoOn() ? "activado" : "desactivado; en algunas pantallas no detecta el play del celular") : null);
        compatLine(b, "Carátula de Android Auto (Open Headunit)", "Android 4.1+ · accesibilidad", true, NotifArt.running ? "activada" : "falta activar la accesibilidad");
        compatLine(b, "Música de cualquier app (Spotify, YouTube…)", "Android 5+", SDK >= 21, SDK >= 21 ? (MediaListener.connected ? "activada" : "falta dar acceso a notificaciones") : "no disponible en " + androidName(SDK));
        compatLine(b, "Android Auto con Open Headunit", "Android 4.1+ · cable USB", true, installed(PKG_HUR) ? "Open Headunit instalado" : "falta instalar Open Headunit");
        compatLine(b, "Android Auto / CarPlay de la pantalla", "Si la pantalla lo trae", nativeProjectionApp() != null, nativeProjectionApp() != null ? labelOf(nativeProjectionApp()) : "no detectado");
        compatLine(b, "CarPlay", "Pantalla con CarPlay o adaptador USB", carPlayApp() != null, carPlayApp() != null ? labelOf(carPlayApp()) : "no detectado");
        compatLine(b, "Mapa con internet seguro (TLS 1.2)", "Android 4.1+ (StradaOS lo activa)", true, SDK < 20 ? "en Android 4.x solo algunos servidores de mapas responden" : null);
        compatLine(b, "Instalar actualizaciones desde la app", "Android 4.1+", true, SDK >= 26 ? "pide permiso «Instalar apps desconocidas»" : null);
        compatLine(b, "Íconos de Wi-Fi y Bluetooth arriba", "Android 4.1+", true, clwBt ? "Bluetooth: estado del celular desde la app de fábrica; toca para abrirla" : null);
        compatLine(b, "Tema según el modo oscuro del sistema", "Pantallas que lo cambian (p. ej. con las luces)", true,
            systemNight() ? "el sistema está en modo oscuro" : "el sistema está en modo claro");
        compatLine(b, "Copia de seguridad en un archivo (pantalla o USB)", "Android 4.1+", true, SDK >= 29 ? "en Android 10+ la carpeta se elige con el selector de archivos" : null);
        compatLine(b, "Diseño vertical", "Pantallas en vertical (tipo Tesla)", true, vertical ? "en uso"
            : canVertical(boxW, boxH) ? "se puede elegir en Ajustes → Pantalla de inicio → Diseño" : "esta pantalla es horizontal");
        b.append(I18n.t("Área útil de la pantalla:")).append(" ").append(boxW).append(" × ").append(boxH).append(" px\n");
        new TB(this, dlg()).diag().setTitle("Compatibilidad").setMessage(b.toString().trim()).setPositiveButton("OK", null).show();
    }

    private static void compatLine(StringBuilder b, String name, String needs, boolean ok, String note) {
        b.append(ok ? "✓ " : "✗ ").append(I18n.t(name)).append("\n     ").append(I18n.t("Requiere:")).append(" ").append(I18n.t(needs));
        if (note != null) b.append("\n     ").append(I18n.t("Aquí:")).append(" ").append(I18n.t(note));
        b.append("\n\n");
    }

    static String androidName(int api) {
        String[] n = {"4.1", "4.2", "4.3", "4.4", "4.4W", "5.0", "5.1", "6.0", "7.0", "7.1", "8.0", "8.1", "9", "10", "11", "12", "12L", "13", "14", "15", "16", "17"};
        int i = api - 16;
        return i >= 0 && i < n.length ? "Android " + n[i] : "API " + api;
    }

    private void btHelp() {
        new TB(this, dlg())
            .setTitle("Música Bluetooth")
            .setMessage("• Se corta al salir de la app Bluetooth: sal con el botón Inicio (la casita), no con Atrás. Atrás cierra la app de fábrica y con ella la música.\n\n• No suena hasta abrir la app Bluetooth: activa «Abrir la app de música Bluetooth al conectar el celular» (aquí mismo). Abre la app un instante y vuelve al inicio.\n\n• La canción no aparece en el inicio (Android 5 o más nuevo): activa «Música de cualquier app» arriba y dale acceso a notificaciones a StradaOS.\n\n• Revisa en Ajustes → Accesos y apps que «Música Bluetooth» sea la app Bluetooth de tu pantalla.")
            .setPositiveButton("Entendido", null)
            .show();
    }

    private void showGuardLog() {
        String t = Guard.read(this);
        if (t == null) { toast("No hay fallos registrados"); return; }
        if (t.length() > 6000) t = "…" + t.substring(t.length() - 6000);
        // el registro es para quien desarrolla StradaOS: los avisos se guardan en español, sea cual sea el idioma elegido
        TextView v = tv(I18n.t("Registro técnico para enviar al desarrollador (se guarda en español).") + "\n\n" + t, 12, TEXT, false);
        v.setSingleLine(false);
        v.setTextIsSelectable(true);
        v.setPadding((int) (16 * s), (int) (8 * s), (int) (16 * s), (int) (8 * s));
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.addView(v);
        new TB(this, dlg())
            .setTitle("Registro de fallos")
            .setView(sv)
            .setPositiveButton("OK", null)
            .setNeutralButton("Borrar", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
                Guard.clear(Main.this); toast("Registro borrado"); if (settingsView != null) showSettings(settingsCat); } })
            .show();
    }

    private void catAbout(LinearLayout body) {
        LinearLayout c = section(body, "StradaOS");
        LinearLayout r = rowBase(c, "StradaOS · Auto Head Unit UI", "Gratis y de código abierto. Una nueva vida para las pantallas Android del carro.");
        ImageView logo = new ImageView(this);
        logo.setImageBitmap(asset("logo.png"));
        r.addView(logo, 0, new LinearLayout.LayoutParams((int) (56 * s), (int) (56 * s)));
        ((LinearLayout.LayoutParams) r.getChildAt(1).getLayoutParams()).leftMargin = (int) (14 * s);
        row(c, "Versión", null, Updates.currentVersion(this), null);
        row(c, "Android de la pantalla", "Real: " + androidName(SDK) + " · ver qué funciona aquí", android.os.Build.VERSION.RELEASE + " (API " + SDK + ")", new Runnable() { public void run() { showCompat(); } });
        row(c, "Registro de fallos", "Cierres inesperados o bloqueos de StradaOS en esta pantalla", Guard.read(this) == null ? "Sin fallos" : "Ver",
            new Runnable() { public void run() { showGuardLog(); } });

        if (getResources().getBoolean(R.bool.updates_on)) catAboutUpdates(body);
        catAboutCommunity(body);
    }

    private void catAboutUpdates(LinearLayout body) {
        LinearLayout u = section(body, "Actualizaciones");
        final boolean fd = Updates.fromFdroid(this);
        if (fd) row(u, "Instalado desde " + Updates.storeName(this), "Las actualizaciones llegan por esa app", null, null);
        toggle(u, fd ? "Avisar también de versiones en GitHub" : "Comprobar actualizaciones automáticamente",
            fd ? "Opcional: las descargas de GitHub no pasan por la revisión de la tienda" : "Al abrir StradaOS con internet, una vez al día",
            prefs.getBoolean("auto_update", !fd), new IntCb() { public void on(final int i) {
                if (i == 1 && fd) {
                    new TB(Main.this, dlg()).setTitle("Actualizaciones desde GitHub")
                        .setMessage("Instalaste StradaOS desde " + Updates.storeName(Main.this) + ". Si activas esto, StradaOS revisará una vez al día las versiones publicadas en github.com/" + Updates.OWNER + "/" + Updates.REPO + " y te ofrecerá descargarlas desde ahí.\n\nEsas descargas no pasan por la revisión de la tienda. Puede que GitHub tenga una versión un poco antes que la tienda.")
                        .setPositiveButton("Activar", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
                            prefs.edit().putBoolean("auto_update", true).apply(); showSettings(settingsCat); } })
                        .setNegativeButton("Cancelar", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) { showSettings(settingsCat); } })
                        .show();
                    return;
                }
                prefs.edit().putBoolean("auto_update", i == 1).apply(); showSettings(settingsCat);
            }});
        row(u, "Canal de actualizaciones", null, fd ? Updates.storeName(this) : "GitHub Releases", null);
        long last = prefs.getLong("upd_last", 0);
        row(u, "Buscar actualizaciones", last == 0 ? "Aún no se ha comprobado"
                : "Última comprobación: " + new SimpleDateFormat("yyyy-MM-dd HH:mm", ES).format(new Date(last)), null,
            new Runnable() { public void run() { checkUpdates(true); } });
    }

    private void catAboutCommunity(LinearLayout body) {
        LinearLayout k = section(body, "Comunidad");
        row(k, "Dar una estrella en GitHub", "Ayuda a que más personas encuentren StradaOS", "★",
            new Runnable() { public void run() { linkDialog("Dar una estrella ⭐", "Abre el repositorio y toca «Star». ¡Gracias!", Updates.REPO_URL); } });
        row(k, "Donar", "Si StradaOS revivió tu pantalla, invítame un café", "☕",
            new Runnable() { public void run() { linkDialog("Apoya el proyecto ☕", "StradaOS es gratis. Las donaciones ayudan a mantenerlo y a probarlo en más pantallas.", Updates.donateUrl(Main.this)); } });
        row(k, "Reportar un problema o sugerir algo", "Crea un «issue» en GitHub (adjunta el diagnóstico)", null,
            new Runnable() { public void run() { linkDialog("Reportar un problema", "Cuenta tu modelo de pantalla y su versión de Android. Puedes adjuntar la carpeta StradaDiag (Sistema → Exportar diagnóstico).", Updates.ISSUES_URL); } });
        row(k, "Código fuente", Updates.REPO_URL.replace("https://", ""), null,
            new Runnable() { public void run() { linkDialog("Código fuente", "Licencia GPL-3.0", Updates.REPO_URL); } });

        LinearLayout l = section(body, "Créditos y licencias");
        row(l, "Licencia", "GNU General Public License v3.0", null, null);
        row(l, "Mapas", "© colaboradores de OpenStreetMap, OpenTopoMap, Esri", null, null);
        row(l, "Clima", "Open-Meteo.com (CC BY 4.0)", null, null);
        row(l, "Android Auto", "Open Headunit (GPL-3.0) · Android Auto es marca de Google", null, null);
        row(l, "Códigos QR", "QR Code generator library · Project Nayuki (MIT)", null, null);
        row(l, "Íconos", "Material Symbols (Apache 2.0)", null, null);
        row(l, "Certificados raíz", "Mozilla CA (certifi, MPL-2.0)", null, null);
    }

    // ───────────────────────── actualizaciones, estrella y donaciones ─────────────────────────

    private boolean updBusy, promptShown;

    /** Al volver al inicio: busca versión nueva (1 vez al día) o, si toca, el recuadro «¿Te gusta StradaOS?». */
    private void autoChecks() {
        if (!hasWindowFocus() || settingsView != null || drawer != null) return;
        if (!homeAsked && prefs.getBoolean("setup_done", false) && !prefs.getBoolean("home_never", false) && askDefaultHome(null)) return;
        if (oilAlert()) return;
        if (maintAlert()) return;
        long now = System.currentTimeMillis();
        boolean auto = prefs.getBoolean("auto_update", !Updates.fromFdroid(this));
        if (getPackageName().endsWith(".debug")) auto = false;   // la versión de prueba no ofrece actualizar a la normal
        if (!getResources().getBoolean(R.bool.updates_on)) auto = false;   // edición (Elsadek Car): no ofrece el APK de StradaOS
        // Elsadek Car: se revisa cada 3 h (con el ícono amarillo arriba no interrumpe); StradaOS, cada 20 h
        if (auto && now - prefs.getLong("upd_last", 0) > (extrasOn() ? 3L : 20L) * 3600 * 1000) { checkUpdates(false); return; }
        // recuadro tipo SimpMusic: tras 5 días de uso y 15 aperturas, y luego cada 45 días si eligió «Más tarde»
        int opens = prefs.getInt("opens", 0) + 1;
        long first = prefs.getLong("first_use", 0);
        SharedPreferences.Editor e = prefs.edit().putInt("opens", opens);
        if (first == 0) e.putLong("first_use", first = now);
        e.apply();
        long next = prefs.getLong("enjoy_next", first + 5L * 24 * 3600 * 1000);
        if (!promptShown && opens >= 15 && now >= next && !prefs.getBoolean("enjoy_done", false)) {
            promptShown = true;
            enjoyDialog();
        }
    }

    // ── ícono amarillo de actualización en la barra de arriba (Elsadek Car) ──
    private Updates.Release updRelease;
    private View updIcon;

    private boolean updPending() {
        String v = prefs.getString("upd_avail", "");
        return v.length() > 0 && Updates.compare(v, Updates.currentVersion(this)) > 0;
    }

    private void showUpdIcon() {
        if (updIcon != null) updIcon.setVisibility(extrasOn() && updPending() ? View.VISIBLE : View.GONE);
    }

    private void updIconTap() {
        if (updRelease != null && updRelease.apkUrl != null) { downloadUpdate(updRelease); return; }
        checkUpdates(true);   // después de reiniciar no queda el enlace: se vuelve a pedir (y abre la ventana de siempre)
    }

    private void checkUpdates(final boolean manual) {
        if (updBusy) return;
        updBusy = true;
        if (manual) toast("Buscando actualizaciones…");
        Updates.check(this, new Updates.Listener() {
            public void onResult(final Updates.Release r, final String err) {
                h.post(new Runnable() { public void run() {
                    updBusy = false;
                    if (settingsView != null && settingsCat == C_ABOUT) showSettings(C_ABOUT);
                    if (r == null && err == null) { prefs.edit().remove("upd_avail").apply(); showUpdIcon(); }
                    if (r != null) {
                        updRelease = r;
                        prefs.edit().putString("upd_avail", r.version).apply();
                        showUpdIcon();
                        // Elsadek Car: la revisión automática solo enciende el ícono amarillo (no abre ventanas manejando)
                        if (manual || (!extrasOn() && !r.version.equals(prefs.getString("upd_skip", "")))) updateDialog(r);
                    } else if (manual) {
                        if (err != null) linkDialog("No se pudo comprobar", "Esta pantalla no logró conectarse con GitHub (" + shortNetErr(err) + "). Puedes revisar las versiones desde tu celular:", Updates.RELEASES_URL);
                        else new TB(Main.this, dlg()).setTitle("Tienes la última versión (" + Updates.currentVersion(Main.this) + ")")
                            .setMessage("Fuentes consultadas:\n" + Updates.lastReport).setPositiveButton("OK", null).show();
                    }
                }});
            }
        });
    }

    private static String shortNetErr(String e) {
        if (e.contains("SSL") || e.contains("handshake")) return "cifrado no compatible";
        if (e.contains("UnknownHost")) return "sin internet";
        if (e.contains("Timeout")) return "tiempo agotado";
        return "error de red";
    }

    private void updateDialog(final Updates.Release r) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (20 * s);
        box.setPadding(pad, pad / 2, pad, 0);
        TextView v = tv("Tienes la " + Updates.currentVersion(this) + " · nueva: " + r.version, 13, MUTED, false);
        box.addView(v);
        android.widget.ScrollView sc = new android.widget.ScrollView(this);
        TextView notes = tv(Updates.plain(r.notes).length() > 0 ? Updates.plain(r.notes) : "Mejoras y correcciones.", 14, TEXT, false);
        notes.setSingleLine(false);
        notes.setPadding(0, (int) (10 * s), 0, (int) (10 * s));
        sc.addView(notes);
        box.addView(sc, new LinearLayout.LayoutParams(-1, (int) (200 * s)));
        AlertDialog.Builder b = new TB(this, dlg())
            .setTitle("Nueva versión de StradaOS")
            .setView(box);
        if (Updates.fromFdroid(this) && !prefs.getBoolean("auto_update", false)) {
            // instalada desde una tienda: se actualiza por ahí; GitHub queda como opción explícita
            v.setText(I18n.t("Tienes la " + Updates.currentVersion(this) + " · en GitHub: " + r.version
                + "\nActualiza desde " + Updates.storeName(this) + " cuando llegue. Descargar de GitHub omite la revisión de la tienda."));
            b.setPositiveButton("Entendido", null)
             .setNeutralButton("Ver en GitHub", new DialogInterface.OnClickListener() {
                 public void onClick(DialogInterface d, int w) { linkDialog("StradaOS " + r.version, "Descarga desde GitHub:", r.pageUrl); } })
             .show();
            return;
        }
        b
            .setPositiveButton(r.apkUrl != null ? "Descargar e instalar" : "Ver en GitHub", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    if (r.apkUrl != null) downloadUpdate(r); else linkDialog("StradaOS " + r.version, "Descarga la nueva versión desde:", r.pageUrl);
                }
            })
            .setNeutralButton("Omitir esta versión", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) { prefs.edit().putString("upd_skip", r.version).apply(); }
            })
            .setNegativeButton("Más tarde", null);
        b.show();
    }

    /** Descarga el APK y abre el instalador; si esta pantalla no puede conectarse, muestra el código QR. */
    private void downloadUpdate(final Updates.Release r) {
        if (!unknownSourcesOk()) return;
        final ProgressDialogLite pd = new ProgressDialogLite("Descargando StradaOS " + r.version + "…");
        new Thread(new Runnable() { public void run() {
            File out = null;
            try {
                if (r.apkUrl == null || !r.apkUrl.startsWith(Updates.APK_PREFIX)) throw new Exception("origen no permitido");
                byte[] data = Net.get(r.apkUrl, 60000);
                File dir = getExternalFilesDir(null);
                if (dir == null) dir = getFilesDir();
                dir.mkdirs();
                out = new File(dir, "StradaOS-" + r.version + ".apk");
                java.io.FileOutputStream os = new java.io.FileOutputStream(out);
                os.write(data);
                os.close();
                out.setReadable(true, false);
                if (!verifyApk(out)) {
                    Guard.log("Actualización rechazada: el APK descargado no es StradaOS firmado con la misma llave.");
                    out.delete();
                    out = null;
                }
            } catch (Throwable e) { out = null; }
            final File f = out;
            runOnUiThread(new Runnable() { public void run() {
                pd.dismiss();
                if (f != null) installFile(f, "StradaOS " + r.version);
                else linkDialog("Descárgala desde tu celular", "Esta pantalla no pudo descargar el archivo. Escanea el código, descarga el APK y pásalo por USB.", r.pageUrl);
            }});
        }}).start();
    }

    private void enjoyDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        int pad = (int) (22 * s);
        box.setPadding(pad, pad, pad, (int) (6 * s));
        ImageView logo = new ImageView(this);
        logo.setImageBitmap(asset("logo.png"));
        box.addView(logo, new LinearLayout.LayoutParams((int) (64 * s), (int) (64 * s)));
        TextView t = tv("¿Disfrutando StradaOS?", 20, TEXT, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, (int) (14 * s), 0, (int) (8 * s));
        box.addView(t);
        TextView m = tv("Si te gusta usar StradaOS, dale una estrella en GitHub. Y si revivió tu pantalla, considera invitarme un café ☕", 14, SOFT, false);
        m.setSingleLine(false);
        m.setGravity(Gravity.CENTER);
        box.addView(m);
        new TB(this, dlg())
            .setView(box)
            .setPositiveButton("Dar una estrella", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    prefs.edit().putBoolean("enjoy_done", true).apply();
                    linkDialog("Dar una estrella ⭐", "Abre el repositorio y toca «Star». ¡Gracias!", Updates.REPO_URL);
                }
            })
            .setNeutralButton("Donar", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    prefs.edit().putBoolean("enjoy_done", true).apply();
                    linkDialog("Apoya el proyecto ☕", "StradaOS es gratis. Las donaciones ayudan a mantenerlo.", Updates.donateUrl(Main.this));
                }
            })
            .setNegativeButton("Más tarde", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    prefs.edit().putLong("enjoy_next", System.currentTimeMillis() + 45L * 24 * 3600 * 1000).apply();
                }
            })
            .show();
    }

    /** Enlace con código QR: en pantallas viejas el navegador no abre GitHub, pero el celular sí. */
    private void linkDialog(String title, String msg, final String url) {
        LinearLayout box = new LinearLayout(this);
        box.setGravity(Gravity.CENTER_VERTICAL);
        int pad = (int) (20 * s);
        box.setPadding(pad, pad, pad, (int) (6 * s));
        ImageView qr = new ImageView(this);
        qr.setImageBitmap(qrBitmap(url, (int) (200 * s)));
        box.addView(qr, new LinearLayout.LayoutParams((int) (200 * s), (int) (200 * s)));
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding((int) (20 * s), 0, 0, 0);
        TextView m = tv(msg, 14, SOFT, false);
        m.setSingleLine(false);
        col.addView(m);
        TextView hint = tv("Escanéalo con la cámara de tu celular o entra a:", 12, MUTED, false);
        hint.setSingleLine(false);
        hint.setPadding(0, (int) (12 * s), 0, (int) (4 * s));
        col.addView(hint);
        TextView link = tv(url.replace("https://", ""), 13, RED, true);
        link.setSingleLine(false);
        col.addView(link);
        box.addView(col, new LinearLayout.LayoutParams(0, -2, 1f));
        new TB(this, dlg())
            .setTitle(title)
            .setView(box)
            .setPositiveButton("Abrir aquí", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
                    catch (Throwable e) { toast("No hay navegador disponible"); }
                }
            })
            .setNegativeButton("Cerrar", null)
            .show();
    }

    private static Bitmap qrBitmap(String text, int size) {
        io.nayuki.qrcodegen.QrCode q = io.nayuki.qrcodegen.QrCode.encodeText(text, io.nayuki.qrcodegen.QrCode.Ecc.MEDIUM);
        int border = 2, n = q.size + border * 2;
        int scale = Math.max(1, size / n);
        Bitmap b = Bitmap.createBitmap(n * scale, n * scale, Bitmap.Config.RGB_565);
        b.eraseColor(Color.WHITE);
        android.graphics.Canvas c = new android.graphics.Canvas(b);
        android.graphics.Paint p = new android.graphics.Paint();
        p.setColor(Color.BLACK);
        for (int y = 0; y < q.size; y++)
            for (int x = 0; x < q.size; x++)
                if (q.getModule(x, y)) c.drawRect((x + border) * scale, (y + border) * scale, (x + border + 1) * scale, (y + border + 1) * scale, p);
        return b;
    }

    // ───────────────────────── apps ─────────────────────────

    private void loadApps() {
        apps.clear();
        Intent i = new Intent(Intent.ACTION_MAIN);
        i.addCategory(Intent.CATEGORY_LAUNCHER);
        final PackageManager pm = getPackageManager();
        for (ResolveInfo r : pm.queryIntentActivities(i, 0)) {
            if (!getPackageName().equals(r.activityInfo.packageName)) apps.add(r);
        }
        final HashMap<ResolveInfo, String> labels = new HashMap<ResolveInfo, String>();
        for (ResolveInfo r : apps) labels.put(r, String.valueOf(r.loadLabel(pm)));
        Collections.sort(apps, new Comparator<ResolveInfo>() {
            public int compare(ResolveInfo a, ResolveInfo b) {
                return labels.get(a).compareToIgnoreCase(labels.get(b));
            }
        });
    }

    private boolean installed(String pkg) {
        try {
            getPackageManager().getPackageInfo(pkg, 0);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private void refreshStates() {
        if (navSearchBtn != null) {
            boolean showGo = prefs.getBoolean("map_live", true) && (extrasOn() || "internal".equals(prefs.getString("nav_app", null)))
                && !(retryDest != null && extrasOn());
            navSearchBtn.setVisibility(showGo ? View.VISIBLE : View.GONE);
        }
        if (aaBtnTv == null && cpSubTv == null) return;
        if (aaBtnTv != null) {   // 2.18: con «Solo CarPlay» no hay botón de Android Auto
            String nat = nativeProjectionApp();
            String aaSaved = prefs.getString("aa", null);
            String chosen = prefs.getString("conn_app", null);
            if (aaSaved != null) aaBtnTv.setText(labelOf(aaSaved));
            else if (chosen != null && installed(chosen)) aaBtnTv.setText(labelOf(chosen));
            else if (connCandidates().size() > 1) aaBtnTv.setText(I18n.t("Toca para elegir"));
            else if (nat != null) aaBtnTv.setText(labelOf(nat));
            else if (installed(PKG_HUR)) aaBtnTv.setText("Open Headunit · USB");
            else aaBtnTv.setText(I18n.t("Toca para instalar"));
        }
        String cpApp = carPlayApp();
        if (cpSubTv != null) cpSubTv.setText(cpApp != null ? labelOf(cpApp) : I18n.t("Pantalla o adaptador"));
        updatePlayIcon();
    }

    private ResolveInfo find(String labelKeys, String pkgKeys) {
        PackageManager pm = getPackageManager();
        if (labelKeys.length() > 0) {
            for (String k : labelKeys.split("\\|")) {
                for (ResolveInfo r : apps) {
                    String l = String.valueOf(r.loadLabel(pm)).toLowerCase(ES);
                    if (k.length() <= 2 ? l.equals(k) || l.startsWith(k + " ") : l.contains(k)) return r;
                }
            }
        }
        if (pkgKeys.length() > 0) {
            for (String k : pkgKeys.split("\\|")) {
                for (ResolveInfo r : apps) {
                    if (r.activityInfo.packageName.toLowerCase(ES).contains(k)) return r;
                }
            }
        }
        return null;
    }

    private boolean launchSaved(String key) {
        String c = prefs.getString(key, null);
        if (c == null) return false;
        try {
            ComponentName cn0 = ComponentName.unflattenFromString(c);
            if (cn0 != null) markUsed(cn0.getPackageName());
            Intent i = new Intent(Intent.ACTION_MAIN);
            i.addCategory(Intent.CATEGORY_LAUNCHER);
            i.setComponent(ComponentName.unflattenFromString(c));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
            startActivity(i);
            return true;
        } catch (Exception e) {
            prefs.edit().remove(key).apply();
            return false;
        }
    }

    private void launch(ResolveInfo r) {
        Intent i = new Intent(Intent.ACTION_MAIN);
        i.addCategory(Intent.CATEGORY_LAUNCHER);
        i.setComponent(new ComponentName(r.activityInfo.packageName, r.activityInfo.name));
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        try {
            startActivity(i);
            markUsed(r.activityInfo.packageName);
        } catch (Exception e) {
            toast("No se pudo abrir la app");
        }
    }

    // ── orden del cajón (2.22, #27): A-Z (como siempre), Z-A, usadas o instaladas recientemente, o a mano ──

    static final String[] APP_ORDERS = {"az", "za", "used", "installed", "manual"};
    static final String[] APP_ORDER_NAMES = {"A-Z", "Z-A", "Usadas recientemente", "Instaladas recientemente", "A mano"};

    /** Anota cuándo se abrió una app desde StradaOS (para «Usadas recientemente»; se guardan las últimas 60). */
    private void markUsed(String pkg) {
        if (pkg == null) return;
        java.util.LinkedHashMap<String, Long> m = usedApps();
        m.remove(pkg);
        m.put(pkg, System.currentTimeMillis());
        StringBuilder b = new StringBuilder();
        int skip = Math.max(0, m.size() - 60), n = 0;
        for (java.util.Map.Entry<String, Long> e : m.entrySet()) {
            if (n++ < skip) continue;
            if (b.length() > 0) b.append('\n');
            b.append(e.getKey()).append('\t').append(e.getValue());
        }
        prefs.edit().putString("app_used", b.toString()).apply();
    }

    private java.util.LinkedHashMap<String, Long> usedApps() {
        java.util.LinkedHashMap<String, Long> m = new java.util.LinkedHashMap<String, Long>();
        for (String l : prefs.getString("app_used", "").split("\n")) {
            int t = l.indexOf('\t');
            if (t <= 0) continue;
            try { m.put(l.substring(0, t), Long.parseLong(l.substring(t + 1))); } catch (Throwable ignored) { }
        }
        return m;
    }

    private java.util.List<String> manualOrder() {
        java.util.List<String> out = new ArrayList<String>();
        for (String k : prefs.getString("apps_manual", "").split("\n")) if (k.length() > 0) out.add(k);
        return out;
    }

    private void saveManual(java.util.List<ResolveInfo> list) {
        StringBuilder b = new StringBuilder();
        for (ResolveInfo r : list) { if (b.length() > 0) b.append('\n'); b.append(compKey(r)); }
        prefs.edit().putString("apps_manual", b.toString()).putString("apps_order", "manual").apply();
    }

    /** Ordena la lista del cajón (llega en A-Z). Lo que no tenga dato (nunca abierta, fuera del orden a mano) va al final en A-Z. */
    private void sortApps(java.util.List<ResolveInfo> list) {
        String o = prefs.getString("apps_order", "az");
        if ("za".equals(o)) { Collections.reverse(list); return; }
        final HashMap<ResolveInfo, Long> key = new HashMap<ResolveInfo, Long>();
        if ("used".equals(o)) {
            java.util.LinkedHashMap<String, Long> u = usedApps();
            for (ResolveInfo r : list) { Long t = u.get(r.activityInfo.packageName); key.put(r, t != null ? -t : 0L); }
        } else if ("installed".equals(o)) {
            PackageManager pm = getPackageManager();
            for (ResolveInfo r : list) {
                long t = 0;
                try { t = pm.getPackageInfo(r.activityInfo.packageName, 0).firstInstallTime; } catch (Throwable ignored) { }
                key.put(r, -t);
            }
        } else if ("manual".equals(o)) {
            java.util.List<String> m = manualOrder();
            for (ResolveInfo r : list) { int ix = m.indexOf(compKey(r)); key.put(r, ix >= 0 ? (long) ix - 100000 : 0L); }
        } else return;
        final HashMap<ResolveInfo, Integer> az = new HashMap<ResolveInfo, Integer>();
        for (int i = 0; i < list.size(); i++) az.put(list.get(i), i);
        Collections.sort(list, new Comparator<ResolveInfo>() {
            public int compare(ResolveInfo a, ResolveInfo b) {
                int c = key.get(a).compareTo(key.get(b));
                return c != 0 ? c : az.get(a).compareTo(az.get(b));
            }
        });
    }

    private boolean launchPkg(String pkg) {
        Intent i = getPackageManager().getLaunchIntentForPackage(pkg);
        if (i == null) return false;
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        try {
            startActivity(i);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Ajustes del equipo. En pantallas con Android 10 o más nuevo, la marca suele traer su propia app de ajustes
     * (la que muestra su launcher) y deja los Ajustes de Android ocultos y sin adaptar. Abrir esos Ajustes ocultos
     * dejó en negro una TS10 con Android 14 (todas las apps y la cámara en negro hasta reiniciar), así que en esas
     * pantallas se abre la app de ajustes de la marca; los Ajustes de Android solo si el launcher de fábrica los
     * muestra. En Android 4–9 se mantiene como siempre.
     */
    private void openSystemSettings() {
        PackageManager pm = getPackageManager();
        ResolveInfo vendor = null;
        int best = 0;
        boolean aospVisible = false;
        for (ResolveInfo r : apps) {
            String pkg = r.activityInfo.packageName;
            if ("com.android.settings".equals(pkg)) { aospVisible = true; continue; }
            String l = String.valueOf(r.loadLabel(pm)).toLowerCase(ES).trim();
            String pl = pkg.toLowerCase(ES);
            if (pl.contains("bluetooth") || l.contains("bluetooth") || l.contains("wifi") || l.contains("wi-fi")) continue;
            int score = 0;
            if (l.equals("ajustes") || l.equals("configuración") || l.equals("configuracion") || l.equals("settings")
                    || l.equals("setting") || l.equals("设置") || l.equals("car settings") || l.equals("carsetting")
                    || l.equals("ajustes del coche") || l.equals("ajustes del vehículo") || l.equals("ajustes del carro")) score = 3;
            else if (pl.contains("carsetting") || pl.contains("car.setting") || pl.endsWith(".settings") || pl.endsWith(".setting")) score = 2;
            else if (l.startsWith("ajustes") || l.startsWith("configuraci") || l.contains("settings") || pl.contains("setting")) score = 1;
            if (score > best) { best = score; vendor = r; }
        }
        if (SDK >= 29) {
            if (vendor != null) { launch(vendor); return; }
            if (!aospVisible) {
                toast("Elige la app de ajustes de tu pantalla");
                pickFor("settings", "Ajustes");
                return;
            }
        }
        try {
            startActivity(new Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Throwable e) {
            toast("No se pudieron abrir los ajustes");
        }
    }

    // ───────────────────────── pantalla de inicio predeterminada ─────────────────────────

    static final int REQ_HOME = 77;
    private boolean homeAsked, homeFixing;

    /** Otras pantallas de inicio instaladas (el launcher de fábrica), sin StradaOS ni la de emergencia de Ajustes. */
    private List<ResolveInfo> otherHomes() {
        List<ResolveInfo> out = new ArrayList<ResolveInfo>();
        try {
            Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
            for (ResolveInfo r : getPackageManager().queryIntentActivities(i, 0)) {
                String p = r.activityInfo.packageName, n = r.activityInfo.name;
                if (getPackageName().equals(p) || p.startsWith("com.stradaos.") || n.endsWith("FallbackHome")
                        || "com.android.provision".equals(p) || r.priority < 0) continue;
                out.add(r);
            }
        } catch (Throwable ignored) { }
        return out;
    }

    /** Abre el launcher de fábrica y deja de ser la elegida «Siempre» (si hay varias, pregunta cuál). */
    private void openFactoryLauncher() {
        final List<ResolveInfo> homes = otherHomes();
        if (homes.isEmpty()) { toast("No encontré otra pantalla de inicio en este equipo"); return; }
        if (homes.size() == 1) { goHome(homes.get(0)); return; }
        PackageManager pm = getPackageManager();
        String[] names = new String[homes.size()];
        for (int k = 0; k < names.length; k++) names[k] = String.valueOf(homes.get(k).loadLabel(pm));
        new TB(this, dlg()).setTitle("¿Cuál es el launcher de fábrica?")
            .setItems(names, new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) { goHome(homes.get(w)); } })
            .setNegativeButton("Cancelar", null).show();
    }

    private void goHome(ResolveInfo r) {
        try { getPackageManager().clearPackagePreferredActivities(getPackageName()); } catch (Throwable ignored) { }
        try {
            startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                .setComponent(new ComponentName(r.activityInfo.packageName, r.activityInfo.name))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED));
        } catch (Throwable e) { toast("No se pudo abrir"); }
    }

    private void confirmDisableSelf() {
        final List<ResolveInfo> homes = otherHomes();
        if (homes.isEmpty()) {
            // sin otra pantalla de inicio, desactivar dejaría el equipo sin inicio
            toast("No encontré otra pantalla de inicio: StradaOS no se puede desactivar en este equipo");
            return;
        }
        new TB(this, dlg())
            .setTitle("¿Desactivar StradaOS?")
            .setMessage("StradaOS deja de ser la pantalla de inicio, ya no se abre al encender y vuelve el launcher de fábrica. No pide confirmaciones de Android, así que sirve aunque la pantalla haya quedado atrapada.\n\nPara volver a usarlo después: desinstálalo desde los ajustes de la pantalla e instálalo de nuevo.")
            .setPositiveButton("Desactivar", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) { disableSelf(homes.get(0)); } })
            .setNegativeButton("Cancelar", null)
            .show();
    }

    /**
     * Apaga StradaOS sin ventanas del sistema: desactiva sus componentes (una app puede hacerlo con los suyos sin
     * permisos) para que Android y el firmware ya no puedan abrirlo, borra la elección «Siempre» y abre el de fábrica.
     */
    private void disableSelf(ResolveInfo home) {
        PackageManager pm = getPackageManager();
        try { pm.clearPackagePreferredActivities(getPackageName()); } catch (Throwable ignored) { }
        goHome(home);
        for (Class<?> c : new Class<?>[]{BootReceiver.class, FakeHome.class, Main.class}) {
            try {
                pm.setComponentEnabledSetting(new ComponentName(this, c), PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP);
            } catch (Throwable ignored) { }
        }
        h.postDelayed(new Runnable() { public void run() { finish(); } }, 800);
    }

    private void uninstallSelf() {
        try {
            startActivity(new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + getPackageName())).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Throwable e) { toast("No se pudo abrir el ajuste"); }
    }

    /** true si StradaOS es la app que abre Android al encender y al tocar Inicio. */
    private boolean isDefaultHome() {
        try {
            Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
            ResolveInfo r = getPackageManager().resolveActivity(i, PackageManager.MATCH_DEFAULT_ONLY);
            return r != null && r.activityInfo != null && getPackageName().equals(r.activityInfo.packageName);
        } catch (Throwable e) {
            return true;
        }
    }

    /** Aviso: StradaOS no es la pantalla de inicio (por eso al encender aparece el menú de fábrica). */
    private boolean askDefaultHome(final Runnable after) {
        if (isDefaultHome()) return false;
        homeAsked = true;
        new TB(this, dlg())
            .setTitle("StradaOS aún no es tu pantalla de inicio")
            .setMessage("Por eso al encender el carro o al tocar Inicio aparece el menú de fábrica.\n\nToca «Fijar ahora», elige StradaOS y luego «Siempre».")
            .setPositiveButton("Fijar ahora", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) { makeDefaultHome(); if (after != null) after.run(); } })
            .setNegativeButton("Ahora no", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) { if (after != null) after.run(); } })
            .setNeutralButton("No volver a preguntar", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
                prefs.edit().putBoolean("home_never", true).apply(); if (after != null) after.run(); } })
            .show();
        return true;
    }

    /** Android 10+: ventana del sistema para elegir la app de inicio. Android 4–9: lista «¿Qué app usar?». */
    private void makeDefaultHome() {
        homeFixing = true;
        if (SDK >= 29) {
            try { if (Modern.requestHomeRole(this, REQ_HOME)) return; } catch (Throwable ignored) { }
        }
        toast("Elige StradaOS y toca «Siempre»");
        PackageManager pm = getPackageManager();
        ComponentName fake = new ComponentName(this, FakeHome.class);
        try {
            pm.setComponentEnabledSetting(fake, PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP);
            startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Throwable e) {
            homeFixing = false;
            homeHelp();
        } finally {
            try { pm.setComponentEnabledSetting(fake, PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP); } catch (Throwable ignored) { }
        }
    }

    /** Al volver de elegir: confirma o explica cómo hacerlo a mano. */
    private void homeResult() {
        if (!homeFixing) return;
        homeFixing = false;
        if (isDefaultHome()) toast("Listo: StradaOS es tu pantalla de inicio");
        else homeHelp();
    }

    private void homeHelp() {
        new TB(this, dlg())
            .setTitle("Fijar StradaOS a mano")
            .setMessage("Algunas pantallas no muestran la lista para elegir. Prueba así:\n\n1. Toca el botón Inicio (la casita) de la pantalla. Si pregunta qué app usar, elige StradaOS → Siempre.\n2. Si no pregunta: en los ajustes de la pantalla busca Aplicaciones → Aplicaciones predeterminadas → Pantalla de inicio (o «App de inicio») y elige StradaOS.\n3. Con Android 10 o más nuevo, no lo elijas desde el modo fábrica de la pantalla («Launcher», «Interfaz» o «UI»): en algunas marcas eso deja las demás apps sin poder abrirse. En Android 4 a 9 sí puedes usar esa opción.\n\nSi tu pantalla siempre vuelve a su menú de fábrica al encender, activa «Abrir StradaOS al encender» en Ajustes → Sistema.")
            .setPositiveButton("Entendido", null)
            .show();
    }

    private void openSlot(int idx) {
        String key = SLOTS[idx][0];
        if (launchSaved(key)) return;
        if ("settings".equals(key)) {
            openSystemSettings();
            return;
        }
        ResolveInfo r = find(SLOTS[idx][2], SLOTS[idx][3]);
        if (r != null) {
            launch(r);
        } else {
            toast("No encontré la app de " + SLOTS[idx][1] + ". Elígela de la lista.");
            pickFor(key, SLOTS[idx][1]);
        }
    }

    private void pickFor(final String key, String name) { pickFor(key, name, null); }

    private void pickFor(final String key, String name, final Runnable after) {
        List<String[]> extra = new ArrayList<String[]>();
        extra.add(new String[]{"auto", "↺  Automático (por defecto)", "restart_alt"});
        if ("nav_app".equals(key)) extra.add(new String[]{"internal", "★  En el mapa de StradaOS (integrada)", "navigation"});
        String[] pin = "nav_app".equals(key) ? NAV_PKGS : "music_app".equals(key) ? MUSIC_PKGS : null;
        pickApp("¿Qué app abre «" + name + "»?", extra, pin, true, new TargetCb() { public void on(String target) {
            if ("auto".equals(target)) {
                prefs.edit().remove(key).apply();
                toast("Restablecido");
            } else if ("internal".equals(target)) {
                prefs.edit().putString(key, "internal").apply();
                toast("Guardado: Navegación en el mapa");
            } else {
                String c = target.substring(4);
                prefs.edit().putString(key, c).apply();
                toast("Guardado: " + labelOf(c));
            }
            // si deja la navegación integrada, la ruta en curso se detiene (si no, el recuadro de guía quedaba en el mapa)
            if ("nav_app".equals(key) && !"internal".equals(prefs.getString("nav_app", null)) && Nav.active != null) {
                Nav.stop(Main.this);
                // sin esto el recuadro de guía seguía en el mapa hasta tocarlo (Andrés, Picanto 16 nov.)
                LiveMapView.headingUp = prefs.getBoolean("map_heading", false);
                updateNavHud();
                if (liveMap != null) liveMap.invalidate();
            }
            refreshStates();
            if (after != null) after.run();
            else if (settingsView != null) showSettings(settingsCat);
        }});
    }

    private void openAndroidAuto() {
        if (launchSaved("aa")) return;
        String chosen = prefs.getString("conn_app", null);
        if (chosen != null && launchPkg(chosen)) return;
        List<String> c = connCandidates();
        if (chosen == null && c.size() > 1) {
            chooseConnection(new Runnable() { public void run() { openAndroidAuto(); } });
            return;
        }
        if (c.size() == 1 && launchPkg(c.get(0))) return;
        File apk = findApkOnUsb("revived");
        if (apk != null && compatible(apk)) {
            installFile(apk, "Open Headunit");
            return;
        }
        new TB(this, dlg())
            .setTitle("Android Auto")
            .setMessage("Esta pantalla no trae Android Auto integrado.\n\nInstala la app gratuita «Open Headunit» (github.com/andreknieriem/headunit-revived): copia su APK en la memoria USB o en Download y vuelve a tocar el botón. Luego conecta el celular por cable USB.")
            .setPositiveButton("Entendido", null)
            .setNeutralButton("Elegir app", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) { pickFor("aa", "Android Auto"); }
            }).show();
    }

    // ── método de conexión del celular (lo elige el usuario) ──

    /** Apps de esta pantalla que pueden conectar el celular, en orden sugerido. */
    private List<String> connCandidates() {
        List<String> out = new ArrayList<String>();
        if (installed(PKG_HUR)) out.add(PKG_HUR);
        String nat = nativeProjectionApp();
        if (nat != null && !out.contains(nat)) out.add(nat);
        for (String p : CARPLAY_PKGS) if (installed(p) && !out.contains(p)) out.add(p);
        for (String p : USB_HOGS) if (installed(p) && !out.contains(p)) out.add(p);
        return out;
    }

    private String connDescription(String pkg) {
        if (PKG_HUR.equals(pkg)) return "Android Auto por cable USB (necesita la app Android Auto en el celular)";
        if (pkg.startsWith("net.easyconn") || pkg.startsWith("com.carbit")) return "Espejo de pantalla (necesita la app CarbitLink en el celular)";
        return "Android Auto / CarPlay integrados en la pantalla";
    }

    private void chooseConnection(final Runnable after) {
        final List<String> c = connCandidates();
        final List<String> items = new ArrayList<String>();
        for (String p : c) items.add(labelOf(p) + "\n" + connDescription(p));
        items.add("Otra app…");
        new TB(this, dlg())
            .setTitle("¿Cómo quieres conectar tu celular?")
            .setItems(items.toArray(new String[0]), new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    if (w == c.size()) { pickFor("aa", "Android Auto"); return; }
                    prefs.edit().putString("conn_app", c.get(w)).remove("aa").apply();
                    usbWarned = false;
                    toast("Conexión: " + labelOf(c.get(w)) + ". Cámbiala dejando presionado el botón.");
                    refreshStates();
                    if (settingsView != null) showSettings(settingsCat);
                    if (!USB_HOG_SET.contains(c.get(w))) guardUsb();
                    if (after != null) after.run();
                }
            })
            .setNegativeButton("Cancelar", null)
            .show();
    }


    private void openBrowser() {
        if (launchSaved("web")) return;
        for (String p : new String[]{"org.mozilla.firefox", "org.mozilla.fennec_fdroid", "com.opera.mini.native",
                "com.opera.browser", PKG_WEB}) {
            if (launchPkg(p)) return;
        }
        File apk = findApkOnUsb("firefox", "navegador", "browser", "opera");
        if (apk != null && compatible(apk)) {
            installFile(apk, "el navegador");
            return;
        }
        if (apk != null) toast("«" + apk.getName() + "» necesita un Android más nuevo que el de esta pantalla. Abro el navegador de fábrica.");
        if (launchPkg("com.android.browser")) return;
        ResolveInfo r = find("navegador|browser|internet", "browser");
        if (r != null) { launch(r); return; }
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("http://www.google.com"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception e) {
            toast("No encontré un navegador. Déjalo presionado para elegir uno.");
        }
    }

    /** true si el APK se puede instalar en esta versión de Android. */
    private boolean compatible(File apk) {
        try {
            return getPackageManager().getPackageArchiveInfo(apk.getAbsolutePath(), 0) != null;
        } catch (Throwable e) {
            return true;
        }
    }

    private boolean unknownSourcesOk() {
        if (SDK >= 26) {
            try {
                if (Modern.canInstall(this)) return true;
                toast("Permite «Instalar apps desconocidas» para StradaOS y vuelve a tocar.");
                return false;
            } catch (Throwable e) { return true; }
        }
        try {
            if (Settings.Secure.getInt(getContentResolver(), Settings.Secure.INSTALL_NON_MARKET_APPS) == 1) return true;
        } catch (Exception e) {
            return true; // si no se puede leer, deja que el instalador decida
        }
        toast("Activa «Orígenes desconocidos» y vuelve a tocar.");
        try {
            startActivity(new Intent(Settings.ACTION_SECURITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception ignored) { }
        return false;
    }

    private void installFromAsset(final String asset, final String name) {
        if (installing || !unknownSourcesOk()) return;
        installing = true;
        toast("Preparando " + name + "…");
        new Thread(new Runnable() {
            public void run() {
                File out = null;
                try {
                    File dir = getExternalFilesDir(null);
                    if (dir == null) dir = getFilesDir();
                    dir.mkdirs();
                    out = new File(dir, new File(asset).getName());
                    InputStream in = getAssets().open(asset);
                    OutputStream os = new FileOutputStream(out);
                    byte[] buf = new byte[65536];
                    int n;
                    while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
                    os.close();
                    in.close();
                    out.setReadable(true, false);
                    dir.setExecutable(true, false);
                } catch (Exception e) {
                    out = null;
                }
                final File f = out;
                runOnUiThread(new Runnable() {
                    public void run() {
                        installing = false;
                        if (f == null) toast("No se pudo preparar " + name);
                        else installFile(f, name);
                    }
                });
            }
        }).start();
    }

    /**
     * true si el APK es StradaOS (mismo paquete) y, cuando el equipo deja leer la firma, está firmado con la misma
     * llave que la app instalada. Si la firma no se puede leer, Android igual exige la misma llave para actualizar
     * un paquete ya instalado, así que basta con que el paquete coincida.
     */
    boolean verifyApk(File f) {
        try {
            PackageManager pm = getPackageManager();
            android.content.pm.PackageInfo a = pm.getPackageArchiveInfo(f.getAbsolutePath(), PackageManager.GET_SIGNATURES);
            if (a == null || !getPackageName().equals(a.packageName)) return false;
            if (a.signatures == null || a.signatures.length == 0) return true;
            android.content.pm.PackageInfo me = pm.getPackageInfo(getPackageName(), PackageManager.GET_SIGNATURES);
            if (me.signatures == null || me.signatures.length == 0) return true;
            java.util.HashSet<String> mine = new java.util.HashSet<String>();
            for (android.content.pm.Signature sg : me.signatures) mine.add(sg.toCharsString());
            java.util.HashSet<String> theirs = new java.util.HashSet<String>();
            for (android.content.pm.Signature sg : a.signatures) theirs.add(sg.toCharsString());
            return mine.equals(theirs);
        } catch (Throwable e) {
            return false;
        }
    }

    private void installFile(File f, String name) {
        if (!unknownSourcesOk()) return;
        try {
            Intent i = new Intent(Intent.ACTION_VIEW);
            if (SDK >= 24) {
                i.setDataAndType(ApkProvider.share(f), "application/vnd.android.package-archive");
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } else {
                i.setDataAndType(Uri.fromFile(f), "application/vnd.android.package-archive");
            }
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Exception e) {
            toast("No se pudo abrir el instalador para " + name);
        }
    }

    private File findApkOnUsb(String... keys) {
        String[] roots = {"/storage", "/mnt", "/mnt/media_rw", "/mnt/usb_storage", "/udisk", "/sdcard"};
        File dl = new File(android.os.Environment.getExternalStorageDirectory(), "Download");
        File hit0 = scanDir(dl, keys, 0);
        if (hit0 != null) return hit0;
        for (String r : roots) {
            File[] vols = new File(r).listFiles();
            if (vols == null) continue;
            for (File v : vols) {
                File hit = scanDir(v, keys, 2);
                if (hit != null) return hit;
            }
        }
        return null;
    }

    private File scanDir(File dir, String[] keys, int depth) {
        if (depth < 0 || dir == null || !dir.isDirectory()) return null;
        File[] fs = dir.listFiles();
        if (fs == null) return null;
        for (File f : fs) {
            String n = f.getName().toLowerCase(ES);
            if (f.isFile() && n.endsWith(".apk")) {
                for (String k : keys) if (n.contains(k)) return f;
            }
        }
        for (File f : fs) {
            if (f.isDirectory() && !f.getName().startsWith(".") && !"Android".equals(f.getName())) {
                File hit = scanDir(f, keys, depth - 1);
                if (hit != null) return hit;
            }
        }
        return null;
    }

    // ───────────────────────── cajón de apps ─────────────────────────

    // ───────────────────── 2.24 (Elsadek Car): شاشة التطبيقات ─────────────────────
    // من مراجع محمد: شبكة مربعات كبيرة بأسماء عربية + ساعة كبيرة + ويدجت طقس وسرعة + كارت مشغل.
    // تفتح من زر «Apps» في الدوك، وتقفل بزر ✕ أو بزر الرجوع، وما بتغيّرش حاجة في الشاشة الرئيسية.

    private void showAppsScreen() {
        if (appsScreen != null && appsScreen.getParent() != null) return;
        appsScreen = null;   // la vista pudo quedarse huérfana tras un rebuild (root.removeAllViews)
        float keep = s;
        s = uiS;
        try { showAppsScreen0(); } finally { s = keep; }
    }

    private void closeAppsScreen() {
        if (appsScreen != null) { root.removeView(appsScreen); appsScreen = null; }
        appsClock = null; appsDate = null; appsWx = null; appsSpd = null; appsTitle = null; appsArtist = null;
    }

    /** نص ويدجت الطقس في شاشة التطبيقات (يتحدّث مع كل قراءة جديدة للطقس). */
    private void updateAppsWx() {
        if (appsWx == null) return;
        Weather.Now n = weatherNow;
        if (n == null) { appsWx.setText("—"); return; }
        String city = shortCity(n.city);
        appsWx.setText(Math.round(n.temp) + "°");
        if (appsWxCity != null) appsWxCity.setText(city);
    }

    private void showAppsScreen0() {
        appsScreen = new FrameLayout(this);
        appsScreen.setBackgroundColor((BG & 0x00FFFFFF) | 0xFF000000);
        appsScreen.setClickable(true);
        root.addView(appsScreen, new FrameLayout.LayoutParams(-1, -1));

        final FrameLayout panel = new FrameLayout(this);
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams((int) (1024 * s), (int) (600 * s));
        plp.gravity = Gravity.CENTER;
        panel.setBackground(round(0xFF0A0F1E, 24));
        appsScreen.addView(panel, plp);

        // ── الشريط الجانبي
        FrameLayout rail = new FrameLayout(this);
        rail.setBackground(round(0xFF121A2E, 22));
        place(panel, rail, 6, 6, 64, 588);
        String[] railIc = {"location_on", "music_note", "apps", "phone_android"};
        final String[] railFn = {"nav", "music", null, "phone"};
        for (int i = 0; i < railIc.length; i++) {
            final String fn = railFn[i];
            FrameLayout b = new FrameLayout(this);
            b.setBackground(round(fn == null ? 0xFF1B7FD6 : 0xFF1B2440, 16));
            ImageView iv = icon(railIc[i], 26);
            FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams((int) (26 * s), (int) (26 * s));
            ilp.gravity = Gravity.CENTER;
            b.addView(iv, ilp);
            place(rail, b, 9, 10 + i * 60, 46, 46);
            b.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                if (fn == null) openDrawer(); else { closeAppsScreen(); runFn(fn); }
            }});
            pressFx(b);
        }
        FrameLayout rSet = new FrameLayout(this);
        rSet.setBackground(round(0xFF1B2440, 16));
        ImageView rsi = icon("settings", 24);
        FrameLayout.LayoutParams rslp = new FrameLayout.LayoutParams((int) (24 * s), (int) (24 * s));
        rslp.gravity = Gravity.CENTER;
        rSet.addView(rsi, rslp);
        place(rail, rSet, 9, 486, 46, 46);
        rSet.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { openSettings(); } });
        FrameLayout rOff = new FrameLayout(this);
        rOff.setBackground(round(0xFFE08A1E, 16));
        ImageView roi = icon("dark_mode", 24);
        FrameLayout.LayoutParams rolp = new FrameLayout.LayoutParams((int) (24 * s), (int) (24 * s));
        rolp.gravity = Gravity.CENTER;
        rOff.addView(roi, rolp);
        place(rail, rOff, 9, 536, 46, 46);
        rOff.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { closeAppsScreen(); try { QuickBar.blackNow(); } catch (Throwable ignored) { } } });

        // ── الشريط العلوي: ساعة + تاريخ + الفجر + أزرار
        FrameLayout tClock = new FrameLayout(this);
        tClock.setBackground(round(0xFF121A2E, 16));
        place(panel, tClock, 78, 6, 190, 54);
        appsClock = tv("", 22, TEXT, true);
        place(tClock, appsClock, 12, 6, 168, 26);
        appsDate = tv("", 9, MUTED, false);
        place(tClock, appsDate, 12, 32, 168, 16);
        if (timeTv != null) appsClock.setText(timeTv.getText());
        if (dateTv != null) appsDate.setText(dateTv.getText().toString().replace("\n", " · "));

        FrameLayout tPr = new FrameLayout(this);
        tPr.setBackground(round(0xFF121A2E, 16));
        place(panel, tPr, 274, 6, 170, 54);
        if (prayerTv != null) {
            TextView pt = tv(prayerTv.getText().toString(), 11, 0xFFFFD166, true);
            pt.setSingleLine(false);
            place(tPr, pt, 10, 8, 150, 38);
        }

        String[] topIc = {"bluetooth", "wifi", "arrow_back", "settings"};
        for (int i = 0; i < topIc.length; i++) {
            final int k = i;
            FrameLayout b = new FrameLayout(this);
            int col = i == 2 ? 0xFFE08A1E : i == 3 ? 0xFF1B2440 : 0xFF123A72;
            b.setBackground(round(col, 15));
            ImageView iv = icon(topIc[i], 23);
            if (i == 2) iv.setColorFilter(0xFF231400);
            FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams((int) (23 * s), (int) (23 * s));
            ilp.gravity = Gravity.CENTER;
            b.addView(iv, ilp);
            place(panel, b, 830 + i * 48, 6, 42, 54);
            b.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                if (k == 0) openSlot(1);
                else if (k == 1) openSettingsPage(Settings.ACTION_WIFI_SETTINGS, new Runnable() { public void run() { openSettings(); } });
                else if (k == 2) closeAppsScreen();
                else openSettings();
            }});
            pressFx(b);
        }

        // ── شبكة التطبيقات 2×4 (تطبيقات الدوك نفسها)
        java.util.ArrayList<Integer> slots = new java.util.ArrayList<Integer>();
        for (int i = 0; i < dockCount && slots.size() < 8; i++) {
            if ("fn:apps".equals(dockTarget(i))) continue;
            slots.add(i);
        }
        for (int k = 0; k < slots.size(); k++) {
            panelTile(panel, slots.get(k), 78 + (k % 2) * 140, 68 + (k / 2) * 100, 132, 92);
        }

        // ── العدّاد الكبير في النص
        FrameLayout gcard = new FrameLayout(this);
        gcard.setBackground(round(0xFF121A2E, 20));
        place(panel, gcard, 358, 68, 300, 392);
        TextView brand = tv("NISSAN", 11, 0xFFCFE0FF, true);
        brand.setBackground(round(0xFF1A2440, 8));
        brand.setPadding((int) (8 * s), (int) (3 * s), (int) (8 * s), (int) (3 * s));
        place(gcard, brand, 190, 10, 96, 22);
        if (odoHead != null) { }   // el odómetro real ya vive en la tarjeta del coche de la pantalla clásica
        panelGauge = new Gauge(this, s);
        panelGauge.setColors(0xFF39D0F5, 0xFF7B5CFF, SOFT);   // 2.24: azul claro y morado (como el diseño de Mohamed)
        panelGauge.setUnit(useMph());
        panelGauge.setNumber(true);
        place(gcard, panelGauge, 10, 34, 280, 280);
        if (lastOk) panelGauge.setSpeed(lastKmh < 2 ? 0 : speedFix(useMph() ? lastKmh * 0.621371f : lastKmh), true);

        LinearLayout chips = new LinearLayout(this);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        // 2.23.0.129: las cinco casillas del tablero clásico (rpm, حرارة, فولت, حمل, زيت) — الزيت آخر واحدة كما في الكلاسيكية
        String[] ck = {"الحرارة", "فولت", "الحِمل", "RPM", "الزيت"};
        for (int i = 0; i < ck.length; i++) {
            LinearLayout c1 = new LinearLayout(this);
            c1.setOrientation(LinearLayout.VERTICAL);
            c1.setGravity(Gravity.CENTER);
            c1.setBackground(round(0xFF1A2440, 10));
            TextView k1 = tv(ck[i], 7.5f, MUTED, false);
            k1.setGravity(Gravity.CENTER);
            k1.setSingleLine(true);
            TextView v1 = tv("—", 10.5f, TEXT, true);
            v1.setGravity(Gravity.CENTER);
            v1.setSingleLine(true);
            c1.addView(k1);
            c1.addView(v1);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, -1, 1f);
            clp.leftMargin = (int) (2 * s);
            clp.rightMargin = (int) (2 * s);
            chips.addView(c1, clp);
            panelObd[i] = v1;
        }
        place(gcard, chips, 6, 330, 288, 50);
        updatePanelObd();

        // ── عمود الكروت 2×3
        FrameLayout wxc = new FrameLayout(this);
        wxc.setBackground(round(0xFF121A2E, 18));
        ImageView wxi = icon("wb_sunny", 40);
        FrameLayout.LayoutParams wlp = new FrameLayout.LayoutParams((int) (40 * s), (int) (40 * s));
        wlp.gravity = Gravity.CENTER_HORIZONTAL | Gravity.TOP;
        wlp.topMargin = (int) (9 * s);
        wxc.addView(wxi, wlp);
        appsWx = tv("—", 21, 0xFF8EE6FF, true);
        appsWx.setGravity(Gravity.CENTER);
        place(wxc, appsWx, 4, 52, 164, 30);
        appsWxCity = tv("", 9, MUTED, false);
        appsWxCity.setGravity(Gravity.CENTER);
        place(wxc, appsWxCity, 4, 84, 164, 16);
        place(panel, wxc, 668, 68, 172, 116);
        wxc.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { closeAppsScreen(); showWeatherDetail(); } });
        pressFx(wxc);
        panelCard(panel, 848, 68, "bluetooth", "بلوتوث", new Runnable() { public void run() { openSlot(1); } });
        panelCard(panel, 668, 200, "calendar_month", "الساعة", new Runnable() { public void run() { openSettings(); } });
        panelCard(panel, 848, 200, "settings", "الإعدادات", new Runnable() { public void run() { openSettings(); } });
        panelCard(panel, 668, 332, "location_on", "جهازي", new Runnable() { public void run() { openSlot(1); } });
        panelCard(panel, 848, 332, "directions_car", "Real Time Car", new Runnable() { public void run() { openSettings(); } });
        updateAppsWx();

        // ── كارت المشغل بعرض الشاشة
        FrameLayout pcard = new FrameLayout(this);
        pcard.setBackground(round(0xFF121A2E, 18));
        place(panel, pcard, 78, 462, 942, 56);
        appsArt = new ImageView(this);
        appsArt.setScaleType(ImageView.ScaleType.CENTER_CROP);
        appsArt.setBackground(round(0xFF3A2C55, 10));
        place(pcard, appsArt, 884, 6, 44, 44);
        if (curArt != null) appsArt.setImageBitmap(curArt);
        appsTitle = tv("", 12, TEXT, true);
        appsTitle.setGravity(Gravity.RIGHT);
        place(pcard, appsTitle, 240, 6, 630, 20);
        appsArtist = tv("", 10, MUTED, false);
        appsArtist.setGravity(Gravity.RIGHT);
        place(pcard, appsArtist, 240, 26, 630, 16);
        View barBg = new View(this);
        barBg.setBackground(round(0x33FFFFFF, 2));
        place(pcard, barBg, 240, 46, 630, 4);
        appsBarFill = new View(this);
        appsBarFill.setBackground(round(0xFF39D0F5, 2));
        place(pcard, appsBarFill, 240, 46, 4, 4);
        appsTitle.setText(curTitle != null ? curTitle : I18n.t("Nada sonando"));
        appsArtist.setText(curArtist != null ? curArtist : (curSource != null ? I18n.t(curSource) : ""));
        FrameLayout bPrev = new FrameLayout(this);
        bPrev.setBackground(round(0xFF243055, 16));
        ImageView ip = icon("skip_previous", 18); FrameLayout.LayoutParams l1 = new FrameLayout.LayoutParams((int)(18*s),(int)(18*s)); l1.gravity=Gravity.CENTER; bPrev.addView(ip,l1);
        place(pcard, bPrev, 156, 7, 42, 42);
        bPrev.setOnClickListener(mediaClick(KeyEvent.KEYCODE_MEDIA_PREVIOUS));
        FrameLayout bPlay = new FrameLayout(this);
        bPlay.setBackground(round(0xFF7B5CFF, 21));
        ImageView ipl = icon("play_arrow", 20); FrameLayout.LayoutParams l2 = new FrameLayout.LayoutParams((int)(20*s),(int)(20*s)); l2.gravity=Gravity.CENTER; bPlay.addView(ipl,l2);
        place(pcard, bPlay, 106, 3, 46, 46);
        bPlay.setOnClickListener(mediaClick(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE));
        FrameLayout bNext = new FrameLayout(this);
        bNext.setBackground(round(0xFF243055, 16));
        ImageView inx = icon("skip_next", 18); FrameLayout.LayoutParams l3 = new FrameLayout.LayoutParams((int)(18*s),(int)(18*s)); l3.gravity=Gravity.CENTER; bNext.addView(inx,l3);
        place(pcard, bNext, 56, 7, 42, 42);
        bNext.setOnClickListener(mediaClick(KeyEvent.KEYCODE_MEDIA_NEXT));

        // ── شريط التطبيقات (لو المفتاح شغال)
        if (prefs.getBoolean("dock_on", true)) {
            int n = dockCount;
            float w = 940f / n;
            for (int i = 0; i < n; i++) {
                final int idx = i;
                String t = dockTarget(i);
                String id = t.startsWith("fn:") ? t.substring(3) : "";
                Integer bc = t.startsWith("app:") ? BRAND_COLOR.get(pkgOf(t.substring(4))) : null;
                int col = t.startsWith("fn:") ? tileAccent(id) : bc != null ? bc : 0xFF4FA3FF;
                FrameLayout tile = new FrameLayout(this);
                GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{shade(col, 0.28f), col, shade(col, -0.30f)});
                g.setCornerRadius(14 * s);
                g.setStroke(Math.max(1, (int) (1.1f * s)), shade(col, 0.42f));
                tile.setBackground(g);
                ImageView iv = new ImageView(this);
                if (t.startsWith("fn:") && hasTile(id)) { iv.setImageBitmap(asset("ic/t_" + id + ".png")); iv.setScaleType(ImageView.ScaleType.FIT_CENTER); }
                else if (t.startsWith("app:")) {
                    Drawable d = appIcon(t.substring(4));
                    if (d != null) { iv.setImageDrawable(d); iv.setScaleType(ImageView.ScaleType.FIT_CENTER); }
                    else { String bi = BRAND_ICON.get(pkgOf(t.substring(4))); iv.setImageBitmap(asset(bi != null ? bi : "ic/apps.png")); iv.setScaleType(ImageView.ScaleType.FIT_CENTER); }
                } else { iv.setImageBitmap(asset("ic/" + dockFn(id)[2] + ".png")); iv.setColorFilter(0xFFFFFFFF); }
                FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams((int) (24 * s), (int) (24 * s));
                ilp.gravity = Gravity.CENTER_HORIZONTAL | Gravity.TOP;
                ilp.topMargin = (int) (4 * s);
                tile.addView(iv, ilp);
                TextView lbl = tv(dockName(i), 9, 0xFFFFFFFF, true);
                lbl.setGravity(Gravity.CENTER);
                place(tile, lbl, 2, 30, (int) w - 8, 16);
                place(panel, tile, 78 + i * w, 524, (int) w - 6, 50);
                tile.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { closeAppsScreen(); runDock(idx); } });
                pressFx(tile);
            }
        }

        updateAppsWx();
    }

    /**
     * Las cinco casillas bajo el velocímetro con los valores de verdad, igual que el tablero clásico:
     * temperatura, voltaje, carga y rpm de la pieza OBD, y el aceite del kilometraje (los km que faltan).
     */
    private void updatePanelObd() {
        if (panelObd[0] == null) return;
        boolean demo = panelObdDemo != null && SystemClock.elapsedRealtime() < cyberDemoUntil;
        for (int i = 0; i < 4; i++) {
            TextView t = panelObd[i];
            if (t == null) continue;
            String v = demo ? panelObdDemo[i] : panelObdValue(OBD_PIDS[i]);
            t.setText(v);
            t.setTextColor(demo || !"—".equals(v) ? TEXT : MUTED);
        }
        TextView oil = panelObd[4];
        if (oil != null) {
            String v = panelOilText();
            oil.setText(v);
            oil.setTextColor(oilDue() ? RED : oilOn() && prefs.contains("odo_base_km") ? TEXT : MUTED);
        }
    }

    /** Los pid de las cuatro casillas que salen de la pieza, en el orden en que se ven. */
    private static final int[] OBD_PIDS = {ObdProto.P_COOLANT, ObdProto.P_VOLT, ObdProto.P_LOAD, ObdProto.P_RPM};

    /** Lo que muestra una casilla: el número, o «—» cuando la pieza no da ese dato (como en el tablero clásico). */
    private String panelObdValue(int pid) {
        if (!Obd.connected) return "—";
        if (pid == ObdProto.P_COOLANT) return Obd.coolant == Integer.MIN_VALUE ? "—" : Obd.coolant + "°";
        if (pid == ObdProto.P_VOLT) return Float.isNaN(Obd.volt) ? "—" : String.format(java.util.Locale.US, "%.1f V", Obd.volt);
        if (pid == ObdProto.P_LOAD) return Obd.load < 0 ? "—" : Obd.load + "%";
        if (pid == ObdProto.P_RPM) return Obd.rpm < 0 ? "—" : String.valueOf(Obd.rpm);
        return "—";
    }

    /** La casilla del aceite, con los mismos textos que la caja del tablero clásico. */
    private String panelOilText() {
        if (!oilOn() || !prefs.contains("odo_base_km")) return I18n.t("Configurar");
        if (oilDue()) return I18n.t("¡Cambiar!");
        return I18n.integer(Math.round(toUnit(oilNextKm() - odoKm())));
    }

    private boolean oilDue() {
        return oilOn() && prefs.contains("odo_base_km") && Math.round(toUnit(oilNextKm() - odoKm())) <= 0;
    }

    /** Pruebas (capturas): los cuatro números de la pieza en las casillas de la pantalla nueva. */
    private void panelObdDemo(int rpm, int cool, float volt, int load) {
        panelObdDemo = new String[]{
            cool == Integer.MIN_VALUE ? "—" : cool + "°",
            Float.isNaN(volt) ? "—" : String.format(java.util.Locale.US, "%.1f V", volt),
            load < 0 ? "—" : load + "%",
            rpm < 0 ? "—" : String.valueOf(rpm)};
        updatePanelObd();
    }

    /** بطاقة صغيرة في عمود شاشة البداية الجديدة. */
    private void panelCard(FrameLayout panel, float x, float y, String ic, String label, final Runnable onClick) {
        FrameLayout c = new FrameLayout(this);
        c.setBackground(round(0xFF121A2E, 18));
        ImageView iv = icon(ic, 30);
        FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams((int) (30 * s), (int) (30 * s));
        ilp.gravity = Gravity.CENTER_HORIZONTAL | Gravity.TOP;
        ilp.topMargin = (int) (18 * s);
        c.addView(iv, ilp);
        TextView t = tv(label, 12, TEXT, true);
        t.setGravity(Gravity.CENTER);
        place(c, t, 4, 58, 164, 22);
        place(panel, c, x, y, 172, 116);
        c.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { closeAppsScreen(); onClick.run(); } });
        pressFx(c);
    }

    /** مربع تطبيق في شبكة شاشة البداية. */
    private void panelTile(FrameLayout panel, final int idx, float x, float y, float w, float h) {
        String t = dockTarget(idx);
        String id = t.startsWith("fn:") ? t.substring(3) : "";
        Integer bc = t.startsWith("app:") ? BRAND_COLOR.get(pkgOf(t.substring(4))) : null;
        int col = t.startsWith("fn:") ? tileAccent(id) : bc != null ? bc : 0xFF4FA3FF;
        FrameLayout tile = new FrameLayout(this);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{shade(col, 0.30f), col, shade(col, -0.32f)});
        g.setCornerRadius(16 * s);
        g.setStroke(Math.max(1, (int) (1.2f * s)), shade(col, 0.45f));
        tile.setBackground(g);
        if (android.os.Build.VERSION.SDK_INT >= 21) tile.setElevation(7 * s);
        ImageView iv = new ImageView(this);
        if (t.startsWith("fn:") && hasTile(id)) { iv.setImageBitmap(asset("ic/t_" + id + ".png")); iv.setScaleType(ImageView.ScaleType.FIT_CENTER); }
        else if (t.startsWith("app:")) {
            Drawable d = appIcon(t.substring(4));
            if (d != null) { iv.setImageDrawable(d); iv.setScaleType(ImageView.ScaleType.FIT_CENTER); }
            else { String bi = BRAND_ICON.get(pkgOf(t.substring(4))); iv.setImageBitmap(asset(bi != null ? bi : "ic/apps.png")); iv.setScaleType(ImageView.ScaleType.FIT_CENTER); }
        } else { iv.setImageBitmap(asset("ic/" + dockFn(id)[2] + ".png")); iv.setColorFilter(0xFFFFFFFF); }
        FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams((int) (34 * s), (int) (34 * s));
        ilp.gravity = Gravity.CENTER_HORIZONTAL | Gravity.TOP;
        ilp.topMargin = (int) (10 * s);
        tile.addView(iv, ilp);
        TextView lbl = tv(dockName(idx), 10, 0xFFFFFFFF, true);
        lbl.setGravity(Gravity.CENTER);
        place(tile, lbl, 3, 54, w - 6, 24);
        place(panel, tile, x, y, w, h);
        tile.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { closeAppsScreen(); runDock(idx); } });
        pressFx(tile);
    }

    private void openDrawer() {
        float keep = s;
        s = uiS;
        try { openDrawer0(); } finally { s = keep; }
    }

    private void openDrawer0() {
        if (drawer != null) return;
        loadApps();
        drawer = new FrameLayout(this);
        drawer.setBackgroundColor((BG & 0x00FFFFFF) | 0xF5000000);
        drawer.setClickable(true);

        TextView title = tv("Aplicaciones  ·  Android " + android.os.Build.VERSION.RELEASE + " (API " + android.os.Build.VERSION.SDK_INT + ")", 18, TEXT, true);
        FrameLayout.LayoutParams tlp = new FrameLayout.LayoutParams(-2, -2);
        tlp.leftMargin = (int) (28 * s);
        tlp.topMargin = (int) (20 * s);
        drawer.addView(title, tlp);

        // Apps ocultas (issue #6): no se muestran aquí, pero siguen instaladas y se pueden elegir para los botones.
        final java.util.HashSet<String> hidden = hiddenApps();
        final List<ResolveInfo> shown = new ArrayList<ResolveInfo>();
        for (ResolveInfo r : apps) if (!hidden.contains(compKey(r))) shown.add(r);
        int nHidden = apps.size() - shown.size();
        sortApps(shown);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        final int oi = Math.max(0, java.util.Arrays.asList(APP_ORDERS).indexOf(prefs.getString("apps_order", "az")));
        TextView ord = tv(I18n.t("Orden") + ": " + I18n.t(APP_ORDER_NAMES[oi]), 15, SOFT, false);
        ord.setGravity(Gravity.CENTER);
        ord.setBackground(round(BTN, 18));
        ord.setPadding((int) (16 * s), (int) (8 * s), (int) (16 * s), (int) (8 * s));
        LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(-2, -2);
        olp.rightMargin = (int) (10 * s);
        bar.addView(ord, olp);
        ord.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                String[] tr = new String[APP_ORDER_NAMES.length];
                for (int i = 0; i < tr.length; i++) tr[i] = I18n.t(APP_ORDER_NAMES[i]);
                new TB(Main.this, dlg()).raw()
                    .setTitle(I18n.t("Orden de las apps"))
                    .setSingleChoiceItems(tr, oi, new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
                        d.dismiss();
                        if (w == 4 && manualOrder().isEmpty()) {
                            saveManual(shown);   // arranca del orden que se ve
                            toast("Deja presionada una app y elige «Mover» para cambiarla de lugar");
                        }
                        prefs.edit().putString("apps_order", APP_ORDERS[w]).apply();
                        closeDrawer(); openDrawer();
                    }})
                    .show();
            }
        });
        if (nHidden > 0) {
            TextView hid = tv(I18n.t("Ocultas: " + nHidden), 15, SOFT, false);
            hid.setGravity(Gravity.CENTER);
            hid.setBackground(round(BTN, 18));
            hid.setPadding((int) (16 * s), (int) (8 * s), (int) (16 * s), (int) (8 * s));
            LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(-2, -2);
            hlp.rightMargin = (int) (10 * s);
            bar.addView(hid, hlp);
            hid.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { manageHidden(new Runnable() { public void run() { closeDrawer(); openDrawer(); } }); }
            });
        }
        TextView close = tv("Cerrar  ✕", 15, SOFT, false);
        close.setGravity(Gravity.CENTER);
        close.setBackground(round(BTN, 18));
        close.setPadding((int) (16 * s), (int) (8 * s), (int) (16 * s), (int) (8 * s));
        bar.addView(close, new LinearLayout.LayoutParams(-2, -2));
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(-2, -2);
        clp.gravity = Gravity.TOP | Gravity.RIGHT;
        clp.rightMargin = (int) (24 * s);
        clp.topMargin = (int) (16 * s);
        drawer.addView(bar, clp);
        close.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { closeDrawer(); }
        });

        final PackageManager pm = getPackageManager();
        GridView grid = new GridView(this);
        grid.setNumColumns(vertical ? 4 : 6);
        grid.setVerticalSpacing((int) (18 * s));
        grid.setSelector(new ColorDrawable(Color.TRANSPARENT));
        grid.setAdapter(new BaseAdapter() {
            public int getCount() { return shown.size(); }
            public Object getItem(int p) { return shown.get(p); }
            public long getItemId(int p) { return p; }
            public View getView(int p, View cv, ViewGroup parent) {
                LinearLayout cell;
                ImageView im;
                TextView lb;
                if (cv == null) {
                    float keep = s;
                    s = uiS;   // las celdas se crean después de abrir el cajón: mismo tamaño que el resto del cajón
                    cell = new LinearLayout(Main.this);
                    cell.setOrientation(LinearLayout.VERTICAL);
                    cell.setGravity(Gravity.CENTER_HORIZONTAL);
                    cell.setPadding(0, (int) (6 * s), 0, (int) (6 * s));
                    im = new ImageView(Main.this);
                    cell.addView(im, new LinearLayout.LayoutParams((int) (56 * s), (int) (56 * s)));
                    lb = tv("", 13, SOFT, false);
                    lb.setGravity(Gravity.CENTER);
                    lb.setPadding((int) (4 * s), (int) (8 * s), (int) (4 * s), 0);
                    cell.addView(lb, new LinearLayout.LayoutParams(-1, -2));
                    s = keep;
                } else {
                    cell = (LinearLayout) cv;
                    im = (ImageView) cell.getChildAt(0);
                    lb = (TextView) cell.getChildAt(1);
                }
                ResolveInfo r = shown.get(p);
                Drawable d = iconOf(r);
                im.setImageDrawable(d);
                lb.setText(r.loadLabel(pm));
                return cell;
            }
        });
        final ResolveInfo[] moving = new ResolveInfo[1];
        final TextView titleTv = title;
        grid.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            public void onItemClick(AdapterView<?> a, View v, int p, long id) {
                if (moving[0] != null) {
                    // modo «Mover»: la app elegida pasa al lugar tocado
                    ResolveInfo m = moving[0];
                    moving[0] = null;
                    shown.remove(m);
                    shown.add(Math.min(p, shown.size()), m);
                    saveManual(shown);
                    closeDrawer(); openDrawer();
                    return;
                }
                launch(shown.get(p));
            }
        });
        // Dejar presionada una app: ocultarla del cajón o abrir su información en Android.
        grid.setOnItemLongClickListener(new AdapterView.OnItemLongClickListener() {
            public boolean onItemLongClick(AdapterView<?> a, View v, int p, long id) {
                final ResolveInfo r = shown.get(p);
                new TB(Main.this, dlg())
                    .setTitle(String.valueOf(r.loadLabel(pm)))
                    .setItems(new String[]{"Ocultar del cajón", "Desinstalar", "Información de la app", "Mover"}, new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface d, int w) {
                            if (w == 3) {
                                moving[0] = r;
                                titleTv.setText(I18n.t("Toca el lugar donde quieres poner «" + r.loadLabel(pm) + "»"));
                                titleTv.setTextColor(RED);
                                return;
                            }
                            if (w == 0) {
                                java.util.HashSet<String> h = hiddenApps();
                                h.add(compKey(r));
                                saveHidden(h);
                                toast("Oculta. Para volver a verla: Ajustes → Accesos y apps → Apps ocultas");
                                closeDrawer();
                                openDrawer();
                            } else if (w == 1) {
                                // Android pide confirmar; las apps del sistema no se pueden quitar (Android lo avisa)
                                try {
                                    startActivity(new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + r.activityInfo.packageName))
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                                    closeDrawer();
                                } catch (Throwable e) { toast("No se pudo abrir el ajuste"); }
                            } else {
                                try {
                                    startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                        Uri.parse("package:" + r.activityInfo.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                                } catch (Throwable e) { toast("No se pudo abrir el ajuste"); }
                            }
                        }
                    })
                    .setNegativeButton("Cancelar", null)
                    .show();
                return true;
            }
        });
        FrameLayout.LayoutParams glp = new FrameLayout.LayoutParams(-1, -1);
        glp.topMargin = (int) (76 * s);
        glp.leftMargin = (int) (16 * s);
        glp.rightMargin = (int) (16 * s);
        drawer.addView(grid, glp);

        root.addView(drawer, new FrameLayout.LayoutParams(-1, -1));
    }

    // ── apps ocultas del cajón ──

    /** Clave de una app del cajón: paquete/actividad (una app puede tener varios íconos). */
    private static String compKey(ResolveInfo r) { return r.activityInfo.packageName + "/" + r.activityInfo.name; }

    private java.util.HashSet<String> hiddenApps() {
        java.util.HashSet<String> out = new java.util.HashSet<String>();
        for (String k : prefs.getString("hidden_apps", "").split("\n")) if (k.length() > 0) out.add(k);
        return out;
    }

    private void saveHidden(java.util.Set<String> set) {
        StringBuilder b = new StringBuilder();
        for (String k : set) { if (b.length() > 0) b.append('\n'); b.append(k); }
        prefs.edit().putString("hidden_apps", b.toString()).apply();
    }

    /** Lista de todas las apps con casillas y buscador para elegir cuáles se ocultan del cajón. */
    private void manageHidden(final Runnable after) {
        float keep = s;
        s = uiS;
        try { manageHidden0(after); } finally { s = keep; }
    }

    private void manageHidden0(final Runnable after) {
        loadApps();
        final PackageManager pm = getPackageManager();
        final java.util.HashSet<String> sel = hiddenApps();
        final HashMap<ResolveInfo, String> labels = new HashMap<ResolveInfo, String>();
        for (ResolveInfo r : apps) labels.put(r, String.valueOf(r.loadLabel(pm)));
        // primero las que ya están ocultas, luego el resto (ya vienen en orden alfabético)
        final List<ResolveInfo> all = new ArrayList<ResolveInfo>();
        for (ResolveInfo r : apps) if (sel.contains(compKey(r))) all.add(r);
        for (ResolveInfo r : apps) if (!sel.contains(compKey(r))) all.add(r);
        final List<ResolveInfo> view = new ArrayList<ResolveInfo>(all);
        final HashMap<String, Drawable> icons = new HashMap<String, Drawable>();
        final int fg = LIGHT ? 0xFF1A1A1A : Color.WHITE;

        final BaseAdapter ad = new BaseAdapter() {
            public int getCount() { return view.size(); }
            public Object getItem(int p) { return view.get(p); }
            public long getItemId(int p) { return p; }
            public View getView(int p, View cv, ViewGroup parent) {
                float keep = s;
                s = uiS;
                try { return row(p); } finally { s = keep; }
            }
            private View row(int p) {
                ResolveInfo r = view.get(p);
                String k = compKey(r);
                LinearLayout row = new LinearLayout(Main.this);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding((int) (8 * s), (int) (8 * s), (int) (8 * s), (int) (8 * s));
                Drawable d = icons.get(k);
                if (d == null) { try { d = iconOf(r); } catch (Throwable e) { d = null; } if (d != null) icons.put(k, d); }
                ImageView iv = new ImageView(Main.this);
                iv.setImageDrawable(d);
                iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                row.addView(iv, new LinearLayout.LayoutParams((int) (34 * s), (int) (34 * s)));
                TextView t = new TextView(Main.this);
                t.setText(labels.get(r));
                t.setTextColor(fg);
                t.setTextSize(TypedValue.COMPLEX_UNIT_PX, 17 * s);
                t.setSingleLine(true);
                t.setPadding((int) (14 * s), 0, (int) (8 * s), 0);
                row.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
                android.widget.CheckBox cb = new android.widget.CheckBox(Main.this);
                cb.setChecked(sel.contains(k));
                cb.setClickable(false);
                cb.setFocusable(false);
                row.addView(cb, new LinearLayout.LayoutParams(-2, -2));
                return row;
            }
        };

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (16 * s);
        box.setPadding(pad, pad / 2, pad, 0);
        final android.widget.EditText q = field();
        q.setSingleLine(true);
        q.setHint(I18n.t("Buscar app"));
        box.addView(q, new LinearLayout.LayoutParams(-1, -2));
        android.widget.ListView lv = new android.widget.ListView(this);
        lv.setAdapter(ad);
        lv.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            public void onItemClick(AdapterView<?> a, View v, int p, long id) {
                String k = compKey(view.get(p));
                if (!sel.remove(k)) sel.add(k);
                ad.notifyDataSetChanged();
            }
        });
        box.addView(lv, new LinearLayout.LayoutParams(-1, (int) (250 * s)));
        q.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence c, int a, int b, int d) { }
            public void onTextChanged(CharSequence c, int a, int b, int d) { }
            public void afterTextChanged(android.text.Editable e) {
                String f = e.toString().trim().toLowerCase(I18n.loc);
                view.clear();
                for (ResolveInfo r : all) if (f.length() == 0 || labels.get(r).toLowerCase(I18n.loc).contains(f)) view.add(r);
                ad.notifyDataSetChanged();
            }
        });

        new TB(this, dlg())
            .setTitle("Apps ocultas en el cajón")
            .setView(box)
            .setPositiveButton("Guardar", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
                // conserva las ocultas que ya no están instaladas (si se reinstalan, siguen ocultas)
                saveHidden(sel);
                toast(sel.isEmpty() ? I18n.t("Se muestran todas las apps") : I18n.t("Apps ocultas: " + sel.size()));
                if (after != null) after.run();
            }})
            .setNegativeButton("Cancelar", null)
            .show();
    }

    private void closeDrawer() {
        if (drawer != null) {
            root.removeView(drawer);
            drawer = null;
        }
    }
}

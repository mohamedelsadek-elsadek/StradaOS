package com.stradaos.launcher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.LruCache;
import android.view.View;

import java.io.File;
import java.io.FileOutputStream;
import java.util.HashSet;
import java.util.LinkedList;

/**
 * Mapa en vivo: teselas de OpenStreetMap centradas en tu posición GPS (en modo oscuro se oscurecen).
 * Guarda las teselas en el equipo para verlas sin internet por donde ya pasaste, y si hay un mapa sin conexión
 * (archivo .map, ver OfflineMap) lo dibuja desde el archivo.
 *
 * Movimiento: el GPS da una posición por segundo; entre una y otra la posición y el rumbo se interpolan y el mapa
 * se redibuja a ~30 cuadros por segundo, para que la flecha avance suave y no a saltos.
 */
public class LiveMapView extends View {
    // proveedores en orden: si uno falla en esta pantalla (TLS antiguo, bloqueo), se prueba el siguiente
    // {z} {x} {y}. CARTO ya exige clave (devolvía "API KEY REQUIRED"), así que se usan fuentes sin clave.
    static final String ESRI = "https://server.arcgisonline.com/ArcGIS/rest/services/Canvas/";
    // Las fuentes por http redirigen a https (HTTP 301), y los CDN grandes (Esri, OSM) exigen cifrados
    // que Android 4.x no tiene. Los servidores comunitarios (Alemania, Francia, OpenTopoMap) suelen
    // aceptar cifrados más antiguos. El usuario también puede poner su propia fuente.
    static final String[] URLS = {
        "",                                                          // 0: fuente personalizada (ajustes)
        "https://tile.openstreetmap.de/{z}/{x}/{y}.png",
        "https://a.tile.openstreetmap.fr/osmfr/{z}/{x}/{y}.png",
        "https://tile-a.openstreetmap.fr/hot/{z}/{x}/{y}.png",
        "https://a.tile.opentopomap.org/{z}/{x}/{y}.png",
        ESRI + "World_Dark_Gray_Base/MapServer/tile/{z}/{y}/{x}",
        "https://tile.openstreetmap.org/{z}/{x}/{y}.png",
    };
    static final String[] LABELS = {null, null, null, null, null, ESRI + "World_Dark_Gray_Reference/MapServer/tile/{z}/{y}/{x}", null};
    static final boolean[] DARKEN = {true, true, true, true, true, false, true};
    static final String[] NAMES = {"Personalizada", "OSM Alemania", "OSM Francia", "OSM Humanitario", "OpenTopoMap", "Esri gris oscuro", "OpenStreetMap"};
    static final int[] MAXZ = {18, 18, 18, 18, 17, 16, 18};
    static final String[] ERR = new String[7];
    static int rounds;      // vueltas completas sin éxito
    static int provider = 1;             // índice del que funciona
    static String lastError = "—";
    static int okCount;

    // capas de una tesela: 0 mapa, 1 nombres (Esri), 2 mapa sin conexión (archivo), 3 tráfico en vivo
    private static final int L_BASE = 0, L_LABELS = 1, L_FILE = 2, L_TRAFFIC = 3;
    private static final int FRAME_MS = 33;   // ~30 cuadros por segundo mientras se mueve
    private static final long TRAFFIC_TTL_MS = 240000L; // refresco cada 4 minutos
    static volatile int trafficGen;
    public static void clearTrafficCache() { trafficGen++; mem.evictAll(); }

    // ── mapa sin conexión (archivo .map), compartido entre vistas ──
    static OfflineMap fileMap;
    static String fileErr;

    /** Abre (o cierra) el mapa sin conexión según el ajuste «map_file». */
    static void loadFile(Context c) {
        String p = c.getSharedPreferences("launcher", 0).getString("map_file", "");
        if (p.length() == 0) {
            if (fileMap != null) { fileMap.close(); mem.evictAll(); }
            fileMap = null; fileErr = null;
            return;
        }
        if (fileMap != null && fileMap.file.getAbsolutePath().equals(p)) return;
        if (fileMap != null) fileMap.close();
        mem.evictAll();   // otro archivo: lo ya dibujado no sirve
        fileMap = null;
        try {
            fileMap = OfflineMap.open(new File(p));
            fileErr = null;
        } catch (Throwable e) {
            fileErr = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
        }
    }

    private final float s;
    private final float radius;
    private final int fileTile;                 // tamaño en px de las teselas dibujadas desde el archivo
    private final File dir;
    private final Handler ui = new Handler(Looper.getMainLooper());
    // compartida entre vistas: al reconstruir el inicio (cambiar un ajuste) no se vuelve a dibujar todo
    private static final LruCache<Long, Bitmap> mem = new LruCache<Long, Bitmap>((int) Math.max(20L << 20, Math.min(48L << 20, Runtime.getRuntime().maxMemory() / 5))) {   // 20–48 MB
        @Override protected int sizeOf(Long k, Bitmap b) { return b.getRowBytes() * b.getHeight(); }
    };
    private final HashSet<Long> pending = new HashSet<Long>();
    private final HashSet<Long> failed = new HashSet<Long>();
    private final LinkedList<Long> queue = new LinkedList<Long>();
    private int workers;

    // posición: destino (última lectura del GPS) y la que se está mostrando, que avanza hacia él
    private double tLat = Double.NaN, tLon = Double.NaN;
    private float tBr = Float.NaN;
    private double aLat, aLon, dLat = Double.NaN, dLon = Double.NaN;
    private float aBr, dBr = Float.NaN;
    private long aStart, aDur = 1, lastFixAt;
    private int zoom = 16;
    private float speedKmh;   // última velocidad conocida (para el grosor del camino)
    private int netErrors;

    private final Paint tile = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint grid = new Paint();
    private final Paint arrow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint halo = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint corner = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint routeOut = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint routeIn = new Paint(Paint.ANTI_ALIAS_FLAG);
    /** Halo del camino: se dibuja debajo del velo para que el corredor quede iluminado. */
    private final Paint routeGlow = new Paint(Paint.ANTI_ALIAS_FLAG);
    /** Calles de al lado pintadas por sentido: verde claro = mismo sentido, naranja = en contra. */
    private final Paint streetPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path streetSame = new Path(), streetOpp = new Path();
    // rango de teselas del cuadro actual, para volver a dibujar los nombres encima del velo
    private boolean lblReady;
    private int lblIz, lblN, lblTx0, lblTx1, lblTy0, lblTy1;
    private double lblFx, lblFy;
    private float lblCx, lblCy, lblTs;
    private final Paint routeBack = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint destPin = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path corners = new Path();
    private final Path tri = new Path();
    private final Path routePath = new Path();
    private final Rect dst = new Rect();
    private final Paint fog = new Paint();

    public LiveMapView(Context c, float scale, float radiusPx) {
        super(c);
        s = scale;
        radius = radiusPx;
        fileTile = Math.round(256 * Math.max(1f, Math.min(2f, scale)));   // nítidas también en pantallas densas
        dir = new File(c.getCacheDir(), "tiles_v3");   // v3: se guarda la tesela original; el estilo se aplica al mostrarla
        dir.mkdirs();
        deleteOld(new File(c.getCacheDir(), "tiles"));
        deleteOld(new File(c.getCacheDir(), "tiles_v2"));
        bright = c.getSharedPreferences("launcher", 0).getInt("map_bright", 1);
        grid.setColor(Main.LIGHT ? 0xFFD5D9E0 : 0xFF22252C);
        grid.setStrokeWidth(Math.max(1, s));
        text.setColor(Main.LIGHT ? 0x99000000 : 0x99FFFFFF);
        text.setTextSize(10 * s);
        corner.setColor(Main.BG);
        routeOut.setStyle(Paint.Style.STROKE);
        routeOut.setStrokeCap(Paint.Cap.ROUND);
        routeOut.setStrokeJoin(Paint.Join.ROUND);
        routeOut.setStrokeWidth(11 * s);
        routeGlow.setStyle(Paint.Style.STROKE);
        routeGlow.setStrokeCap(Paint.Cap.ROUND);
        routeGlow.setStrokeJoin(Paint.Join.ROUND);
        routeIn.setStyle(Paint.Style.STROKE);
        routeIn.setStrokeCap(Paint.Cap.ROUND);
        routeIn.setStrokeJoin(Paint.Join.ROUND);
        routeIn.setStrokeWidth(6 * s);
        routeBack.setStyle(Paint.Style.STROKE);
        routeBack.setStrokeCap(Paint.Cap.ROUND);
        routeBack.setStrokeWidth(3.5f * s);
        routeBack.setPathEffect(new android.graphics.DashPathEffect(new float[]{10 * s, 8 * s}, 0));
        // Sin capa por software: el mapa se dibuja con la GPU (mucho más fluido). Las esquinas redondeadas no se
        // recortan (clipPath no funciona con GPU antes de Android 4.3): se tapan con el color del fondo.
        Net.init(c);
        sp = c.getSharedPreferences("launcher", 0);
        String custom = sp.getString("map_url", "").trim();
        URLS[0] = custom;
        if (custom.length() > 0) provider = 0;
        else if (okCount == 0) {
            // empezar por la fuente que funcionó la última vez: así, sin internet, se encuentra lo que ya está en caché
            int saved = sp.getInt("map_provider", 0);
            if (saved > 0 && saved < URLS.length) provider = saved;
        }
        loadFile(c);
    }

    private final android.content.SharedPreferences sp;

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        corners.reset();
        corners.setFillType(Path.FillType.EVEN_ODD);
        corners.addRect(-2, -2, w + 2, h + 2, Path.Direction.CW);
        corners.addRoundRect(new RectF(0, 0, w, h), radius, radius, Path.Direction.CW);
    }

    private File tileFile(int pv, int layer, int z, int x, int y) {
        return new File(dir, pv + "_" + layer + "_" + z + "_" + x + "_" + y + (Main.LIGHT && pv == 5 ? "L" : "") + ".png");
    }

    /** Clave de una tesela: capa, estilo (claro/oscuro y brillo), fuente, zoom, x, y. */
    private long key(int layer, int pv, int z, int x, int y) {
        int style = (Main.LIGHT ? 4 : 0) | (bright & 3);
        return ((long) layer << 61) | ((long) style << 58) | ((long) pv << 55) | ((long) z << 48) | ((long) x << 24) | (long) y;
    }

    /** Tesela guardada de cualquier fuente (sin internet vale cualquiera). Devuelve {bitmap, fuente} o null. */
    private Object[] cachedAny(int z, int x, int y) {
        for (int q = 1; q < URLS.length; q++) {
            File g = tileFile(q, 0, z, x, y);
            if (!g.exists()) continue;
            Bitmap b = BitmapFactory.decodeFile(g.getAbsolutePath());
            if (b != null) return new Object[]{b, q};
        }
        return null;
    }

    public boolean hasFix() { return !Double.isNaN(tLat); }
    private final int bright;

    /** ¿La posición actual se dibuja desde el mapa sin conexión? */
    public boolean usingFile() {
        OfflineMap f = fileMap;
        return f != null && !Double.isNaN(tLat) && f.contains(tLat, tLon);
    }

    /** Mapa claro → estilo oscuro (invierte y gira el tono 180°, como el "modo noche" de muchos mapas). */
    /** Modo oscuro para mapas claros: invierte, gira el tono 180° (el agua sigue azul, los parques verdes,
     *  el texto queda blanco) y aclara según el nivel de brillo (0 bajo, 1 medio, 2 alto). */
    static Bitmap darken(Bitmap src, int level) {
        Bitmap out = Bitmap.createBitmap(src.getWidth(), src.getHeight(), Bitmap.Config.ARGB_8888);
        android.graphics.ColorMatrix m = new android.graphics.ColorMatrix(new float[]{
                -1, 0, 0, 0, 255, 0, -1, 0, 0, 255, 0, 0, -1, 0, 255, 0, 0, 0, 1, 0});
        m.postConcat(new android.graphics.ColorMatrix(new float[]{
                -0.574f, 1.43f, 0.144f, 0, 0,
                0.426f, 0.43f, 0.144f, 0, 0,
                0.426f, 1.43f, -0.856f, 0, 0,
                0, 0, 0, 1, 0}));
        float lift = level <= 0 ? 14 : level == 1 ? 40 : 64, k = level <= 0 ? 0.85f : level == 1 ? 0.80f : 0.78f;
        m.postConcat(new android.graphics.ColorMatrix(new float[]{
                k, 0, 0, 0, lift, 0, k, 0, 0, lift, 0, 0, k * 1.05f, 0, lift + 4, 0, 0, 0, 1, 0}));
        if (OfflineMap.NEON) {   // Elsadek Car: hacia el azul marino del estilo neón
            m.postConcat(new android.graphics.ColorMatrix(new float[]{
                    0.70f, 0, 0, 0, 0, 0, 0.84f, 0, 0, 6, 0, 0, 1.0f, 0, 26, 0, 0, 0, 1, 0}));
        }
        Paint pt = new Paint(Paint.FILTER_BITMAP_FLAG);
        pt.setColorFilter(new android.graphics.ColorMatrixColorFilter(m));
        new Canvas(out).drawBitmap(src, 0, 0, pt);
        src.recycle();
        return out;
    }

    private static void deleteOld(final File d) {
        if (!d.exists()) return;
        new Thread(new Runnable() { public void run() {
            File[] fs = d.listFiles();
            if (fs != null) for (File f : fs) f.delete();
            d.delete();
        }}).start();
    }

    public String diag() {
        int cached = 0;
        File[] fs = dir.listFiles();
        if (fs != null) cached = fs.length;
        OfflineMap f = fileMap;
        String file = f != null
                ? f.describe() + (usingFile() ? " · en uso" : " · fuera del área del archivo")
                    + (f.rendered > 0 ? "\nTeselas dibujadas desde el archivo: " + f.rendered + " · " + (f.renderMs / f.rendered) + " ms cada una" : "")
                : fileErr != null ? "error: " + fileErr : "ninguno";
        return "Posición: " + (Double.isNaN(tLat) ? "sin GPS" : String.format(java.util.Locale.US, "%.5f, %.5f", tLat, tLon))
                + "\nZoom: " + zoom + "\nMapa sin conexión: " + file
                + "\nProveedor: " + NAMES[provider]
                + (okCount == 0 && rounds > 0 ? " · ninguna fuente respondió (" + rounds + " vueltas)" : "")
                + "\nTráfico en vivo: " + (trafficTpl() != null ? "activo" : "inactivo")
                + "\nTeselas descargadas: " + okCount + " · en caché: " + cached
                + "\nErrores seguidos: " + netErrors + "\nÚltimo error: " + lastError
                + "\n\nFuentes probadas:" + sources()
                + "\n" + Net.initInfo + "\nAndroid " + android.os.Build.VERSION.RELEASE + " (API " + android.os.Build.VERSION.SDK_INT + ")";
    }
    static volatile boolean netOffline;
    public boolean offline() { return netErrors >= 3; }
    static boolean isOffline() { return netOffline; }

    private static String sources() {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < URLS.length; i++) {
            if (URLS[i].length() == 0) continue;
            b.append("\n• ").append(NAMES[i]).append(": ").append(ERR[i] == null ? "sin probar" : ERR[i]);
        }
        return b.toString();
    }

    private static String shortErr(Throwable e) {
        String m = String.valueOf(e.getMessage());
        if (m.contains("handshake") || m.contains("SSL")) return "cifrado no compatible";
        if (m.startsWith("HTTP")) return m;
        if (e instanceof java.net.UnknownHostException) return "sin internet / DNS";
        if (e instanceof java.net.SocketTimeoutException) return "tiempo agotado";
        if (e instanceof java.security.cert.CertificateException || m.contains("Certificate") || m.contains("Trust")) return "certificado";
        return e.getClass().getSimpleName();
    }

    public void setPosition(double la, double lo, float br, float speedKmh) {
        this.speedKmh = speedKmh;
        long now = SystemClock.uptimeMillis();
        step(now);
        boolean snap = Double.isNaN(dLat) || now - lastFixAt > 5000
                || Math.abs(la - dLat) > 0.003 || Math.abs(lo - dLon) > 0.003;   // ~300 m: salto, no movimiento
        tLat = la;
        tLon = lo;
        if (!Float.isNaN(br)) tBr = br;
        if (snap) {
            dLat = aLat = la; dLon = aLon = lo; dBr = aBr = tBr;
            aDur = 1;
        } else {
            aLat = dLat; aLon = dLon; aBr = Float.isNaN(dBr) ? tBr : dBr;
            // la animación dura lo que tardó en llegar esta lectura: así la flecha llega justo cuando llega la siguiente
            aDur = Math.max(300, Math.min(1500, now - lastFixAt));
        }
        aStart = now;
        lastFixAt = now;
        if (!userZoom) zoom = speedKmh > 70 ? 15 : speedKmh > 35 ? 16 : 17;
        trimDisk();
        invalidate();
    }

    /** Calcula la posición que se muestra ahora. Devuelve true si todavía va en camino. */
    private boolean step(long now) {
        if (Double.isNaN(tLat)) return false;
        float f = Math.min(1f, Math.max(0f, (now - aStart) / (float) aDur));
        dLat = aLat + (tLat - aLat) * f;
        dLon = aLon + (tLon - aLon) * f;
        if (!Float.isNaN(tBr)) {
            if (Float.isNaN(aBr)) aBr = tBr;
            float d = ((tBr - aBr) % 360 + 540) % 360 - 180;     // giro más corto
            dBr = aBr + d * f;
        }
        return f < 1f;
    }

    private boolean userZoom;
    /** true: el mapa gira según la dirección del carro (arriba = hacia donde vas). false: norte arriba. */
    static boolean headingUp;

    /** Toque: cambia el nivel de zoom (14→17). */
    public void cycleZoom() {
        userZoom = true;
        zoom = zoom >= 17 ? 14 : zoom + 1;
        invalidate();
    }

    /** Pruebas: fija el zoom (14–18). */
    void setZoom(int z) { userZoom = true; zoom = Math.max(10, Math.min(18, z)); invalidate(); }

    // ── cámara: vuelo suave al empezar la ruta (Elsadek Car) ──
    // Al activar una ruta, la vista arranca mostrando toda la ruta y "vuela" (paneo + zoom con curva suave) hasta
    // quedar cerca de la flecha del carro, en vez de saltar de golpe.
    private static final long FLY_MS = 2300;
    private long flyT0, flyHold = 700, flyDur = FLY_MS;
    private double flyWx, flyWy;      // centro de partida (coordenadas del mundo 0..1)
    private float flyZ;               // zoom de partida (con decimales)
    private float carSX, carSY;       // dónde quedó la flecha en la pantalla (último cuadro)

    static double worldX(double lon) { return (lon + 180.0) / 360.0; }
    static double worldY(double lat) {
        double lr = Math.toRadians(Math.max(-85.0511, Math.min(85.0511, lat)));
        return (1.0 - Math.log(Math.tan(lr) + 1.0 / Math.cos(lr)) / Math.PI) / 2.0;
    }

    /** Vuelo desde la vista de toda la ruta activa hasta la flecha. Sin ruta o sin GPS no hace nada. */
    public void flyIntro() {
        Nav.Route r = Nav.active;
        if (r == null || r.pts == null || r.pts.length < 4 || Double.isNaN(dLat) || getWidth() == 0) return;
        double x0 = worldX(dLon), x1 = x0, y0 = worldY(dLat), y1 = y0;
        for (int i = 0; i + 1 < r.pts.length; i += 2) {
            double x = worldX(r.pts[i + 1]), y = worldY(r.pts[i]);
            x0 = Math.min(x0, x); x1 = Math.max(x1, x); y0 = Math.min(y0, y); y1 = Math.max(y1, y);
        }
        flyFrom((x0 + x1) / 2, (y0 + y1) / 2, fitZoom(x1 - x0, y1 - y0));
    }

    /** Vuelo desde un punto y zoom cualquiera hasta la flecha. */
    void flyFrom(double wx, double wy, float z) { flyFrom(wx, wy, z, 700, FLY_MS); }

    void flyFrom(double wx, double wy, float z, long hold, long dur) {
        flyWx = wx; flyWy = wy; flyZ = z; flyHold = hold; flyDur = dur;
        flyT0 = SystemClock.uptimeMillis();
        invalidate();
    }

    // ── mover el mapa con el dedo y elegir un punto (Elsadek Car) ──
    private double panWx = Double.NaN, panWy = Double.NaN;
    private float downX, downY, lastX, lastY;
    private boolean dragging;
    private long touchAt;
    double pinLat = Double.NaN, pinLon = Double.NaN;
    float pinSX = -1, pinSY = -1;
    /** Se llama (en el hilo de la pantalla) cuando el alfiler aparece, se mueve en la pantalla o se quita. */
    Runnable onPin;
    /** Se llama cuando el mapa deja de seguir al carro o vuelve a seguirlo. */
    Runnable onPanChange;

    boolean panned() { return !Double.isNaN(panWx); }

    /** Vuelve a seguir al carro con un vuelo corto. */
    public void recenter() {
        if (panned()) {
            double wx = panWx, wy = panWy;
            panWx = panWy = Double.NaN;
            flyFrom(wx, wy, zoom, 0, 900);
        } else if (userZoom) {
            userZoom = false;
            invalidate();
        }
        if (onPanChange != null) onPanChange.run();
    }

    private final Runnable panTimeout = new Runnable() { public void run() {
        // 25 s sin tocar el mapa (y sin alfiler): vuelve solo a la flecha
        if (panned() && Double.isNaN(pinLat) && SystemClock.uptimeMillis() - touchAt >= 24000) recenter();
    }};

    @Override
    public boolean onTouchEvent(android.view.MotionEvent e) {
        float x = e.getX(), y = e.getY();
        switch (e.getActionMasked()) {
            case android.view.MotionEvent.ACTION_DOWN:
                downX = lastX = x; downY = lastY = y; dragging = false;
                touchAt = SystemClock.uptimeMillis();
                break;
            case android.view.MotionEvent.ACTION_MOVE:
                if (!dragging && Math.hypot(x - downX, y - downY) > 14 * s && !Double.isNaN(dLat)) {
                    dragging = true;
                    cancelLongPress();
                    if (!panned()) {   // empieza a mover: el mapa queda con el norte arriba, desde donde estaba
                        panWx = lastFx / lastN; panWy = lastFy / lastN;
                        flyT0 = 0;
                        if (onPanChange != null) onPanChange.run();
                    }
                }
                if (dragging) {
                    double k = 1.0 / (lastTs * lastN);
                    panWx -= (x - lastX) * k;
                    panWy -= (y - lastY) * k;
                    panWy = Math.max(0, Math.min(1, panWy));
                    lastX = x; lastY = y;
                    touchAt = SystemClock.uptimeMillis();
                    invalidate();
                    return true;
                }
                break;
            case android.view.MotionEvent.ACTION_UP:
            case android.view.MotionEvent.ACTION_CANCEL:
                if (dragging) {
                    dragging = false;
                    removeCallbacks(panTimeout);
                    postDelayed(panTimeout, 25000);
                    android.view.MotionEvent c = android.view.MotionEvent.obtain(e);
                    c.setAction(android.view.MotionEvent.ACTION_CANCEL);
                    super.onTouchEvent(c);   // que no cuente como toque (cambiar el zoom)
                    c.recycle();
                    return true;
                }
                break;
        }
        return super.onTouchEvent(e);
    }

    /** Pone el alfiler donde se dejó presionado el dedo. false si todavía no hay mapa. */
    public boolean pinAtTouch() {
        if (Double.isNaN(dLat) || lastN <= 1) return false;
        float[] q = {downX, downY};
        if (tiltOn) tiltInv.mapPoints(q);   // del dedo en la pantalla al plano del mapa inclinado
        double a = Math.toRadians(lastRot), dx = q[0] - lastCx, dy = q[1] - lastCy;
        double ux = dx * Math.cos(a) - dy * Math.sin(a), uy = dx * Math.sin(a) + dy * Math.cos(a);   // sin el giro del mapa
        double tx = lastFx + ux / lastTs, ty = lastFy + uy / lastTs;
        pinLon = tx / lastN * 360.0 - 180.0;
        pinLat = Math.toDegrees(Math.atan(Math.sinh(Math.PI * (1 - 2 * ty / lastN))));
        invalidate();
        return true;
    }

    /** Pruebas: como si el dedo hubiera tocado ahí. */
    void touchAt(float x, float y) { downX = x; downY = y; }

    public void clearPin() {
        pinLat = pinLon = Double.NaN;
        pinSX = pinSY = -1;
        invalidate();
        if (onPin != null) onPin.run();
        removeCallbacks(panTimeout);
        postDelayed(panTimeout, 25000);
    }

    boolean flying() { return flyT0 != 0; }

    private float fitZoom(double dx, double dy) {
        float w = Math.max(1, getWidth() * 0.78f), h = Math.max(1, getHeight() * 0.62f), t = 256 * s;
        double zx = dx <= 0 ? 18 : Math.log(w / (dx * t)) / Math.log(2), zy = dy <= 0 ? 18 : Math.log(h / (dy * t)) / Math.log(2);
        return (float) Math.max(4, Math.min(zoom, Math.min(zx, zy)));
    }

    private static float ease(float t) { return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2; }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        c.drawColor(Main.LIGHT ? 0xFFE8EBF0 : 0xFF15171C);
        long now = SystemClock.uptimeMillis();
        boolean moving = step(now);

        if (!Double.isNaN(dLat)) {
            OfflineMap fm = fileMap;
            boolean fileHere = fm != null && fm.contains(dLat, dLon);
            if (!fileHere && zoom > MAXZ[provider]) zoom = MAXZ[provider];
            // cámara: por defecto, centrada en el carro con el zoom de siempre
            double cwx = worldX(dLon), cwy = worldY(dLat);
            float zf = zoom, rf = 1f;
            boolean rotWanted = headingUp && !Float.isNaN(dBr) && !panned();
            float tilt = TILT && !panned() ? 48f : 0f;
            // ارتفاع الخريطة اللي بيبان فعلاً: لوحة الطقس تحت بتغطي جزء، فالكاميرا بتركز العربية في الباقي
            float visH = Math.max(1f, h - bottomInset);
            float cyEnd = tilt > 0 ? visH * 0.60f : Nav.active != null ? (rotWanted ? visH * 0.54f : visH * 0.50f) : visH * 0.42f, cyStart = visH * 0.5f;
            float cx = w / 2f, cy = cyEnd;
            if (panned()) {   // el usuario movió el mapa: norte arriba, centrado donde lo dejó
                cwx = panWx; cwy = panWy; rotWanted = false; cy = h * 0.5f;
            }
            if (flyT0 != 0) {
                float t = (now - flyT0 - flyHold) / (float) flyDur;
                if (t >= 1f) flyT0 = 0;
                else {
                    float e = ease(Math.max(0f, t));
                    cwx = flyWx + (cwx - flyWx) * e;
                    cwy = flyWy + (cwy - flyWy) * e;
                    zf = flyZ + (zoom - flyZ) * e;
                    cy = cyStart + (cyEnd - cyStart) * e;
                    rf = e;
                    tilt *= e;   // el vuelo empieza plano (se ve toda la ruta) y se inclina al llegar al carro
                    moving = true;
                }
            }
            int iz = (int) Math.floor(zf + 1e-4f);
            int maxz = fileHere ? 18 : MAXZ[provider];
            if (iz > maxz) iz = maxz;
            if (iz < 2) iz = 2;
            int n = 1 << iz;
            double fx = cwx * n, fy = cwy * n;
            float ts = (float) (256 * s * Math.pow(2, zf - iz));     // tamaño de tesela en pantalla (con zoom decimal)
            boolean rot = rotWanted;
            float rotDeg = rot ? dBr * rf : 0;
            tiltOn = tilt > 0.5f;
            if (tiltOn) {
                cam3d.save();
                cam3d.setLocation(0, 0, -8);
                cam3d.rotateX(tilt);
                cam3d.getMatrix(tiltM);
                cam3d.restore();
                tiltM.preTranslate(-cx, -cy);
                tiltM.postTranslate(cx, cy);
                tiltM.invert(tiltInv);
                // qué parte del suelo se ve: las cuatro esquinas de la pantalla, llevadas al plano del mapa
                // (el borde de arriba lo tapa la neblina: basta desde el 12 % de la altura)
                float yTop = h * 0.12f;
                tp[0] = 0; tp[1] = yTop; tp[2] = w; tp[3] = yTop; tp[4] = 0; tp[5] = h; tp[6] = w; tp[7] = h;
                tiltInv.mapPoints(tp);
                // si el borde de arriba quedó más allá del horizonte la proyección sale invertida: lejos, hacia adelante
                for (int q = 0; q < 4; q += 2)
                    if (tp[q + 1] > cy) { tp[q] = q == 0 ? -1e6f : 1e6f; tp[q + 1] = -1e6f; }
            }
            int tx0 = (int) Math.floor(fx - cx / ts) - 1, tx1 = (int) Math.floor(fx + (w - cx) / ts) + 1;
            int ty0 = (int) Math.floor(fy - cy / ts) - 1, ty1 = (int) Math.floor(fy + (h - cy) / ts) + 1;
            if (tiltOn) {
                c.save();
                c.concat(tiltM);
            }
            if (tiltOn) {
                // inclinado: solo las teselas del trapecio que se ve (girado al rumbo), con tope de distancia,
                // para que el mapa sin conexión no tenga que dibujar cientos de teselas y nunca termine
                double ar = Math.toRadians(rotDeg);
                float ca = (float) Math.cos(ar), sa = (float) Math.sin(ar);
                float lim = 5f * ts;
                float mnx = 0, mxx = 0, mny = 0, mxy = 0;
                for (int q = 0; q < 8; q += 2) {
                    float dx = tp[q] - cx, dy = tp[q + 1] - cy;
                    float mx = dx * ca - dy * sa, my = dx * sa + dy * ca;
                    mx = Math.max(-lim, Math.min(lim, mx)); my = Math.max(-lim, Math.min(lim, my));
                    if (q == 0) { mnx = mxx = mx; mny = mxy = my; }
                    else { mnx = Math.min(mnx, mx); mxx = Math.max(mxx, mx); mny = Math.min(mny, my); mxy = Math.max(mxy, my); }
                }
                tx0 = (int) Math.floor(fx + mnx / ts); tx1 = (int) Math.floor(fx + mxx / ts);
                ty0 = (int) Math.floor(fy + mny / ts); ty1 = (int) Math.floor(fy + mxy / ts);
                c.save();
                c.rotate(-rotDeg, cx, cy);
            } else if (rot) {
                // al girar hacen falta teselas en un círculo alrededor de la posición (hasta la esquina más lejana)
                float rr = (float) Math.sqrt(Math.max(cx, w - cx) * Math.max(cx, w - cx) + Math.max(cy, h - cy) * Math.max(cy, h - cy)) / ts;
                tx0 = (int) Math.floor(fx - rr); tx1 = (int) Math.floor(fx + rr);
                ty0 = (int) Math.floor(fy - rr); ty1 = (int) Math.floor(fy + rr);
                c.save();
                c.rotate(-rotDeg, cx, cy);
            }
            boolean anyFile = false, centerRasterReady = false;
            lblReady = true; lblIz = iz; lblN = n; lblFx = fx; lblFy = fy; lblCx = cx; lblCy = cy; lblTs = ts;
            lblTx0 = tx0; lblTx1 = tx1; lblTy0 = ty0; lblTy1 = ty1;
            String trTpl = trafficTpl();
            int trPv = trTpl != null ? trafficEpochPv() : 0;
            for (int tx = tx0; tx <= tx1; tx++) {
                for (int ty = ty0; ty <= ty1; ty++) {
                    if (ty < 0 || ty >= n) continue;
                    int wx = ((tx % n) + n) % n;
                    float left = cx + (float) ((tx - fx) * ts), top = cy + (float) ((ty - fy) * ts);
                    dst.set(Math.round(left), Math.round(top), Math.round(left + ts) + 1, Math.round(top + ts) + 1);
                    boolean fromFile = fm != null && fm.coversFast(iz, wx, ty);
                    Bitmap b = get(iz, wx, ty, fromFile ? L_FILE : L_BASE);
                    if (b != null) {
                        if (!fromFile && tx == (int) Math.floor(fx) && ty == (int) Math.floor(fy)) centerRasterReady = true;
                        tile.setFilterBitmap(rot || b.getWidth() != dst.width());
                        c.drawBitmap(b, null, dst, tile);
                        if (trTpl != null && iz >= 11) {
                            Bitmap tr = getTraffic(iz, wx, ty, trPv);
                            if (tr != null) c.drawBitmap(tr, null, dst, tile);
                        }
                        if (fromFile) anyFile = true;
                        else if (LABELS[provider] != null) {
                            Bitmap l = get(iz, wx, ty, L_LABELS);
                            if (l != null) c.drawBitmap(l, null, dst, tile);
                        }
                    } else {
                        c.drawLine(dst.left, dst.top, dst.right, dst.top, grid);
                        c.drawLine(dst.left, dst.top, dst.left, dst.bottom, grid);
                    }
                }
            }
            boolean has3d = false;
            if (BUILDINGS && centerRasterReady && tiltOn && tilt > 18 && zf >= 16f && !fileHere) {
                if (buildings == null) buildings = new LiveBuildings(getContext(), this);
                tiltM.getValues(cameraValues);
                // Return to screen coordinates only for the raised geometry; restore the ground transforms for the route.
                c.restore();
                c.restore();
                has3d = buildings.draw(c, w, h, dLat, fx, fy, cx, cy, ts, n, rotDeg, tilt,
                    cameraValues[android.graphics.Matrix.MPERSP_1], Main.LIGHT, !offline());
                c.save();
                c.concat(tiltM);
                c.save();
                c.rotate(-rotDeg, cx, cy);
            }
            // la flecha: en el centro, salvo mientras la cámara vuela
            float px = mapX(dLon, fx, cx, ts, n), py = mapY(dLat, fy, cy, ts, n);
            drawRoute(c, fx, fy, cx, cy, ts, n, px, py);
            if (rot || tiltOn) c.restore();
            if (rot && rotDeg != 0) {   // la flecha fuera del centro también gira con el mapa
                double a = Math.toRadians(-rotDeg), ddx = px - cx, ddy = py - cy;
                px = cx + (float) (ddx * Math.cos(a) - ddy * Math.sin(a));
                py = cy + (float) (ddx * Math.sin(a) + ddy * Math.cos(a));
            }
            if (tiltOn) {
                c.restore();
                float[] q = toScreen(px, py); px = q[0]; py = q[1];
                // neblina en el horizonte: lo lejano se funde con el cielo
                float fogH = h * (Main.LIGHT ? 0.30f : 0.42f);   // de día menos neblina: el mapa se lavaba al sol
                fog.setShader(new android.graphics.LinearGradient(0, 0, 0, fogH,
                        Main.LIGHT ? new int[]{0xEEC9D3E2, 0x88C9D3E2, 0x00C9D3E2} : new int[]{0xFF0A1230, 0xCC0A1230, 0x000A1230}, new float[]{0f, 0.45f, 1f}, android.graphics.Shader.TileMode.CLAMP));
                c.drawRect(0, 0, w, fogH, fog);
            }
            carSX = px; carSY = py;
            lastFx = fx; lastFy = fy; lastCx = cx; lastCy = cy; lastTs = ts; lastN = n; lastRot = rotDeg;
            drawMarker(c, px, py, Float.isNaN(dBr) ? 0 : dBr - rotDeg);
            float nsx = -1, nsy = -1;
            if (!Double.isNaN(pinLat)) {   // alfiler rojo del punto elegido
                nsx = mapX(pinLon, fx, cx, ts, n); nsy = mapY(pinLat, fy, cy, ts, n);
                if (rot && rotDeg != 0) {
                    double a = Math.toRadians(-rotDeg), ddx = nsx - cx, ddy = nsy - cy;
                    nsx = cx + (float) (ddx * Math.cos(a) - ddy * Math.sin(a));
                    nsy = cy + (float) (ddx * Math.sin(a) + ddy * Math.cos(a));
                }
                if (tiltOn) { float[] q = toScreen(nsx, nsy); nsx = q[0]; nsy = q[1]; }
                drawPin(c, nsx, nsy);
            }
            if (Math.abs(nsx - pinSX) > 0.5f || Math.abs(nsy - pinSY) > 0.5f) {
                pinSX = nsx; pinSY = nsy;
                if (onPin != null) post(onPin);
            }
            String attr = anyFile ? I18n.t("© colaboradores de OpenStreetMap") + " · mapsforge"
                    : provider == 5 ? "© Esri, HERE, Garmin, © OpenStreetMap" : provider == 4 ? "© OpenStreetMap, SRTM · © OpenTopoMap" : I18n.t("© colaboradores de OpenStreetMap");
            float attrY = (Nav.active != null ? 96 : 14) * s;
            if (has3d) {
                // One line above the controls; avoid hiding the new provider behind the navigation buttons.
                String combined = LiveBuildings.ATTRIBUTION;
                if (provider == 4) combined += " · © OpenTopoMap, SRTM";
                else if (provider == 5) combined += " · © Esri, HERE, Garmin";
                text.setTextSize(10 * s);
                float measured = text.measureText(combined);
                if (measured > w - 20 * s) text.setTextSize(Math.max(6 * s, 10 * s * (w - 20 * s) / measured));
                c.drawText(combined, Math.max(6 * s, w - text.measureText(combined) - 10 * s), attrY, text);
                text.setTextSize(10 * s);
            } else {
                c.drawText(attr, w - text.measureText(attr) - 10 * s, attrY, text);
            }
        }
        corner.setColor(Main.BG);
        c.drawPath(corners, corner);
        if (moving) postInvalidateDelayed(FRAME_MS);
    }

    // ── Elsadek Car: vista 3D (mapa inclinado como en la navegación de los celulares) ──
    static volatile boolean TILT, BUILDINGS;
    private LiveBuildings buildings;
    private final float[] cameraValues = new float[9];
    /** Píxeles de abajo del mapa que tapa la barra/panel (Elsadek Car): la cámara centra el carro en lo que se ve. */
    static volatile float bottomInset;
    static void clearMem() { mem.evictAll(); }
    private final android.graphics.Camera cam3d = new android.graphics.Camera();
    private final android.graphics.Matrix tiltM = new android.graphics.Matrix(), tiltInv = new android.graphics.Matrix();
    private boolean tiltOn;
    private final float[] tp = new float[8];

    /** Pasa un punto del plano del mapa (sin inclinar) a la pantalla. */
    private float[] toScreen(float x, float y) {
        float[] q = {x, y};
        if (tiltOn) tiltM.mapPoints(q);
        return q;
    }

    // último cuadro dibujado: para convertir un toque de la pantalla en un punto del mapa
    double lastFx, lastFy;
    float lastCx, lastCy, lastTs = 1, lastRot;
    int lastN = 1;

    private void drawPin(Canvas c, float x, float y) {
        float r = 12 * s;
        destPin.setStyle(Paint.Style.FILL);
        destPin.setColor(0x55000000);
        c.drawOval(new RectF(x - 7 * s, y - 3 * s, x + 7 * s, y + 3 * s), destPin);
        Path p = new Path();
        p.moveTo(x, y);
        p.cubicTo(x - r * 0.4f, y - r * 1.2f, x - r * 1.15f, y - r * 1.5f, x - r * 1.15f, y - r * 2.35f);
        p.arcTo(new RectF(x - r * 1.15f, y - r * 3.5f, x + r * 1.15f, y - r * 1.2f), 180, 180);
        p.cubicTo(x + r * 1.15f, y - r * 1.5f, x + r * 0.4f, y - r * 1.2f, x, y);
        p.close();
        destPin.setColor(0xFFE53935);
        c.drawPath(p, destPin);
        destPin.setStyle(Paint.Style.STROKE);
        destPin.setStrokeWidth(2 * s);
        destPin.setColor(0xFFFFFFFF);
        c.drawPath(p, destPin);
        destPin.setStyle(Paint.Style.FILL);
        c.drawCircle(x, y - r * 2.35f, r * 0.42f, destPin);
    }

    private void drawMarker(Canvas c, float x, float y, float deg) {
        if (OfflineMap.NEON) { drawMarker3d(c, x, y, deg); return; }
        halo.setColor((Main.RED & 0x00FFFFFF) | 0x40000000);
        c.drawCircle(x, y, 22 * s, halo);
        c.save();
        c.rotate(deg, x, y);
        tri.reset();
        tri.moveTo(x, y - 14 * s);
        tri.lineTo(x + 10 * s, y + 11 * s);
        tri.lineTo(x, y + 5 * s);
        tri.lineTo(x - 10 * s, y + 11 * s);
        tri.close();
        arrow.setStyle(Paint.Style.FILL);
        arrow.setColor(Main.RED);
        c.drawPath(tri, arrow);
        arrow.setStyle(Paint.Style.STROKE);
        arrow.setStrokeWidth(2 * s);
        arrow.setColor(0xFFFFFFFF);
        c.drawPath(tri, arrow);
        c.restore();
    }

    /** Flecha del carro en 3D: sombra, dos caras (una con luz y otra en sombra), borde blanco y halo de neón. */
    private void drawMarker3d(Canvas c, float x, float y, float deg) {
        float k = 1.25f * s;
        halo.setShader(new android.graphics.RadialGradient(x, y, 30 * k, new int[]{0x662FE6FF, 0x002FE6FF}, null, android.graphics.Shader.TileMode.CLAMP));
        c.drawCircle(x, y, 30 * k, halo);
        halo.setShader(null);
        c.save();
        c.rotate(deg, x, y);
        // sombra en el suelo
        arrow.setStyle(Paint.Style.FILL);
        arrow.setColor(0x66000000);
        tri.reset();
        tri.moveTo(x + 2 * k, y - 12 * k); tri.lineTo(x + 12 * k, y + 14 * k); tri.lineTo(x + 2 * k, y + 8 * k); tri.lineTo(x - 8 * k, y + 14 * k); tri.close();
        c.drawPath(tri, arrow);
        // cara izquierda (con luz) — color opaco: el alfa de la sombra se arrastraba al degradado y la flecha salía gris
        arrow.setColor(0xFFFFFFFF);
        tri.reset();
        tri.moveTo(x, y - 16 * k); tri.lineTo(x, y + 5 * k); tri.lineTo(x - 11 * k, y + 12 * k); tri.close();
        arrow.setShader(new android.graphics.LinearGradient(x - 11 * k, y, x, y, Main.shade(Main.RED, 0.45f), Main.shade(Main.RED, 0.15f), android.graphics.Shader.TileMode.CLAMP));
        c.drawPath(tri, arrow);
        // cara derecha (en sombra)
        tri.reset();
        tri.moveTo(x, y - 16 * k); tri.lineTo(x + 11 * k, y + 12 * k); tri.lineTo(x, y + 5 * k); tri.close();
        arrow.setShader(new android.graphics.LinearGradient(x, y, x + 11 * k, y, Main.shade(Main.RED, -0.25f), Main.shade(Main.RED, -0.5f), android.graphics.Shader.TileMode.CLAMP));
        c.drawPath(tri, arrow);
        arrow.setShader(null);
        // borde blanco
        tri.reset();
        tri.moveTo(x, y - 16 * k); tri.lineTo(x + 11 * k, y + 12 * k); tri.lineTo(x, y + 5 * k); tri.lineTo(x - 11 * k, y + 12 * k); tri.close();
        arrow.setStyle(Paint.Style.STROKE);
        arrow.setStrokeJoin(Paint.Join.ROUND);
        arrow.setStrokeWidth(2.2f * s);
        arrow.setColor(0xFFFFFFFF);
        c.drawPath(tri, arrow);
        c.restore();
    }

    private float mapX(double lon, double fx, float cx, float ts, int n) {
        double dx = (lon + 180.0) / 360.0 * n - fx;
        if (dx > n * 0.5) dx -= n;
        else if (dx < -n * 0.5) dx += n;
        return cx + (float) (dx * ts);
    }

    private float mapY(double lat, double fy, float cy, float ts, int n) {
        double cLat = Math.max(-85.0511, Math.min(85.0511, lat));
        double lr = Math.toRadians(cLat);
        double py = (1.0 - Math.log(Math.tan(lr) + 1.0 / Math.cos(lr)) / Math.PI) / 2.0 * n;
        return cy + (float) ((py - fy) * ts);
    }

    /** Vuelve a dibujar los nombres de las calles encima del velo (las teselas ya están en memoria). */
    private void drawLabelsOverVeil(Canvas c) {
        if (!lblReady || LABELS[provider] == null) return;
        OfflineMap fm = fileMap;
        for (int tx = lblTx0; tx <= lblTx1; tx++) {
            for (int ty = lblTy0; ty <= lblTy1; ty++) {
                if (ty < 0 || ty >= lblN) continue;
                int wx = ((tx % lblN) + lblN) % lblN;
                if (fm != null && fm.coversFast(lblIz, wx, ty)) continue;   // el archivo no trae nombres
                Bitmap l = get(lblIz, wx, ty, L_LABELS);
                if (l == null) continue;
                float left = lblCx + (float) ((tx - lblFx) * lblTs), top = lblCy + (float) ((ty - lblFy) * lblTs);
                dst.set(Math.round(left), Math.round(top), Math.round(left + lblTs) + 1, Math.round(top + lblTs) + 1);
                c.drawBitmap(l, null, dst, tile);
            }
        }
    }

    /** Rumbo en grados (0 = norte) entre dos puntos. */
    private static float bearing(double la1, double lo1, double la2, double lo2) {
        double dLo = Math.toRadians(lo2 - lo1), y = Math.sin(dLo) * Math.cos(Math.toRadians(la2));
        double x = Math.cos(Math.toRadians(la1)) * Math.sin(Math.toRadians(la2))
            - Math.sin(Math.toRadians(la1)) * Math.cos(Math.toRadians(la2)) * Math.cos(dLo);
        return (float) ((Math.toDegrees(Math.atan2(y, x)) + 360) % 360);
    }

    private static float angleDiff(float a, float b) {
        float d = Math.abs(a - b) % 360f;
        return d > 180f ? 360f - d : d;
    }

    /**
     * Calles de un solo sentido alrededor: verde claro si van como el camino, naranja si van en contra.
     * La geometría sale del mismo teselado vectorial del mapa (capa transportation), sin pedir nada extra.
     */
    private void drawStreetDirs(Canvas c, double fx, double fy, float cx, float cy, float ts, int n, Nav.Route r) {
        if (sp != null && !sp.getBoolean("street_dirs", true)) return;
        if (r == null || r.pts == null || r.pts.length < 4) return;
        int nPts = r.pts.length / 2;
        int i0 = Math.max(0, Math.min(nPts - 1, Nav.curPtIdx));
        int i1 = Math.min(nPts - 1, i0 + 8);
        if (i1 > i0) LiveBuildings.routeBearing = bearing(r.pts[i0 * 2], r.pts[i0 * 2 + 1], r.pts[i1 * 2], r.pts[i1 * 2 + 1]);
        if (buildings != null) buildings.drawStreets(c, streetPaint);
    }

    private void drawRoute(Canvas c, double fx, double fy, float cx, float cy, float ts, int n, float carX, float carY) {
        java.util.List<Nav.Route> alts = Nav.altRoutes;
        if (alts != null && alts.size() > 1) {
            routeBack.setColor(Main.LIGHT ? 0x554A5568 : 0x779AA2B1);
            for (int ai = 0; ai < alts.size(); ai++) {
                Nav.Route ar = alts.get(ai);
                if (ar == null || ar == Nav.active || ar.pts == null || ar.pts.length < 4) continue;
                int an = ar.pts.length / 2;
                routePath.reset();
                float lx = mapX(ar.pts[1], fx, cx, ts, n), ly = mapY(ar.pts[0], fy, cy, ts, n);
                routePath.moveTo(lx, ly);
                for (int i = 1; i < an; i++) {
                    float sx = mapX(ar.pts[i * 2 + 1], fx, cx, ts, n);
                    float sy = mapY(ar.pts[i * 2], fy, cy, ts, n);
                    if (i == an - 1 || Math.abs(sx - lx) >= 2f || Math.abs(sy - ly) >= 2f) {
                        routePath.lineTo(sx, sy);
                        lx = sx;
                        ly = sy;
                    }
                }
                c.drawPath(routePath, routeBack);
            }
        }
        Nav.Route r = Nav.active;
        if (r == null || r.pts == null || r.pts.length < 4) { LiveBuildings.routeBearing = Float.NaN; return; }
        int nPts = r.pts.length / 2;
        int start = Math.max(0, Math.min(nPts - 1, Nav.curPtIdx));
        boolean offRoute = Nav.offlineOffRoute;
        float startX = offRoute ? mapX(r.pts[start * 2 + 1], fx, cx, ts, n) : carX;
        float startY = offRoute ? mapY(r.pts[start * 2], fy, cy, ts, n) : carY;
        if (offRoute) {
            routePath.reset();
            routePath.moveTo(carX, carY);
            routePath.lineTo(startX, startY);
            routeBack.setColor(Main.LIGHT ? 0xAA000000 : 0xCCFFFFFF);
            c.drawPath(routePath, routeBack);
        }
        routePath.reset();
        routePath.moveTo(startX, startY);
        float lastX = startX, lastY = startY;
        // Pantallas lentas (Picanto, Android 4.2): solo se dibuja lo que cae cerca de la vista, y se saltan puntos a menos
        // de 3 px. Antes se armaba la ruta entera en cada cuadro (~30 por segundo mientras el mapa se mueve).
        float mg = getWidth() + getHeight();
        float minX = -mg, minY = -mg, maxX = getWidth() + mg, maxY = getHeight() + mg;
        boolean penUp = false;
        for (int i = start + 1; i < nPts; i++) {
            float sx = mapX(r.pts[i * 2 + 1], fx, cx, ts, n);
            float sy = mapY(r.pts[i * 2], fy, cy, ts, n);
            boolean out = sx < minX || sx > maxX || sy < minY || sy > maxY;
            if (out) {
                // fuera de la vista: no se dibuja, pero se recuerda el punto para retomar la línea si la ruta vuelve
                lastX = sx; lastY = sy; penUp = true;
                continue;
            }
            if (penUp) { routePath.moveTo(lastX, lastY); penUp = false; }
            if (i == nPts - 1 || Math.abs(sx - lastX) >= 3f || Math.abs(sy - lastY) >= 3f) {
                routePath.lineTo(sx, sy);
                lastX = sx;
                lastY = sy;
            }
        }
        // Elsadek Car: el camino que se sigue tiene que verse de un golpe. Halo, velo sobre el resto del mapa
        // y nombres por encima del velo (si no, se queda sin calles ni referencias).
        boolean focus = sp == null || sp.getBoolean("route_focus", true);
        // Elsadek Car: un solo color liso para el camino, sin degradados ni bandas. Ancho fijo y borde oscuro fino.
        float rw = 11f;
        routeIn.setStrokeWidth(rw * s);
        routeOut.setStrokeWidth((rw + 4f) * s);
        if (focus) {
            c.drawColor(Main.LIGHT ? 0xA6F4F6FA : 0xB3070A12);
            drawLabelsOverVeil(c);
            drawStreetDirs(c, fx, fy, cx, cy, ts, n, r);
        }
        routeOut.setColor(Main.LIGHT ? 0xE6060B14 : 0xE60A0D12);
        routeIn.setColor(0xFF14B85F);
        c.drawPath(routePath, routeOut);
        c.drawPath(routePath, routeIn);

        // paradas intermedias
        if (!r.waypoints.isEmpty()) {
            destPin.setStyle(Paint.Style.FILL);
            for (int wi = 0; wi < r.waypoints.size(); wi++) {
                Nav.Place wp = r.waypoints.get(wi);
                float wx = mapX(wp.lon, fx, cx, ts, n);
                float wy = mapY(wp.lat, fy, cy, ts, n);
                destPin.setColor(0xFFFFFFFF);
                c.drawCircle(wx, wy, 7.5f * s, destPin);
                destPin.setColor(0xFFF5A623);
                c.drawCircle(wx, wy, 4.8f * s, destPin);
            }
        }

        // radares fijos en la ruta
        if (!r.cameras.isEmpty()) {
            destPin.setStyle(Paint.Style.FILL);
            for (int ci = 0; ci < r.cameras.size(); ci++) {
                Nav.Camera cam = r.cameras.get(ci);
                float kx = mapX(cam.lon, fx, cx, ts, n);
                float ky = mapY(cam.lat, fy, cy, ts, n);
                destPin.setColor(0xFFFFFFFF);
                c.drawCircle(kx, ky, 6f * s, destPin);
                destPin.setColor(0xFFE63946);
                c.drawCircle(kx, ky, 3.8f * s, destPin);
            }
        }

        // incidentes de tráfico reportados
        if (!r.incidents.isEmpty()) {
            destPin.setStyle(Paint.Style.FILL);
            for (int ii = 0; ii < r.incidents.size(); ii++) {
                Nav.Incident inc = r.incidents.get(ii);
                float ix = mapX(inc.lon, fx, cx, ts, n);
                float iy = mapY(inc.lat, fy, cy, ts, n);
                destPin.setColor(0xFF1A1D24);
                c.drawCircle(ix, iy, 7f * s, destPin);
                destPin.setColor(inc.category == 8 || inc.category == 1 ? 0xFFE63946 : 0xFFF5A623);
                c.drawCircle(ix, iy, 4.5f * s, destPin);
            }
        }

        // destino
        float dxS = mapX(r.destLon, fx, cx, ts, n);
        float dyS = mapY(r.destLat, fy, cy, ts, n);
        destPin.setStyle(Paint.Style.FILL);
        destPin.setColor(0xFFFFFFFF);
        c.drawCircle(dxS, dyS, 10 * s, destPin);
        destPin.setColor(Main.RED);
        c.drawCircle(dxS, dyS, 6.5f * s, destPin);
    }

    // ── teselas ──

    private Bitmap get(int z, int x, int y, int layer) {
        return getKeyed(key(layer, layer == L_FILE ? 0 : provider, z, x, y));
    }

    private Bitmap getTraffic(int z, int x, int y, int tpv) {
        return getKeyed(key(L_TRAFFIC, tpv, z, x, y));
    }

    private Bitmap getKeyed(long k) {
        Bitmap b = mem.get(k);
        if (b != null) return b;
        synchronized (queue) {
            if (!pending.contains(k) && !failed.contains(k)) {
                pending.add(k);
                queue.addFirst(k);
                // la cola es LIFO: lo pedido hace rato (ya fuera de vista) se descarta para no atrasar lo que se ve
                while (queue.size() > 40) pending.remove(queue.removeLast());
                if (workers < 2) { workers++; new Thread(worker).start(); }
            }
        }
        return null;
    }

    private int trafficEpochPv() {
        return (int) ((trafficGen + (System.currentTimeMillis() / TRAFFIC_TTL_MS)) & 7L);
    }

    public String trafficTpl() {
        if (sp == null || !sp.getBoolean("map_traffic", false)) return null;
        String custom = sp.getString("traffic_url", "").trim();
        if (custom.length() > 0) return custom;
        String key = sp.getString("tomtom_key", "").trim();
        if (key.length() == 0) return null;
        try {
            String ek = java.net.URLEncoder.encode(key, "UTF-8");
            return "https://api.tomtom.com/traffic/map/4/tile/flow/"
                    + (Main.LIGHT ? "relative0" : "relative0-dark")
                    + "/{z}/{x}/{y}.png?tileSize=256&key=" + ek;
        } catch (Throwable e) {
            return null;
        }
    }

    private Bitmap fetchTrafficTile(int z, int x, int y) {
        String tpl = trafficTpl();
        if (tpl == null) return null;
        int tag = tpl.hashCode() & 0xFFFF;
        File f = new File(dir, "tr_" + (Main.LIGHT ? "l" : "d") + "_" + tag + "_" + z + "_" + x + "_" + y + ".png");
        long now = System.currentTimeMillis();
        if (f.exists() && Math.abs(now - f.lastModified()) < TRAFFIC_TTL_MS) {
            Bitmap b = BitmapFactory.decodeFile(f.getAbsolutePath());
            if (b != null) return b;
        }
        if (offline()) return null;
        try {
            String url = tpl.replace("{z}", String.valueOf(z)).replace("{x}", String.valueOf(x)).replace("{y}", String.valueOf(y));
            byte[] data = Net.get(url, 6000);
            Bitmap b = BitmapFactory.decodeByteArray(data, 0, data.length);
            if (b != null) {
                FileOutputStream os = new FileOutputStream(f);
                os.write(data);
                os.close();
                return b;
            }
        } catch (Throwable ignored) { }
        return null;
    }

    private final Runnable worker = new Runnable() {
        public void run() {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
            while (true) {
                long k;
                synchronized (queue) {
                    if (queue.isEmpty()) { workers--; return; }
                    k = queue.removeFirst();
                }
                Bitmap b = null;
                int layer = (int) (k >>> 61) & 3, pv = (int) (k >>> 55) & 7, z = (int) (k >>> 48) & 31;
                int x = (int) (k >>> 24) & 0xFFFFFF, y = (int) k & 0xFFFFFF;
                try {
                    if (layer == L_FILE) {
                        OfflineMap fm = fileMap;
                        if (fm != null) b = fm.render(z, x, y, fileTile, Main.LIGHT, bright);
                    } else if (layer == L_TRAFFIC) {
                        b = fetchTrafficTile(z, x, y);
                    } else {
                        File f = tileFile(pv, layer, z, x, y);
                        if (f.exists()) b = BitmapFactory.decodeFile(f.getAbsolutePath());
                        // sin internet: no esperar a que falle la descarga si ya hay una tesela guardada de otra fuente
                        if (b == null && layer == 0 && offline()) {
                            Object[] any = cachedAny(z, x, y);
                            if (any != null) { b = (Bitmap) any[0]; pv = (Integer) any[1]; }
                        }
                        if (b == null) {
                            String tpl = layer == 1 ? LABELS[pv] : URLS[pv];
                            if (Main.LIGHT) tpl = tpl.replace("Dark_Gray", "Light_Gray");
                            String url = tpl.replace("{z}", String.valueOf(z)).replace("{x}", String.valueOf(x)).replace("{y}", String.valueOf(y));
                            byte[] data;
                            try {
                                data = Net.get(url, 8000);
                            } catch (Throwable ex) {
                                lastError = "[" + NAMES[pv] + "] " + ex;
                                if (layer == 0) ERR[pv] = shortErr(ex);
                                // Sin internet (no resuelve el nombre) no es culpa de la fuente: no se cambia de fuente,
                                // y si hay una tesela guardada de otra fuente se muestra esa.
                                boolean noNet = ex instanceof java.net.UnknownHostException || ex instanceof java.net.ConnectException;
                                if (layer == 0) {
                                    Object[] any = cachedAny(z, x, y);
                                    if (any != null) {
                                        netErrors++;
                                        netOffline = netErrors >= 3;
                                        final Bitmap ab = DARKEN[(Integer) any[1]] && !Main.LIGHT ? darken((Bitmap) any[0], bright) : (Bitmap) any[0];
                                        final long fk0 = k;
                                        ui.post(new Runnable() { public void run() {
                                            synchronized (queue) { pending.remove(fk0); }
                                            mem.put(fk0, ab); invalidate();
                                        }});
                                        continue;
                                    }
                                }
                                if (!noNet && provider == pv && okCount == 0 && layer == 0) {
                                    int nx = pv;
                                    do { nx = (nx + 1) % URLS.length; if (nx == 1) rounds++; } while (URLS[nx].length() == 0);
                                    provider = nx;
                                }
                                throw ex;
                            }
                            okCount++;
                            if (layer == 0) ERR[pv] = "OK";
                            if (layer == 0 && pv > 0 && sp.getInt("map_provider", 0) != pv) sp.edit().putInt("map_provider", pv).apply();
                            b = BitmapFactory.decodeByteArray(data, 0, data.length);
                            if (b != null) {
                                FileOutputStream os = new FileOutputStream(f);
                                os.write(data);
                                os.close();
                                netErrors = 0;
                                netOffline = false;
                            }
                        }
                        if (b != null && DARKEN[pv] && layer == 0 && !Main.LIGHT) b = darken(b, bright);
                    }
                } catch (Throwable e) {
                    if (layer != L_FILE && layer != L_TRAFFIC) { netErrors++; netOffline = netErrors >= 3; }
                    else if (layer == L_FILE) lastError = "[archivo] " + e;
                }
                final long fk = k;
                final Bitmap fb = b;
                ui.post(new Runnable() {
                    public void run() {
                        synchronized (queue) { pending.remove(fk); }
                        if (fb != null) { mem.put(fk, fb); invalidate(); }
                        else retryLater(fk);
                    }
                });
            }
        }
    };

    private void retryLater(final long k) {
        synchronized (queue) { failed.add(k); }
        ui.postDelayed(new Runnable() {
            public void run() { synchronized (queue) { failed.remove(k); } invalidate(); }
        }, rounds >= 2 ? 60000 : 15000);
        trimDisk();
    }

    private long lastTrim;

    /** Limita la caché en disco a ~60 MB. */
    private void trimDisk() {
        long now = System.currentTimeMillis();
        if (now - lastTrim < 600000) return;
        lastTrim = now;
        new Thread(new Runnable() {
            public void run() {
                File[] fs = dir.listFiles();
                if (fs == null) return;
                long total = 0;
                for (File f : fs) total += f.length();
                if (total < 60L * 1024 * 1024) return;
                java.util.Arrays.sort(fs, new java.util.Comparator<File>() {
                    public int compare(File a, File b) { long d = a.lastModified() - b.lastModified(); return d > 0 ? 1 : d < 0 ? -1 : 0; }
                });
                for (File f : fs) { if (total < 45L * 1024 * 1024) break; total -= f.length(); f.delete(); }
            }
        }).start();
    }
}

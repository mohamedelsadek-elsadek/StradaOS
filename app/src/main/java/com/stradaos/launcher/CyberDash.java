package com.stradaos.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.View;

/**
 * Elsadek Car: tablero estilo cyber, en 3D y con colores mezclados.
 *  - Arriba, dos cajas grandes y claras: el tiempo del viaje y la distancia.
 *  - En el medio, el velocímetro: aro metálico en relieve, arco de colores que se mezclan
 *    (verde → cian → azul → morado → rosa → naranja) con punta brillante, y el número grande con sombra.
 *  - Abajo, cuatro cajas en relieve, cada una con su color: rpm, temperatura, gasolina (de la pieza OBD) y aceite.
 * La aguja/arco no salta: se acerca suave a la velocidad nueva y solo dibuja mientras se mueve.
 */
public class CyberDash extends View {
    static final int NAVY = 0xFF050A1A, NAVY2 = 0xFF0D1A3A, CYAN = 0xFF2FE6FF, GREEN = 0xFF39FF8E, BLUE = 0xFF3D7BFF,
        PURPLE = 0xFFB04DFF, PINK = 0xFFFF3DA8, ORANGE = 0xFFFF8A3D, GOLD = 0xFFFFD23F, LABEL = 0xFFD6E2FF,
        DIM = 0xFF7F94C2, WARN = 0xFFFFB13B, HOT = 0xFFFF4D5E;
    private static final int[] ARC = {GREEN, CYAN, BLUE, PURPLE, PINK, ORANGE, ORANGE};
    private static final float[] ARC_POS = {0f, 0.14f, 0.29f, 0.43f, 0.56f, 0.667f, 1f};
    // de día (tema claro, pantalla al sol): fondo claro, letra casi negra y colores más fuertes para que se lean
    private static final int[] ARC_DAY = {0xFF00A35F, 0xFF008FC2, 0xFF2D55E0, 0xFF8128D8, 0xFFCC1F78, 0xFFE05A00, 0xFFE05A00};
    private boolean day;
    private int dc(int night, int dayc) { return day ? dayc : night; }
    /** El color de acento: de noche el neón; de día más oscuro para que contraste con lo claro. */
    private int ac(int c) { return day ? mix(c, 0xFF000000, 0.32f) : c; }

    private final float k;
    private float target, val, max = 200;
    private long last;
    private boolean ok, mph;
    private int rpm = -1, coolant = Integer.MIN_VALUE, load = -1;
    private float voltV = Float.NaN;
    private boolean obd;
    private boolean speedObd;   // la velocidad viene de la pieza, no del GPS
    private final String[] obdMsg = {"", "", "", ""};   // estado por caja (rpm, temperatura, gasolina): «غير متصلة»، «مش مدعومة»…
    private float rangeKm = -1;     // autonomía estimada (km); <0 = todavía no hay datos para calcularla
    private boolean tripOn;
    private String tripTime = "0:00", tripDist = "0.0", distUnit = "km";
    private String oilText = "", oilLabel = "";
    private float oilFrac = -1;
    private int oilColor = GOLD;

    /** Toque en la caja del aceite: false = toque normal, true = mantener pulsado. */
    interface OilTap { void onOil(boolean longPress); }
    private OilTap oilTap;
    private final RectF oilRect = new RectF();
    private boolean oilDown;
    private long oilDownAt;
    public void setOilTap(OilTap t) { oilTap = t; }

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), stroke = new Paint(Paint.ANTI_ALIAS_FLAG),
        txt = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final Typeface bold = Typeface.create(Typeface.DEFAULT, Typeface.BOLD);

    public CyberDash(Context c, float scale) {
        super(c);
        k = scale;
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        txt.setTextAlign(Paint.Align.CENTER);
    }

    public void setUnit(boolean mph) { this.mph = mph; max = mph ? 120 : 200; distUnit = mph ? "mi" : "km"; invalidate(); }

    /** De dónde sale la velocidad: true = computadora del carro (OBD), false = GPS. */
    public void setSpeedFromObd(boolean b) {
        if (speedObd == b) return;
        speedObd = b;
        invalidate();
    }

    public void setSpeed(float v, boolean hasFix) {
        ok = hasFix;
        float t = hasFix ? Math.max(0, Math.min(max * 1.05f, v)) : 0;
        if (t == target) { invalidate(); return; }
        target = t;
        if (last == 0) last = SystemClock.uptimeMillis() - 16;
        postInvalidateOnAnimation();
    }

    /** Lo que llega de la pieza OBD; connected=false muestra «—». */
    public void setObd(boolean connected, int rpm, int coolant, float volt, int load) {
        obd = connected; this.rpm = rpm; this.coolant = coolant; this.voltV = volt; this.load = load;
        invalidate();
    }

    /** Autonomía estimada de la gasolina, en km; negativo = no se muestra. */
    public void setRange(float km) {
        if (Math.abs(km - rangeKm) < 1) return;
        rangeKm = km;
        invalidate();
    }

    /** Texto corto para las cajas cuando no hay datos (p. ej. «غير متصلة»); vacío = «—» de siempre. */
    public void setObdMsg(String m) { setObdMsg(m, m, m, m); }

    /** Lo mismo, pero una frase por caja: rpm, temperatura y gasolina. Así cada una dice su motivo
     *  (sin conectar / conectando / no soportada / sin dato) en vez de una sola frase para las tres. */
    public void setObdMsg(String rpmMsg, String coolMsg, String voltMsg, String loadMsg) {
        String a = rpmMsg == null ? "" : rpmMsg, b = coolMsg == null ? "" : coolMsg,
            c = voltMsg == null ? "" : voltMsg, d = loadMsg == null ? "" : loadMsg;
        if (a.equals(obdMsg[0]) && b.equals(obdMsg[1]) && c.equals(obdMsg[2]) && d.equals(obdMsg[3])) return;
        obdMsg[0] = a; obdMsg[1] = b; obdMsg[2] = c; obdMsg[3] = d;
        invalidate();
    }

    /** El viaje de ahora: tiempo («1:16») y distancia («32.6»); active=false = sin viaje. */
    public void setTrip(boolean active, String time, String dist) {
        if (active == tripOn && time.equals(tripTime) && dist.equals(tripDist)) return;
        tripOn = active; tripTime = time; tripDist = dist;
        invalidate();
    }

    /** Aceite: frac &lt; 0 = sin la caja (apagado o sin kilometraje). */
    public void setOil(float frac, String label, String value, int color) {
        oilFrac = frac; oilLabel = label; oilText = value; oilColor = color;
        invalidate();
    }

    static int mixc(int a, int b, float t) { return mix(a, b, t); }

    private static int mix(int a, int b, float t) {
        int ar = (a >> 16) & 255, ag = (a >> 8) & 255, ab = a & 255, br = (b >> 16) & 255, bg = (b >> 8) & 255, bb = b & 255;
        return 0xFF000000 | ((int) (ar + (br - ar) * t) << 16) | ((int) (ag + (bg - ag) * t) << 8) | (int) (ab + (bb - ab) * t);
    }

    private static int alpha(int c, int a) { return (c & 0x00FFFFFF) | (a << 24); }

    /** Color del arco en la fracción f (0..1 del recorrido de 240°). */
    private int arcColor(float f) {
        int[] A = day ? ARC_DAY : ARC;
        float pos = f * 0.667f;
        for (int i = 1; i < ARC_POS.length; i++)
            if (pos <= ARC_POS[i]) return mix(A[i - 1], A[i], (pos - ARC_POS[i - 1]) / (ARC_POS[i] - ARC_POS[i - 1]));
        return A[A.length - 1];
    }

    /** Achica la letra hasta que el texto quepa en el ancho. */
    private void fit(String s, float size, float maxW) {
        txt.setTextSize(size);
        float m = txt.measureText(s);
        if (m > maxW && m > 0) txt.setTextSize(size * maxW / m);
    }

    /** Caja en relieve: sombra abajo, cara con degradado del color, brillo arriba y borde de color. */
    private void box3d(float x0, float y0, float x1, float y1, int accent, float rad) {
        r.set(x0, y0 + 3 * k, x1, y1 + 3 * k);
        p.setShader(null); p.setStyle(Paint.Style.FILL); p.setColor(dc(0x99000000, 0x33000000));
        c.drawRoundRect(r, rad, rad, p);
        r.set(x0, y0, x1, y1);
        p.setColor(0xFFFFFFFF);   // con shader, el alfa del color también cuenta: si quedaba el de la sombra, se veía lo de atrás
        p.setShader(new LinearGradient(0, y0, 0, y1, day ? mix(0xFFFFFFFF, accent, 0.22f) : mix(NAVY2, accent, 0.34f),
            day ? mix(0xFFE6EBF3, accent, 0.10f) : mix(NAVY, accent, 0.06f), Shader.TileMode.CLAMP));
        c.drawRoundRect(r, rad, rad, p);
        // brillo de arriba (mitad superior más clara)
        p.setShader(new LinearGradient(0, y0, 0, y0 + (y1 - y0) * 0.55f, 0x38FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
        r.set(x0 + 1.5f * k, y0 + 1.5f * k, x1 - 1.5f * k, y0 + (y1 - y0) * 0.55f);
        c.drawRoundRect(r, rad - 1.5f * k, rad - 1.5f * k, p);
        p.setShader(null);
        r.set(x0, y0, x1, y1);
        stroke.setShader(null); stroke.setStrokeWidth((day ? 1.8f : 1.3f) * k); stroke.setColor(alpha(ac(accent), day ? 230 : 170));
        c.drawRoundRect(r, rad, rad, stroke);
    }

    private Canvas c;

    @Override
    protected void onDraw(Canvas canvas) {
        c = canvas;
        day = Main.LIGHT;
        long now = SystemClock.uptimeMillis();
        if (last != 0) {
            float dt = Math.min(0.1f, Math.max(0f, (now - last) / 1000f));
            val += (target - val) * (1f - (float) Math.exp(-dt / 0.42f));
            if (Math.abs(target - val) < 0.04f) { val = target; last = 0; }
            else { last = now; postInvalidateOnAnimation(); }
        }
        float w = getWidth(), h = getHeight(), pad = 8 * k;

        // ── fondo: azul marino con un toque morado y borde de neón de dos colores ──
        r.set(0, 0, w, h);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFFFFFFFF);
        p.setShader(new LinearGradient(0, 0, w, h, day ? new int[]{0xFFFFFFFF, 0xFFE9EEF6, 0xFFF1ECFA} : new int[]{0xFF101E46, NAVY, 0xFF170A33}, null, Shader.TileMode.CLAMP));
        c.drawRoundRect(r, 16 * k, 16 * k, p);
        p.setShader(null);
        r.inset(1.5f * k, 1.5f * k);
        stroke.setColor(0xFFFFFFFF);
        stroke.setStrokeWidth(5 * k); stroke.setShader(new LinearGradient(0, 0, w, h, alpha(ac(CYAN), 50), alpha(ac(PURPLE), 50), Shader.TileMode.CLAMP));
        c.drawRoundRect(r, 15 * k, 15 * k, stroke);
        stroke.setStrokeWidth(1.4f * k); stroke.setShader(new LinearGradient(0, 0, w, h, ac(CYAN), ac(PURPLE), Shader.TileMode.CLAMP));
        c.drawRoundRect(r, 15 * k, 15 * k, stroke);
        stroke.setShader(null);

        // ── arriba: tiempo y distancia, grandes ──
        float chipH = 46 * k, cy0 = pad, gap = 8 * k, cw = (w - pad * 2 - gap) / 2;
        String[] chipLbl = {I18n.t("Tiempo"), I18n.t("Distancia") + " · " + distUnit};
        String[] chipVal = {tripOn ? tripTime : "0:00", tripOn ? tripDist : "0.0"};
        int[] chipCol = {CYAN, GREEN};
        for (int i = 0; i < 2; i++) {
            float x0 = pad + i * (cw + gap);
            box3d(x0, cy0, x0 + cw, cy0 + chipH, chipCol[i], 11 * k);
            float mx = x0 + cw / 2;
            txt.setTypeface(Typeface.DEFAULT_BOLD); txt.setTextSize(9.5f * k); txt.setColor(dc(LABEL, 0xFF263044));
            c.drawText((i == 0 ? "⏱ " : "") + chipLbl[i], mx, cy0 + 13.5f * k, txt);
            txt.setTypeface(bold);
            fit(chipVal[i], 22 * k, cw - 12 * k);
            txt.setColor(tripOn ? dc(Color3.WHITE, 0xFF05070C) : dc(DIM, 0xFF8A93A6));
            if (tripOn && !day) txt.setShadowLayer(6 * k, 0, 0, chipCol[i]);
            c.drawText(chipVal[i], mx, cy0 + chipH - 9 * k, txt);
            txt.clearShadowLayer();
        }

        int nTiles = 5;   // 2.23.0.121: siempre cinco cajas (rpm, temperatura, voltaje, carga y aceite), como antes
        float tilesH = 62 * k, ty = h - pad - tilesH, tg = 6 * k, tw = (w - pad * 2 - tg * (nTiles - 1)) / nTiles;

        // ── velocímetro en relieve ──
        float gTop = cy0 + chipH + 8 * k, gBottom = ty - 4 * k;
        float rad = Math.min(w / 2 - 22 * k, (gBottom - gTop - 14 * k) / 1.5f);
        float cx = w / 2, cy = gTop + rad + 12 * k;
        // cara: disco con luz arriba
        p.setColor(0xFFFFFFFF);
        p.setShader(new RadialGradient(cx, cy - rad * 0.35f, rad * 1.1f, day ? new int[]{0xFFFFFFFF, 0xFFE7ECF4, 0x00E7ECF4} : new int[]{0xFF1C3168, 0xFF0B1636, 0x00060B1C},
            new float[]{0f, 0.7f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, rad * 0.98f, p);
        p.setShader(null);
        // aro metálico (bisel): claro arriba, oscuro abajo
        r.set(cx - rad, cy - rad, cx + rad, cy + rad);
        stroke.setStrokeCap(Paint.Cap.BUTT);
        stroke.setStrokeWidth(22 * k);
        stroke.setColor(0xFFFFFFFF);
        stroke.setShader(new LinearGradient(0, cy - rad, 0, cy + rad * 0.5f, dc(0xFF5A6E9E, 0xFFFDFEFF), dc(0xFF0A1226, 0xFF8E9AB2), Shader.TileMode.CLAMP));
        c.drawArc(r, 146, 248, false, stroke);
        stroke.setShader(null);
        stroke.setStrokeWidth(1.2f * k); stroke.setColor(0x66FFFFFF);
        RectF ro = new RectF(cx - rad - 11 * k, cy - rad - 11 * k, cx + rad + 11 * k, cy + rad + 11 * k);
        c.drawArc(ro, 200, 140, false, stroke);   // reflejo arriba del bisel
        // canal oscuro
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeWidth(12 * k); stroke.setColor(dc(0xFF071022, 0xFFD3DAE6));
        c.drawArc(r, 150, 240, false, stroke);
        float f = Math.max(0, Math.min(1, val / max));
        if (f > 0.002f) {
            stroke.setColor(0xFFFFFFFF);
            SweepGradient sg = new SweepGradient(cx, cy, day ? ARC_DAY : ARC, ARC_POS);
            Matrix m = new Matrix();
            m.setRotate(150, cx, cy);
            sg.setLocalMatrix(m);
            stroke.setShader(sg);
            stroke.setAlpha(80); stroke.setStrokeWidth(22 * k);          // resplandor
            c.drawArc(r, 150, 240 * f, false, stroke);
            stroke.setAlpha(255); stroke.setStrokeWidth(9 * k);
            c.drawArc(r, 150, 240 * f, false, stroke);
            stroke.setShader(null);
            // punta brillante
            double a = Math.toRadians(150 + 240 * f);
            float px = cx + (float) Math.cos(a) * rad, py = cy + (float) Math.sin(a) * rad;
            int tc = arcColor(f);
            p.setColor(0xFFFFFFFF);
            p.setShader(new RadialGradient(px, py, 14 * k, new int[]{alpha(tc, 200), alpha(tc, 0)}, null, Shader.TileMode.CLAMP));
            c.drawCircle(px, py, 14 * k, p);
            p.setShader(null);
            p.setColor(0xFFFFFFFF);
            c.drawCircle(px, py, 3.6f * k, p);
        }
        // marcas y números
        int steps = 10;
        for (int i = 0; i <= steps; i++) {
            double a = Math.toRadians(150 + 240.0 * i / steps);
            float fi = (float) i / steps;
            float r1 = rad - 15 * k, r2 = rad - (i % 2 == 0 ? 24 : 20) * k;
            stroke.setStrokeWidth((i % 2 == 0 ? 2.2f : 1.3f) * k);
            stroke.setColor(ok && fi <= f + 0.001f ? arcColor(fi) : dc(DIM, 0xFF8A93A6));
            c.drawLine(cx + (float) Math.cos(a) * r1, cy + (float) Math.sin(a) * r1, cx + (float) Math.cos(a) * r2, cy + (float) Math.sin(a) * r2, stroke);
            if (i % 2 == 0 && rad > 60 * k) {
                txt.setTypeface(Typeface.DEFAULT_BOLD); txt.setTextSize(9.5f * k); txt.setColor(dc(0xFFAFC0E6, 0xFF2E3748));
                float r3 = rad - 33 * k;
                c.drawText(String.valueOf(Math.round(max * i / steps)), cx + (float) Math.cos(a) * r3, cy + (float) Math.sin(a) * r3 + 3.5f * k, txt);
            }
        }
        // número grande en relieve
        txt.setTypeface(bold);
        txt.setTextSize(Math.min(56 * k, rad * 0.66f));
        String num = ok ? String.valueOf(Math.round(val)) : "--";
        float ny = cy + txt.getTextSize() * 0.3f;
        txt.setColor(dc(0xCC000000, 0x40000000));
        c.drawText(num, cx + 2 * k, ny + 3 * k, txt);                        // sombra
        txt.setColor(0xFFFFFFFF);
        txt.setShader(new LinearGradient(0, ny - txt.getTextSize() * 0.75f, 0, ny, dc(0xFFFFFFFF, 0xFF0A0F1E), dc(0xFFA8EEFF, 0xFF26386A), Shader.TileMode.CLAMP));
        if (!day) txt.setShadowLayer(10 * k, 0, 0, ok && f > 0.002f ? arcColor(f) : CYAN);
        c.drawText(num, cx, ny, txt);
        txt.clearShadowLayer();
        txt.setShader(null);
        txt.setTypeface(Typeface.DEFAULT_BOLD); txt.setTextSize(11.5f * k); txt.setColor(ac(CYAN));
        c.drawText(mph ? "mph" : "km/h", cx, cy + rad * 0.5f, txt);
        // de dónde sale la velocidad: sin esto no se sabe si el número es de la pieza o del GPS
        txt.setTextSize(9.5f * k);
        txt.setColor(ac(speedObd ? GREEN : dc(0xFF7C8798, 0xFF8A93A6)));
        c.drawText(speedObd ? "OBD" : "GPS", cx, cy + rad * 0.5f - 13 * k, txt);

        // ── abajo: cuatro cajas (rpm, temperatura, gasolina, aceite) ──
        // sin la pieza no se deja «—» a secas: se dice el estado, para distinguir «no conectada» de «sin dato»
        boolean showRange = false;
        for (int i = 0; i < nTiles; i++) {
            String lbl, v; float fr; int col;
            showRange = false;
            final String na = i < obdMsg.length && obdMsg[i].length() > 0 ? obdMsg[i] : "—";
            if (i == 4) {                       // aceite: sale del kilometraje, no de la pieza OBD
                lbl = oilLabel.length() > 0 ? oilLabel : I18n.t("Aceite");
                v = oilText.length() > 0 ? oilText : na;
                fr = oilFrac; col = oilColor;
            } else if (i == 0) {
                lbl = I18n.t("Revoluciones"); v = obd && rpm >= 0 ? String.valueOf(rpm) : na; fr = rpm / 7000f;
                col = rpm > 5500 ? HOT : ORANGE;
            } else if (i == 1) {
                boolean has = obd && coolant != Integer.MIN_VALUE;
                lbl = I18n.t("Temperatura"); v = has ? coolant + "°" : na; fr = (coolant - 40) / 90f;
                col = coolant >= 105 ? HOT : coolant >= 100 ? WARN : PINK;
            } else if (i == 2) {
                // فولت البطارية من كمبيوتر العربية (0142) — أدق بكتير من قراية القطعة لنفسها
                boolean hasV = obd && !Float.isNaN(voltV);
                lbl = I18n.t("Voltaje"); v = hasV ? String.format(java.util.Locale.US, "%.1f V", voltV) : na;
                fr = (voltV - 11f) / 4f;
                col = voltV < 12.2f ? WARN : voltV > 15.2f ? HOT : GREEN;
            } else {
                lbl = I18n.t("Carga"); v = obd && load >= 0 ? load + "%" : na; fr = load / 100f;
                col = load > 85 ? HOT : load > 60 ? WARN : ORANGE;
            }
            boolean none = i == 4 ? false : (!obd || "—".equals(v));
            if (none) fr = 0;
            float tx = pad + i * (tw + tg), mx = tx + tw / 2;
            if (i == 4) oilRect.set(tx, ty, tx + tw, ty + tilesH);   // zona del toque
            box3d(tx, ty, tx + tw, ty + tilesH - 4 * k, none ? BLUE : col, 10 * k);
            col = ac(col);
            txt.setTypeface(Typeface.DEFAULT_BOLD); txt.setColor(dc(LABEL, 0xFF263044));
            fit(lbl, 10 * k, tw - 8 * k);
            c.drawText(lbl, mx, ty + 14 * k, txt);
            txt.setTypeface(bold); txt.setColor(none ? dc(DIM, 0xFF8A93A6) : dc(Color3.WHITE, 0xFF05070C));
            fit(v, 18 * k, tw - 8 * k);
            if (!none && !day) txt.setShadowLayer(5 * k, 0, 0, col);
            c.drawText(v, mx, ty + 36 * k, txt);
            txt.clearShadowLayer();
            float bx0 = tx + 8 * k, bx1 = tx + tw - 8 * k, by = ty + tilesH - 14 * k;
            stroke.setStrokeWidth(4.5f * k); stroke.setColor(dc(0xFF1A2C52, 0xFFD3DAE6));
            c.drawLine(bx0, by, bx1, by, stroke);
            if (fr > 0.01f) {
                float bx = bx0 + (bx1 - bx0) * Math.min(1, fr);
                stroke.setColor(0xFFFFFFFF);
                stroke.setShader(new LinearGradient(bx0, 0, bx1, 0, mix(col, 0xFFFFFFFF, 0.35f), col, Shader.TileMode.CLAMP));
                c.drawLine(bx0, by, bx, by, stroke);
                stroke.setShader(null);
            }
        }

    }

    /** Toque en la caja del aceite; fuera de ella el toque sigue siendo del tablero (pulsación larga = ajustes). */
    @Override public boolean onTouchEvent(android.view.MotionEvent e) {
        if (oilTap != null && oilRect.width() > 0) {   // 2.23.0.121: también sin configurar, para poder abrir sus ajustes
            int a = e.getAction();
            if (a == android.view.MotionEvent.ACTION_DOWN && oilRect.contains(e.getX(), e.getY())) {
                oilDown = true; oilDownAt = android.os.SystemClock.uptimeMillis();
                return true;
            }
            if (oilDown) {
                if (a == android.view.MotionEvent.ACTION_UP) {
                    oilDown = false;
                    oilTap.onOil(android.os.SystemClock.uptimeMillis() - oilDownAt >= 550);
                    return true;
                }
                if (a == android.view.MotionEvent.ACTION_CANCEL) { oilDown = false; return true; }
                return true;
            }
        }
        return super.onTouchEvent(e);
    }

    /** Blanco sin depender de android.graphics.Color (para que se lea claro arriba). */
    private static final class Color3 { static final int WHITE = 0xFFFFFFFF; }
}

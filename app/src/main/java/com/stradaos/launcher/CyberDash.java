package com.stradaos.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.View;

/**
 * Elsadek Car: tablero estilo cyber (neón azul y verde sobre azul marino). Velocímetro grande con arco de neón y,
 * debajo, en la misma tarjeta, rpm, temperatura del motor y gasolina (de la pieza OBD si está conectada; si no, «—»).
 * Arriba una línea con el viaje actual y abajo la barrita del aceite, para que la tarjeta no pierda nada.
 * La aguja/arco no salta: se acerca suave a la velocidad nueva y solo dibuja mientras se mueve.
 */
public class CyberDash extends View {
    static final int NAVY = 0xFF060B1C, NAVY2 = 0xFF0B1631, CYAN = 0xFF2FE6FF, GREEN = 0xFF39FF8E, DIM = 0xFF6F86B3,
        WARN = 0xFFFFB13B, HOT = 0xFFFF4D5E;

    private final float k;
    private float target, val, max = 200;
    private long last;
    private boolean ok, mph;
    private int rpm = -1, coolant = Integer.MIN_VALUE, fuel = -1;
    private boolean obd;
    private String trip = "", oilText = "";
    private float oilFrac = -1;
    private int oilColor = GREEN;

    private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG), stroke = new Paint(Paint.ANTI_ALIAS_FLAG),
        fill = new Paint(Paint.ANTI_ALIAS_FLAG), txt = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();

    public CyberDash(Context c, float scale) {
        super(c);
        k = scale;
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        txt.setTextAlign(Paint.Align.CENTER);
    }

    public void setUnit(boolean mph) { this.mph = mph; max = mph ? 120 : 200; invalidate(); }

    public void setSpeed(float v, boolean hasFix) {
        ok = hasFix;
        float t = hasFix ? Math.max(0, Math.min(max * 1.05f, v)) : 0;
        if (t == target) { invalidate(); return; }
        target = t;
        if (last == 0) last = SystemClock.uptimeMillis() - 16;
        postInvalidateOnAnimation();
    }

    /** Lo que llega de la pieza OBD; connected=false muestra «—». */
    public void setObd(boolean connected, int rpm, int coolant, int fuel) {
        obd = connected; this.rpm = rpm; this.coolant = coolant; this.fuel = fuel;
        invalidate();
    }

    public void setTrip(String t) { if (!t.equals(trip)) { trip = t; invalidate(); } }

    public void setOil(float frac, String text, int color) { oilFrac = frac; oilText = text; oilColor = color; invalidate(); }

    @Override
    protected void onDraw(Canvas c) {
        long now = SystemClock.uptimeMillis();
        if (last != 0) {
            float dt = Math.min(0.1f, Math.max(0f, (now - last) / 1000f));
            val += (target - val) * (1f - (float) Math.exp(-dt / 0.42f));
            if (Math.abs(target - val) < 0.04f) { val = target; last = 0; }
            else { last = now; postInvalidateOnAnimation(); }
        }
        float w = getWidth(), h = getHeight(), pad = 8 * k;

        // fondo azul marino con borde de neón
        r.set(0, 0, w, h);
        bg.setShader(new LinearGradient(0, 0, 0, h, NAVY2, NAVY, Shader.TileMode.CLAMP));
        c.drawRoundRect(r, 16 * k, 16 * k, bg);
        bg.setShader(null);
        stroke.setShader(null);
        stroke.setStrokeWidth(4 * k); stroke.setColor(0x262FE6FF);
        r.inset(2 * k, 2 * k);
        c.drawRoundRect(r, 15 * k, 15 * k, stroke);
        stroke.setStrokeWidth(1.2f * k); stroke.setColor(0x992FE6FF);
        c.drawRoundRect(r, 15 * k, 15 * k, stroke);

        // línea del viaje
        float y = pad + 13 * k;
        if (trip.length() > 0) {
            txt.setTypeface(Typeface.DEFAULT_BOLD); txt.setTextSize(12 * k); txt.setColor(CYAN);
            c.drawText(trip, w / 2, y, txt);
        }

        // ── velocímetro: arco de 240° con neón ──
        boolean oilRow = oilFrac >= 0;
        float tilesH = 62 * k, oilH = oilRow ? 26 * k : 0;
        float gTop = y + 6 * k, gBottom = h - pad - tilesH - oilH - 6 * k;
        float rad = Math.min(w / 2 - 18 * k, (gBottom - gTop) / 1.62f);
        float cx = w / 2, cy = gTop + rad + 10 * k;
        r.set(cx - rad, cy - rad, cx + rad, cy + rad);
        stroke.setStrokeWidth(10 * k); stroke.setColor(0xFF12213F);
        c.drawArc(r, 150, 240, false, stroke);
        float f = Math.max(0, Math.min(1, val / max));
        if (f > 0.002f) {
            SweepGradient sg = new SweepGradient(cx, cy, new int[]{GREEN, CYAN, CYAN, GREEN}, new float[]{0f, 0.42f, 0.9f, 1f});
            android.graphics.Matrix m = new android.graphics.Matrix();
            m.setRotate(150, cx, cy);
            sg.setLocalMatrix(m);
            stroke.setShader(sg);
            stroke.setAlpha(70); stroke.setStrokeWidth(20 * k);          // resplandor
            c.drawArc(r, 150, 240 * f, false, stroke);
            stroke.setAlpha(255); stroke.setStrokeWidth(8 * k);
            c.drawArc(r, 150, 240 * f, false, stroke);
            stroke.setShader(null);
        }
        // marcas
        fill.setStyle(Paint.Style.STROKE);
        int steps = 10;
        for (int i = 0; i <= steps; i++) {
            double a = Math.toRadians(150 + 240.0 * i / steps);
            float r1 = rad - 14 * k, r2 = rad - (i % 2 == 0 ? 22 : 18) * k;
            fill.setStrokeWidth((i % 2 == 0 ? 2 : 1.2f) * k);
            fill.setColor(i <= f * steps + 0.001f && ok ? CYAN : DIM);
            c.drawLine(cx + (float) Math.cos(a) * r1, cy + (float) Math.sin(a) * r1, cx + (float) Math.cos(a) * r2, cy + (float) Math.sin(a) * r2, fill);
            if (i % 2 == 0 && rad > 70 * k) {
                txt.setTypeface(Typeface.DEFAULT); txt.setTextSize(9.5f * k); txt.setColor(DIM);
                float r3 = rad - 32 * k;
                c.drawText(String.valueOf(Math.round(max * i / steps)), cx + (float) Math.cos(a) * r3, cy + (float) Math.sin(a) * r3 + 3.5f * k, txt);
            }
        }
        // número grande
        txt.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        txt.setTextSize(Math.min(54 * k, rad * 0.62f));
        String num = ok ? String.valueOf(Math.round(val)) : "--";
        txt.setColor(0x552FE6FF);
        c.drawText(num, cx + 1.5f * k, cy + txt.getTextSize() * 0.32f + 1.5f * k, txt);
        txt.setColor(0xFFE9FCFF);
        c.drawText(num, cx, cy + txt.getTextSize() * 0.32f, txt);
        txt.setTypeface(Typeface.DEFAULT); txt.setTextSize(11 * k); txt.setColor(CYAN);
        c.drawText(mph ? "mph" : "km/h", cx, cy + rad * 0.48f, txt);

        // ── rpm · temperatura · gasolina ──
        float ty = h - pad - oilH - tilesH, tw = (w - pad * 2 - 12 * k) / 3;
        String[] lbl = {I18n.t("Revoluciones"), I18n.t("Temperatura"), I18n.t("Gasolina")};
        for (int i = 0; i < 3; i++) {
            float tx = pad + i * (tw + 6 * k);
            r.set(tx, ty, tx + tw, ty + tilesH - 4 * k);
            fill.setStyle(Paint.Style.FILL); fill.setColor(0xFF0E1C3A);
            c.drawRoundRect(r, 10 * k, 10 * k, fill);
            stroke.setStrokeWidth(1 * k); stroke.setColor(0x552FE6FF);
            c.drawRoundRect(r, 10 * k, 10 * k, stroke);
            String v; float fr; int col;
            if (i == 0) { v = obd && rpm >= 0 ? String.valueOf(rpm) : "—"; fr = rpm / 7000f; col = rpm > 5500 ? HOT : GREEN; }
            else if (i == 1) {
                boolean has = obd && coolant != Integer.MIN_VALUE;
                v = has ? coolant + "°" : "—"; fr = (coolant - 40) / 90f;
                col = coolant >= 105 ? HOT : coolant >= 100 ? WARN : CYAN;
            } else { v = obd && fuel >= 0 ? fuel + "%" : "—"; fr = fuel / 100f; col = fuel >= 0 && fuel < 15 ? HOT : GREEN; }
            if ("—".equals(v)) { fr = 0; col = DIM; }
            float mx = tx + tw / 2;
            txt.setTypeface(Typeface.DEFAULT); txt.setTextSize(9.5f * k); txt.setColor(DIM);
            c.drawText(lbl[i], mx, ty + 14 * k, txt);
            txt.setTypeface(Typeface.DEFAULT_BOLD); txt.setTextSize(17 * k); txt.setColor(col == DIM ? DIM : 0xFFE9FCFF);
            c.drawText(v, mx, ty + 35 * k, txt);
            float bx0 = tx + 8 * k, bx1 = tx + tw - 8 * k, by = ty + tilesH - 14 * k;
            stroke.setStrokeWidth(4 * k); stroke.setColor(0xFF1A2C52);
            c.drawLine(bx0, by, bx1, by, stroke);
            if (fr > 0.01f) {
                stroke.setColor(col);
                c.drawLine(bx0, by, bx0 + (bx1 - bx0) * Math.min(1, fr), by, stroke);
            }
        }

        // ── aceite ──
        if (oilRow) {
            float oy = h - pad - oilH + 6 * k;
            txt.setTypeface(Typeface.DEFAULT); txt.setTextSize(10.5f * k); txt.setColor(0xFFC7D6F0);
            txt.setTextAlign(Paint.Align.RIGHT);
            c.drawText(oilText, w - pad - 2 * k, oy + 8 * k, txt);
            txt.setTextAlign(Paint.Align.CENTER);
            float bx0 = pad + 2 * k, bx1 = w * 0.46f, by = oy + 4 * k;
            stroke.setStrokeWidth(5 * k); stroke.setColor(0xFF1A2C52);
            c.drawLine(bx0, by, bx1, by, stroke);
            if (oilFrac > 0.01f) { stroke.setColor(oilColor); c.drawLine(bx0, by, bx0 + (bx1 - bx0) * Math.min(1, oilFrac), by, stroke); }
        }
    }
}

package com.stradaos.launcher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

/** Carátula circular con anillo de progreso (estilo de la referencia). */
public class PlayerArt extends View {
    private final float s;
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint prog = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint knob = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint art = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private Bitmap bitmap, placeholder;
    private float progress = -1f; // -1 = sin duración

    public PlayerArt(Context c, float scale, Bitmap placeholderIcon) {
        super(c);
        s = scale;
        placeholder = placeholderIcon;
        ring.setStyle(Paint.Style.STROKE);
        ring.setColor(Main.BTN);
        ring.setStrokeWidth(4 * s);
        prog.setStyle(Paint.Style.STROKE);
        prog.setColor(Main.RED);
        prog.setStrokeWidth(4 * s);
        prog.setStrokeCap(Paint.Cap.ROUND);
        knob.setColor(Main.RED);
        bg.setColor(Main.INNER);
    }

    public void setArt(Bitmap b) {
        bitmap = b;
        invalidate();
    }

    // ── Elsadek Car: estilo 3D (disco de vinilo que gira, aro de neón y barras de sonido) ──
    private boolean fancy, playing;
    private float angle, accent3 = 0;
    private long lastFrame;
    private final float[] bars = new float[36];
    private final java.util.Random rnd = new java.util.Random(3);

    public void setFancy(boolean on) { fancy = on; invalidate(); }

    public void setPlaying(boolean on) {
        if (on == playing) return;
        playing = on;
        lastFrame = 0;
        invalidate();
    }

    private static int alpha(int c, int a) { return (c & 0x00FFFFFF) | (a << 24); }

    private void drawFancy(Canvas c) {
        float w = getWidth(), h = getHeight(), cx = w / 2f, cy = h / 2f;
        float R = Math.min(w, h) / 2f - 4 * s;          // borde de las barras
        float rr = R - 14 * s;                           // aro de progreso
        float rd = rr - 9 * s;                           // disco
        long now = android.os.SystemClock.uptimeMillis();
        float dt = lastFrame == 0 ? 0 : Math.min(0.1f, (now - lastFrame) / 1000f);
        lastFrame = now;
        if (playing) angle = (angle + dt * 90f) % 360f;   // gira suave mientras suena
        Paint p = art; p.setShader(null); p.setStyle(Paint.Style.FILL); p.setColorFilter(null);

        // barras de sonido alrededor (se mueven solas mientras suena)
        Paint bp = knob;
        bp.setStrokeCap(Paint.Cap.ROUND);
        bp.setStrokeWidth(3.2f * s);
        bp.setStyle(Paint.Style.STROKE);
        int[] cols = {0xFF2FE6FF, 0xFF3D7BFF, 0xFFB04DFF, 0xFFFF3DA8, 0xFFFF8A3D, 0xFF39FF8E};
        for (int i = 0; i < bars.length; i++) {
            float tgt = playing ? 0.25f + rnd.nextFloat() * 0.75f : 0.12f;
            bars[i] += (tgt - bars[i]) * (playing ? 0.35f : 0.15f);
            double a = Math.toRadians(i * 360.0 / bars.length - 90);
            float r0 = rr + 7 * s, r1 = r0 + 2 * s + bars[i] * (R - r0 - 2 * s);
            float fi = i / (float) bars.length * cols.length;
            int ca = cols[(int) fi % cols.length], cb = cols[((int) fi + 1) % cols.length];
            float t = fi - (int) fi;
            int col = 0xFF000000 | ((int) (((ca >> 16) & 255) * (1 - t) + ((cb >> 16) & 255) * t) << 16)
                | ((int) (((ca >> 8) & 255) * (1 - t) + ((cb >> 8) & 255) * t) << 8) | (int) ((ca & 255) * (1 - t) + (cb & 255) * t);
            bp.setColor(alpha(col, playing ? 230 : 90));
            c.drawLine(cx + (float) Math.cos(a) * r0, cy + (float) Math.sin(a) * r0,
                cx + (float) Math.cos(a) * r1, cy + (float) Math.sin(a) * r1, bp);
        }
        bp.setStyle(Paint.Style.FILL);

        // sombra del disco
        p.setShader(new android.graphics.RadialGradient(cx, cy + 6 * s, rr + 6 * s, new int[]{0xAA000000, 0x00000000},
            new float[]{0.85f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy + 6 * s, rr + 6 * s, p);
        p.setShader(null);

        // aro de progreso: canal oscuro + neón con degradado
        box.set(cx - rr, cy - rr, cx + rr, cy + rr);
        Paint rp = prog;
        rp.setShader(null);
        rp.setStrokeWidth(6 * s);
        rp.setColor(0xFF141B30);
        c.drawCircle(cx, cy, rr, rp);
        float pr = progress >= 0 ? Math.max(0f, Math.min(1f, progress)) : (playing ? 1f : 0f);
        if (pr > 0) {
            android.graphics.SweepGradient sg = new android.graphics.SweepGradient(cx, cy,
                new int[]{0xFF2FE6FF, 0xFFB04DFF, 0xFFFF3DA8, 0xFFFF8A3D, 0xFF2FE6FF}, null);
            Matrix m = new Matrix(); m.setRotate(-90, cx, cy); sg.setLocalMatrix(m);
            rp.setColor(0xFFFFFFFF);
            rp.setShader(sg);
            rp.setAlpha(progress >= 0 ? 255 : 110);
            c.drawArc(box, -90f, pr * 360f, false, rp);
            rp.setAlpha(255);
            rp.setShader(null);
            if (progress >= 0) {
                double a = Math.toRadians(-90f + pr * 360f);
                float kx = cx + (float) (rr * Math.cos(a)), ky = cy + (float) (rr * Math.sin(a));
                p.setColor(0x66FFFFFF); c.drawCircle(kx, ky, 9 * s, p);
                p.setColor(0xFFFFFFFF); c.drawCircle(kx, ky, 5 * s, p);
            }
        }

        // disco de vinilo
        p.setColor(0xFFFFFFFF);
        p.setShader(new android.graphics.RadialGradient(cx, cy, rd, new int[]{0xFF2A2A30, 0xFF0B0B0F, 0xFF16161C, 0xFF050507},
            new float[]{0f, 0.55f, 0.9f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, rd, p);
        p.setShader(null);
        Paint gp = ring;
        gp.setShader(null);
        gp.setStrokeWidth(Math.max(1f, 0.8f * s));
        for (float gr = rd * 0.42f; gr < rd - 3 * s; gr += 3.2f * s) {   // surcos
            gp.setColor(((int) (gr / s)) % 2 == 0 ? 0x22FFFFFF : 0x14000000);
            c.drawCircle(cx, cy, gr, gp);
        }
        // etiqueta del centro (carátula o degradado con la nota), gira con el disco
        float rl = rd * 0.4f;
        c.save();
        c.rotate(angle, cx, cy);
        if (bitmap != null && !bitmap.isRecycled()) {
            BitmapShader sh = new BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            float scale = Math.max(2 * rl / bitmap.getWidth(), 2 * rl / bitmap.getHeight());
            Matrix m = new Matrix();
            m.setScale(scale, scale);
            m.postTranslate(cx - bitmap.getWidth() * scale / 2f, cy - bitmap.getHeight() * scale / 2f);
            sh.setLocalMatrix(m);
            p.setShader(sh);
            c.drawCircle(cx, cy, rl, p);
            p.setShader(null);
        } else {
            p.setShader(new android.graphics.LinearGradient(cx - rl, cy - rl, cx + rl, cy + rl,
                new int[]{0xFFFF3DA8, 0xFFB04DFF, 0xFF2FE6FF}, null, Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy, rl, p);
            p.setShader(null);
            if (placeholder != null) {
                float sz = rl * 1.0f;
                RectF d = new RectF(cx - sz / 2, cy - sz / 2, cx + sz / 2, cy + sz / 2);
                Paint ip = new Paint(Paint.FILTER_BITMAP_FLAG);
                c.drawBitmap(placeholder, null, d, ip);
            }
        }
        c.restore();
        gp.setStrokeWidth(2 * s); gp.setColor(0x55FFFFFF);
        c.drawCircle(cx, cy, rl, gp);
        // brillo fijo sobre el disco (no gira: así se ve que el disco da vueltas debajo)
        android.graphics.SweepGradient sheen = new android.graphics.SweepGradient(cx, cy,
            new int[]{0x00FFFFFF, 0x30FFFFFF, 0x00FFFFFF, 0x00FFFFFF, 0x22FFFFFF, 0x00FFFFFF, 0x00FFFFFF},
            new float[]{0f, 0.08f, 0.16f, 0.5f, 0.58f, 0.66f, 1f});
        Matrix sm = new Matrix(); sm.setRotate(-60, cx, cy); sheen.setLocalMatrix(sm);
        p.setShader(sheen);
        c.drawCircle(cx, cy, rd, p);
        p.setShader(null);
        // eje del centro
        p.setColor(0xFFDDE3EE); c.drawCircle(cx, cy, 4.5f * s, p);
        p.setColor(0xFF0B0B0F); c.drawCircle(cx, cy, 2 * s, p);
        // borde del disco con luz arriba
        gp.setStrokeWidth(1.5f * s);
        gp.setShader(new android.graphics.LinearGradient(0, cy - rd, 0, cy + rd, 0x88FFFFFF, 0x11FFFFFF, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, rd, gp);
        gp.setShader(null);

        if (playing) postInvalidateDelayed(40);   // ~25 cuadros por segundo: suave sin gastar mucho
    }

    public void setProgress(float p) {
        progress = p;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        if (fancy) { drawFancy(c); return; }
        float w = getWidth(), h = getHeight();
        float cx = w / 2f, cy = h / 2f;
        float rr = Math.min(w, h) / 2f - 8 * s;      // radio del anillo
        float ra = rr - 12 * s;                       // radio de la carátula

        box.set(cx - rr, cy - rr, cx + rr, cy + rr);
        c.drawCircle(cx, cy, rr, ring);
        if (progress >= 0) {
            float sweep = Math.max(0f, Math.min(1f, progress)) * 360f;
            c.drawArc(box, -90f, sweep, false, prog);
            double a = Math.toRadians(-90f + sweep);
            c.drawCircle(cx + (float) (rr * Math.cos(a)), cy + (float) (rr * Math.sin(a)), 6 * s, knob);
        }

        if (bitmap != null && !bitmap.isRecycled()) {
            BitmapShader sh = new BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            float scale = Math.max(2 * ra / bitmap.getWidth(), 2 * ra / bitmap.getHeight());
            Matrix m = new Matrix();
            m.setScale(scale, scale);
            m.postTranslate(cx - bitmap.getWidth() * scale / 2f, cy - bitmap.getHeight() * scale / 2f);
            sh.setLocalMatrix(m);
            art.setShader(sh);
            c.drawCircle(cx, cy, ra, art);
        } else {
            c.drawCircle(cx, cy, ra, bg);
            if (placeholder != null) {
                float sz = ra * 0.8f;
                RectF d = new RectF(cx - sz / 2, cy - sz / 2, cx + sz / 2, cy + sz / 2);
                Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
                p.setAlpha(150);
                if (Main.LIGHT) p.setColorFilter(new android.graphics.PorterDuffColorFilter(Main.MUTED, android.graphics.PorterDuff.Mode.SRC_IN));
                c.drawBitmap(placeholder, null, d, p);
            }
        }
    }
}

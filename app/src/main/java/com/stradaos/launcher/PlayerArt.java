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
        if (bitmap == b) return;
        bitmap = b;
        coverDirty = true;
        invalidate();
    }

    // Elsadek deck: squared cover, raised bezel, and a straight progress channel.
    private boolean fancy;
    private int accent;   // 2.23.0.124: color de marca para la linea de avance (Anghami)

    /** 2.23.0.124 (Mohamed): color del avance en la caratula (0 = el de siempre). */
    public void setAccent(int c) { accent = c; invalidate(); }
    private final Paint deck = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF face = new RectF();
    private final Matrix artMatrix = new Matrix();
    private BitmapShader cover;
    private Shader panelGradient;
    private boolean coverDirty = true;

    public void setFancy(boolean on) { fancy = on; invalidate(); }

    @Override
    protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        super.onSizeChanged(w, h, oldW, oldH);
        coverDirty = true;
        panelGradient = new android.graphics.LinearGradient(0, 0, Math.max(1, w), Math.max(1, h),
            Main.LIGHT ? new int[]{0xFFDAE6F5, 0xFFB9CBE2} : new int[]{0xFF435473, 0xFF182239, 0xFF101723},
            null, Shader.TileMode.CLAMP);
    }

    private void drawDeck(Canvas c) {
        float w = getWidth(), h = getHeight();
        if (w < 18 * s || h < 25 * s) return;
        float trackY = h - 6 * s;
        float side = Math.min(w - 10 * s, h - 17 * s);
        float left = (w - side) / 2f, top = Math.max(2 * s, (trackY - 7 * s - side) / 2f);
        float right = left + side, bottom = top + side, r = Math.min(15 * s, side * .15f);
        box.set(left, top + 3 * s, right, bottom + 3 * s);
        deck.setShader(null);
        deck.setColor(Main.LIGHT ? 0xFF879AB7 : 0xFF070D18);
        c.drawRoundRect(box, r, r, deck);
        box.set(left, top, right, bottom);
        deck.setShader(panelGradient);
        c.drawRoundRect(box, r, r, deck);
        deck.setShader(null);
        deck.setColor(Main.LIGHT ? 0xFF92A5C2 : 0xFF637A9E);
        deck.setStyle(Paint.Style.STROKE);
        deck.setStrokeWidth(s);
        c.drawRoundRect(box, r, r, deck);
        deck.setStyle(Paint.Style.FILL);
        face.set(left + 5 * s, top + 5 * s, right - 5 * s, bottom - 5 * s);
        if (coverDirty) {
            coverDirty = false;
            cover = null;
            if (bitmap != null && !bitmap.isRecycled()) {
                cover = new BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                float z = Math.max(face.width() / bitmap.getWidth(), face.height() / bitmap.getHeight());
                artMatrix.setScale(z, z);
                artMatrix.postTranslate(face.centerX() - bitmap.getWidth() * z / 2f,
                    face.centerY() - bitmap.getHeight() * z / 2f);
                cover.setLocalMatrix(artMatrix);
            }
        }
        if (cover != null && bitmap != null && !bitmap.isRecycled()) {
            deck.setShader(cover);
            c.drawRoundRect(face, r - 3 * s, r - 3 * s, deck);
            deck.setShader(null);
        } else {
            // Quiet empty state instead of a fake album or an animated level meter.
            float cx = face.centerX(), cy = face.centerY(), sz = side * .21f;
            deck.setStyle(Paint.Style.STROKE);
            deck.setStrokeWidth(1.3f * s);
            deck.setColor(Main.LIGHT ? 0xFF8A9FBC : 0xFF4F6383);
            c.drawCircle(cx, cy, side * .22f, deck);
            c.drawCircle(cx, cy, side * .31f, deck);
            deck.setStyle(Paint.Style.FILL);
            if (placeholder != null) {
                box.set(cx - sz / 2, cy - sz / 2, cx + sz / 2, cy + sz / 2);
                deck.setColorFilter(new android.graphics.PorterDuffColorFilter(Main.LIGHT ? 0xFF344F76 : 0xFFBBD7FF,
                    android.graphics.PorterDuff.Mode.SRC_IN));
                c.drawBitmap(placeholder, null, box, deck);
                deck.setColorFilter(null);
            }
        }
        deck.setStrokeCap(Paint.Cap.ROUND);
        deck.setStrokeWidth(4 * s);
        deck.setColor(Main.LIGHT ? 0xFF9DAEC7 : 0xFF3A4B68);
        c.drawLine(left, trackY, right, trackY, deck);
        if (progress >= 0) {
            float end = left + side * Math.max(0f, Math.min(1f, progress));
            deck.setColor(accent != 0 ? accent : (Main.LIGHT ? 0xFF205BA3 : 0xFF82C5FF));
            c.drawLine(left, trackY, end, trackY, deck);
            deck.setColor(accent != 0 ? 0xFFFFFFFF : (Main.LIGHT ? 0xFF173D70 : 0xFFE5F4FF));
            c.drawCircle(end, trackY, 3.4f * s, deck);
        }
    }

    public void setProgress(float p) {
        progress = p;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        if (fancy) { drawDeck(c); return; }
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

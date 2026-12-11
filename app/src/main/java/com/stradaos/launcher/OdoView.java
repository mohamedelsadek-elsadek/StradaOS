package com.stradaos.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.View;

/**
 * Elsadek Car: عدّاد المسافة بشكل شيب زي خانات «الوقت/المسافة» في التابلوه، وجواه خانات درم 3D
 * (تدرج غامق فوق وتحت ولامع في النص) والأرقام بتلف لفّة قصيرة لما الرقم يتغير.
 * بيتحط جانب شعار الماركة في الشاشة الرئيسية.
 */
public class OdoView extends View {
    private static final int DIGITS = 6;
    private static final long ANIM_MS = 300;

    private final float s;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint digit = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF cell = new RectF();
    private final RectF chip = new RectF();

    private final int[] shown = new int[DIGITS];
    private final int[] from = new int[DIGITS];
    private long value = -1;
    private long animT0;

    public OdoView(Context c, float scale) {
        super(c);
        s = scale;
        digit.setTypeface(Typeface.create("monospace", Typeface.BOLD));
        digit.setTextAlign(Paint.Align.CENTER);
        edge.setStyle(Paint.Style.STROKE);
        label.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        label.setTextAlign(Paint.Align.CENTER);
        setLayerType(LAYER_TYPE_SOFTWARE, null);   // عشان الظل جوه الأرقام يبان
    }

    /** الرقم اللي بيتعرض. أول مرة بيتحط من غير لفة، وبعد كده بيلف للرقم الجديد. */
    public void setValue(long v) {
        if (v < 0) v = 0;
        if (v == value) return;
        boolean first = value < 0;
        for (int i = DIGITS - 1, n = 0; i >= 0; i--, n++) {
            int d = (int) ((v / pow10(n)) % 10);
            from[i] = first ? d : shown[i];
            shown[i] = d;
        }
        value = v;
        animT0 = first ? 0 : SystemClock.uptimeMillis();
        invalidate();
    }

    private static long pow10(int n) {
        long p = 1;
        for (int i = 0; i < n; i++) p *= 10;
        return p;
    }

    private static float ease(float t) {
        float u = 1f - t;
        return 1f - u * u * u;
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;

        // ── الشيب نفسه: زي خانات الوقت/المسافة في التابلوه ──
        float rad = h * 0.42f;
        chip.set(0.5f * s, 0.5f * s, w - 0.5f * s, h - 0.5f * s);
        fill.setShader(new LinearGradient(0, chip.top, 0, chip.bottom,
            Main.LIGHT ? new int[]{0xFFFFFFFF, 0xFFE6EBF4} : new int[]{0xFF182349, 0xFF0A1230},
            null, Shader.TileMode.CLAMP));
        c.drawRoundRect(chip, rad, rad, fill);
        fill.setShader(null);
        edge.setStrokeWidth(Math.max(1f, 1.1f * s));
        edge.setColor(Main.LIGHT ? 0xFF3B7BD8 : 0xFF3DDCFF);
        c.drawRoundRect(chip, rad, rad, edge);

        // ── العنوان الصغير على الشمال ──
        label.setTextSize(h * 0.30f);
        label.setColor(Main.LIGHT ? 0xFF263044 : 0xFFAFC0E6);
        String lab = I18n.t("العداد");
        float labW = Math.min(w * 0.34f, label.measureText(lab) + 8 * s);
        c.drawText(lab, 6 * s + labW / 2f, h * 0.5f - (label.ascent() + label.descent()) / 2f, label);

        // ── خانات الدرم ──
        float x0 = 6 * s + labW + 4 * s, x1 = w - 5 * s;
        float commaW = (x1 - x0) * 0.05f;
        float cw = (x1 - x0 - commaW) / DIGITS;
        float pad = Math.max(1f, h * 0.10f);
        float radius = h * 0.16f;
        long now = SystemClock.uptimeMillis();
        float t = animT0 == 0 ? 1f : Math.min(1f, (now - animT0) / (float) ANIM_MS);
        if (t < 1f) postInvalidateDelayed(16);

        digit.setTextSize(Math.min(h * 0.60f, (cw - 2f * pad) / 0.66f));
        float x = x0;
        for (int i = 0; i < DIGITS; i++) {
            cell.set(x + pad * 0.5f, pad, x + cw - pad * 0.5f, h - pad);
            fill.setShader(new LinearGradient(0, cell.top, 0, cell.bottom,
                new int[]{0xFF3E444E, 0xFF1C2027, 0xFF0A0C10}, new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
            c.drawRoundRect(cell, radius, radius, fill);
            fill.setShader(null);
            edge.setStrokeWidth(Math.max(1f, 0.6f * s));
            edge.setColor(0x55FFFFFF);
            c.drawRoundRect(cell, radius, radius, edge);

            c.save();
            c.clipRect(cell);
            int a = from[i], b = shown[i];
            if (a != b && t < 1f) {
                float e = ease(t);
                drawDigit(c, a, cell, -e * cell.height());
                drawDigit(c, b, cell, (1f - e) * cell.height());
            } else {
                drawDigit(c, b, cell, 0);
            }
            c.restore();

            x += cw;
            if (i == 2) {   // فاصلة الآلاف
                fill.setColor(0xFFE6ECF7);
                c.drawCircle(x + commaW / 2f, h * 0.74f, Math.max(1f, h * 0.045f), fill);
                x += commaW;
            }
        }
    }

    private void drawDigit(Canvas c, int d, RectF r, float dy) {
        float base = r.centerY() - (digit.ascent() + digit.descent()) / 2f + dy;
        digit.setColor(0xFFFFFFFF);
        digit.setShadowLayer(1.4f * s, 0, 0.8f * s, 0xCC000000);
        c.drawText(String.valueOf(d), r.centerX(), base, digit);
        digit.clearShadowLayer();
    }
}

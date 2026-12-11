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
 * Elsadek Car: عدّاد المسافة بشكل عدّاد ميكانيكي (3D). كل رقم في خانة درم، والخانة ليها تدرج غامق فوق
 * وتحت ولامع في النص عشان تبان مجسّمة، والأرقام بتلف لفّة قصيرة لما الرقم يتغير (زي عدّاد العربية).
 * بيتحط جانب كلمة الماركة في الشاشة الرئيسية.
 */
public class OdoView extends View {
    private static final int DIGITS = 6;
    private static final long ANIM_MS = 300;

    private final float s;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint digit = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF cell = new RectF();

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
        float commaW = w * 0.05f;
        float cw = (w - commaW) / DIGITS;
        float pad = Math.max(1f, h * 0.06f);
        float radius = h * 0.16f;
        long now = SystemClock.uptimeMillis();
        float t = animT0 == 0 ? 1f : Math.min(1f, (now - animT0) / (float) ANIM_MS);
        if (t < 1f) postInvalidateDelayed(16);

        // حجم الرقم من عرض الخانة الأول (monospace عرضه ~0.62 من الحجم) عشان مايتقصّش، وبعدين من الارتفاع
        digit.setTextSize(Math.min(h * 0.66f, (cw - 2f * pad) / 0.66f));
        float x = 0;
        for (int i = 0; i < DIGITS; i++) {
            cell.set(x + pad, pad, x + cw - pad, h - pad);
            // جسم الدرم: غامق فوق، لامع في النص، غامق تحت
            fill.setShader(new LinearGradient(0, cell.top, 0, cell.bottom,
                Main.LIGHT ? new int[]{0xFFD3D9E4, 0xFFFDFDFE, 0xFFC1C8D5}
                           : new int[]{0xFF3E444E, 0xFF1C2027, 0xFF0A0C10},
                new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
            c.drawRoundRect(cell, radius, radius, fill);
            fill.setShader(null);
            edge.setStrokeWidth(Math.max(1f, 0.7f * s));
            edge.setColor(Main.LIGHT ? 0x55202A3A : 0x55FFFFFF);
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
            if (i == 2) {   // فاصلة الآلاف: نقطة صغيرة تحت
                fill.setColor(Main.LIGHT ? 0xFF2E3748 : 0xFFE6ECF7);
                c.drawCircle(x + commaW / 2f, h * 0.80f, Math.max(1f, h * 0.055f), fill);
                x += commaW;
            }
        }
    }

    private void drawDigit(Canvas c, int d, RectF r, float dy) {
        float base = r.centerY() - (digit.ascent() + digit.descent()) / 2f + dy;
        digit.setColor(Main.LIGHT ? 0xFF10141A : 0xFFFFFFFF);
        digit.setShadowLayer(1.6f * s, 0, 0.9f * s, Main.LIGHT ? 0x33000000 : 0xCC000000);
        c.drawText(String.valueOf(d), r.centerX(), base, digit);
        digit.clearShadowLayer();
    }
}

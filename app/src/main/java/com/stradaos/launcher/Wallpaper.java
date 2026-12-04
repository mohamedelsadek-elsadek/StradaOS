package com.stradaos.launcher;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.Shader;

import java.io.File;
import java.util.Random;

/**
 * Elsadek Car: خلفية الشاشة الرئيسية ورا الكروت. الجاهزة بتترسم بالكود (من غير صور تقيلة)،
 * أو صورة من عند المستخدم بتتقص على مقاس الشاشة وتتغمّق شوية عشان الكلام يبان.
 */
final class Wallpaper {
    static final String[] KEYS = {"none", "stars", "sunset", "aurora", "photo"};
    static final String[] NAMES = {"من غير", "نجوم", "غروب", "شفق أخضر", "صورة من عندك"};

    static Bitmap make(String kind, int w, int h, File photo) {
        if (w <= 0 || h <= 0 || kind == null || "none".equals(kind)) return null;
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        if ("photo".equals(kind)) {
            if (photo == null || !photo.exists()) return null;
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(photo.getAbsolutePath(), o);
            int sample = 1;
            while (o.outWidth / (sample * 2) >= w && o.outHeight / (sample * 2) >= h) sample *= 2;
            BitmapFactory.Options d = new BitmapFactory.Options();
            d.inSampleSize = sample;
            Bitmap src = BitmapFactory.decodeFile(photo.getAbsolutePath(), d);
            if (src == null) return null;
            // قص من النص بنفس نسبة الشاشة
            float k = Math.max(w / (float) src.getWidth(), h / (float) src.getHeight());
            int cw = (int) (w / k), ch = (int) (h / k);
            int cx = (src.getWidth() - cw) / 2, cy = (src.getHeight() - ch) / 2;
            p.setFilterBitmap(true);
            c.drawBitmap(src, new Rect(cx, cy, cx + cw, cy + ch), new Rect(0, 0, w, h), p);
            src.recycle();
            c.drawColor(0x80000000);
            return b;
        }
        int[] base; int[][] glows; boolean stars;
        if ("sunset".equals(kind)) {
            base = new int[]{0xFF140B26, 0xFF3B1640, 0xFF7A2A3A, 0xFF1A0D16};
            glows = new int[][]{{50, 78, 60, 0x66FF7A2A}, {20, 20, 45, 0x335A2D9C}};
            stars = false;
        } else if ("aurora".equals(kind)) {
            base = new int[]{0xFF04101A, 0xFF07202A, 0xFF061318, 0xFF03080C};
            glows = new int[][]{{30, 25, 55, 0x5530D0A0}, {75, 40, 50, 0x443070F0}, {55, 85, 45, 0x2230A0D0}};
            stars = true;
        } else {   // نجوم
            base = new int[]{0xFF0A0E26, 0xFF140F32, 0xFF0B0A20, 0xFF05060F};
            glows = new int[][]{{25, 30, 50, 0x554A2A9C}, {78, 65, 48, 0x44205AA0}, {55, 10, 35, 0x22FF6A3A}};
            stars = true;
        }
        p.setShader(new LinearGradient(0, 0, w * 0.3f, h, base, new float[]{0f, 0.4f, 0.75f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        float m = Math.max(w, h);
        for (int[] g : glows) {
            float gx = w * g[0] / 100f, gy = h * g[1] / 100f, r = m * g[2] / 100f;
            p.setShader(new RadialGradient(gx, gy, r, g[3], g[3] & 0x00FFFFFF, Shader.TileMode.CLAMP));
            c.drawCircle(gx, gy, r, p);
        }
        p.setShader(null);
        if (stars) {
            Random rnd = new Random(7);
            int n = w * h / 3500;
            float u = Math.max(1f, m / 1280f);
            for (int i = 0; i < n; i++) {
                float sx = rnd.nextFloat() * w, sy = rnd.nextFloat() * h;
                float r = (0.4f + rnd.nextFloat() * rnd.nextFloat() * 1.6f) * u;
                int a = 70 + rnd.nextInt(186);
                p.setColor((a << 24) | (rnd.nextInt(5) == 0 ? 0xFFE6C8 : 0xFFFFFF));
                c.drawCircle(sx, sy, r, p);
            }
        }
        return b;
    }
}

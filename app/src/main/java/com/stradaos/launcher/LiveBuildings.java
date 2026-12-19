package com.stradaos.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.util.LruCache;
import android.view.View;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.concurrent.LinkedBlockingDeque;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.zip.GZIPInputStream;

/** Independent, optional building-only overlay. No geometry, error or latency changes the underlying map. */
final class LiveBuildings {
    static final String ATTRIBUTION = "OpenFreeMap · © OpenMapTiles · © OpenStreetMap";
    private static final String ROOT = "https://tiles.openfreemap.org/";
    private static final int ZOOM = 14, WRAP = 1 << ZOOM, LIMIT = 64;
    private static final long DAY = 86400000L;
    private static final ThreadPoolExecutor LOADER = new ThreadPoolExecutor(1, 1, 25, TimeUnit.SECONDS,
        new LinkedBlockingDeque<Runnable>(6));
    static { LOADER.allowCoreThreadTimeOut(true); }
    // Accessed by the single loader thread unless marked otherwise.
    private static String template;
    private static long templateAt, templateRetryAt, serviceRetryAt, lastDiskTrim;
    private static final LruCache<Integer, BuildingTile> MEM = new LruCache<Integer, BuildingTile>(18);
    private static final LruCache<Integer, Long> RETRY = new LruCache<Integer, Long>(32);
    private static final HashSet<Integer> PENDING = new HashSet<Integer>();
    private final View target;
    private final File directory;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float dens;
    private boolean showNumbers;
    private int labelsDrawn;
    private long lastDiag;
    /** Rumbo del camino en grados (0 = norte); lo pone la vista en cada cuadro. */
    static volatile float routeBearing = Float.NaN;
    /** Calles agrupadas por nombre: se pintan enteras, no por trozos sueltos. */
    private static final class StreetGroup {
        final Path line = new Path();
        float sameLen, oppLen, totalLen;
    }
    private final java.util.HashMap<String, StreetGroup> streetGroups = new java.util.HashMap<String, StreetGroup>();
    private boolean hasStreets;
    private int dbgStreetFeats, dbgSame, dbgOpp;
    private final Path roofs = new Path(), wallNear = new Path(), wallSide = new Path();
    private final float[] points = new float[4];
    private final float[] transformed = new float[4];
    private final DrawItem[] visible = new DrawItem[LIMIT];
    private int visibleCount;
    private float ccx, ccy, sn, cs, rc, rs, pY, depthHeight, w, h, unitM;

    LiveBuildings(Context c, View target) {
        this.target = target;
        directory = new File(c.getCacheDir(), "live_buildings_v1");
        dens = c.getResources().getDisplayMetrics().density;
        label.setTypeface(Typeface.DEFAULT_BOLD);
        label.setTextAlign(Paint.Align.CENTER);
        for (int i = 0; i < visible.length; i++) visible[i] = new DrawItem();
        roofs.setFillType(Path.FillType.EVEN_ODD);
    }

    /** Coordinates passed in the same world plane as the raster tile draw; projected to screen in one view. */
    boolean draw(Canvas canvas, float width, float height, double lat, double fx, double fy, float cx, float cy,
                 float tileSize, int groundN, float angle, float pitch, float perspectiveY, boolean light, boolean fetch) {
        this.w = width; this.h = height; ccx = cx; ccy = cy;
        // Los números de portal sólo se dibujan de cerca: a partir de zoom 16.4 y sin llenar la pantalla.
        showNumbers = Math.log(Math.max(1f, tileSize * groundN / 256f)) / Math.log(2) >= 16.2f;
        labelsDrawn = 0;
        streetGroups.clear(); hasStreets = false;
        dbgStreetFeats = 0; dbgSame = 0; dbgOpp = 0;
        double a = Math.toRadians(pitch);
        sn = (float) Math.sin(a); cs = (float) Math.cos(a);
        double r = Math.toRadians(-angle);
        rc = (float) Math.cos(r); rs = (float) Math.sin(r);
        pY = perspectiveY;
        depthHeight = sn > 0.01f ? pY * cs / sn : 0;
        // Web Mercator units per metre at the current latitude.
        unitM = (float) (tileSize * groundN / (40075016.686 * Math.max(0.1, Math.cos(Math.toRadians(lat)))));
        float wideTile = tileSize * groundN / WRAP;
        double cX = fx * WRAP / groundN, cY = fy * WRAP / groundN;
        int tx0 = (int) Math.floor(cX), ty0 = (int) Math.floor(cY);
        // At driving zoom (16+) one vector tile spans at least four base tiles. Only inspect near the camera.
        int reach = Math.min(1, Math.max(0, (int) Math.ceil(Math.max(width, height) * 2.4 / wideTile)));
        visibleCount = 0;
        collect(tx0, ty0, cX, cY, wideTile, fetch);
        for (int dy = -reach; dy <= reach; dy++) for (int dx = -reach; dx <= reach; dx++) {
            if (dx == 0 && dy == 0) continue;
            float edgeX = (float) (dx < 0 ? cX - tx0 : tx0 + 1 - cX) * wideTile;
            float edgeY = (float) (dy < 0 ? cY - ty0 : ty0 + 1 - cY) * wideTile;
            if ((dx != 0 && edgeX > width * 0.85f) || (dy != 0 && edgeY > height * 1.75f)) continue;
            collect(tx0 + dx, ty0 + dy, cX, cY, wideTile, fetch);
        }
        if (visibleCount == 0) return false;
        // Bounded insertion sort avoids temporary arrays on the rendering thread.
        for (int i = 1; i < visibleCount; i++) {
            DrawItem item = visible[i]; int j = i;
            while (j > 0 && visible[j - 1].depth > item.depth) { visible[j] = visible[j - 1]; j--; }
            visible[j] = item;
        }
        // Roofs/walls precede route, marker and HUD; raster labels stay in the base image.
        canvas.save();
        canvas.clipRect(0, 0, w, h);
        for (int i = 0; i < visibleCount; i++) drawBuilding(canvas, visible[i], light);
        canvas.restore();
        long nowMs = SystemClock.elapsedRealtime();
        if (nowMs - lastDiag > 4000) {
            lastDiag = nowMs;
            int withNum = 0;
            for (int i = 0; i < visibleCount; i++) if (visible[i].b.number != null) withNum++;
            android.util.Log.d("LiveBuildings", "draw visible=" + visibleCount + " withNum=" + withNum
                + " labels=" + labelsDrawn + " showNumbers=" + showNumbers
                + " zoomCalc=" + (Math.log(Math.max(1f, tileSize * groundN / 256f)) / Math.log(2))
                + " tilt=" + pitch + " unitM=" + unitM
                + " streetFeats=" + dbgStreetFeats + " same=" + dbgSame + " opp=" + dbgOpp
                + " bearing=" + routeBearing + " hasStreets=" + hasStreets);
        }
        return true;
    }

    /**
     * Calles de un solo sentido: se agrupan por nombre y se pintan enteras. Cada trozo con sentido
     * declarado vota a favor o en contra del rumbo del camino; el grupo entero toma el color ganador.
     */
    private void collectStreets(BuildingTile tile, float ox, float oy, float sz) {
        dbgStreetFeats += tile.streets.length;
        if (tile.streets.length == 0 || Float.isNaN(routeBearing)) return;
        float maxM = 170f;
        for (BuildingTile.Street st : tile.streets) {
            if (st.name == null || st.name.length() == 0) continue;
            StreetGroup g = streetGroups.get(st.name);
            if (g == null) { g = new StreetGroup(); streetGroups.put(st.name, g); }
            int n = st.xy.length / 2;
            float prevX = 0, prevY = 0;
            boolean have = false;
            for (int i = 0; i < n; i++) {
                float wx = ox + st.xy[i * 2] * sz, wy = oy + st.xy[i * 2 + 1] * sz;
                float rx = rc * wx - rs * wy, ry = rs * wx + rc * wy;
                float d = 1 + pY * ry;
                if (d <= 0.3f) { have = false; continue; }
                float sx = ccx + rx / d, sy = ccy + cs * ry / d;
                if (!have) { prevX = sx; prevY = sy; have = true; continue; }
                float mx2 = (prevX + sx) * 0.5f, my2 = (prevY + sy) * 0.5f;
                float len = (float) Math.hypot(sx - prevX, sy - prevY);
                float dm = (float) Math.hypot(mx2 - ccx, my2 - ccy) * unitM;
                float deg = (float) Math.toDegrees(Math.atan2(sx - prevX, -(sy - prevY)));
                g.line.moveTo(prevX, prevY);
                g.line.lineTo(sx, sy);
                prevX = sx; prevY = sy;
                if (sx < -80 || sx > w + 80 || sy < -80 || sy > h + 80) continue;
                if (dm > maxM) continue;
                if (st.oneway < 0) deg += 180f;
                deg = (deg + 360f) % 360f;
                float diff = Math.abs(deg - routeBearing) % 360f;
                if (diff > 180f) diff = 360f - diff;
                if (diff >= 50f && diff <= 130f) continue;
                g.totalLen += len;
                if (diff < 50f) g.sameLen += len; else g.oppLen += len;
            }
            if (g.totalLen > 0) hasStreets = true;
        }
    }

    /** Dibuja las calles de sentido; lo llama la vista después del velo para que no se apaguen. */
    void drawStreets(Canvas c, Paint p) {
        if (!hasStreets) return;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(5.2f * dens);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        for (StreetGroup g : streetGroups.values()) {
            if (g.totalLen < 36f) continue;
            boolean same = g.sameLen > g.oppLen * 1.25f, opp = g.oppLen > g.sameLen * 1.25f;
            if (!same && !opp) continue;
            p.setColor(same ? 0xFF8FE9BE : 0xFFD08A55);
            c.drawPath(g.line, p);
            if (same) dbgSame++; else dbgOpp++;
        }
    }

    private void collect(int x, int y, double cx, double cy, float sz, boolean fetch) {
        if (y < 0 || y >= WRAP) return;
        int wrapped = (x % WRAP + WRAP) % WRAP;
        BuildingTile tile = get(wrapped, y, fetch);
        if (tile == null) return;
        float ox = (float) (x - cx) * sz, oy = (float) (y - cy) * sz;
        collectStreets(tile, ox, oy, sz);
        for (BuildingTile.Footprint building : tile.buildings) {
            float mx = ox + building.centerX * sz, my = oy + building.centerY * sz;
            // Vector service includes a buffer; give a footprint a single owner tile by its centre.
            if (building.centerX < 0 || building.centerX >= 1 || building.centerY < 0 || building.centerY >= 1) continue;
            if (Math.abs(mx) > Math.max(w, h) * 2.3 || Math.abs(my) > Math.max(w, h) * 2.3) continue;
            float rx = rc * mx - rs * my, ry = rs * mx + rc * my;
            float d = 1 + pY * ry;
            if (d <= 0.3f) continue;
            float sx = ccx + rx / d, sy = ccy + cs * ry / d;
            float ext = Math.max(building.maxX - building.minX, building.maxY - building.minY) * sz / d;
            // El recorte se mide por el tamano del edificio: uno grande puede tapar la pantalla con el centro fuera.
            float margin = ext + 32f;
            if (sx < -margin || sx > w + margin || sy < h * .10f - margin || sy > h * 1.22f + margin) continue;
            if (ext < 5f) continue;
            // Con los números activos también entran los edificios bajos: se dibujan planos y su portal se ve igual.
            if (building.height * unitM * sn / d < 1.45f && !(showNumbers && ext >= 20f)) continue;
            if (visibleCount == LIMIT) break;
            DrawItem item = visible[visibleCount++];
            item.b = building; item.ox = ox; item.oy = oy; item.sz = sz; item.depth = ry;
        }
    }

    private static final class DrawItem {
        BuildingTile.Footprint b;
        float ox, oy, sz, depth;
    }

    private boolean point(float x, float y, float z, float[] out, int i) {
        float rx = rc * x - rs * y, ry = rs * x + rc * y;
        float div = 1 + pY * ry + depthHeight * z;
        if (div < 0.30f) return false;
        out[i] = ccx + rx / div;
        out[i + 1] = ccy + (cs * ry - sn * z) / div;
        return Math.abs(out[i]) < w * 4 && Math.abs(out[i + 1]) < h * 4;
    }

    private void drawBuilding(Canvas c, DrawItem d, boolean light) {
        float cap = Math.min(w, h) * 0.17f;
        float top = Math.min(cap, d.b.height * unitM), base = Math.min(cap, d.b.base * unitM);
        boolean flat = top - base < 0.65f;
        if (flat) {
            // Edificio bajo: sin paredes, pero el tejado (y su número) sí se ve.
            float ext0 = Math.max(d.b.maxX - d.b.minX, d.b.maxY - d.b.minY) * d.sz;
            if (!showNumbers || ext0 < 20f) return;
            top = base;
        }
        // Validate all corners before emitting walls; never join points clipped by the camera plane.
        for (float[] ring : d.b.rings) for (int i = 0; i < ring.length; i += 2) {
            float x = d.ox + ring[i] * d.sz, y = d.oy + ring[i + 1] * d.sz;
            if (!point(x, y, top, points, 0) || !point(x, y, base, points, 2)) return;
        }
        paint.setStyle(Paint.Style.FILL);
        // Batch walls by shade to avoid one Canvas draw call per edge.
        wallNear.rewind(); wallSide.rewind();
        boolean near = false, side = false;
        // MVT rings have clockwise outer winding in y-down tile space; positive cross-product faces camera.
        for (float[] ring : d.b.rings) {
            int j = ring.length - 2;
            for (int i = 0; i < ring.length; j = i, i += 2) {
                float x0 = d.ox + ring[j] * d.sz, y0 = d.oy + ring[j + 1] * d.sz;
                float x1 = d.ox + ring[i] * d.sz, y1 = d.oy + ring[i + 1] * d.sz;
                point(x0, y0, base, points, 0); point(x1, y1, base, points, 2);
                point(x0, y0, top, transformed, 0); point(x1, y1, top, transformed, 2);
                float edgeX = points[2] - points[0], edgeY = points[3] - points[1];
                float cross = edgeX * (transformed[1] - points[1]) - edgeY * (transformed[0] - points[0]);
                if (cross <= 0.25f) continue;
                Path wall = edgeY > 0 ? wallSide : wallNear;
                if (edgeY > 0) side = true; else near = true;
                wall.moveTo(points[0], points[1]); wall.lineTo(points[2], points[3]);
                wall.lineTo(transformed[2], transformed[3]); wall.lineTo(transformed[0], transformed[1]); wall.close();

            }
        }
        if (side) { paint.setColor(light ? 0xEA617184 : 0xEB233858); c.drawPath(wallSide, paint); }
        if (near) { paint.setColor(light ? 0xED8596AB : 0xEA405882); c.drawPath(wallNear, paint); }
        roofs.rewind();
        for (float[] ring : d.b.rings) {
            for (int i = 0; i < ring.length; i += 2) {
                point(d.ox + ring[i] * d.sz, d.oy + ring[i + 1] * d.sz, top, transformed, 0);
                if (i == 0) roofs.moveTo(transformed[0], transformed[1]); else roofs.lineTo(transformed[0], transformed[1]);
            }
            roofs.close();
        }
        paint.setColor(light ? 0xE7C9D8E6 : 0xE658739A);
        c.drawPath(roofs, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1);
        paint.setColor(light ? 0xDDF8FCFF : 0xDDAECEF1);
        c.drawPath(roofs, paint);
        if (showNumbers && d.b.number != null && labelsDrawn < 24) drawNumber(c, d, top);
    }

    /** Número de portal encima del tejado, sólo en edificios que ya se ven grandes en pantalla. */
    private void drawNumber(Canvas c, DrawItem d, float top) {
        float ext = Math.max(d.b.maxX - d.b.minX, d.b.maxY - d.b.minY) * d.sz;
        if (ext < 22f) return;
        if (!point(d.ox + d.b.centerX * d.sz, d.oy + d.b.centerY * d.sz, top, transformed, 0)) return;
        labelsDrawn++;
        float size = Math.max(8f * dens, Math.min(14f * dens, ext * 0.30f));
        label.setTextSize(size);
        float ty = transformed[1] + size * 0.36f;
        label.setStyle(Paint.Style.STROKE);
        label.setStrokeWidth(2.6f * dens);
        label.setColor(0xC4000000);
        c.drawText(d.b.number, transformed[0], ty, label);
        label.setStyle(Paint.Style.FILL);
        label.setColor(0xFFFFFFFF);
        c.drawText(d.b.number, transformed[0], ty, label);
    }

    private BuildingTile get(final int x, final int y, final boolean fetch) {
        final int key = x << ZOOM | y;
        BuildingTile cached = MEM.get(key);
        if (cached != null) return cached;
        synchronized (PENDING) {
            Long after = RETRY.get(key);
            if (PENDING.size() >= 6 || !target.isShown() || (after != null && SystemClock.elapsedRealtime() < after)
                    || !PENDING.add(key)) return null;
        }
        try {
            LOADER.execute(new Runnable() { public void run() {
                android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
                try {
                    BuildingTile tile = readTile(x, y, fetch);
                    if (tile == null) RETRY.put(key, SystemClock.elapsedRealtime() + 45000);
                    else {
                        MEM.put(key, tile);
                        target.postInvalidate();
                    }
                } catch (Exception ignored) {
                    RETRY.put(key, SystemClock.elapsedRealtime() + 60000);
                } finally {
                    synchronized (PENDING) { PENDING.remove(key); }
                }
            }});
        } catch (java.util.concurrent.RejectedExecutionException ignored) {
            synchronized (PENDING) { PENDING.remove(key); }
        }
        return null;
    }

    private BuildingTile readTile(int x, int y, boolean fetch) throws Exception {
        long now = System.currentTimeMillis();
        File file = new File(directory, x + "_" + y + ".pbf");
        BuildingTile stale = null;
        if (file.isFile()) {
            try {
                stale = BuildingTile.decode(read(new FileInputStream(file), BuildingTile.MAX_BYTES));
                if (!fetch || now - file.lastModified() < 7 * DAY) return stale;
            } catch (IOException e) { file.delete(); }
        }
        if (!fetch || now < serviceRetryAt) return stale;
        try {
            String url = url(x, y, now);
            if (url == null) return stale;
            byte[] raw = http(url, BuildingTile.MAX_BYTES);
            BuildingTile result = BuildingTile.decode(raw);
            if (directory.isDirectory() || directory.mkdirs()) {
                File work = new File(directory, "downloading.tmp");
                try {
                    FileOutputStream out = new FileOutputStream(work);
                    try { out.write(raw); } finally { out.close(); }
                    if (!work.renameTo(file)) work.delete();
                    trim(now);
                } catch (IOException ignored) { work.delete(); }
            }
            return result;
        } catch (Exception e) {
            serviceRetryAt = Math.max(serviceRetryAt, now + 60000L);
            return stale;
        }
    }

    private static String url(int x, int y, long now) throws Exception {
        if (template == null || now - templateAt >= DAY) {
            if (now >= templateRetryAt) {
                try {
                    JSONObject info = new JSONObject(new String(http(ROOT + "planet", 128 * 1024), "UTF-8"));
                    JSONArray list = info.getJSONArray("tiles");
                    String t = list.getString(0);
                    // Constrain the TileJSON indirection to this exact provider and URL pattern.
                    if (!t.matches("https://tiles\\.openfreemap\\.org/planet/[A-Za-z0-9_-]+/\\{z\\}/\\{x\\}/\\{y\\}\\.pbf")) {
                        throw new IOException("Unexpected OpenFreeMap tile template");
                    }
                    template = t;
                    templateAt = now;
                } catch (Exception e) { templateRetryAt = now + 120000L; if (template == null) throw e; }
            }
        }
        return template == null ? null : template.replace("{z}", String.valueOf(ZOOM))
            .replace("{x}", String.valueOf(x)).replace("{y}", String.valueOf(y));
    }

    private static byte[] http(String url, int cap) throws Exception {
        HttpURLConnection c = Net.open(url, 3500);
        c.setInstanceFollowRedirects(false);
        c.setRequestProperty("User-Agent", "ElsadekCar/2.23 (Android launcher; OpenFreeMap buildings)");
        try {
            int response = c.getResponseCode();
            if (response != 200) {
                if (response == 429 || response == 503) {
                    String value = c.getHeaderField("Retry-After");
                    long backoff = 5 * 60000L;
                    if (value != null) {
                        try { backoff = Math.max(backoff, Math.min(7 * DAY / 1000, Long.parseLong(value)) * 1000L); }
                        catch (NumberFormatException ignored) {
                            long date = c.getHeaderFieldDate("Retry-After", -1);
                            if (date > 0) backoff = Math.max(backoff, date - System.currentTimeMillis());
                        }
                    }
                    serviceRetryAt = Math.max(serviceRetryAt, System.currentTimeMillis() + backoff);
                }
                throw new IOException("Building tile unavailable");
            }
            byte[] b = read(c.getInputStream(), cap);
            if (b.length > 2 && (b[0] & 255) == 31 && (b[1] & 255) == 139) {
                return read(new GZIPInputStream(new ByteArrayInputStream(b)), cap);
            }
            return b;
        } finally { c.disconnect(); }
    }

    private static byte[] read(InputStream in, int cap) throws IOException {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) {
                if (n > cap - out.size()) throw new IOException("Oversize response");
                out.write(buf, 0, n);
            }
            return out.toByteArray();
        } finally { in.close(); }
    }

    private void trim(long now) {
        if (now - lastDiskTrim < 600000L) return;
        lastDiskTrim = now;
        File[] fs = directory.listFiles();
        if (fs == null) return;
        long size = 0;
        for (File f : fs) size += f.length();
        if (size <= 12L * 1024 * 1024) return;
        Arrays.sort(fs, new Comparator<File>() {
            public int compare(File a, File b) { long x = a.lastModified(), y = b.lastModified(); return x < y ? -1 : x > y ? 1 : 0; }
        });
        for (File f : fs) {
            if (size <= 9L * 1024 * 1024) break;
            long n = f.length(); if (f.delete()) size -= n;
        }
    }
}

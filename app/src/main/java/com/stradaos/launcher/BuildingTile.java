package com.stradaos.launcher;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;

/** Bounded reader for the building polygon layer of a Mapbox vector tile (MVT v2). */
final class BuildingTile {
    static final int MAX_BYTES = 4 * 1024 * 1024;
    static final int MAX_BUILDINGS = 900;
    static final BuildingTile EMPTY = new BuildingTile(new Footprint[0]);
    final Footprint[] buildings;
    BuildingTile(Footprint[] buildings) { this.buildings = buildings; }

    static final class Footprint {
        final float[][] rings; // normalized x/y pairs, in tile coordinates (y increases toward south)
        final float height, base, minX, minY, maxX, maxY, centerX, centerY;
        Footprint(float[][] rings, float height, float base) {
            this.rings = rings; this.height = height; this.base = base;
            float x0 = Float.MAX_VALUE, y0 = x0, x1 = -x0, y1 = -x0;
            for (float[] ring : rings) for (int i = 0; i < ring.length; i += 2) {
                x0 = Math.min(x0, ring[i]); y0 = Math.min(y0, ring[i + 1]);
                x1 = Math.max(x1, ring[i]); y1 = Math.max(y1, ring[i + 1]);
            }
            minX = x0; minY = y0; maxX = x1; maxY = y1;
            centerX = (x0 + x1) * 0.5f; centerY = (y0 + y1) * 0.5f;
        }
    }

    static BuildingTile decode(byte[] data) throws IOException {
        if (data.length > MAX_BYTES) throw new IOException("Oversize MVT");
        Proto t = new Proto(data, 0, data.length);
        while (t.more()) {
            int tag = t.tag();
            if (tag != 26) { t.skip(tag); continue; }
            Proto layer = t.message();
            if (isBuilding(layer.copy())) return readLayer(layer);
        }
        return EMPTY;
    }

    private static boolean isBuilding(Proto layer) throws IOException {
        while (layer.more()) {
            int tag = layer.tag();
            if (tag == 10) return "building".equals(layer.message().string());
            layer.skip(tag);
        }
        return false;
    }

    private static BuildingTile readLayer(Proto p) throws IOException {
        ArrayList<Proto> features = new ArrayList<Proto>();
        ArrayList<String> keys = new ArrayList<String>();
        ArrayList<Double> values = new ArrayList<Double>();
        int extent = 4096;
        while (p.more()) {
            int tag = p.tag();
            if (tag == 18) { Proto f = p.message(); if (features.size() < MAX_BUILDINGS) features.add(f); }
            else if (tag == 26) keys.add(p.message().string());
            else if (tag == 34) values.add(readValue(p.message()));
            else if (tag == 40) extent = p.integer();
            else p.skip(tag);
            if (keys.size() > 256 || values.size() > 10000) throw new IOException("Oversize MVT dictionary");
        }
        if (extent < 64 || extent > 16384) throw new IOException("Invalid MVT extent");
        int ih = keys.indexOf("render_height"), ib = keys.indexOf("render_min_height"), ix = keys.indexOf("hide_3d");
        ArrayList<Footprint> out = new ArrayList<Footprint>();
        for (Proto f : features) {
            readFeature(f, extent, ih, ib, ix, values, out);
            if (out.size() >= MAX_BUILDINGS) break;
        }
        return new BuildingTile(out.toArray(new Footprint[out.size()]));
    }

    private static double readValue(Proto p) throws IOException {
        while (p.more()) {
            int tag = p.tag();
            if (tag == 21) return Float.intBitsToFloat((int) p.fixed(4));
            if (tag == 25) return Double.longBitsToDouble(p.fixed(8));
            if (tag == 32 || tag == 40 || tag == 56) return p.var();
            if (tag == 48) { long v = p.var(); return (v >>> 1) ^ -(v & 1); }
            p.skip(tag);
        }
        return Double.NaN;
    }

    private static void readFeature(Proto f, int extent, int ih, int ib, int ix, ArrayList<Double> values,
                                    ArrayList<Footprint> out) throws IOException {
        Proto tags = null, geom = null;
        int type = 0;
        while (f.more()) {
            int t = f.tag();
            if (t == 18) tags = f.message();
            else if (t == 24) type = f.integer();
            else if (t == 34) geom = f.message();
            else f.skip(t);
        }
        if (type != 3 || geom == null || tags == null) return;
        float h = 0, base = 0;
        while (tags.more()) {
            int k = tags.integer(), v = tags.integer();
            if (v >= values.size()) continue;
            double n = values.get(v);
            if (k == ix && n == 1) return;
            if (k == ih && n > 0 && n <= 1000) h = (float) n;
            if (k == ib && n > 0 && n < 1000) base = (float) n;
        }
        if (h <= base) return;
        ArrayList<float[]> rings = new ArrayList<float[]>();
        float[] tmp = new float[1024];
        int x = 0, y = 0, len = 0, total = 0;
        while (geom.more()) {
            int command = geom.integer(), code = command & 7, cnt = command >>> 3;
            if (cnt < 1 || cnt > 4096) return;
            if (code == 7 && cnt == 1) {
                if (len >= 6) rings.add(Arrays.copyOf(tmp, len));
                len = 0;
            } else if ((code == 1 && cnt == 1 && len == 0) || (code == 2 && len > 0)) {
                for (int i = 0; i < cnt; i++) {
                    if (len + 2 > tmp.length || ++total > 1200) return;
                    x += geom.delta(); y += geom.delta();
                    if (Math.abs((long) x) > extent * 4L || Math.abs((long) y) > extent * 4L) return;
                    tmp[len++] = x / (float) extent; tmp[len++] = y / (float) extent;
                }
            } else return;
        }
        // MultiPolygons can aggregate several independent buildings with identical properties. Cull/draw them
        // individually while keeping interior holes with their preceding clockwise outer ring.
        int from = 0;
        for (int end = 1; end <= rings.size(); end++) {
            if (end == rings.size() || clockwise(rings.get(end))) {
                if (out.size() >= MAX_BUILDINGS) break;
                float[][] polygon = new float[end - from][];
                for (int j = from; j < end; j++) polygon[j - from] = rings.get(j);
                if (clockwise(polygon[0])) out.add(new Footprint(polygon, h, base));
                from = end;
            }
        }
    }

    private static boolean clockwise(float[] ring) {
        double area = 0;
        for (int i = 0, j = ring.length - 2; i < ring.length; j = i, i += 2) {
            area += (double) ring[j] * ring[i + 1] - (double) ring[i] * ring[j + 1];
        }
        return area > 0;
    }

    private static final class Proto {
        final byte[] b;
        final int end;
        int pos;
        Proto(byte[] b, int pos, int end) { this.b = b; this.pos = pos; this.end = end; }
        boolean more() { return pos < end; }
        Proto copy() { return new Proto(b, pos, end); }
        long var() throws IOException {
            long result = 0;
            for (int i = 0; i < 10 && pos < end; i++) {
                int v = b[pos++] & 255;
                if (i == 9 && v > 1) break;
                result |= (long) (v & 127) << (i * 7);
                if ((v & 128) == 0) return result;
            }
            throw new IOException("Invalid MVT varint");
        }
        int integer() throws IOException { long v = var(); if (v < 0 || v > Integer.MAX_VALUE) throw new IOException("Invalid MVT int"); return (int) v; }
        int tag() throws IOException { int v = integer(); if ((v >>> 3) == 0) throw new IOException("Invalid MVT tag"); return v; }
        int delta() throws IOException { int v = integer(); return (v >>> 1) ^ -(v & 1); }
        long fixed(int n) throws IOException {
            if (n > end - pos) throw new IOException("Truncated MVT");
            long r = 0; for (int i = 0; i < n; i++) r |= (long) (b[pos++] & 255) << (i * 8); return r;
        }
        Proto message() throws IOException {
            int n = integer();
            if (n > end - pos) throw new IOException("Truncated MVT field");
            Proto r = new Proto(b, pos, pos + n); pos += n; return r;
        }
        String string() throws IOException { return end - pos > 512 ? "" : new String(b, pos, end - pos, "UTF-8"); }
        void skip(int t) throws IOException {
            switch (t & 7) {
                case 0: var(); break;
                case 1: fixed(8); break;
                case 2: message(); break;
                case 5: fixed(4); break;
                default: throw new IOException("Unsupported MVT wire type");
            }
        }
    }
}

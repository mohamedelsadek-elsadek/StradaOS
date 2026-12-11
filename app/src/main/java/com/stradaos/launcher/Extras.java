package com.stradaos.launcher;

import android.content.SharedPreferences;
import android.location.Location;

import java.util.Calendar;
import java.util.TimeZone;

/**
 * Funciones de la edición Elsadek Car (apagadas en StradaOS salvo que el usuario las active):
 * horario de oración calculado sin internet y resumen del viaje.
 */
final class Extras {
    private Extras() { }

    // ───────────────────────── horario de oración ─────────────────────────

    /** Nombres en español (se traducen con I18n): Fajr, Amanecer, Dhuhr, Asr, Maghrib, Isha. */
    static final String[] PRAYER = {"Fajr", "Amanecer", "Dhuhr", "Asr", "Maghrib", "Isha"};

    /**
     * Nombre de la oración para mostrar. El viernes la del mediodía es la del viernes: «الجمعة» en vez de «الظهر»
     * (Mohamed, 11 dic 2026). En los idiomas que no traducen «Yumua» se queda el nombre de siempre.
     */
    static String prayerName(int i, Calendar c) {
        if (i == 2 && c != null && c.get(Calendar.DAY_OF_WEEK) == Calendar.FRIDAY) {
            String j = I18n.t("Yumua");
            if (j != null && j.length() > 0 && !"Yumua".equals(j)) return j;
        }
        return I18n.t(PRAYER[i]);
    }

    /** El Cairo: se usa hasta que llegue la primera posición GPS. */
    static final double CAIRO_LAT = 30.0444, CAIRO_LON = 31.2357;

    /**
     * Minutos del día (hora local) de Fajr, amanecer, Dhuhr, Asr, Maghrib e Isha. Método de la Autoridad General
     * Egipcia de Topografía (Fajr 19,5°, Isha 17,5°), Asr shafi'i. Fórmulas de PrayTimes.org; error ~1–2 min.
     * Un valor es -1 si ese día no ocurre (latitudes extremas).
     */
    static int[] prayerTimes(double lat, double lon, Calendar day) {
        int y = day.get(Calendar.YEAR), m = day.get(Calendar.MONTH) + 1, d = day.get(Calendar.DAY_OF_MONTH);
        Calendar noon = (Calendar) day.clone();
        noon.set(Calendar.HOUR_OF_DAY, 12); noon.set(Calendar.MINUTE, 0); noon.set(Calendar.SECOND, 0);
        double tz = TimeZone.getDefault().getOffset(noon.getTimeInMillis()) / 3600000.0;
        if (m <= 2) { y -= 1; m += 12; }
        double a = Math.floor(y / 100.0), b = 2 - a + Math.floor(a / 4);
        double jd = Math.floor(365.25 * (y + 4716)) + Math.floor(30.6001 * (m + 1)) + d + b - 1524.5 - lon / 360.0;

        double[] sp = sun(jd + 0.5);
        double dec = sp[0], eqt = sp[1];
        double dhuhr = 12 - eqt;   // hora solar del mediodía (se ajusta a la hora local al final)
        double[] t = new double[6];
        t[0] = dhuhr - angleTime(19.5, lat, dec);
        t[1] = dhuhr - angleTime(0.833, lat, dec);
        t[2] = dhuhr;
        t[3] = dhuhr + asrTime(1, lat, dec);
        t[4] = dhuhr + angleTime(0.833, lat, dec);
        t[5] = dhuhr + angleTime(17.5, lat, dec);
        int[] out = new int[6];
        for (int i = 0; i < 6; i++) {
            if (Double.isNaN(t[i])) { out[i] = -1; continue; }
            double h = t[i] + tz - lon / 15.0;
            if (i == 2) h += 1 / 60.0;   // Dhuhr: un minuto después del mediodía, como los calendarios egipcios
            int min = (int) Math.round(h * 60);
            out[i] = ((min % 1440) + 1440) % 1440;
        }
        return out;
    }

    /** Declinación del sol (grados) y ecuación del tiempo (horas) para una fecha juliana. */
    private static double[] sun(double jd) {
        double D = jd - 2451545.0;
        double g = fixAngle(357.529 + 0.98560028 * D);
        double q = fixAngle(280.459 + 0.98564736 * D);
        double L = fixAngle(q + 1.915 * dsin(g) + 0.020 * dsin(2 * g));
        double e = 23.439 - 0.00000036 * D;
        double ra = Math.toDegrees(Math.atan2(dcos(e) * dsin(L), dcos(L))) / 15.0;
        double eqt = q / 15.0 - fixHour(ra);
        if (eqt > 12) eqt -= 24;
        if (eqt < -12) eqt += 24;
        double dec = Math.toDegrees(Math.asin(dsin(e) * dsin(L)));
        return new double[]{dec, eqt};
    }

    /** Horas entre el mediodía y el momento en que el sol está `angle` grados bajo el horizonte. */
    private static double angleTime(double angle, double lat, double dec) {
        double v = (-dsin(angle) - dsin(dec) * dsin(lat)) / (dcos(dec) * dcos(lat));
        if (v < -1 || v > 1) return Double.NaN;
        return Math.toDegrees(Math.acos(v)) / 15.0;
    }

    private static double asrTime(double factor, double lat, double dec) {
        double angle = -Math.toDegrees(Math.atan(1 / (factor + Math.tan(Math.toRadians(Math.abs(lat - dec))))));
        return angleTime(angle, lat, dec);
    }

    private static double dsin(double x) { return Math.sin(Math.toRadians(x)); }
    private static double dcos(double x) { return Math.cos(Math.toRadians(x)); }
    private static double fixAngle(double a) { a = a % 360; return a < 0 ? a + 360 : a; }
    private static double fixHour(double a) { a = a % 24; return a < 0 ? a + 24 : a; }

    /** Próxima oración (sin contar el amanecer): {índice en PRAYER, minutos que faltan, minuto del día}. */
    static int[] nextPrayer(double lat, double lon, Calendar now) {
        int cur = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);
        int[] t = prayerTimes(lat, lon, now);
        for (int i = 0; i < 6; i++) {
            if (i == 1 || t[i] < 0) continue;
            if (t[i] > cur) return new int[]{i, t[i] - cur, t[i]};
        }
        Calendar tomorrow = (Calendar) now.clone();
        tomorrow.add(Calendar.DAY_OF_MONTH, 1);
        int[] t2 = prayerTimes(lat, lon, tomorrow);
        return new int[]{0, t2[0] + 1440 - cur, t2[0]};
    }

    // ───────────────────────── resumen del viaje ─────────────────────────
    // Un viaje empieza al moverse y termina tras 20 min quieto (o con la pantalla apagada ese tiempo).
    // Se guarda en prefs: trip_m (metros), trip_s (segundos en movimiento), trip_t (última vez en movimiento)
    // y el anterior en last_trip_m / last_trip_s / last_trip_end.

    // ───────────────────────── مكان الركنة ─────────────────────────
    // قبل كده كان بيتسجل بس لما العربية تدوّر تاني ومن قراية قديمة، فكان بيبان مكان الركنة اللي قبلها (ممكن كيلومترات).
    // دلوقتي: آخر قراية GPS دقيقة بتتحفظ على طول، ولما العربية تقف دقيقة أو الشاشة تطفي، بتبقى هي مكان الركنة.
    private static Location posLast;

    static void posStep(SharedPreferences p, Location l) {
        if (l == null || (l.hasAccuracy() && l.getAccuracy() > 35)) return;
        if (l.getLatitude() == 0 && l.getLongitude() == 0) return;
        Location prev = posLast;
        // والعربية واقفة: القراية الأدق تكسب (الـ GPS بيتهز كام متر)
        boolean still = prev != null && prev.distanceTo(l) < 25 && !(l.hasSpeed() && l.getSpeed() > 1.5f);
        if (still && prev.hasAccuracy() && l.hasAccuracy() && l.getAccuracy() > prev.getAccuracy()
            && l.getTime() - prev.getTime() < 120000) return;
        posLast = l;
        if (prev == null || prev.distanceTo(l) > 10 || l.getTime() - p.getLong("pos_t", 0) > 30000)
            p.edit().putFloat("pos_lat", (float) l.getLatitude()).putFloat("pos_lon", (float) l.getLongitude())
                .putFloat("pos_acc", l.hasAccuracy() ? l.getAccuracy() : 0).putLong("pos_t", l.getTime()).apply();
    }

    /** العربية وقفت (دقيقة من غير حركة، أو الشاشة طفت): آخر مكان دقيق يبقى مكان الركنة. true لو اتغير. */
    static boolean parkNow(SharedPreferences p) {
        double lat, lon; float acc; long t;
        if (posLast != null) { lat = posLast.getLatitude(); lon = posLast.getLongitude(); acc = posLast.hasAccuracy() ? posLast.getAccuracy() : 0; t = posLast.getTime(); }
        else if (p.contains("pos_lat")) { lat = p.getFloat("pos_lat", 0); lon = p.getFloat("pos_lon", 0); acc = p.getFloat("pos_acc", 0); t = p.getLong("pos_t", 0); }
        else return false;
        if (p.contains("park_lat")) {
            float[] d = new float[1];
            Location.distanceBetween(p.getFloat("park_lat", 0), p.getFloat("park_lon", 0), lat, lon, d);
            if (d[0] < 15) return false;
        }
        p.edit().putFloat("park_lat", (float) lat).putFloat("park_lon", (float) lon).putFloat("park_acc", acc)
            .putLong("park_t", t > 0 ? t : System.currentTimeMillis()).putLong("sync_state_at", 0).apply();   // يتبعت على طول
        spotVisit(p, lat, lon, t > 0 ? t : System.currentTimeMillis());
        return true;
    }

    /**
     * الأماكن اللي بتركن فيها كتير: كل ركنة بتتعد على أقرب مكان (150 م)، مرة واحدة في اليوم.
     * لما مكان يوصل 3 أيام ومش متسجل، «حدد وجهتك» بيقترح تسجّله باسم.
     * park_spots = [{a: lat, o: lon, n: عدد الأيام, d: آخر يوم, x: true لو قال لأ}]
     */
    static void spotVisit(SharedPreferences p, double lat, double lon, long t) {
        try {
            org.json.JSONArray a = new org.json.JSONArray(p.getString("park_spots", "[]"));
            String today = day(t);
            float[] d = new float[1];
            org.json.JSONObject hit = null;
            for (int i = 0; i < a.length(); i++) {
                org.json.JSONObject o = a.getJSONObject(i);
                Location.distanceBetween(o.getDouble("a"), o.getDouble("o"), lat, lon, d);
                if (d[0] < 150) { hit = o; break; }
            }
            if (hit == null) {
                hit = new org.json.JSONObject().put("a", lat).put("o", lon).put("n", 1).put("d", today);
                a.put(hit);
            } else if (!today.equals(hit.optString("d"))) {
                int n = hit.optInt("n", 1);   // المكان يتظبط ناحية المتوسط
                hit.put("a", (hit.getDouble("a") * n + lat) / (n + 1)).put("o", (hit.getDouble("o") * n + lon) / (n + 1));
                hit.put("n", n + 1).put("d", today);
            }
            while (a.length() > 40) {   // يمسح الأقل والأقدم
                int worst = 0;
                for (int i = 1; i < a.length(); i++)
                    if (a.getJSONObject(i).optInt("n") < a.getJSONObject(worst).optInt("n")) worst = i;
                org.json.JSONArray b = new org.json.JSONArray();
                for (int i = 0; i < a.length(); i++) if (i != worst) b.put(a.get(i));
                a = b;
            }
            p.edit().putString("park_spots", a.toString()).apply();
        } catch (Throwable ignored) { }
    }

    static final long TRIP_GAP = 20 * 60 * 1000L;
    private static Location tripPrev;
    private static long tripSaved;
    private static float pendM;
    private static long pendS;

    static void tripStep(SharedPreferences p, Location l) {
        if (l == null || (l.hasAccuracy() && l.getAccuracy() > 40)) return;
        long now = System.currentTimeMillis();
        if (now < 1767225600000L) return;   // reloj sin poner al encender (salió 4 de julio): se espera la hora buena
        if (gapDrive(p, l, now)) return;
        tripRollover(p, now);
        if (tripPrev == null) { tripSeed(p, l, now); tripPrev = l; return; }
        float d = tripPrev.distanceTo(l);
        float dt = Math.max(1, (l.getTime() - tripPrev.getTime()) / 1000f);
        if (dt > 120 && d > 500) diag(p, "الـ GPS قطع " + Math.round(dt / 60) + " دقيقة في الرحلة (" + Math.round(d / 100) / 10.0 + " كم)");
        boolean moving = (l.hasSpeed() && l.getSpeed() > 1.5f) || d >= 20;
        if (d < 20 && !moving) return;                 // ruido del GPS con el carro quieto
        if (d / dt > 70) { tripPrev = l; return; }      // salto imposible (> 250 km/h)
        if (d >= 20) { pendM += d; tripPrev = l; }
        if (moving && liveStart == 0) liveStart = p.getLong("trip_start", 0) > 0 ? p.getLong("trip_start", 0) : now;
        if (moving) {
            pendS += (long) Math.min(dt, 10);
            if (d < 20) tripPrev = l;
        }
        if (now - tripSaved > 15000 || pendM > 300) tripFlush(p, now);
    }

    /**
     * البرنامج اتقفل (أندرويد قفله أو اتعمله إعادة تشغيل) والرحلة لسه شغالة: أول قراية بعد الرجوع بتتوصل بآخر نقطة
     * محفوظة، فالمسافة اللي اتمشت في الفترة دي ما تضيعش (بخط مستقيم، أقل من الحقيقية شوية).
     */
    private static void tripSeed(SharedPreferences p, Location l, long now) {
        long last = p.getLong("trip_t", 0);
        if (last == 0 || now - last >= TRIP_GAP || !p.contains("last_lat")) return;
        float[] d = new float[1];
        Location.distanceBetween(p.getFloat("last_lat", 0), p.getFloat("last_lon", 0), l.getLatitude(), l.getLongitude(), d);
        float dt = Math.max(1, (now - last) / 1000f);
        if (d[0] < 20 || d[0] / dt > 70) return;
        pendM += d[0];
        pendS += (long) Math.min(dt, d[0] / 11f);   // وقت السواقة: بمتوسط 40 كم/س على الأكتر
        diag(p, "البرنامج رجع والرحلة شغالة: اتضاف " + Math.round(d[0] / 100) / 10.0 + " كم");
        tripPrev = l;
        tripFlush(p, now);
    }

    /** يحفظ اللي لسه ما اتحفظش (لما البرنامج يروح ورا أو يتقفل). */
    static void tripSave(SharedPreferences p) {
        try { tripFlush(p, System.currentTimeMillis()); } catch (Throwable ignored) { }
    }

    /** للتجربة: زي ما البرنامج يتقفل ويرجع (اللي في الذاكرة يضيع). */
    static void tripForget() { tripPrev = null; pendM = 0; pendS = 0; }

    private static void tripFlush(SharedPreferences p, long now) {
        if (pendM == 0 && pendS == 0) return;
        SharedPreferences.Editor e0 = p.edit();
        if (tripPrev != null) e0.putFloat("last_lat", (float) tripPrev.getLatitude()).putFloat("last_lon", (float) tripPrev.getLongitude());
        if (p.getLong("trip_start", 0) == 0) e0.putLong("trip_start", now - pendS * 1000);
        e0.apply();
        p.edit().putFloat("trip_m", p.getFloat("trip_m", 0) + pendM)
            .putLong("trip_s", p.getLong("trip_s", 0) + pendS)
            .putLong("trip_t", now).apply();
        pendM = 0; pendS = 0; tripSaved = now;
    }

    /**
     * الـ GPS قطع والعربية ماشية (أكتر من 20 دقيقة من غير قرايات): من غير ده الرحلة كانت بتتقفل وتضيع المسافة دي.
     * لو أول قراية بعد القطع بعيدة أكتر من 1 كم وبسرعة معقولة، يبقى العربية كانت ماشية: الرحلة تكمل (أو ترجع تتفتح
     * لو كانت اتقفلت) وتتحسب المسافة بخط مستقيم (أقل من الحقيقية شوية).
     */
    private static boolean gapDrive(SharedPreferences p, Location l, long now) {
        long last = p.getLong("trip_t", 0), ref = last > 0 ? last : p.getLong("ended_at", 0);
        if (ref == 0 || now - ref < TRIP_GAP || now - ref > 3 * 3600000L || !p.contains("pos_lat")) return false;
        float[] d = new float[1];
        Location.distanceBetween(p.getFloat("pos_lat", 0), p.getFloat("pos_lon", 0), l.getLatitude(), l.getLongitude(), d);
        double kmh = d[0] / 1000.0 / ((now - ref) / 3600000.0);
        if (d[0] < 1000 || kmh < 8 || kmh > 200) return false;
        SharedPreferences.Editor e = p.edit();
        if (last == 0) {   // الرحلة كانت اتقفلت: ترجع تتفتح بنفس رقمها (المزامنة بتكتب فوقها)
            String id = p.getString("ended_id", "");
            e.putFloat("trip_m", p.getFloat("ended_m", 0)).putLong("trip_s", p.getLong("ended_s", 0))
                .putLong("trip_start", p.getLong("ended_start", 0)).putString("trip_id", id);
            if (id.length() > 0) try {
                org.json.JSONArray a = new org.json.JSONArray(p.getString("trip_log", "[]")), out = new org.json.JSONArray();
                for (int i = 0; i < a.length(); i++) if (!id.equals(a.getJSONObject(i).optString("id"))) out.put(a.get(i));
                e.putString("trip_log", out.toString());
            } catch (Throwable ignored) { }
            liveStart = p.getLong("ended_start", 0);
        }
        e.putLong("trip_t", now).putLong("ended_at", 0).apply();
        pendM += d[0];
        pendS += (now - ref) / 1000;
        tripPrev = l;
        diag(p, "الـ GPS قطع " + Math.round((now - ref) / 60000.0) + " دقيقة والعربية ماشية: اتحسب " + Math.round(d[0] / 100) / 10.0 + " كم");
        tripFlush(p, now);
        return true;
    }

    /** Si pasaron 20 min sin moverse, el viaje actual pasa a ser el último. */
    static void tripRollover(SharedPreferences p, long now) {
        long last = p.getLong("trip_t", 0);
        if (last == 0 || now - last < TRIP_GAP || pendM > 0) return;
        float m = p.getFloat("trip_m", 0);
        long secs = p.getLong("trip_s", 0), start = p.getLong("trip_start", 0);
        String tid = p.getString("trip_id", "");
        SharedPreferences.Editor e = p.edit().putFloat("trip_m", 0).putLong("trip_s", 0).putLong("trip_t", 0).putLong("trip_start", 0).remove("trip_id");
        liveStart = 0;
        if (m >= 300) {
            e.putFloat("last_trip_m", m).putLong("last_trip_s", secs).putLong("last_trip_end", last);
            if (tid.length() == 0) tid = newId();
            try {
                org.json.JSONObject d = new org.json.JSONObject();
                d.put("id", tid).put("t", "trip").put("date", day(start > 0 ? start : last))
                    .put("start", start > 0 ? start : last - secs * 1000).put("end", last)
                    .put("km", Math.round(m / 10f) / 100.0).put("min", Math.round(secs / 60f))
                    .put("odo", Math.round(p.getFloat("odo_base_km", 0) + p.getFloat("odo_gps_m", 0) / 1000f))
                    .put("by", "car").put("u", now);
                e.putString("trip_log", append(p.getString("trip_log", "[]"), d, 1000));
                e.putString("sync_q", append(p.getString("sync_q", "[]"), d, 2000));
            } catch (Throwable ignored) { }
        }
        e.putLong("ended_at", last).putFloat("ended_m", m).putLong("ended_s", secs).putLong("ended_start", start > 0 ? start : last - secs * 1000)
            .putString("ended_id", m >= 300 ? tid : "");
        e.apply();
        tripPrev = null;
    }

    static String newId() {
        return "x" + Long.toString(System.currentTimeMillis(), 36) + Long.toString((long) (Math.random() * 2176782336L), 36);
    }

    static String day(long ms) {
        return new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(new java.util.Date(ms));
    }

    private static String append(String json, org.json.JSONObject d, int max) throws org.json.JSONException {
        org.json.JSONArray a = new org.json.JSONArray(json), out = new org.json.JSONArray();
        int from = Math.max(0, a.length() + 1 - max);
        for (int i = from; i < a.length(); i++) out.put(a.get(i));
        out.put(d);
        return out.toString();
    }

    // ───────────────────────── sincronización (Firebase de los programas de Mohamed) ─────────────────────────
    // Cada viaje terminado va a <db>/car_log/docs/<id> (como los demás programas: {id,t,u,...}) y el estado del carro
    // (kilometraje, viaje en curso) a <db>/car_log/state. Sin ubicación: la base no tiene contraseña.

    private static volatile boolean syncing;

    static void sync(final android.content.Context c, final SharedPreferences p, final String db) {
        if (db == null || db.length() == 0 || syncing) return;
        long now = System.currentTimeMillis();
        boolean queued = !"[]".equals(p.getString("sync_q", "[]"));
        if (!queued && now - p.getLong("sync_state_at", 0) < 10 * 60 * 1000L) return;
        syncing = true;
        // la versión de prueba escribe aparte, para no mezclar viajes de prueba con los del carro
        final String root = db + (c.getPackageName().endsWith(".debug") ? "/car_log_test" : "/car_log");
        new Thread(new Runnable() { public void run() {
            try {
                org.json.JSONArray q = new org.json.JSONArray(p.getString("sync_q", "[]"));
                int sent = 0;
                for (int i = 0; i < q.length(); i++) {
                    org.json.JSONObject d = q.getJSONObject(i);
                    put(root + "/docs/" + d.getString("id") + ".json" + authQ(p), d.toString());
                    sent++;
                }
                if (sent > 0) {   // se quitan solo los enviados (pudo llegar otro viaje mientras tanto)
                    org.json.JSONArray cur = new org.json.JSONArray(p.getString("sync_q", "[]")), rest = new org.json.JSONArray();
                    for (int i = sent; i < cur.length(); i++) rest.put(cur.get(i));
                    p.edit().putString("sync_q", rest.toString()).apply();
                }
                org.json.JSONObject st = new org.json.JSONObject();
                long t = System.currentTimeMillis();
                st.put("odo", Math.round(p.getFloat("odo_base_km", 0) + p.getFloat("odo_gps_m", 0) / 1000f))
                    .put("trip_km", Math.round(tripKm(p) * 100) / 100.0).put("trip_min", tripMin(p))
                    .put("car", p.getString("car_name", "")).put("ver", Updates.currentVersion(c)).put("u", t);
                for (String k : new String[]{"doc_car", "doc_driver", "doc_ins"}) if (p.contains(k)) st.put(k, p.getString(k, ""));
                if (p.contains("docs_extra")) st.put("docs_extra", new org.json.JSONArray(p.getString("docs_extra", "[]")));
                st.put("diag", new org.json.JSONArray(p.getString("diag", "[]"))).put("greet_last", p.getLong("greet_last", 0));
                if (p.contains("obd_t")) st.put("obd", new org.json.JSONObject().put("v", Math.round(p.getFloat("obd_v", 0) * 10) / 10.0)
                    .put("c", p.getInt("obd_c", -100)).put("rpm", p.getInt("obd_rpm", -1)).put("t", p.getLong("obd_t", 0)));
                String aq = authQ(p);
                // مكان الركنة: بيتبعت بس والعربية داخلة بحسابها (القاعدة محمية)
                if (aq.length() > 0 && p.contains("park_lat"))
                    st.put("parked", new org.json.JSONObject().put("lat", Math.round(p.getFloat("park_lat", 0) * 1e5) / 1e5)
                        .put("lon", Math.round(p.getFloat("park_lon", 0) * 1e5) / 1e5).put("t", p.getLong("park_t", 0))
                        .put("acc", Math.round(p.getFloat("park_acc", 0))));
                put(root + "/state.json" + aq, st.toString());
                p.edit().putLong("sync_state_at", t).putLong("sync_ok_at", t).apply();
                // ajustes que manda Mohamed (o Claude) desde sus programas: car_log/config, se aplica una vez por versión «u»
                if (aq.length() > 0) try {
                    String cj = new String(Net.get(root + "/config.json" + aq, 15000), "UTF-8").trim();
                    if (cj.startsWith("{")) applyConfig(p, new org.json.JSONObject(cj));
                } catch (Throwable e) { Guard.log("config: " + e); }
                // una vez al día: la libreta (bencina/mantenimiento) para los avisos de mantenimiento atrasado
                if (t - p.getLong("maint_read_at", 0) > 20 * 3600000L) {
                    byte[] b = Net.get(root + "/docs.json" + authQ(p), 20000);
                    String due = maintDue(p, new String(b, "UTF-8"), t);
                    p.edit().putString("maint_due", due).putLong("maint_read_at", t).apply();
                }
            } catch (Throwable e) {
                Guard.log("sync: " + e);
            } finally {
                syncing = false;
            }
        }}).start();
    }

    /**
     * Mantenimiento atrasado o cerca, según lo que Mohamed anota en «سجل العربية» (car.html). El kilometraje de hoy se
     * estima con la última lectura anotada (bencina o mantenimiento con «km») + los viajes medidos después de esa anotación.
     * Devuelve un JSONArray de frases en árabe para el saludo.
     */
    static final Object[][] RULES = {
        // palabras (cualquiera), nombre hablado, cada km, cada meses
        {new String[]{"زيت"}, "تغيير الزيت", 5000, 6},
        {new String[]{"فلتر هوا"}, "فلتر الهوا", 15000, 12},
        {new String[]{"تكييف"}, "فلتر التكييف", 15000, 12},
        {new String[]{"فلتر بنزين"}, "فلتر البنزين", 30000, 24},
        {new String[]{"تيل", "فرامل"}, "تيل الفرامل", 30000, 24},
        {new String[]{"كاوتش", "اطار", "إطار"}, "الكاوتش", 50000, 48},
        {new String[]{"ترصيص", "زوايا"}, "الترصيص والزوايا", 10000, 12},
        {new String[]{"بوجيه"}, "البوجيهات", 40000, 36},
        {new String[]{"رديتر"}, "مية الرديتر", 40000, 24},
        {new String[]{"بطارية"}, "البطارية", 0, 30},
    };

    /**
     * {u, odo_km, oil:{last_km, every_km, warn_km}, docs:{doc_car, doc_driver, doc_ins}, docs_extra:[{n, d}]}
     * Solo se aplica si «u» es más nuevo que lo último aplicado (así no pisa lo que se cambie después en la pantalla).
     */
    static void applyConfig(SharedPreferences p, org.json.JSONObject c) throws org.json.JSONException {
        long u = c.optLong("u", 0);
        if (u <= p.getLong("config_u", 0)) return;
        SharedPreferences.Editor e = p.edit().putLong("config_u", u);
        if (c.has("odo_km")) e.putFloat("odo_base_km", (float) c.getDouble("odo_km")).putFloat("odo_gps_m", 0).putFloat("oil_snooze_km", 0);
        org.json.JSONObject oil = c.optJSONObject("oil");
        if (oil != null) {
            e.putBoolean("oil_on", true).putFloat("oil_snooze_km", 0);
            if (oil.has("last_km")) e.putFloat("oil_last_km", (float) oil.getDouble("last_km"));
            if (oil.has("every_km")) e.putFloat("oil_interval_km", (float) oil.getDouble("every_km"));
            if (oil.has("warn_km")) e.putFloat("oil_warn_km", (float) oil.getDouble("warn_km"));
        }
        org.json.JSONObject d = c.optJSONObject("docs");
        if (d != null) for (java.util.Iterator<String> it = d.keys(); it.hasNext(); ) { String k = it.next(); e.putString(k, d.getString(k)); }
        org.json.JSONArray x = c.optJSONArray("docs_extra");
        if (x != null) e.putString("docs_extra", x.toString());
        e.apply();
        Guard.log("config aplicada u=" + u);
    }

    static String maintDue(SharedPreferences p, String docsJson, long now) {
        org.json.JSONArray out = new org.json.JSONArray();
        try {
            org.json.JSONObject docs = "null".equals(docsJson.trim()) ? new org.json.JSONObject() : new org.json.JSONObject(docsJson);
            long refT = 0; double refKm = 0;
            java.util.HashMap<Integer, double[]> last = new java.util.HashMap<Integer, double[]>();   // regla → {km, fecha ms}
            java.text.SimpleDateFormat df = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US);
            for (java.util.Iterator<String> it = docs.keys(); it.hasNext(); ) {
                org.json.JSONObject d = docs.optJSONObject(it.next());
                if (d == null || d.optInt("del", 0) == 1) continue;
                String t = d.optString("t");
                if (!"fuel".equals(t) && !"maint".equals(t)) continue;
                long when;
                try { when = df.parse(d.optString("date")).getTime() + 18 * 3600000L; } catch (Throwable e) { when = d.optLong("u", 0); }
                double km = d.optDouble("km", 0);
                if (km > 0 && when > refT) { refT = when; refKm = km; }
                if (!"maint".equals(t)) continue;
                String title = d.optString("title", "");
                for (int r = 0; r < RULES.length; r++) {
                    boolean hit = false;
                    for (String w : (String[]) RULES[r][0]) if (title.contains(w)) hit = true;
                    if (!hit) continue;
                    double[] prev = last.get(r);
                    if (prev == null || when > prev[1]) last.put(r, new double[]{km, when});
                }
            }
            double odo = 0;
            if (refT > 0) {
                odo = refKm;
                org.json.JSONArray trips = new org.json.JSONArray(p.getString("trip_log", "[]"));
                for (int i = 0; i < trips.length(); i++) { org.json.JSONObject o = trips.getJSONObject(i); if (o.optLong("start") > refT) odo += o.optDouble("km", 0); }
            }
            boolean oilApp = p.getBoolean("oil_on", false);   // si el recordatorio de aceite de la app está activo, no se repite
            for (int r = 0; r < RULES.length; r++) {
                double[] l = last.get(r);
                if (l == null || (r == 0 && oilApp)) continue;
                String name = (String) RULES[r][1];
                int everyKm = (Integer) RULES[r][2], everyMo = (Integer) RULES[r][3];
                double kmSince = l[0] > 0 && odo > 0 ? odo - l[0] : -1;
                double moSince = (now - l[1]) / (30.44 * 86400000.0);
                boolean overKm = everyKm > 0 && kmSince >= everyKm, overMo = moSince >= everyMo;
                boolean nearKm = everyKm > 0 && kmSince >= everyKm - 500;
                if (overKm) out.put(name + " عدّى معاده، بقالك " + Math.round(kmSince) + " كيلو من آخر مرة.");
                else if (overMo) out.put(name + " عدّى معاده، بقالك " + Math.round(moSince) + " شهور من آخر مرة.");
                else if (nearKm) out.put(name + " قرب معاده، فاضل " + Math.max(0, Math.round(everyKm - kmSince)) + " كيلو.");
            }
        } catch (Throwable e) { Guard.log("mantenimiento: " + e); }
        return out.toString();
    }

    // ───────────────────────── حساب العربية في برامج محمد (Firebase Auth بـ REST) ─────────────────────────
    // بيتحفظ refresh token بس (مش الباسورد). كل ساعة بيتجدد الـ id token.

    static String apiKey = "";

    /** «?auth=…» لو العربية داخلة بحسابها، أو "" (بتشتغل زي الأول). في خيط جانبي بس. */
    static synchronized String authQ(SharedPreferences p) {
        String rt = p.getString("fb_refresh", "");
        if (rt.length() == 0 || apiKey.length() == 0) return "";
        try {
            if (System.currentTimeMillis() > p.getLong("fb_exp", 0) - 120000) {
                org.json.JSONObject j = post("https://securetoken.googleapis.com/v1/token?key=" + apiKey,
                    "grant_type=refresh_token&refresh_token=" + java.net.URLEncoder.encode(rt, "UTF-8"), true);
                p.edit().putString("fb_id", j.getString("id_token")).putString("fb_refresh", j.getString("refresh_token"))
                    .putLong("fb_exp", System.currentTimeMillis() + Long.parseLong(j.optString("expires_in", "3600")) * 1000).apply();
            }
            return "?auth=" + java.net.URLEncoder.encode(p.getString("fb_id", ""), "UTF-8");
        } catch (Throwable e) {
            Guard.log("auth: " + e);
            return "";
        }
    }

    /** دخول بالإيميل والباسورد. null = تمام، غير كده رسالة الخطأ. في خيط جانبي بس. */
    static String signIn(SharedPreferences p, String email, String pass) {
        try {
            org.json.JSONObject b = new org.json.JSONObject().put("email", email).put("password", pass).put("returnSecureToken", true);
            org.json.JSONObject j = post("https://identitytoolkit.googleapis.com/v1/accounts:signInWithPassword?key=" + apiKey, b.toString(), false);
            p.edit().putString("fb_email", j.optString("email", email)).putString("fb_id", j.getString("idToken"))
                .putString("fb_refresh", j.getString("refreshToken"))
                .putLong("fb_exp", System.currentTimeMillis() + Long.parseLong(j.optString("expiresIn", "3600")) * 1000)
                .putLong("sync_state_at", 0).apply();
            return null;
        } catch (Throwable e) {
            String m = String.valueOf(e);
            return m.contains("INVALID") || m.contains("EMAIL_NOT_FOUND") || m.contains("400") ? "الإيميل أو الباسورد غلط" : "مفيش إنترنت، جرّب تاني";
        }
    }

    static void signOut(SharedPreferences p) {
        p.edit().remove("fb_email").remove("fb_id").remove("fb_refresh").remove("fb_exp").apply();
    }

    private static org.json.JSONObject post(String url, String body, boolean form) throws Exception {
        java.net.HttpURLConnection h = Net.open(url, 15000);
        try {
            h.setRequestMethod("POST");
            h.setDoOutput(true);
            h.setRequestProperty("Content-Type", form ? "application/x-www-form-urlencoded" : "application/json; charset=utf-8");
            java.io.OutputStream o = h.getOutputStream();
            o.write(body.getBytes("UTF-8"));
            o.close();
            int code = h.getResponseCode();
            java.io.InputStream in = code < 400 ? h.getInputStream() : h.getErrorStream();
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while (in != null && (n = in.read(buf)) > 0) bo.write(buf, 0, n);
            String txt = bo.toString("UTF-8");
            if (code >= 400) throw new Exception("HTTP " + code + " " + txt);
            return new org.json.JSONObject(txt);
        } finally {
            h.disconnect();
        }
    }

    private static void put(String url, String body) throws Exception {
        java.net.HttpURLConnection h = Net.open(url, 15000);
        try {
            h.setRequestMethod("PUT");
            h.setDoOutput(true);
            h.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            java.io.OutputStream o = h.getOutputStream();
            o.write(body.getBytes("UTF-8"));
            o.close();
            int code = h.getResponseCode();
            if (code < 200 || code >= 300) throw new Exception("HTTP " + code);
        } finally {
            h.disconnect();
        }
    }

    /** بداية الرحلة الحالية (ms) أو 0: للعداد اللحظي. */
    static volatile long liveStart;
    static long tripStartMs(SharedPreferences p) {
        if (p.getLong("trip_t", 0) == 0 && pendM == 0 && pendS == 0) return 0;
        long t = p.getLong("trip_start", 0);
        return t > 0 ? t : liveStart;
    }

    // ── سجل صغير للتشخيص (آخر 12 حدث)، بيتبعت مع الحالة لـ «سجل العربية»
    static void diag(SharedPreferences p, String msg) {
        try {
            org.json.JSONArray a = new org.json.JSONArray(p.getString("diag", "[]")), out = new org.json.JSONArray();
            for (int i = Math.max(0, a.length() - 11); i < a.length(); i++) out.put(a.get(i));
            out.put(new java.text.SimpleDateFormat("dd/MM HH:mm:ss", java.util.Locale.US).format(new java.util.Date()) + " " + msg);
            p.edit().putString("diag", out.toString()).apply();
        } catch (Throwable ignored) { }
    }

    static float tripKm(SharedPreferences p) { return (p.getFloat("trip_m", 0) + pendM) / 1000f; }
    static long tripMin(SharedPreferences p) { return (p.getLong("trip_s", 0) + pendS) / 60; }
}

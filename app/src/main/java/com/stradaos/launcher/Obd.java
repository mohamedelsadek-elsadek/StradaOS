package com.stradaos.launcher;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothSocket;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Elsadek Car: قطعة الكشف (OBD2 ELM327 بلوتوث العادي). بتتوصل بالقطعة اللي اتعملها «إقران» في بلوتوث أندرويد،
 * وكل ثانيتين بتقرا فولت البطارية (ATRV) وحرارة الموتور (0105) ولفّات الموتور (010C).
 * كل اللي بيتبعت ويتستقبل بيتحفظ في «log» عشان شاشة الاختبار تبيّن القطعة شغالة ولا مضروبة.
 */
final class Obd {
    static final UUID SPP = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");

    static volatile boolean running, connected;
    static volatile String status = "مش متوصلة", device = "", version = "";
    static volatile float volt = Float.NaN;
    static volatile int coolant = Integer.MIN_VALUE, rpm = -1, speed = -1, fuel = -1;
    static volatile long lastOk;
    static final List<String> log = new ArrayList<String>();
    /** بيتنادى على الـ main thread بعد كل قراية. */
    static Runnable onUpdate;

    private static Thread th;
    private static BluetoothSocket sock;
    private static InputStream in;
    private static OutputStream out;
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static volatile String pending;   // أمر من الشاشة (أعطال / مسح)
    static volatile String pendingResult;
    static Runnable onPending;

    static void addLog(String s) {
        synchronized (log) {
            log.add(s);
            while (log.size() > 60) log.remove(0);
        }
    }

    static String logText() {
        StringBuilder b = new StringBuilder();
        synchronized (log) { for (String s : log) b.append(s).append('\n'); }
        return b.toString();
    }

    static void start(final SharedPreferences p) {
        final String mac = p.getString("obd_mac", "");
        if (mac.length() == 0 || running) return;
        running = true;
        th = new Thread(new Runnable() { public void run() { loop(p, mac); } }, "obd");
        th.start();
    }

    static void stop() {
        running = false;
        close();
        Thread t = th;
        if (t != null) t.interrupt();
    }

    /** أمر واحد من الشاشة (03 = الأعطال، 04 = مسحها). النتيجة في pendingResult و onPending. */
    static void request(String cmd) { pendingResult = null; pending = cmd; }

    private static void close() {
        connected = false;
        try { if (sock != null) sock.close(); } catch (Throwable ignored) { }
        sock = null; in = null; out = null;
    }

    private static void loop(SharedPreferences p, String mac) {
        int fails = 0;
        while (running) {
            try {
                connect(mac);
                init();
                fails = 0;
                Extras.diag(p, "قطعة الكشف اتوصلت: " + device + (version.length() > 0 ? " (" + version + ")" : ""));
                while (running && connected) {
                    String pc = pending;
                    if (pc != null) {
                        pending = null;
                        String r = cmd(pc, 8000);
                        pendingResult = r;
                        final Runnable cb = onPending;
                        if (cb != null) main.post(cb);
                    }
                    poll(p);
                    fire();
                    Thread.sleep(2000);
                }
            } catch (InterruptedException e) {
                break;
            } catch (Throwable e) {
                close();
                status = "مش عارف يتوصل: " + e.getMessage();
                addLog("✗ " + e);
                fire();
                if (++fails == 3) Extras.diag(p, "قطعة الكشف مش بتتوصل: " + e.getMessage());
                try { Thread.sleep(fails < 3 ? 5000 : 20000); } catch (InterruptedException ie) { break; }
            }
        }
        close();
        status = "مش متوصلة";
        fire();
    }

    private static void fire() {
        final Runnable r = onUpdate;
        if (r != null) main.post(r);
    }

    @SuppressWarnings("MissingPermission")
    private static void connect(String mac) throws Exception {
        BluetoothAdapter ba = BluetoothAdapter.getDefaultAdapter();
        if (ba == null) throw new Exception("مفيش بلوتوث");
        if (!ba.isEnabled()) throw new Exception("البلوتوث مقفول");
        BluetoothDevice d = ba.getRemoteDevice(mac);
        device = String.valueOf(d.getName());
        status = "بيتوصل بـ " + device + "…";
        fire();
        try { ba.cancelDiscovery(); } catch (Throwable ignored) { }
        Exception last = null;
        for (int k = 0; k < 3 && sock == null; k++) {
            BluetoothSocket s = null;
            try {
                if (k == 0) s = d.createRfcommSocketToServiceRecord(SPP);
                else if (k == 1) s = d.createInsecureRfcommSocketToServiceRecord(SPP);
                else s = (BluetoothSocket) d.getClass().getMethod("createRfcommSocket", int.class).invoke(d, 1);
                s.connect();
                sock = s;
            } catch (Exception e) {
                last = e;
                try { if (s != null) s.close(); } catch (Throwable ignored) { }
            }
        }
        if (sock == null) throw last != null ? last : new Exception("مش عارف يتوصل");
        in = sock.getInputStream();
        out = sock.getOutputStream();
        connected = true;
        addLog("✓ اتوصل بـ " + device);
    }

    private static boolean fuelOk = true;
    private static int fuelMiss;

    private static void init() throws Exception {
        fuelOk = true; fuelMiss = 0;
        status = "بيجهز القطعة…";
        fire();
        String z = cmd("ATZ", 4000);
        version = z.replaceAll("[^A-Za-z0-9 .v]", " ").trim();
        cmd("ATE0", 2000);
        cmd("ATL0", 2000);
        cmd("ATS0", 2000);
        cmd("ATH0", 2000);
        cmd("ATSP0", 2000);
        String r = cmd("0100", 12000);   // أول مرة بتدوّر على بروتوكول العربية (SEARCHING…)
        if (r.contains("UNABLE") || r.contains("ERROR")) status = "القطعة شغالة، بس الموتور مطفي أو مش لاقية العربية";
        else status = "متوصلة ✓";
    }

    private static void poll(SharedPreferences p) throws Exception {
        String v = cmd("ATRV", 3000);
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d{1,2}\\.\\d)").matcher(v);
        if (m.find()) { volt = Float.parseFloat(m.group(1)); lastOk = System.currentTimeMillis(); }
        int[] c = pid(cmd("0105", 3000), "4105", 1);
        coolant = c != null ? c[0] - 40 : Integer.MIN_VALUE;
        String rr = cmd("010C", 3000);
        int[] r = pid(rr, "410C", 2);
        rpm = r != null ? (r[0] * 256 + r[1]) / 4 : rr.contains("NO DATA") ? 0 : -1;   // NO DATA = الموتور مطفي
        int[] sp = pid(cmd("010D", 3000), "410D", 1);
        speed = sp != null ? sp[0] : -1;
        // البنزين في التانك (%): مش كل العربيات بتديه؛ لو مارجعش رد نبطّل نسأل عشان القراية تفضل سريعة
        if (fuelOk) {
            int[] fl = pid(cmd("012F", 3000), "412F", 1);
            fuel = fl != null ? Math.round(fl[0] * 100f / 255f) : -1;
            if (fl == null && ++fuelMiss >= 3) fuelOk = false;
            if (fl != null) fuelMiss = 0;
        }
        if (coolant != Integer.MIN_VALUE || rpm >= 0) status = "متوصلة ✓";
        p.edit().putFloat("obd_v", Float.isNaN(volt) ? 0 : volt).putInt("obd_c", coolant == Integer.MIN_VALUE ? -100 : coolant)
            .putInt("obd_rpm", rpm).putInt("obd_fuel", fuel).putLong("obd_t", System.currentTimeMillis()).apply();
    }

    /** "41 05 5A" أو "41055A" → البايتات بعد الرأس. */
    static int[] pid(String resp, String head, int n) {
        String h = resp.replaceAll("[^0-9A-Fa-f]", "").toUpperCase();
        int i = h.indexOf(head);
        if (i < 0 || h.length() < i + head.length() + n * 2) return null;
        int[] o = new int[n];
        for (int k = 0; k < n; k++) o[k] = Integer.parseInt(h.substring(i + head.length() + k * 2, i + head.length() + k * 2 + 2), 16);
        return o;
    }

    /** الأعطال من رد «03»: P0300، P0171… */
    static List<String> dtcs(String resp) {
        List<String> o = new ArrayList<String>();
        if (resp == null) return o;
        for (String line : resp.split("[\\r\\n]+")) {
            String h = line.replaceAll("[^0-9A-Fa-f]", "").toUpperCase();
            int i = h.indexOf("43");
            if (i < 0) continue;
            h = h.substring(i + 2);
            if (h.length() % 4 == 2) h = h.substring(2);   // بعض القطع بتبعت عدد الأعطال الأول
            for (int k = 0; k + 4 <= h.length(); k += 4) {
                String c = h.substring(k, k + 4);
                if (c.equals("0000")) continue;
                int a = Integer.parseInt(c.substring(0, 1), 16);
                String code = "PCBU".charAt(a >> 2) + Integer.toString(a & 3) + c.substring(1);
                if (!o.contains(code)) o.add(code);
            }
        }
        return o;
    }

    private static String cmd(String c, int timeoutMs) throws Exception {
        if (out == null) throw new Exception("مش متوصلة");
        while (in.available() > 0) in.read();
        out.write((c + "\r").getBytes("US-ASCII"));
        out.flush();
        StringBuilder b = new StringBuilder();
        long end = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < end) {
            if (in.available() > 0) {
                int ch = in.read();
                if (ch < 0) throw new Exception("القطعة فصلت");
                if (ch == '>') break;
                b.append((char) ch);
            } else Thread.sleep(20);
        }
        String r = b.toString().replace("\r", "\n").replaceAll("\n+", " ").trim();
        addLog("→ " + c + "   ← " + (r.length() == 0 ? "(مفيش رد)" : r));
        return r;
    }
}

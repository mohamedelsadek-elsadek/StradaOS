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
 * وبتقرا فولت البطارية (ATRV) والقراءات اللي القطعة نفسها بتقول إنها بتديها: حرارة الموتور (0105)،
 * لفّات الموتور (010C)، السرعة (010D) ومستوى الوقود (012F) — كلهم على نفس الاتصال ونفس الطابور.
 *
 * مفيش قراية بنفترض إن العربية بتديها: بنسأل القطعة عن المدعوم (0100/0120/0140) الأول.
 * البروتوكول نفسه في ObdProto (من غير أندرويد) عشان يتّختبر بمحاكي، والملف ده بس هو اللي بيعرف البلوتوث.
 * كل اللي بيتبعت ويتستقبل بيتحفظ في «log» عشان شاشة الاختبار تبيّن القطعة شغالة ولا مضروبة.
 */
final class Obd {
    static final UUID SPP = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");

    static volatile boolean running, connected;
    static volatile String status = "مش متوصلة", device = "", version = "", protocol = "";
    static volatile float volt = Float.NaN;       // اللي بيتعرض: بعد التصحيح
    static volatile float voltRaw = Float.NaN;    // زي ما القطعة قالته بالحرف
    static volatile boolean voltCal;              // المستخدم عاير الفولت بفولتميتر
    static volatile boolean voltFromCar;          // الفولت جاي من 0142 (كمبيوتر العربية) مش من ATRV
    static volatile int coolant = Integer.MIN_VALUE, rpm = -1, speed = -1, fuel = -1, load = -1;
    /** حالة كل قراية زي ما رجعت من القطعة (ObdProto.OK / NO_DATA / UNSUPPORTED / ERROR)؛ -1 = مش متوصلة. */
    static volatile int stRpm = -1, stCoolant = -1, stSpeed = -1, stFuel = -1, stLoad = -1, stVolt = -1;
    /** القراءات المدعومة زي ما القطعة قالتها («0105 010C 010D»). */
    static volatile String pidsText = "";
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
    /** الجلسة الحالية (تجهيز + قراية + القراءات المدعومة). */
    private static volatile ObdProto.Session sess;
    /** تجربة كل البروتوكولات: بتتنفذ في نفس طابور القراية (سوكت واحد مايتكتبش من اتنين). */
    static volatile boolean sweepRequested;
    static volatile String sweepText = "";
    /** مسح كل القرايات القياسية: المتاح والمش مدعوم — برضه في نفس طابور القراية. */
    static volatile boolean scanRequested;
    static volatile String scanText = "";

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

    /** حالة قراية معيّنة: ObdProto.OK / NO_DATA / UNSUPPORTED / ERROR، أو -1 لو القطعة مش متوصلة. */
    static int state(int pid) {
        if (!connected) return -1;
        return pid == ObdProto.P_RPM ? stRpm : pid == ObdProto.P_COOLANT ? stCoolant
            : pid == ObdProto.P_FUEL ? stFuel : pid == ObdProto.P_SPEED ? stSpeed
            : pid == ObdProto.P_LOAD ? stLoad : pid == ObdProto.P_VOLT ? stVolt : -1;
    }

    /**
     * سطور شاشة الاختبار: البروتوكول، القراءات اللي القطعة بتديها، وآخر رد على كل قراية.
     * ده اللي بيورّي من غير تخمين العربية بتدعم إيه.
     */
    static String diagText() {
        ObdProto.Session s = sess;
        if (s == null) return "";
        StringBuilder b = new StringBuilder();
        b.append("البروتوكول: ").append(s.protocol.length() == 0 ? "—" : s.protocol)
            .append(s.forceProto == 0 ? " (تلقائي)" : " (متفرض: ATSP" + s.forceProto + ")").append('\n');
        b.append("القراءات اللي بتديها القطعة: ").append(s.pidsText()).append('\n');
        b.append(tablesText(s));
        float off = s.voltCalOff;
        b.append(pinLine("فولت من كمبيوتر العربية", "0142", s.voltA, s.pidsKnown && !s.pids.contains(ObdProto.P_VOLT)));
        b.append("   فولت من القطعة (ATRV): ").append(Float.isNaN(s.volt) ? "—" : String.format(java.util.Locale.US, "%.1f V", s.volt))
            .append(" · تصحيح: ").append(off == 0f ? "مش معاير" : String.format(java.util.Locale.US, "%+.1f V", off))
            .append(" · المعروض: ").append(Float.isNaN(s.volt + off) ? "—" : String.format(java.util.Locale.US, "%.1f V", s.volt + off))
            .append('\n');
        b.append(pinLine("لفّات الموتور", "010C", s.rpmA, s.pidsKnown && !s.pids.contains(ObdProto.P_RPM)));
        b.append(pinLine("حرارة الموتور", "0105", s.coolantA, s.pidsKnown && !s.pids.contains(ObdProto.P_COOLANT)));
        b.append(pinLine("السرعة", "010D", s.speedA, s.pidsKnown && !s.pids.contains(ObdProto.P_SPEED)));
        b.append(pinLine("مستوى الوقود", "012F", s.fuelA, s.pidsKnown && !s.pids.contains(ObdProto.P_FUEL)));
        b.append(pinLine("حمل الموتور", "0104", s.loadA, s.pidsKnown && !s.pids.contains(ObdProto.P_LOAD)));
        return b.toString();
    }

    private static String pinLine(String name, String cmd, ObdProto.Answer a, boolean unsupported) {
        String st;
        if (unsupported) st = "مش مدعومة";
        else if (a == null) st = "—";
        else st = a.kind == ObdProto.OK ? "تمام" : a.kind == ObdProto.NO_DATA ? "مفيش رد من العربية"
            : a.kind == ObdProto.UNSUPPORTED ? "مش مدعومة" : a.kind == ObdProto.ERROR ? "خطأ" : "رد فاضي";
        String val = a != null && a.kind == ObdProto.OK && "012F".equals(cmd) && a.data != null && a.data.length > 0
            ? " = " + ObdProto.fuel(a) + "%" : "";
        String raw = a == null || a.raw.length() == 0 ? "" : " · آخر رد: " + oneLine(a.raw);
        return "   " + name + " (" + cmd + "): " + st + val + raw + '\n';
    }

    /** رد خام في سطر واحد (التقرير بيتنسخ ويتبعت في واتساب). */
    private static String oneLine(String s) {
        return s == null ? "" : s.replace('\r', ' ').replace('\n', ' ').trim();
    }

    private static String kindAr(int k) {
        return k == ObdProto.OK ? "رد بأرقام" : k == ObdProto.NO_DATA ? "مفيش رد من العربية"
            : k == ObdProto.UNSUPPORTED ? "مش مدعوم" : k == ObdProto.ERROR ? "خطأ" : "رد فاضي";
    }

    /**
     * دليل الوقود: جداول القراءات (0100/0120/0140) زي ما العربية بعتتها، وهل 2F معلن فيها،
     * ورد سؤال 012F المباشر. ده اللي بيحسم «العربية مش بتدي وقود» من غيره.
     */
    private static String tablesText(ObdProto.Session s) {
        StringBuilder b = new StringBuilder();
        b.append("   جدول 0100: ").append(rawOrDash(s.pids00)).append('\n');
        if (s.pids20 != null) b.append("   جدول 0120: ").append(rawOrDash(s.pids20)).append('\n');
        if (s.pids40 != null) b.append("   جدول 0140: ").append(rawOrDash(s.pids40)).append('\n');
        b.append("   مستوى الوقود 2F معلن في الجدول؟ ").append(
            !s.pidsKnown ? "الجدول مش وصل" : s.pids.contains(ObdProto.P_FUEL) ? "أيوه" : "لأ").append('\n');
        if (s.fuelProbe != null)
            b.append("   سؤال 012F مباشرة: ").append(kindAr(s.fuelProbe.kind))
                .append(s.fuelProbe.raw.length() == 0 ? "" : " · الرد: " + oneLine(s.fuelProbe.raw)).append('\n');
        return b.toString();
    }

    private static String rawOrDash(ObdProto.Answer a) {
        if (a == null) return "—";
        String r = oneLine(a.raw);
        return r.length() == 0 ? "— (" + kindAr(a.kind) + ")" : r + " (" + kindAr(a.kind) + ")";
    }

    private static void close() {
        connected = false;
        sess = null;
        voltCarLast = Float.NaN;   // عربية تانية: مانورّثش فولتها
        stRpm = stCoolant = stSpeed = stFuel = stLoad = stVolt = -1;
        try { if (sock != null) sock.close(); } catch (Throwable ignored) { }
        sock = null; in = null; out = null;
    }

    private static void loop(SharedPreferences p, String mac) {
        int fails = 0;
        while (running) {
            try {
                connect(mac);
                ObdProto.Session s = new ObdProto.Session(new Channel());
                s.forceProto = p.getInt("obd_proto", 0);
                s.voltCalOff = p.getFloat("obd_volt_off", 0f);
                sess = s;
                status = "بيجهز القطعة…";
                fire();
                s.init();
                version = s.version;
                protocol = s.protocol;
                pidsText = s.pidsText();
                status = s.pidsKnown ? "متوصلة ✓" : "القطعة شغالة، بس مش عارفة تقرا من العربية";
                Extras.diag(p, "قطعة الكشف اتوصلت: " + device + (version.length() > 0 ? " (" + version + ")" : "")
                    + " · قراءات: " + pidsText);
                fails = 0;
                while (running && connected) {
                    String pc = pending;
                    if (pc != null) {
                        pending = null;
                        pendingResult = s.raw(pc, 8000);
                        final Runnable cb = onPending;
                        if (cb != null) main.post(cb);
                    }
                    if (sweepRequested) { sweepRequested = false; doSweep(s, p); }
                    if (scanRequested) { scanRequested = false; doScan(s, p); }
                    s.poll();
                    publish(s, p);
                    fire();
                    Thread.sleep(1000);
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

    /** طلب تجربة كل البروتوكولات (بتتنفذ في طابور القراية). */
    static void sweep() { sweepText = "بيجرّب…"; sweepRequested = true; }

    /**
     * بيلف على البروتوكولات اللي ELM327 بيعرفها ويسأل كل واحد «0100» — ده اللي بيبيّن إذا كانت
     * القطعة مش لاقية العربية أصلاً، ولا محتاجة بس بروتوكول متفرض.
     */
    private static void doSweep(ObdProto.Session s, SharedPreferences p) {
        final int[] protos = {0, 3, 5, 6, 7, 1, 2};
        final String[] names = {"تلقائي", "ISO 9141-2", "KWP سريع", "CAN 11/500", "CAN 29/500", "J1850 PWM", "J1850 VPW"};
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < protos.length; i++) {
            String line = names[i] + " (ATSP" + protos[i] + "): ";
            try {
                s.raw("ATSP" + (protos[i] == 0 ? "0" : String.valueOf(protos[i])), 3000);
                ObdProto.Answer a = s.ask(0x00, 12000);
                int n = ObdProto.supportedSet(a, 0).size();
                if (a.kind == ObdProto.OK) line += n + " قراية";
                else line += a.kind == ObdProto.NO_DATA ? "مفيش رد من العربية" : a.kind == ObdProto.UNSUPPORTED ? "مش مدعوم"
                    : a.kind == ObdProto.ERROR ? "خطأ" : "رد فاضي";
                if (a.raw.length() > 0) line += " · " + a.raw;
                b.append(line).append('\n');
                sweepText = b.toString();
                if (n > 0) { b.append("→ البروتوكول الشغال: ").append(names[i]).append('\n'); break; }
            } catch (Throwable e) {
                b.append(line).append("✗ ").append(e).append('\n');
                sweepText = b.toString();
            }
        }
        if (b.indexOf("البروتوكول الشغال") < 0) b.append("مفيش بروتوكول رد بقراءات: القطعة مش شايفة كمبيوتر العربية.\n");
        try { s.raw("ATSP" + (s.forceProto == 0 ? "0" : String.valueOf(s.forceProto)), 3000); } catch (Throwable ignored) { }
        sweepText = b.toString();
        Extras.diag(p, "تجربة البروتوكولات: " + b.toString().replace('\n', ' '));
        fire();
    }

    /** طلب مسح كل القرايات (بيتنفذ في طابور القراية). */
    static void scan() { scanText = "بيقرا…"; scanRequested = true; }

    /**
     * بيسأل كل قراية قياسية ويقول: متاح (بالقيمة الحالية) / مش مدعوم / مفيش رد.
     * ده اللي بيبني عليه محمد شكل التابلوه بدل التخمين.
     */
    private static void doScan(ObdProto.Session s, SharedPreferences p) {
        StringBuilder b = new StringBuilder();
        b.append("القطعة: ").append(version.length() == 0 ? "—" : version).append('\n');
        b.append("البروتوكول: ").append(protocol.length() == 0 ? "—" : protocol)
            .append(s.forceProto == 0 ? " (تلقائي)" : " (متفرض ATSP" + s.forceProto + ")").append('\n');
        b.append("جدول القراءات المدعومة (0100): ").append(s.pidsText()).append("\n\n");
        b.append(tablesText(s)).append('\n');
        int n = 0, total = ObdProto.SCAN_PIDS.length;
        for (int i = 0; i < total; i++) {
            int pid = ObdProto.SCAN_PIDS[i];
            String cmd = "01" + ObdProto.hex2(pid);
            String st, val = "";
            try {
                ObdProto.Answer a = s.ask(pid, 4000);
                if (a.kind == ObdProto.OK) { st = "متاح"; val = ObdProto.scanValue(pid, a); if (val.length() == 0) val = a.raw; n++; }
                else if (a.kind == ObdProto.UNSUPPORTED) st = "مش مدعوم";
                else if (a.kind == ObdProto.NO_DATA) st = "مفيش رد";
                else if (a.kind == ObdProto.ERROR) st = "خطأ";
                else st = "رد فاضي";
                if (a.kind != ObdProto.OK && a.raw.length() > 0) val = a.raw;
            } catch (Throwable e) { st = "خطأ"; val = String.valueOf(e); }
            b.append(ObdProto.scanName(pid)).append(" (").append(cmd).append("): ").append(st);
            if (val.length() > 0) b.append(" · ").append(val);
            b.append('\n');
            scanText = b.toString();
        }
        b.append('\n').append("الخلاصة: متاح ").append(n).append(" من ").append(total).append(" قراية.\n");
        scanText = b.toString();
        Extras.diag(p, "مسح القرايات: متاح " + n + " من " + total);
        fire();
    }

    /** آخر فولت جاي من كمبيوتر العربية (0142). لو العربية ردت عليه مرة، مانرجعش لقراية القطعة الغلط. */
    static volatile float voltCarLast = Float.NaN;

    private static void publish(ObdProto.Session s, SharedPreferences p) {
        // الفولت: 0142 لو بيرد (أدق)، وإلا ATRV + تصحيح المستخدم لو عاير.
        // ملاحظة: قطعة محمد بتقرا ATRV غلط (١٦.٤ على نظام ١٢ فولت)، فلما 0142 يغيب لحظة كنا بنرجع
        // لقراية القطعة الغلط وده اللي كان بيشغّل تنبيه «شحن زيادة» والعربية سليمة.
        float sv = s.supplyVolt();
        if (s.voltFromCar() && !Float.isNaN(sv)) voltCarLast = sv;
        else if (!Float.isNaN(voltCarLast)) sv = voltCarLast;
        voltRaw = sv;
        float off = p.getFloat("obd_volt_off", 0f);
        voltCal = p.getBoolean("obd_volt_cal", false);
        voltFromCar = s.voltFromCar();
        volt = Float.isNaN(voltRaw) ? Float.NaN : voltRaw + off;
        coolant = s.coolant();
        int r = s.rpm();
        // الموتور مطفي: القطعة بترد «مفيش رد» على اللفات — الصفر هو القراية الصح
        rpm = r < 0 && s.kind(s.rpmA) == ObdProto.NO_DATA ? 0 : r;
        speed = s.speed();
        fuel = s.fuel();
        stCoolant = s.kind(s.coolantA);
        stRpm = s.kind(s.rpmA);
        stSpeed = s.kind(s.speedA);
        stFuel = s.kind(s.fuelA);
        load = s.load();
        stLoad = s.kind(s.loadA);
        stVolt = s.kind(s.voltA);
        pidsText = s.pidsText();
        if (coolant != Integer.MIN_VALUE || rpm >= 0) { status = "متوصلة ✓"; lastOk = System.currentTimeMillis(); }
        p.edit().putFloat("obd_v", Float.isNaN(volt) ? 0 : volt).putInt("obd_c", coolant == Integer.MIN_VALUE ? -100 : coolant)
            .putInt("obd_rpm", rpm).putInt("obd_fuel", fuel).putLong("obd_t", System.currentTimeMillis()).apply();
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

    /** اللي بيوصل الجلسة بالسوكت: بيبعت أمر ويستقبل لحد '>'. */
    private static final class Channel implements ObdProto.Channel {
        public String cmd(String c, int timeoutMs) throws Exception {
            return raw(c, timeoutMs);
        }
    }

    private static String raw(String c, int timeoutMs) throws Exception {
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

    /** "41 05 5A" أو "41055A" → البايتات بعد الرأس (متوافق مع الكود القديم). */
    static int[] pid(String resp, String head, int n) {
        String h = resp == null ? "" : resp.replaceAll("[^0-9A-Fa-f]", "").toUpperCase(java.util.Locale.US);
        int i = h.indexOf(head);
        if (i < 0 || h.length() < i + head.length() + n * 2) return null;
        int[] o = new int[n];
        for (int k = 0; k < n; k++) o[k] = Integer.parseInt(h.substring(i + head.length() + k * 2, i + head.length() + k * 2 + 2), 16);
        return o;
    }

    /** الأعطال من رد «03»: P0300، P0171… */
    static List<String> dtcs(String resp) { return ObdProto.dtcs(resp); }
}

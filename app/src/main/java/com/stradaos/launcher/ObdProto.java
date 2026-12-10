package com.stradaos.launcher;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Elsadek Car: بروتوكول قطعة الكشف (ELM327) من غير أي حاجة من أندرويد، عشان يتّختبر على الكمبيوتر
 * بمحاكي للقطعة (شوف .github/tests/ObdProtoTest.java). اللي بيتصل بالسوكت بيتقدم كـ Channel.
 *
 * القاعدة اللي ماشيين عليها: مفيش PID بنفترض إن العربية بتديه. بنسأل القطعة نفسها عن القراءات
 * المدعومة (0100 / 0120 / 0140) وبعد كده بنسأل اللي مدعوم بس.
 */
final class ObdProto {

    // ── القراءات اللي التطبيق بيستخدمها (Mode 01) ──
    static final int P_COOLANT = 0x05;   // حرارة الموتور
    static final int P_RPM = 0x0C;       // لفّات الموتور
    static final int P_SPEED = 0x0D;     // سرعة العربية
    static final int P_FUEL = 0x2F;      // مستوى الوقود %

    // ── أنواع الرد ──
    /** رد فيه أرقام. */
    static final int OK = 0;
    /** القطعة كلّمت العربية والعربية مردّتش على القراية دي (غالبًا الموتور مطفي أو الحساس مش بيبعت). */
    static final int NO_DATA = 1;
    /** العربية/القطعة بتقول إن القراية دي مش موجودة أصلاً. */
    static final int UNSUPPORTED = 2;
    /** خطأ في الاتصال أو القطعة مش فاهمة الأمر. */
    static final int ERROR = 3;
    /** رد فاضي. */
    static final int EMPTY = 4;

    /** اللي بيتصل بالقطعة (بلوتوث في التطبيق، محاكي في الاختبار). */
    interface Channel {
        /** بيبعت أمر وينتظر لحد ما القطعة تبعت '>' أو الوقت يخلص. */
        String cmd(String c, int timeoutMs) throws Exception;
    }

    static final class Answer {
        int kind = EMPTY;
        int[] data;          // البايتات بعد «41 PID»
        String raw = "";     // الرد زي ما جه، للعرض في شاشة الاختبار
        boolean ecuMismatch; // لسه مستخدم: أول رد من أول وحدة تحكم
        int[] getData() { return data; }
    }

    /** أول بايتين في الأمر (PID) من نص زي «010C». */
    static int pidOf(String cmd) {
        if (cmd == null || cmd.length() < 4) return -1;
        try { return Integer.parseInt(cmd.substring(2, 4), 16); } catch (Exception e) { return -1; }
    }

    static String hex2(int v) {
        String h = Integer.toHexString(v & 0xFF).toUpperCase(Locale.US);
        return h.length() < 2 ? "0" + h : h;
    }

    /**
     * يقرا رد القطعة على أمر قراية (01xx) ويطلّع منه البايتات.
     * بيتعامل مع: الرد المكرر (echo) لما ATE0 مبيشتغلش، المسافات (ATS0)، الهيدر (ATH0) في عربيات CAN،
     * الرد من أكتر من وحدة تحكم، «SEARCHING...»، «NO DATA»، والرد السلبي 7F 01 xx.
     */
    static Answer parse(String cmd, String raw) {
        Answer a = new Answer();
        a.raw = raw == null ? "" : raw;
        String up = a.raw.toUpperCase(Locale.US);
        if (up.trim().length() == 0) { a.kind = EMPTY; return a; }
        if (up.contains("NO DATA")) { a.kind = NO_DATA; return a; }
        if (up.contains("UNABLE") || up.contains("CAN ERROR") || up.contains("BUS ERROR") || up.contains("BUS INIT")
            || up.contains("STOPPED") || up.contains("FB ERROR") || up.contains("BUFFER FULL") || up.contains("ERROR")
            || up.contains("TIMEOUT")) { a.kind = ERROR; return a; }
        if (up.replace(">", "").trim().equals("?")) { a.kind = ERROR; return a; }

        int pid = pidOf(cmd);
        if (pid < 0) { a.kind = EMPTY; return a; }
        String head = "41" + hex2(pid);
        String echo = cmd.replaceAll("[^0-9A-Fa-f]", "").toUpperCase(Locale.US);

        String[] lines = up.split("[\\r\\n]+");
        for (String line : lines) {
            if (line.indexOf("SEARCHING") >= 0) continue;
            String hex = line.replaceAll("[^0-9A-F]", "");
            if (hex.length() == 0) continue;
            if (hex.equals(echo)) continue;   // الأمر نفسه رجع زي ما اتبعت (echo مفتوح)
            int i = hex.indexOf(head);
            if (i < 0) {
                // رد سلبي: 7F <الخدمة> <كود> — الخدمة 01 يعني نفس أمر القراية
                int n = hex.indexOf("7F01");
                if (n >= 0 && hex.length() >= n + 6) {
                    String code = hex.substring(n + 4, Math.min(hex.length(), n + 6));
                    // 12 = الأمر/القراية مش مدعومة، 11 = مش متاح دلوقتي، 10 = وقف
                    a.kind = "12".equals(code) || "11".equals(code) ? UNSUPPORTED : ERROR;
                    return a;
                }
                continue;
            }
            String rest = hex.substring(i + head.length());
            int n = rest.length() / 2;
            if (n <= 0) { a.kind = NO_DATA; return a; }
            a.data = new int[n];
            for (int k = 0; k < n; k++) a.data[k] = Integer.parseInt(rest.substring(2 * k, 2 * k + 2), 16);
            a.kind = OK;
            return a;
        }
        a.kind = EMPTY;
        return a;
    }

    // ── تحويل البايتات لأرقام ──

    /** لفّات الموتور: (A×256 + B) ÷ 4. */
    static int rpm(Answer a) {
        if (a == null || a.kind != OK || a.data == null || a.data.length < 2) return -1;
        return (a.data[0] * 256 + a.data[1]) / 4;
    }

    /** حرارة الموتور: A − 40. */
    static int coolant(Answer a) {
        if (a == null || a.kind != OK || a.data == null || a.data.length < 1) return Integer.MIN_VALUE;
        return a.data[0] - 40;
    }

    /** سرعة العربية: A. */
    static int speed(Answer a) {
        if (a == null || a.kind != OK || a.data == null || a.data.length < 1) return -1;
        return a.data[0];
    }

    /** مستوى الوقود %: A × 100 ÷ 255. */
    static int fuel(Answer a) {
        if (a == null || a.kind != OK || a.data == null || a.data.length < 1) return -1;
        return Math.round(a.data[0] * 100f / 255f);
    }

    /** فولت البطارية من رد ATRV («12.6V»)؛ NaN لو مش مفهوم. */
    static float volt(String raw) {
        if (raw == null) return Float.NaN;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d{1,2}\\.\\d)").matcher(raw);
        return m.find() ? Float.parseFloat(m.group(1)) : Float.NaN;
    }

    /**
     * القراءات المدعومة من رد 0100/0120/0140: 4 بايتات، كل بت = قراية.
     * بيرجع مجموعة أرقام PID مطلقة (مع basic = 0x00 أو 0x20 أو 0x40).
     */
    static Set<Integer> supportedSet(Answer a, int base) {
        Set<Integer> s = new HashSet<Integer>();
        if (a == null || a.kind != OK || a.data == null || a.data.length < 4) return s;
        for (int i = 0; i < 32; i++) {
            int b = a.data[i / 8];
            if (((b >> (7 - (i % 8))) & 1) == 1) s.add(base + i + 1);
        }
        return s;
    }

    /** الأعطال من رد «03»: P0300، P0171… */
    static List<String> dtcs(String resp) {
        List<String> o = new ArrayList<String>();
        if (resp == null) return o;
        for (String line : resp.split("[\\r\\n]+")) {
            String h = line.replaceAll("[^0-9A-Fa-f]", "").toUpperCase(Locale.US);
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

    /**
     * جلسة واحدة مع القطعة: التجهيز، سؤال القراءات المدعومة، وبعدها قراية دوره.
     * مش بتعرف حاجة عن البلوتوث ولا عن أندرويد.
     */
    static final class Session {
        final Channel ch;
        String version = "";
        String protocol = "";
        /** القراءات اللي القطعة/العربية قالت إنها بتديها. */
        final Set<Integer> pids = new HashSet<Integer>();
        /** true لما نكون سألنا 0100 ورد. لو مردّش، بنحاول نسأل كل حاجة (مش بنقفل الباب). */
        boolean pidsKnown;
        int discoverFails;
        /** 0 = تلقائي (ATSP0)، أو رقم بروتوكول ELM327 (3 = ISO 9141-2، 5 = KWP سريع، 6/7 = CAN). */
        int forceProto;

        Answer rpmA, coolantA, speedA, fuelA;
        float volt = Float.NaN;

        Session(Channel ch) { this.ch = ch; }

        /** التجهيز: تصفير القطعة، إطفاء الصدى والمسافات والهيدر، واختيار البروتوكول تلقائي. */
        void init() throws Exception {
            String z = ch.cmd("ATZ", 5000);
            version = cleanVersion(z);
            ch.cmd("ATE0", 2000);
            ch.cmd("ATL0", 2000);
            ch.cmd("ATS0", 2000);
            ch.cmd("ATH0", 2000);
            ch.cmd("ATSP" + (forceProto == 0 ? "0" : String.valueOf(forceProto)), 3000);
            protocol = ch.cmd("ATDPN", 2500).replaceAll("[^0-9A]", "").trim();
            discover();
        }

        /** بيسأل القطعة عن القراءات المدعومة. لو 0100 مردّش، pidsKnown يفضل false ونسأل الكل. */
        void discover() {
            pids.clear();
            pidsKnown = false;
            Answer a = ask(0x00, 15000);   // أول مرة بتدوّر على بروتوكول العربية
            if (a.kind != OK) { discoverFails++; return; }
            pids.addAll(supportedSet(a, 0x00));
            if (pids.contains(0x20)) {
                Answer b = ask(0x20, 5000);
                if (b.kind == OK) {
                    pids.addAll(supportedSet(b, 0x20));
                    if (pids.contains(0x40)) {
                        Answer c = ask(0x40, 5000);
                        if (c.kind == OK) pids.addAll(supportedSet(c, 0x40));
                    }
                }
            }
            // قطعة ردّت جدول فاضي (كل البتات صفر): دي مش معلومة، مش «العربية مش بتدي حاجة».
            // بنسأل القرايات كلها ونشوف الرد بدل ما نقفل الباب على المستخدم، ومنفضلش نسأل 0100 كل ثانية.
            if (pids.isEmpty()) { pidsKnown = false; discoverFails++; return; }
            pidsKnown = true;
            discoverFails = 0;
        }

        /** هل القراية دي مدعومة؟ لو لسه معرفناش، بنقول أيوه ونسأل ونشوف. */
        boolean want(int pid) { return !pidsKnown || pids.contains(pid); }

        Answer ask(int pid, int timeoutMs) {
            String cmd = "01" + hex2(pid);
            try {
                return parse(cmd, ch.cmd(cmd, timeoutMs));
            } catch (Exception e) {
                Answer a = new Answer();
                a.kind = ERROR;
                a.raw = "✗ " + e;
                return a;
            }
        }

        /** أمر خام (AT…، 03، 04). */
        String raw(String cmd, int timeoutMs) throws Exception { return ch.cmd(cmd, timeoutMs); }

        /** دورة قراية: فولت + القراءات المدعومة بس. */
        void poll() throws Exception {
            try { volt = ObdProto.volt(ch.cmd("ATRV", 2500)); } catch (Exception ignored) { }
            if (!pidsKnown && discoverFails < 6) discover();
            coolantA = want(P_COOLANT) ? ask(P_COOLANT, 2500) : null;
            rpmA = want(P_RPM) ? ask(P_RPM, 2500) : null;
            speedA = want(P_SPEED) ? ask(P_SPEED, 2500) : null;
            fuelA = want(P_FUEL) ? ask(P_FUEL, 2500) : null;
        }

        int kind(Answer a) { return a == null ? UNSUPPORTED : a.kind; }

        int rpm() { return ObdProto.rpm(rpmA); }
        int coolant() { return ObdProto.coolant(coolantA); }
        int speed() { return ObdProto.speed(speedA); }
        int fuel() { return ObdProto.fuel(fuelA); }

        /** القراءات المدعومة كنص مختصر للشاشة («0105 010C 010D»). */
        String pidsText() {
            if (!pidsKnown) return "؟";
            StringBuilder b = new StringBuilder();
            int[] list = {P_COOLANT, P_RPM, P_SPEED, P_FUEL};
            for (int i = 0; i < list.length; i++) {
                if (pids.contains(list[i])) { if (b.length() > 0) b.append(' '); b.append("01").append(hex2(list[i])); }
            }
            return b.length() == 0 ? "مفيش" : b.toString();
        }
    }

    /** نسخة القطعة من رد ATZ («ELM327 v1.5»). */
    static String cleanVersion(String z) {
        if (z == null) return "";
        return z.replaceAll("[^A-Za-z0-9 .v]", " ").replaceAll("\\s+", " ").trim();
    }
}

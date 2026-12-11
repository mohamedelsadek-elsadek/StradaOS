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
    static final int P_LOAD = 0x04;      // حمل الموتور %
    static final int P_VOLT = 0x42;      // فولت كمبيوتر العربية (ADC) — أدق من ATRV بكتير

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

    /** حمل الموتور %: A × 100 ÷ 255. */
    static int load(Answer a) {
        if (a == null || a.kind != OK || a.data == null || a.data.length < 1) return -1;
        return Math.round(a.data[0] * 100f / 255f);
    }

    /** مستوى الوقود %: A × 100 ÷ 255. */
    static int fuel(Answer a) {
        if (a == null || a.kind != OK || a.data == null || a.data.length < 1) return -1;
        return Math.round(a.data[0] * 100f / 255f);
    }

    /**
     * فولت من رد 0142 (فولت وحدة التحكم): بايتين، ((A×256)+B) ÷ 1000 فولت.
     * ده بيتقري من كمبيوتر العربية نفسه، عكس ATRV اللي بيقيس كهربا مدخل القطعة (بيطلع غلط في النسخ المقلدة).
     */
    static float voltModule(Answer a) {
        if (a == null || a.kind != OK || a.data == null || a.data.length < 2) return Float.NaN;
        int v = ((a.data[0] & 0xFF) << 8) | (a.data[1] & 0xFF);
        float f = v / 1000f;
        return f >= 6f && f <= 20f ? f : Float.NaN;   // بره المدى المعقول = رد غلط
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
        /** تصحيح الفولت اللي المستخدم ظبطه بفولتميتر (بيتطرح من قراية القطعة). */
        float voltCalOff;

        Answer rpmA, coolantA, speedA, fuelA, voltA, loadA;
        /** ردود جداول القراءات (0100/0120/0140) زي ما جت بالحرف — للتقرير اللي محمد بيبعته. */
        Answer pids00, pids20, pids40;
        /** سؤال 012F مرة واحدة بنفسنا في كل مرة نكتشف فيها، حتى لو الجدول ماعلنش عنه: رد القطعة نفسه مش استنتاج. */
        Answer fuelProbe;
        float volt = Float.NaN;      // من ATRV (كهربا القطعة نفسها)
        float voltMod = Float.NaN;   // من 0142 (كمبيوتر العربية) — بنفضّله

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
            pids00 = a;
            if (a.kind != OK) { discoverFails++; return; }
            pids.addAll(supportedSet(a, 0x00));
            if (pids.contains(0x20)) {
                Answer b = ask(0x20, 5000);
                pids20 = b;
                if (b.kind == OK) {
                    pids.addAll(supportedSet(b, 0x20));
                    if (pids.contains(0x40)) {
                        Answer c = ask(0x40, 5000);
                        pids40 = c;
                        if (c.kind == OK) pids.addAll(supportedSet(c, 0x40));
                    }
                }
            }
            // فحص الوقود: بنسأل 012F مباشرة مرة واحدة في كل اكتشاف، حتى لو الجدول ماعلنش عنه،
            // عشان يبقى عندنا رد القطعة نفسه («مش مدعوم» / «مفيش رد» / رقم) مش استنتاج من الجدول.
            fuelProbe = ask(P_FUEL, 3000);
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
            // 0142 بنسأله دايمًا لوحده (مش مربوط بجدول 0100): عربيات كتير بترد عليه وبتسيب البت في الجدول فاضي
            voltA = ask(P_VOLT, 1800);
            loadA = want(P_LOAD) ? ask(P_LOAD, 2500) : null;
            voltMod = ObdProto.voltModule(voltA);
        }

        /** الفولت اللي يتعرض: 0142 لو بيرد، وإلا ATRV. */
        float supplyVolt() { return Float.isNaN(voltMod) ? volt : voltMod; }
        boolean voltFromCar() { return !Float.isNaN(voltMod); }

        int kind(Answer a) { return a == null ? UNSUPPORTED : a.kind; }

        int rpm() { return ObdProto.rpm(rpmA); }
        int coolant() { return ObdProto.coolant(coolantA); }
        int speed() { return ObdProto.speed(speedA); }
        int fuel() { return ObdProto.fuel(fuelA); }
        int load() { return ObdProto.load(loadA); }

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

    /** القرايات القياسية اللي بنمسحها كلها وبنقول المتاح منها والمش مدعوم — مش تخمين. */
    static final int[] SCAN_PIDS = {0x04, 0x05, 0x0B, 0x0C, 0x0D, 0x0F, 0x10, 0x11, 0x14, 0x15, 0x1C, 0x1F,
        0x21, 0x23, 0x2F, 0x33, 0x42, 0x46, 0x5C, 0x5E, 0x62, 0x64, 0x65};

    /** اسم القراية بالعربي، للعرض في المسح. */
    static String scanName(int pid) {
        switch (pid) {
            case 0x04: return "حمل الموتور";
            case 0x05: return "حرارة الموتور";
            case 0x0B: return "ضغط المانيفولد";
            case 0x0C: return "لفّات الموتور";
            case 0x0D: return "سرعة العربية";
            case 0x0F: return "حرارة هواء السحب";
            case 0x10: return "هوا MAF";
            case 0x11: return "دواسة البنزين";
            case 0x14: return "حساس أكسجين 1";
            case 0x15: return "حساس أكسجين 2";
            case 0x1C: return "معايير OBD";
            case 0x1F: return "زمن تشغيل الموتور";
            case 0x21: return "مسافة مع لمبة الأعطال";
            case 0x23: return "ضغط سكة البنزين";
            case 0x2F: return "مستوى الوقود";
            case 0x33: return "ضغط الجو (بارو)";
            case 0x42: return "فولت كمبيوتر العربية";
            case 0x46: return "حرارة هوا البيئة";
            case 0x5C: return "حرارة الزيت";
            case 0x5E: return "معدل صرف البنزين";
            case 0x62: return "عزم الموتور";
            case 0x64: return "حساس أكسجين 5";
            case 0x65: return "حساس أكسجين 6";
            default: return "قراية " + hex2(pid);
        }
    }

    /** القيمة الحالية للقراية كنص مع الوحدة (فاضي = مش قادرين نحوّلها). */
    static String scanValue(int pid, Answer a) {
        if (a == null || a.kind != OK || a.data == null || a.data.length < 1) return "";
        int[] d = a.data;
        int w = d.length < 2 ? 0 : (((d[0] & 0xFF) << 8) | (d[1] & 0xFF));
        switch (pid) {
            case 0x04: case 0x11: case 0x2F: return Math.round(d[0] * 100f / 255f) + "%";
            case 0x05: case 0x0F: case 0x46: case 0x5C: return (d[0] - 40) + "°";
            case 0x0B: case 0x33: return d[0] + " kPa";
            case 0x0C: return (w / 4) + " لفة/دقيقة";
            case 0x0D: return d[0] + " كم/س";
            case 0x10: return String.format(java.util.Locale.US, "%.2f g/s", w / 100f);
            case 0x14: case 0x15: case 0x64: case 0x65: return String.format(java.util.Locale.US, "%.2f V", d[0] / 200f);
            case 0x1C: return String.valueOf(d[0]);
            case 0x1F: return w + " ثانية";
            case 0x21: return w + " كم";
            case 0x23: return (w * 10) + " kPa";
            case 0x42: { float v = voltModule(a); return Float.isNaN(v) ? "" : String.format(java.util.Locale.US, "%.2f V", v); }
            case 0x5E: return String.format(java.util.Locale.US, "%.1f لتر/ساعة", w / 20f);
            case 0x62: return (d[0] - 125) + "%";
            default: return a.raw;
        }
    }

    /** نسخة القطعة من رد ATZ («ELM327 v1.5»). */
    static String cleanVersion(String z) {
        if (z == null) return "";
        return z.replaceAll("[^A-Za-z0-9 .v]", " ").replaceAll("\\s+", " ").trim();
    }
}

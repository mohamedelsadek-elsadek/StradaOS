package com.stradaos.launcher;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * اختبار بروتوكول قطعة الكشف من غير عربية ومن غير أندرويد: بنحاكي قطع ELM327 مختلفة الردود
 * (قطعة سليمة، نسخة مقلدة بتسيب الصدى والمسافات، عربية CAN بالهيدر، عربية مش بتدي وقود، …)
 * ونتأكد إن التطبيق بيقرا الأرقام صح وما بيفترضش قراية مش مدعومة.
 *
 * بيتشغّل من GitHub Actions (.github/workflows/obd-pruebas.yml) وكمان على الكمبيوتر:
 *   javac -d /tmp/obd app/src/main/java/com/stradaos/launcher/ObdProto.java .github/tests/ObdProtoTest.java
 *   java -cp /tmp/obd com.stradaos.launcher.ObdProtoTest
 */
public final class ObdProtoTest {

    private static int pass, fail;

    private static void ok(String what, boolean cond) {
        if (cond) { pass++; System.out.println("  ✓ " + what); }
        else { fail++; System.out.println("  ✗ " + what); }
    }

    private static void eq(String what, Object got, Object want) {
        boolean c = got == null ? want == null : got.equals(want);
        if (!c) System.out.println("      got: " + got + "  ·  want: " + want);
        ok(what, c);
    }

    /** محاكي قطعة ELM327: بيرد على الأوامر من الجدول، وأي أمر مش في الجدول بيرد «NO DATA». */
    static final class FakeElm implements ObdProto.Channel {
        final Map<String, String> answers = new HashMap<String, String>();
        String dflt = "NO DATA";
        boolean failNext;
        String failOn;
        final java.util.List<String> sent = new java.util.ArrayList<String>();

        FakeElm on(String cmd, String reply) { answers.put(cmd, reply); return this; }

        public String cmd(String c, int timeoutMs) throws Exception {
            sent.add(c);
            if (failNext) { failNext = false; throw new Exception("القطعة فصلت"); }
            if (c.equals(failOn)) throw new Exception("القطعة فصلت");
            String r = answers.get(c);
            return r != null ? r : dflt;
        }
    }

    /** رد 0120 (القراءات 21–40): كل بت = PID نسبي (1..32 يعني 21..40). */
    private static String mask0120(int... rel) {
        int[] b = new int[4];
        for (int p : rel) {
            if (p < 1 || p > 32) continue;
            b[(p - 1) / 8] |= 1 << (7 - ((p - 1) % 8));
        }
        return "4120" + String.format("%02X%02X%02X%02X", b[0], b[1], b[2], b[3]);
    }

    /** رد 0100 بقراءات مدعومة: كل بت = PID (1..32). */
    private static String mask0100(int... pids) {
        int[] b = new int[4];
        for (int p : pids) {
            if (p < 1 || p > 32) continue;
            b[(p - 1) / 8] |= 1 << (7 - ((p - 1) % 8));
        }
        return "4100" + String.format("%02X%02X%02X%02X", b[0], b[1], b[2], b[3]);
    }

    public static void main(String[] args) {
        System.out.println("== قطعة سليمة على عربية ISO 9141 (بتدي حرارة ولفات وسرعة ووقود) ==");
        {
            FakeElm e = new FakeElm()
                .on("ATZ", "ELM327 v1.5\r\r>")
                .on("ATDPN", "A6\r>")
                .on("0100", mask0100(1, 4, 5, 12, 13, 32) + "\r>")
                .on("0120", mask0120(15) + "\r>")   // 0x2F = الوقود
                .on("0105", "410581\r>")          // 0x81 = 129 → 89°
                .on("010C", "410C24B8\r>")        // 0x24B8 = 9400 → 2350 لفة
                .on("010D", "410D0E\r>")          // 14 كم/س
                .on("012F", "412F9E\r>")          // 0x9E = 158 → 62%
                .on("ATRV", "12.6V\r>");
            ObdProto.Session s = new ObdProto.Session(e);
            try { s.init(); s.poll(); } catch (Exception ex) { ok("init/poll بلا استثناء", false); }
            eq("نسخة القطعة", s.version, "ELM327 v1.5");
            eq("البروتوكول", s.protocol, "A6");
            ok("عرفت القراءات المدعومة", s.pidsKnown);
            eq("نص القراءات المدعومة", s.pidsText(), "0105 010C 010D 012F");
            eq("لفات الموتور", s.rpm(), 2350);
            eq("حرارة الموتور", s.coolant(), 89);
            eq("السرعة", s.speed(), 14);
            eq("الوقود %", s.fuel(), 62);
            ok("فولت البطارية", Math.abs(s.volt - 12.6f) < 0.01f);
            eq("حالة اللفات", s.kind(s.rpmA), ObdProto.OK);
        }

        System.out.println("== نسخة مقلدة: الصدى شغال والمسافات لسه موجودة (ATE0/ATS0 مش بيشتغلوا) ==");
        {
            FakeElm e = new FakeElm()
                .on("ATZ", "ELM327 v2.1")
                .on("0100", "0100\r41 00 BE 3F A8 13\r\r>")
                .on("0120", "0120\r41 20 00 02 00 00\r\r>")   // 0x2F مدعوم (PID نسبي 15)
                .on("0105", "0105\r41 05 7B\r\r>")   // 0x7B = 123 → 83°
                .on("010C", "010C\r41 0C 1A F8\r\r>") // 0x1AF8 = 6904 → 1726
                .on("010D", "010D\r41 0D 00\r\r>")
                .on("012F", "0100\rNO DATA\r\r>");
            ObdProto.Session s = new ObdProto.Session(e);
            try { s.init(); s.poll(); } catch (Exception ex) { ok("init/poll بلا استثناء", false); }
            eq("لفات مع الصدى", s.rpm(), 1726);
            eq("حرارة مع الصدى", s.coolant(), 83);
            eq("سرعة صفر (واقفة)", s.speed(), 0);
            eq("وقود مش متاح", s.fuel(), -1);
            eq("حالة الوقود", s.kind(s.fuelA), ObdProto.NO_DATA);
        }

        System.out.println("== عربية CAN والهيدر لسه ظاهر (ATH0 مش بيشتغل) ==");
        {
            FakeElm e = new FakeElm()
                .on("ATZ", "ELM327 v1.5")
                .on("0100", "7E8 06 41 00 BE 3F A8 13\r>")
                .on("0120", "7E8 06 41 20 00 02 00 00\r>")
                .on("0105", "7E8 04 41 05 5A 00\r>")   // 0x5A = 90 → 50°
                .on("010C", "7E8 04 41 0C 0B B8\r>")   // 0x0BB8 = 3000 → 750
                .on("010D", "7E8 03 41 0D 3C\r>")      // 60 كم/س
                .on("012F", "7E8 03 41 2F 80\r>");     // 0x80 = 128 → 50%
            ObdProto.Session s = new ObdProto.Session(e);
            try { s.init(); s.poll(); } catch (Exception ex) { ok("init/poll بلا استثناء", false); }
            eq("لفات مع الهيدر", s.rpm(), 750);
            eq("حرارة مع الهيدر", s.coolant(), 50);
            eq("سرعة مع الهيدر", s.speed(), 60);
            eq("وقود مع الهيدر", s.fuel(), 50);
        }

        System.out.println("== رد من أكتر من وحدة تحكم: بناخد الأول ==");
        {
            ObdProto.Answer a = ObdProto.parse("010C", "7E8 04 41 0C 1A F8\r7E9 04 41 0C 0B B8\r>");
            eq("اللفات من الوحدة الأولى", ObdProto.rpm(a), 1726);
        }

        System.out.println("== عربية مش بتدي مستوى وقود (012F مش في المدعوم) ==");
        {
            FakeElm e = new FakeElm()
                .on("ATZ", "ELM327 v1.5")
                .on("0100", mask0100(1, 4, 5, 12, 13) + "\r>")   // من غير 47
                .on("0105", "41055A\r>")
                .on("010C", "410C24B8\r>")
                .on("010D", "410D0E\r>")
                .on("012F", "412F9E\r>");                        // القطعة بترد، بس العربية قالت مش مدعوم
            ObdProto.Session s = new ObdProto.Session(e);
            try { s.init(); s.poll(); } catch (Exception ex) { ok("init/poll بلا استثناء", false); }
            ok("الوقود مش مدعوم", !s.want(ObdProto.P_FUEL));
            eq("ما سألناش الوقود أصلاً", s.fuelA, null);
            eq("حالة الوقود", s.kind(s.fuelA), ObdProto.UNSUPPORTED);
            eq("اللفات لسه شغالة", s.rpm(), 2350);
            // 012F بيتسأل مرة واحدة بس في الاكتشاف (فحص للتقرير) — مش في القراية الدورية
            int n012f = 0;
            for (String c : e.sent) if ("012F".equals(c)) n012f++;
            eq("012F اتسأل مرة واحدة (فحص) ومش في القراية الدورية", n012f, 1);
            ok("رد الفحص اتحفظ للتقرير", s.fuelProbe != null && s.fuelProbe.kind == ObdProto.OK);
        }

        System.out.println("== الموتور مطفي: القطعة بترد NO DATA على اللفات ==");
        {
            FakeElm e = new FakeElm()
                .on("ATZ", "ELM327 v1.5")
                .on("0100", mask0100(1, 5, 12, 13, 47) + "\r>")
                .on("0105", "41053C\r>")   // 0x3C = 60 → 20°
                .on("010D", "410D00\r>")
                .on("012F", "412F80\r>");
            ObdProto.Session s = new ObdProto.Session(e);
            try { s.init(); s.poll(); } catch (Exception ex) { ok("init/poll بلا استثناء", false); }
            eq("حالة اللفات", s.kind(s.rpmA), ObdProto.NO_DATA);
            eq("قيمة اللفات", s.rpm(), -1);
            eq("الحرارة لسه بتقرا", s.coolant(), 20);
        }

        System.out.println("== رد سلبي 7F 01 12 (القراية مش مدعومة) ==");
        {
            ObdProto.Answer a = ObdProto.parse("012F", "7F 01 12\r>");
            eq("نوع الرد", a.kind, ObdProto.UNSUPPORTED);
            ObdProto.Answer b = ObdProto.parse("0105", "7F0111\r>");
            eq("مش متاح دلوقتي", b.kind, ObdProto.UNSUPPORTED);
        }

        System.out.println("== ردود غريبة: ? و CAN ERROR و SEARCHING ==");
        {
            eq("?", ObdProto.parse("010C", "?\r>").kind, ObdProto.ERROR);
            eq("CAN ERROR", ObdProto.parse("010C", "CAN ERROR\r>").kind, ObdProto.ERROR);
            eq("رد فاضي", ObdProto.parse("010C", "\r\r>").kind, ObdProto.EMPTY);
            eq("SEARCHING بعدين رد", ObdProto.rpm(ObdProto.parse("010C", "SEARCHING...\r41 0C 24 B8\r>")), 2350);
            eq("NO DATA", ObdProto.parse("0105", "NO DATA\r>").kind, ObdProto.NO_DATA);
        }

        System.out.println("== 0100 مش بيرد (قطعة بتقرا الفولت بس): منقفلش الباب، بنسأل كل حاجة ==");
        {
            FakeElm e = new FakeElm()
                .on("ATZ", "ELM327 v1.5")
                .on("0105", "41055A\r>")
                .on("010C", "410C24B8\r>")
                .on("010D", "410D0E\r>")
                .on("012F", "412F9E\r>");
            ObdProto.Session s = new ObdProto.Session(e);
            try { s.init(); s.poll(); } catch (Exception ex) { ok("init/poll بلا استثناء", false); }
            ok("القراءات المدعومة لسه مجهولة", !s.pidsKnown);
            ok("بنسأل اللفات برضه", s.want(ObdProto.P_RPM));
            eq("اللفات اتقرت", s.rpm(), 2350);
            eq("الحرارة اتقرت", s.coolant(), 50);
            eq("نص القراءات", s.pidsText(), "؟");
        }

        System.out.println("== 0100 بيرد جدول فاضي (كل البتات صفر): مش «مفيش قرايات»، بنسأل ونعرض الرد ==");
        {
            FakeElm e = new FakeElm()
                .on("ATZ", "ELM327 v1.5")
                .on("0100", "410000000000\r>")
                .on("010C", "410C1F40\r>")
                .on("0105", "41055A\r>");
            ObdProto.Session s = new ObdProto.Session(e);
            try { s.init(); s.poll(); } catch (Exception ex) { ok("init/poll بلا استثناء", false); }
            ok("جدول فاضي = مش معلومة", !s.pidsKnown);
            ok("بنسأل اللفات رغم الجدول الفاضي", s.want(ObdProto.P_RPM));
            eq("اللفات اتقرت", s.rpm(), 2000);
            eq("الحرارة اتقرت", s.coolant(), 50);
            int n = 0;
            for (String c : e.sent) if (c.equals("0100")) n++;
            ok("سأل 0100 في أول دورة (مش بيعدي عليها)", n >= 1 && n <= 2);
            for (int i = 0; i < 10; i++) { try { s.poll(); } catch (Exception ex) { } }
            n = 0;
            for (String c : e.sent) if (c.equals("0100")) n++;
            ok("بطل يعيد 0100 كل ثانية (سألها " + n + " مرة)", n <= 6);
        }

        System.out.println("== بروتوكول متفرض ==");
        {
            FakeElm e = new FakeElm().on("ATZ", "ELM327 v1.5").on("ATSP5", "OK\r>").on("ATDPN", "A5\r>").on("0100", mask0100(12) + "\r>");
            ObdProto.Session s = new ObdProto.Session(e);
            s.forceProto = 5;
            try { s.init(); } catch (Exception ex) { ok("init بلا استثناء", false); }
            ok("بيتفرض ATSP5", e.sent.contains("ATSP5"));
            ok("مش بيبعت ATSP0", !e.sent.contains("ATSP0"));
            eq("البروتوكول اللي القطعة ردت بيه", s.protocol, "A5");
        }

        System.out.println("== فولت كمبيوتر العربية 0142 ==");
        {
            eq("0142 = 14.5 V", ObdProto.voltModule(ObdProto.parse("0142", "414238A4\r>")), 14.5f);
            eq("0142 = 16.4 V", ObdProto.voltModule(ObdProto.parse("0142", "41424010\r>")), 16.4f);
            ok("0142 رقم مش معقول = NaN", Float.isNaN(ObdProto.voltModule(ObdProto.parse("0142", "41420E4C\r>"))));
            ok("0142 مفيش رد = NaN", Float.isNaN(ObdProto.voltModule(ObdProto.parse("0142", "NO DATA\r>"))));
            // القطعة اللي مابتدّيش 0142: الفولت يرجع لـATRV
            FakeElm e = new FakeElm().on("ATZ", "ELM327 v1.5").on("ATRV", "16.4V\r>").on("0100", mask0100(5, 12) + "\r>");
            ObdProto.Session s = new ObdProto.Session(e);
            try { s.init(); s.poll(); } catch (Exception ex) { ok("init/poll بلا استثناء", false); }
            eq("ATRV خام زي ما القطعة قالته", s.supplyVolt(), 16.4f);
            ok("0142 ماردش فمش بنقول إنه من العربية", !s.voltFromCar());
            // القطعة اللي بترد 0142: بناخده هو
            FakeElm e2 = new FakeElm().on("ATZ", "ELM327 v1.5").on("ATRV", "16.4V\r>").on("0142", "414238A4\r>");
            ObdProto.Session s2 = new ObdProto.Session(e2);
            try { s2.init(); s2.poll(); } catch (Exception ex) { ok("init/poll بلا استثناء", false); }
            eq("فولت من 0142", s2.supplyVolt(), 14.5f);
            ok("بنقول إنه من العربية", s2.voltFromCar());
        }

        System.out.println("== 0142 بيتسأل لوحده حتى لو جدول 0100 مش فيه ==");
        {
            FakeElm e = new FakeElm().on("ATZ", "ELM327 v2.1").on("ATDPN", "A0\r>")
                .on("0100", mask0100(5, 12) + "\r>").on("0142", "41423714\r>").on("ATRV", "16.4V\r>");
            ObdProto.Session s = new ObdProto.Session(e);
            try { s.init(); s.poll(); } catch (Exception ex) { ok("init/poll بلا استثناء", false); }
            ok("سأل 0142 لوحده", e.sent.contains("0142"));
            ok("مش سأله ملزوق بأمر تاني", !e.sent.contains("01000142"));
            eq("الفولت من الكمبيوتر 14.1", s.supplyVolt(), 14.1f);
            ok("مصدره كمبيوتر العربية", s.voltFromCar());
        }

        System.out.println("== تقريب مستوى الوقود ==");
        {
            eq("0x00 → 0%", ObdProto.fuel(ObdProto.parse("012F", "412F00\r>")), 0);
            eq("0xFF → 100%", ObdProto.fuel(ObdProto.parse("012F", "412FFF\r>")), 100);
            eq("0xA0 → 63%", ObdProto.fuel(ObdProto.parse("012F", "412FA0\r>")), 63);
            eq("0x80 → 50%", ObdProto.fuel(ObdProto.parse("012F", "412F80\r>")), 50);
        }

        System.out.println("== حرارة تحت الصفر (جو بارد) ==");
        {
            eq("0x00 → −40°", ObdProto.coolant(ObdProto.parse("0105", "410500\r>")), -40);
            eq("0x28 → 0°", ObdProto.coolant(ObdProto.parse("0105", "410528\r>")), 0);
        }

        System.out.println("== لو القطعة فصلت في نص القراية ==");
        {
            FakeElm e = new FakeElm().on("ATZ", "ELM327 v1.5").on("0100", mask0100(5, 12) + "\r>");
            ObdProto.Session s = new ObdProto.Session(e);
            try { s.init(); } catch (Exception ex) { ok("init بلا استثناء", false); }
            e.failOn = "0105";
            try { s.poll(); } catch (Exception ex) { ok("poll بلا استثناء", false); }
            eq("الحرارة", s.kind(s.coolantA), ObdProto.ERROR);
            eq("الحرارة مش رقم", s.coolant(), Integer.MIN_VALUE);
        }

        System.out.println("== مسح كل القرايات: القيم اللي بتتعرض ==");
        {
            eq("حمل الموتور 0x80 → 50%", ObdProto.scanValue(0x04, ObdProto.parse("0104", "410480\r>")), "50%");
            eq("حرارة الزيت 0x64 → 60°", ObdProto.scanValue(0x5C, ObdProto.parse("015C", "415C64\r>")), "60°");
            eq("معدل الصرف 0x00A0 → 8.0 لتر/ساعة", ObdProto.scanValue(0x5E, ObdProto.parse("015E", "415E00A0\r>")), "8.0 لتر/ساعة");
            eq("هوا MAF 0x01F4 → 5.00 g/s", ObdProto.scanValue(0x10, ObdProto.parse("0110", "411001F4\r>")), "5.00 g/s");
            eq("لفّات 0x1F40 → 2000", ObdProto.scanValue(0x0C, ObdProto.parse("010C", "410C1F40\r>")), "2000 لفة/دقيقة");
            eq("فولت 0142 → 14.50 V", ObdProto.scanValue(0x42, ObdProto.parse("0142", "414238A4\r>")), "14.50 V");
            eq("مفيش رد → فاضي", ObdProto.scanValue(0x05, ObdProto.parse("0105", "NO DATA\r>")), "");
            ok("أسماء القرايات موجودة", ObdProto.scanName(0x2F).length() > 0 && ObdProto.scanName(0x5E).length() > 0);
            ok("قايمة المسح فيها 23 قراية", ObdProto.SCAN_PIDS.length == 23);
        }

        System.out.println("== الأعطال ==");
        {
            List<String> d = ObdProto.dtcs("43 02 01 33 04 20 00 00\r>");
            eq("عدد الأعطال", d.size(), 2);
            eq("أول عطل", d.get(0), "P0133");
            eq("تاني عطل", d.get(1), "P0420");
            eq("مفيش أعطال", ObdProto.dtcs("43 00\r>").size(), 0);
        }

        System.out.println();
        System.out.println(pass + " نجح · " + fail + " فشل");
        System.out.println("RESULT pass=" + pass + " fail=" + fail);
        if (fail > 0) System.exit(1);
    }
}

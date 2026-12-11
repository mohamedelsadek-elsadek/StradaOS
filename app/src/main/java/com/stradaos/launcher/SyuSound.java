package com.stradaos.launcher;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Binder;
import android.os.IBinder;
import android.os.Parcel;

/**
 * الصوت الحقيقي للشاشة: ناقل الشركة (FYT / com.syu.ms).
 *
 * ليه ده موجود: على الشاشات دي (UIS8581 / UIS7862) أندرويد بيعلن إن الصوت «ثابت» — الفوليوم
 * بيتطبق تحت الـHAL في أمبليفاير الشاشة، فـ adjustStreamVolume / setStreamVolume بيرجعوا من
 * غير ما يغيّروا حاجة (23/25 → 23). الصوت الفعلي موديول 4 (SOUND) في ناقل com.syu.ipc.
 *
 * C_VOL = 0 بالقيم الخاصة: -1 أعلى، -2 أوطى، -3 كتم، -4 فك الكتم، -5 تبديل الكتم،
 *                          -6 إظهار شريط الصوت بتاع الشاشة، -7 إخفاؤه
 * U_VOL = 2  بيوصل بالقيمة الحالية أول ما تسجل، وبعد كده مع كل تغيير.
 *
 * ملاحظة مهمة: رقم U_VOL ده مقياس الشاشة نفسها (أمبليفاير)، مش مقياس أندرويد 0..25.
 */
public class SyuSound {
    private static final String PKG = "com.syu.ms";
    private static final String ACTION = "com.syu.ms.toolkit";
    private static final String CLS = "com.syu.ms.app.ToolkitService";
    private static final String D_TOOLKIT = "com.syu.ipc.IRemoteToolkit";
    private static final String D_MODULE = "com.syu.ipc.IRemoteModule";

    private static final int MODULE_SOUND = 4;
    private static final int C_VOL = 0;
    private static final int U_VOL = 2;
    private static final int VOL_UP = -1, VOL_DOWN = -2, VOL_HIDE_UI = -7;
    /** بنسجل على أكواد الصوت القريبة كمان: عشان السجل الخام يورينا أي كود هو المستوى الحقيقي. */
    private static final int[] WATCH = {1, U_VOL, 3};

    /** آخر مستوى وصله من الشاشة، -1 = لسه ماعرفناهوش. */
    static volatile int level = -1;
    /** الناقل موجود ومربوط. */
    static volatile boolean ready;
    private static volatile IBinder sound;
    private static volatile boolean started;
    private static Context app;
    /** كام رسالة وصلت من الكولباك، وكام واحدة منها اتسجلت خام (أول كام واحدة بس). */
    private static volatile int cbCount;
    private static final int CB_LOG = 14;

    /** كولباك U_VOL: الشاشة بتنادي update() علينا مع كل تغيير. */
    private static final Binder CB = new Binder() {
        @Override
        public boolean onTransact(int code, Parcel d, Parcel r, int flags) {
            if (code != 1) return false;
            cbCount++;
            onUpdate(d);
            return true;
        }
    };

    /**
     * بنقرا الرسالة بطريقتين: مرة بافتراض إن اسم الواجهة مكتوب في أولها (زي أي AIDL عادي)،
     * ومرة بافتراض إنها أرقام صافية. اللي تطلع منها قيمة معقولة هي اللي بنمشي عليها.
     */
    private static void onUpdate(Parcel d) {
        for (int mode = 0; mode < 2; mode++) {
            try {
                d.setDataPosition(0);
                if (mode == 0) {
                    String tok = d.readString();
                    if (tok == null || !tok.startsWith("com.syu")) continue;
                }
                int c = d.readInt();
                int[] i = readInts(d);
                float[] f = readFloats(d);
                String[] s = readStrings(d);
                dump(c, i, f, s);
                if (c == U_VOL && i != null && i.length > 0) {
                    int v = i[i.length - 1];
                    if (v != level) Guard.log("barra: syu مستوى " + level + " → " + v);
                    level = v;
                }
                return;
            } catch (Throwable e) {
                if (mode == 1) Guard.log("barra: syu cb " + e);
            }
        }
    }

    private static int[] readInts(Parcel d) {
        try { return d.createIntArray(); } catch (Throwable e) { return null; }
    }

    private static float[] readFloats(Parcel d) {
        try { return d.createFloatArray(); } catch (Throwable e) { return null; }
    }

    private static String[] readStrings(Parcel d) {
        try { return d.createStringArray(); } catch (Throwable e) { return null; }
    }

    /** أول كام رسالة بنسجلها خام عشان نعرف شكل البيانات الحقيقي من سجلّ محمد. */
    private static void dump(int c, int[] i, float[] f, String[] s) {
        if (cbCount > CB_LOG) return;
        StringBuilder b = new StringBuilder("barra: syu cb#").append(cbCount).append(" code=").append(c);
        if (i != null) {
            b.append(" i=[");
            for (int k = 0; k < i.length && k < 8; k++) { if (k > 0) b.append(','); b.append(i[k]); }
            b.append(']');
        }
        if (f != null && f.length > 0) b.append(" f=").append(f.length);
        if (s != null && s.length > 0) b.append(" s=").append(s.length);
        Guard.log(b.toString());
    }

    private static final ServiceConnection CONN = new ServiceConnection() {
        public void onServiceConnected(ComponentName n, IBinder tk) {
            try {
                Parcel d = Parcel.obtain(), r = Parcel.obtain();
                d.writeInterfaceToken(D_TOOLKIT);
                d.writeInt(MODULE_SOUND);
                tk.transact(1, d, r, 0);           // getRemoteModule(4)
                if (r.dataSize() > 0) { try { r.readException(); } catch (Throwable ignored) { } }
                IBinder m = r.readStrongBinder();
                d.recycle(); r.recycle();
                if (m == null) { Guard.log("barra: syu موديول الصوت رجع فاضي"); return; }
                sound = m;
                ready = true;
                subscribe();                        // بنطلب القيمة الحالية
                Guard.log("barra: syu اتوصل · موديول 4 · level=" + level);
            } catch (Throwable e) {
                Guard.log("barra: syu " + e);
            }
        }

        public void onServiceDisconnected(ComponentName n) {
            ready = false; sound = null;
            Guard.log("barra: syu اتقطع");
        }
    };

    /**
     * التسجيل على أكواد الصوت: الشاشة بتبعت القيمة الحالية فورًا بعد التسجيل،
     * فبنستدعيها كمان بعد كل أمر صوت عشان نضمن قراءة جديدة مش قيمة قديمة.
     */
    private static void subscribe() {
        IBinder m = sound;
        if (m == null) return;
        for (int code : WATCH) {
            try {
                Parcel d = Parcel.obtain(), r = Parcel.obtain();
                d.writeInterfaceToken(D_MODULE);
                d.writeStrongBinder(CB);
                d.writeInt(code);
                d.writeInt(1);
                m.transact(3, d, r, 0);           // register(cb, code, 1)
                if (r.dataSize() > 0) { try { r.readException(); } catch (Throwable ignored) { } }
                d.recycle(); r.recycle();
            } catch (Throwable e) {
                Guard.log("barra: syu register " + code + " " + e);
            }
        }
    }

    /** بيبدأ الربط مرة واحدة بس؛ لو الشاشة مفيهاش الناقل بيسيب كل حاجة زي ما هي. */
    static void init(Context c) {
        if (c != null) app = c.getApplicationContext() != null ? c.getApplicationContext() : c;
        if (started || app == null) return;
        started = true;
        try {
            Intent i = new Intent(ACTION).setPackage(PKG);
            boolean ok = app.bindService(i, CONN, Context.BIND_AUTO_CREATE);
            if (!ok) {   // بعض النسخ بتسمي الأكشن غير كده: نجرب الصف الصريح
                Intent j = new Intent().setClassName(PKG, CLS);
                ok = app.bindService(j, CONN, Context.BIND_AUTO_CREATE);
            }
            Guard.log("barra: syu bind=" + ok);
        } catch (Throwable e) {
            Guard.log("barra: syu bind " + e);
        }
    }

    /** يبعت أمر صوت للناقل. false = الناقل مش موجود (نرجع لمسار أندرويد). */
    static boolean send(boolean up) {
        if (app != null) init(app);
        IBinder m = sound;
        if (m == null || !ready) return false;
        try {
            cmd(m, up ? VOL_UP : VOL_DOWN);
            cmd(m, VOL_HIDE_UI);   // من غير شريط الصوت بتاع الشاشة فوق شريطنا
            Guard.log("barra: syu صوت " + (up ? "↑" : "↓") + " · كان level=" + level);
            subscribe();           // بنطلب القراءة تاني بعد الأمر
            return true;
        } catch (Throwable e) {
            Guard.log("barra: syu cmd " + e);
            ready = false;
            return false;
        }
    }

    private static void cmd(IBinder m, int value) {
        Parcel d = Parcel.obtain(), r = Parcel.obtain();
        try {
            d.writeInterfaceToken(D_MODULE);
            d.writeInt(C_VOL);
            d.writeInt(1);            // int[]{ value }
            d.writeInt(value);
            d.writeInt(-1);           // float[] = null
            d.writeInt(-1);           // String[] = null
            m.transact(1, d, r, 0);
            if (r.dataSize() > 0) { try { r.readException(); } catch (Throwable ignored) { } }
        } catch (Throwable e) {
            throw new IllegalStateException("syu transact", e);
        } finally {
            d.recycle(); r.recycle();
        }
    }

    /** كام أقصى مستوى؟ مش معروف من الناقل، فبنستخدم 40 للتلوين بس. */
    static int maxGuess() { return 40; }
}

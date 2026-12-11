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
 * غير ما يغيّروا حاجة. ده بالظبط اللي السجل بيوريه: 23/25 → 23 مع كل الاحتياطات.
 * الصوت الفعلي موديول 4 (SOUND) في ناقل com.syu.ipc، والكتابة عليه مش محتاجة صلاحية.
 *
 * C_VOL = 0 بالقيم الخاصة: -1 أعلى، -2 أوطى، -3 كتم، -4 فك الكتم، -5 تبديل الكتم،
 *                          -6 إظهار شريط الصوت، -7 إخفاؤه
 * U_VOL = 2  بيوصل بالقيمة الحالية أول ما تسجل، وبعد كده مع كل تغيير.
 */
public class SyuSound {
    private static final String PKG = "com.syu.ms";
    private static final String ACTION = "com.syu.ms.toolkit";
    private static final String CLS = "com.syu.ms.app.ToolkitService";
    private static final String D_TOOLKIT = "com.syu.ipc.IRemoteToolkit";
    private static final String D_MODULE = "com.syu.ipc.IRemoteModule";
    private static final String D_CALLBACK = "com.syu.ipc.IModuleCallback";

    private static final int MODULE_SOUND = 4;
    private static final int C_VOL = 0;
    private static final int U_VOL = 2;
    private static final int VOL_UP = -1, VOL_DOWN = -2, VOL_HIDE_UI = -7;

    /** آخر مستوى وصله من الشاشة، -1 = لسه ماعرفناهوش. */
    static volatile int level = -1;
    /** الناقل موجود ومربوط. */
    static volatile boolean ready;
    private static volatile IBinder sound;
    private static volatile boolean started, bindTried;
    private static Context app;

    /** كولباك U_VOL: الشاشة بتنادي update() علينا مع كل تغيير. */
    private static final Binder CB = new Binder() {
        @Override
        public boolean onTransact(int code, Parcel d, Parcel r, int flags) {
            if (code != 1) return false;
            try {
                int c = readCode(d, true);
                int[] v = null;
                try { v = d.createIntArray(); } catch (Throwable ignored) { }
                if (c != U_VOL) {          // يمكن الواجهة مابعتتش اسم الواجهة: نعيد القراءة من الأول
                    d.setDataPosition(0);
                    c = readCode(d, false);
                    try { v = d.createIntArray(); } catch (Throwable ignored) { }
                }
                if (c == U_VOL && v != null && v.length > 0) level = v[0];
            } catch (Throwable e) {
                Guard.log("barra: syu callback " + e);
            }
            return true;
        }
    };

    /** يقرأ كود الرسالة، ومعاه اختياريًا اسم الواجهة اللي قبله. */
    private static int readCode(Parcel d, boolean withDescriptor) {
        if (withDescriptor) {
            int n = d.readInt();
            if (n < 0 || n > 200) throw new IllegalStateException("no token");
            d.setDataPosition(d.dataPosition() - 4);
            d.readString();
        }
        return d.readInt();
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
                // نسجل على U_VOL عشان نعرف المستوى الحالي (بيوصل فورًا بعد التسجيل)
                Parcel d2 = Parcel.obtain(), r2 = Parcel.obtain();
                d2.writeInterfaceToken(D_MODULE);
                d2.writeStrongBinder(CB);
                d2.writeInt(U_VOL);
                d2.writeInt(1);
                m.transact(3, d2, r2, 0);          // register(cb, U_VOL, 1)
                d2.recycle(); r2.recycle();
                ready = true;
                Guard.log("barra: syu اتوصل · موديول الصوت 4 · level=" + level);
            } catch (Throwable e) {
                Guard.log("barra: syu " + e);
            }
        }

        public void onServiceDisconnected(ComponentName n) {
            ready = false; sound = null;
            Guard.log("barra: syu اتقطع");
        }
    };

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
            bindTried = true;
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
            Guard.log("barra: syu صوت " + (up ? "↑" : "↓") + " · level=" + level);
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

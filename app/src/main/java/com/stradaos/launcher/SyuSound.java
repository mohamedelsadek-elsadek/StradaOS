package com.stradaos.launcher;

import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.database.ContentObserver;
import android.os.Binder;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Parcel;
import android.provider.Settings;

/**
 * الصوت الحقيقي للشاشة: ناقل الشركة (FYT / com.syu.ms) + مستوى الأمبليفاير من إعدادات النظام.
 *
 * ليه ده موجود: على الشاشات دي (UIS8581 / UIS7862) أندرويد بيعلن إن الصوت «ثابت» — الفوليوم
 * بيتطبق تحت الـHAL في أمبليفاير الشاشة، فـ adjustStreamVolume / setStreamVolume بيرجعوا من
 * غير ما يغيّروا حاجة (23/25 → 23). التغيير الفعلي موديول 4 (SOUND) في ناقل com.syu.ipc:
 * C_VOL = 0 بالقيم -1 أعلى، -2 أوطى، -7 إخفاء شريط الشاشة.
 *
 * والمستوى المقروء: الشاشة بتخزّن مستوى الأمبليفاير في Settings.System تحت
 * «volume_music_speaker» على مقياس 0..25 — ده اللي السجل أثبته (23). مفتاح «volume_music»
 * مفتاح قديم مش متزامن، فمش بنستخدمه.
 *
 * مفيش رقم مخترع: بنعرض الرقم بس لو شفناه بيتحرك فعلاً (أو بعد ما يتأكد إنه حيّ)،
 * ولو المفتاح ثابت بنعرض اتجاه بس (▲/▼).
 */
public class SyuSound {
    private static final String PKG = "com.syu.ms";
    private static final String ACTION = "com.syu.ms.toolkit";
    private static final String CLS = "com.syu.ms.app.ToolkitService";
    private static final String D_TOOLKIT = "com.syu.ipc.IRemoteToolkit";
    private static final String D_MODULE = "com.syu.ipc.IRemoteModule";

    private static final int MODULE_SOUND = 4;
    private static final int C_VOL = 0;
    private static final int VOL_UP = -1, VOL_DOWN = -2, VOL_HIDE_UI = -7;

    /** مفتاح مستوى الأمبليفاير على مقياس 0..25 (اتأكد من سجلّ محمد: 23). */
    private static final String KEY = "volume_music_speaker";
    static final int MAX = 25;

    /** آخر مستوى معروف، -1 = مش معروف. */
    static volatile int level = -1;
    /** المفتاح بيتحرك فعلاً — مش مجرد رقم ثابت. */
    private static volatile boolean live;
    private static volatile int sysLast = -1;
    /** الشريط بيسجله عشان يتابع الفوليووم بتاع زرار الشاشة نفسه. */
    static volatile Runnable onSysChange;

    static volatile boolean ready;
    private static volatile IBinder sound;
    private static volatile boolean started;
    private static Context app;

    static boolean isLive() { return live; }

    /** مستوى الأمبليفاير من إعدادات الشاشة، -1 لو المفتاح مش موجود. */
    static int readSys(Context c) {
        Context ctx = c != null ? c : app;
        if (ctx == null) return -1;
        try { return Settings.System.getInt(ctx.getContentResolver(), KEY, -1); } catch (Throwable e) { return -1; }
    }

    static void markLive() { live = true; }

    /** متابعة المفتاح: لو الشاشة نفسها (الزرار أو الدركسيون) غيّرت الصوت، الشريط يعرف. */
    private static void watchSys(final Context c) {
        try {
            ContentResolver cr = c.getContentResolver();
            cr.registerContentObserver(Settings.System.getUriFor(KEY), true,
                new ContentObserver(new Handler(Looper.getMainLooper())) {
                    @Override public void onChange(boolean self) {
                        int v = readSys(c);
                        if (v >= 0 && v != sysLast) {
                            sysLast = v; live = true; level = v;
                            Runnable r = onSysChange;
                            if (r != null) r.run();
                        }
                    }
                });
        } catch (Throwable e) {
            Guard.log("barra: sys watch " + e);
        }
    }

    // ───────────── ناقل الصوت (اللي بغيّر الصوت فعلاً) ─────────────

    private static final Binder CB = new Binder() {
        @Override
        public boolean onTransact(int code, Parcel d, Parcel r, int flags) {
            if (code != 1) return false;
            try {                       // أي رد من الشاشة بيتجاهل بهدوء: مش مصدر المستوى عندنا
                d.setDataPosition(0);
            } catch (Throwable ignored) { }
            return true;
        }
    };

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
                Guard.log("barra: syu 4 موجود · الوصل");
            } catch (Throwable e) {
                Guard.log("barra: syu " + e);
            }
        }

        public void onServiceDisconnected(ComponentName n) {
            ready = false; sound = null;
            Guard.log("barra: syu اتقطع");
        }
    };

    /** بيبدأ الربط والمتابعة مرة واحدة بس. */
    static void init(Context c) {
        if (c != null) app = c.getApplicationContext() != null ? c.getApplicationContext() : c;
        if (started || app == null) return;
        started = true;
        sysLast = readSys(app);
        level = sysLast;
        watchSys(app);
        try {
            Intent i = new Intent(ACTION).setPackage(PKG);
            boolean ok = app.bindService(i, CONN, Context.BIND_AUTO_CREATE);
            if (!ok) {   // بعض النسخ بتسمي الأكشن غير كده: نجرب الصف الصريح
                Intent j = new Intent().setClassName(PKG, CLS);
                ok = app.bindService(j, CONN, Context.BIND_AUTO_CREATE);
            }
            Guard.log("barra: syu bind=" + ok + " · sys=" + sysLast);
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
            Guard.log("barra: syu صوت " + (up ? "↑" : "↓"));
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
}

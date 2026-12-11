package com.stradaos.launcher;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.IBinder;
import android.os.Parcel;

/**
 * الصوت الحقيقي للشاشة: ناقل الشركة (FYT / com.syu.ms).
 *
 * ليه ده موجود: على الشاشات دي (UIS8581 / UIS7862) أندرويد بيعلن إن الصوت «ثابت» — الفوليوم
 * بيتطبق تحت الـHAL في أمبليفاير الشاشة، فـ adjustStreamVolume / setStreamVolume بيرجعوا من
 * غير ما يغيّروا حاجة (23/25 → 23). التغيير الفعلي موديول 4 (SOUND) في ناقل com.syu.ipc:
 * C_VOL = 0 بالقيم -1 أعلى، -2 أوطى، -6 إظهار شريط الصوت بتاع الشاشة، -7 إخفاؤه.
 *
 * المستوى: الشاشة مابتوريش مستوى الأمبليفاير لأي تطبيق — لا دفعة على الناقل ولا استعلام،
 * ومفتاح Settings «volume_music_speaker» ثابت ومابيتحركش مع الناقل (اتجرب 108). فالرقم
 * اللي بيظهر هو شريط الشاشة نفسها: بنبعت الأمر وبنطلب منها تعرض شريطها (-6)، ومابنخفيهوش.
 */
public class SyuSound {
    private static final String PKG = "com.syu.ms";
    private static final String ACTION = "com.syu.ms.toolkit";
    private static final String CLS = "com.syu.ms.app.ToolkitService";
    private static final String D_TOOLKIT = "com.syu.ipc.IRemoteToolkit";
    private static final String D_MODULE = "com.syu.ipc.IRemoteModule";

    private static final int MODULE_SOUND = 4;
    private static final int C_VOL = 0;
    private static final int VOL_UP = -1, VOL_DOWN = -2, VOL_SHOW_UI = -6;

    static volatile boolean ready;
    private static volatile IBinder sound;
    private static volatile boolean started;
    private static Context app;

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

    /**
     * يبعت أمر صوت للناقل ويطلب من الشاشة تعرض شريطها هي (مصدر المستوى الوحيد على الجهاز ده).
     * false = الناقل مش موجود (نرجع لمسار أندرويد).
     */
    static boolean send(boolean up) {
        if (app != null) init(app);
        IBinder m = sound;
        if (m == null || !ready) return false;
        try {
            cmd(m, up ? VOL_UP : VOL_DOWN);
            cmd(m, VOL_SHOW_UI);   // شريط الشاشة: هو اللي بيوري المستوى الحقيقي
            Guard.log("barra: syu صوت " + (up ? "↑" : "↓") + " · شريط الشاشة");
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

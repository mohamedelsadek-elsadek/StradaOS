package com.stradaos.launcher;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.media.AudioManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;

import java.io.InputStream;

/**
 * Elsadek Car: شريط التحكم العائم.
 *
 * زراير الشاشة اللي تحت (HOME / PHONE / NAVI / RADIO) ميتة في عربيته، فبدالها شريط صغير بيفضل فوق أي تطبيق
 * مفتوح: صوت أعلى، وقف/تشغيل اللي شغال (فيديو أو صوت)، وصوت أوطى. الصوت بيغيّر ستريم الميديا نفسه،
 * والوقف/التشغيل بيبعت KEYCODE_MEDIA_PLAY_PAUSE عشان يوقف أي حاجة شغالة (يوتيوب، أنغامي، الراديو…).
 *
 * الشريط بيتسحب بالإصبع وبيفضل في مكانه، وبيتعلى لوحده فوق شريط التطبيقات في شاشة العربية عشان ميتغطّاش.
 */
public class QuickBar extends Service {
    static final String P = "launcher";
    static final String CH = "elsadek_bar";
    static final int NOTIF_ID = 79;

    static volatile QuickBar inst;
    static volatile boolean homeFront;   // شاشة العربية قدام
    static volatile int homeDockPx;      // أعلى شريط التطبيقات في شاشة العربية (بالبكسل)

    private final Handler h = new Handler(Looper.getMainLooper());
    private WindowManager wm;
    private LinearLayout bar;
    private ImageView playIc;
    private WindowManager.LayoutParams lp;
    private float d = 1f;                // densidad
    private int baseX = -1, baseY = -1;  // مكان الشريط اللي اختاره هو (بالبكسل)
    private boolean dragging;
    private float downRawX, downRawY;
    private int dragX, dragY;
    private Runnable repeat;
    private boolean didRepeat;
    private boolean showing;
    private int padPx, gapPx, btnW, btnH, iconPx, barW;   // medidas del شريط (بالبكسل، نسبة من عرض الشاشة)

    // ───────────────────────── تشغيل وإيقاف ─────────────────────────

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences(P, 0); }

    /** الشريط شغال؟ (افتراضيًا في نسخة Elsadek بس) */
    static boolean enabled(Context c) {
        try { return prefs(c).getBoolean("qbar_on", c.getResources().getBoolean(R.bool.extras_on)); }
        catch (Throwable e) { return false; }
    }

    /** صلاحية «العرض فوق التطبيقات» */
    static boolean allowed(Context c) {
        if (Build.VERSION.SDK_INT < 23) return true;
        try { return Settings.canDrawOverlays(c); } catch (Throwable e) { return false; }
    }

    static void refresh(Context c) {
        try {
            if (enabled(c) && allowed(c)) start(c); else stop(c);
        } catch (Throwable e) { Guard.log("barra: " + e); }
    }

    static void start(Context c) {
        try {
            Intent i = new Intent(c, QuickBar.class);
            if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i); else c.startService(i);
        } catch (Throwable e) { Guard.log("barra arranque: " + e); }
    }

    static void stop(Context c) {
        try { c.stopService(new Intent(c, QuickBar.class)); } catch (Throwable ignored) { }
    }

    /** شاشة العربية قدام: الشريط بيتعلى فوق شريط التطبيقات. */
    static void setHomeFront(boolean front, int dockPx) {
        homeFront = front;
        homeDockPx = dockPx;
        final QuickBar q = inst;
        if (q != null) q.h.post(new Runnable() { public void run() { q.place(); } });
    }

    @Override
    public void onCreate() {
        super.onCreate();
        inst = this;
        d = getResources().getDisplayMetrics().density;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        try {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CH) == null)
                nm.createNotificationChannel(new NotificationChannel(CH, "شريط التحكم", NotificationManager.IMPORTANCE_MIN));
            PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, Main.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0));
            Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, CH) : new Notification.Builder(this);
            b.setSmallIcon(android.R.drawable.ic_media_play)
                .setContentTitle(getString(R.string.brand))
                .setContentText("شريط التحكم: صوت ووقف فوق أي تطبيق")
                .setContentIntent(open).setOngoing(true);
            if (Build.VERSION.SDK_INT >= 16) b.setPriority(Notification.PRIORITY_MIN);
            startForeground(NOTIF_ID, b.build());
        } catch (Throwable e) { Guard.log("barra: notificación " + e); }

        if (!allowed(this) || !enabled(this)) { stopSelf(); return START_NOT_STICKY; }
        show();
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        hide();
        if (inst == this) inst = null;
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }

    @Override
    public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        d = getResources().getDisplayMetrics().density;
        h.post(new Runnable() { public void run() { if (bar != null) { build(); } } });
    }

    // ───────────────────────── الشريط ─────────────────────────

    private void show() {
        if (showing) return;
        try {
            wm = (WindowManager) getSystemService(WINDOW_SERVICE);
            build();
            showing = true;
            h.post(tick);   // أيقونة التشغيل/الوقف تتبع اللي شغال فعلاً
        } catch (Throwable e) { Guard.log("barra: mostrar " + e); }
    }

    private void hide() {
        showing = false;
        h.removeCallbacks(tick);
        h.removeCallbacks(repeat);
        repeat = null;
        if (bar != null && wm != null) { try { wm.removeView(bar); } catch (Throwable ignored) { } }
        bar = null;
    }

    private final Runnable tick = new Runnable() {
        public void run() {
            if (!showing) return;
            updatePlayIcon();
            h.postDelayed(this, 2000);
        }
    };

    private void updatePlayIcon() {
        if (playIc == null) return;
        boolean on;
        try { on = ((AudioManager) getSystemService(AUDIO_SERVICE)).isMusicActive(); } catch (Throwable e) { on = false; }
        playIc.setImageBitmap(asset(on ? "ic/pause.png" : "ic/play_arrow.png"));
    }

    private int accent() {
        try { return prefs(this).getInt("accent", 0xFFFE3211); } catch (Throwable e) { return 0xFFFE3211; }
    }

    private void build() {
        if (bar != null && wm != null) { try { wm.removeView(bar); } catch (Throwable ignored) { } }
        medir();
        bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(24 * d);
        bg.setColor(0xE61A1D22);                      // أسود شفاف شوية: تشوف اللي وراه
        bg.setStroke(Math.max(1, (int) d), 0x33FFFFFF);
        bar.setBackground(bg);
        bar.setPadding(padPx, padPx, padPx, padPx);
        if (Build.VERSION.SDK_INT >= 21) bar.setElevation(8 * d);

        // من الشمال لليمين: أوطى، وقف/تشغيل، أعلى — في الاتجاه العربي الأعلى على اليمين (أول حاجة العين)
        bar.addView(button("ic/volume_down.png", 0x26FFFFFF, new Runnable() { public void run() { volume(false); } }, true));
        bar.addView(gap());
        bar.addView(playButton());
        bar.addView(gap());
        bar.addView(button("ic/volume_up.png", 0x26FFFFFF, new Runnable() { public void run() { volume(true); } }, true));

        int type = Build.VERSION.SDK_INT >= 26 ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;
        lp = new WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            type, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.LEFT;
        loadPos();
        lp.x = baseX;
        lp.y = baseY;
        try { wm.addView(bar, lp); } catch (Throwable e) { Guard.log("barra: añadir " + e); showing = false; return; }
        bar.post(new Runnable() { public void run() { if (bar != null && baseX < 0) { baseX = lp.x; baseY = lp.y; place(); } } });
    }

    /** medidas del شريط: نسبة من عرض الشاشة، عشان تبقى كبيرة وواضحة على أي مقاس شاشة */
    private void medir() {
        int sw = getResources().getDisplayMetrics().widthPixels;
        barW = Math.max((int) (250 * d), Math.min((int) (360 * d), (int) (sw * 0.30f)));
        padPx = Math.max((int) (6 * d), (int) (barW * 0.035f));
        gapPx = Math.max((int) (5 * d), (int) (barW * 0.028f));
        btnW = (barW - padPx * 2 - gapPx * 2) / 3;
        btnH = (int) (btnW * 0.80f);
        iconPx = (int) (btnW * 0.50f);
    }

    private View gap() {
        View v = new View(this);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(gapPx, 1);
        v.setLayoutParams(p);
        return v;
    }

    private View button(String icon, int color, final Runnable action, final boolean hold) {
        FrameLayout f = new FrameLayout(this);
        f.setBackground(bg(color));
        ImageView iv = new ImageView(this);
        iv.setImageBitmap(asset(icon));
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(iconPx, iconPx);
        ilp.gravity = Gravity.CENTER;
        f.addView(iv, ilp);
        f.setLayoutParams(new LinearLayout.LayoutParams(btnW, btnH));
        drag(f, action, hold);
        return f;
    }

    private View playButton() {
        FrameLayout f = new FrameLayout(this);
        f.setBackground(bg(accent()));
        playIc = new ImageView(this);
        playIc.setImageBitmap(asset("ic/pause.png"));
        playIc.setScaleType(ImageView.ScaleType.FIT_CENTER);
        FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(iconPx, iconPx);
        ilp.gravity = Gravity.CENTER;
        f.addView(playIc, ilp);
        f.setLayoutParams(new LinearLayout.LayoutParams(btnW, btnH));
        drag(f, new Runnable() { public void run() { playPause(); } }, false);
        return f;
    }

    private StateListDrawable bg(int color) {
        GradientDrawable n = new GradientDrawable();
        n.setCornerRadius(17 * d);
        n.setColor(color);
        GradientDrawable p = new GradientDrawable();
        p.setCornerRadius(17 * d);
        p.setColor(mezcla(color, Color.WHITE, 0.35f));
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_pressed}, p);
        s.addState(new int[]{}, n);
        return s;
    }

    private static int mezcla(int a, int b, float t) {
        int ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF, aa = (a >>> 24) & 0xFF;
        int br = (b >> 16) & 0xFF, bg2 = (b >> 8) & 0xFF, bb = b & 0xFF;
        int r = (int) (ar + (br - ar) * t), g = (int) (ag + (bg2 - ag) * t), bl = (int) (ab + (bb - ab) * t);
        return (aa << 24) | (r << 16) | (g << 8) | bl;
    }

    private Bitmap asset(String path) {
        try {
            InputStream in = getAssets().open(path);
            Bitmap b = BitmapFactory.decodeStream(in);
            in.close();
            if (b != null) return b;
        } catch (Throwable ignored) { }
        return Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888);
    }

    // ───────────────────────── سحب الشريط ─────────────────────────

    private void drag(View v, final Runnable action, final boolean hold) {
        v.setOnTouchListener(new View.OnTouchListener() {
            public boolean onTouch(View view, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        dragging = false;
                        didRepeat = false;
                        downRawX = e.getRawX();
                        downRawY = e.getRawY();
                        dragX = lp.x;
                        dragY = lp.y;
                        view.setPressed(true);
                        if (hold) {
                            cancelRepeat();
                            repeat = new Runnable() {
                                public void run() {
                                    if (dragging) return;
                                    didRepeat = true;
                                    action.run();
                                    repeat = this;
                                    h.postDelayed(this, 170);
                                }
                            };
                            h.postDelayed(repeat, 420);   // ضغطة طويلة: يفضل يعلّي/يوطّي
                        }
                        return true;
                    case MotionEvent.ACTION_MOVE: {
                        float dx = e.getRawX() - downRawX, dy = e.getRawY() - downRawY;
                        if (!dragging && Math.abs(dx) + Math.abs(dy) > 12 * d) {
                            dragging = true;
                            cancelRepeat();
                            view.setPressed(false);
                        }
                        if (dragging) {
                            lp.x = dragX + (int) dx;
                            lp.y = dragY + (int) dy;
                            try { wm.updateViewLayout(bar, lp); } catch (Throwable ignored) { }
                        }
                        return true;
                    }
                    case MotionEvent.ACTION_UP:
                        cancelRepeat();
                        view.setPressed(false);
                        if (dragging) {
                            baseX = lp.x;
                            baseY = lp.y;
                            savePos();
                            clamp();
                        } else if (!didRepeat) {
                            action.run();
                        }
                        return true;
                    case MotionEvent.ACTION_CANCEL:
                        cancelRepeat();
                        view.setPressed(false);
                        if (dragging) { baseX = lp.x; baseY = lp.y; savePos(); clamp(); }
                        return true;
                }
                return false;
            }
        });
    }

    private void cancelRepeat() {
        if (repeat != null) { h.removeCallbacks(repeat); repeat = null; }
    }

    // ───────────────────────── مكان الشريط ─────────────────────────

    private void loadPos() {
        SharedPreferences p = prefs(this);
        int w = getResources().getDisplayMetrics().widthPixels;
        int hh = getResources().getDisplayMetrics().heightPixels;
        medir();
        int barH = btnH + padPx * 2;
        baseX = p.getInt("qbar_x", -1);
        baseY = p.getInt("qbar_y", -1);
        if (baseX < 0) baseX = Math.max(0, (w - barW) / 2);
        if (baseY < 0) baseY = Math.max(0, hh - barH - (int) (14 * d));
    }

    private void savePos() {
        prefs(this).edit().putInt("qbar_x", baseX).putInt("qbar_y", baseY).apply();
    }

    /** يحدّد المكان النهائي: مكانه المختار، ومتى تكون شاشة العربية قدام بيتعلى فوق شريط التطبيقات. */
    private void place() {
        if (bar == null || lp == null) return;
        int barH = bar.getHeight() > 0 ? bar.getHeight() : btnH + padPx * 2;
        int y = baseY;
        if (homeFront && homeDockPx > 0) {
            int maxY = homeDockPx - barH - (int) (8 * d);
            if (y > maxY) y = Math.max((int) (8 * d), maxY);
        }
        lp.x = baseX;
        lp.y = y;
        try { wm.updateViewLayout(bar, lp); } catch (Throwable ignored) { }
    }

    /** بعد سحب أو تغيّر حجم الشاشة: ما يخرجش بره الشاشة. */
    private void clamp() {
        if (bar == null || lp == null) return;
        int w = getResources().getDisplayMetrics().widthPixels;
        int hh = getResources().getDisplayMetrics().heightPixels;
        int barW = bar.getWidth() > 0 ? bar.getWidth() : this.barW;
        int barH = bar.getHeight() > 0 ? bar.getHeight() : btnH + padPx * 2;
        if (baseX < 0) baseX = 0;
        if (baseY < 0) baseY = 0;
        if (baseX + barW > w) baseX = Math.max(0, w - barW);
        if (baseY + barH > hh) baseY = Math.max(0, hh - barH);
        place();
    }

    // ───────────────────────── الصوت والوقف ─────────────────────────

    private void volume(boolean up) {
        try {
            AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
            int dir = up ? AudioManager.ADJUST_RAISE : AudioManager.ADJUST_LOWER;
            am.adjustStreamVolume(AudioManager.STREAM_MUSIC, dir, AudioManager.FLAG_SHOW_UI);
        } catch (Throwable e) { Guard.log("barra: volumen " + e); }
    }

    /** وقف/تشغيل اللي شغال: نفس مفتاح الميديا، فيوقف يوتيوب أو أنغامي أو الراديو. */
    private void playPause() {
        long t = SystemClock.uptimeMillis();
        KeyEvent down = new KeyEvent(t, t, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, 0);
        KeyEvent up = new KeyEvent(t, t, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, 0);
        try {
            AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
            java.lang.reflect.Method m = AudioManager.class.getMethod("dispatchMediaKeyEvent", KeyEvent.class);
            m.invoke(am, down);
            m.invoke(am, up);
        } catch (Throwable e) {
            try {
                Intent i1 = new Intent(Intent.ACTION_MEDIA_BUTTON);
                i1.putExtra(Intent.EXTRA_KEY_EVENT, down);
                sendOrderedBroadcast(i1, null);
                Intent i2 = new Intent(Intent.ACTION_MEDIA_BUTTON);
                i2.putExtra(Intent.EXTRA_KEY_EVENT, up);
                sendOrderedBroadcast(i2, null);
            } catch (Throwable e2) { Guard.log("barra: play " + e2); }
        }
        h.postDelayed(new Runnable() { public void run() { updatePlayIcon(); } }, 600);
    }
}

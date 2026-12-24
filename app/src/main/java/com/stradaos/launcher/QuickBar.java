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
import android.widget.TextView;
import android.widget.Toast;

import java.io.InputStream;

/**
 * Elsadek Car: شريط التحكم العائم.
 *
 * زراير الشاشة اللي تحت (HOME / PHONE / NAVI / RADIO) ميتة في عربيته، فبدالها شريط صغير بيفضل فوق أي تطبيق
 * مفتوح. الصف الكبير: رجوع، صوت أوطى، وقف/تشغيل اللي شغال، صوت أعلى، وزرار صغير يفتح الصف التاني.
 * الصف التاني: اللي قبله، اللي بعده، سطوع أوطى، سطوع أعلى، وشاشة سودا (أول لمسة ترجّعها).
 *
 * الصوت بيغيّر ستريم الميديا نفسه، والوقف/اللي بعده/اللي قبله بيتبعتوا كأزرار ميديا (KEYCODE_MEDIA_*)
 * عشان يوقفوا أي حاجة شغالة (يوتيوب، أنغامي، الراديو…). الرجوع محتاج خدمة المفاتيح (FrameKeys) شغالة.
 * الشريط بيتسحب بالإصبع وبيفضل في مكانه، وبيتعلى لوحده فوق شريط التطبيقات وهو في شاشة العربية.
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
    private LinearLayout bar, rowMain, rowMore;
    private ImageView playIc;
    private WindowManager.LayoutParams lp;
    static volatile boolean blackFront;                   // الشاشة السودا قدام دلوقتي
    // 2.23.0.121 (Mohamed): franja del clima junto a los botones de volumen (antes iba dentro del mapa)
    static volatile String wxTemp = "", wxDesc = "";
    private LinearLayout wxChip;
    private TextView wxTv;

    /** El clima que trae Main (temperatura y estado del cielo) para la franja del bar. */
    static void setWeather(final String temp, final String desc) {
        final String t = temp == null ? "" : temp, d = desc == null ? "" : desc;
        if (t.equals(wxTemp) && d.equals(wxDesc)) return;
        wxTemp = t; wxDesc = d;
        final QuickBar q = inst;
        if (q != null) q.h.post(new Runnable() { public void run() { q.updateWeather(); } });
    }
    /** 2.23.0.113 (Mohamed): el teclado esta abierto, el bar se aparta para no tapar su ultima fila. */
    static volatile boolean typing;
    private float d = 1f;                                 // densidad
    private int baseX = -1, baseY = -1;                   // مكان الشريط اللي اختاره هو (بالبكسل)
    private boolean dragging;
    private float downRawX, downRawY;
    private int dragX, dragY;
    private Runnable repeat;
    private boolean didRepeat;
    private boolean showing;
    private boolean more;                                 // الصف التاني ظاهر؟
    private boolean backAsked;                            // فتحنا إعدادات الوصول مرة واحدة
    private boolean destroyed;
    private int padPx, gapPx, unit, bigH, medW, medH, iconBig, iconMed, barW;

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

    /** صلاحية «تعديل إعدادات النظام» (زراير السطوع) */
    static boolean canWrite(Context c) {
        if (Build.VERSION.SDK_INT < 23) return true;
        try { return Settings.System.canWrite(c); } catch (Throwable e) { return false; }
    }

    /** Oculta (o devuelve) el bar mientras el teclado esta abierto. */
    static volatile long typingAt;
    static void setTyping(final boolean on) {
        android.util.Log.i("ElsadekBar", "typing=" + on);
        long ahora = android.os.SystemClock.elapsedRealtime();
        if (on) typingAt = ahora;
        else if (ahora - typingAt < 1500) return;   // el teclado se está abriendo: no reaparecer todavía
        typing = on;
        final QuickBar q = inst;
        if (q == null) return;
        q.h.post(new Runnable() { public void run() {
            if (on) q.hide(); else if (enabled(q) && allowed(q)) q.show();
        } });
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

    /** الشاشة السودا من بره (اختبارات/اختصارات) */
    static void blackNow() {
        final QuickBar q = inst;
        if (q != null) q.h.post(new Runnable() { public void run() { q.blackout(); } });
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
        inst = this;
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
                .setContentText("شريط التحكم: صوت، رجوع ووقف فوق أي تطبيق")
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
        if (inst == this) inst = null;
        destroyed = true;
        hideBlack();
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
        android.util.Log.i("ElsadekBar", "show showing=" + showing + " typing=" + typing);
        if (showing || blackFront || typing) return;
        try {
            wm = (WindowManager) getSystemService(WINDOW_SERVICE);
            build();
            showing = true;
            h.post(tick);   // أيقونة التشغيل/الوقف تتبع اللي شغال فعلاً
        } catch (Throwable e) { Guard.log("barra: mostrar " + e); }
    }

    private void hide() {
        android.util.Log.i("ElsadekBar", "hide");
        showing = false;
        h.removeCallbacks(tick);
        cancelRepeat();
        if (bar != null && wm != null) { try { wm.removeView(bar); } catch (Throwable ignored) { } }
        bar = null;
    }

    private final Runnable tick = new Runnable() {
        public void run() {
            if (!showing) return;
            updatePlayIcon();
            updateWeather();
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

    /** medidas: نسبة من عرض الشاشة، عشان تبقى كبيرة وواضحة على أي مقاس */
    private void medir() {
        // دوك ثابت تحت: بعرض الشاشة (بهامش 12 من الجنب) وارتفاع 56
        int sw = getResources().getDisplayMetrics().widthPixels;
        barW = sw - (int) (24 * d);
        padPx = (int) (5 * d);
        gapPx = (int) (12 * d);
        bigH = (int) (46 * d);
        unit = (int) (58 * d);
        medW = unit;
        medH = (int) (28 * d);
        iconBig = (int) (22 * d);
        iconMed = (int) (15 * d);
    }

    private void build() {
        if (bar != null && wm != null) { try { wm.removeView(bar); } catch (Throwable ignored) { } }
        medir();
        bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(24 * d);
        bg.setColor(0xE61A1D22);                      // أسود شفاف شوية: تشوف اللي وراه
        bg.setStroke(Math.max(1, (int) d), 0x33FFFFFF);
        bar.setBackground(bg);
        bar.setGravity(Gravity.CENTER_HORIZONTAL);
        bar.setPadding(padPx, padPx, padPx, padPx);
        if (Build.VERSION.SDK_INT >= 21) bar.setElevation(8 * d);

        // الصف التاني (يتفتح بالزرار الصغير): اللي قبله، اللي بعده، سطوع أوطى، سطوع أعلى، شاشة سودا
        rowMore = new LinearLayout(this);
        rowMore.setOrientation(LinearLayout.HORIZONTAL);
        rowMore.addView(small("ic/skip_previous.png", new Runnable() { public void run() { mediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS); } }));
        rowMore.addView(gap());
        rowMore.addView(small("ic/skip_next.png", new Runnable() { public void run() { mediaKey(KeyEvent.KEYCODE_MEDIA_NEXT); } }));
        rowMore.addView(gap());
        rowMore.addView(small("ic/brightness_down.png", new Runnable() { public void run() { brightness(-25); } }));
        rowMore.addView(gap());
        rowMore.addView(small("ic/brightness_up.png", new Runnable() { public void run() { brightness(25); } }));
        rowMore.addView(gap());
        rowMore.addView(small("ic/dark_mode.png", new Runnable() { public void run() { blackout(); } }));
        rowMore.setVisibility(more ? View.VISIBLE : View.GONE);
        bar.addView(rowMore, new LinearLayout.LayoutParams(-2, -2));

        // الصف الكبير: رجوع، صوت أوطى، وقف/تشغيل، صوت أعلى، وزرار الصف التاني
        SyuSound.init(this);
        rowMain = new LinearLayout(this);
        rowMain.setOrientation(LinearLayout.HORIZONTAL);
        rowMain.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(-1, -2);
        mp.topMargin = more ? gapPx : 0;
        // فرانچة الطقس: أيقونة + «22° صافي»، أول الصف جنب زراير الصوت. تدوس عليها تفتح تفاصيل الطقس.
        wxChip = new LinearLayout(this);
        wxChip.setOrientation(LinearLayout.HORIZONTAL);
        wxChip.setGravity(Gravity.CENTER_VERTICAL);
        wxChip.setBackground(bg(0x1AFFFFFF));
        wxChip.setPadding((int) (9 * d), 0, (int) (11 * d), 0);
        ImageView wxIc = new ImageView(this);
        wxIc.setImageBitmap(asset("ic/cloud.png"));
        wxChip.addView(wxIc, new LinearLayout.LayoutParams(iconBig, iconBig));
        wxTv = new TextView(this);
        wxTv.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, 14 * d);
        wxTv.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.BOLD));
        wxTv.setTextColor(0xFFFFFFFF);
        wxTv.setPadding((int) (7 * d), 0, 0, 0);
        wxTv.setSingleLine(true);
        wxChip.addView(wxTv);
        wxChip.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { openWeather(); } });
        rowMain.addView(wxChip, new LinearLayout.LayoutParams(-2, bigH));
        rowMain.addView(spacer());
        rowMain.addView(big("ic/arrow_back.png", 0x26FFFFFF, new Runnable() { public void run() { back(); } }, false, 1.00f));
        rowMain.addView(gap());
        rowMain.addView(volumeButton("ic/volume_down.png", 0xFF2572C2, new Runnable() { public void run() { volume(false); } }));
        // رقم الصوت بيظهر هنا جنب زرار الوطّي (بدل التوست) وبيختفي لوحده
        volTv = new TextView(this);
        volTv.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, 15 * d);
        volTv.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.BOLD));
        volTv.setGravity(Gravity.CENTER);
        volTv.setTextColor(0xFF3DDC84);
        volTv.setBackground(bg(0x1AFFFFFF));
        LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams((int) (34 * d), bigH);
        rowMain.addView(volTv, vlp);
        rowMain.addView(gap());
        rowMain.addView(playButton());
        rowMain.addView(gap());
        rowMain.addView(volumeButton("ic/volume_up.png", 0xFF078878, new Runnable() { public void run() { volume(true); } }));
        rowMain.addView(gap());
        rowMain.addView(big(more ? "ic/expand_more.png" : "ic/expand_less.png", 0x14FFFFFF, new Runnable() { public void run() { toggleMore(); } }, false, 0.42f));
        rowMain.addView(spacer());
        bar.addView(rowMain, mp);
        updateWeather();

        int type = Build.VERSION.SDK_INT >= 26 ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;
        lp = new WindowManager.LayoutParams(barW, WindowManager.LayoutParams.WRAP_CONTENT,
            type, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT);
        // 2.23.0.126: la ventana pide los insets del teclado; si el IME aparece, el bar se aparta solo.
        if (Build.VERSION.SDK_INT >= 30) {
            try { lp.setFitInsetsTypes(android.view.WindowInsets.Type.ime()); } catch (Throwable ignored) { }
        }
        lp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        lp.x = 0;
        lp.y = (int) (12 * d);
        try { wm.addView(bar, lp); } catch (Throwable e) { Guard.log("barra: añadir " + e); showing = false; return; }
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                bar.setOnApplyWindowInsetsListener(new android.view.View.OnApplyWindowInsetsListener() {
                    public android.view.WindowInsets onApplyWindowInsets(android.view.View v, android.view.WindowInsets in) {
                        boolean on = false;
                        try { on = in.isVisible(android.view.WindowInsets.Type.ime()); } catch (Throwable ignored) { }
                        if (on != typing) { android.util.Log.i("ElsadekBar", "insets ime=" + on); setTyping(on); }
                        return in;
                    }
                });
            } catch (Throwable ignored) { }
        }
        bar.post(new Runnable() { public void run() {
            if (bar == null) return;
            if (baseX < 0) { baseX = lp.x; baseY = lp.y; }
            place();   // بعد ما الشريط ياخد مقاسه الحقيقي (فوق شريط التطبيقات في شاشة العربية)
        }});
    }

    /** 2.23.0.121: texto de la franja del clima; sin clima cargado se esconde la franja. */
    private void updateWeather() {
        if (wxChip == null || wxTv == null) return;
        final String t = wxTemp, d = wxDesc;
        if (t.length() == 0) { wxChip.setVisibility(View.GONE); return; }
        wxChip.setVisibility(View.VISIBLE);
        wxTv.setText(d.length() == 0 ? t : t + "  " + d);
    }

    /** Toque en la franja: abre la pantalla del clima de la app. */
    private void openWeather() {
        try {
            startActivity(new Intent(this, Main.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra("key_action", "clima"));
        } catch (Throwable e) { Guard.log("barra: clima " + e); }
    }

    /** Hace hueco: empuja los botones al centro aunque la franja del clima ocupe un lado. */
    private View spacer() {
        View v = new View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1f));
        return v;
    }

    private View gap() {
        View v = new View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams(gapPx, 1));
        return v;
    }

    private View big(String icon, int color, final Runnable action, final boolean hold, float peso) {
        FrameLayout f = new FrameLayout(this);
        f.setBackground(bg(color));
        ImageView iv = new ImageView(this);
        iv.setImageBitmap(asset(icon));
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(iconBig, iconBig);
        ilp.gravity = Gravity.CENTER;
        f.addView(iv, ilp);
        f.setLayoutParams(new LinearLayout.LayoutParams((int) (unit * peso), bigH));
        drag(f, action, hold);
        return f;
    }

    private View volumeButton(String icon, int color, Runnable action) {
        FrameLayout f = (FrameLayout) big(icon, color, action, true, 1.00f);
        // Keep the 58dp width, add 10dp vertically. Same click, long-press and MCU path.
        f.getLayoutParams().height = volumeH();
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_pressed}, volumeSurface(color, true));
        states.addState(new int[]{}, volumeSurface(color, false));
        f.setBackground(states);
        return f;
    }

    private int volumeH() { return bigH + (int) (10 * d); }

    private android.graphics.drawable.Drawable volumeSurface(int color, boolean pressed) {
        float radius = 13 * d;
        int depth = Math.max(1, (int) ((pressed ? 2 : 5) * d));
        GradientDrawable bevel = new GradientDrawable();
        bevel.setColor(mezcla(color, Color.BLACK, 0.68f));
        bevel.setCornerRadius(radius);
        int face = pressed ? mezcla(color, Color.BLACK, 0.12f) : color;
        GradientDrawable cap = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            new int[]{mezcla(face, Color.WHITE, 0.29f), face, mezcla(face, Color.BLACK, 0.24f)});
        cap.setCornerRadius(radius);
        cap.setStroke(Math.max(1, (int) d), mezcla(color, Color.WHITE, 0.45f));
        android.graphics.drawable.LayerDrawable stack = new android.graphics.drawable.LayerDrawable(
            new android.graphics.drawable.Drawable[]{bevel, cap});
        stack.setLayerInset(1, 0, pressed ? (int) (2 * d) : 0, 0, depth);
        return stack;
    }

    private View playButton() {
        FrameLayout f = new FrameLayout(this);
        f.setBackground(bg(accent()));
        playIc = new ImageView(this);
        playIc.setImageBitmap(asset("ic/pause.png"));
        playIc.setScaleType(ImageView.ScaleType.FIT_CENTER);
        FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(iconBig, iconBig);
        ilp.gravity = Gravity.CENTER;
        f.addView(playIc, ilp);
        f.setLayoutParams(new LinearLayout.LayoutParams((int) (unit * 1.12f), bigH));
        drag(f, new Runnable() { public void run() { playPause(); } }, false);
        return f;
    }

    private View small(String icon, final Runnable action) {
        FrameLayout f = new FrameLayout(this);
        f.setBackground(bg(0x1AFFFFFF));
        ImageView iv = new ImageView(this);
        iv.setImageBitmap(asset(icon));
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(iconMed, iconMed);
        ilp.gravity = Gravity.CENTER;
        f.addView(iv, ilp);
        f.setLayoutParams(new LinearLayout.LayoutParams(medW, medH));
        drag(f, action, false);
        return f;
    }

    private StateListDrawable bg(int color) {
        GradientDrawable n = new GradientDrawable();
        n.setCornerRadius(14 * d);
        n.setColor(color);
        GradientDrawable p = new GradientDrawable();
        p.setCornerRadius(14 * d);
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

    /** الصف التاني: يفتح ويقفل، والشريط بيكبر لفوق عشان ما ينزلش عن الشاشة. */
    private void toggleMore() {
        final int oldH = bar != null ? bar.getHeight() : 0;
        more = !more;
        prefs(this).edit().putBoolean("qbar_more", more).apply();
        build();
        bar.post(new Runnable() { public void run() {
            if (bar == null) return;
            int newH = bar.getHeight();
            if (oldH > 0 && newH > oldH) baseY -= (newH - oldH);
            if (baseY < 0) baseY = 0;
            savePos();
            place();
        }});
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
                        // الشريط بقى دوك ثابت: مفيش سحب (كان بيلخبط الشكل وهو عايم فوق المحتوى)
                        if (!dragging && Math.abs(dx) + Math.abs(dy) > 12 * d) {
                            dragging = true;
                            cancelRepeat();
                            view.setPressed(false);
                        }
                        return true;
                    }
                    case MotionEvent.ACTION_UP:
                        cancelRepeat();
                        view.setPressed(false);
                        if (!didRepeat) action.run();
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
        more = p.getBoolean("qbar_more", false);
        int barH = volumeH() + padPx * 2 + (more ? medH + gapPx : 0);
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
        // ثابت تحت في النص: مش بيتسحب ولا بيتحرك
        lp.x = 0;
        lp.y = (int) (12 * d);
        try { wm.updateViewLayout(bar, lp); } catch (Throwable ignored) { }
    }

    /** بعد سحب أو تغيّر حجم الشاشة: ما يخرجش بره الشاشة. */
    private void clamp() {
        if (bar == null || lp == null) return;
        int w = getResources().getDisplayMetrics().widthPixels;
        int hh = getResources().getDisplayMetrics().heightPixels;
        int barW = bar.getWidth() > 0 ? bar.getWidth() : this.barW;
        int barH = bar.getHeight() > 0 ? bar.getHeight() : volumeH() + padPx * 2;
        if (baseX < 0) baseX = 0;
        if (baseY < 0) baseY = 0;
        if (baseX + barW > w) baseX = Math.max(0, w - barW);
        if (baseY + barH > hh) baseY = Math.max(0, hh - barH);
        place();
    }

    // ───────────────────────── الأزرار ─────────────────────────

    /**
     * صوت أعلى/أوطى. محمد قال إنهم مش شغالين، فبقى فيه هنا تلات حاجات:
     * 1) بنقيس مستوى الصوت قبل وبعد بدل ما نفترض إن الأمر اشتغل.
     * 2) لو مسار الموسيقى ماحركش (راديو الشاشة بيلعب على مسار تاني)، بنجرب «المسار المقترح»
     *    اللي أندرويد بيختاره من اللي شغال فعلاً.
     * 3) بنطلع رقم الصوت على الشاشة: لو الرقم بيتحرك والصوت مابيتغيرش يبقى الصوت متحكم فيه من
     *    شريحة الشاشة (MCU) مش من أندرويد — ودي معلومة تفرق معانا.
     */
    private TextView volTv;
    private final Runnable volHide = new Runnable() { public void run() { if (volTv != null) volTv.setText(""); } };

    /** الشاشة بترفض تغيير الصوت من التطبيقات: بنقولها صريحة في نفس المكان بدل ما الزرار يبان ميت. */
    private void locked(int lvl, int max) {
        if (volTv == null) return;
        volTv.setText("🔒");
        volTv.setTextColor(0xFFFF5A5A);
        h.removeCallbacks(volHide);
        h.postDelayed(volHide, 2500);
    }

    /** رقم الصوت جنب زرار الوطّي، ملوّن: أخضر عالي، أصفر متوسط، أحمر واطي — وبيختفي بعد ثانية ونص. */
    private void showLevel(int lvl, int max) {
        if (volTv == null) return;
        volTv.setText(String.valueOf(lvl));
        float f = max <= 0 ? 1f : (float) lvl / max;
        volTv.setTextColor(f <= 0.15f ? 0xFFFF5A5A : f <= 0.45f ? 0xFFFFC21A : 0xFF3DDC84);
        h.removeCallbacks(volHide);
        h.postDelayed(volHide, 1500);
    }

    /**
     * بعد ما نرسل الأمر للناقل، بنستنى مستوى جديد يرجع من الشاشة ونطلع الرقم بتاعها هي
     * (مقياس الأمبليفاير، مش مقياس أندرويد 0..25). مفيش رقم مزيف: لو مافيش رد خالص مابنكتبش حاجة.
     */
    private void volume(boolean up) {
        // المسار الحقيقي على الشاشة دي: ناقل الشركة (com.syu.ms) — أندرويد عندهم بيعلن الصوت ثابت.
        // المستوى مش بنعرضه هنا: الشاشة مابتوريش رقمها لأي تطبيق، فبنسيبها هي تعرض شريطها.
        if (SyuSound.send(up)) return;
        try {
            AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
            if (am == null) return;
            int st = AudioManager.STREAM_MUSIC;
            int max = am.getStreamMaxVolume(st);
            int before = am.getStreamVolume(st);
            boolean fixed = Build.VERSION.SDK_INT >= 21 && am.isVolumeFixed();
            if (fixed) {   // الشاشة نفسها بتقول إن الصوت ثابت: أي محاولة من التطبيق هترجع من غير ما تعمل حاجة
                Guard.log("barra: الصوت ثابت من الشاشة (isVolumeFixed) · " + before + "/" + max
                    + " · musicActive=" + am.isMusicActive() + " · mode=" + am.getMode());
                locked(before, max);
                return;
            }
            int dir = up ? AudioManager.ADJUST_RAISE : AudioManager.ADJUST_LOWER;
            am.adjustStreamVolume(st, dir, AudioManager.FLAG_SHOW_UI);
            int after = am.getStreamVolume(st);
            if (after == before) {
                // المسار الموسيقي ماحركش: بنكتب القيمة اللي بعدها بنفسنا (بعض الشاشات بترفض LOWER بس)
                int want = up ? Math.min(max, before + 1) : Math.max(0, before - 1);
                try { am.setStreamVolume(st, want, AudioManager.FLAG_SHOW_UI); } catch (Throwable ignored) { }
                after = am.getStreamVolume(st);
            }
            if (after == before) {   // لسه: نجرب المسار اللي شغال فعلاً
                am.adjustSuggestedStreamVolume(dir, AudioManager.USE_DEFAULT_STREAM_TYPE, AudioManager.FLAG_SHOW_UI);
                after = am.getStreamVolume(st);
            }
            Guard.log("barra: صوت " + (up ? "↑" : "↓") + " " + before + " → " + after + "/" + max
                + " · musicActive=" + am.isMusicActive() + " · mode=" + am.getMode()
                + " · fixed=" + fixed + " · min=" + (Build.VERSION.SDK_INT >= 28 ? am.getStreamMinVolume(st) : -1));
            if (after == before) locked(after, max); else showLevel(after, max);
        } catch (Throwable e) { Guard.log("barra: volumen " + e); }
    }

    /** وقف/تشغيل، اللي بعده، اللي قبله: أزرار ميديا زي ما بتبعت من السماعة. */
    private void mediaKey(int code) {
        long t = SystemClock.uptimeMillis();
        KeyEvent down = new KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0);
        KeyEvent up = new KeyEvent(t, t, KeyEvent.ACTION_UP, code, 0);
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
            } catch (Throwable e2) { Guard.log("barra: media " + e2); }
        }
        h.postDelayed(new Runnable() { public void run() { updatePlayIcon(); } }, 600);
    }

    private void playPause() { mediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE); }

    /** رجوع: عن طريق خدمة المفاتيح (FrameKeys) لأن أندرويد مش بيسمح لأي تطبيق يبعت زر رجوع لوحده. */
    private void back() {
        if (FrameKeys.globalBack()) return;
        Toast.makeText(this, "الرجوع محتاج خدمة المفاتيح: الإعدادات ← مفاتيح الفريم والطارة ← تشغيل", Toast.LENGTH_LONG).show();
        if (backAsked) return;
        backAsked = true;
        try {
            startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Throwable ignored) { }
    }

    private void brightness(int delta) {
        if (!canWrite(this)) {
            Toast.makeText(this, "السطوع محتاج إذن «تعديل إعدادات النظام»: الإعدادات ← شريط التحكم", Toast.LENGTH_LONG).show();
            return;
        }
        try {
            int cur = Settings.System.getInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, 120);
            int v = Math.max(5, Math.min(255, cur + delta));
            Settings.System.putInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
            Settings.System.putInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, v);
        } catch (Throwable e) { Guard.log("barra: brillo " + e); }
    }

    // ───────────────────────── الشاشة السودا ─────────────────────────

    /** شاشة سودا بضغطة: شاشة كاملة immersive بسطوع صفر، وأول لمسة ترجّع الشريط. */
    private void blackout() {
        try {
            blackFront = true;
            hide();                                  // الشريط بيختفي وهو سودا
            Intent i = new Intent(this, BlackScreen.class);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            startActivity(i);
        } catch (Throwable e) {
            Guard.log("barra: negro " + e);
            blackDone();
        }
    }

    /** خلصت الشاشة السودا: نرجّع الشريط. */
    static void blackDone() {
        blackFront = false;
        final QuickBar q = inst;
        if (q != null) q.h.postDelayed(new Runnable() { public void run() { if (!q.destroyed) q.show(); } }, 150);
    }

    private void hideBlack() {
        blackFront = false;
    }
}

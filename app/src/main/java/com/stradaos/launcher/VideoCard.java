package com.stradaos.launcher;

import android.annotation.SuppressLint;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaPlayer;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.VideoView;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Elsadek Car: video dentro de la tarjeta del mapa, sin salir del launcher. YouTube (la página móvil en un WebView)
 * o videos de la memoria USB (VideoView). Abajo: ▶/⏸, siguiente, lista, barra de avance y cerrar.
 * Seguridad: con el carro andando por encima del límite, la imagen se tapa y sigue solo el sonido (o se pausa).
 */
final class VideoCard extends FrameLayout {
    interface Host { void closeVideo(); void pickVideoFile(); }

    private final float s;
    private final Host host;
    private final Handler h = new Handler(Looper.getMainLooper());
    private WebView web;
    private VideoView vv;
    private List<File> files = new ArrayList<File>();
    private int idx;
    private final TextView playBtn, timeTv, coverTv, titleTv;
    private final SeekBar bar;
    private final View cover;
    private boolean seeking, blocked, pausedBySafety;
    private float durSec;

    VideoCard(android.content.Context c, float scale, Host host) {
        super(c);
        s = scale;
        this.host = host;
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.BLACK);
        bg.setCornerRadius(20 * s);
        setBackground(bg);
        if (Build.VERSION.SDK_INT >= 21) setClipToOutline(true);
        setClickable(true);

        // tapa de seguridad (carro andando)
        cover = new View(c);
        cover.setBackgroundColor(0xF20A0D14);
        cover.setClickable(true);
        coverTv = new TextView(c);
        coverTv.setTextColor(Color.WHITE);
        coverTv.setTextSize(16);
        coverTv.setGravity(Gravity.CENTER);
        coverTv.setPadding((int) (24 * s), 0, (int) (24 * s), (int) (60 * s));

        // barra de controles
        LinearLayout ctl = new LinearLayout(c);
        ctl.setGravity(Gravity.CENTER_VERTICAL);
        ctl.setPadding((int) (10 * s), (int) (6 * s), (int) (10 * s), (int) (6 * s));
        GradientDrawable cg = new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, new int[]{0xF2000000, 0xB3000000});
        ctl.setBackground(cg);
        playBtn = btn(c, "⏸");
        TextView next = btn(c, "⏭");
        TextView list = btn(c, "☰");
        TextView close = btn(c, "✕");
        ctl.addView(playBtn);
        ctl.addView(next);
        ctl.addView(list);
        bar = new SeekBar(c);
        bar.setMax(1000);
        ctl.addView(bar, new LinearLayout.LayoutParams(0, -2, 1));
        timeTv = new TextView(c);
        timeTv.setTextColor(0xFFDDE3EA);
        timeTv.setTextSize(12);
        ctl.addView(timeTv);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams((int) (46 * s), (int) (46 * s));
        clp.leftMargin = (int) (8 * s);
        ctl.addView(close, clp);
        titleTv = new TextView(c);
        titleTv.setTextColor(Color.WHITE);
        titleTv.setTextSize(13);
        titleTv.setSingleLine(true);
        titleTv.setPadding((int) (14 * s), (int) (8 * s), (int) (14 * s), (int) (8 * s));
        titleTv.setBackgroundColor(0x99000000);
        titleTv.setVisibility(GONE);

        addView(titleTv, new LayoutParams(-1, -2, Gravity.TOP));
        addView(cover, new LayoutParams(-1, -1));
        addView(coverTv, new LayoutParams(-1, -1));
        addView(ctl, new LayoutParams(-1, (int) (60 * s), Gravity.BOTTOM));
        cover.setVisibility(GONE);
        coverTv.setVisibility(GONE);

        playBtn.setOnClickListener(new OnClickListener() { public void onClick(View v) { toggle(); } });
        next.setOnClickListener(new OnClickListener() { public void onClick(View v) { next(); } });
        list.setOnClickListener(new OnClickListener() { public void onClick(View v) { list(); } });
        close.setOnClickListener(new OnClickListener() { public void onClick(View v) { VideoCard.this.host.closeVideo(); } });
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar b, int p, boolean user) { }
            public void onStartTrackingTouch(SeekBar b) { seeking = true; }
            public void onStopTrackingTouch(SeekBar b) {
                seeking = false;
                float t = durSec * b.getProgress() / 1000f;
                if (vv != null) vv.seekTo((int) (t * 1000));
                else if (web != null) js("var v=document.querySelector('video');if(v)v.currentTime=" + t + ";");
            }
        });
        h.post(tick);
    }

    private TextView btn(android.content.Context c, String t) {
        TextView b = new TextView(c);
        b.setText(t);
        b.setTextColor(Color.WHITE);
        b.setTextSize(20);
        b.setGravity(Gravity.CENTER);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(0x33FFFFFF);
        b.setBackground(g);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams((int) (46 * s), (int) (46 * s));
        lp.rightMargin = (int) (8 * s);
        b.setLayoutParams(lp);
        return b;
    }

    boolean isYoutube() { return web != null; }

    @SuppressLint("SetJavaScriptEnabled")
    void openYoutube() {
        clear();
        web = new WebView(getContext());
        WebSettings ws = web.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        if (Build.VERSION.SDK_INT >= 17) ws.setMediaPlaybackRequiresUserGesture(false);
        web.setWebChromeClient(new WebChromeClient());
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, String url) {
                return !(url.startsWith("http://") || url.startsWith("https://"));   // intent:// y demás: se ignoran
            }
        });
        web.setBackgroundColor(Color.BLACK);
        addView(web, 0, new LayoutParams(-1, -1, Gravity.TOP));
        ((LayoutParams) web.getLayoutParams()).bottomMargin = (int) (60 * s);
        web.loadUrl("https://m.youtube.com/");
        titleTv.setVisibility(GONE);
    }

    void openFiles(List<File> list, int start) {
        clear();
        files = new ArrayList<File>(list);
        idx = Math.max(0, Math.min(files.size() - 1, start));
        vv = new VideoView(getContext());
        LayoutParams lp = new LayoutParams(-1, -1, Gravity.CENTER);
        lp.bottomMargin = (int) (60 * s);
        addView(vv, 0, lp);
        vv.setOnPreparedListener(new MediaPlayer.OnPreparedListener() { public void onPrepared(MediaPlayer mp) {
            durSec = mp.getDuration() / 1000f;
            if (!pausedBySafety) vv.start();
        }});
        vv.setOnCompletionListener(new MediaPlayer.OnCompletionListener() { public void onCompletion(MediaPlayer mp) { next(); } });
        vv.setOnErrorListener(new MediaPlayer.OnErrorListener() { public boolean onError(MediaPlayer mp, int what, int extra) {
            titleTv.setText("✗ " + files.get(idx).getName());
            return true;
        }});
        play(idx);
    }

    private void play(int i) {
        if (vv == null || files.isEmpty()) return;
        idx = (i + files.size()) % files.size();
        File f = files.get(idx);
        titleTv.setText((idx + 1) + "/" + files.size() + "  ·  " + f.getName());
        titleTv.setVisibility(VISIBLE);
        durSec = 0;
        vv.setVideoPath(f.getAbsolutePath());
    }

    private void toggle() {
        if (vv != null) { if (vv.isPlaying()) vv.pause(); else vv.start(); }
        else if (web != null) js("var v=document.querySelector('video');if(v){if(v.paused)v.play();else v.pause();}");
        pausedBySafety = false;
    }

    private void next() {
        if (vv != null) play(idx + 1);
        else if (web != null) js("var b=document.querySelector('button[aria-label*=\"Next\"],button[aria-label*=\"التالي\"],.ytp-next-button');"
            + "if(b)b.click();else{var v=document.querySelector('video');if(v&&v.duration)v.currentTime=v.duration-0.3;}");
    }

    private void list() {
        if (web != null) { if (web.canGoBack()) web.goBack(); else web.loadUrl("https://m.youtube.com/"); }
        else host.pickVideoFile();
    }

    private void js(String code) {
        if (web == null) return;
        if (Build.VERSION.SDK_INT >= 19) web.evaluateJavascript(code, null);
        else web.loadUrl("javascript:" + code);
    }

    private final Runnable tick = new Runnable() { public void run() {
        try {
            if (vv != null) {
                boolean pl = vv.isPlaying();
                playBtn.setText(pl ? "⏸" : "▶");
                int d = vv.getDuration();
                if (d > 0) durSec = d / 1000f;
                show(vv.getCurrentPosition() / 1000f);
            } else if (web != null && Build.VERSION.SDK_INT >= 19) {
                web.evaluateJavascript("(function(){var v=document.querySelector('video');if(!v)return '';return v.currentTime+','+v.duration+','+(v.paused?1:0);})()",
                    new android.webkit.ValueCallback<String>() { public void onReceiveValue(String r) {
                        if (r == null) return;
                        String[] a = r.replace("\"", "").split(",");
                        if (a.length < 3) { timeTv.setText(""); return; }
                        try {
                            durSec = Float.parseFloat(a[1]);
                            if (Float.isNaN(durSec) || Float.isInfinite(durSec)) durSec = 0;
                            playBtn.setText("1".equals(a[2]) ? "▶" : "⏸");
                            show(Float.parseFloat(a[0]));
                        } catch (NumberFormatException ignored) { }
                    }});
            }
        } catch (Throwable ignored) { }
        h.postDelayed(this, 700);
    }};

    private void show(float t) {
        if (!seeking) bar.setProgress(durSec > 0 ? (int) (1000 * t / durSec) : 0);
        timeTv.setText(durSec > 0 ? fmt(t) + " / " + fmt(durSec) : "");
    }

    private static String fmt(float sec) {
        int x = Math.max(0, Math.round(sec));
        return x >= 3600 ? String.format(java.util.Locale.US, "%d:%02d:%02d", x / 3600, (x / 60) % 60, x % 60)
            : String.format(java.util.Locale.US, "%d:%02d", x / 60, x % 60);
    }

    /**
     * Seguridad: kmh por encima de limit → se tapa la imagen (solo sonido) o se pausa. Se vuelve a ver cuando baja
     * 5 km/h del límite (para no parpadear en el semáforo).
     */
    void setSpeed(float kmh, int limit, boolean pauseMode) {
        boolean over = blocked ? kmh > limit - 5 : kmh > limit;
        if (over == blocked) return;
        blocked = over;
        cover.setVisibility(over ? VISIBLE : GONE);
        coverTv.setVisibility(over ? VISIBLE : GONE);
        coverTv.setText(I18n.t(pauseMode ? "El video se pausó mientras manejas" : "Solo sonido mientras manejas"));
        if (over && pauseMode) {
            pausedBySafety = true;
            if (vv != null) vv.pause();
            else js("var v=document.querySelector('video');if(v)v.pause();");
        }
    }

    void pause() {
        if (vv != null) vv.pause();
        else js("var v=document.querySelector('video');if(v)v.pause();");
    }

    private void clear() {
        if (web != null) { removeView(web); web.destroy(); web = null; }
        if (vv != null) { vv.stopPlayback(); removeView(vv); vv = null; }
        durSec = 0;
    }

    void destroy() {
        h.removeCallbacks(tick);
        clear();
    }
}

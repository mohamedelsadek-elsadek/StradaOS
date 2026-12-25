package com.stradaos.launcher;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.content.SharedPreferences;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;

/**
 * Elsadek Car: los botones del marco (HOME, NAVI, RADIO, PHONE…) y del volante, con cualquier app delante.
 * Ve cada tecla que el sistema le pasa a Android: la anota (la prueba de teclas y el registro de «سجل العربية»)
 * y, si el usuario le asignó una función, la hace y no la deja seguir. Se activa en Accesibilidad.
 */
public class FrameKeys extends AccessibilityService {
    static volatile boolean running;
    static volatile FrameKeys inst;
    /** La prueba de teclas de Ajustes: recibe cada tecla que llega. */
    static volatile KeyCb onTest;
    interface KeyCb { void key(int code); }

    /** 2.23.0.125 (Mohamed): el teclado se ve desde aquí con cualquier app delante (dialer, WhatsApp, Ajustes). */
    private final android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
    private long imeVisto;
    private String ultimas = "-";   // última vez que se vio la ventana del teclado
    private final Runnable vigia = new Runnable() {
        public void run() {
            try {
                long ahora = android.os.SystemClock.elapsedRealtime();
                if (tecladoAbierto()) imeVisto = ahora;
                // el teclado sigue "abierto" 2,5 s después de verlo: al abrirse, la lista de ventanas
                // tarda un momento en traerlo y el bar no debe reaparecer en ese hueco
                boolean on = ahora - imeVisto < 2500;
                // diagnóstico: qué ventanas ve el servicio (se quita cuando esté comprobado)
                try {
                    java.util.List<android.view.accessibility.AccessibilityWindowInfo> ws = getWindows();
                    StringBuilder sb = new StringBuilder();
                    if (ws != null) for (android.view.accessibility.AccessibilityWindowInfo w : ws)
                        sb.append(w == null ? "?" : String.valueOf(w.getType())).append(',');
                    String marca = sb.toString();
                    if (!marca.equals(ultimas) || ahora % 7000 < 700) {
                        ultimas = marca;
                        android.util.Log.i("ElsadekKeys", "ventanas=[" + marca + "] ime=" + on + " typing=" + QuickBar.typing);
                    }
                } catch (Throwable t) { android.util.Log.i("ElsadekKeys", "ventanas err " + t); }
                if (on != QuickBar.typing) QuickBar.setTyping(on);   // esconde el bar mientras se escribe
            } catch (Throwable ignored) { }
            h.postDelayed(this, 700);
        }
    };

    /** ¿Hay una ventana de teclado (IME) en pantalla? */
    private boolean tecladoAbierto() {
        try {
            java.util.List<android.view.accessibility.AccessibilityWindowInfo> ws = getWindows();
            if (ws == null) return false;
            for (android.view.accessibility.AccessibilityWindowInfo w : ws) {
                if (w != null && w.getType() == android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD) return true;
            }
        } catch (Throwable ignored) { }
        return false;
    }

    @Override protected void onServiceConnected() {
        running = true; inst = this;
        // 2.23.0.126: se pide aquí también, por si el XML no lo aplicó (hace falta para ver la ventana del teclado)
        try {
            android.accessibilityservice.AccessibilityServiceInfo in = getServiceInfo();
            if (in != null) {
                in.flags |= android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
                setServiceInfo(in);
            }
        } catch (Throwable ignored) { }
        android.util.Log.i("ElsadekKeys", "servicio conectado flags=" + (getServiceInfo() != null ? getServiceInfo().flags : -1));
        h.removeCallbacks(vigia); h.postDelayed(vigia, 1500);
    }
    @Override public boolean onUnbind(Intent intent) { running = false; inst = null; h.removeCallbacks(vigia); return super.onUnbind(intent); }
    @Override public void onDestroy() { h.removeCallbacks(vigia); super.onDestroy(); }

    /** زرار الرجوع من شريط التحكم العائم: أندرويد مش بيسمح لأي تطبيق يبعت BACK لوحده، فبينبع من هنا. */
    static boolean globalBack() {
        FrameKeys f = inst;
        if (f == null) return false;
        try { return f.performGlobalAction(GLOBAL_ACTION_BACK); } catch (Throwable e) { return false; }
    }
    @Override public void onAccessibilityEvent(AccessibilityEvent e) {
        // 2.23.0.126: el teclado se reconoce por dos vías: la ventana que cambia es la del teclado,
        // o la lista de ventanas trae una de tipo IME. En cuanto se ve, el bar se aparta.
        try {
            if (e == null) return;
            int t = e.getEventType();
            if (t != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && t != AccessibilityEvent.TYPE_WINDOWS_CHANGED) return;
            CharSequence pk = e.getPackageName();
            boolean esIme = pk != null && esTeclado(pk.toString());
            boolean on = esIme || tecladoAbierto();
            if (on) {
                imeVisto = android.os.SystemClock.elapsedRealtime();
                if (!QuickBar.typing) QuickBar.setTyping(true);
            }
        } catch (Throwable ignored) { }
    }

    /** ¿El paquete es el teclado del sistema? */
    private boolean esTeclado(String pkg) {
        if (pkg == null || pkg.length() == 0) return false;
        try {
            String ime = android.provider.Settings.Secure.getString(getContentResolver(),
                android.provider.Settings.Secure.DEFAULT_INPUT_METHOD);
            if (ime != null && ime.startsWith(pkg + "/")) return true;
        } catch (Throwable ignored) { }
        return pkg.contains("inputmethod") || pkg.contains("keyboard") || pkg.contains("swiftkey")
            || pkg.contains("gboard") || pkg.contains("ime.");
    }
    @Override public void onInterrupt() { }

    @Override
    protected boolean onKeyEvent(KeyEvent e) {
        try {
            SharedPreferences p = getSharedPreferences("launcher", 0);
            return handle(this, p, e, true);
        } catch (Throwable t) { return false; }
    }

    /** Común al servicio y a la pantalla de inicio. true = la tecla queda usada. */
    static boolean handle(android.content.Context c, SharedPreferences p, KeyEvent e, boolean fromService) {
        int code = e.getKeyCode();
        android.util.Log.i("ElsadekKeys", (fromService ? "servicio " : "inicio ") + code + " " + e.getAction());
        if (code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_UNKNOWN) return false;
        KeyCb t = onTest;
        if (t != null) {
            if (e.getAction() == KeyEvent.ACTION_UP) { final int cd = code; t.key(cd); }
            return true;   // durante la prueba no hace nada más
        }
        if (e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) seen(p, code);
        String a = p.getString("keymap_" + code, "");
        if (a.length() == 0) return false;
        if (e.getAction() == KeyEvent.ACTION_UP) {
            Intent i = new Intent(c, Main.class).putExtra("key_action", a)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
            if ("play".equals(a) || "next".equals(a) || "prev".equals(a) || "split".equals(a) || "nav".equals(a) || "music".equals(a) || "phone".equals(a))
                i.putExtra("key_bg", true);   // sin mostrar la pantalla de inicio de por medio (lo que se pueda)
            c.startActivity(i);
        }
        return true;
    }

    /** Cada tecla nueva queda en «سجل العربية»: así se sabe desde lejos qué botones llegan a Android. */
    static void seen(SharedPreferences p, int code) {
        String s = p.getString("keys_seen", ",");
        if (s.contains("," + code + ",")) return;
        p.edit().putString("keys_seen", s + code + ",").apply();
        Extras.diag(p, "زرار وصل للشاشة: " + name(code));
    }

    static String name(int code) {
        String n;
        switch (code) {
            case KeyEvent.KEYCODE_HOME: n = "HOME"; break;
            case KeyEvent.KEYCODE_CALL: n = "اتصال"; break;
            case KeyEvent.KEYCODE_ENDCALL: n = "إنهاء المكالمة"; break;
            case KeyEvent.KEYCODE_MEDIA_NEXT: n = "اللي بعده ⏭"; break;
            case KeyEvent.KEYCODE_MEDIA_PREVIOUS: n = "اللي قبله ⏮"; break;
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE: n = "تشغيل/إيقاف ⏯"; break;
            case KeyEvent.KEYCODE_VOLUME_UP: n = "علّي الصوت"; break;
            case KeyEvent.KEYCODE_VOLUME_DOWN: n = "وطّي الصوت"; break;
            case KeyEvent.KEYCODE_VOLUME_MUTE: n = "كتم الصوت"; break;
            default: n = null;
        }
        String raw = KeyEvent.keyCodeToString(code).replace("KEYCODE_", "");
        return n != null ? n + " (" + raw + ")" : raw + " · " + code;
    }
}

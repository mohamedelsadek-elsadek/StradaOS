package com.stradaos.launcher;

import android.app.Activity;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;

/**
 * الشاشة السودا: شاشة كاملة سودا بسطوع صفر، بتخفي أشرطة النظام كلها (بما فيها شريط المهام)،
 * وأول لمسة في أي مكان ترجّع كل حاجة زي ما كانت. الجهاز مبيطفيش ومبيعملش ريستارت،
 * والصوت اللي شغال بيفضل شغال لأننا مش بنقفل أي حاجة — إحنا بس بنحط شاشة سودا فوق.
 */
public class BlackScreen extends Activity {

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        try {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            WindowManager.LayoutParams lp = getWindow().getAttributes();
            lp.screenBrightness = 0f;                  // أظلم حاجة ممكنة من غير ما الشاشة تنام
            getWindow().setAttributes(lp);
        } catch (Throwable e) { Guard.log("negro: brillo " + e); }

        View v = new View(this);
        v.setBackgroundColor(Color.BLACK);
        v.setOnTouchListener(new View.OnTouchListener() {
            public boolean onTouch(View x, MotionEvent e) {
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) { finish(); return true; }
                return true;
            }
        });
        setContentView(v);
        fullScreen();
    }

    @Override
    public void onWindowFocusChanged(boolean has) {
        super.onWindowFocusChanged(has);
        if (has) fullScreen();
    }

    /** شيل أشرطة النظام كلها (شريط الحالة، أزرار التنقل، وشريط المهام في التابلت). */
    private void fullScreen() {
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                getWindow().setDecorFitsSystemWindows(false);
                WindowInsetsController c = getWindow().getInsetsController();
                if (c != null) {
                    c.hide(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                    c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                }
            } else {
                int f = View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_FULLSCREEN;
                if (Build.VERSION.SDK_INT >= 19) f |= View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY;
                getWindow().getDecorView().setSystemUiVisibility(f);
            }
        } catch (Throwable e) { Guard.log("negro: pantalla " + e); }
    }

    @Override
    public void onBackPressed() { finish(); }

    @Override
    protected void onDestroy() {
        try { QuickBar.blackDone(); } catch (Throwable ignored) { }
        super.onDestroy();
    }
}

package com.oyunklavye.app;

import android.annotation.SuppressLint;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.widget.FrameLayout;

import java.util.HashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class OverlayService extends Service {
    public static volatile boolean running = false;

    private WindowManager wm;
    private FrameLayout root;
    private WebView web;
    private WindowManager.LayoutParams lp;
    private float scale = 1f;
    private boolean mini = false;
    private float density = 1f;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService exec = Executors.newSingleThreadExecutor();
    private final HashMap<Integer, Long> downTimes = new HashMap<>();
    private int meta = 0;

    @Override public IBinder onBind(Intent i) { return null; }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        startForegroundCompat();
        if (!Settings.canDrawOverlays(this)) { stopSelf(); return START_NOT_STICKY; }
        if (root == null) createOverlay();
        running = true;
        return START_NOT_STICKY;
    }

    private void startForegroundCompat() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        nm.createNotificationChannel(new NotificationChannel("kb", "Klavye", NotificationManager.IMPORTANCE_LOW));
        PendingIntent pi = PendingIntent.getActivity(this, 0,
                new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(this, "kb")
                .setContentTitle("Oyun Klavyesi çalışıyor")
                .setContentText("Kapatmak için dokun ve durdur")
                .setSmallIcon(android.R.drawable.ic_menu_edit)
                .setContentIntent(pi)
                .setOngoing(true)
                .build();
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(1, n);
        }
    }

    private int[] screen() {
        DisplayMetrics dm = new DisplayMetrics();
        wm.getDefaultDisplay().getRealMetrics(dm);
        return new int[]{dm.widthPixels, dm.heightPixels};
    }

    private int[] size() {
        int[] s = screen();
        if (mini) { int m = (int) (52 * density); return new int[]{m, m}; }
        float w = Math.min(s[0] * 0.6f, 640 * density);
        w = Math.max(w, 340 * density) * scale;
        w = Math.min(w, s[0] * 0.96f);
        float h = Math.min(w * 0.42f, s[1] * 0.7f);
        return new int[]{(int) w, (int) h};
    }

    private void applyLayout() {
        if (root == null) return;
        int[] s = screen();
        int[] z = size();
        lp.width = z[0];
        lp.height = z[1];
        lp.x = Math.max(0, Math.min(lp.x, s[0] - z[0]));
        lp.y = Math.max(0, Math.min(lp.y, s[1] - z[1]));
        try { wm.updateViewLayout(root, lp); } catch (Throwable ignored) { }
    }

    @SuppressLint({"SetJavaScriptEnabled", "ClickableViewAccessibility"})
    private void createOverlay() {
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        density = getResources().getDisplayMetrics().density;

        web = new WebView(this);
        WebSettings st = web.getSettings();
        st.setJavaScriptEnabled(true);
        st.setDomStorageEnabled(true);
        web.setBackgroundColor(Color.TRANSPARENT);
        web.setOverScrollMode(View.OVER_SCROLL_NEVER);
        web.setVerticalScrollBarEnabled(false);
        web.setHorizontalScrollBarEnabled(false);
        web.setLongClickable(false);
        web.addJavascriptInterface(new Bridge(), "Android");
        web.loadUrl("file:///android_asset/keyboard.html");

        root = new FrameLayout(this);
        root.addView(web, new FrameLayout.LayoutParams(-1, -1));

        int[] s = screen();
        int[] z = size();
        lp = new WindowManager.LayoutParams(z[0], z[1],
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.x = (s[0] - z[0]) / 2;
        lp.y = s[1] - z[1] - (int) (8 * density);
        wm.addView(root, lp);
    }

    @Override
    public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        ui.postDelayed(this::applyLayout, 300);
    }

    @Override
    public void onDestroy() {
        running = false;
        if (web != null) web.evaluateJavascript("window.releaseAll&&releaseAll()", null);
        exec.execute(() -> {
            for (Integer c : new java.util.ArrayList<>(downTimes.keySet())) sendKey(c, false);
        });
        ui.postDelayed(() -> {
            try { if (root != null) wm.removeView(root); } catch (Throwable ignored) { }
            if (web != null) web.destroy();
            exec.shutdown();
        }, 150);
        super.onDestroy();
    }

    private int mask(int code) {
        switch (code) {
            case KeyEvent.KEYCODE_SHIFT_LEFT: return KeyEvent.META_SHIFT_ON | KeyEvent.META_SHIFT_LEFT_ON;
            case KeyEvent.KEYCODE_CTRL_LEFT:  return KeyEvent.META_CTRL_ON | KeyEvent.META_CTRL_LEFT_ON;
            case KeyEvent.KEYCODE_ALT_LEFT:   return KeyEvent.META_ALT_ON | KeyEvent.META_ALT_LEFT_ON;
            default: return 0;
        }
    }

    /** Yalnızca exec thread'inde çağrılır. */
    private void sendKey(int code, boolean down) {
        int m = mask(code);
        if (down) { meta |= m; downTimes.put(code, SystemClock.uptimeMillis()); }
        else meta &= ~m;
        Long dt = downTimes.get(code);
        KeyInjector.key(code, down, meta, dt == null ? SystemClock.uptimeMillis() : dt);
        if (!down) downTimes.remove(code);
    }

    private class Bridge {
        @JavascriptInterface public void down(final int c) { exec.execute(() -> sendKey(c, true)); }
        @JavascriptInterface public void up(final int c) { exec.execute(() -> sendKey(c, false)); }
        @JavascriptInterface public boolean ready() { return KeyInjector.permitted(); }
        @JavascriptInterface public void haptic() {
            ui.post(() -> { if (web != null) web.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP); });
        }
        @JavascriptInterface public void move(final float dx, final float dy) {
            ui.post(() -> {
                lp.x += Math.round(dx * density);
                lp.y += Math.round(dy * density);
                applyLayout();
                web.postDelayed(() -> web.evaluateJavascript("window.ack&&ack()", null), 20);
            });
        }
        @JavascriptInterface public void resize(final int dir) {
            ui.post(() -> {
                scale = Math.max(0.7f, Math.min(1.4f, scale + dir * 0.1f));
                applyLayout();
            });
        }
        @JavascriptInterface public void mini(final boolean m) {
            ui.post(() -> { mini = m; applyLayout(); });
        }
        @JavascriptInterface public void close() { ui.post(() -> stopSelf()); }
    }
}

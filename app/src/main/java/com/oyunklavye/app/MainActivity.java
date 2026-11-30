package com.oyunklavye.app;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import rikka.shizuku.Shizuku;

public class MainActivity extends Activity {
    private static final int BG = 0xFF12151A, KEY = 0xFF222831, LINE = 0xFF303846,
            TXT = 0xFFC7CFDA, DIM = 0xFF7D8898, OK = 0xFF6f9a86, BAD = 0xFFa66a6a;

    private TextView stOverlay, stShizuku;

    private final Shizuku.OnRequestPermissionResultListener permListener =
            (code, result) -> runOnUiThread(this::refresh);
    private final Shizuku.OnBinderReceivedListener binderListener = () -> runOnUiThread(this::refresh);

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }

    private GradientDrawable box(int fill) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(12));
        g.setStroke(dp(1), LINE);
        return g;
    }

    private TextView label(String s, int size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, size);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private Button button(String text, Runnable r) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(TXT);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setBackground(box(KEY));
        b.setStateListAnimator(null);
        b.setOnClickListener(v -> r.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52));
        lp.topMargin = dp(10);
        b.setLayoutParams(lp);
        return b;
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);

        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.setBackgroundColor(BG);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(24), dp(56), dp(24), dp(32));
        sv.addView(root);

        root.addView(label("Oyun Klavyesi", 28, TXT, true));
        TextView info = label("Oyunların üzerinde duran yüzen klavye. Tuşlar gerçek klavye gibi gönderilir.", 14, DIM, false);
        info.setPadding(0, dp(8), 0, dp(18));
        root.addView(info);

        stOverlay = label("", 14, DIM, true);
        root.addView(stOverlay);
        root.addView(button("1 · Üstte gösterme iznini ver", () -> {
            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName())));
        }));

        stShizuku = label("", 14, DIM, true);
        stShizuku.setPadding(0, dp(18), 0, 0);
        root.addView(stShizuku);
        root.addView(button("2 · Shizuku iznini ver", this::askShizuku));

        TextView hint = label("Shizuku uygulamasını kur ve aç → \"Kablosuz hata ayıklama\" ile başlat. "
                + "Telefon yeniden başlarsa tekrar başlatman gerekir.", 13, DIM, false);
        hint.setPadding(0, dp(8), 0, dp(18));
        root.addView(hint);

        root.addView(button("3 · Klavyeyi başlat", () -> {
            if (!Settings.canDrawOverlays(this)) { toast("Önce üstte gösterme iznini ver"); return; }
            startForegroundService(new Intent(this, OverlayService.class));
        }));
        root.addView(button("Klavyeyi durdur", () -> stopService(new Intent(this, OverlayService.class))));

        setContentView(sv);

        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
        }
        Shizuku.addRequestPermissionResultListener(permListener);
        Shizuku.addBinderReceivedListener(binderListener);
    }

    private void askShizuku() {
        try {
            if (!Shizuku.pingBinder()) {
                toast("Shizuku çalışmıyor. Önce Shizuku'yu başlat.");
                Intent i = getPackageManager().getLaunchIntentForPackage("moe.shizuku.privileged.api");
                if (i != null) startActivity(i);
                return;
            }
            if (KeyInjector.permitted()) { toast("Zaten izinli"); return; }
            Shizuku.requestPermission(100);
        } catch (Throwable t) {
            toast("Shizuku hatası: " + t.getMessage());
        }
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }

    private void refresh() {
        boolean o = Settings.canDrawOverlays(this);
        stOverlay.setText(o ? "● Üstte gösterme: hazır" : "● Üstte gösterme: izin yok");
        stOverlay.setTextColor(o ? OK : BAD);

        boolean running = false;
        try { running = Shizuku.pingBinder(); } catch (Throwable ignored) { }
        boolean perm = KeyInjector.permitted();
        stShizuku.setText(perm ? "● Shizuku: hazır" : running ? "● Shizuku: izin verilmedi" : "● Shizuku: çalışmıyor");
        stShizuku.setTextColor(perm ? OK : BAD);
    }

    @Override protected void onResume() { super.onResume(); refresh(); }

    @Override
    protected void onDestroy() {
        Shizuku.removeRequestPermissionResultListener(permListener);
        Shizuku.removeBinderReceivedListener(binderListener);
        super.onDestroy();
    }
}

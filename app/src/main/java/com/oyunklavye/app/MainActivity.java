package com.oyunklavye.app;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

public class MainActivity extends Activity {
    private static final int BG = 0xFF12151A, KEY = 0xFF222831, LINE = 0xFF303846,
            TXT = 0xFFC7CFDA, DIM = 0xFF7D8898, OK = 0xFF6f9a86, BAD = 0xFFa66a6a;

    private TextView status;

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

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(BG);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(24), dp(56), dp(24), dp(32));
        sv.addView(root);

        root.addView(label("Oyun Klavyesi", 28, TXT, true));
        TextView info = label("Klavyedeki tuşlar, oyun ekranında belirlediğin noktalara dokunuş gönderir.", 14, DIM, false);
        info.setPadding(0, dp(8), 0, dp(18));
        root.addView(info);

        status = label("", 14, DIM, true);
        root.addView(status);

        root.addView(button("1 · Erişilebilirlik ayarlarını aç", () ->
                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))));
        TextView h1 = label("Listede \"Oyun Klavyesi\"ni bul ve aç. Açılamıyorsa aşağıdaki butondan \"Kısıtlı ayarlara izin ver\" seç.", 13, DIM, false);
        h1.setPadding(0, dp(8), 0, 0);
        root.addView(h1);

        root.addView(button("Uygulama bilgisini aç (kısıtlı ayarlar)", () ->
                startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:" + getPackageName())))));

        root.addView(button("2 · Klavyeyi göster / gizle", () -> {
            TouchService s = TouchService.instance;
            if (s == null) { toast("Önce erişilebilirliği aç"); return; }
            if (s.isKeyboardShown()) s.hideKeyboard(); else s.showKeyboard();
        }));

        TextView how = label("Nasıl kullanılır\n"
                + "• Klavyedeki ✎ butonuna bas (eşleme modu).\n"
                + "• Bir tuşa dokun: ekranda yuvarlak bir işaret çıkar. İşareti oyundaki ilgili butonun üstüne sürükle. Aynı tuşa tekrar dokunursan işaret silinir.\n"
                + "• W/A/S/D (veya ok tuşları) tek bir joystick halkası oluşturur. Halkayı oyundaki joystick'in üstüne koy, ↔ tutamacıyla boyutunu ayarla.\n"
                + "• \"Bitti\"ye bas, oyuna gir ve oyna.", 13, DIM, false);
        how.setPadding(0, dp(22), 0, 0);
        root.addView(how);

        setContentView(sv);
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }

    @Override
    protected void onResume() {
        super.onResume();
        boolean on = TouchService.instance != null;
        status.setText(on ? "● Erişilebilirlik: açık" : "● Erişilebilirlik: kapalı");
        status.setTextColor(on ? OK : BAD);
    }
}

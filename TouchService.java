package com.oyunklavye.app;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.annotation.SuppressLint;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.widget.FrameLayout;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

public class TouchService extends AccessibilityService {
    static volatile TouchService instance;

    private static final int SEG = 90;   // basılı tutma parça süresi (ms)
    private static final int TAP = 50;   // kısa dokunuş süresi (ms)

    private WindowManager wm;
    private FrameLayout kbRoot, editRoot;
    private WebView kbWeb, editWeb;
    private WindowManager.LayoutParams kbLp, editLp;
    private float density = 1f, scale = 1f;
    private boolean mini = false, kbShown = false, editMode = false;
    private SharedPreferences prefs;
    private final Handler ui = new Handler(Looper.getMainLooper());

    /* ---------- dokunuş motoru ---------- */
    private static class Slot {
        boolean wanted = true, joy;
        GestureDescription.StrokeDescription stroke;
        float sx, sy, tx, ty, lx, ly;
    }

    private final Set<Integer> pressed = new HashSet<>();
    private final Map<String, Slot> slots = new LinkedHashMap<>();
    private boolean inFlight = false;

    private final GestureResultCallback cb = new GestureResultCallback() {
        @Override public void onCompleted(GestureDescription g) {
            inFlight = false;
            dispatchNext();
        }
        @Override public void onCancelled(GestureDescription g) {
            inFlight = false;
            for (Slot s : slots.values()) s.stroke = null;
            slots.values().removeIf(s -> !s.wanted);
            if (!slots.isEmpty()) ui.postDelayed(() -> { if (!inFlight) dispatchNext(); }, 30);
        }
    };

    private float clamp(float v, int max) { return Math.max(1f, Math.min(v, max - 1f)); }

    private int dirOf(int c) {
        switch (c) {
            case 51: case 19: return 1; // yukarı
            case 47: case 20: return 2; // aşağı
            case 29: case 21: return 3; // sol
            case 32: case 22: return 4; // sağ
            default: return 0;
        }
    }

    private void pump() { if (!inFlight) dispatchNext(); }

    private void dispatchNext() {
        if (slots.isEmpty()) { inFlight = false; return; }
        GestureDescription.Builder b = new GestureDescription.Builder();
        ArrayList<String> remove = new ArrayList<>();
        int n = 0;
        for (Map.Entry<String, Slot> e : slots.entrySet()) {
            Slot s = e.getValue();
            try {
                Path p = new Path();
                if (s.stroke == null) {
                    p.moveTo(s.joy ? s.sx : s.tx, s.joy ? s.sy : s.ty);
                    if (s.joy && (s.tx != s.sx || s.ty != s.sy)) p.lineTo(s.tx, s.ty);
                    if (s.wanted) {
                        s.stroke = new GestureDescription.StrokeDescription(p, 0, SEG, true);
                    } else {
                        s.stroke = new GestureDescription.StrokeDescription(p, 0, TAP, false);
                        remove.add(e.getKey());
                    }
                    s.lx = s.tx; s.ly = s.ty;
                } else {
                    p.moveTo(s.lx, s.ly);
                    if (s.wanted) {
                        if (s.tx != s.lx || s.ty != s.ly) p.lineTo(s.tx, s.ty);
                        s.stroke = s.stroke.continueStroke(p, 0, SEG, true);
                        s.lx = s.tx; s.ly = s.ty;
                    } else {
                        s.stroke = s.stroke.continueStroke(p, 0, 1, false);
                        remove.add(e.getKey());
                    }
                }
                b.addStroke(s.stroke);
                n++;
            } catch (Throwable t) {
                remove.add(e.getKey());
            }
        }
        for (String k : remove) slots.remove(k);
        if (n == 0) { inFlight = false; return; }
        boolean ok;
        try { ok = dispatchGesture(b.build(), cb, ui); } catch (Throwable t) { ok = false; }
        inFlight = ok;
        if (!ok) {
            for (Slot s : slots.values()) s.stroke = null;
            slots.values().removeIf(s -> !s.wanted);
        }
    }

    private void updateJoy() {
        JSONObject j = map().optJSONObject("joy");
        if (j == null) return;
        boolean u = false, d = false, l = false, r = false;
        for (int c : pressed) {
            switch (dirOf(c)) {
                case 1: u = true; break;
                case 2: d = true; break;
                case 3: l = true; break;
                case 4: r = true; break;
                default: break;
            }
        }
        float dx = (r ? 1 : 0) - (l ? 1 : 0), dy = (d ? 1 : 0) - (u ? 1 : 0);
        if (dx != 0 && dy != 0) { dx *= 0.7071f; dy *= 0.7071f; }
        int[] s = screen();
        float cx = (float) j.optDouble("x", 0.2) * s[0];
        float cy = (float) j.optDouble("y", 0.7) * s[1];
        float R = (float) j.optDouble("r", 0.1) * Math.min(s[0], s[1]);
        Slot sl = slots.get("joy");
        if (dx == 0 && dy == 0) {
            if (sl != null) sl.wanted = false;
        } else {
            if (sl == null) {
                sl = new Slot();
                sl.joy = true;
                sl.sx = clamp(cx, s[0]);
                sl.sy = clamp(cy, s[1]);
                slots.put("joy", sl);
            }
            sl.wanted = true;
            sl.tx = clamp(cx + dx * R, s[0]);
            sl.ty = clamp(cy + dy * R, s[1]);
        }
        pump();
    }

    private void onKey(int code, boolean down) {
        if (editMode) return;
        if (down) pressed.add(code); else pressed.remove(code);
        if (dirOf(code) != 0) { updateJoy(); return; }
        JSONObject k = map().optJSONObject("k");
        JSONObject p = k == null ? null : k.optJSONObject(String.valueOf(code));
        if (p == null) return;
        int[] s = screen();
        String id = "k" + code;
        Slot sl = slots.get(id);
        if (down) {
            if (sl == null) { sl = new Slot(); slots.put(id, sl); }
            sl.tx = clamp((float) p.optDouble("x", 0.5) * s[0], s[0]);
            sl.ty = clamp((float) p.optDouble("y", 0.5) * s[1], s[1]);
            sl.wanted = true;
        } else if (sl != null) {
            sl.wanted = false;
        }
        pump();
    }

    private void stopAll() {
        pressed.clear();
        for (Slot s : slots.values()) s.wanted = false;
        pump();
    }

    /* ---------- eşleme verisi ---------- */
    private boolean landscape() {
        return getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
    }
    private String mapKey() { return landscape() ? "map_L" : "map_P"; }
    private JSONObject map() {
        try { return new JSONObject(prefs.getString(mapKey(), "{}")); }
        catch (Throwable t) { return new JSONObject(); }
    }

    /* ---------- pencereler ---------- */
    private int[] screen() {
        DisplayMetrics dm = new DisplayMetrics();
        wm.getDefaultDisplay().getRealMetrics(dm);
        return new int[]{dm.widthPixels, dm.heightPixels};
    }

    private int[] kbSize() {
        int[] s = screen();
        if (mini) { int m = (int) (52 * density); return new int[]{m, m}; }
        float w = Math.min(s[0] * 0.6f, 640 * density);
        w = Math.max(w, 340 * density) * scale;
        w = Math.min(w, s[0] * 0.96f);
        float h = Math.min(w * 0.42f, s[1] * 0.7f);
        return new int[]{(int) w, (int) h};
    }

    private void applyKb() {
        if (kbRoot == null || kbLp == null) return;
        int[] s = screen();
        int[] z = kbSize();
        kbLp.width = z[0];
        kbLp.height = z[1];
        kbLp.x = Math.max(0, Math.min(kbLp.x, s[0] - z[0]));
        kbLp.y = Math.max(0, Math.min(kbLp.y, s[1] - z[1]));
        if (kbShown) { try { wm.updateViewLayout(kbRoot, kbLp); } catch (Throwable ignored) { } }
    }

    @SuppressLint({"SetJavaScriptEnabled", "ClickableViewAccessibility"})
    private WebView makeWeb(Object bridge, String name, String url) {
        WebView w = new WebView(this);
        WebSettings st = w.getSettings();
        st.setJavaScriptEnabled(true);
        st.setDomStorageEnabled(true);
        w.setBackgroundColor(Color.TRANSPARENT);
        w.setOverScrollMode(View.OVER_SCROLL_NEVER);
        w.setVerticalScrollBarEnabled(false);
        w.setHorizontalScrollBarEnabled(false);
        w.setLongClickable(false);
        w.addJavascriptInterface(bridge, name);
        w.loadUrl(url);
        return w;
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        density = getResources().getDisplayMetrics().density;
        prefs = getSharedPreferences("cfg", MODE_PRIVATE);
        scale = prefs.getFloat("scale", 1f);

        kbWeb = makeWeb(new KbBridge(), "Android", "file:///android_asset/keyboard.html");
        kbRoot = new FrameLayout(this);
        kbRoot.addView(kbWeb, new FrameLayout.LayoutParams(-1, -1));

        editWeb = makeWeb(new EditBridge(), "Host", "file:///android_asset/edit.html");
        editRoot = new FrameLayout(this);
        editRoot.addView(editWeb, new FrameLayout.LayoutParams(-1, -1));

        int[] s = screen();
        int[] z = kbSize();
        kbLp = new WindowManager.LayoutParams(z[0], z[1],
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        kbLp.gravity = Gravity.TOP | Gravity.START;
        kbLp.x = (s[0] - z[0]) / 2;
        kbLp.y = s[1] - z[1] - (int) (8 * density);

        editLp = new WindowManager.LayoutParams(s[0], s[1],
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        editLp.gravity = Gravity.TOP | Gravity.START;
        if (Build.VERSION.SDK_INT >= 28) {
            editLp.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        showKeyboard();
    }

    void showKeyboard() {
        ui.post(() -> {
            if (kbShown || wm == null) return;
            try { wm.addView(kbRoot, kbLp); kbShown = true; } catch (Throwable ignored) { }
        });
    }

    void hideKeyboard() {
        ui.post(() -> {
            if (!kbShown) return;
            if (editMode) exitEdit();
            kbWeb.evaluateJavascript("window.releaseAll&&releaseAll()", null);
            stopAll();
            try { wm.removeView(kbRoot); } catch (Throwable ignored) { }
            kbShown = false;
        });
    }

    boolean isKeyboardShown() { return kbShown; }

    private void enterEdit() {
        if (editMode || !kbShown) return;
        stopAll();
        editMode = true;
        int[] s = screen();
        editLp.width = s[0];
        editLp.height = s[1];
        try {
            wm.removeView(kbRoot);
            wm.addView(editRoot, editLp);
            wm.addView(kbRoot, kbLp);
        } catch (Throwable ignored) { }
        ui.postDelayed(() -> editWeb.evaluateJavascript("window.load&&load()", null), 200);
    }

    private void exitEdit() {
        if (!editMode) return;
        editMode = false;
        try { wm.removeView(editRoot); } catch (Throwable ignored) { }
        kbWeb.evaluateJavascript("window.setEdit&&setEdit(false,true)", null);
        kbWeb.evaluateJavascript("window.refreshMap&&refreshMap()", null);
    }

    @Override
    public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        ui.postDelayed(() -> {
            applyKb();
            if (editMode) {
                int[] s = screen();
                editLp.width = s[0];
                editLp.height = s[1];
                try { wm.updateViewLayout(editRoot, editLp); } catch (Throwable ignored) { }
                editWeb.evaluateJavascript("window.load&&load()", null);
            }
            kbWeb.evaluateJavascript("window.refreshMap&&refreshMap()", null);
        }, 350);
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) { }
    @Override public void onInterrupt() { stopAll(); }

    @Override
    public boolean onUnbind(android.content.Intent intent) {
        cleanup();
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        cleanup();
        super.onDestroy();
    }

    private void cleanup() {
        instance = null;
        stopAll();
        try { if (editMode) wm.removeView(editRoot); } catch (Throwable ignored) { }
        try { if (kbShown) wm.removeView(kbRoot); } catch (Throwable ignored) { }
        editMode = false;
        kbShown = false;
    }

    /* ---------- JS köprüleri ---------- */
    private class KbBridge {
        @JavascriptInterface public void down(final int c) { ui.post(() -> onKey(c, true)); }
        @JavascriptInterface public void up(final int c) { ui.post(() -> onKey(c, false)); }
        @JavascriptInterface public void haptic() {
            ui.post(() -> { if (kbWeb != null) kbWeb.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP); });
        }
        @JavascriptInterface public void move(final float dx, final float dy) {
            ui.post(() -> {
                kbLp.x += Math.round(dx * density);
                kbLp.y += Math.round(dy * density);
                applyKb();
                kbWeb.postDelayed(() -> kbWeb.evaluateJavascript("window.ack&&ack()", null), 20);
            });
        }
        @JavascriptInterface public void resize(final int dir) {
            ui.post(() -> {
                scale = Math.max(0.7f, Math.min(1.4f, scale + dir * 0.1f));
                prefs.edit().putFloat("scale", scale).apply();
                applyKb();
            });
        }
        @JavascriptInterface public void mini(final boolean m) {
            ui.post(() -> { mini = m; applyKb(); });
        }
        @JavascriptInterface public void edit(final boolean on) {
            ui.post(() -> { if (on) enterEdit(); else exitEdit(); });
        }
        @JavascriptInterface public void toggleKey(final int code, final String label) {
            ui.post(() -> editWeb.evaluateJavascript(
                    "window.toggleKey&&toggleKey(" + code + "," + JSONObject.quote(label) + ")", null));
        }
        @JavascriptInterface public String mapped() {
            JSONArray arr = new JSONArray();
            JSONObject m = map();
            JSONObject k = m.optJSONObject("k");
            if (k != null) {
                Iterator<String> it = k.keys();
                while (it.hasNext()) {
                    try { arr.put(Integer.parseInt(it.next())); } catch (Throwable ignored) { }
                }
            }
            if (m.optJSONObject("joy") != null) {
                int[] d = {19, 20, 21, 22, 29, 32, 47, 51};
                for (int c : d) arr.put(c);
            }
            return arr.toString();
        }
    }

    private class EditBridge {
        @JavascriptInterface public String info() {
            int[] s = screen();
            int[] loc = new int[2];
            editRoot.getLocationOnScreen(loc);
            return s[0] + "," + s[1] + "," + loc[0] + "," + loc[1];
        }
        @JavascriptInterface public String getMap() { return map().toString(); }
        @JavascriptInterface public void setMap(final String json) {
            prefs.edit().putString(mapKey(), json).apply();
            ui.post(() -> kbWeb.evaluateJavascript("window.refreshMap&&refreshMap()", null));
        }
        @JavascriptInterface public void exit() { ui.post(() -> exitEdit()); }
    }
}

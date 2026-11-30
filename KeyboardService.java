package com.oyunklavye.app;

import android.annotation.SuppressLint;
import android.inputmethodservice.InputMethodService;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.DisplayMetrics;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;

public class KeyboardService extends InputMethodService {
    private WebView web;
    private int meta = 0;
    private final Handler ui = new Handler(Looper.getMainLooper());

    @Override
    public boolean onEvaluateFullscreenMode() { return false; }

    @SuppressLint({"SetJavaScriptEnabled", "ClickableViewAccessibility"})
    @Override
    public View onCreateInputView() {
        web = new WebView(this);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        web.setBackgroundColor(0xFF12151A);
        web.setOverScrollMode(View.OVER_SCROLL_NEVER);
        web.setVerticalScrollBarEnabled(false);
        web.setHorizontalScrollBarEnabled(false);
        web.setLongClickable(false);
        web.setHapticFeedbackEnabled(true);
        web.addJavascriptInterface(new Bridge(), "Android");
        web.loadUrl("file:///android_asset/keyboard.html");

        DisplayMetrics dm = getResources().getDisplayMetrics();
        int h = (int) Math.max(190 * dm.density, Math.min(dm.heightPixels * 0.55f, 340 * dm.density));
        web.setLayoutParams(new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, h));
        return web;
    }

    @Override
    public void onFinishInputView(boolean finishingInput) {
        super.onFinishInputView(finishingInput);
        if (web != null) web.evaluateJavascript("window.releaseAll&&releaseAll()", null);
        meta = 0;
    }

    @Override
    public void onStartInputView(EditorInfo info, boolean restarting) {
        super.onStartInputView(info, restarting);
        meta = 0;
    }

    private int modMask(int code) {
        switch (code) {
            case KeyEvent.KEYCODE_SHIFT_LEFT: return KeyEvent.META_SHIFT_ON | KeyEvent.META_SHIFT_LEFT_ON;
            case KeyEvent.KEYCODE_CTRL_LEFT:  return KeyEvent.META_CTRL_ON | KeyEvent.META_CTRL_LEFT_ON;
            case KeyEvent.KEYCODE_ALT_LEFT:   return KeyEvent.META_ALT_ON | KeyEvent.META_ALT_LEFT_ON;
            default: return 0;
        }
    }

    private void key(int code, boolean down) {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        int m = modMask(code);
        if (down) meta |= m; else meta &= ~m;
        long now = SystemClock.uptimeMillis();
        ic.sendKeyEvent(new KeyEvent(now, now, down ? KeyEvent.ACTION_DOWN : KeyEvent.ACTION_UP, code, 0, meta));
    }

    private class Bridge {
        @JavascriptInterface public void down(final int c) { ui.post(() -> key(c, true)); }
        @JavascriptInterface public void up(final int c) { ui.post(() -> key(c, false)); }
        @JavascriptInterface public void text(final String t) {
            ui.post(() -> {
                InputConnection ic = getCurrentInputConnection();
                if (ic != null) ic.commitText(t, 1);
            });
        }
        @JavascriptInterface public void haptic() {
            ui.post(() -> { if (web != null) web.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP); });
        }
        @JavascriptInterface public void hide() { ui.post(() -> requestHideSelf(0)); }
        @JavascriptInterface public void switchIme() {
            ui.post(() -> {
                InputMethodManager m = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
                if (m != null) m.showInputMethodPicker();
            });
        }
    }
}

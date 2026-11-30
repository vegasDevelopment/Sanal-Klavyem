package com.oyunklavye.app;

import android.content.pm.PackageManager;
import android.os.IBinder;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.InputEvent;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;

import java.lang.reflect.Method;

import rikka.shizuku.Shizuku;
import rikka.shizuku.ShizukuBinderWrapper;
import rikka.shizuku.SystemServiceHelper;

/** Shizuku (shell yetkisi) ile gerçek klavye olayı enjekte eder. */
final class KeyInjector {
    private static Object im;
    private static Method inject;

    static boolean permitted() {
        try {
            return Shizuku.pingBinder()
                    && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED;
        } catch (Throwable t) {
            return false;
        }
    }

    private static synchronized boolean init() {
        if (im != null) return true;
        try {
            if (!permitted()) return false;
            IBinder b = new ShizukuBinderWrapper(SystemServiceHelper.getSystemService("input"));
            Class<?> iface = Class.forName("android.hardware.input.IInputManager");
            Class<?> stub = Class.forName("android.hardware.input.IInputManager$Stub");
            im = stub.getMethod("asInterface", IBinder.class).invoke(null, b);
            inject = iface.getMethod("injectInputEvent", InputEvent.class, int.class);
            return true;
        } catch (Throwable t) {
            im = null;
            return false;
        }
    }

    static synchronized boolean key(int code, boolean down, int meta, long downTime) {
        if (!init()) return false;
        long now = SystemClock.uptimeMillis();
        KeyEvent e = new KeyEvent(downTime, now,
                down ? KeyEvent.ACTION_DOWN : KeyEvent.ACTION_UP,
                code, 0, meta, KeyCharacterMap.VIRTUAL_KEYBOARD, 0, 0,
                InputDevice.SOURCE_KEYBOARD);
        try {
            return (Boolean) inject.invoke(im, e, 0);
        } catch (Throwable t) {
            im = null;
            return false;
        }
    }
}

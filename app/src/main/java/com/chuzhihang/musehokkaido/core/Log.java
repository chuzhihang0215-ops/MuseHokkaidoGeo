package com.chuzhihang.musehokkaido.core;

import de.robv.android.xposed.XposedBridge;

/** 统一日志：Info 写 logcat，异常额外写 LSPosed 日志，方便用户排查。 */
public final class Log {

    private static final String TAG = "MuseHokkaido";

    private Log() {
    }

    public static void i(String msg) {
        try {
            android.util.Log.i(TAG, msg);
        } catch (Throwable ignored) {
        }
    }

    public static void w(String msg, Throwable t) {
        try {
            android.util.Log.w(TAG, msg, t);
        } catch (Throwable ignored) {
        }
        try {
            XposedBridge.log("[" + TAG + "] " + msg + ": " + t);
        } catch (Throwable ignored) {
        }
    }

    public static void x(String msg) {
        try {
            XposedBridge.log("[" + TAG + "] " + msg);
        } catch (Throwable ignored) {
        }
    }
}

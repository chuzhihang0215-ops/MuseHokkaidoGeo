package com.chuzhihang.musehokkaido.core;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * 模块设置（真源）。设置页写入，hook 进程通过 XSharedPreferences 读同一份文件。
 * manifest 开了 xposedsharedprefs，因此这里必须用 MODE_WORLD_READABLE 打开。
 */
public final class Store {

    public static final String FILE = "settings";

    public static final String K_ENABLED = "enabled";
    public static final String K_MODE = "mode";            // 0=预设 1=自定义
    public static final String K_PRESET = "preset_index";
    public static final String K_LAT = "lat";
    public static final String K_LNG = "lng";
    public static final String K_ALT = "alt";
    public static final String K_ACCURACY = "accuracy";
    public static final String K_SPEED = "speed";
    public static final String K_BEARING = "bearing";
    public static final String K_FRESH = "force_fresh";    // 时间戳恒为"刚刚"，绕过时效判断
    public static final String K_GEOCODE = "geocode";      // 反向地理编码也回传北海道地址
    public static final String K_FAKE_MOCK = "hide_mock";  // 隐藏"模拟定位"标记

    private Store() {
    }

    @SuppressWarnings("deprecation")
    public static SharedPreferences open(Context ctx) {
        try {
            return ctx.getSharedPreferences(FILE, Context.MODE_WORLD_READABLE);
        } catch (Throwable t) {
            // LSPosed 没接管时退回普通模式，设置页仍可预览/保存
            try {
                return ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE);
            } catch (Throwable ignored) {
                return null;
            }
        }
    }

    public static boolean enabled(Context ctx) {
        SharedPreferences sp = open(ctx);
        return sp == null || sp.getBoolean(K_ENABLED, true);
    }

    public static int mode(Context ctx) {
        SharedPreferences sp = open(ctx);
        return sp == null ? 0 : sp.getInt(K_MODE, 0);
    }

    public static int presetIndex(Context ctx) {
        SharedPreferences sp = open(ctx);
        return sp == null ? 0 : sp.getInt(K_PRESET, 0);
    }

    public static double lat(Context ctx) {
        SharedPreferences sp = open(ctx);
        return sp == null ? Places.SAPPORO.lat : safeDouble(sp.getString(K_LAT, null), Places.SAPPORO.lat);
    }

    public static double lng(Context ctx) {
        SharedPreferences sp = open(ctx);
        return sp == null ? Places.SAPPORO.lng : safeDouble(sp.getString(K_LNG, null), Places.SAPPORO.lng);
    }

    public static double alt(Context ctx) {
        SharedPreferences sp = open(ctx);
        return sp == null ? Places.SAPPORO.altitude : safeDouble(sp.getString(K_ALT, null), Places.SAPPORO.altitude);
    }

    public static float accuracy(Context ctx) {
        SharedPreferences sp = open(ctx);
        float v = sp == null ? 15f : (float) safeDouble(sp.getString(K_ACCURACY, null), 15d);
        return v < 1f ? 1f : (v > 5000f ? 5000f : v);
    }

    public static float speed(Context ctx) {
        SharedPreferences sp = open(ctx);
        float v = sp == null ? 0f : (float) safeDouble(sp.getString(K_SPEED, null), 0d);
        return v < 0f ? 0f : (v > 100f ? 100f : v);
    }

    public static float bearing(Context ctx) {
        SharedPreferences sp = open(ctx);
        float v = sp == null ? 0f : (float) safeDouble(sp.getString(K_BEARING, null), 0d);
        if (v < 0f) v = 0f;
        while (v >= 360f) v -= 360f;
        return v;
    }

    public static boolean forceFresh(Context ctx) {
        SharedPreferences sp = open(ctx);
        return sp == null || sp.getBoolean(K_FRESH, true);
    }

    public static boolean geocode(Context ctx) {
        SharedPreferences sp = open(ctx);
        return sp == null || sp.getBoolean(K_GEOCODE, true);
    }

    public static boolean hideMock(Context ctx) {
        SharedPreferences sp = open(ctx);
        return sp == null || sp.getBoolean(K_FAKE_MOCK, true);
    }

    public static double safeDouble(String s, double def) {
        if (s == null || s.isEmpty()) return def;
        try {
            double v = Double.parseDouble(s.trim());
            if (Double.isNaN(v) || Double.isInfinite(v)) return def;
            return v;
        } catch (Throwable t) {
            return def;
        }
    }

    /** 生效中的坐标：预设模式下取预设表，自定义模式下取输入框。 */
    public static double[] effectiveLatLng(Context ctx) {
        if (mode(ctx) == 0) {
            Places.Place p = Places.byIndex(presetIndex(ctx));
            return new double[]{p.lat, p.lng, p.altitude};
        }
        return new double[]{lat(ctx), lng(ctx), alt(ctx)};
    }
}

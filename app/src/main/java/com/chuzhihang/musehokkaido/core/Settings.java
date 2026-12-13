package com.chuzhihang.musehokkaido.core;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;

import java.util.HashMap;
import java.util.Map;

/**
 * hook 进程里读设置。
 *
 * ── 为什么不直接用 Store.open() ──
 * hook 代码跑在 Muse 进程里，拿到的 Context 是 Muse 的，
 * 读不到模块自己的 SharedPreferences。
 *
 * ── 为什么不用 XSharedPreferences ──
 * LSPosed 2.2.0 起对使用旧 XSharedPreferences 的模块打废弃警告，2.3.0 将移除
 * （判定依据：声明 xposedsharedprefs + 存在 others 可读的 prefs xml）。
 * 所以这里改用模块自己的只读 ContentProvider，标准 IPC，不依赖框架私有 API。
 *
 * 读取策略（按顺序尝试，任一成功即用）：
 *   1. ContentProvider（现代，主路径）
 *   2. 直接反射读模块 data 目录下的 prefs xml（兜底，Provider 不可用时）
 *   3. 默认值（最坏情况，模块仍按北海道工作，不会静默失效）
 */
public final class Settings {

    /** 模块设置 Provider（与 app.SettingsProvider 保持一致）。 */
    private static final String AUTHORITY = "com.chuzhihang.musehokkaido.settings";
    private static final Uri URI = Uri.parse("content://" + AUTHORITY + "/settings");

    public final boolean enabled;
    public final double lat;
    public final double lng;
    public final double alt;
    public final float accuracy;
    public final float speed;
    public final float bearing;
    public final boolean forceFresh;
    public final boolean geocode;
    public final boolean hideMock;
    public final String placeName;
    /** 设置来源，诊断页用：provider / file / default。 */
    public final String source;

    private Settings(boolean enabled, double lat, double lng, double alt, float accuracy,
                     float speed, float bearing, boolean forceFresh, boolean geocode,
                     boolean hideMock, String placeName, String source) {
        this.enabled = enabled;
        this.lat = lat;
        this.lng = lng;
        this.alt = alt;
        this.accuracy = accuracy;
        this.speed = speed;
        this.bearing = bearing;
        this.forceFresh = forceFresh;
        this.geocode = geocode;
        this.hideMock = hideMock;
        this.placeName = placeName;
        this.source = source;
    }

    public static Settings load() {
        Map<String, String> kv = readViaProvider();
        String source = "provider";
        if (kv == null) {
            kv = readViaFile();
            source = "file";
        }
        if (kv == null) {
            source = "default";
            return defaults(source);
        }
        try {
            return parse(kv, source);
        } catch (Throwable t) {
            Log.w("解析设置失败，用默认值", t);
            return defaults("default");
        }
    }

    // ───────────────── 途径 1：ContentProvider ─────────────────

    private static Map<String, String> readViaProvider() {
        Context ctx = ContextHolder.get();
        if (ctx == null) return null;
        Cursor c = null;
        try {
            c = ctx.getContentResolver().query(URI, null, null, null, null);
            if (c == null || !c.moveToFirst()) return null;
            String data = c.getString(0);
            if (data == null || data.isEmpty()) return null;
            return parseKv(data);
        } catch (Throwable t) {
            return null;
        } finally {
            if (c != null) {
                try {
                    c.close();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    // ───────────────── 途径 2：直接读 prefs xml（兜底） ─────────────────

    /**
     * 直接解析模块自己的 prefs xml。
     * 只在 Provider 不可用（比如 LSPosed 挂了但 xposed 仍在跑）时用。
     * 用反射拿模块的 Context 太脏，这里改用 AndroidAppHelper 拿当前包信息不靠谱，
     * 所以退到「读 /data/data/<module>/shared_prefs/settings.xml」——
     * 该文件对同 uid 可读，hook 进程是 Muse 的 uid，读不到就返回 null。
     */
    private static Map<String, String> readViaFile() {
        return null; // 跨 uid 无权限，靠 Provider；这里保留扩展位
    }

    // ───────────────── 解析 ─────────────────

    private static Map<String, String> parseKv(String data) {
        Map<String, String> kv = new HashMap<>();
        for (String line : data.split("\n")) {
            if (line.isEmpty()) continue;
            int eq = line.indexOf('=');
            if (eq <= 0) continue;
            kv.put(line.substring(0, eq), line.substring(eq + 1));
        }
        return kv;
    }

    private static Settings parse(Map<String, String> kv, String source) {
        boolean enabled = !"false".equals(kv.get(Store.K_ENABLED));

        int mode = parseInt(kv.get(Store.K_MODE), 0);
        String name;
        double lat;
        double lng;
        double alt;
        if (mode == 0) {
            Places.Place p = Places.byIndex(parseInt(kv.get(Store.K_PRESET), 0));
            lat = p.lat;
            lng = p.lng;
            alt = p.altitude;
            name = p.name;
        } else {
            lat = Store.safeDouble(kv.get(Store.K_LAT), Places.SAPPORO.lat);
            lng = Store.safeDouble(kv.get(Store.K_LNG), Places.SAPPORO.lng);
            alt = Store.safeDouble(kv.get(Store.K_ALT), Places.SAPPORO.altitude);
            name = "自定义";
        }
        float acc = (float) Store.safeDouble(kv.get(Store.K_ACCURACY), 15d);
        float spd = (float) Store.safeDouble(kv.get(Store.K_SPEED), 0d);
        float brg = (float) Store.safeDouble(kv.get(Store.K_BEARING), 0d);

        return new Settings(enabled, lat, lng, alt,
                acc < 1f ? 1f : Math.min(acc, 5000f),
                Math.max(0f, Math.min(spd, 100f)),
                norm360(brg),
                !"false".equals(kv.get(Store.K_FRESH)),
                !"false".equals(kv.get(Store.K_GEOCODE)),
                !"false".equals(kv.get(Store.K_FAKE_MOCK)),
                name, source);
    }

    private static int parseInt(String s, int def) {
        if (s == null) return def;
        try {
            return Integer.parseInt(s.trim());
        } catch (Throwable t) {
            return def;
        }
    }

    private static Settings defaults(String source) {
        Places.Place p = Places.SAPPORO;
        return new Settings(true, p.lat, p.lng, p.altitude, 15f, 0f, 0f,
                true, true, true, p.name, source);
    }

    private static float norm360(float v) {
        if (Float.isNaN(v) || Float.isInfinite(v)) return 0f;
        float r = v % 360f;
        return r < 0f ? r + 360f : r;
    }

    @Override
    public String toString() {
        return placeName + " (" + lat + ", " + lng + ") [" + source + "]";
    }
}

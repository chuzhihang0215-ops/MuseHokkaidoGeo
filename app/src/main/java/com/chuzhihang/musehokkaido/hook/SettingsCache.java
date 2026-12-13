package com.chuzhihang.musehokkaido.hook;

import com.chuzhihang.musehokkaido.core.Settings;

/**
 * 设置缓存。
 *
 * hook 点会被高频调用（getLatitude 一次定位可能被调十几次），
 * 每次都走 XSharedPreferences + reload 太贵，所以缓存一小段时间。
 * 用户在设置页改完坐标后，最多 1 秒内生交。
 */
public final class SettingsCache {

    private static final long TTL_MS = 1000L;

    private static volatile Settings cached;
    private static volatile long cachedAt;

    private SettingsCache() {
    }

    public static Settings get() {
        Settings cur = cached;
        long now = android.os.SystemClock.elapsedRealtime();
        if (cur != null && now - cachedAt < TTL_MS) {
            return cur;
        }
        synchronized (SettingsCache.class) {
            long n2 = android.os.SystemClock.elapsedRealtime();
            Settings c2 = cached;
            if (c2 != null && n2 - cachedAt < TTL_MS) {
                return c2;
            }
            Settings fresh = Settings.load();
            cached = fresh;
            cachedAt = n2;
            return fresh;
        }
    }

    /** 强制下次重新读（设置页保存后调用）。 */
    public static void invalidate() {
        cached = null;
        cachedAt = 0L;
    }
}

package com.chuzhihang.musehokkaido.core;

import de.robv.android.xposed.XSharedPreferences;

/**
 * hook 进程里读设置。
 *
 * 注意：这里不能直接用 Store.open()——hook 代码跑在 Muse 进程里，
 * 拿到的 Context 是 Muse 的，读不到模块自己的 SharedPreferences。
 * 必须用 XSharedPreferences 指向模块包名。
 */
public final class Settings {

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

    private Settings(boolean enabled, double lat, double lng, double alt, float accuracy,
                     float speed, float bearing, boolean forceFresh, boolean geocode,
                     boolean hideMock, String placeName) {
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
    }

    public static Settings load() {
        try {
            XSharedPreferences sp = new XSharedPreferences(Target.MODULE_PKG, Store.FILE);
            sp.reload();

            boolean enabled = sp.getBoolean(Store.K_ENABLED, true);
            int mode = sp.getInt(Store.K_MODE, 0);
            String name;
            double lat;
            double lng;
            double alt;
            if (mode == 0) {
                Places.Place p = Places.byIndex(sp.getInt(Store.K_PRESET, 0));
                lat = p.lat;
                lng = p.lng;
                alt = p.altitude;
                name = p.name;
            } else {
                lat = Store.safeDouble(sp.getString(Store.K_LAT, null), Places.SAPPORO.lat);
                lng = Store.safeDouble(sp.getString(Store.K_LNG, null), Places.SAPPORO.lng);
                alt = Store.safeDouble(sp.getString(Store.K_ALT, null), Places.SAPPORO.altitude);
                name = "自定义";
            }
            float acc = (float) Store.safeDouble(sp.getString(Store.K_ACCURACY, null), 15d);
            float spd = (float) Store.safeDouble(sp.getString(Store.K_SPEED, null), 0d);
            float brg = (float) Store.safeDouble(sp.getString(Store.K_BEARING, null), 0d);

            return new Settings(enabled, lat, lng, alt,
                    acc < 1f ? 1f : Math.min(acc, 5000f),
                    Math.max(0f, Math.min(spd, 100f)),
                    norm360(brg),
                    sp.getBoolean(Store.K_FRESH, true),
                    sp.getBoolean(Store.K_GEOCODE, true),
                    sp.getBoolean(Store.K_FAKE_MOCK, true),
                    name);
        } catch (Throwable t) {
            // 设置读不到时按北海道默认值走，绝不因为读设置失败而关掉模块
            Log.w("读取模块设置失败，使用默认值", t);
            Places.Place p = Places.SAPPORO;
            return new Settings(true, p.lat, p.lng, p.altitude, 15f, 0f, 0f, true, true, true, p.name);
        }
    }

    private static float norm360(float v) {
        if (Float.isNaN(v) || Float.isInfinite(v)) return 0f;
        float r = v % 360f;
        return r < 0f ? r + 360f : r;
    }

    @Override
    public String toString() {
        return placeName + " (" + lat + ", " + lng + ")";
    }
}

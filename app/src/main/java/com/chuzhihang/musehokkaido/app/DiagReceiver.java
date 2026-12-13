package com.chuzhihang.musehokkaido.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

/**
 * 接收 Muse 进程发来的诊断广播，落到模块自己的 SharedPreferences。
 * 设置页（同进程）直接读这份文件，所以不需要跨进程共享。
 */
public class DiagReceiver extends BroadcastReceiver {

    public static final String FILE = "diag";

    public static final String K_INSTALL = "install_summary";
    public static final String K_OK = "install_ok";
    public static final String K_FAIL = "install_fail";
    public static final String K_HIT_LOC = "hit_location";
    public static final String K_HIT_MGR = "hit_manager";
    public static final String K_HIT_GEO = "hit_geocoder";
    public static final String K_HIT_PERM = "hit_permission";
    public static final String K_HIT_MUSE = "hit_muse";
    public static final String K_REAL_LAT = "real_lat";
    public static final String K_REAL_LNG = "real_lng";
    public static final String K_FAKE_LAT = "fake_lat";
    public static final String K_FAKE_LNG = "fake_lng";
    public static final String K_PLACE = "place";
    public static final String K_LAST_AT = "last_at";
    public static final String K_LAST_LAYER = "last_layer";
    public static final String K_DISCOVER = "discover";
    public static final String K_SRC = "settings_source";
    public static final String K_UPDATED = "updated_at";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (context == null || intent == null) return;
        try {
            SharedPreferences sp = context.getSharedPreferences(FILE, Context.MODE_PRIVATE);
            SharedPreferences.Editor ed = sp.edit();
            ed.putString(K_INSTALL, intent.getStringExtra("install_summary"));
            ed.putInt(K_OK, intent.getIntExtra("install_ok", 0));
            ed.putInt(K_FAIL, intent.getIntExtra("install_fail", 0));
            ed.putInt(K_HIT_LOC, intent.getIntExtra("hit_location", 0));
            ed.putInt(K_HIT_MGR, intent.getIntExtra("hit_manager", 0));
            ed.putInt(K_HIT_GEO, intent.getIntExtra("hit_geocoder", 0));
            ed.putInt(K_HIT_PERM, intent.getIntExtra("hit_permission", 0));
            ed.putInt(K_HIT_MUSE, intent.getIntExtra("hit_muse", 0));
            ed.putFloat(K_REAL_LAT, (float) intent.getDoubleExtra("real_lat", 0));
            ed.putFloat(K_REAL_LNG, (float) intent.getDoubleExtra("real_lng", 0));
            ed.putFloat(K_FAKE_LAT, (float) intent.getDoubleExtra("fake_lat", 0));
            ed.putFloat(K_FAKE_LNG, (float) intent.getDoubleExtra("fake_lng", 0));
            ed.putString(K_PLACE, intent.getStringExtra("place"));
            ed.putLong(K_LAST_AT, intent.getLongExtra("last_hit_at", 0));
            ed.putString(K_LAST_LAYER, intent.getStringExtra("last_layer"));
            ed.putString(K_DISCOVER, intent.getStringExtra("discover"));
            ed.putString(K_SRC, intent.getStringExtra("settings_source"));
            ed.putLong(K_UPDATED, System.currentTimeMillis());
            ed.apply();
        } catch (Throwable ignored) {
        }
    }

    public static void clear(Context ctx) {
        try {
            ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().clear().apply();
        } catch (Throwable ignored) {
        }
    }
}

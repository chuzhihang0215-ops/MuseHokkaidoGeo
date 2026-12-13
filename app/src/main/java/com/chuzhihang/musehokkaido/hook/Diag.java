package com.chuzhihang.musehokkaido.hook;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;

import com.chuzhihang.musehokkaido.core.Log;
import com.chuzhihang.musehokkaido.core.Settings;
import com.chuzhihang.musehokkaido.core.Target;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * 运行期诊断。
 *
 * 为什么需要它：logcat 只能证明 hook 挂上了，不能证明坐标真的被换掉。
 * 真机上完全可能出现「hook 全装成功，但 Muse 压根没调定位」或
 * 「LocationManager 被拦了但 Muse 走的是另一个通道」这种情况，
 * 光看日志会误判成成功。
 *
 * 做法：hook 命中时累计计数，并把「改写前真实坐标 → 改写后坐标」记下来，
 * 通过显式广播发给模块 App（不同进程，只能靠 IPC）。设置页读出来展示。
 *
 * 注意：这里传的是用户真实坐标，只存在模块自己的 data 目录，
 * 不联网、不外发；设置页提供「清除」按钮。
 */
public final class Diag {

    public static final String ACTION = "com.chuzhihang.musehokkaido.DIAG";
    public static final String RECEIVER = "com.chuzhihang.musehokkaido.app.DiagReceiver";

    // ── 各层命中计数 ──
    private static final AtomicInteger HIT_LOCATION = new AtomicInteger();
    private static final AtomicInteger HIT_MANAGER = new AtomicInteger();
    private static final AtomicInteger HIT_GEOCODER = new AtomicInteger();
    private static final AtomicInteger HIT_PERMISSION = new AtomicInteger();
    private static final AtomicInteger HIT_MUSE = new AtomicInteger();

    // ── 安装统计（由 XposedInit 汇总）──
    private static volatile String installSummary = "未开始";
    private static volatile int installOk = 0;
    private static volatile int installFail = 0;

    // ── 最后一次改写：改写前的真实坐标 vs 改写后 ──
    private static volatile double realLat = Double.NaN;
    private static volatile double realLng = Double.NaN;
    private static volatile double fakeLat = Double.NaN;
    private static volatile double fakeLng = Double.NaN;
    private static volatile String placeName = "";
    private static volatile long lastHitAt = 0L;
    private static volatile String lastLayer = "";

    private static volatile Context appContext;
    private static volatile long lastSendAt = 0L;

    private Diag() {
    }

    /** 当前设置是从哪读到的：provider（现代通道）/ default（兜底）。 */
    private static String settingsSource() {
        try {
            return SettingsCache.get().source;
        } catch (Throwable t) {
            return "unknown";
        }
    }

    /** XposedInit 里拿到 Application 时调用，之后广播才有 Context。 */
    public static void attach(Context ctx) {
        if (ctx != null) {
            appContext = ctx.getApplicationContext();
        }
    }

    public static synchronized void noteInstall(String layer, boolean ok) {
        if (ok) installOk++;
        else installFail++;
        installSummary = "成功 " + installOk + " 处 / 失败 " + installFail + " 处";
        send(true);
    }

    /** Location 层命中：同时记录「改写前真实坐标」与「改写后坐标」，这是验证成功的核心证据。 */
    public static void hitLocationPair(double rLat, double rLng, double fLat, double fLng,
                                       String place, String layer) {
        HIT_LOCATION.incrementAndGet();
        lastLayer = layer;
        realLat = rLat;
        realLng = rLng;
        fakeLat = fLat;
        fakeLng = fLng;
        placeName = place == null ? "" : place;
        lastHitAt = System.currentTimeMillis();
        send(false);
    }

    public static void hitManager() {
        HIT_MANAGER.incrementAndGet();
        lastLayer = "LocationManager";
        lastHitAt = System.currentTimeMillis();
        send(false);
    }

    public static void hitGeocoder() {
        HIT_GEOCODER.incrementAndGet();
        lastLayer = "Geocoder";
        lastHitAt = System.currentTimeMillis();
        send(false);
    }

    public static void hitPermission() {
        HIT_PERMISSION.incrementAndGet();
        lastLayer = "Permission";
        lastHitAt = System.currentTimeMillis();
        send(false);
    }

    public static void hitMuse() {
        HIT_MUSE.incrementAndGet();
        lastLayer = "Muse业务层";
        lastHitAt = System.currentTimeMillis();
        send(false);
    }

    /**
     * 发给模块 App。节流：首次立刻发，之后最多 1.5 秒一次，
     * 避免 Muse 高频取位置时把自己拖慢。
     */
    private static void send(boolean force) {
        Context ctx = appContext;
        if (ctx == null) return;
        long now = System.currentTimeMillis();
        if (!force && now - lastSendAt < 1500L) return;
        lastSendAt = now;
        try {
            Intent i = new Intent(ACTION);
            i.setComponent(new ComponentName(Target.MODULE_PKG, RECEIVER));
            i.putExtra("install_summary", installSummary);
            i.putExtra("install_ok", installOk);
            i.putExtra("install_fail", installFail);
            i.putExtra("hit_location", HIT_LOCATION.get());
            i.putExtra("hit_manager", HIT_MANAGER.get());
            i.putExtra("hit_geocoder", HIT_GEOCODER.get());
            i.putExtra("hit_permission", HIT_PERMISSION.get());
            i.putExtra("hit_muse", HIT_MUSE.get());
            i.putExtra("real_lat", realLat);
            i.putExtra("real_lng", realLng);
            i.putExtra("fake_lat", fakeLat);
            i.putExtra("fake_lng", fakeLng);
            i.putExtra("place", placeName);
            i.putExtra("last_hit_at", lastHitAt);
            i.putExtra("last_layer", lastLayer);
            i.putExtra("discover", Discover.report());
            i.putExtra("settings_source", settingsSource());
            ctx.sendBroadcast(i);
        } catch (Throwable t) {
            // 广播失败绝不影响 Muse 取位置
            Log.w("诊断广播失败", t);
        }
    }
}

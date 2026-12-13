package com.chuzhihang.musehokkaido.core;

/**
 * 目标应用信息。
 *
 * Muse（Meta AI）的包名是 com.facebook.aura，19.0.0.18.147 版实测。
 * 版本号变了以后类名可能被混淆改名，所以下面这些类名一律「尽力而为」：
 * 找不到就自动退回通用 hook，不让单个类名失效拖垮整个模块。
 */
public final class Target {

    public static final String PKG = "com.facebook.aura";

    /** 模块自身包名，供 XSharedPreferences 读取设置。 */
    public static final String MODULE_PKG = "com.chuzhihang.musehokkaido";

    /** Muse 的定位中枢：所有 getLastKnownLocation / 融合定位最终都汇到这里。 */
    public static final String CLS_LOCATION_PROVIDER = "com.facebook.aura.location.HatchLocationProvider";

    /** 定位缓存实现，内部直接调 LocationManager。 */
    public static final String CLS_LOCATION_CACHE = "X.FQN";

    /** 定位可用性判断，内部调 isProviderEnabled，某些分支会因此直接放弃定位。 */
    public static final String CLS_STATUS_UTIL = "X.Hyv";

    private Target() {
    }
}

package com.chuzhihang.musehokkaido.hook;

import android.location.Location;
import android.os.SystemClock;

import com.chuzhihang.musehokkaido.core.Log;
import com.chuzhihang.musehokkaido.core.Settings;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;

/**
 * 核心 hook：把 Muse 进程里拿到的任何 Location 改写为北海道。
 *
 * 为什么 hook 最底层的 getter 而不是业务类：
 * 1) 业务类名（HatchLocationProvider / Hzw / FQN）全是混淆过的，Muse 一更新就可能变，
 *    而 android.location.Location 是系统类，永远不变。
 * 2) Muse 的定位有三条来源：
 *      LocationManager.getLastKnownLocation     → 直接返回 Location
 *      GMS 融合定位 LocationResult（binder 回调）→ 反序列化成 Location
 *      getCurrentLocation 的 Consumer 回调       → Location
 *    三条最终都会走到 Location 的 getter，所以在 getter 上堵最不容易漏。
 * 3) Muse 自己会做坐标校验（0,0 视为无效），在 getter 上改写后
 *    连"原始 (0,0) + Preconditions.checkArgument"这种路径也能过。
 *
 * 注意：不要在这里调用 thisObject 的 getter，避免递归。
 */
public final class LocationHooks {

    /** 防止我们内部需要真实值时被自己的 hook 干扰。 */
    private static final ThreadLocal<Boolean> BYPASS = new ThreadLocal<>();

    private LocationHooks() {
    }

    public static boolean bypassing() {
        return Boolean.TRUE.equals(BYPASS.get());
    }

    /** 读取真实坐标（供内部逻辑使用，比如"当前位置是否已经是北海道"）。 */
    public static double[] realLatLng(Location loc) {
        Boolean prev = BYPASS.get();
        BYPASS.set(Boolean.TRUE);
        try {
            return new double[]{loc.getLatitude(), loc.getLongitude()};
        } finally {
            BYPASS.set(prev);
        }
    }

    public static void install(ClassLoader cl) {
        // 经纬度单独挂：只有这里能同时拿到「改写前的真实值」和「改写后的假值」，
        // 诊断页要显示这两个数才能证明定位真的被换了（而不是只挂了 hook 没生效）。
        hookLatLng();
        hookGetter("getAltitude", new Value() {
            @Override
            public Object value(Settings s) {
                return s.alt;
            }
        });
        hookGetter("getAccuracy", new Value() {
            @Override
            public Object value(Settings s) {
                return s.accuracy;
            }
        });
        hookGetter("getSpeed", new Value() {
            @Override
            public Object value(Settings s) {
                return s.speed;
            }
        });
        hookGetter("getBearing", new Value() {
            @Override
            public Object value(Settings s) {
                return s.bearing;
            }
        });

        // 布尔类：精度 / 海拔 / 速度 / 朝向一律"有"，让上层校验通过
        hookBool("hasAccuracy");
        hookBool("hasAltitude");
        hookBool("hasSpeed");
        hookBool("hasBearing");

        // 时间戳：Muse 有"位置太旧就不用"的门槛（见 HatchLocationProvider.locationAgeMs），
        // 这里让时间恒为刚刚，位置永远算新鲜。
        hookFreshTime();

        // 模拟定位标记：Muse 内部有 isFromMockProvider 的检查，统一报 false
        hookMockFlag();
    }

    private interface Value {
        Object value(Settings s);
    }

    /**
     * 专门处理 getLatitude / getLongitude。
     * before hook 里能读到原始返回值，把它和即将写入的假值一起上报给诊断页。
     */
    private static void hookLatLng() {
        // getLatitude / getLongitude 用 after hook：
        // 此时拿到的是系统原始返回值（真实坐标），可以连同假值一起上报。
        try {
            XposedBridge.hookAllMethods(Location.class, "getLatitude", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (bypassing()) return;
                    try {
                        Settings s = SettingsCache.get();
                        if (!s.enabled) return;
                        double realLat = (Double) param.getResult();
                        double realLng = 0d;
                        try {
                            realLng = realLatLng((Location) param.thisObject)[1];
                        } catch (Throwable ignored) {
                        }
                        param.setResult(s.lat);
                        Diag.hitLocationPair(realLat, realLng, s.lat, s.lng, s.placeName,
                                "Location.getLatitude");
                    } catch (Throwable ignored) {
                    }
                }
            });
            Log.i("已 hook Location.getLatitude（带诊断）");
        } catch (Throwable t) {
            Log.w("hook Location.getLatitude 失败", t);
        }

        try {
            XposedBridge.hookAllMethods(Location.class, "getLongitude", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (bypassing()) return;
                    try {
                        Settings s = SettingsCache.get();
                        if (!s.enabled) return;
                        double realLng = (Double) param.getResult();
                        double realLat = 0d;
                        try {
                            realLat = realLatLng((Location) param.thisObject)[0];
                        } catch (Throwable ignored) {
                        }
                        param.setResult(s.lng);
                        Diag.hitLocationPair(realLat, realLng, s.lat, s.lng, s.placeName,
                                "Location.getLongitude");
                    } catch (Throwable ignored) {
                    }
                }
            });
            Log.i("已 hook Location.getLongitude（带诊断）");
        } catch (Throwable t) {
            Log.w("hook Location.getLongitude 失败", t);
        }
    }

    private static void hookGetter(final String name, final Value v) {
        try {
            XposedBridge.hookAllMethods(Location.class, name, new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (bypassing()) return;
                    try {
                        Settings s = SettingsCache.get();
                        if (!s.enabled) return;
                        param.setResult(v.value(s));
                    } catch (Throwable t) {
                        // 单次失败不能影响 Muse 正常拿位置
                    }
                }
            });
            Log.i("已 hook Location." + name);
        } catch (Throwable t) {
            Log.w("hook Location." + name + " 失败", t);
        }
    }

    private static void hookBool(final String name) {
        try {
            XposedBridge.hookAllMethods(Location.class, name, new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (bypassing()) return;
                    try {
                        if (!SettingsCache.get().enabled) return;
                        param.setResult(Boolean.TRUE);
                    } catch (Throwable ignored) {
                    }
                }
            });
            Log.i("已 hook Location." + name);
        } catch (Throwable t) {
            Log.w("hook Location." + name + " 失败", t);
        }
    }

    private static void hookFreshTime() {
        try {
            XposedBridge.hookAllMethods(Location.class, "getTime", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (bypassing()) return;
                    try {
                        Settings s = SettingsCache.get();
                        if (!s.enabled || !s.forceFresh) return;
                        param.setResult(System.currentTimeMillis());
                    } catch (Throwable ignored) {
                    }
                }
            });
            Log.i("已 hook Location.getTime");
        } catch (Throwable t) {
            Log.w("hook Location.getTime 失败", t);
        }

        // getElapsedRealtimeNanos 是 locationAgeMs 真正用的字段（优先于 getTime）
        try {
            XposedBridge.hookAllMethods(Location.class, "getElapsedRealtimeNanos", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (bypassing()) return;
                    try {
                        Settings s = SettingsCache.get();
                        if (!s.enabled || !s.forceFresh) return;
                        param.setResult(SystemClock.elapsedRealtimeNanos());
                    } catch (Throwable ignored) {
                    }
                }
            });
            Log.i("已 hook Location.getElapsedRealtimeNanos");
        } catch (Throwable t) {
            Log.w("hook Location.getElapsedRealtimeNanos 失败", t);
        }

        // 有的分支会读 getElapsedRealtimeAgeMillis 之类，这个在 Android 上没有，跳过
    }

    private static void hookMockFlag() {
        hookFalse("isFromMockProvider");
        // Android 12+ 的替代 API
        hookFalse("isMock");
    }

    private static void hookFalse(final String name) {
        try {
            XposedBridge.hookAllMethods(Location.class, name, new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (bypassing()) return;
                    try {
                        Settings s = SettingsCache.get();
                        if (!s.enabled || !s.hideMock) return;
                        param.setResult(Boolean.FALSE);
                    } catch (Throwable ignored) {
                    }
                }
            });
            Log.i("已 hook Location." + name);
        } catch (Throwable t) {
            Log.w("hook Location." + name + " 失败", t);
        }
    }

    /**
     * 造一个北海道 Location。LocationManager hook 里直接返回它，
     * 比让上层拿到真实 Location 再被 getter 改写更可控（provider 名也能对）。
     */
    public static Location buildLocation(Settings s) {
        Location loc = new Location("gps");
        loc.setLatitude(s.lat);
        loc.setLongitude(s.lng);
        loc.setAltitude(s.alt);
        loc.setAccuracy(s.accuracy);
        loc.setTime(System.currentTimeMillis());
        loc.setElapsedRealtimeNanos(SystemClock.elapsedRealtimeNanos());
        if (s.speed > 0f) {
            loc.setSpeed(s.speed);
        }
        loc.setBearing(s.bearing);
        try {
            // 让"是否需要精确到米"的下游逻辑看起来正常
            loc.setVerticalAccuracyMeters(s.accuracy);
            loc.setSpeedAccuracyMetersPerSecond(1f);
            loc.setBearingAccuracyDegrees(1f);
        } catch (Throwable ignored) {
        }
        return loc;
    }
}

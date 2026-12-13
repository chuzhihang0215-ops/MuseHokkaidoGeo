package com.chuzhihang.musehokkaido.hook;

import android.location.Location;
import android.location.LocationManager;

import com.chuzhihang.musehokkaido.core.Log;
import com.chuzhihang.musehokkaido.core.Settings;

import java.util.ArrayList;
import java.util.List;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;

/**
 * LocationManager 层 hook。
 *
 * Muse 自己（X.FQN.locationCandidates）会直接调 getLastKnownLocation("gps"/"network")，
 * 而且要求返回值同时满足：time != 0、坐标不为 (0,0)、hasAccuracy()、精度不是 Float.MAX。
 * 这些条件在真机上没定位过就全不满足 → Muse 认为"没位置"。
 * 这里直接把返回值换掉，等于给了它一条永远有效的 last-known。
 *
 * 同时 hook isProviderEnabled / getAllProviders / getProviders / getBestProvider：
 * 真机上 GPS 关掉时 Muse 的 Hyv 会判成 FZh.A0C（provider 不可用）而直接放弃，
 * 这时光改坐标没用，必须让"provider 可用"也成立。
 */
public final class LocationManagerHooks {

    private LocationManagerHooks() {
    }

    public static void install(ClassLoader cl) {
        hookLastKnown();
        hookCurrentLocation();
        hookProviderEnabled();
        hookProviders();
        hookBestProvider();
    }

    private static Settings settings() {
        return SettingsCache.get();
    }

    // ───────────────────────── 取位置 ─────────────────────────

    private static void hookLastKnown() {
        try {
            XposedBridge.hookAllMethods(LocationManager.class, "getLastKnownLocation", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (LocationHooks.bypassing()) return;
                    try {
                        Settings s = settings();
                        if (!s.enabled) return;
                        // 用 before：没有定位权限时系统会先抛 SecurityException，
                        // after 根本不会执行；这里直接给结果，顺带省掉一次系统调用
                        param.setResult(LocationHooks.buildLocation(s));
                        Diag.hitManager();
                    } catch (Throwable t) {
                        Log.w("getLastKnownLocation 改写失败", t);
                    }
                }
            });
            Log.i("已 hook LocationManager.getLastKnownLocation");
        } catch (Throwable t) {
            Log.w("hook getLastKnownLocation 失败", t);
        }
    }

    private static void hookCurrentLocation() {
        // API 30+：LocationManager.getCurrentLocation(provider, cancellationSignal, executor, consumer)
        // 回调里给的是真实 Location，在参数里把 Consumer 换成一个包装版本。
        try {
            XposedBridge.hookAllMethods(LocationManager.class, "getCurrentLocation", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (LocationHooks.bypassing()) return;
                    try {
                        if (!SettingsCache.get().enabled) return;
                        for (Object arg : param.args) {
                            if (arg instanceof java.util.function.Consumer) {
                                replaceArg(param, arg, wrapConsumer(arg));
                                return;
                            }
                        }
                    } catch (Throwable t) {
                        Log.w("getCurrentLocation 改写失败", t);
                    }
                }
            });
            Log.i("已 hook LocationManager.getCurrentLocation");
        } catch (Throwable t) {
            Log.w("hook getCurrentLocation 失败", t);
        }
    }

    /**
     * 包一层 Consumer：无论系统回调什么，都换成北海道位置。
     * 用原始类型避免通配符捕获，运行时行为一致。
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Object wrapConsumer(Object original) {
        final java.util.function.Consumer raw = (java.util.function.Consumer) original;
        return new java.util.function.Consumer() {
            @Override
            public void accept(Object loc) {
                Object out = loc;
                try {
                    Settings s = SettingsCache.get();
                    if (s.enabled) {
                        out = LocationHooks.buildLocation(s);
                    }
                } catch (Throwable ignored) {
                }
                raw.accept(out);
            }
        };
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void replaceArg(XC_MethodHook.MethodHookParam param, Object oldArg, Object newArg) {
        Object[] args = param.args;
        for (int i = 0; i < args.length; i++) {
            if (args[i] == oldArg) {
                args[i] = newArg;
            }
        }
    }

    // ───────────────────────── provider 状态 ─────────────────────────

    private static void hookProviderEnabled() {
        try {
            XposedBridge.hookAllMethods(LocationManager.class, "isProviderEnabled", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (LocationHooks.bypassing()) return;
                    try {
                        Settings s = settings();
                        if (!s.enabled) return;
                        param.setResult(Boolean.TRUE);
                    } catch (Throwable ignored) {
                    }
                }
            });
            Log.i("已 hook LocationManager.isProviderEnabled");
        } catch (Throwable t) {
            Log.w("hook isProviderEnabled 失败", t);
        }

        // 部分 ROM 用 isLocationEnabled 判断总开关
        try {
            XposedBridge.hookAllMethods(LocationManager.class, "isLocationEnabled", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (LocationHooks.bypassing()) return;
                    try {
                        Settings s = settings();
                        if (!s.enabled) return;
                        param.setResult(Boolean.TRUE);
                    } catch (Throwable ignored) {
                    }
                }
            });
            Log.i("已 hook LocationManager.isLocationEnabled");
        } catch (Throwable t) {
            Log.w("hook isLocationEnabled 失败", t);
        }
    }

    private static void hookProviders() {
        try {
            XposedBridge.hookAllMethods(LocationManager.class, "getAllProviders", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (LocationHooks.bypassing()) return;
                    try {
                        Settings s = settings();
                        if (!s.enabled) return;
                        List<String> list = new ArrayList<>();
                        list.add("gps");
                        list.add("network");
                        list.add("passive");
                        param.setResult(list);
                    } catch (Throwable ignored) {
                    }
                }
            });
            Log.i("已 hook LocationManager.getAllProviders");
        } catch (Throwable t) {
            Log.w("hook getAllProviders 失败", t);
        }

        try {
            XposedBridge.hookAllMethods(LocationManager.class, "getProviders", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (LocationHooks.bypassing()) return;
                    try {
                        Settings s = settings();
                        if (!s.enabled) return;
                        if (param.args != null && param.args.length == 1 && param.args[0] instanceof Boolean) {
                            List<String> list = new ArrayList<>();
                            list.add("gps");
                            list.add("network");
                            list.add("passive");
                            param.setResult(list);
                        }
                    } catch (Throwable ignored) {
                    }
                }
            });
            Log.i("已 hook LocationManager.getProviders");
        } catch (Throwable t) {
            Log.w("hook getProviders 失败", t);
        }
    }

    private static void hookBestProvider() {
        try {
            XposedBridge.hookAllMethods(LocationManager.class, "getBestProvider", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (LocationHooks.bypassing()) return;
                    try {
                        Settings s = settings();
                        if (!s.enabled) return;
                        param.setResult("gps");
                    } catch (Throwable ignored) {
                    }
                }
            });
            Log.i("已 hook LocationManager.getBestProvider");
        } catch (Throwable t) {
            Log.w("hook getBestProvider 失败", t);
        }

        try {
            XposedBridge.hookAllMethods(LocationManager.class, "getProvider", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (LocationHooks.bypassing()) return;
                    try {
                        Settings s = settings();
                        if (!s.enabled) return;
                        // 真机没有 GPS 硬件时 getProvider("gps") 会返回 null，
                        // 上层拿到 null 会直接判不可用；这里不能凭空伪造 LocationProvider 对象，
                        // 交给 isProviderEnabled hook 兜住即可。
                        if (param.getResult() == null) {
                            Log.i("getProvider 返回 null，交给 isProviderEnabled 兜底");
                        }
                    } catch (Throwable ignored) {
                    }
                }
            });
        } catch (Throwable ignored) {
        }
    }

    /**
     * 给 requestLocationUpdates 换回调：即使系统不给真实回调，
     * 也让 Muse 立刻收到一条北海道位置。
     */
    public static void hookRequestUpdates(ClassLoader cl) {
        try {
            XposedBridge.hookAllMethods(LocationManager.class, "requestLocationUpdates", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (LocationHooks.bypassing()) return;
                    try {
                        Settings s = settings();
                        if (!s.enabled) return;
                        for (Object arg : param.args) {
                            if (arg instanceof android.location.LocationListener) {
                                final android.location.LocationListener l =
                                        (android.location.LocationListener) arg;
                                final Location loc = LocationHooks.buildLocation(s);
                                // 投递到主线程，避免在系统定位线程里同步回调引发重入
                                try {
                                    new android.os.Handler(android.os.Looper.getMainLooper())
                                            .post(new Runnable() {
                                                @Override
                                                public void run() {
                                                    try {
                                                        l.onLocationChanged(loc);
                                                    } catch (Throwable ignored) {
                                                    }
                                                }
                                            });
                                } catch (Throwable ignored) {
                                }
                                return;
                            }
                        }
                    } catch (Throwable t) {
                        Log.w("requestLocationUpdates 投递失败", t);
                    }
                }
            });
            Log.i("已 hook LocationManager.requestLocationUpdates");
        } catch (Throwable t) {
            Log.w("hook requestLocationUpdates 失败", t);
        }
    }
}

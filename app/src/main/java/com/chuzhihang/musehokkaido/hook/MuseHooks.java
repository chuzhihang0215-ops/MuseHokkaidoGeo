package com.chuzhihang.musehokkaido.hook;

import com.chuzhihang.musehokkaido.core.Log;
import com.chuzhihang.musehokkaido.core.Settings;
import com.chuzhihang.musehokkaido.core.Target;

import java.lang.reflect.Field;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;

/**
 * Muse 业务层 hook（可选加固）。
 *
 * 这一层依赖混淆后的类名，版本一换就可能失效，所以全部"找不到就跳过"，
 * 效果主要由 Location / LocationManager 层兜底。
 *
 * 做两件事：
 * 1) HatchLocationProvider 静态缓存里的旧真实坐标（lastFreshFix / locationCache）——
 *    进程刚起时可能先被读出去，这里在接口返回时纠正。
 * 2) X.Hyv 的 provider 状态判断——真机 GPS 关掉时 Muse 会直接放弃定位，
 *    光改坐标没用，得让它认为 provider 可用。
 */
public final class MuseHooks {

    private MuseHooks() {
    }

    public static void install(ClassLoader cl) {
        hookProvider(cl);
        hookStatusUtil(cl);
    }

    private static void hookProvider(ClassLoader cl) {
        Class<?> cls;
        try {
            cls = XposedHelpers.findClass(Target.CLS_LOCATION_PROVIDER, cl);
        } catch (Throwable t) {
            Log.i("未找到 " + Target.CLS_LOCATION_PROVIDER + "，业务层 hook 跳过");
            return;
        }

        // 静态缓存 lastFreshFix 里存着上一次真实 fix，先清掉，避免旧坐标先被读走
        try {
            Field f = XposedHelpers.findField(cls, "lastFreshFix");
            f.set(null, null);
            Log.i("已清空 lastFreshFix 缓存");
        } catch (Throwable ignored) {
        }

        String[] methods = {"getLocation", "getRecentLocation", "getSendLocation", "getLocationPrompt"};
        for (final String name : methods) {
            try {
                XposedBridge.hookAllMethods(cls, name, new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        if (LocationHooks.bypassing()) return;
                        try {
                            Settings s = SettingsCache.get();
                            if (!s.enabled) return;
                            if ("getLocationPrompt".equals(name)) {
                                // 返回的是拼好的提示词，里面带真实经纬度和地址，必须整段换掉
                                if (param.getResult() instanceof String) {
                                    param.setResult("User's current location: "
                                            + fmt(s.lat) + "°N " + fmt(s.lng) + "°E");
                                }
                                return;
                            }
                            replaceHolderLocation(param.getResult(), s);
                        } catch (Throwable t) {
                            // 失败就让原值过去，Location getter 层还会再纠正一次
                        }
                    }
                });
                Log.i("已 hook " + cls.getSimpleName() + "." + name);
            } catch (Throwable t) {
                Log.w("hook " + name + " 失败", t);
            }
        }
    }

    private static String fmt(double v) {
        return String.format(java.util.Locale.US, "%.5f", Math.abs(v));
    }

    /**
     * 把 X.Hzw 里持有的 Location 换成北海道。
     * 壳类没有对外方法，只能反射找那个 Location 字段；
     * 换不掉就地改原对象（Location 的 setter 是公开的）。
     */
    private static void replaceHolderLocation(Object holder, Settings s) {
        if (holder == null) return;
        try {
            android.location.Location target = findLocation(holder);
            if (target == null) return;
            target.setLatitude(s.lat);
            target.setLongitude(s.lng);
            target.setAltitude(s.alt);
            target.setAccuracy(s.accuracy);
            target.setTime(System.currentTimeMillis());
            target.setElapsedRealtimeNanos(android.os.SystemClock.elapsedRealtimeNanos());
            if (s.speed > 0f) {
                target.setSpeed(s.speed);
            }
            target.setBearing(s.bearing);
        } catch (Throwable t) {
            Log.w("改写位置壳失败", t);
        }
    }

    private static android.location.Location findLocation(Object holder) {
        Class<?> cur = holder.getClass();
        for (int depth = 0; depth < 4 && cur != null && cur != Object.class; depth++) {
            try {
                for (Field f : cur.getDeclaredFields()) {
                    if (f.getType() != android.location.Location.class) continue;
                    f.setAccessible(true);
                    Object v = f.get(holder);
                    if (v instanceof android.location.Location) {
                        return (android.location.Location) v;
                    }
                    android.location.Location loc = LocationHooks.buildLocation(SettingsCache.get());
                    f.set(holder, loc);
                    return loc;
                }
            } catch (Throwable ignored) {
            }
            cur = cur.getSuperclass();
        }
        return null;
    }

    /** X.Hyv：让"provider 关闭/权限降级"的分支不生效。 */
    private static void hookStatusUtil(ClassLoader cl) {
        final Class<?> cls;
        try {
            cls = XposedHelpers.findClass(Target.CLS_STATUS_UTIL, cl);
        } catch (Throwable t) {
            Log.i("未找到 " + Target.CLS_STATUS_UTIL + "，跳过");
            return;
        }
        try {
            XposedBridge.hookAllMethods(cls, "A00", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (LocationHooks.bypassing()) return;
                    try {
                        if (!SettingsCache.get().enabled) return;
                        Object r = param.getResult();
                        if (!(r instanceof Integer)) return;
                        int ok = okConstant(cls);
                        if (ok != Integer.MIN_VALUE && (Integer) r != ok) {
                            param.setResult(ok);
                        }
                    } catch (Throwable ignored) {
                    }
                }
            });
            Log.i("已 hook Hyv.A00");
        } catch (Throwable t) {
            Log.w("hook Hyv.A00 失败", t);
        }
    }

    /** 反射拿 X.FZh.A0K（"可用"那个常量值），拿不到就返回哨兵。 */
    private static int okConstant(Class<?> cls) {
        try {
            Class<?> fzh = XposedHelpers.findClass("X.FZh", cls.getClassLoader());
            Field f = XposedHelpers.findField(fzh, "A0K");
            Object v = f.get(null);
            if (v instanceof Integer) return (Integer) v;
        } catch (Throwable ignored) {
        }
        return Integer.MIN_VALUE;
    }
}

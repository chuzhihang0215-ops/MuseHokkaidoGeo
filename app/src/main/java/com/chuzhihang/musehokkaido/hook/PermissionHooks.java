package com.chuzhihang.musehokkaido.hook;

import android.content.Context;
import android.content.pm.PackageManager;

import com.chuzhihang.musehokkaido.core.Log;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;

/**
 * 定位权限 hook。
 *
 * Muse 的 hasLocationPermission() 会先 checkCallingOrSelfPermission，
 * 没授予定位权限时直接返回 false，后面连 getLastKnownLocation 都不会调 ——
 * 这种情况下改坐标完全没用。所以这里把定位相关权限的检查结果固定为「已授予」。
 *
 * 只放行定位权限，其它权限原样返回；作用域只有 com.facebook.aura。
 */
public final class PermissionHooks {

    private static final String FINE = "android.permission.ACCESS_FINE_LOCATION";
    private static final String COARSE = "android.permission.ACCESS_COARSE_LOCATION";
    private static final String BACKGROUND = "android.permission.ACCESS_BACKGROUND_LOCATION";

    private PermissionHooks() {
    }

    public static void install(ClassLoader cl) {
        try {
            XposedBridge.hookAllMethods(Context.class, "checkCallingOrSelfPermission", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (LocationHooks.bypassing()) return;
                    try {
                        if (!SettingsCache.get().enabled) return;
                        if (isLocationPerm(param.args)) {
                            param.setResult(PackageManager.PERMISSION_GRANTED);
                        }
                    } catch (Throwable ignored) {
                    }
                }
            });
            Log.i("已 hook Context.checkCallingOrSelfPermission");
        } catch (Throwable t) {
            Log.w("hook checkCallingOrSelfPermission 失败", t);
        }

        try {
            XposedBridge.hookAllMethods(Context.class, "checkPermission", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (LocationHooks.bypassing()) return;
                    try {
                        if (!SettingsCache.get().enabled) return;
                        // 签名是 checkPermission(String permission, int pid, int uid)，
                        // 其中 pid/uid 是宿主自己的；这里只看权限名
                        if (isLocationPerm(param.args)) {
                            param.setResult(PackageManager.PERMISSION_GRANTED);
                        }
                    } catch (Throwable ignored) {
                    }
                }
            });
            Log.i("已 hook Context.checkPermission");
        } catch (Throwable t) {
            Log.w("hook checkPermission 失败", t);
        }
    }

    private static boolean isLocationPerm(Object[] args) {
        if (args == null || args.length == 0) return false;
        Object p = args[0];
        if (!(p instanceof String)) return false;
        String s = (String) p;
        return FINE.equals(s) || COARSE.equals(s) || BACKGROUND.equals(s);
    }
}

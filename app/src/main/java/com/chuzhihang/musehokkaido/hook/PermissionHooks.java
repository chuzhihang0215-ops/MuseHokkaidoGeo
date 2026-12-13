package com.chuzhihang.musehokkaido.hook;

import android.content.pm.PackageManager;

import com.chuzhihang.musehokkaido.core.Log;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;

/**
 * 定位权限 hook。
 *
 * Muse 的 hasLocationPermission() 先 checkCallingOrSelfPermission，
 * 没授予定位权限时直接返回 false，后面连 getLastKnownLocation 都不会调 ——
 * 这种情况下改坐标完全没用。所以这里把定位相关权限的检查结果固定成「已授予」。
 *
 * ⚠️ 关键细节：android.content.Context 里的 checkPermission / checkCallingOrSelfPermission
 * 是 **abstract** 方法，XposedBridge.hookAllMethods 挂上去不会抛错但永远不会触发。
 * 真正的实现方是 ContextImpl（隐藏类，只能按类名反射）和 ContextWrapper。
 * 所以这里对每个候选类逐个挂，并显式跳过 abstract 方法。
 *
 * 只放行定位三件套，其它权限原样返回；作用域只有 com.facebook.aura。
 */
public final class PermissionHooks {

    private static final String FINE = "android.permission.ACCESS_FINE_LOCATION";
    private static final String COARSE = "android.permission.ACCESS_COARSE_LOCATION";
    private static final String BACKGROUND = "android.permission.ACCESS_BACKGROUND_LOCATION";

    private static final String[] METHOD_NAMES = {
            "checkCallingOrSelfPermission",
            "checkPermission",
            "checkSelfPermission",
            "checkCallingPermission",
            "enforceCallingOrSelfPermission"
    };

    private static final String[] CLASS_NAMES = {
            "android.app.ContextImpl",       // 实现方（隐藏类）
            "android.content.ContextWrapper",
            "android.content.Context"
    };

    private PermissionHooks() {
    }

    public static void install(ClassLoader cl) {
        int ok = 0;
        for (String className : CLASS_NAMES) {
            Class<?> cls;
            try {
                cls = XposedHelpers.findClass(className, cl);
            } catch (Throwable t) {
                Log.i("权限 hook 找不到 " + className);
                continue;
            }
            for (String m : METHOD_NAMES) {
                if (hookOne(cls, m)) ok++;
            }
        }
        // Context 是抽象方法、ContextImpl 才是真实现，只要有一处挂上就够用
        if (ok == 0) {
            Log.w("定位权限 hook 一个都没挂上", new Throwable("no target"));
        } else {
            Log.i("定位权限 hook 完成，共 " + ok + " 处");
        }
    }

    /** 只挂非抽象方法：抽象方法 hook 上去永远不触发。 */
    private static boolean hookOne(Class<?> cls, String name) {
        Method[] ms = cls.getDeclaredMethods();
        boolean hooked = false;
        for (Method m : ms) {
            if (!m.getName().equals(name)) continue;
            if (Modifier.isAbstract(m.getModifiers())) continue;
            try {
                XposedBridge.hookMethod(m, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        if (LocationHooks.bypassing()) return;
                        try {
                            if (!SettingsCache.get().enabled) return;
                            if (!isLocationPerm(param.args)) return;
                            if (name.startsWith("enforce")) {
                                // enforce* 是 void，直接跳过检查（否则会抛 SecurityException）
                                param.setResult(null);
                            } else {
                                param.setResult(PackageManager.PERMISSION_GRANTED);
                            }
                            Diag.hitPermission();
                        } catch (Throwable ignored) {
                        }
                    }
                });
                hooked = true;
                Log.i("已 hook " + cls.getSimpleName() + "." + name);
            } catch (Throwable t) {
                Log.w("hook " + cls.getSimpleName() + "." + name + " 失败", t);
            }
        }
        return hooked;
    }

    private static boolean isLocationPerm(Object[] args) {
        if (args == null || args.length == 0) return false;
        Object p = args[0];
        if (!(p instanceof String)) return false;
        String s = (String) p;
        return FINE.equals(s) || COARSE.equals(s) || BACKGROUND.equals(s);
    }
}

package com.chuzhihang.musehokkaido;

import com.chuzhihang.musehokkaido.core.Log;
import com.chuzhihang.musehokkaido.core.Target;
import com.chuzhihang.musehokkaido.hook.GeocoderHooks;
import com.chuzhihang.musehokkaido.hook.LocationHooks;
import com.chuzhihang.musehokkaido.hook.LocationManagerHooks;
import com.chuzhihang.musehokkaido.hook.MuseHooks;
import com.chuzhihang.musehokkaido.hook.PermissionHooks;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.callbacks.XC_LoadPackage.LoadPackageParam;

/**
 * 模块入口（路径写在 assets/xposed_init）。
 *
 * ── 设计要点，改代码前先读 ──
 * 1. 每个 hook 单独 try/catch，任何一个装不上都不能拖垮其它 hook。
 *    入口里绝不碰可能为 null 的对象（踩过：lpparam.appInfo.uid 让所有 hook 全挂）。
 * 2. hook 目标优先选系统类（android.location.Location / LocationManager / Geocoder），
 *    它们不随 Muse 版本变化；Muse 自己的混淆类名只作加固，找不到就跳过。
 * 3. 装在 Application.attachBaseContext 之后（用 hook 方式等进程起来），
 *    太早装会碰不到已经加载的类。
 */
public class XposedInit implements IXposedHookLoadPackage {

    private static volatile boolean installed = false;

    @Override
    public void handleLoadPackage(LoadPackageParam lpparam) {
        try {
            doLoad(lpparam);
        } catch (Throwable t) {
            Log.w("handleLoadPackage 异常", t);
        }
    }

    private void doLoad(LoadPackageParam lpparam) {
        if (lpparam == null) return;
        String pkg = lpparam.packageName;
        if (!Target.PKG.equals(pkg)) return;

        // Muse 有多个进程，只在主进程装（子进程不走定位 UI 路径）
        String proc = lpparam.processName;
        if (proc != null && !proc.equals(pkg)) {
            Log.i("跳过子进程 " + proc);
            return;
        }

        Log.i("模块已注入：" + (proc == null ? pkg : proc));
        try {
            installAll(lpparam.classLoader);
        } catch (Throwable t) {
            Log.w("安装 hook 失败", t);
        }
    }

    private static synchronized void installAll(ClassLoader cl) {
        if (installed) return;
        installed = true;

        // ── 第一层：系统类，跨版本稳定，主力 ──
        safe("Location", new Runnable() {
            @Override
            public void run() {
                LocationHooks.install(cl);
            }
        });
        safe("LocationManager", new Runnable() {
            @Override
            public void run() {
                LocationManagerHooks.install(cl);
            }
        });
        safe("Permission", new Runnable() {
            @Override
            public void run() {
                PermissionHooks.install(cl);
            }
        });
        safe("Geocoder", new Runnable() {
            @Override
            public void run() {
                GeocoderHooks.install(cl);
            }
        });

        // ── 第二层：Muse 混淆类，加固，失败不影响 ──
        safe("Muse", new Runnable() {
            @Override
            public void run() {
                MuseHooks.install(cl);
            }
        });

        // requestLocationUpdates 要在 Activity 起来后再挂更稳，这里一起装
        safe("LocationManager.updates", new Runnable() {
            @Override
            public void run() {
                LocationManagerHooks.hookRequestUpdates(cl);
            }
        });

        Log.x("Muse 北海道定位模块加载完成");
    }

    private static void safe(String tag, Runnable r) {
        try {
            r.run();
        } catch (Throwable t) {
            Log.w(tag + " 安装失败", t);
        }
    }
}

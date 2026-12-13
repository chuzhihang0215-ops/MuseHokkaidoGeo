package com.chuzhihang.musehokkaido.hook;

import android.location.LocationManager;

import com.chuzhihang.musehokkaido.core.Log;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;

/**
 * 运行时 hook 点发现。
 *
 * ── 为什么需要这个 ──
 * Muse 的代码是混淆过的：19.0.0.18.147 里定位缓存叫 X.FQN、可用性判断叫 X.Hyv。
 * 如果直接把这些名字写死进模块，Muse 一更新（R8 重新分配短名）就全废。
 * 正经做法是在运行时把真实调用点找出来，而不是猜名字。
 *
 * ── 怎么做 ──
 * 1. **调用栈发现**（主力）：在系统 API 的 hook 里抓 Thread.getStackTrace()，
 *    从栈帧里挑出 com.facebook.* 的类和方法 —— 那就是 Muse 真正调定位的代码位置。
 *    这完全不依赖混淆名，Muse 怎么改名都能抓到。
 * 2. **类加载器被动收集**：hook ClassLoader.loadClass，把加载过的类名攒起来。
 * 3. **候选类筛选**：在收集到的类里找「持有 android.location.Location 字段」
 *    或「方法参数/返回值涉及 Location」的类，作为业务层 hook 的候选。
 *
 * 抓到之后：诊断页展示给用户看，同时可以对发现的宿主方法自动补装 hook。
 */
public final class Discover {

    /** 最多记录这么多个调用点，避免内存失控。 */
    private static final int MAX_SITES = 40;
    /** 只为前 N 次命中抓栈（抓栈不便宜，稳态后没必要一直抓）。 */
    private static final int STACK_SAMPLE_LIMIT = 60;

    /** 调用点 → 命中次数，按首次出现顺序。 */
    private static final Map<String, Integer> SITES = Collections.synchronizedMap(new LinkedHashMap<>());

    /** 被动收集到的类名。 */
    private static final Set<String> LOADED = Collections.synchronizedSet(new LinkedHashSet<>());

    /** 发现的「可能持有 Location」的候选类。 */
    private static final Set<String> CANDIDATES = Collections.synchronizedSet(new LinkedHashSet<>());

    private static final AtomicInteger STACK_SAMPLES = new AtomicInteger();

    /** 已经对发现的方法补装过 hook，避免重复装。 */
    private static final Set<String> HOOKED = Collections.synchronizedSet(new LinkedHashSet<>());

    private static volatile ClassLoader hostLoader;

    private Discover() {
    }

    // ───────────────────────── 被动收集类名 ─────────────────────────

    /**
     * hook ClassLoader.loadClass，把宿主加载的类名记下来。
     * 这是零成本的信息来源：反正每个类都要被加载。
     */
    public static void installClassCollector(ClassLoader cl) {
        hostLoader = cl;
        try {
            XposedBridge.hookAllMethods(ClassLoader.class, "loadClass", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    try {
                        Object r = param.getResult();
                        if (r instanceof Class) {
                            String n = ((Class<?>) r).getName();
                            // 只关心宿主自己的类（混淆后是 X.* / com.facebook.*）
                            if (n.startsWith("com.facebook.") || n.startsWith("X.")) {
                                if (LOADED.size() < 20000) {
                                    LOADED.add(n);
                                }
                            }
                        }
                    } catch (Throwable ignored) {
                    }
                }
            });
            Log.i("已启用类名被动收集");
        } catch (Throwable t) {
            Log.w("安装类名收集失败", t);
        }
    }

    // ───────────────────────── 调用栈发现 ─────────────────────────

    /**
     * 在系统定位 API 命中时调用：抓一次调用栈，把宿主侧的调用点记下来。
     * 采样限制在前 STACK_SAMPLE_LIMIT 次，避免高频定位拖慢 Muse。
     */
    public static void recordCaller(String api) {
        if (STACK_SAMPLES.get() >= STACK_SAMPLE_LIMIT) return;
        if (SITES.size() >= MAX_SITES) return;
        STACK_SAMPLES.incrementAndGet();
        try {
            StackTraceElement[] st = Thread.currentThread().getStackTrace();
            for (StackTraceElement e : st) {
                String cn = e.getClassName();
                if (cn == null) continue;
                // 跳过我们自己、系统类、Xposed 框架
                if (cn.startsWith("com.chuzhihang.musehokkaido")) continue;
                if (cn.startsWith("android.") || cn.startsWith("java.") || cn.startsWith("dalvik.")) continue;
                if (cn.startsWith("de.robv.android.xposed")) continue;
                if (cn.startsWith("com.android.internal")) continue;

                boolean host = cn.startsWith("com.facebook.") || cn.startsWith("X.");
                if (!host) continue;

                String site = cn + "#" + e.getMethodName();
                if (!SITES.containsKey(site) && SITES.size() >= MAX_SITES) break;
                Integer old = SITES.get(site);
                SITES.put(site, old == null ? 1 : old + 1);
            }
        } catch (Throwable ignored) {
        }
    }

    // ───────────────────────── 候选类筛选 ─────────────────────────

    /**
     * 在已加载的类里找「和 Location 有关」的类，作为业务层 hook 候选。
     * 判定：有 android.location.Location 类型的字段，或方法签名里出现 Location。
     */
    public static void scanCandidates() {
        ClassLoader cl = hostLoader;
        if (cl == null) return;
        List<String> names;
        synchronized (LOADED) {
            names = new ArrayList<>(LOADED);
        }
        for (String n : names) {
            if (CANDIDATES.size() >= MAX_SITES) break;
            try {
                Class<?> c = Class.forName(n, false, cl);
                if (relatesToLocation(c)) {
                    CANDIDATES.add(n);
                }
            } catch (Throwable ignored) {
            }
        }
        Log.i("候选类扫描完成，命中 " + CANDIDATES.size() + " 个");
    }

    private static boolean relatesToLocation(Class<?> c) {
        try {
            for (java.lang.reflect.Field f : c.getDeclaredFields()) {
                if (f.getType() == android.location.Location.class) return true;
            }
        } catch (Throwable ignored) {
        }
        try {
            for (Method m : c.getDeclaredMethods()) {
                if (m.getReturnType() == android.location.Location.class) return true;
                for (Class<?> p : m.getParameterTypes()) {
                    if (p == android.location.Location.class) return true;
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    // ───────────────────────── 自动补装 hook ─────────────────────────

    /**
     * 对「调用栈里发现的、返回 Location 的宿主方法」自动补装 hook：
     * 在返回后把里面的坐标换掉。这样即使 Muse 改了类名，也照样能兜住业务层。
     *
     * @return 实际补装的方法数
     */
    public static int autoHookDiscovered() {
        ClassLoader cl = hostLoader;
        if (cl == null) return 0;
        int n = 0;
        List<String> sites;
        synchronized (SITES) {
            sites = new ArrayList<>(SITES.keySet());
        }
        for (String site : sites) {
            int hash = site.indexOf('#');
            if (hash <= 0) continue;
            String cn = site.substring(0, hash);
            String mn = site.substring(hash + 1);
            String key = cn + "#" + mn;
            if (HOOKED.contains(key)) continue;
            try {
                Class<?> c = Class.forName(cn, false, cl);
                boolean any = false;
                for (Method m : c.getDeclaredMethods()) {
                    if (!m.getName().equals(mn)) continue;
                    if (m.getReturnType() != android.location.Location.class) continue;
                    if (java.lang.reflect.Modifier.isAbstract(m.getModifiers())) continue;
                    XposedBridge.hookMethod(m, new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam param) {
                            if (LocationHooks.bypassing()) return;
                            try {
                                com.chuzhihang.musehokkaido.core.Settings s = SettingsCache.get();
                                if (!s.enabled) return;
                                Object r = param.getResult();
                                if (r instanceof android.location.Location) {
                                    android.location.Location loc = (android.location.Location) r;
                                    loc.setLatitude(s.lat);
                                    loc.setLongitude(s.lng);
                                    loc.setAltitude(s.alt);
                                    loc.setAccuracy(s.accuracy);
                                    Diag.hitMuse();
                                }
                            } catch (Throwable ignored) {
                            }
                        }
                    });
                    HOOKED.add(key);
                    any = true;
                    n++;
                    Log.i("自动补装 hook：" + key);
                    break;
                }
                if (!any) {
                    HOOKED.add(key); // 标记过，不再重复尝试
                }
            } catch (Throwable ignored) {
            }
        }
        return n;
    }

    // ───────────────────────── 供诊断页读取 ─────────────────────────

    public static String report() {
        StringBuilder sb = new StringBuilder();
        sb.append("已收集类名：").append(LOADED.size()).append(" 个\n");
        sb.append("候选（含 Location 字段/参数）：").append(CANDIDATES.size()).append(" 个\n");
        sb.append("自动补装 hook：").append(HOOKED.size()).append(" 处\n");
        sb.append("─────────────\n");
        sb.append("发现的调用点（宿主真实代码位置）：\n");
        if (SITES.isEmpty()) {
            sb.append("  （还没有，去 Muse 里问一次位置）\n");
        } else {
            List<Map.Entry<String, Integer>> list;
            synchronized (SITES) {
                list = new ArrayList<>(SITES.entrySet());
            }
            for (Map.Entry<String, Integer> e : list) {
                sb.append("  ").append(e.getKey())
                        .append("  ×").append(e.getValue()).append("\n");
            }
        }
        if (!CANDIDATES.isEmpty()) {
            sb.append("─────────────\n候选类：\n");
            synchronized (CANDIDATES) {
                for (String c : CANDIDATES) {
                    sb.append("  ").append(c).append("\n");
                }
            }
        }
        return sb.toString();
    }

    /** 安装调用栈记录：在 LocationManager 取位置时抓栈。 */
    public static void installStackProbe() {
        try {
            XposedBridge.hookAllMethods(LocationManager.class, "getLastKnownLocation",
                    new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam param) {
                            recordCaller("getLastKnownLocation");
                        }
                    });
            XposedBridge.hookAllMethods(LocationManager.class, "requestLocationUpdates",
                    new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam param) {
                            recordCaller("requestLocationUpdates");
                        }
                    });
            Log.i("已启用调用栈发现");
        } catch (Throwable t) {
            Log.w("安装调用栈发现失败", t);
        }
    }
}

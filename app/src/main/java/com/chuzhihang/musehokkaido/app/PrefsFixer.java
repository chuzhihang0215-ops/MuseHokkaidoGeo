package com.chuzhihang.musehokkaido.app;

import android.content.Context;

import com.chuzhihang.musehokkaido.core.Log;

import java.io.File;

/**
 * 历史遗留权限修复。
 *
 * ── 背景 ──
 * v1.2.0 及更早版本为了让 hook 进程读到设置，用了
 * getSharedPreferences(FILE, MODE_WORLD_READABLE)，生成的
 * shared_prefs/settings.xml 权限是 others 可读（664）。
 *
 * LSPosed 2.2.0+ 的废弃判定是「legacy 模块（声明 xposedminversion）
 * 且存在 others 可读的 xml 文件」。所以光把代码改成 MODE_PRIVATE 不够——
 * 旧文件还在、权限还是 others 可读，警告就不会消失。
 *
 * 这里在模块 App 启动时把 shared_prefs 下的 xml 统一收紧到「只有自己能读写」，
 * 一次性清掉历史包袱。
 */
public final class PrefsFixer {

    private PrefsFixer() {
    }

    public static void fix(Context ctx) {
        if (ctx == null) return;
        try {
            File dataDir = new File(ctx.getApplicationInfo().dataDir);
            File prefsDir = new File(dataDir, "shared_prefs");
            if (!prefsDir.isDirectory()) return;

            File[] files = prefsDir.listFiles();
            if (files == null) return;

            int fixed = 0;
            for (File f : files) {
                if (!f.isFile()) continue;
                // world readable / world writable 一律收回
                boolean changed = false;
                if (f.canRead()) {
                    // setReadable(false, false) = 去掉所有可读位，再只给自己加回
                    changed |= f.setReadable(false, false);
                }
                changed |= f.setReadable(true, true);   // 只 owner 可读
                changed |= f.setWritable(false, false); // 去掉所有可写
                changed |= f.setWritable(true, true);   // 只 owner 可写
                changed |= f.setExecutable(false, false);
                if (changed) fixed++;
            }
            // 目录也收紧
            prefsDir.setReadable(true, true);
            prefsDir.setWritable(true, true);
            prefsDir.setExecutable(true, true);

            Log.i("prefs 权限已收紧，处理文件 " + files.length + " 个");
        } catch (Throwable t) {
            Log.w("修复 prefs 权限失败", t);
        }
    }
}

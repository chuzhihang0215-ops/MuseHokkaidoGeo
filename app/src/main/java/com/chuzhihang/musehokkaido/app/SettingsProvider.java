package com.chuzhihang.musehokkaido.app;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.UriMatcher;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;

import com.chuzhihang.musehokkaido.core.Store;

import java.util.Map;

/**
 * 设置共享通道（现代做法）。
 *
 * ── 为什么不用 XSharedPreferences ──
 * LSPosed 2.2.0 起对「声明了 xposedsharedprefs 且存在 others 可读 xml」的模块
 * 在模块页打上废弃警告，且该 API 计划在 2.3.0 移除。
 * 官方给的替代方案是 Remote Preferences / Remote Files（走 LSPosed 自己的服务），
 * 但那套接口不在公开的 xposed-api jar 里，得额外依赖 LSPosed 私有 API。
 *
 * 更省事也更通用的做法：模块自己开一个只读 ContentProvider，
 * hook 进程（跑在 Muse 里）用 ContentResolver 拉一次设置。
 * 这是标准 Android IPC，不依赖任何 Xposed 私有 API，任何框架/版本都能用。
 *
 * ── 安全 ──
 * 只提供读，且校验调用方 uid 必须属于目标应用（com.facebook.aura），
 * 其它应用来查一律拒绝。内容只有坐标和几个开关，不含任何密钥。
 */
public class SettingsProvider extends ContentProvider {

    public static final String AUTHORITY = "com.chuzhihang.musehokkaido.settings";
    public static final Uri URI = Uri.parse("content://" + AUTHORITY + "/settings");

    private static final int MATCH_SETTINGS = 1;

    private static final UriMatcher MATCHER = new UriMatcher(UriMatcher.NO_MATCH);

    static {
        MATCHER.addURI(AUTHORITY, "settings", MATCH_SETTINGS);
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection,
                        String[] selectionArgs, String sortOrder) {
        if (MATCHER.match(uri) != MATCH_SETTINGS) return null;
        Context ctx = getContext();
        if (ctx == null) return null;
        if (!callerAllowed(ctx)) return null;

        SharedPreferences sp = Store.open(ctx);
        if (sp == null) return null;

        // 一行一列：把设置整体序列化成 key=value 串，避免为每个字段定义列
        StringBuilder sb = new StringBuilder();
        try {
            Map<String, ?> all = sp.getAll();
            boolean first = true;
            for (Map.Entry<String, ?> e : all.entrySet()) {
                if (!first) sb.append('\n');
                first = false;
                sb.append(e.getKey()).append('=').append(String.valueOf(e.getValue()));
            }
        } catch (Throwable ignored) {
        }

        MatrixCursor c = new MatrixCursor(new String[]{"data"});
        c.addRow(new Object[]{sb.toString()});
        return c;
    }

    /**
     * 只允许目标应用（以及模块自己）读。
     * hook 代码跑在 Muse 进程里，所以调用方 uid 属于 com.facebook.aura。
     */
    private boolean callerAllowed(Context ctx) {
        try {
            int uid = android.os.Binder.getCallingUid();
            int myUid = android.os.Process.myUid();
            if (uid == myUid) return true;
            PackageManager pm = ctx.getPackageManager();
            String[] pkgs = pm.getPackagesForUid(uid);
            if (pkgs == null) return false;
            for (String p : pkgs) {
                if ("com.facebook.aura".equals(p)) return true;
            }
            return false;
        } catch (Throwable t) {
            // 判定失败时拒绝，宁可读不到也不要泄漏
            return false;
        }
    }

    @Override
    public String getType(Uri uri) {
        return "vnd.android.cursor.item/vnd.com.chuzhihang.musehokkaido.settings";
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null; // 只读
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        return 0; // 只读
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        return 0; // 只读
    }
}

package com.chuzhihang.musehokkaido.core;

import android.content.Context;

/**
 * hook 侧持有的 Application Context。
 *
 * 现代做法（ContentProvider）读设置需要 Context，而 hook 回调里拿不到。
 * 在 Application.attach 之后把 context 存起来，后面所有读取都走它。
 */
public final class ContextHolder {

    private static volatile Context app;

    private ContextHolder() {
    }

    public static void attach(Context ctx) {
        if (ctx == null) return;
        try {
            Context appCtx = ctx.getApplicationContext();
            app = appCtx == null ? ctx : appCtx;
        } catch (Throwable ignored) {
            app = ctx;
        }
    }

    public static Context get() {
        return app;
    }
}

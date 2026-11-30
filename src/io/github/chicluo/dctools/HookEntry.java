package io.github.chicluo.dctools;

import android.app.Activity;
import android.content.Context;

import java.lang.reflect.Method;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedModuleInterface;

/**
 * 舞立方 App 助手模块（libxposed API 102）。
 *
 * Vector 2.x 已迁移到 libxposed 新 API，老 de.robv.android.xposed 只剩空壳：
 * XposedHelpers.findAndHookMethod / XposedBridge.hookMethod 全都不存在。
 * 所以这里继承 XposedModule，用 hook(Executable).intercept(Hooker) 的写法。
 *
 * 目前做的事：
 *   1. App 每次 onResume，读一次 token 并导出到外部目录（免扫码登录）
 *   2. 在界面右侧叠一个 "DC" 悬浮入口，点开是模块面板
 */
public class HookEntry extends XposedModule {

    private static final String TAG = "DC-Tools";
    private static final String TARGET_PKG = "com.shenghuayule.dcbase";
    /** 上次写出的内容，避免每次 onResume 都重复写盘 */
    private static String sLastDump = "";

    @Override
    public void onPackageReady(XposedModuleInterface.PackageReadyParam param) {
        String pkg = param.getPackageName();
        if (!TARGET_PKG.equals(pkg)) {
            return;
        }
        XposedLog.bind(this);
        log(4, TAG, "package ready: " + pkg + " first=" + param.isFirstPackage());

        // App 默认关掉 WebView 远程调试，导致页面出问题时看不到 DOM。
        // 不能在这里调：onPackageReady 时 WebView 工厂还没初始化，
        // setWebContentsDebuggingEnabled 会抛 InvocationTargetException。
        // 挪到第一次 onResume（渲染 WebView 已经建好）再开，见 ResumeHooker。

        try {
            Method onResume = android.app.Activity.class.getDeclaredMethod("onResume");
            hook(onResume).intercept(new ResumeHooker());
            log(4, TAG, "onResume hooked");
        } catch (Throwable t) {
            log(6, TAG, "hook failed: " + t);
        }

        // 内嵌 H5（dancewebdemo-cdn）有两个毛病：路由进度条卡在 100% 不消失、
        // 重载时 hash 指向不存在的路由导致白屏。hook loadUrl，加载后注入修复脚本。
        try {
            Method loadUrl = android.webkit.WebView.class.getDeclaredMethod("loadUrl", String.class);
            hook(loadUrl).intercept(new LoadUrlHooker());
            log(4, TAG, "WebView.loadUrl(String) hooked");
        } catch (Throwable t) {
            log(6, TAG, "hook loadUrl failed: " + t);
        }

        // uni-app 有些路径走 loadUrl(String, Map) 这个重载，一并兜住
        try {
            Method loadUrl2 = android.webkit.WebView.class.getDeclaredMethod(
                    "loadUrl", String.class, java.util.Map.class);
            hook(loadUrl2).intercept(new LoadUrlHooker());
            log(4, TAG, "WebView.loadUrl(String,Map) hooked");
        } catch (Throwable t) {
            log(6, TAG, "hook loadUrl2 failed: " + t);
        }

        // 页面真正加载完再注入：loadUrl 刚调用时页面还是空的，注入会打在旧文档上
        try {
            Method onPageFinished = android.webkit.WebViewClient.class.getDeclaredMethod(
                    "onPageFinished", android.webkit.WebView.class, String.class);
            hook(onPageFinished).intercept(new PageFinishedHooker());
            log(4, TAG, "WebViewClient.onPageFinished hooked");
        } catch (Throwable t) {
            log(6, TAG, "hook onPageFinished failed: " + t);
        }
    }

    /** 页面加载完成 → 注入（此时文档已就绪，注入不会被打在旧页上）。 */
    private static final class PageFinishedHooker implements XposedInterface.Hooker {
        @Override
        public Object intercept(XposedInterface.Chain chain) throws Throwable {
            Object result = chain.proceed();
            try {
                Object wv = chain.getArg(0);
                Object url = chain.getArg(1);
                XposedLog.i(TAG, "onPageFinished " + url);
                if (wv instanceof android.webkit.WebView) {
                    WebFix.inject((android.webkit.WebView) wv);
                }
            } catch (Throwable ignored) {
                // 静默
            }
            return result;
        }
    }

    /** WebView 每次加载页面后注入修复脚本（脚本自身幂等）。 */
    private static final class LoadUrlHooker implements XposedInterface.Hooker {
        @Override
        public Object intercept(XposedInterface.Chain chain) throws Throwable {
            // 加载前先把错误的 hash 网址改掉，不依赖页面里的 JS 能不能跑
            try {
                Object arg0 = chain.getArg(0);
                if (arg0 instanceof String) {
                    String fixed = WebFix.fixUrl((String) arg0);
                    if (fixed != null && !fixed.equals(arg0)) {
                        Object[] args = chain.getArgs().toArray();
                        args[0] = fixed;
                        Object result = chain.proceed(args);
                        Object self2 = chain.getThisObject();
                        if (self2 instanceof android.webkit.WebView) {
                            WebFix.inject((android.webkit.WebView) self2);
                        }
                        return result;
                    }
                }
            } catch (Throwable ignored) {
                // 改 URL 失败就按原样走
            }
            Object result = chain.proceed();
            try {
                Object self = chain.getThisObject();
                if (self instanceof android.webkit.WebView) {
                    WebFix.inject((android.webkit.WebView) self);
                }
            } catch (Throwable ignored) {
                // 静默
            }
            return result;
        }
    }

    /** 打开 WebView 调试开关；失败不影响 App。只在第一次 onResume 调。 */
    private static boolean sWebDebugTried = false;

    private static void enableWebViewDebugging() {
        if (sWebDebugTried) {
            return;
        }
        sWebDebugTried = true;
        try {
            Class<?> wv = Class.forName("android.webkit.WebView");
            Method m = wv.getDeclaredMethod("setWebContentsDebuggingEnabled", boolean.class);
            m.setAccessible(true);
            m.invoke(null, Boolean.TRUE);
            XposedLog.i(TAG, "webview debugging = true");
        } catch (Throwable t) {
            XposedLog.e(TAG, "enable webview debugging failed: " + t);
        }
    }

    /** Activity.onResume 拦截：先放行，再同步 token、挂入口。 */
    private static final class ResumeHooker implements XposedInterface.Hooker {
        @Override
        public Object intercept(XposedInterface.Chain chain) throws Throwable {
            Object result = chain.proceed();
            try {
                Object self = chain.getThisObject();
                if (self instanceof Activity) {
                    Activity activity = (Activity) self;
                    HookEntry.enableWebViewDebugging();
                    // 内嵌 H5 在 hook 生效前可能就 loadUrl 完了，这里扫一遍 View 树兜底
                    try {
                        WebFix.injectInTree(activity.getWindow().getDecorView());
                    } catch (Throwable ignored2) {
                    }
                    syncToken(activity);
                    FloatingEntry.attach(activity);
                }
            } catch (Throwable ignored) {
                // 任何失败都不能影响 App 正常使用
            }
            return result;
        }
    }

    /** token 变了才写盘。 */
    private static void syncToken(Context ctx) {
        try {
            String raw = TokenStore.readRaw(ctx);
            if (raw == null || raw.isEmpty() || raw.equals(sLastDump)) {
                return;
            }
            sLastDump = raw;
            TokenStore.exportNow(ctx);
        } catch (Throwable ignored) {
            // 静默
        }
    }
}

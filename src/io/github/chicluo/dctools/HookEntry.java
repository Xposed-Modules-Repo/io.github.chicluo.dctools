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

        try {
            Method onResume = android.app.Activity.class.getDeclaredMethod("onResume");
            hook(onResume).intercept(new ResumeHooker());
            log(4, TAG, "onResume hooked");
        } catch (Throwable t) {
            log(6, TAG, "hook failed: " + t);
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

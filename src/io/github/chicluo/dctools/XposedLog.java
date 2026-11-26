package io.github.chicluo.dctools;

import io.github.libxposed.api.XposedModule;

/** 日志出口：各个类都要打日志，统一收在这里（XposedModule.log 是实例方法）。 */
final class XposedLog {

    private static XposedModule sModule;

    private XposedLog() {
    }

    static void bind(XposedModule module) {
        sModule = module;
    }

    static void i(String tag, String msg) {
        XposedModule m = sModule;
        if (m != null) {
            try {
                m.log(4, tag, msg);
            } catch (Throwable ignored) {
                // 日志失败无所谓
            }
        }
    }

    static void e(String tag, String msg) {
        XposedModule m = sModule;
        if (m != null) {
            try {
                m.log(6, tag, msg);
            } catch (Throwable ignored) {
                // 日志失败无所谓
            }
        }
    }
}

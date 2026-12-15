package io.github.sempercrescit.dyclean;

import android.app.Activity;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/**
 * 入口：只处理抖音进程。
 *
 * 思路：每次 Activity.onResume 时给界面挂一个 GlobalLayout 监听，布局完成后在
 * 视图树里找「抖音热榜」Tab 条，它上面的兄弟节点就是「猜你想搜」词块。
 */
public final class HookEntry implements IXposedHookLoadPackage {

    static void log(String msg) {
        try {
            XposedBridge.log("DYClean: " + msg);
        } catch (Throwable ignored) {
        }
    }

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lp) {
        if (lp == null || !Cfg.isTarget(lp.packageName)) return;
        log("injected into " + lp.packageName + " pid=" + android.os.Process.myPid());
        Diag.note("injected pkg=" + lp.packageName + " pid=" + android.os.Process.myPid());

        try {
            XposedHelpers.findAndHookMethod(Activity.class, "onResume", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    Object self = param.thisObject;
                    if (!(self instanceof Activity)) return;
                    if (!sSaidHi) {
                        sSaidHi = true;
                        Diag.toast((Activity) self, "抖音搜索净化 " + Cfg.VERSION + " 已注入");
                    }
                    try {
                        SearchCleaner.watch((Activity) self);
                    } catch (Throwable t) {
                        log("watch() failed: " + t);
                    }
                }
            });
        } catch (Throwable t) {
            log("hook Activity.onResume failed: " + t);
        }

        if (Cfg.DATA_SPY) {
            try {
                DataSpy.hook(lp.classLoader);
            } catch (Throwable t) {
                log("DataSpy failed: " + t);
            }
        }

    }

    private static volatile boolean sSaidHi;
}

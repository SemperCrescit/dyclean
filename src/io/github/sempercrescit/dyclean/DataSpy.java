package io.github.sempercrescit.dyclean;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedHelpers;

/**
 * 数据层探针：搜索页的 Lynx 卡片数据最终会变成 LynxTemplateData，
 * 这里抓一份含「猜你想」的 payload 落地，用来判断能不能在数据层直接把这一块摘掉。
 * 只记录、不改数据；抓满 2 份就停。
 */
final class DataSpy {

    private static int sDumps;
    private static int sHits;

    private DataSpy() {
    }

    static void hook(ClassLoader cl) {
        ctor(cl, String.class, "LynxTemplateData-String");
        ctor(cl, byte[].class, "LynxTemplateData-bytes");
        ctor(cl, java.util.Map.class, "LynxTemplateData-Map");
        ctor(cl, org.json.JSONObject.class, "LynxTemplateData-JSONObject");

        Class<?> td = null;
        try {
            td = Class.forName("com.lynx.tasm.LynxTemplateData", false, cl);
        } catch (Throwable t) {
            HookEntry.log("no LynxTemplateData in this package: " + t);
        }
        if (td != null) {
            method(cl, "com.lynx.tasm.LynxView", "updateData", new Class[]{td}, "LynxView.updateData");
        }
        method(cl, "com.lynx.tasm.LynxView", "renderTemplate", new Class[]{byte[].class}, "LynxView.renderTemplate");
    }

    private static void ctor(ClassLoader cl, final Class<?> param, final String tag) {
        try {
            XposedHelpers.findAndHookConstructor("com.lynx.tasm.LynxTemplateData", cl, param,
                    new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam p) {
                            if (p.args != null && p.args.length > 0) onPayload(p.args[0], tag);
                        }
                    });
        } catch (Throwable t) {
            HookEntry.log("spy miss " + tag);
        }
    }

    private static void method(ClassLoader cl, String cls, String name, Class<?>[] params, final String tag) {
        if (params == null) return;
        for (int i = 0; i < params.length; i++) {
            if (params[i] == null) return;
        }
        try {
            XposedHelpers.findAndHookMethod(cls, cl, name, params, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam p) {
                    if (p.args != null && p.args.length > 0) onPayload(p.args[0], tag);
                }
            });
            HookEntry.log("spy on " + tag);
        } catch (Throwable t) {
            // 签名对不上很正常，忽略
        }
    }

    private static void onPayload(Object o, String tag) {
        if (o == null) return;
        String s;
        try {
            if (o instanceof byte[]) {
                s = new String((byte[]) o, "UTF-8");
            } else {
                s = o.toString();
            }
        } catch (Throwable t) {
            return;
        }
        if (s == null || s.length() < 64) return;
        if (s.indexOf("猜你想") < 0 && s.indexOf("guess") < 0) return;
        synchronized (DataSpy.class) {
            sHits++;
            if (sDumps >= 2) return;
            sDumps++;
        }
        String path = Diag.writeRaw("payload-" + sDumps + "-" + tag + ".txt",
                s.length() > 1200000 ? s.substring(0, 1200000) : s);
        HookEntry.log("PAYLOAD hit=" + sHits + " tag=" + tag + " len=" + s.length() + " -> " + path);
    }
}

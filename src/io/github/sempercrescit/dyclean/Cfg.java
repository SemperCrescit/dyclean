package io.github.sempercrescit.dyclean;

import android.content.res.Resources;

/** 可调参数集中放这里。 */
final class Cfg {

    private Cfg() {
    }

    /** 作用域：抖音。 */
    static final String[] TARGET_PKGS = {
            "com.ss.android.ugc.aweme"
    };

    /** 用来锚定位置的文字：热榜 Tab 条。先精确匹配，再宽松匹配。 */
    static final String[] HOT_TITLES = {
            "抖音热榜", "热搜榜", "热榜"
    };

    /** 词块上方如果有一行小标题，一起隐藏。 */
    static final String[] BLOCK_TITLES = {
            "猜你想搜", "猜你想问", "大家都在搜", "搜索发现", "猜你在搜"
    };

    /** 一个「词块」至少包含多少个有文字的 TextView（防止误伤分隔线/标题）。 */
    static final int MIN_TEXTS = 4;

    static final String VERSION = "2.8";

    /** 已隐藏后隔多久全量复查一次（防页面重建）。 */
    static final long RESCAN_MS = 3000L;

    /** 诊断用吐司提示（正式版可关）。 */
    static final boolean TOAST = false;
    static final int MAX_TOASTS = 8;
    static final int MAX_DUMPS = 2;

    /** 成功后也导出一份结构（排查空白用，正式版关掉）。 */
    static final boolean DUMP_ON_SUCCESS = false;

    /** 数据层探针（只在排查阶段打开，正式用关掉）。 */
    static final boolean DATA_SPY = false;

    static boolean isTarget(String pkg) {
        if (pkg == null) return false;
        for (int i = 0; i < TARGET_PKGS.length; i++) {
            if (TARGET_PKGS[i].equals(pkg)) return true;
        }
        return false;
    }

    static int dp(int v) {
        try {
            float d = Resources.getSystem().getDisplayMetrics().density;
            return (int) (v * d + 0.5f);
        } catch (Throwable t) {
            return v * 3;
        }
    }
}

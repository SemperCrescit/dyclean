package io.github.sempercrescit.dyclean;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.widget.EditText;
import android.widget.TextView;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.WeakHashMap;

/** 定位 + 隐藏。 */
final class SearchCleaner {

    private static final long[] RETRY = {0L, 200L, 500L, 1000L, 1800L, 3000L, 5000L, 8000L, 12000L};
    private static final WeakHashMap<Activity, Boolean> WATCHED = new WeakHashMap<Activity, Boolean>();
    private static final WeakHashMap<Activity, Boolean> LAYOUT_HOOKED = new WeakHashMap<Activity, Boolean>();
    private static WeakReference<View> sBlock = new WeakReference<View>(null);
    private static long sLastTick;
    private static long sLastFullScan;
    private static final WeakHashMap<Activity, WeakReference<View>> LYNX_SCROLL =
            new WeakHashMap<Activity, WeakReference<View>>();
    private static final WeakHashMap<Activity, Long> SCROLL_LOOKUP_AT = new WeakHashMap<Activity, Long>();
    private static final WeakHashMap<Activity, WeakReference<View>> LYNX_PAGE =
            new WeakHashMap<Activity, WeakReference<View>>();
    private static long sCancelWindowStart;
    private static int sCancelCount;
    /** 只在「刚发生布局变化」之后的一小段时间里做逐帧检查，兼顾不闪和功耗。 */
    private static volatile long sScanUntil;

    private SearchCleaner() {
    }

    static void watch(final Activity act) {
        if (act == null) return;
        boolean first;
        synchronized (WATCHED) {
            first = !WATCHED.containsKey(act);
            if (first) WATCHED.put(act, Boolean.TRUE);
        }
        if (!first) return;
        sScanUntil = System.currentTimeMillis() + 3000L;

        Handler h = new Handler(Looper.getMainLooper());
        for (int i = 0; i < RETRY.length; i++) {
            final long delay = RETRY[i];
            h.postDelayed(new Runnable() {
                @Override
                public void run() {
                    try {
                        tick(act);
                    } catch (Throwable t) {
                        HookEntry.log("tick error: " + t);
                    }
                }
            }, delay);
        }
        hookLayout(act);
    }

    private static void hookLayout(final Activity act) {
        View decor;
        try {
            decor = act.getWindow().getDecorView();
        } catch (Throwable t) {
            return;
        }
        if (decor == null) return;
        synchronized (LAYOUT_HOOKED) {
            if (LAYOUT_HOOKED.containsKey(act)) return;
            LAYOUT_HOOKED.put(act, Boolean.TRUE);
        }
        ViewTreeObserver vto = decor.getViewTreeObserver();
        if (vto == null || !vto.isAlive()) return;
        vto.addOnGlobalLayoutListener(new ViewTreeObserver.OnGlobalLayoutListener() {
            @Override
            public void onGlobalLayout() {
                long now = System.currentTimeMillis();
                sScanUntil = now + 400L; // 这一帧就要在 preDraw 里处理
                if (now - sLastTick < 500L) return;
                sLastTick = now;
                try {
                    tick(act);
                } catch (Throwable t) {
                }
            }
        });
        hookPreDraw(act, decor);
    }

    /**
     * 绘制前拦截：只要这一帧检测到词块，就让这一帧不画（返回 false），
     * 抖音根本没机会把它显示出来，就不会有那 1 秒的闪现。
     */
    private static void hookPreDraw(final Activity act, View decor) {
        ViewTreeObserver vto = decor.getViewTreeObserver();
        if (vto == null || !vto.isAlive()) return;
        vto.addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override
            public boolean onPreDraw() {
                // 只对搜索类界面每帧检查，其他页面零开销
                if (!isSearchLike(act)) return true;
                if (System.currentTimeMillis() > sScanUntil) return true;
                boolean hid;
                try {
                    hid = hideBeforeDraw(act);
                } catch (Throwable t) {
                    return true;
                }
                if (!hid) return true;
                long now = System.currentTimeMillis();
                if (now - sCancelWindowStart > 1000L) {
                    sCancelWindowStart = now;
                    sCancelCount = 0;
                }
                if (sCancelCount >= 12) return true; // 护栏：万一抖起来也别把界面卡死
                sCancelCount++;
                return false;
            }
        });
    }

    private static boolean isSearchLike(Activity act) {
        String cn = act.getClass().getName().toLowerCase(java.util.Locale.US);
        return cn.indexOf("search") >= 0;
    }

    private static boolean hideBeforeDraw(Activity act) {
        View old = sBlock.get();
        if (old != null) {
            try {
                if (old.isAttachedToWindow() && old.getVisibility() == View.GONE) {
                    LynxHider.ensureShifted(old);
                    return false;
                }
            } catch (Throwable t) {
            }
        }
        View page = searchPage(act);
        if (page == null) return false;
        View grid = LynxHider.findGridIn(LynxHider.scanRoot(page), page);
        if (grid == null) return false;
        View wrapper = LynxHider.hideGrid(grid);
        if (wrapper == null) return false;
        sBlock = new WeakReference<View>(wrapper);
        Diag.dumpAfterHide(act, wrapper);
        Diag.toast(act, "已隐藏「猜你想搜」");
        try {
            return wrapper.isAttachedToWindow();
        } catch (Throwable t) {
            return false;
        }
    }

    /** 缓存当前界面的 Lynx 滚动容器；不是搜索中间页时按 800ms 节流避免狂扫。 */
    /** 取当前界面的「搜索中间页」容器；查到就缓存，查不到按 150ms 节流再试。 */
    private static View searchPage(Activity act) {
        View page = cachedPage(act);
        if (page != null) return page;
        View decor;
        try {
            decor = act.getWindow().getDecorView();
        } catch (Throwable t) {
            return null;
        }
        if (decor == null) return null;
        // 中间页容器比词块早出现得多，缓存住它就不用每帧扫全树
        View found = LynxHider.findIntermediateLimited(decor);
        if (found != null) {
            synchronized (LYNX_PAGE) {
                LYNX_PAGE.put(act, new WeakReference<View>(found));
            }
        }
        return found;
    }

    private static View cachedPage(Activity act) {
        WeakReference<View> ref;
        synchronized (LYNX_PAGE) {
            ref = LYNX_PAGE.get(act);
        }
        View v = ref == null ? null : ref.get();
        try {
            if (v != null && v.isAttachedToWindow() && v.getWidth() > 0) return v;
        } catch (Throwable t) {
        }
        return null;
    }
    private static void tick(Activity act) {
        View decor;
        try {
            decor = act.getWindow().getDecorView();
        } catch (Throwable t) {
            return;
        }
        if (decor == null || decor.getWidth() <= 0) return;

        long now = System.currentTimeMillis();
        // 已隐藏的块被重新显示就压回去；同时每隔 RESCAN_MS 全量复查，防页面重建
        View old = sBlock.get();
        if (old != null) {
            boolean attached = false;
            try {
                attached = old.isAttachedToWindow();
                if (attached) {
                    if (old.getVisibility() != View.GONE) {
                        old.setVisibility(View.GONE);
                        HookEntry.log("re-hide " + ViewScan.describe(old));
                    }
                    LynxHider.ensureShifted(old);
                }
            } catch (Throwable t) {
            }
            if (attached && now - sLastFullScan < Cfg.RESCAN_MS) return;
            if (!attached) sBlock = new WeakReference<View>(null);
        }
        sLastFullScan = now;

        // 路径 1：原生 TextView 渲染（老版本 / 其它入口）
        TextView hot = ViewScan.findText(decor, Cfg.HOT_TITLES, true);
        if (hot != null) {
            View block = locate(decor, hot);
            if (block != null) {
                block.setVisibility(View.GONE);
                sBlock = new WeakReference<View>(block);
                Diag.dumpAfterHide(act, block);
                Diag.toast(act, "已隐藏「猜你想搜」");
                HookEntry.log("HIDDEN " + ViewScan.describe(block)
                        + " textViews=" + ViewScan.countTextViews(block));
                return;
            }
        }

        // 路径 2：Lynx 动态页（搜索中间页）
        View lynx = null;
        try {
            lynx = LynxHider.hide(decor);
        } catch (Throwable t) {
            HookEntry.log("lynx hide error: " + t);
        }
        if (lynx != null) {
            sBlock = new WeakReference<View>(lynx);
            Diag.dumpAfterHide(act, lynx);
            Diag.toast(act, "已隐藏「猜你想搜」");
            return;
        }

        if (sBlock.get() != null) return; // 已经处理过，别重复报警
        if (searchBox(decor) != null) {
            Diag.toast(act, "中间页：没定位到词块");
            Diag.dump(act, "intermediate-no-grid", decor);
        }
    }

    /** 顶部区域里的输入框（搜索框）。 */
    private static View searchBox(View root) {
        ArrayList<View> all = ViewScan.bfs(root);
        int limit = (int) (root.getHeight() * 0.35f);
        for (int i = 0; i < all.size(); i++) {
            View v = all.get(i);
            if (!(v instanceof EditText)) continue;
            if (v.getVisibility() != View.VISIBLE || v.getWidth() <= 0) continue;
            if (v.getTop() > limit) continue;
            if (!v.isFocused()) {
                CharSequence t = ((EditText) v).getText();
                if (t == null || t.length() == 0) continue; // 没聚焦也没内容 -> 不算搜索框
            }
            return v;
        }
        return null;
    }

    // ---------------------------------------------------------------- 定位

    private static View locate(View root, TextView hot) {
        int rootW = root.getWidth();
        int rootH = root.getHeight();
        View row = ViewScan.rowOf(hot, rootW);

        View bySibling = siblingAbove(row, rootH);
        if (bySibling != null) return bySibling;

        return bandCandidate(root, row, rootW, rootH);
    }

    /** 策略 1：热榜 Tab 条正上方那个「有 4 条以上文字」的兄弟节点。 */
    private static View siblingAbove(View row, int rootH) {
        ViewParent p = row == null ? null : row.getParent();
        if (!(p instanceof ViewGroup)) return null;
        ViewGroup g = (ViewGroup) p;
        int idx = g.indexOfChild(row);
        if (idx <= 0) return null;

        for (int i = idx - 1; i >= 0; i--) {
            View c = g.getChildAt(i);
            if (c == null || c.getVisibility() == View.GONE) continue;
            if (c.getHeight() <= Cfg.dp(6)) continue;
            if (c.getBottom() > row.getTop() + Cfg.dp(16)) continue;
            if (c.getHeight() > rootH * 0.6f) continue;
            if (ViewScan.findEditText(c) != null) continue;
            if (ViewScan.containsLynx(c)) continue; // 含 Lynx 渲染的块交给 Lynx 路径处理
            if (ViewScan.countTextViews(c) < Cfg.MIN_TEXTS) continue;
            hideTitleAbove(g, i);
            return c;
        }
        return null;
    }

    /** 词块正上方若还有一行「猜你想搜」小标题，一并隐藏。 */
    private static void hideTitleAbove(ViewGroup g, int blockIdx) {
        int t = blockIdx - 1;
        if (t < 0) return;
        View title = g.getChildAt(t);
        if (title == null || title.getVisibility() == View.GONE) return;
        if (title.getHeight() > Cfg.dp(48)) return;
        if (ViewScan.countTextViews(title) > 2) return;
        TextView tv = firstTextView(title);
        if (tv == null) return;
        String s = ViewScan.textOf(tv);
        if (s == null) return;
        s = s.trim();
        for (int i = 0; i < Cfg.BLOCK_TITLES.length; i++) {
            if (s.equals(Cfg.BLOCK_TITLES[i]) || s.startsWith(Cfg.BLOCK_TITLES[i])) {
                title.setVisibility(View.GONE);
                HookEntry.log("HIDDEN title " + ViewScan.describe(title));
                return;
            }
        }
    }

    private static TextView firstTextView(View v) {
        ArrayList<View> all = ViewScan.bfs(v);
        for (int i = 0; i < all.size(); i++) {
            String t = ViewScan.textOf(all.get(i));
            if (t != null && t.trim().length() > 0) return (TextView) all.get(i);
        }
        return null;
    }

    /** 策略 2：几何兜底 —— 搜索框下沿到热榜 Tab 上沿之间、占满宽度且有多条文字的最大容器。 */
    private static View bandCandidate(View root, View row, int rootW, int rootH) {
        if (row == null) return null;
        EditText et = ViewScan.findEditText(root);
        int topLimit = et != null ? et.getBottom() : (int) (rootH * 0.05f);
        int bottomLimit = row.getTop();
        if (bottomLimit - topLimit < Cfg.dp(20)) return null;

        ArrayList<View> all = ViewScan.bfs(root);
        View best = null;
        long bestArea = 0;
        for (int i = 0; i < all.size(); i++) {
            View v = all.get(i);
            if (v == row || v == root) continue;
            if (!(v instanceof ViewGroup)) continue;
            int w = v.getWidth();
            int h = v.getHeight();
            if (w <= 0 || h <= 0) continue;
            if (w < rootW * 0.6f) continue;
            if (ViewScan.isSameOrAncestor(v, row)) continue;
            if (v.getTop() < topLimit - Cfg.dp(4)) continue;
            if (v.getBottom() > bottomLimit + Cfg.dp(4)) continue;
            if (h < Cfg.dp(24)) continue;
            if (ViewScan.findEditText(v) != null) continue;
            if (ViewScan.containsLynx(v)) continue;
            if (ViewScan.countTextViews(v) < Cfg.MIN_TEXTS) continue;
            long area = (long) w * (long) h;
            if (area > bestArea) {
                bestArea = area;
                best = v;
            }
        }
        return best;
    }
}

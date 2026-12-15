package io.github.sempercrescit.dyclean;

import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.WeakHashMap;

/**
 * 抖音搜索中间页是 Lynx 动态页（AnnieXLynxView），文字不是 TextView，
 * 但每个 Lynx 元素仍然是真实 Android View，由 Lynx 按绝对坐标摆放。
 *
 * 「猜你想搜」在那棵树里长这样（1440 宽的屏）：
 *   AndroidView [0,0,1440,518]              <- 外层，带 28px 内边距
 *     AndroidView [28,28,1412,518] child=8    <- 2 列 × 4 行，每格 692×123
 *   下面紧跟 [0,547,...] 的热榜 Tab + 列表
 *
 * 所以：找一个「宽度约整屏、子节点 6~14 个、高度一致、正好 2 列 × ≥3 行、
 * 每格约半宽」的容器 = 词块；隐藏它并把后面的兄弟节点上移，补掉空白。
 */
final class LynxHider {

    /** 记录每个被隐藏块需要上移的高度，Lynx 重渲染后可以再补一次。 */
    private static final WeakHashMap<View, Integer> SHIFT_H = new WeakHashMap<View, Integer>();

    private LynxHider() {
    }

    /** 成功返回被隐藏的外层 view，失败返回 null。 */
    static View hide(View root) {
        View page = findIntermediate(root);
        if (page == null) return null;      // 不是搜索中间页 -> 什么都不做
        View grid = findGrid(scanRoot(page), false, page);
        if (grid == null) return null;
        return hideGrid(grid);
    }

    /**
     * 扫描起点：有 Lynx 滚动容器就用它（快），没有就直接扫中间页。
     * 抖音换模板后这层滚动容器会消失，不能当硬依赖。
     */
    static View scanRoot(View page) {
        View scroll = findLynxScroll(page);
        return scroll != null ? scroll : page;
    }

    /** 隐藏网格并把它下面的内容上移；返回被隐藏的外层 view。 */
    static View hideGrid(View grid) {
        if (grid == null) return null;
        View wrapper = grid;
        ViewParent gp = grid.getParent();
        if (gp instanceof View) {
            View pv = (View) gp;
            // 外层往往还带着标题行（猜你想搜 / 换一换 / ⋮），比网格高一点点就一起收掉；
            // 高太多说明外层还装了别的内容（历史记录之类），那就不动它。
            if (pv.getHeight() > 0 && pv.getHeight() - grid.getHeight() <= Cfg.dp(80)) {
                wrapper = pv;
            }
        }
        int h = wrapper.getHeight();
        if (h <= 0) return null;

        wrapper.setVisibility(View.GONE);
        if (grid != wrapper) grid.setVisibility(View.GONE);
        synchronized (SHIFT_H) {
            SHIFT_H.put(wrapper, Integer.valueOf(h));
        }
        shiftBelow(wrapper, h);
        HookEntry.log("LYNX HIDDEN " + ViewScan.describe(wrapper) + " shift=" + h);
        return wrapper;
    }

    /** 在已知的 Lynx 滚动容器里浅扫一遍找网格（给 preDraw 每帧调用，必须快）。 */
    static View findGridIn(View root, View page) {
        return findGrid(root, true, page);
    }

    /** 搜索中间页容器（SearchIntermediateView）。找不到就什么都不做，避免误伤结果页。 */
    static View findIntermediate(View root) {
        return findIntermediate(root, false);
    }

    /** 搜索结果页也要每帧跑，这里用浅层扫描，够用且便宜。 */
    static View findIntermediateLimited(View root) {
        return findIntermediate(root, true);
    }

    private static View findIntermediate(View root, boolean shallow) {
        ArrayList<View> all = shallow
                ? ViewScan.bfsLimited(root, 30, 1200)
                : ViewScan.bfs(root);
        for (int i = 0; i < all.size(); i++) {
            View v = all.get(i);
            if (v.getClass().getName().indexOf("Intermediate") < 0) continue;
            if (v.getWidth() <= 0 || v.getVisibility() != View.VISIBLE) continue;
            return v;
        }
        return null;
    }

    /** Lynx 的滚动容器（内容根节点在它下面）。 */
    static View findLynxScroll(View page) {
        ArrayList<View> all = ViewScan.bfs(page);
        View best = null;
        long bestArea = 0;
        for (int i = 0; i < all.size(); i++) {
            View v = all.get(i);
            if (!v.getClass().getName().endsWith("AndroidScrollView")) continue;
            if (v.getTop() < -4 || v.getWidth() <= 0 || v.getHeight() <= 0) continue;
            long area = (long) v.getWidth() * (long) v.getHeight();
            if (area > bestArea) {
                bestArea = area;
                best = v;
            }
        }
        return best;
    }

    private static View findGrid(View root, boolean shallow, View page) {
        int w = page != null && page.getWidth() > 0 ? page.getWidth() : root.getWidth();
        int h = page != null && page.getHeight() > 0 ? page.getHeight() : root.getHeight();
        if (w <= 0 || h <= 0) return null;
        int pageTop = page != null ? screenTop(page) : 0;

        ArrayList<View> all = shallow
                ? ViewScan.bfsLimited(root, 18, 2500)
                : ViewScan.bfs(root);
        View best = null;
        int bestTop = Integer.MAX_VALUE;
        for (int i = 0; i < all.size(); i++) {
            View v = all.get(i);
            if (!(v instanceof ViewGroup)) continue;
            if (!v.getClass().getName().startsWith("com.lynx.tasm.behavior.ui")) continue;
            if (v.getVisibility() == View.GONE) continue;
            ViewGroup g = (ViewGroup) v;
            int n = g.getChildCount();
            if (n < 6 || n > 14) continue;
            int cw = v.getWidth();
            int ch = v.getHeight();
            if (cw < w * 0.85f || ch <= 0 || ch > h * 0.5f) continue;
            // 词块一定在页面顶部区域；tab 里的视频瀑布流都不在这里
            int vt = screenTop(v) - pageTop;
            if (vt < 0 || vt > h * 0.42f) continue;
            // 明确排除 ViewPager（搜索结果 tab 的内容）里的网格，防止误伤
            if (hasAncestorClass(v, "ViewPager")) continue;

            // 只统计"约半宽"的格子，忽略混在里面的「⋮」小按钮之类
            int cells = 0;
            int minH = Integer.MAX_VALUE;
            int maxH = 0;
            HashSet<Integer> tops = new HashSet<Integer>();
            HashSet<Integer> lefts = new HashSet<Integer>();
            for (int k = 0; k < n; k++) {
                View c = g.getChildAt(k);
                if (c == null || c.getVisibility() != View.VISIBLE) continue;
                int cw2 = c.getWidth();
                int ch2 = c.getHeight();
                if (cw2 <= 0 || ch2 <= 0) continue;
                if (cw2 < cw * 0.42f || cw2 > cw * 0.58f) continue;
                cells++;
                if (ch2 < minH) minH = ch2;
                if (ch2 > maxH) maxH = ch2;
                tops.add(Integer.valueOf(c.getTop()));
                lefts.add(Integer.valueOf(c.getLeft()));
            }
            if (cells < 6) continue;        // 至少 6 个词格
            if (maxH > minH * 1.4f) continue; // 格子高度一致
            if (tops.size() < 3) continue;   // 至少 3 行
            if (lefts.size() != 2) continue; // 正好 2 列

            int top = screenTop(v);
            if (top < bestTop) {
                bestTop = top;
                best = v;
            }
        }
        return best;
    }

    /**
     * 把词块后面的兄弟节点整体上移 -h。幂等：Lynx 重渲染/重排后
     * translation 会被重置，这里按目标值比对，不对就再设一次。
     */
    private static void shiftBelow(View wrapper, int h) {
        ViewParent p = wrapper.getParent();
        if (!(p instanceof ViewGroup)) return;
        ViewGroup g = (ViewGroup) p;
        int bottom = wrapper.getBottom();
        float target = -h;
        for (int i = 0; i < g.getChildCount(); i++) {
            View c = g.getChildAt(i);
            if (c == null || c == wrapper) continue;
            if (c.getTop() < bottom - Cfg.dp(12)) continue;
            try {
                if (Math.abs(c.getTranslationY() - target) < 0.5f) continue;
                c.setTranslationY(target);
            } catch (Throwable t) {
            }
        }
    }

    /** 已隐藏的块如果被 Lynx 重新排版（位移被重置），把上移补回去。 */
    static void ensureShifted(View wrapper) {
        if (wrapper == null) return;
        Integer h;
        synchronized (SHIFT_H) {
            h = SHIFT_H.get(wrapper);
        }
        if (h == null || h.intValue() <= 0) {
            int v = wrapper.getHeight();
            if (v <= 0) return;
            h = Integer.valueOf(v);
        }
        shiftBelow(wrapper, h.intValue());
    }

    private static int screenTop(View v) {
        int[] xy = new int[2];
        try {
            v.getLocationOnScreen(xy);
        } catch (Throwable t) {
            return v.getTop();
        }
        return xy[1];
    }

    private static boolean hasAncestorClass(View v, String key) {
        View cur = v;
        for (int i = 0; i < 80 && cur != null; i++) {
            if (cur.getClass().getName().indexOf(key) >= 0) return true;
            ViewParent p = cur.getParent();
            if (!(p instanceof View)) return false;
            cur = (View) p;
        }
        return false;
    }
}

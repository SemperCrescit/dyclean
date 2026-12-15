package io.github.sempercrescit.dyclean;

import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.EditText;
import android.widget.TextView;

import java.util.ArrayList;

/** 视图树上的只读工具方法。 */
final class ViewScan {

    private ViewScan() {
    }

    static String textOf(View v) {
        if (!(v instanceof TextView)) return null;
        try {
            CharSequence cs = ((TextView) v).getText();
            return cs == null ? null : cs.toString();
        } catch (Throwable t) {
            return null;
        }
    }

    static String classOf(View v) {
        return v == null ? "null" : v.getClass().getName();
    }

    static String idOf(View v) {
        if (v == null) return "-";
        int id = v.getId();
        if (id == View.NO_ID) return "-";
        try {
            return v.getResources().getResourceEntryName(id) + "@0x" + Integer.toHexString(id);
        } catch (Throwable t) {
            return "0x" + Integer.toHexString(id);
        }
    }

    static String describe(View v) {
        if (v == null) return "null";
        return classOf(v) + " id=" + idOf(v) + " [" + v.getLeft() + "," + v.getTop() + ","
                + v.getRight() + "," + v.getBottom() + "] vis=" + v.getVisibility();
    }

    /** 广度优先收集整棵树（带上限，避免病态界面卡住）。 */
    static ArrayList<View> bfs(View root) {
        ArrayList<View> out = new ArrayList<View>();
        if (root == null) return out;
        ArrayList<View> queue = new ArrayList<View>();
        ArrayList<Integer> depth = new ArrayList<Integer>();
        queue.add(root);
        depth.add(Integer.valueOf(0));
        int head = 0;
        while (head < queue.size() && out.size() < 3000) {
            View v = queue.get(head);
            int d = depth.get(head).intValue();
            head++;
            if (v == null) continue;
            out.add(v);
            if (d >= 60 || !(v instanceof ViewGroup)) continue;
            ViewGroup g = (ViewGroup) v;
            int n;
            try {
                n = g.getChildCount();
            } catch (Throwable t) {
                continue;
            }
            for (int i = 0; i < n; i++) {
                try {
                    View c = g.getChildAt(i);
                    if (c == null) continue;
                    queue.add(c);
                    depth.add(Integer.valueOf(d + 1));
                } catch (Throwable t) {
                    // 有的自定义 ViewGroup 在异常状态下会抛，忽略
                }
            }
        }
        return out;
    }

    /** 按 keys 的先后顺序找第一个匹配的可见 TextView。 */
    /** 只扫到指定层数的浅层 BFS（每帧都要跑，必须便宜）。 */
    static ArrayList<View> bfsLimited(View root, int maxDepth, int maxNodes) {
        ArrayList<View> out = new ArrayList<View>();
        if (root == null) return out;
        ArrayList<View> queue = new ArrayList<View>();
        ArrayList<Integer> depth = new ArrayList<Integer>();
        queue.add(root);
        depth.add(Integer.valueOf(0));
        int head = 0;
        while (head < queue.size() && out.size() < maxNodes) {
            View v = queue.get(head);
            int d = depth.get(head).intValue();
            head++;
            if (v == null) continue;
            out.add(v);
            if (d >= maxDepth || !(v instanceof ViewGroup)) continue;
            ViewGroup g = (ViewGroup) v;
            int n;
            try {
                n = g.getChildCount();
            } catch (Throwable t) {
                continue;
            }
            for (int i = 0; i < n; i++) {
                try {
                    View c = g.getChildAt(i);
                    if (c == null) continue;
                    queue.add(c);
                    depth.add(Integer.valueOf(d + 1));
                } catch (Throwable t) {
                }
            }
        }
        return out;
    }

    static TextView findText(View root, String[] keys, boolean visibleOnly) {
        ArrayList<View> all = bfs(root);
        for (int k = 0; k < keys.length; k++) {
            String key = keys[k];
            for (int i = 0; i < all.size(); i++) {
                View v = all.get(i);
                if (visibleOnly && v.getVisibility() != View.VISIBLE) continue;
                if (v.getWidth() <= 0) continue;
                String t = textOf(v);
                if (t == null) continue;
                t = t.trim();
                if (t.length() == 0) continue;
                if (t.equals(key) || t.startsWith(key)) return (TextView) v;
            }
        }
        return null;
    }

    static int countTextViews(View v) {
        ArrayList<View> all = bfs(v);
        int n = 0;
        for (int i = 0; i < all.size(); i++) {
            String t = textOf(all.get(i));
            if (t != null && t.trim().length() > 0) {
                n++;
                if (n > 200) break;
            }
        }
        return n;
    }

    static EditText findEditText(View root) {
        ArrayList<View> all = bfs(root);
        for (int i = 0; i < all.size(); i++) {
            View v = all.get(i);
            if (v instanceof EditText && v.getVisibility() == View.VISIBLE && v.getWidth() > 0) {
                return (EditText) v;
            }
        }
        return null;
    }

    /** 从某个子控件往上爬到「占满宽度的那一行」。 */
    static View rowOf(View v, int rootW) {
        View cur = v;
        for (int i = 0; i < 10 && cur != null; i++) {
            if (cur.getWidth() >= rootW * 0.7f) return cur;
            ViewParent p = cur.getParent();
            if (!(p instanceof View)) return cur;
            cur = (View) p;
        }
        return cur;
    }

    /** 子树里是否有 Lynx 渲染出来的视图（说明这块不是原生控件）。 */
    static boolean containsLynx(View v) {
        ArrayList<View> all = bfsLimited(v, 6, 150);
        for (int i = 0; i < all.size(); i++) {
            String cn = all.get(i).getClass().getName();
            if (cn.startsWith("com.lynx.") || cn.indexOf("AnnieX") >= 0) return true;
        }
        return false;
    }

    /** a 是否是 v 的祖先（含自身）。 */
    static boolean isSameOrAncestor(View a, View v) {
        View cur = v;
        for (int i = 0; i < 80 && cur != null; i++) {
            if (cur == a) return true;
            ViewParent p = cur.getParent();
            if (!(p instanceof View)) return false;
            cur = (View) p;
        }
        return false;
    }
}

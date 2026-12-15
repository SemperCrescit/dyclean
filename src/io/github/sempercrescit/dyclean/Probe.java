package io.github.sempercrescit.dyclean;

import android.view.View;
import android.view.ViewGroup;

import java.util.ArrayList;

/** 把视图树序列化成文本（写日志 / 写文件共用）。 */
final class Probe {

    private Probe() {
    }

    static void dumpTreeTo(StringBuilder sb, View root) {
        ArrayList<View> queue = new ArrayList<View>();
        ArrayList<Integer> depth = new ArrayList<Integer>();
        queue.add(root);
        depth.add(Integer.valueOf(0));
        int head = 0;
        int lines = 0;
        while (head < queue.size() && lines < 700) {
            View v = queue.get(head);
            int d = depth.get(head).intValue();
            head++;
            lines++;
            for (int i = 0; i < d && i < 40; i++) sb.append("  ");
            sb.append(ViewScan.classOf(v).replace("android.widget.", "w.").replace("android.view.", "v."));
            sb.append(" id=").append(ViewScan.idOf(v));
            sb.append(" [").append(v.getLeft()).append(',').append(v.getTop()).append(',')
                    .append(v.getRight()).append(',').append(v.getBottom()).append(']');
            sb.append(" vis=").append(v.getVisibility());
            sb.append(" child=").append(v instanceof ViewGroup ? ((ViewGroup) v).getChildCount() : 0);
            String t = ViewScan.textOf(v);
            if (t != null && t.length() > 0) {
                String s = t.replace('\n', ' ');
                sb.append(" text=\"").append(s.length() > 26 ? s.substring(0, 26) + "..." : s).append('"');
            }
            sb.append('\n');
            if (d < 60 && v instanceof ViewGroup) {
                ViewGroup g = (ViewGroup) v;
                for (int i = 0; i < g.getChildCount(); i++) {
                    View c = g.getChildAt(i);
                    if (c == null) continue;
                    queue.add(c);
                    depth.add(Integer.valueOf(d + 1));
                }
            }
        }
        sb.append("--- ").append(lines).append(" views dumped ---\n");
    }

    /** 递归（真实嵌套）打印，专门用来分析父子关系。 */
    static void dumpTreeRecursive(StringBuilder sb, View v, int depth, int[] counter) {
        if (v == null || depth > 30 || counter[0] > 500) return;
        counter[0]++;
        for (int i = 0; i < depth; i++) sb.append("  ");
        sb.append(ViewScan.classOf(v).replace("android.widget.", "w.").replace("android.view.", "v."));
        sb.append(" id=").append(ViewScan.idOf(v));
        sb.append(" [").append(v.getLeft()).append(',').append(v.getTop()).append(',')
                .append(v.getRight()).append(',').append(v.getBottom()).append(']');
        sb.append(" vis=").append(v.getVisibility());
        sb.append(" ty=").append((int) v.getTranslationY());
        int ch = v instanceof ViewGroup ? ((ViewGroup) v).getChildCount() : 0;
        sb.append(" ch=").append(ch);
        String t = ViewScan.textOf(v);
        if (t != null && t.length() > 0) {
            String str = t.replace('\n', ' ');
            sb.append(" text=\"").append(str.length() > 26 ? str.substring(0, 26) + "..." : str).append('"');
        }
        sb.append('\n');
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                dumpTreeRecursive(sb, g.getChildAt(i), depth + 1, counter);
            }
        }
    }
}

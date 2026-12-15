package io.github.sempercrescit.dyclean;

import android.app.Activity;
import android.view.View;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.WeakHashMap;

/** 吐司提示 + 把诊断信息写到能取回的文件里。 */
final class Diag {

    private static final WeakHashMap<Activity, Integer> TOASTED = new WeakHashMap<Activity, Integer>();
    private static final WeakHashMap<Activity, Integer> DUMPS = new WeakHashMap<Activity, Integer>();
    private static final String[] CANDIDATE_DIRS = {
            "/sdcard/Download/DSH-Go/dyclean"
    };

    private static String sLastMsg = "";
    private static long sLastToastAt;
    private static String sDumpDir;

    private Diag() {
    }

    static void toast(final Activity act, final String msg) {
        if (!Cfg.TOAST || act == null) return;
        long now = System.currentTimeMillis();
        if (msg.equals(sLastMsg) && now - sLastToastAt < 1500L) return;
        synchronized (TOASTED) {
            Integer o = TOASTED.get(act);
            int n = o == null ? 0 : o.intValue();
            if (n >= Cfg.MAX_TOASTS) return;
            TOASTED.put(act, Integer.valueOf(n + 1));
        }
        sLastMsg = msg;
        sLastToastAt = now;
        act.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                try {
                    Toast.makeText(act.getApplicationContext(), msg, Toast.LENGTH_LONG).show();
                } catch (Throwable t) {
                }
            }
        });
    }

    /** 追加一行状态（每个进程写一次也行，方便确认模块到底有没有跑起来）。 */
    static void note(String text) {
        SimpleDateFormat f = new SimpleDateFormat("MM-dd HH:mm:ss", Locale.US);
        append("status.txt", "[" + f.format(new Date()) + "] " + text + "\n");
    }

    /** 原样写一段内容（抓到的 JSON 之类），返回落盘路径。 */
    static String writeRaw(String name, String text) {
        if (text == null) return null;
        return append(name, text);
    }

    static void dump(Activity act, String reason, View root) {
        if (act == null || root == null) return;
        synchronized (DUMPS) {
            Integer o = DUMPS.get(act);
            int n = o == null ? 0 : o.intValue();
            if (n >= Cfg.MAX_DUMPS) return;
            DUMPS.put(act, Integer.valueOf(n + 1));
        }
        StringBuilder sb = new StringBuilder(32768);
        sb.append("==== reason=").append(reason).append('\n');
        sb.append("when=").append(new Date().toString()).append('\n');
        sb.append("module=").append(Cfg.VERSION).append('\n');
        sb.append("activity=").append(act.getClass().getName()).append('\n');
        sb.append("decor=").append(ViewScan.classOf(root)).append('\n');
        Probe.dumpTreeTo(sb, root);
        String text = sb.toString();

        SimpleDateFormat f = new SimpleDateFormat("MMdd-HHmmss", Locale.US);
        String path = append("dump-" + f.format(new Date()) + "-" + reason + ".txt", text);
        HookEntry.log("DUMP reason=" + reason + " -> " + (path == null ? "logcat only" : path));
        if (path != null) {
            Diag.toast(act, "已导出视图树到 DSH-Go/dyclean");
        }
        // 无论如何也往 logcat 打一份（LSPosed 日志页可见）
        int printed = 0;
        String[] lines = text.split("\n");
        for (int i = 0; i < lines.length && printed < 120; i++, printed++) {
            HookEntry.log(lines[i]);
        }
    }

    private static String append(String name, String text) {
        File dir = dir();
        if (dir == null) return null;
        try {
            File f = new File(dir, name);
            FileOutputStream fos = new FileOutputStream(f, true);
            try {
                fos.write(text.getBytes("UTF-8"));
            } finally {
                fos.close();
            }
            return f.getAbsolutePath();
        } catch (Throwable t) {
            HookEntry.log("write " + name + " failed: " + t);
            return null;
        }
    }

    private static File dir() {
        if (sDumpDir != null) return new File(sDumpDir);
        for (int i = 0; i < CANDIDATE_DIRS.length; i++) {
            File d = new File(CANDIDATE_DIRS[i]);
            try {
                if (!d.exists() && !d.mkdirs()) continue;
                File probe = new File(d, ".w");
                FileOutputStream fos = new FileOutputStream(probe, false);
                fos.write(1);
                fos.close();
                probe.delete();
                sDumpDir = d.getAbsolutePath();
                return d;
            } catch (Throwable t) {
                HookEntry.log("dir " + d + " not writable: " + t);
            }
        }
        return null;
    }

    private static final WeakHashMap<Activity, Boolean> AFTER_HIDE = new WeakHashMap<Activity, Boolean>();

    /** 隐藏成功之后，把真实嵌套结构 + 隐藏节点的祖先链写一份，用来分析怎么把空白也去掉。 */
    static void dumpAfterHide(final Activity act, final View hidden) {
        if (!Cfg.DUMP_ON_SUCCESS || act == null || hidden == null) return;
        synchronized (AFTER_HIDE) {
            if (AFTER_HIDE.containsKey(act)) return;
            AFTER_HIDE.put(act, Boolean.TRUE);
        }
        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(new Runnable() {
            @Override
            public void run() {
                try {
                    View decor = act.getWindow().getDecorView();
                    StringBuilder sb = new StringBuilder(65536);
                    sb.append("==== reason=hidden-ok\n");
                    sb.append("when=").append(new Date().toString()).append('\n');
                    sb.append("module=").append(Cfg.VERSION).append('\n');
                    sb.append("activity=").append(act.getClass().getName()).append('\n');
                    sb.append("-- 祖先链 --\n");
                    View cur = hidden;
                    for (int i = 0; i < 14 && cur != null; i++) {
                        sb.append("anc[").append(i).append("] ").append(ViewScan.describe(cur))
                                .append(" ty=").append((int) cur.getTranslationY())
                                .append(" ch=").append(cur instanceof android.view.ViewGroup
                                        ? ((android.view.ViewGroup) cur).getChildCount() : 0)
                                .append('\n');
                        android.view.ViewParent p = cur.getParent();
                        cur = p instanceof View ? (View) p : null;
                    }
                    sb.append("-- 真实嵌套树 --\n");
                    Probe.dumpTreeRecursive(sb, decor, 0, new int[]{0});
                    String path = append("hidden-ok-" + System.currentTimeMillis() + ".txt", sb.toString());
                    HookEntry.log("hidden-ok dump -> " + path);
                } catch (Throwable t) {
                    HookEntry.log("dumpAfterHide error " + t);
                }
            }
        }, 700L);
    }
}

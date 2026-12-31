package com.example.budgetapp.util.autotrack;

import android.accessibilityservice.AccessibilityService;
import android.graphics.Rect;
import android.os.Build;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import java.util.ArrayList;
import java.util.List;

/**
 * 多窗口无障碍根节点优选器。
 *
 * <p>在分屏、小窗、HyperOS 悬浮层/弹窗叠加场景下，{@link AccessibilityService#getRootInActiveWindow()}
 * 可能返回空窗口、系统栏或非前台应用的遮罩层。此类遍历 {@code getWindows()}，
 * 优先选择文本节点最丰富的应用窗口根节点（不限制应用包名，任意 App 均可被选中）；
 * 失败时安全回退到 active window。</p>
 */
public final class AccessibilityRootSelector {

    private static final int MAX_SCORE_NODES = 60;
    private static final int MAX_SCORE_DEPTH = 10;

    private AccessibilityRootSelector() {
    }

    /**
     * 为自动记账扫描挑选最佳窗口根节点。
     *
     * @param service     当前无障碍服务
     * @param selfPackage 本应用包名（将被排除）
     * @return 最合适的根节点，找不到时返回 {@code null}
     */
    public static AccessibilityNodeInfo pickBestRoot(
            AccessibilityService service,
            String selfPackage) {
        if (service == null) return null;

        AccessibilityNodeInfo bestRoot = null;
        int bestScore = -1;

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            try {
                List<AccessibilityWindowInfo> windows = service.getWindows();
                if (windows != null) {
                    for (AccessibilityWindowInfo win : windows) {
                        if (win == null) continue;
                        try {
                            if (win.getType() != AccessibilityWindowInfo.TYPE_APPLICATION) continue;
                            AccessibilityNodeInfo root = win.getRoot();
                            if (root == null) continue;

                            String pkg = root.getPackageName() != null ? root.getPackageName().toString() : "";
                            if (isExcludedPackage(pkg, selfPackage)) {
                                recycleQuietly(root);
                                continue;
                            }

                            int score = scoreRoot(root, win.isActive(), win.isFocused());
                            if (score > bestScore) {
                                recycleQuietly(bestRoot);
                                bestRoot = root;
                                bestScore = score;
                            } else {
                                recycleQuietly(root);
                            }
                        } finally {
                            recycleWindowQuietly(win);
                        }
                    }
                }
            } catch (Throwable ignored) {
                // 个别 ROM 在切屏瞬间 getWindows() 可能抛异常，回退到 getRootInActiveWindow()
            }
        }

        if (bestRoot != null) {
            return bestRoot;
        }
        try {
            AccessibilityNodeInfo fallback = service.getRootInActiveWindow();
            if (fallback == null) return null;
            CharSequence p = fallback.getPackageName();
            String pkg = p == null ? "" : p.toString();
            if (isExcludedPackage(pkg, selfPackage)) {
                recycleQuietly(fallback);
                return null;
            }
            return fallback;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static boolean isExcludedPackage(String pkg, String selfPackage) {
        return pkg == null || pkg.isEmpty()
                || pkg.equals(selfPackage)
                || AutoTrackPackagePolicy.isCoreSystemSkipPackage(pkg);
    }

    /**
     * 单个窗口的纯数据快照，用于把多窗口遮挡筛选逻辑与 Android 框架对象解耦，便于 JVM 单测。
     */
    public static final class WindowSnapshot {
        public final int layer;
        public final boolean targetPackage;
        public final String packageName;
        public final int type;
        public final boolean active;
        public final int left;
        public final int top;
        public final int right;
        public final int bottom;

        public WindowSnapshot(int layer, boolean targetPackage,
                              int left, int top, int right, int bottom) {
            this(layer, targetPackage, "", 0, false, left, top, right, bottom);
        }

        public WindowSnapshot(int layer, String packageName, int type, boolean active,
                              int left, int top, int right, int bottom) {
            this.layer = layer;
            this.targetPackage = false;
            this.packageName = packageName == null ? "" : packageName;
            this.type = type;
            this.active = active;
            this.left = left;
            this.top = top;
            this.right = right;
            this.bottom = bottom;
        }

        private WindowSnapshot(int layer, boolean targetPackage, String packageName, int type,
                               boolean active, int left, int top, int right, int bottom) {
            this.layer = layer;
            this.targetPackage = targetPackage;
            this.packageName = packageName == null ? "" : packageName;
            this.type = type;
            this.active = active;
            this.left = left;
            this.top = top;
            this.right = right;
            this.bottom = bottom;
        }
    }

    /**
     * 纯逻辑：根据窗口快照计算位于目标应用窗口之上的其他窗口（遮挡区）屏幕矩形。
     * 目标应用取所有匹配窗口中 layer 最大者；同包名的上层窗口（如应用自己的弹窗）不算遮挡。
     */
    public static List<int[]> computeOverlayRects(List<WindowSnapshot> windows) {
        List<int[]> out = new ArrayList<>();
        if (windows == null || windows.isEmpty()) return out;
        int targetLayer = -1;
        for (WindowSnapshot w : windows) {
            if (w == null || !w.targetPackage) continue;
            targetLayer = Math.max(targetLayer, w.layer);
        }
        if (targetLayer < 0) return out;
        for (WindowSnapshot w : windows) {
            if (w == null || w.layer <= targetLayer || w.targetPackage) continue;
            if (w.right > w.left && w.bottom > w.top) {
                out.add(new int[]{w.left, w.top, w.right, w.bottom});
            }
        }
        return out;
    }

    /** 主应用窗口与对应上层遮挡区的同帧快照（仅 root 需由调用方在 API < 33 时 recycle）。 */
    public static final class PrimaryWindowSelection {
        public final AccessibilityNodeInfo root;
        public final String packageName;
        public final List<Rect> overlayRects;

        public PrimaryWindowSelection(AccessibilityNodeInfo root, String packageName, List<Rect> overlayRects) {
            this.root = root;
            this.packageName = packageName == null ? "" : packageName;
            this.overlayRects = overlayRects == null ? java.util.Collections.emptyList() : overlayRects;
        }
    }

    /** 选出面积最大的非本应用 TYPE_APPLICATION 窗口作为主窗口（供遮挡与节点采集同口径复用）。 */
    private static WindowSnapshot findPrimaryAppWindow(List<WindowSnapshot> windows, String selfPackage) {
        if (windows == null || windows.isEmpty()) return null;
        WindowSnapshot primary = null;
        long primaryArea = -1L;
        for (WindowSnapshot w : windows) {
            if (w == null) continue;
            if (w.type != AccessibilityWindowInfo.TYPE_APPLICATION) continue;
            if (w.packageName == null || w.packageName.isEmpty()) continue;
            if (selfPackage != null && !selfPackage.isEmpty() && selfPackage.equals(w.packageName)) continue;
            long area = (long) Math.max(0, w.right - w.left) * Math.max(0, w.bottom - w.top);
            if (area <= 0L) continue;
            if (primary == null || area > primaryArea
                    || (area == primaryArea && w.active && !primary.active)) {
                primary = w;
                primaryArea = area;
            }
        }
        return primary;
    }

    /**
     * 纯逻辑：不知道目标应用包名时（如快捷截屏），从当前窗口里选出面积最大的非本应用应用窗口作为主窗口，
     * 再把位于其上的其他窗口（小窗/悬浮窗/系统栏）算作遮挡区。
     * 小窗里的商品价格（如闲鱼小窗的「¥0.01 2人小刀价」）会被 OCR 误当成账单金额。
     */
    public static List<int[]> computeOverlayRectsForPrimaryApp(List<WindowSnapshot> windows,
                                                                 String selfPackage) {
        WindowSnapshot primary = findPrimaryAppWindow(windows, selfPackage);
        if (primary == null) return new ArrayList<>();
        List<WindowSnapshot> marked = new ArrayList<>(windows.size());
        for (WindowSnapshot w : windows) {
            if (w == null) continue;
            boolean target = primary.packageName.equals(w.packageName)
                    && w.type == AccessibilityWindowInfo.TYPE_APPLICATION;
            marked.add(new WindowSnapshot(w.layer, target, w.left, w.top, w.right, w.bottom));
        }
        return computeOverlayRects(marked);
    }

    /**
     * 单次 {@code getWindows()} 调用同时返回面积最大的主应用窗口根节点及其上层遮挡区，
     * 保证快捷截屏的遮挡过滤与节点校对来自同一个主窗口（避免小窗获焦时串字）。
     */
    public static PrimaryWindowSelection pickPrimaryAppWindowAndOverlays(AccessibilityService service,
                                                                         String selfPackage) {
        if (service == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP) {
            return new PrimaryWindowSelection(null, "", java.util.Collections.emptyList());
        }
        List<WindowSnapshot> snapshots = new ArrayList<>();
        List<AccessibilityNodeInfo> retainedRoots = new ArrayList<>();
        try {
            List<AccessibilityWindowInfo> windows = service.getWindows();
            if (windows == null || windows.isEmpty()) {
                return new PrimaryWindowSelection(null, "", java.util.Collections.emptyList());
            }
            for (AccessibilityWindowInfo win : windows) {
                if (win == null) continue;
                AccessibilityNodeInfo root = null;
                boolean kept = false;
                try {
                    String pkg = "";
                    root = win.getRoot();
                    if (root != null) {
                        CharSequence p = root.getPackageName();
                        pkg = p == null ? "" : p.toString();
                    }
                    Rect bounds = new Rect();
                    try {
                        win.getBoundsInScreen(bounds);
                    } catch (Throwable ignored) {
                    }
                    WindowSnapshot snap = new WindowSnapshot(win.getLayer(), pkg, win.getType(),
                            win.isActive(), bounds.left, bounds.top, bounds.right, bounds.bottom);
                    snapshots.add(snap);
                    retainedRoots.add(root);
                    kept = true;
                } catch (Throwable ignored) {
                } finally {
                    if (!kept) recycleQuietly(root);
                    recycleWindowQuietly(win);
                }
            }
            WindowSnapshot primary = findPrimaryAppWindow(snapshots, selfPackage);
            if (primary == null) {
                for (AccessibilityNodeInfo r : retainedRoots) recycleQuietly(r);
                return new PrimaryWindowSelection(null, "", java.util.Collections.emptyList());
            }
            List<Rect> overlays = new ArrayList<>();
            for (int[] r : computeOverlayRectsForPrimaryApp(snapshots, selfPackage)) {
                overlays.add(new Rect(r[0], r[1], r[2], r[3]));
            }
            int bestIdx = -1;
            int bestLayer = Integer.MIN_VALUE;
            for (int i = 0; i < snapshots.size(); i++) {
                WindowSnapshot s = snapshots.get(i);
                AccessibilityNodeInfo r = retainedRoots.get(i);
                if (r == null) continue;
                if (s.type == AccessibilityWindowInfo.TYPE_APPLICATION
                        && primary.packageName.equals(s.packageName)
                        && s.layer > bestLayer) {
                    bestLayer = s.layer;
                    bestIdx = i;
                }
            }
            AccessibilityNodeInfo chosen = null;
            for (int i = 0; i < retainedRoots.size(); i++) {
                AccessibilityNodeInfo r = retainedRoots.get(i);
                if (i == bestIdx) {
                    chosen = r;
                } else {
                    recycleQuietly(r);
                }
            }
            return new PrimaryWindowSelection(chosen, primary.packageName, overlays);
        } catch (Throwable ignored) {
            for (AccessibilityNodeInfo r : retainedRoots) recycleQuietly(r);
            return new PrimaryWindowSelection(null, "", java.util.Collections.emptyList());
        }
    }

    /**
     * 返回位于当前主应用窗口之上的遮挡矩形（不含本应用自己的窗口作为主窗口候选）。
     * 供快捷截屏等无法直接拿到前台包名的 OCR 场景使用。
     */
    public static List<Rect> getOverlayExclusionRectsForPrimaryApp(AccessibilityService service,
                                                                   String selfPackage) {
        List<Rect> rects = new ArrayList<>();
        if (service == null) return rects;
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP) return rects;
        try {
            List<AccessibilityWindowInfo> windows = service.getWindows();
            if (windows == null || windows.isEmpty()) return rects;
            List<WindowSnapshot> snapshots = new ArrayList<>();
            for (AccessibilityWindowInfo win : windows) {
                if (win == null) continue;
                try {
                    String pkg = "";
                    AccessibilityNodeInfo root = win.getRoot();
                    if (root != null) {
                        try {
                            CharSequence p = root.getPackageName();
                            pkg = p == null ? "" : p.toString();
                        } finally {
                            recycleQuietly(root);
                        }
                    }
                    Rect bounds = new Rect();
                    try {
                        win.getBoundsInScreen(bounds);
                    } catch (Throwable ignored) {
                    }
                    snapshots.add(new WindowSnapshot(win.getLayer(), pkg, win.getType(), win.isActive(),
                            bounds.left, bounds.top, bounds.right, bounds.bottom));
                } finally {
                    recycleWindowQuietly(win);
                }
            }
            for (int[] r : computeOverlayRectsForPrimaryApp(snapshots, selfPackage)) {
                rects.add(new Rect(r[0], r[1], r[2], r[3]));
            }
        } catch (Throwable ignored) {
        }
        return rects;
    }

    /**
     * 返回位于目标应用窗口之上的其他窗口（悬浮窗/通知条等）屏幕区域，
     * 供 OCR 兜底剔除遮挡区内的文本行，防止悬浮条文字混入金额。
     */
    public static List<Rect> getOverlayExclusionRects(AccessibilityService service, String targetPackage) {
        List<Rect> rects = new ArrayList<>();
        if (service == null || targetPackage == null || targetPackage.isEmpty()) return rects;
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP) return rects;
        try {
            List<AccessibilityWindowInfo> windows = service.getWindows();
            if (windows == null || windows.isEmpty()) return rects;
            List<WindowSnapshot> snapshots = new ArrayList<>();
            for (AccessibilityWindowInfo win : windows) {
                if (win == null) continue;
                try {
                    boolean targetPkg = false;
                    AccessibilityNodeInfo root = win.getRoot();
                    if (root != null) {
                        try {
                            CharSequence pkg = root.getPackageName();
                            targetPkg = pkg != null && targetPackage.equals(pkg.toString());
                        } finally {
                            recycleQuietly(root);
                        }
                    }
                    Rect bounds = new Rect();
                    try {
                        win.getBoundsInScreen(bounds);
                    } catch (Throwable ignored) {
                    }
                    snapshots.add(new WindowSnapshot(win.getLayer(), targetPkg,
                            bounds.left, bounds.top, bounds.right, bounds.bottom));
                } finally {
                    recycleWindowQuietly(win);
                }
            }
            for (int[] r : computeOverlayRects(snapshots)) {
                rects.add(new Rect(r[0], r[1], r[2], r[3]));
            }
        } catch (Throwable ignored) {
        }
        return rects;
    }

    static int scoreRoot(AccessibilityNodeInfo root, boolean isActive, boolean isFocused) {
        int score = 0;
        if (isActive) score += 20;
        if (isFocused) score += 15;
        int[] stats = new int[]{0, 0}; // [visited, textCount]
        countTextNodes(root, 0, stats);
        score += Math.min(stats[1], 40);
        return score;
    }

    private static void countTextNodes(AccessibilityNodeInfo node, int depth, int[] stats) {
        if (node == null || depth > MAX_SCORE_DEPTH || stats[0] >= MAX_SCORE_NODES) return;
        stats[0]++;
        try {
            CharSequence t = node.getText();
            CharSequence d = node.getContentDescription();
            if ((t != null && t.length() > 0) || (d != null && d.length() > 0)) {
                stats[1]++;
            }
        } catch (Throwable ignored) {
            return;
        }
        int childCount;
        try {
            childCount = node.getChildCount();
        } catch (Throwable ignored) {
            return;
        }
        for (int i = 0; i < childCount && stats[0] < MAX_SCORE_NODES; i++) {
            AccessibilityNodeInfo child = null;
            try {
                child = node.getChild(i);
                if (child != null && !child.equals(node)) {
                    countTextNodes(child, depth + 1, stats);
                }
            } catch (Throwable ignored) {
            } finally {
                recycleQuietly(child);
            }
        }
    }

    private static void recycleQuietly(AccessibilityNodeInfo node) {
        if (node == null || Build.VERSION.SDK_INT >= 33) return;
        try {
            node.recycle();
        } catch (Throwable ignored) {
        }
    }

    private static void recycleWindowQuietly(AccessibilityWindowInfo win) {
        if (win == null || Build.VERSION.SDK_INT >= 33) return;
        try {
            win.recycle();
        } catch (Throwable ignored) {
        }
    }
}

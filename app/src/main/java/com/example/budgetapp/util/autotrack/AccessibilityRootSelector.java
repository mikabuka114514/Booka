package com.example.budgetapp.util.autotrack;

import android.accessibilityservice.AccessibilityService;
import android.os.Build;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import java.util.List;
import java.util.Set;

/**
 * 多窗口无障碍根节点优选器。
 *
 * <p>在分屏、小窗、HyperOS 悬浮层/弹窗叠加场景下，{@link AccessibilityService#getRootInActiveWindow()}
 * 可能返回空窗口、系统栏或非目标应用的遮罩层。此类遍历 {@code getWindows()}，
 * 优先选择包名匹配目标白名单、且文本节点最丰富的窗口根节点；失败时安全回退到 active window。</p>
 */
public final class AccessibilityRootSelector {

    private static final int MAX_SCORE_NODES = 60;
    private static final int MAX_SCORE_DEPTH = 10;

    private AccessibilityRootSelector() {
    }

    /**
     * 为自动记账扫描挑选最佳窗口根节点。
     *
     * @param service        当前无障碍服务
     * @param selfPackage    本应用包名（将被排除）
     * @param allowedPackages 白名单包名集合；为空时不额外限制非本应用包名
     * @return 最合适的根节点，找不到时返回 {@code null}
     */
    public static AccessibilityNodeInfo pickBestRoot(
            AccessibilityService service,
            String selfPackage,
            Set<String> allowedPackages) {
        if (service == null) return null;

        AccessibilityNodeInfo bestRoot = null;
        int bestScore = -1;

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            try {
                List<AccessibilityWindowInfo> windows = service.getWindows();
                if (windows != null) {
                    for (AccessibilityWindowInfo win : windows) {
                        if (win == null) continue;
                        if (win.getType() != AccessibilityWindowInfo.TYPE_APPLICATION) continue;
                        AccessibilityNodeInfo root = win.getRoot();
                        if (root == null) continue;

                        String pkg = root.getPackageName() != null ? root.getPackageName().toString() : "";
                        if (pkg.isEmpty() || pkg.equals(selfPackage)) {
                            recycleQuietly(root);
                            continue;
                        }
                        if (allowedPackages != null && !allowedPackages.isEmpty() && !allowedPackages.contains(pkg)) {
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
            return service.getRootInActiveWindow();
        } catch (Throwable ignored) {
            return null;
        }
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
        CharSequence t = node.getText();
        CharSequence d = node.getContentDescription();
        if ((t != null && t.length() > 0) || (d != null && d.length() > 0)) {
            stats[1]++;
        }
        int childCount = node.getChildCount();
        for (int i = 0; i < childCount && stats[0] < MAX_SCORE_NODES; i++) {
            AccessibilityNodeInfo child = null;
            try {
                child = node.getChild(i);
                if (child != null) {
                    countTextNodes(child, depth + 1, stats);
                }
            } finally {
                recycleQuietly(child);
            }
        }
    }

    private static void recycleQuietly(AccessibilityNodeInfo node) {
        if (node == null) return;
        try {
            node.recycle();
        } catch (Throwable ignored) {
        }
    }
}

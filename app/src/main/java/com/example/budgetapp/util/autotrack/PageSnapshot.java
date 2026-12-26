package com.example.budgetapp.util.autotrack;

import android.os.Build;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 单次采集、多消费方共享的不可变页面快照（不持有任何 {@link AccessibilityNodeInfo} 引用）。
 *
 * <p>一轮主线程扫描在敏感页守卫通过之后只采集一次节点树，之后渠道专属 Handler、
 * {@link NodeTextCollector} 文本视图、可读文本探测、旧金额兜底均在同一份快照上重放，
 * 不再各自重复发起 Binder IPC 遍历，也不再把子节点对象遗留在 Handler 列表里。</p>
 *
 * <p>等价性保证：所有视图重放方法采用与 {@link NodeTextCollector} / SelectToSpeakService 原节点树
 * 遍历逐行同构的递归/迭代逻辑，且采集预算（深度 64、访问节点 1600）严格覆盖各重放视图的自身预算
 * （NodeTextCollector 1200/64、flattenNodes 600/30、collectVisibleNodeTexts 800/32），
 * 因此重放输出与直接在原节点树上执行原函数逐字/逐项相等。</p>
 */
public final class PageSnapshot {

    /** 快照自身采集的最大深度（覆盖 NodeTextCollector 的 64 层预算）。 */
    public static final int CAPTURE_MAX_DEPTH = 64;
    /** 快照自身采集的最大访问节点数（覆盖 NodeTextCollector 的 1200 节点预算）。 */
    public static final int CAPTURE_MAX_VISITED = 1600;

    /** 纯值节点条目：只保留文本/描述/可见性/层级位置，不触碰 Android 对象。 */
    public static final class Node {
        /** 原始节点 text（未 trim；节点无 text 时为 null），与 AccessibilityNodeInfo.getText() 等价。 */
        public final String text;
        /** 原始节点 contentDescription（未 trim；无 desc 时为 null）。 */
        public final String contentDescription;
        public final boolean visibleToUser;
        public final int depth;
        public final int parentIndex;

        public Node(String text, String contentDescription, boolean visibleToUser, int depth, int parentIndex) {
            this.text = text;
            this.contentDescription = contentDescription;
            this.visibleToUser = visibleToUser;
            this.depth = depth;
            this.parentIndex = parentIndex;
        }

        /** 与 {@link AccessibilityNodeInfo#getText()} 同签名语义，便于原 Handler 代码无缝切换。 */
        public CharSequence getText() {
            return text;
        }

        /** 与 {@link AccessibilityNodeInfo#getContentDescription()} 同签名语义。 */
        public CharSequence getContentDescription() {
            return contentDescription;
        }
    }

    private final String packageName;
    private final List<Node> nodes;
    private final List<List<Integer>> childrenByNode;

    /**
     * 构造不可变快照（公共构造器便于纯 JVM 单测直接构造任意虚拟树）。
     * {@code nodes} 必须按 DFS 前序排列；{@code childrenByNode.get(i)} 为节点 {@code i} 的直接子节点下标列表。
     */
    public PageSnapshot(String packageName, List<Node> nodes, List<List<Integer>> childrenByNode) {
        this.packageName = packageName == null ? "" : packageName;
        List<Node> nodeCopy = nodes == null ? new ArrayList<>() : new ArrayList<>(nodes);
        List<List<Integer>> childCopy = new ArrayList<>();
        if (childrenByNode != null) {
            for (List<Integer> c : childrenByNode) {
                childCopy.add(Collections.unmodifiableList(
                        c == null ? new ArrayList<>() : new ArrayList<>(c)));
            }
        }
        while (childCopy.size() < nodeCopy.size()) {
            childCopy.add(Collections.emptyList());
        }
        this.nodes = Collections.unmodifiableList(nodeCopy);
        this.childrenByNode = Collections.unmodifiableList(childCopy);
    }

    public String getPackageName() {
        return packageName;
    }

    /** 全部已捕获节点的 DFS 前序只读列表（第 0 个元素为根节点）。 */
    public List<Node> getNodes() {
        return nodes;
    }

    public int size() {
        return nodes.size();
    }

    public List<Integer> getChildIndices(int nodeIndex) {
        if (nodeIndex < 0 || nodeIndex >= childrenByNode.size()) return Collections.emptyList();
        return childrenByNode.get(nodeIndex);
    }

    /**
     * 在快照上重放一次有界 DFS 采集（预算：深度 64、访问节点 1600），子节点遍历完立即回收，root 由调用方回收。
     * 密码/敏感页守卫必须在调用本方法之前对原始 root 执行并先中止。
     */
    public static PageSnapshot capture(AccessibilityNodeInfo root) {
        if (root == null) {
            return new PageSnapshot("", new ArrayList<>(), new ArrayList<>());
        }
        String pkg = "";
        try {
            CharSequence p = root.getPackageName();
            if (p != null) pkg = p.toString();
        } catch (Throwable ignored) {
        }
        List<Node> nodes = new ArrayList<>();
        List<List<Integer>> childIndexLists = new ArrayList<>();
        captureInto(root, pkg, 0, -1, nodes, childIndexLists, new int[]{0});
        return new PageSnapshot(pkg, nodes, childIndexLists);
    }

    /** 递归采集单个子树：返回该节点在快照中的下标（未捕获返回 -1），并记录父子下标关系。 */
    private static int captureInto(AccessibilityNodeInfo node, String pkg, int depth, int parentIndex,
                                   List<Node> nodes, List<List<Integer>> childIndexLists, int[] counter) {
        if (node == null || depth > CAPTURE_MAX_DEPTH || counter[0] >= CAPTURE_MAX_VISITED) return -1;
        counter[0]++;

        String text = null;
        String desc = null;
        boolean visible = true;
        try {
            CharSequence t = node.getText();
            if (t != null) text = t.toString();
        } catch (Throwable ignored) {
        }
        try {
            CharSequence d = node.getContentDescription();
            if (d != null) desc = d.toString();
        } catch (Throwable ignored) {
        }
        try {
            visible = node.isVisibleToUser();
        } catch (Throwable ignored) {
            visible = true;
        }

        int myIndex = nodes.size();
        nodes.add(new Node(text, desc, visible, depth, parentIndex));
        List<Integer> myChildren = new ArrayList<>();
        childIndexLists.add(myChildren);

        int count = 0;
        try {
            count = node.getChildCount();
        } catch (Throwable ignored) {
            return myIndex;
        }
        for (int i = 0; i < count; i++) {
            if (depth + 1 > CAPTURE_MAX_DEPTH || counter[0] >= CAPTURE_MAX_VISITED) break;
            AccessibilityNodeInfo child = null;
            try {
                child = node.getChild(i);
            } catch (Throwable ignored) {
                continue;
            }
            if (child == null) continue;
            try {
                if (child.equals(node)) continue;
                int childIdx = captureInto(child, pkg, depth + 1, myIndex, nodes, childIndexLists, counter);
                if (childIdx >= 0) myChildren.add(childIdx);
            } catch (Throwable ignored) {
                // 单个失效子节点不影响其余节点采集
            } finally {
                recycleQuietly(child);
            }
        }
        return myIndex;
    }

    private static void recycleQuietly(AccessibilityNodeInfo node) {
        if (node == null) return;
        if (Build.VERSION.SDK_INT < 33) {
            try {
                node.recycle();
            } catch (Exception ignored) {
            }
        }
    }

    /**
     * 重放 SelectToSpeakService.flattenNodesBounded 视图（前序 DFS、含根节点、按 maxDepth/maxVisited 截断），
     * 返回可变列表副本，供原 Handler 用 node/prevNode/nextNode 下标遍历。
     */
    public List<Node> flattenSubtree(int maxDepth, int maxVisited) {
        List<Node> out = new ArrayList<>();
        if (nodes.isEmpty()) return out;
        flattenInto(0, 0, out, new int[]{0}, maxDepth, maxVisited);
        return out;
    }

    private void flattenInto(int nodeIndex, int depth, List<Node> out, int[] counter,
                             int maxDepth, int maxVisited) {
        if (nodeIndex < 0 || nodeIndex >= nodes.size() || depth > maxDepth || counter[0] >= maxVisited) return;
        counter[0]++;
        out.add(nodes.get(nodeIndex));
        List<Integer> children = getChildIndices(nodeIndex);
        for (int i = 0; i < children.size(); i++) {
            if (counter[0] >= maxVisited) return;
            flattenInto(children.get(i), depth + 1, out, counter, maxDepth, maxVisited);
        }
    }

    /**
     * 重放 SelectToSpeakService.collectVisibleNodeTexts 视图（不去重、text 在前 desc 在后、
     * maxDepth=32 / maxVisited=800 / 最多 200 行），供微信退款、支付宝隐藏根节点、淘宝收银台等文本预检复用。
     */
    public List<String> collectVisibleLines() {
        List<String> out = new ArrayList<>();
        if (nodes.isEmpty()) return out;
        final int maxDepth = 32;
        final int maxVisited = 800;
        final int maxLines = 200;

        // 与原版相同的显式栈迭代 DFS（用 int[]{nodeIndex, depth} 代替 AccessibilityNodeInfo 对象）。
        List<int[]> stack = new ArrayList<>();
        stack.add(new int[]{0, 0});
        int visited = 0;
        while (!stack.isEmpty() && out.size() < maxLines) {
            if (visited >= maxVisited) break;
            int[] top = stack.remove(stack.size() - 1);
            int nodeIndex = top[0];
            int depth = top[1];
            if (nodeIndex < 0 || nodeIndex >= nodes.size()) continue;
            visited++;
            Node cur = nodes.get(nodeIndex);
            if (cur.text != null) {
                String t = cur.text.trim();
                if (!t.isEmpty()) out.add(t);
            }
            if (cur.contentDescription != null) {
                String d = cur.contentDescription.trim();
                if (!d.isEmpty() && out.size() < maxLines) out.add(d);
            }
            if (out.size() >= maxLines) break;

            List<int[]> children = new ArrayList<>();
            if (depth < maxDepth) {
                List<Integer> childIndices = getChildIndices(nodeIndex);
                for (int i = 0; i < childIndices.size()
                        && visited + stack.size() + children.size() < maxVisited; i++) {
                    children.add(new int[]{childIndices.get(i), depth + 1});
                }
            }
            for (int i = children.size() - 1; i >= 0; i--) {
                stack.add(children.get(i));
            }
        }
        return out;
    }
}

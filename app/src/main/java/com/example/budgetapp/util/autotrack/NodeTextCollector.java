package com.example.budgetapp.util.autotrack;

import android.content.Context;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 无障碍节点树文本采集。
 *
 * <p>把 {@link AccessibilityNodeInfo} 树展开为按阅读顺序排列的文本行列表，
 * 供解析层使用。采集时同时保留 contentDescription，因为大量支付页面的
 * 关键信息只出现在 desc 中（出处：附件4 各 action 解析器均读取节点文本与描述）。</p>
 */
public final class NodeTextCollector {

    /** 单次采集的最大文本行数，防止超大页面拖慢主线程。 */
    private static final int MAX_NODES = 400;
    /** 单次采集的最大访问节点总数，防止深层空文本树无界遍历。 */
    private static final int MAX_VISITED_NODES = 1200;
    /** 最大遍历深度：与 SensitivePageGuard 的 64 层预算对齐，避免深层微信小程序页面文本被截断。 */
    private static final int MAX_DEPTH = 64;
    /** 可读文本探测的访问节点上限（只用于判断是否存在任意文本，远小于整树扫描预算）。 */
    private static final int MAX_PROBE_NODES = 800;
    /** 单行最大长度，过滤广告类超长文本。 */
    private static final int MAX_LINE_LEN = 200;

    private NodeTextCollector() {
    }

    /**
     * 采集整棵树的文本行（同时包含 text 与 contentDescription，适合页面类型判定）。
     */
    public static List<String> collect(AccessibilityNodeInfo root) {
        return collectBoth(root).allLines;
    }

    /**
     * 仅采集节点的 text（不含 contentDescription），适合金额/字段提取，
     * 避免图标的 contentDescription 干扰数值或商户名匹配。
     */
    public static List<String> collectTextOnly(AccessibilityNodeInfo root) {
        return collectBoth(root).textOnlyLines;
    }

    /** 一次遍历同时产出「text+desc」与「仅 text」两份行列表，避免重复遍历大节点树。 */
    public static final class CollectedLines {
        public final List<String> allLines;
        public final List<String> textOnlyLines;

        CollectedLines(List<String> allLines, List<String> textOnlyLines) {
            this.allLines = allLines;
            this.textOnlyLines = textOnlyLines;
        }
    }

    /**
     * 单次有界 DFS 同时采集两份文本行：
     * <ul>
     *   <li>{@code allLines}：text + contentDescription，用于页面类型/列表页判定与状态词；</li>
     *   <li>{@code textOnlyLines}：仅 text，用于金额/商户/账户等字段提取，避免图标描述干扰。</li>
     * </ul>
     */
    public static CollectedLines collectBoth(AccessibilityNodeInfo root) {
        List<String> all = new ArrayList<>();
        List<String> textOnly = new ArrayList<>();
        if (root == null) return new CollectedLines(all, textOnly);
        Set<String> allSeen = new HashSet<>();
        Set<String> textSeen = new HashSet<>();
        int[] visited = new int[]{0};
        collectInto(root, all, allSeen, textOnly, textSeen, 0, true, visited);
        return new CollectedLines(all, textOnly);
    }

    /**
     * 有界判断节点树是否存在任意非空可读文本（含 text 或 contentDescription）。
     * 用于识别微信 8.0.81+ 等「有子节点但全树无文本」的场景，以便切到 OCR 兜底。
     */
    public static boolean hasReadableText(AccessibilityNodeInfo root) {
        if (root == null) return false;
        int[] visited = new int[]{0};
        return hasReadableTextInto(root, 0, visited);
    }

    private static boolean hasReadableTextInto(AccessibilityNodeInfo node, int depth, int[] visited) {
        if (node == null || depth > MAX_DEPTH || visited[0] >= MAX_PROBE_NODES) return false;
        visited[0]++;
        try {
            CharSequence t = node.getText();
            if (hasNonWhitespace(t)) return true;
        } catch (Throwable ignored) {
        }
        try {
            CharSequence d = node.getContentDescription();
            if (hasNonWhitespace(d)) return true;
        } catch (Throwable ignored) {
        }
        int count;
        try {
            count = node.getChildCount();
        } catch (Throwable ignored) {
            return false;
        }
        for (int i = 0; i < count && visited[0] < MAX_PROBE_NODES; i++) {
            AccessibilityNodeInfo child;
            try {
                child = node.getChild(i);
            } catch (Throwable ignored) {
                continue;
            }
            if (child == null || child.equals(node)) {
                if (child != null && android.os.Build.VERSION.SDK_INT < 33) {
                    try {
                        child.recycle();
                    } catch (Exception ignored) {
                    }
                }
                continue;
            }
            try {
                if (hasReadableTextInto(child, depth + 1, visited)) return true;
            } finally {
                if (android.os.Build.VERSION.SDK_INT < 33) {
                    try {
                        child.recycle();
                    } catch (Exception ignored) {
                    }
                }
            }
        }
        return false;
    }

    private static boolean hasNonWhitespace(CharSequence seq) {
        if (seq == null) return false;
        int len = seq.length();
        for (int i = 0; i < len; i++) {
            if (!Character.isWhitespace(seq.charAt(i))) return true;
        }
        return false;
    }

    // ==================== 基于共享 PageSnapshot 的纯内存重放视图（零节点 IPC） ====================

    /** 在共享快照上重放 {@link #collectBoth(AccessibilityNodeInfo)}，输出与原节点树采集逐字一致。 */
    public static CollectedLines collectBoth(PageSnapshot snapshot) {
        List<String> all = new ArrayList<>();
        List<String> textOnly = new ArrayList<>();
        if (snapshot == null || snapshot.size() == 0) return new CollectedLines(all, textOnly);
        Set<String> allSeen = new HashSet<>();
        Set<String> textSeen = new HashSet<>();
        int[] visited = new int[]{0};
        collectIntoSnapshot(snapshot, 0, all, allSeen, textOnly, textSeen, 0, visited);
        return new CollectedLines(all, textOnly);
    }

    public static List<String> collect(PageSnapshot snapshot) {
        return collectBoth(snapshot).allLines;
    }

    public static List<String> collectTextOnly(PageSnapshot snapshot) {
        return collectBoth(snapshot).textOnlyLines;
    }

    public static boolean hasReadableText(PageSnapshot snapshot) {
        if (snapshot == null || snapshot.size() == 0) return false;
        int[] visited = new int[]{0};
        return hasReadableTextInSnapshot(snapshot, 0, 0, visited);
    }

    private static void collectIntoSnapshot(PageSnapshot snapshot, int nodeIndex,
                                            List<String> out, Set<String> outSeen,
                                            List<String> textOnlyOut, Set<String> textSeen,
                                            int depth, int[] visited) {
        if (out.size() >= MAX_NODES || depth > MAX_DEPTH || visited[0] >= MAX_VISITED_NODES) {
            return;
        }
        visited[0]++;
        PageSnapshot.Node node = snapshot.getNodes().get(nodeIndex);
        if (node.visibleToUser) {
            if (node.text != null) {
                addLine(out, outSeen, node.text);
                if (textOnlyOut != null) addLine(textOnlyOut, textSeen, node.text);
            }
            if (node.contentDescription != null) {
                addLine(out, outSeen, node.contentDescription);
            }
        }
        List<Integer> children = snapshot.getChildIndices(nodeIndex);
        for (int i = 0; i < children.size(); i++) {
            if (out.size() >= MAX_NODES || visited[0] >= MAX_VISITED_NODES) return;
            collectIntoSnapshot(snapshot, children.get(i), out, outSeen, textOnlyOut, textSeen,
                    depth + 1, visited);
        }
    }

    private static boolean hasReadableTextInSnapshot(PageSnapshot snapshot, int nodeIndex,
                                                     int depth, int[] visited) {
        if (nodeIndex < 0 || nodeIndex >= snapshot.size() || depth > MAX_DEPTH || visited[0] >= MAX_PROBE_NODES) {
            return false;
        }
        visited[0]++;
        PageSnapshot.Node node = snapshot.getNodes().get(nodeIndex);
        if (hasNonWhitespace(node.text)) return true;
        if (hasNonWhitespace(node.contentDescription)) return true;
        List<Integer> children = snapshot.getChildIndices(nodeIndex);
        for (int i = 0; i < children.size() && visited[0] < MAX_PROBE_NODES; i++) {
            if (hasReadableTextInSnapshot(snapshot, children.get(i), depth + 1, visited)) return true;
        }
        return false;
    }

    private static void collectInto(AccessibilityNodeInfo node,
                                    List<String> out, Set<String> outSeen,
                                    List<String> textOnlyOut, Set<String> textSeen,
                                    int depth, boolean includeDesc, int[] visited) {
        if (node == null || out.size() >= MAX_NODES || depth > MAX_DEPTH
                || visited[0] >= MAX_VISITED_NODES) {
            return;
        }
        visited[0]++;

        // 只采纳「对用户可见」的节点文本：抖音等 App 的 ViewPager/列表会预加载屏外页面，
        // 不可见节点里的「支付方式」「退款成功」等文字会把视频流/直播页误判成账单页。
        // 仍继续遍历子节点（个别容器自身不可见、但子节点可见）。
        boolean visible = true;
        try {
            visible = node.isVisibleToUser();
        } catch (Throwable ignored) {
            visible = true;
        }
        if (visible) {
            try {
                CharSequence text = node.getText();
                if (text != null) {
                    String s = text.toString();
                    addLine(out, outSeen, s);
                    if (textOnlyOut != null) addLine(textOnlyOut, textSeen, s);
                }
            } catch (Throwable ignored) {
                // 窗口切换瞬间节点可能失效，跳过该字段继续采集
            }
            if (includeDesc) {
                try {
                    CharSequence desc = node.getContentDescription();
                    if (desc != null) {
                        addLine(out, outSeen, desc.toString());
                    }
                } catch (Throwable ignored) {
                    // 同上
                }
            }
        }

        int count;
        try {
            count = node.getChildCount();
        } catch (Throwable ignored) {
            return;
        }
        for (int i = 0; i < count; i++) {
            if (out.size() >= MAX_NODES || visited[0] >= MAX_VISITED_NODES) return;
            AccessibilityNodeInfo child;
            try {
                child = node.getChild(i);
            } catch (Throwable ignored) {
                // 单个子节点失效不应中断整次采集
                continue;
            }
            if (child == null) continue;
            if (child.equals(node)) {
                if (android.os.Build.VERSION.SDK_INT < 33) {
                    try {
                        child.recycle();
                    } catch (Exception ignored) {
                        // 忽略
                    }
                }
                continue;
            }
            try {
                collectInto(child, out, outSeen, textOnlyOut, textSeen,
                        depth + 1, includeDesc, visited);
            } catch (Throwable ignored) {
                // 子节点遍历异常局部跳过
            } finally {
                // 回收子节点，避免泄漏（API 33 起 recycle 已废弃，这里做兼容处理）
                if (android.os.Build.VERSION.SDK_INT < 33) {
                    try {
                        child.recycle();
                    } catch (Exception ignored) {
                        // 忽略
                    }
                }
            }
        }
    }

    private static void addLine(List<String> out, Set<String> seen, String raw) {
        if (raw == null || raw.isEmpty()) return;
        // 手写按换行切片，避免逐节点动态编译正则
        int start = 0;
        int len = raw.length();
        while (start < len) {
            int end = raw.indexOf('\n', start);
            if (end < 0) end = len;
            int sliceEnd = (end > start && raw.charAt(end - 1) == '\r') ? end - 1 : end;
            if (sliceEnd > start) {
                String s = raw.substring(start, sliceEnd).trim();
                if (!s.isEmpty() && s.length() <= MAX_LINE_LEN && seen.add(s)) {
                    out.add(s);
                    if (out.size() >= MAX_NODES) return;
                }
            }
            start = end + 1;
        }
    }

    /**
     * 采集并拼接为单段文本（行间用 \n 分隔）。
     */
    public static String collectAsText(AccessibilityNodeInfo root) {
        List<String> lines = collect(root);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < lines.size(); i++) {
            if (i > 0) sb.append('\n');
            sb.append(lines.get(i));
        }
        return sb.toString();
    }

    /**
     * 采集结果按行清洗（OCR 文本与节点文本共用同一套清洗规则）。
     * 出处：附件4 R3.1，节点文本同样存在噪声符号。
     */
    public static String collectCleaned(Context ctx, AccessibilityNodeInfo root) {
        return joinCleaned(collect(root));
    }

    /** 把已采集的行列表按 OCR 清洗规则归一后拼成单段文本（避免重复遍历节点树）。 */
    public static String joinCleaned(List<String> lines) {
        if (lines == null || lines.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < lines.size(); i++) {
            String cleaned = OcrLineCleaner.cleanLine(lines.get(i));
            if (cleaned.isEmpty()) continue;
            if (sb.length() > 0) sb.append('\n');
            sb.append(cleaned);
        }
        return sb.toString();
    }
}

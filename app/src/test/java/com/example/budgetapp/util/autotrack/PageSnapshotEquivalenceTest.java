package com.example.budgetapp.util.autotrack;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * PageSnapshot 重放视图与原节点树遍历逐字/逐项等价回归测试（纯 JVM，不依赖 Android 节点对象）。
 *
 * <p>测试内用轻量 FakeNode 树复刻原 NodeTextCollector.collectInto、hasReadableTextInto、
 * SelectToSpeakService.flattenNodesBounded 与 collectVisibleNodeTexts 的原逻辑作为基准，
 * 与 PageSnapshot 在快照上的重放结果逐一对比，覆盖随机树、不可见节点、多行文本、深链与超宽树截断。</p>
 */
public class PageSnapshotEquivalenceTest {

    private static final class FakeNode {
        String text;
        String desc;
        boolean visible = true;
        final List<FakeNode> children = new ArrayList<>();
    }

    private static PageSnapshot toSnapshot(FakeNode root) {
        List<PageSnapshot.Node> nodes = new ArrayList<>();
        List<List<Integer>> childrenByNode = new ArrayList<>();
        addNodeRecursive(root, 0, -1, nodes, childrenByNode);
        return new PageSnapshot("com.test", nodes, childrenByNode);
    }

    private static int addNodeRecursive(FakeNode f, int depth, int parentIdx,
                                        List<PageSnapshot.Node> nodes, List<List<Integer>> childIdx) {
        if (f == null) return -1;
        int myIdx = nodes.size();
        nodes.add(new PageSnapshot.Node(f.text, f.desc, f.visible, depth, parentIdx));
        List<Integer> mine = new ArrayList<>();
        childIdx.add(mine);
        for (FakeNode c : f.children) {
            int ci = addNodeRecursive(c, depth + 1, myIdx, nodes, childIdx);
            if (ci >= 0) mine.add(ci);
        }
        return myIdx;
    }

    // ===== 以下为原算法的 1:1 参考实现（FakeNode 版） =====

    private static NodeTextCollector.CollectedLines refCollectBoth(FakeNode root) {
        // 通过反射无关的原算法等价逻辑，直接调用公开静态工具的拷贝验证
        List<String> all = new ArrayList<>();
        List<String> textOnly = new ArrayList<>();
        refCollectInto(root, all, new HashSet<>(), textOnly, new HashSet<>(), 0, new int[]{0});
        // CollectedLines 构造器包可见，本测试与 NodeTextCollector 同包可直接构造
        return new NodeTextCollector.CollectedLines(all, textOnly);
    }

    private static void refCollectInto(FakeNode node, List<String> out, Set<String> outSeen,
                                       List<String> textOnlyOut, Set<String> textSeen,
                                       int depth, int[] visited) {
        if (node == null || out.size() >= 400 || depth > 64 || visited[0] >= 1200) return;
        visited[0]++;
        if (node.visible) {
            if (node.text != null) {
                refAddLine(out, outSeen, node.text);
                refAddLine(textOnlyOut, textSeen, node.text);
            }
            if (node.desc != null) refAddLine(out, outSeen, node.desc);
        }
        for (int i = 0; i < node.children.size(); i++) {
            if (out.size() >= 400 || visited[0] >= 1200) return;
            refCollectInto(node.children.get(i), out, outSeen, textOnlyOut, textSeen, depth + 1, visited);
        }
    }

    private static void refAddLine(List<String> out, Set<String> seen, String raw) {
        if (raw == null || raw.isEmpty()) return;
        int start = 0, len = raw.length();
        while (start < len) {
            int end = raw.indexOf('\n', start);
            if (end < 0) end = len;
            int sliceEnd = (end > start && raw.charAt(end - 1) == '\r') ? end - 1 : end;
            if (sliceEnd > start) {
                String s = raw.substring(start, sliceEnd).trim();
                if (!s.isEmpty() && s.length() <= 200 && seen.add(s)) {
                    out.add(s);
                    if (out.size() >= 400) return;
                }
            }
            start = end + 1;
        }
    }

    private static boolean refHasReadableText(FakeNode node, int depth, int[] visited) {
        if (node == null || depth > 64 || visited[0] >= 800) return false;
        visited[0]++;
        if (hasNonWs(node.text) || hasNonWs(node.desc)) return true;
        for (int i = 0; i < node.children.size() && visited[0] < 800; i++) {
            if (refHasReadableText(node.children.get(i), depth + 1, visited)) return true;
        }
        return false;
    }

    private static boolean hasNonWs(String s) {
        if (s == null) return false;
        for (int i = 0; i < s.length(); i++) if (!Character.isWhitespace(s.charAt(i))) return true;
        return false;
    }

    private static List<PageSnapshot.Node> refFlatten(FakeNode root) {
        List<PageSnapshot.Node> out = new ArrayList<>();
        refFlattenInto(root, 0, out, new int[]{0});
        return out;
    }

    private static void refFlattenInto(FakeNode node, int depth, List<PageSnapshot.Node> out, int[] counter) {
        if (node == null || depth > 30 || counter[0] >= 600) return;
        counter[0]++;
        out.add(new PageSnapshot.Node(node.text, node.desc, node.visible, depth, -1));
        for (int i = 0; i < node.children.size(); i++) {
            if (counter[0] >= 600) return;
            refFlattenInto(node.children.get(i), depth + 1, out, counter);
        }
    }

    private static List<String> refCollectVisibleLines(FakeNode node) {
        List<String> out = new ArrayList<>();
        List<FakeNode> stack = new ArrayList<>();
        List<Integer> depths = new ArrayList<>();
        stack.add(node);
        depths.add(0);
        int visited = 0;
        while (!stack.isEmpty() && out.size() < 200) {
            if (visited >= 800) break;
            FakeNode cur = stack.remove(stack.size() - 1);
            int depth = depths.remove(depths.size() - 1);
            visited++;
            if (cur.text != null) {
                String t = cur.text.trim();
                if (!t.isEmpty()) out.add(t);
            }
            if (cur.desc != null && out.size() < 200) {
                String d = cur.desc.trim();
                if (!d.isEmpty()) out.add(d);
            }
            if (out.size() >= 200) break;
            List<FakeNode> kids = new ArrayList<>();
            if (depth < 32) {
                for (int i = 0; i < cur.children.size() && visited + stack.size() + kids.size() < 800; i++) {
                    kids.add(cur.children.get(i));
                }
            }
            for (int i = kids.size() - 1; i >= 0; i--) {
                stack.add(kids.get(i));
                depths.add(depth + 1);
            }
        }
        return out;
    }

    private static void assertEquivalent(FakeNode root) {
        PageSnapshot snap = toSnapshot(root);
        NodeTextCollector.CollectedLines expectedLines = refCollectBoth(root);
        NodeTextCollector.CollectedLines actualLines = NodeTextCollector.collectBoth(snap);
        assertEquals(expectedLines.allLines, actualLines.allLines);
        assertEquals(expectedLines.textOnlyLines, actualLines.textOnlyLines);
        assertEquals(refHasReadableText(root, 0, new int[]{0}), NodeTextCollector.hasReadableText(snap));

        List<PageSnapshot.Node> expectedFlat = refFlatten(root);
        List<PageSnapshot.Node> actualFlat = snap.flattenSubtree(30, 600);
        assertEquals(expectedFlat.size(), actualFlat.size());
        for (int i = 0; i < expectedFlat.size(); i++) {
            assertEquals(expectedFlat.get(i).text, actualFlat.get(i).text);
            assertEquals(expectedFlat.get(i).contentDescription, actualFlat.get(i).contentDescription);
        }
        assertEquals(refCollectVisibleLines(root), snap.collectVisibleLines());
    }

    @Test
    public void xianyuRedPacketTree_snapshotViewsMatchOriginal() {
        FakeNode root = new FakeNode();
        String[] texts = {"账单详情", "全部账单", "杭州闲鱼信息技术有限公司", "+0.02", "交易成功",
                "创建时间", "2026-12-21 13:30:22", "转账备注", "闲鱼惊喜红包"};
        for (String t : texts) {
            FakeNode n = new FakeNode();
            n.text = t;
            root.children.add(n);
        }
        FakeNode descOnly = new FakeNode();
        descOnly.text = null;
        descOnly.desc = "图标 交易成功";
        root.children.add(2, descOnly);
        assertEquivalent(root);
    }

    @Test
    public void deepAndWideTrees_hitBudgetBoundariesIdentically() {
        // 深链 90 层（触发 64 层与 30 层深度上限）
        FakeNode deep = new FakeNode();
        FakeNode cur = deep;
        for (int i = 0; i < 90; i++) {
            FakeNode child = new FakeNode();
            child.text = i == 70 ? "深层账单详情 支付成功" : "层级" + i;
            child.desc = "desc" + i;
            cur.children.add(child);
            cur = child;
        }
        assertEquivalent(deep);

        // 超宽 1800 节点（触发 1200 节点与 600 flatten 与 800 visible 上限）
        FakeNode wide = new FakeNode();
        for (int i = 0; i < 1800; i++) {
            FakeNode child = new FakeNode();
            if (i % 3 == 0) child.visible = false;
            child.text = i % 7 == 0 ? "重复文本" : "节点文本" + i + "\n副标题 " + (i * 2) + ".50";
            child.desc = i % 11 == 0 ? "图标描述" + i : null;
            wide.children.add(child);
        }
        assertEquivalent(wide);
        assertTrue(wide.children.size() > 1200);
    }

    @Test
    public void randomTrees_200Trials_allViewsEquivalent() {
        Random rnd = new Random(20261226L);
        String[] samples = {
                "交易成功", "支付成功", "+0.02", "¥28.50", "转账备注", "闲鱼惊喜红包",
                "零钱", "", null, "   ", "多行第一行\r\n第二行 +12.00", "重复行", "重复行",
                "超长文本" + "测".repeat(210), "emoji 😀 ¥1.00", "对方账户", "零钱通收益"
        };
        for (int trial = 0; trial < 200; trial++) {
            FakeNode root = new FakeNode();
            root.text = samples[rnd.nextInt(samples.length)];
            root.desc = samples[rnd.nextInt(samples.length)];
            int totalNodes = 1 + rnd.nextInt(trial % 10 == 0 ? 1600 : 80);
            List<FakeNode> pool = new ArrayList<>();
            pool.add(root);
            for (int i = 1; i < totalNodes; i++) {
                FakeNode n = new FakeNode();
                n.text = samples[rnd.nextInt(samples.length)];
                n.desc = samples[rnd.nextInt(samples.length)];
                n.visible = rnd.nextInt(5) != 0; // 20% 不可见节点
                // 父节点下标偏向已生成的中浅层，控制平均深度但偶尔很深
                int parentIdx = rnd.nextInt(Math.min(pool.size(), Math.max(1, i)));
                pool.get(parentIdx).children.add(n);
                pool.add(n);
            }
            assertEquivalent(root);
        }
    }
}

package com.example.budgetapp.util.autotrack;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * 无障碍扁平化节点列表回收配对测试（PERF-004）：纯 JVM FakeNode 验证，不依赖 Android 框架。
 */
public class NodeRecycleBatchTest {

    private static final class FakeNode {
        final String name;
        boolean throwOnRecycle = false;
        int recycleCalls = 0;

        FakeNode(String name) {
            this.name = name;
        }

        boolean recycled() {
            return recycleCalls > 0;
        }
    }

    private static int recycle(FakeNode node) {
        if (node.throwOnRecycle) {
            throw new IllegalStateException("simulated node already invalid: " + node.name);
        }
        node.recycleCalls++;
        return node.recycleCalls;
    }

    @Test
    public void recyclesAllChildNodesButNeverRecyclesRootTwiceOrAtAll() {
        FakeNode root = new FakeNode("root");
        FakeNode childA = new FakeNode("childA");
        FakeNode childB = new FakeNode("childB");
        List<FakeNode> flattened = new ArrayList<>(Arrays.asList(root, childA, childB));

        // 模拟 SelectToSpeakService：方法 finally 先回收子节点（排除 root），root 由最外层扫描 finally 回收一次。
        int childRecycled = NodeRecycleBatch.recycleUniqueExcept(flattened, root, NodeRecycleBatchTest::recycle);
        assertEquals(2, childRecycled);
        assertFalse("root 不得由列表回收器回收", root.recycled());
        assertTrue(childA.recycled());
        assertTrue(childB.recycled());

        // 最外层扫描入口再回收 root 一次
        recycle(root);
        assertEquals(1, root.recycleCalls);
        assertEquals(1, childA.recycleCalls);
        assertEquals(1, childB.recycleCalls);
    }

    @Test
    public void sameInstanceAppearingMultipleTimesIsRecycledExactlyOnce() {
        FakeNode root = new FakeNode("root");
        FakeNode sharedChild = new FakeNode("sharedChild");
        // 多路径/重复展平导致同一实例多次出现在 list 中
        List<FakeNode> list = Arrays.asList(root, sharedChild, sharedChild, root, sharedChild);

        int count = NodeRecycleBatch.recycleUniqueExcept(list, root, NodeRecycleBatchTest::recycle);
        assertEquals(1, count);
        assertEquals("同一对象实例最多只允许回收一次", 1, sharedChild.recycleCalls);
        assertFalse(root.recycled());
    }

    @Test
    public void distinctWrapperInstancesAreEachRecycledOnce() {
        FakeNode root = new FakeNode("root");
        FakeNode wrapper1 = new FakeNode("same-node-id");
        FakeNode wrapper2 = new FakeNode("same-node-id");
        int count = NodeRecycleBatch.recycleUniqueExcept(Arrays.asList(root, wrapper1, wrapper2), root,
                NodeRecycleBatchTest::recycle);
        assertEquals(2, count);
        assertEquals(1, wrapper1.recycleCalls);
        assertEquals(1, wrapper2.recycleCalls);
    }

    @Test
    public void exceptionOnOneNodeDoesNotInterruptRecyclingRemainingNodes() {
        FakeNode root = new FakeNode("root");
        FakeNode bad = new FakeNode("bad");
        bad.throwOnRecycle = true;
        FakeNode good1 = new FakeNode("good1");
        FakeNode good2 = new FakeNode("good2");

        int count = NodeRecycleBatch.recycleUniqueExcept(
                Arrays.asList(root, bad, good1, bad, good2), root, NodeRecycleBatchTest::recycle);

        assertEquals(2, count);
        assertTrue(good1.recycled());
        assertTrue(good2.recycled());
        assertFalse(root.recycled());
    }

    @Test
    public void handlesNullsEmptyListsAndBrokenIterablesWithoutThrowing() {
        FakeNode root = new FakeNode("root");
        FakeNode child = new FakeNode("child");
        NodeRecycleBatch.Recycler<FakeNode> r = NodeRecycleBatchTest::recycle;

        assertEquals(0, NodeRecycleBatch.recycleUniqueExcept(null, root, r));
        assertEquals(0, NodeRecycleBatch.recycleUniqueExcept(Arrays.asList(root), root, r));
        assertEquals(0, NodeRecycleBatch.recycleUniqueExcept(new ArrayList<FakeNode>(), null, r));
        assertEquals(0, NodeRecycleBatch.recycleUniqueExcept(Arrays.asList(root, null, null), root, r));
        assertEquals(0, NodeRecycleBatch.recycleUniqueExcept(Arrays.asList(root, child), root, null));
        assertFalse(child.recycled());

        Iterable<FakeNode> brokenIterable = new Iterable<FakeNode>() {
            @Override
            public Iterator<FakeNode> iterator() {
                throw new IllegalStateException("iterator broken");
            }
        };
        assertEquals(0, NodeRecycleBatch.recycleUniqueExcept(brokenIterable, root, r));
    }
}

package com.example.budgetapp.util.autotrack;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

/**
 * 批量无障碍节点回收辅助（纯 Java 泛型、零 Android 依赖，可纯 JVM 单测）。
 *
 * <p>用于回收扁平化列表 {@code allNodes} 中的所有子节点，同时满足：</p>
 * <ul>
 *   <li>不回收调用方传入的 {@code excludeNode}（通常为窗口根节点 root，root 由最外层扫描入口统一回收）；</li>
 *   <li>按 Java 对象实例身份（identity）去重，保证同一个节点实例最多被回收一次；</li>
 *   <li>单个节点回收抛异常不影响剩余节点继续回收。</li>
 * </ul>
 */
public final class NodeRecycleBatch {

    /** 回收动作回调（生产环境委托给 SelectToSpeakService.recycleQuietly）。 */
    public interface Recycler<T> {
        void recycle(T node);
    }

    private NodeRecycleBatch() {
    }

    /**
     * 回收列表内除 {@code excludeNode} 以外的所有不同实例节点。
     *
     * @return 实际调用 recycler.recycle 且未抛异常的节点实例数量
     */
    public static <T> int recycleUniqueExcept(Iterable<T> nodes, T excludeNode, Recycler<T> recycler) {
        if (nodes == null || recycler == null) return 0;
        Set<T> seen = Collections.newSetFromMap(new IdentityHashMap<T, Boolean>());
        int count = 0;
        java.util.Iterator<T> it;
        try {
            it = nodes.iterator();
        } catch (Throwable t) {
            return 0;
        }
        while (it != null) {
            T node;
            try {
                if (!it.hasNext()) break;
                node = it.next();
            } catch (Throwable t) {
                break;
            }
            if (node == null || node == excludeNode) continue;
            if (!seen.add(node)) continue;
            try {
                recycler.recycle(node);
                count++;
            } catch (Throwable ignored) {
                // 继续回收其余节点
            }
        }
        return count;
    }
}

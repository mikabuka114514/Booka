package com.example.budgetapp.util.autotrack;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 无障碍页面 Parser 注册表。
 *
 * <p>把原先写在 {@code SelectToSpeakService.scanRunnable} 里的一长串「包名 if → 有序 Parser 方法链」
 * 收敛为声明式表：按注册顺序匹配包名，命中后先执行可选的预扫描钩子（如缓存支付方式），
 * 再按注册顺序依次调用该渠道的 Parser；任一 Parser 返回 true 即视为已处理并结束本次扫描。</p>
 *
 * <p>约束：</p>
 * <ul>
 *   <li>注册顺序 = 旧分支顺序，不得随意调整；</li>
 *   <li>Parser 必须是「先校验页面特征、后消费」，不匹配时返回 false 交给下一个；</li>
 *   <li>该表只负责渠道专属 Parser；统一规则管道与 scanAndAnalyze 仍在表外、表后执行。</li>
 * </ul>
 *
 * @param <T> 页面根节点类型（生产环境为 AccessibilityNodeInfo）
 */
public final class ParserRegistry<T> {

    /** 包名匹配器（精确包名或受控前缀，禁止 contains 模糊匹配）。 */
    public interface PackageMatcher {
        boolean matches(String packageName);
    }

    /** 命中渠道后、Parser 链之前的静默预扫描钩子（不弹窗、不入账）。 */
    public interface PreScanHook<T> {
        void before(T root);
    }

    /** 单个页面 Parser：已处理（弹窗/入账/进入待确认）返回 true。 */
    public interface Parser<T> {
        boolean handle(T root);
    }

    public static final class Entry<T> {
        public final String channel;
        public final PackageMatcher matcher;
        public final PreScanHook<T> preScan;
        public final List<Parser<T>> parsers;

        Entry(String channel, PackageMatcher matcher, PreScanHook<T> preScan, List<Parser<T>> parsers) {
            this.channel = channel == null ? "" : channel;
            this.matcher = matcher;
            this.preScan = preScan;
            this.parsers = Collections.unmodifiableList(parsers);
        }
    }

    private final List<Entry<T>> entries = new CopyOnWriteArrayList<>();

    /**
     * 注册一个渠道。
     *
     * @param channel 渠道名（仅用于日志/诊断）
     * @param matcher 包名匹配器
     * @param preScan 可为 null
     * @param parsers 有序 Parser 链，允许为空（仅预扫描）
     */
    @SafeVarargs
    public final synchronized void register(String channel, PackageMatcher matcher,
                                            PreScanHook<T> preScan, Parser<T>... parsers) {
        if (matcher == null) return;
        List<Parser<T>> list = new ArrayList<>();
        if (parsers != null) {
            for (Parser<T> p : parsers) {
                if (p != null) list.add(p);
            }
        }
        entries.add(new Entry<>(channel, matcher, preScan, list));
    }

    /**
     * 按注册顺序分发；命中渠道并处理成功返回 true。
     */
    public boolean dispatch(T root, String packageName) {
        if (root == null) return false;
        String pkg = packageName == null ? "" : packageName;
        for (Entry<T> entry : entries) {
            if (!entry.matcher.matches(pkg)) continue;
            if (entry.preScan != null) {
                try {
                    entry.preScan.before(root);
                } catch (Throwable ignored) {
                }
            }
            for (Parser<T> parser : entry.parsers) {
                try {
                    if (parser.handle(root)) return true;
                } catch (Exception ignored) {
                }
            }
        }
        return false;
    }

    /** 已注册渠道名（按注册顺序），用于诊断与单测。 */
    public List<String> channels() {
        List<String> names = new ArrayList<>();
        for (Entry<T> e : entries) names.add(e.channel);
        return names;
    }

    /** 某渠道已注册的 Parser 数量。 */
    public int parserCount(String channel) {
        for (Entry<T> e : entries) {
            if (e.channel.equals(channel)) return e.parsers.size();
        }
        return 0;
    }
}
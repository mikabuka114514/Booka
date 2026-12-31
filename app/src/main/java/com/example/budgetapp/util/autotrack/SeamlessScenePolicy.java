package com.example.budgetapp.util.autotrack;

import com.example.budgetapp.recognition.RecognitionRulePack;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 无感 AI 兜底的场景门控（纯逻辑，便于 JVM 单测）。
 *
 * <p>目标：只在可确认的支付/账单结果场景或空节点试探场景触发截屏，避免在首页、聊天列表、
 * 通话页与输入法弹起时误截屏；同时保留「最终结果必须由确认窗确认」的总红线。</p>
 */
public final class SeamlessScenePolicy {

    /** 页面稳定等待时间（支付结果页动画/网络回填）。 */
    public static final long SETTLE_DELAY_MS = 550L;
    /** 同页空壳试探最多次数。 */
    public static final int EMPTY_PROBE_MAX_ATTEMPTS = 2;
    /** 空壳试探耗尽后的冷却时间。 */
    public static final long EMPTY_PROBE_COOLDOWN_MS = 1800L;
    /** 场景采集最多读取的文本行数（对应 240 节点预算）。 */
    public static final int MAX_SCENE_LINES = 240;

    private static final Object LOCK = new Object();
    private static final int MAX_TRACKED_PAGES = 16;
    private static final LinkedHashMap<String, ProbeState> PROBE_STATES =
            new LinkedHashMap<String, ProbeState>(MAX_TRACKED_PAGES + 1, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, ProbeState> eldest) {
                    return size() > MAX_TRACKED_PAGES;
                }
            };

    private static final Set<String> SUPPORTED_PACKAGES = Collections.unmodifiableSet(
            new HashSet<>(RecognitionRulePack.getSupportedDefaultPackages()));

    private static final String[] STRONG_SCENE_KEYWORDS = {
            "支付成功", "付款成功", "交易成功", "支付完成", "付款完成", "已支付",
            "账单详情", "交易详情", "付款详情", "订单详情", "交易账单", "账单明细",
            "收款成功", "收款到账", "到账提醒", "零钱明细", "转账记录", "转账详情",
            "订单支付成功", "等待确认收货", "等待卖家发货", "卖家已发货",
            "退款成功", "退款到账", "已退款", "实付款", "交易单号", "商户单号", "支付时间"
    };

    private static final String[] STRUCTURE_KEYWORDS = {
            "金额", "合计", "实付", "商品总价", "商品金额", "付款方式", "支付方式",
            "交易时间", "支付时间", "订单号", "订单编号", "交易号", "商品", "收款方",
            "付款方", "交易类型", "余额", "零钱", "银行卡", "花呗"
    };

    private static final String[] TRANSITIONAL_KEYWORDS = {
            "支付中", "付款中", "处理中", "正在支付", "正在付款", "加载中", "正在加载", "请稍候"
    };

    private static final String[] TERMINAL_SUCCESS_KEYWORDS = {
            "支付成功", "付款成功", "交易成功", "支付完成", "付款完成", "已支付",
            "收款成功", "收款到账", "等待卖家发货", "等待确认收货", "卖家已发货",
            "退款成功", "退款到账", "已退款"
    };

    private static final String[] NON_TERMINAL_CHECKOUT_KEYWORDS = {
            "待付款", "待支付", "等待付款", "确认付款", "确认支付",
            "立即支付", "去支付", "未支付", "输入支付密码", "请输入密码"
    };

    private static final java.util.regex.Pattern STRICT_AMOUNT_PATTERN =
            java.util.regex.Pattern.compile("(?:[¥￥$]\\s*\\d+(?:\\.\\d{1,2})?|\\d+(?:\\.\\d{1,2})?\\s*元|\\d+\\.\\d{1,2})");

    private static final String[] HOME_NAV_TOKENS = {
            "微信", "通讯录", "发现", "我", "消息", "首页", "购物车", "我的", "搜索",
            "朋友圈", "小程序", "服务", "收付款", "扫一扫", "卡包", "表情", "设置",
            "全部订单", "待付款", "待收货", "待发货", "退款/售后", "淘宝", "天猫",
            "逛逛", "视频", "直播", "消息中心", "个人中心", "推荐", "关注", "附近"
    };

    private static final String[] HOME_ACTIVITY_MARKERS = {
            "LauncherUI", "TabLauncherActivity", ".ui.HomeActivity", "MainTabActivity"
    };

    public enum Mode {
        /** 页面出现强账单/支付结果标识：等待短暂稳定后截屏。 */
        CONFIRMED_SCENE,
        /** 节点为空或极少文本：受限次数与冷却的静默试探。 */
        SILENT_PROBE,
        /** 页面仍在支付/加载中：等待下一次扫描，不立即截屏。 */
        TRANSITIONAL_RETRY,
        /** 明确不触发。 */
        DENY
    }

    public static final class Evaluation {
        public final Mode mode;
        public final String reason;

        Evaluation(Mode mode, String reason) {
            this.mode = mode;
            this.reason = reason == null ? "" : reason;
        }
    }

    private SeamlessScenePolicy() {
    }

    /** 判断包名是否属于已支持的无感记账场景渠道。 */
    public static boolean isSupportedPackage(String packageName) {
        return packageName != null && SUPPORTED_PACKAGES.contains(packageName);
    }

    /**
     * 评估当前页面是否允许无感 AI 兜底。
     *
     * @param packageName 前台包名
     * @param className   最近一次无障碍事件类名（可为空）
     * @param rawLines    页面可读文本行（方法内部会截断到 {@link #MAX_SCENE_LINES}）
     * @param imeVisible  输入法窗口是否可见
     * @param inCall      是否处于语音/视频通话
     */
    public static Evaluation evaluate(String packageName,
                                      String className,
                                      List<String> rawLines,
                                      boolean imeVisible,
                                      boolean inCall) {
        if (inCall) return new Evaluation(Mode.DENY, "通话中");
        if (imeVisible) return new Evaluation(Mode.DENY, "输入法可见");
        if (!isSupportedPackage(packageName)) return new Evaluation(Mode.DENY, "非支持渠道");

        List<String> lines = boundedLines(rawLines);
        String joined = joinLower(lines);
        String cls = className == null ? "" : className;

        boolean terminalSuccess = containsAny(joined, TERMINAL_SUCCESS_KEYWORDS);
        if (!terminalSuccess && containsAny(joined, NON_TERMINAL_CHECKOUT_KEYWORDS)) {
            return new Evaluation(Mode.DENY, "待付款/收银台未终态");
        }

        boolean strong = containsAny(joined, STRONG_SCENE_KEYWORDS);
        if (!strong && containsAny(joined, TRANSITIONAL_KEYWORDS)) {
            return new Evaluation(Mode.TRANSITIONAL_RETRY, "支付/加载过渡中");
        }
        if (strong) {
            return new Evaluation(Mode.CONFIRMED_SCENE, "命中支付/账单强场景词");
        }

        int structureHits = countMatches(joined, STRUCTURE_KEYWORDS);
        boolean hasAmount = STRICT_AMOUNT_PATTERN.matcher(joined).find();
        if (structureHits >= 2 || (structureHits >= 1 && hasAmount)) {
            return new Evaluation(Mode.CONFIRMED_SCENE, "命中账单结构字段");
        }

        if (isHomeActivity(cls) || isHomeNavOnly(lines)) {
            return new Evaluation(Mode.DENY, "首页/导航页");
        }
        if (lines.isEmpty()) {
            return new Evaluation(Mode.SILENT_PROBE, "空节点页面");
        }
        if (lines.size() <= 2 && joined.length() <= 12) {
            return new Evaluation(Mode.SILENT_PROBE, "极少文本空壳页面");
        }
        return new Evaluation(Mode.DENY, "未确认支付/账单场景");
    }

    /** 有界空壳试探：同一 pageKey 最多连续 2 次，耗尽后冷却 1800ms 再重置。 */
    public static boolean allowEmptyProbe(String pageKey, long nowElapsed) {
        String key = pageKey == null ? "" : pageKey;
        if (key.isEmpty()) return true;
        synchronized (LOCK) {
            ProbeState state = PROBE_STATES.get(key);
            if (state == null) {
                state = new ProbeState();
                PROBE_STATES.put(key, state);
            }
            if (state.attempts >= EMPTY_PROBE_MAX_ATTEMPTS) {
                if (nowElapsed >= state.lastAttemptElapsed
                        && nowElapsed - state.lastAttemptElapsed < EMPTY_PROBE_COOLDOWN_MS) {
                    return false;
                }
                state.attempts = 0;
            }
            state.attempts++;
            state.lastAttemptElapsed = nowElapsed;
            return true;
        }
    }

    /** 页面确认进入强场景后重置该页试探计数。 */
    public static void resetProbe(String pageKey) {
        if (pageKey == null || pageKey.isEmpty()) return;
        synchronized (LOCK) {
            PROBE_STATES.remove(pageKey);
        }
    }

    static List<String> boundedLines(List<String> rawLines) {
        List<String> out = new ArrayList<>();
        if (rawLines == null) return out;
        for (String line : rawLines) {
            if (line == null) continue;
            String trimmed = line.trim();
            if (trimmed.isEmpty()) continue;
            out.add(trimmed.length() > 120 ? trimmed.substring(0, 120) : trimmed);
            if (out.size() >= MAX_SCENE_LINES) break;
        }
        return out;
    }

    private static String joinLower(List<String> lines) {
        StringBuilder sb = new StringBuilder();
        for (String line : lines) {
            if (sb.length() > 0) sb.append(' ');
            sb.append(line);
        }
        return sb.toString().toLowerCase(Locale.ROOT);
    }

    private static boolean containsAny(String text, String[] keywords) {
        for (String keyword : keywords) {
            if (text.contains(keyword.toLowerCase(Locale.ROOT))) return true;
        }
        return false;
    }

    private static int countMatches(String text, String[] keywords) {
        int count = 0;
        for (String keyword : keywords) {
            if (text.contains(keyword.toLowerCase(Locale.ROOT))) count++;
        }
        return count;
    }

    private static boolean isHomeActivity(String className) {
        if (className == null || className.isEmpty()) return false;
        for (String marker : HOME_ACTIVITY_MARKERS) {
            if (className.contains(marker)) return true;
        }
        return false;
    }

    /** 整页文本全部是首页导航/标签词（且没有金额数字）时判为首页，避免截屏。 */
    private static boolean isHomeNavOnly(List<String> lines) {
        if (lines == null || lines.isEmpty()) return false;
        boolean sawHomeToken = false;
        for (String line : lines) {
            String clean = line.replaceAll("[\\s·•>›»]+", "");
            if (clean.isEmpty()) continue;
            if (clean.matches(".*\\d+(?:\\.\\d{1,2})?.*")) return false;
            boolean token = false;
            for (String home : HOME_NAV_TOKENS) {
                if (clean.equals(home) || (clean.length() <= 6 && clean.contains(home))) {
                    token = true;
                    break;
                }
            }
            if (!token) return false;
            sawHomeToken = true;
        }
        return sawHomeToken;
    }

    private static final class ProbeState {
        int attempts = 0;
        long lastAttemptElapsed = 0L;
    }
}

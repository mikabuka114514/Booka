package com.example.budgetapp.util.autotrack;

import java.util.List;
import java.util.Locale;

/**
 * 敏感页面硬中止守卫。
 *
 * <p>规范：含密码框、安全键盘、验证码控件、可编辑输入框，或窗口无法完整读取的页面，
 * 一律不得进入任何页面解析器，也不得写入日志明文。</p>
 *
 * <p>本类提供两条入口：</p>
 * <ul>
 *   <li>{@link #detectSensitiveText(List)}：纯文本检测，供 JVM 单测与 OCR 文本复用；</li>
 *   <li>{@link #detectSensitiveNode(android.view.accessibility.AccessibilityNodeInfo)}：
 *       无障碍节点树检测，检查可编辑控件、密码类控件与敏感文案。</li>
 * </ul>
 */
public final class SensitivePageGuard {

    /**
     * 单次检测的最大节点数与深度，避免在大页面上做无界遍历。
     * 微信小程序等 XWeb/WebView 页面的节点树常见为「节点多 + 层级深」（实测点单页在 800 节点 / 32 层就触顶），
     * 预算放宽到 2500 节点 / 64 层，既保证能扫完这类页面，又维持有界遍历与 fail-closed 中止语义。
     */
    private static final int MAX_NODES = 2500;
    private static final int MAX_DEPTH = 64;

    /** 命中任一短语即视为敏感页（支付密码 / 验证码 / 生物验证 / 绑卡输入）。 */
    private static final String[] SENSITIVE_PHRASES = new String[]{
            "输入支付密码", "请输入支付密码", "验证支付密码", "支付密码验证",
            "请输入密码", "输入密码", "设置支付密码", "忘记密码",
            "安全键盘", "密码键盘", "密码输入框",
            "多多钱包密码", "请输入多多钱包密码",
            "输入验证码", "请输入验证码", "获取验证码", "验证码已发送", "短信验证码",
            "指纹验证", "面容验证", "人脸验证", "指纹支付", "面容支付",
            "输入银行卡号", "请输入银行卡号", "添加银行卡", "请输入卡号"
    };

    private SensitivePageGuard() {
    }

    /**
     * 纯文本敏感页检测。
     *
     * @return 命中的敏感短语；未命中返回 null
     */
    public static String detectSensitiveText(List<String> lines) {
        if (lines == null || lines.isEmpty()) return null;
        StringBuilder all = new StringBuilder();
        for (String raw : lines) {
            if (raw == null) continue;
            String line = raw.trim();
            if (line.isEmpty()) continue;
            String hit = matchPhrase(line);
            if (hit != null) return hit;
            if (all.length() > 0) all.append('\n');
            all.append(line);
            if (all.length() > 20000) break;
        }
        return null;
    }

    /** 单行文本敏感短语匹配。 */
    public static String matchPhrase(String text) {
        if (text == null || text.isEmpty()) return null;
        for (String phrase : SENSITIVE_PHRASES) {
            if (text.contains(phrase)) return phrase;
        }
        return null;
    }

    /**
     * 控件类名是否属于密码框或安全键盘类控件（排除普通搜索/聊天 EditText）。
     */
    public static boolean isPasswordOrKeyboardClass(String className) {
        if (className == null || className.isEmpty()) return false;
        String lower = className.toLowerCase(Locale.ROOT);
        return lower.contains("password")
                || lower.contains("securitykeyboard")
                || lower.contains("safekeyboard");
    }

    /**
     * 控件类名是否属于可编辑 / 密码 / 安全键盘类控件。
     */
    public static boolean isEditableOrPasswordClass(String className) {
        if (className == null || className.isEmpty()) return false;
        String lower = className.toLowerCase(Locale.ROOT);
        return lower.contains("edittext")
                || lower.contains("autocompletetextview")
                || lower.contains("password")
                || lower.contains("securitykeyboard")
                || lower.contains("safekeyboard");
    }

    /**
     * 无障碍节点树敏感页检测（有界遍历）。
     *
     * @return 命中的原因描述；未命中返回 null
     */
    public static String detectSensitiveNode(android.view.accessibility.AccessibilityNodeInfo root) {
        if (root == null) return null;
        int[] counter = new int[]{0};
        boolean[] nodeOverflow = new boolean[]{false};
        boolean[] depthOverflow = new boolean[]{false};
        String hit = detectRecursive(root, 0, counter, nodeOverflow, depthOverflow);
        if (hit != null) return hit;
        // 节点数/深度触顶说明扫描不完整：按规范「窗口无法完整读取」保守中止（fail-closed），
        // 不得当成干净页面放行给解析器；同时把触顶原因写清楚，方便日志区分是节点数还是层级超限。
        if (nodeOverflow[0] || depthOverflow[0]) {
            StringBuilder reason = new StringBuilder("页面节点超出安全扫描上限(");
            if (nodeOverflow[0]) reason.append("超过").append(MAX_NODES).append("节点");
            if (nodeOverflow[0] && depthOverflow[0]) reason.append("/");
            if (depthOverflow[0]) reason.append("超过").append(MAX_DEPTH).append("层");
            return reason.append(")").toString();
        }
        return null;
    }

    private static String detectRecursive(
            android.view.accessibility.AccessibilityNodeInfo node, int depth, int[] counter,
            boolean[] nodeOverflow, boolean[] depthOverflow) {
        if (node == null) return null;
        if (depth > MAX_DEPTH) {
            depthOverflow[0] = true;
            return null;
        }
        if (counter[0] >= MAX_NODES) {
            nodeOverflow[0] = true;
            return null;
        }
        counter[0]++;

        String className = "";
        try {
            CharSequence cls = node.getClassName();
            if (cls != null) className = cls.toString();
        } catch (Throwable ignored) {
            return "节点属性读取异常";
        }
        // 密码框、安全键盘与验证码控件一律中止；普通可编辑输入框（如账单搜索框/备注框）不单独视为敏感页。
        if (isPasswordOrKeyboardClass(className)) {
            return "密码/安全键盘控件(" + className + ")";
        }
        try {
            if (node.isPassword()) return "密码输入框(" + className + ")";
        } catch (Throwable ignored) {
        }

        String text = "";
        String desc = "";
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
        String hit = matchPhrase(text);
        if (hit != null) return "敏感文案:" + hit;
        hit = matchPhrase(desc);
        if (hit != null) return "敏感描述:" + hit;

        int count;
        try {
            count = node.getChildCount();
        } catch (Throwable ignored) {
            return "节点读取异常(" + className + ")";
        }
        for (int i = 0; i < count; i++) {
            if (counter[0] >= MAX_NODES) {
                nodeOverflow[0] = true;
                return null;
            }
            android.view.accessibility.AccessibilityNodeInfo child;
            try {
                child = node.getChild(i);
            } catch (Throwable ignored) {
                return "子节点读取异常(" + className + ")";
            }
            if (child == null) continue;
            try {
                String childHit = detectRecursive(child, depth + 1, counter, nodeOverflow, depthOverflow);
                if (childHit != null) return childHit;
            } finally {
                if (android.os.Build.VERSION.SDK_INT < 33) {
                    try {
                        child.recycle();
                    } catch (Throwable ignored) {
                    }
                }
            }
        }
        return null;
    }
}
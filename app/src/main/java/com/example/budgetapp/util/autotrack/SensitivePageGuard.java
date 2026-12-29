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
    private static final int MAX_TEXT_CHARS = 20_000;
    private static final int CROSS_LINE_TAIL_CHARS = 32;
    private static final String TEXT_OVERFLOW_REASON = "文本超出敏感检测安全上限";

    /** 命中任一短语即视为敏感页（支付密码 / 验证码 / 生物验证 / 绑卡输入 / 安全码）。 */
    private static final String[] SENSITIVE_PHRASES = new String[]{
            "输入支付密码", "请输入支付密码", "验证支付密码", "支付密码验证",
            "交易密码", "登录密码", "取款密码", "解锁密码",
            "请输入密码", "输入密码", "设置支付密码", "忘记密码",
            "安全键盘", "密码键盘", "密码输入框",
            "多多钱包密码", "请输入多多钱包密码",
            "输入验证码", "请输入验证码", "获取验证码", "验证码已发送", "短信验证码",
            "动态口令", "安全码", "cvv", "cvc",
            "指纹验证", "面容验证", "人脸验证", "请验证指纹", "请验证面容", "指纹支付", "面容支付",
            "密码框",
            "输入银行卡号", "请输入银行卡号", "添加银行卡", "请输入卡号",
            "身份证号", "请输入身份证", "卡有效期", "请输入有效期", "银行卡有效期"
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
        int totalChars = 0;
        String prevNorm = "";
        for (String raw : lines) {
            if (raw == null) continue;
            totalChars += raw.length();
            if (totalChars > MAX_TEXT_CHARS) {
                return TEXT_OVERFLOW_REASON;
            }
            String norm = normalizeForMatch(raw);
            if (norm.isEmpty()) continue;
            String hit = matchNormalizedPhrase(norm);
            if (hit != null) return hit;
            if (!prevNorm.isEmpty()) {
                int tailStart = Math.max(0, prevNorm.length() - CROSS_LINE_TAIL_CHARS);
                int headEnd = Math.min(norm.length(), CROSS_LINE_TAIL_CHARS);
                hit = matchNormalizedPhrase(prevNorm.substring(tailStart) + norm.substring(0, headEnd));
                if (hit != null) return hit;
            }
            prevNorm = norm;
        }
        return null;
    }

    /** 单行文本敏感短语匹配（剥离零宽字符、NBSP 与空白防绕过）。 */
    public static String matchPhrase(String text) {
        if (text == null || text.isEmpty()) return null;
        return matchNormalizedPhrase(normalizeForMatch(text));
    }

    private static String matchNormalizedPhrase(String normalized) {
        if (normalized == null || normalized.isEmpty()) return null;
        for (String phrase : SENSITIVE_PHRASES) {
            if (normalized.contains(phrase)) return phrase;
        }
        return null;
    }

    private static String normalizeForMatch(String raw) {
        if (raw == null || raw.isEmpty()) return "";
        StringBuilder sb = new StringBuilder(raw.length());
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c == '\u00A0' || c == '\uFEFF'
                    || (c >= '\u200B' && c <= '\u200F')
                    || (c >= '\u2028' && c <= '\u202F')
                    || Character.isWhitespace(c)
                    || Character.getType(c) == Character.FORMAT) {
                continue;
            }
            sb.append(c < 128 ? Character.toLowerCase(c) : c);
        }
        return sb.toString();
    }

    /**
     * 控件类名是否属于密码框或安全键盘类控件（排除普通搜索/聊天 EditText）。
     */
    public static boolean isPasswordOrKeyboardClass(String className) {
        if (className == null || className.isEmpty()) return false;
        String lower = className.toLowerCase(Locale.ROOT);
        return lower.contains("password")
                || lower.contains("securitykeyboard")
                || lower.contains("securekeyboard")
                || lower.contains("safekeyboard")
                || lower.contains("paykeyboard")
                || lower.contains("passkeyboard")
                || lower.contains("pinpad");
    }

    private static boolean isSensitiveViewId(String viewId) {
        if (viewId == null || viewId.isEmpty()) return false;
        String lower = viewId.toLowerCase(Locale.ROOT);
        return lower.contains("password")
                || lower.contains("passcode")
                || lower.contains("pinpad")
                || lower.contains("safe_keyboard")
                || lower.contains("safekeyboard")
                || lower.contains("secure_keyboard")
                || lower.contains("security_keyboard")
                || lower.contains("verify_code")
                || lower.contains("captcha")
                || lower.contains("cvv");
    }

    private static boolean isPasswordInputType(int inputType) {
        int cls = inputType & 0x0F;
        int variation = inputType & 0x0FF0;
        if (cls == 0x01) { // TYPE_CLASS_TEXT
            return variation == 0x80 || variation == 0x90 || variation == 0xE0;
        }
        if (cls == 0x02) { // TYPE_CLASS_NUMBER
            return variation == 0x10;
        }
        return false;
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
     * 敏感页判定分级结果。
     * CLEAR：当前已扫描范围内未发现敏感特征且读取完整；
     * SENSITIVE：明确命中密码框/安全键盘/验证码/敏感文案/敏感 ID；
     * SKIP_RETRY：读取节点属性出现瞬时异常或节点/深度超预算，本轮应安全跳过，
     *             但不应据此标记支付入口页或写入“敏感页面”误导日志。
     */
    public enum Verdict {
        CLEAR,
        SENSITIVE,
        SKIP_RETRY
    }

    /** 分级判定结果载体（reason 在 CLEAR 时为 null）。 */
    public static final class Analysis {
        public final Verdict verdict;
        public final String reason;

        private Analysis(Verdict verdict, String reason) {
            this.verdict = verdict;
            this.reason = reason;
        }

        private static Analysis clear() {
            return new Analysis(Verdict.CLEAR, null);
        }

        private static Analysis sensitive(String reason) {
            return new Analysis(Verdict.SENSITIVE, reason);
        }

        private static Analysis skipRetry(String reason) {
            return new Analysis(Verdict.SKIP_RETRY, reason);
        }
    }

    /**
     * 无障碍节点树敏感页检测（有界遍历，保持原有签名与返回契约）。
     *
     * @return 命中的原因描述；root 为空或属性读取异常均保守返回中止原因（fail-closed）；未命中返回 null
     */
    public static String detectSensitiveNode(android.view.accessibility.AccessibilityNodeInfo root) {
        Analysis analysis = analyzeSensitiveNode(root);
        return analysis.verdict == Verdict.CLEAR ? null : analysis.reason;
    }

    /**
     * 分级敏感页分析：区分「明确敏感页」「本轮读取异常/超预算需跳过」与「干净页面」。
     * 两者在未确认干净前均 fail-closed 不交给解析器，但调用方只对 SENSITIVE 执行入口页冷却标记。
     */
    public static Analysis analyzeSensitiveNode(android.view.accessibility.AccessibilityNodeInfo root) {
        if (root == null) return Analysis.skipRetry("窗口根节点为空");
        int[] counter = new int[]{0};
        boolean[] nodeOverflow = new boolean[]{false};
        boolean[] depthOverflow = new boolean[]{false};
        Analysis best = analyzeRecursive(root, 0, counter, nodeOverflow, depthOverflow);
        if (best.verdict == Verdict.SENSITIVE) return best;
        if (nodeOverflow[0] || depthOverflow[0]) {
            StringBuilder reason = new StringBuilder("页面节点超出安全扫描上限(");
            if (nodeOverflow[0]) reason.append("超过").append(MAX_NODES).append("节点");
            if (nodeOverflow[0] && depthOverflow[0]) reason.append("/");
            if (depthOverflow[0]) reason.append("超过").append(MAX_DEPTH).append("层");
            return Analysis.skipRetry(reason.append(")").toString());
        }
        return best;
    }

    private static Analysis analyzeRecursive(
            android.view.accessibility.AccessibilityNodeInfo node, int depth, int[] counter,
            boolean[] nodeOverflow, boolean[] depthOverflow) {
        if (node == null) return Analysis.clear();
        if (depth > MAX_DEPTH) {
            depthOverflow[0] = true;
            return Analysis.clear();
        }
        if (counter[0] >= MAX_NODES) {
            nodeOverflow[0] = true;
            return Analysis.clear();
        }
        counter[0]++;

        String className = "";
        try {
            CharSequence cls = node.getClassName();
            if (cls != null) className = cls.toString();
        } catch (Throwable ignored) {
            return Analysis.skipRetry("节点属性读取异常");
        }
        // 密码框、安全键盘与验证码控件一律中止；普通可编辑输入框（如账单搜索框/备注框）不单独视为敏感页。
        if (isPasswordOrKeyboardClass(className)) {
            return Analysis.sensitive("密码/安全键盘控件(" + className + ")");
        }
        try {
            if (node.isPassword()) return Analysis.sensitive("密码输入框(" + className + ")");
        } catch (Throwable ignored) {
            return Analysis.skipRetry("密码属性读取异常(" + className + ")");
        }
        try {
            if (isPasswordInputType(node.getInputType())) {
                return Analysis.sensitive("密码输入类型控件(" + className + ")");
            }
        } catch (Throwable ignored) {
            return Analysis.skipRetry("输入类型读取异常(" + className + ")");
        }
        try {
            String viewId = node.getViewIdResourceName();
            if (isSensitiveViewId(viewId)) {
                return Analysis.sensitive("敏感控件ID(" + viewId + ")");
            }
        } catch (Throwable ignored) {
            return Analysis.skipRetry("控件ID读取异常(" + className + ")");
        }

        String text = "";
        String desc = "";
        String hint = "";
        try {
            CharSequence t = node.getText();
            if (t != null) text = t.toString();
        } catch (Throwable ignored) {
            return Analysis.skipRetry("节点文本读取异常(" + className + ")");
        }
        try {
            CharSequence d = node.getContentDescription();
            if (d != null) desc = d.toString();
        } catch (Throwable ignored) {
            return Analysis.skipRetry("节点描述读取异常(" + className + ")");
        }
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            try {
                CharSequence h = node.getHintText();
                if (h != null) hint = h.toString();
            } catch (Throwable ignored) {
                return Analysis.skipRetry("节点提示读取异常(" + className + ")");
            }
        }
        String hit = matchPhrase(text);
        if (hit != null) return Analysis.sensitive("敏感文案:" + hit);
        hit = matchPhrase(desc);
        if (hit != null) return Analysis.sensitive("敏感描述:" + hit);
        hit = matchPhrase(hint);
        if (hit != null) return Analysis.sensitive("敏感提示:" + hit);

        int count;
        try {
            count = node.getChildCount();
        } catch (Throwable ignored) {
            return Analysis.skipRetry("节点读取异常(" + className + ")");
        }
        Analysis pendingSkip = null;
        for (int i = 0; i < count; i++) {
            if (counter[0] >= MAX_NODES) {
                nodeOverflow[0] = true;
                break;
            }
            android.view.accessibility.AccessibilityNodeInfo child;
            try {
                child = node.getChild(i);
            } catch (Throwable ignored) {
                if (pendingSkip == null) {
                    pendingSkip = Analysis.skipRetry("子节点读取异常(" + className + ")");
                }
                continue;
            }
            if (child == null) continue;
            try {
                Analysis childRes = analyzeRecursive(child, depth + 1, counter, nodeOverflow, depthOverflow);
                if (childRes.verdict == Verdict.SENSITIVE) return childRes;
                if (childRes.verdict == Verdict.SKIP_RETRY && pendingSkip == null) {
                    pendingSkip = childRes;
                }
            } finally {
                if (android.os.Build.VERSION.SDK_INT < 33) {
                    try {
                        child.recycle();
                    } catch (Throwable ignored) {
                    }
                }
            }
        }
        return pendingSkip != null ? pendingSkip : Analysis.clear();
    }
}
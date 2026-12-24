package com.example.budgetapp.util.autotrack;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 支付访问标识：按包名维护「当前这一次支付访问」的稳定身份。
 *
 * <p>用途（对应「双级指纹 + 支付访问标识」规范）：</p>
 * <ul>
 *   <li>同一支付成功页因切后台、窗口重建或服务重连再次出现时，访问标识保持不变，
 *       配合同页防重签名继续抑制重复；</li>
 *   <li>只有核实发生了应用内迁移（进入密码 / 验证码 / 安全键盘 / 可编辑输入等支付入口页）时，
 *       才开始新的访问身份 —— 这样连续两笔同额真实消费不会被 10 分钟同页抑制错误拦截。</li>
 * </ul>
 *
 * <p>纯内存实现，不持久化；不保存任何敏感文本。</p>
 */
public final class PaymentVisitTracker {

    /** 单次支付访问最长存活时间：超过后自动视为新访问。 */
    public static final long VISIT_TTL_MS = 10 * 60 * 1000L;
    /** 同一入口页在短时间内被反复扫描（如密码页文本刷新）时的去抖窗口。 */
    private static final long ENTRY_DEBOUNCE_MS = 3000L;
    private static final int MAX_VISITS = 128;

    private static final class Visit {
        final String id;
        final long startedAt;
        long lastEntryAt;

        Visit(String id, long startedAt, long lastEntryAt) {
            this.id = id;
            this.startedAt = startedAt;
            this.lastEntryAt = lastEntryAt;
        }
    }

    private static final Map<String, Visit> VISITS =
            new LinkedHashMap<String, Visit>(32, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Visit> eldest) {
                    return size() > MAX_VISITS;
                }
            };
    private static long seq = 0L;

    private PaymentVisitTracker() {
    }

    /**
     * 返回该包名当前支付访问的稳定标识；不存在或已过期时创建新的访问。
     */
    public static synchronized String visitIdFor(String packageName, long nowMs) {
        if (packageName == null || packageName.isEmpty()) return "anon#" + (++seq);
        evictExpired(nowMs);
        Visit v = VISITS.get(packageName);
        if (v == null || nowMs < v.startedAt || nowMs - v.startedAt > VISIT_TTL_MS) {
            v = newVisit(packageName, nowMs);
        }
        return v.id;
    }

    /**
     * 采集到支付入口页（密码 / 验证码 / 安全键盘 / 可编辑输入框 / 确认页）时调用：
     * 开启一次新的支付访问。同一入口页短时间内的重复扫描会去抖，不会反复开新访问。
     */
    public static synchronized void markEntryPageSeen(String packageName, long nowMs) {
        if (packageName == null || packageName.isEmpty()) return;
        evictExpired(nowMs);
        Visit v = VISITS.get(packageName);
        if (v != null && nowMs >= v.lastEntryAt && nowMs - v.lastEntryAt < ENTRY_DEBOUNCE_MS) {
            return;
        }
        Visit n = newVisit(packageName, nowMs);
        n.lastEntryAt = nowMs;
    }

    /** 拼入同页防重签名 / 指纹的访问标签（同一访问内稳定，不同访问必不同）。 */
    public static String visitTag(String packageName, long nowMs) {
        return (packageName == null ? "" : packageName) + "@" + visitIdFor(packageName, nowMs);
    }

    /** 当前是否存在未过期的访问（单测 / 排查用）。 */
    public static synchronized boolean hasActiveVisit(String packageName) {
        return hasActiveVisit(packageName, System.currentTimeMillis());
    }

    public static synchronized boolean hasActiveVisit(String packageName, long nowMs) {
        if (packageName == null || packageName.isEmpty()) return false;
        Visit v = VISITS.get(packageName);
        if (v == null) return false;
        if (nowMs < v.startedAt || nowMs - v.startedAt > VISIT_TTL_MS) {
            VISITS.remove(packageName);
            return false;
        }
        return true;
    }

    private static void evictExpired(long nowMs) {
        Iterator<Map.Entry<String, Visit>> it = VISITS.entrySet().iterator();
        while (it.hasNext()) {
            Visit v = it.next().getValue();
            if (v == null || nowMs < v.startedAt || nowMs - v.startedAt > VISIT_TTL_MS) {
                it.remove();
            }
        }
    }

    private static Visit newVisit(String packageName, long nowMs) {
        Visit v = new Visit(packageName + "#" + (++seq), nowMs, 0L);
        VISITS.put(packageName, v);
        return v;
    }

    /** 清理运行期访问状态（服务重连/销毁时调用，避免跨会话残留）。 */
    public static synchronized void reset() {
        VISITS.clear();
    }

    /** 单测用：清空全部访问状态。 */
    public static synchronized void resetForTest() {
        reset();
        seq = 0L;
    }
}
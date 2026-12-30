package com.example.budgetapp.util.autotrack;

import android.content.Context;

import com.example.budgetapp.a11y.A11yRuleRepository;
import com.example.budgetapp.util.AssistantConfig;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * 无障碍自动记账动态包名监听策略（宽松智能白名单）。
 *
 * <p>不在 accessibility_service_config.xml 或 serviceInfo.packageNames 中写死包名，
 * 而是在运行时动态判定，以便用户随时切换「智能白名单 / 全部第三方应用」或追加自定义包名。</p>
 *
 * <p>「智能白名单」模式下满足任一条件即放行：</p>
 * <ol>
 *   <li>{@link ChannelRegistry} 已注册渠道；</li>
 *   <li>包名命中金融/银行/支付关键词（新装城商行、信用卡 App 自动兼容）；</li>
 *   <li>常见消费/出行/钱包/ParserRegistry 额外渠道兜底；</li>
 *   <li>用户手动添加的白名单包名；</li>
 *   <li>已启用的无障碍规则（{@link A11yRuleRepository}）绑定的包名。</li>
 * </ol>
 */
public final class AutoTrackPackagePolicy {

    /**
     * 宽松兜底的常见消费/出行/社交支付与 ParserRegistry 额外包名（精确匹配或 `pkg.*` 前缀）。
     */
    private static final Set<String> EXTRA_ALLOWLIST_PACKAGES = Collections.unmodifiableSet(
            new HashSet<>(Arrays.asList(
                    // ParserRegistry 额外渠道（通义千问）
                    "com.aliyun.tongyi",
                    // 常见含支付/红包/转账/收银台能力的社交与出行/消费 App
                    "com.tencent.mobileqq",
                    "com.sdu.didi.psnger",
                    "com.sdu.didi.gsui",
                    "com.autonavi.minimap",
                    "ctrip.android.view",
                    "com.Qunar",
                    "com.taobao.trip",
                    "com.MobileTicket",
                    "com.lucky.luckyclient",
                    "com.starbucks.cn",
                    "com.mcdonalds.gma.cn",
                    "com.yek.android.kfc.activitys",
                    "com.shizhuang.duapp",
                    "com.achievo.vipshop",
                    "com.sankuai.meituan.takeoutnew",
                    "com.xiaomi.jr",
                    "com.miui.tsmclient",
                    "com.finshell.wallet",
                    "com.nearme.wallet",
                    "com.vivo.wallet",
                    "com.hihonor.wallet",
                    "com.samsung.android.spay"
            ))
    );

    /**
     * 银行 / 金融 / 支付包名精确段词（按 '.' 分段匹配，避免无边界子串误放行伪造包或普通应用）。
     * 已核验的官方银行包名优先由 {@link BankAppCatalog#isBankApp(String)} 放行。
     */
    private static final Set<String> FINANCE_PACKAGE_SEGMENTS = Collections.unmodifiableSet(
            new HashSet<>(Arrays.asList(
                    "bank",
                    "wallet",
                    "finance",
                    "credit",
                    "icbc",
                    "chinamworld",
                    "ebank",
                    "mbank",
                    "mobilebank",
                    "mobilebanking",
                    "spdb",
                    "cmbc",
                    "ecitic",
                    "pingan",
                    "cebbank",
                    "psbc",
                    "cgbchina",
                    "dcep",
                    "alipay",
                    "tenpay",
                    "bestpay",
                    "lakala",
                    "yeepay",
                    "quickpass",
                    "mfinance",
                    "mybank"
            ))
    );

    private AutoTrackPackagePolicy() {
    }

    /** 不可关闭的核心系统/桌面包名硬排除集（防调用方漏传或配置覆盖）。 */
    private static final Set<String> CORE_SYSTEM_SKIP_PACKAGES = Collections.unmodifiableSet(
            new HashSet<>(Arrays.asList(
                    "com.android.systemui",
                    "com.android.intentresolver",
                    "android",
                    "com.miui.home",
                    "com.android.launcher",
                    "com.android.launcher3",
                    "com.google.android.apps.nexuslauncher",
                    "com.huawei.android.launcher",
                    "com.hihonor.android.launcher",
                    "com.oppo.launcher",
                    "com.coloros.launcher",
                    "com.vivo.launcher",
                    "com.sec.android.app.launcher",
                    "com.oplus.camera",
                    "com.android.camera"
            ))
    );

    /**
     * 运行时判断是否应监听并扫描该包名（含规则引擎与用户配置）。
     */
    public static boolean shouldMonitorPackage(Context context,
                                               String packageName,
                                               AssistantConfig config,
                                               String ownPackageName,
                                               Set<String> systemSkipPackages) {
        if (packageName == null || packageName.isEmpty()) return false;
        if (packageName.equals(ownPackageName)) return false;
        if (isCoreSystemSkipPackage(packageName)) return false;
        if (systemSkipPackages != null && systemSkipPackages.contains(packageName)) return false;

        boolean allowlistMode = config == null || config.isAllowlistModeEnabled();
        if (!allowlistMode) return true;

        // 按代价升序短路：内置渠道 / 常见兜底 / 银行金融段词均为纯内存 O(1) 检查，
        // 避免高频事件无条件访问 SharedPreferences 与 A11yRuleRepository 数据库。
        if (ChannelRegistry.isRegisteredPackage(packageName)
                || "com.aliyun.tongyi".equals(packageName)
                || matchesExtraAllowlist(packageName)
                || BankAppCatalog.isBankApp(packageName)
                || matchesFinanceToken(packageName)) {
            return true;
        }
        Set<String> userAllowlist = config != null
                ? config.getAllowlistPackages()
                : Collections.emptySet();
        if (userAllowlist != null && userAllowlist.contains(packageName)) {
            return true;
        }
        if (context != null) {
            try {
                return A11yRuleRepository.hasEnabledRuleForPackage(context, packageName);
            } catch (Throwable ignored) {
            }
        }
        return false;
    }

    /**
     * 纯函数判定：在「智能白名单」模式下该包名是否放行（供单测直接覆盖）。
     */
    public static boolean isAllowedInAllowlistMode(String packageName,
                                                   Set<String> userAllowlist,
                                                   boolean hasEnabledCustomRule) {
        return !allowlistReason(packageName, userAllowlist, hasEnabledCustomRule).isEmpty();
    }

    /**
     * 返回「智能白名单」模式下该包名的放行来源标签；未放行返回空串。
     */
    public static String allowlistReason(String packageName,
                                         Set<String> userAllowlist,
                                         boolean hasEnabledCustomRule) {
        if (packageName == null || packageName.isEmpty()) return "";
        if (ChannelRegistry.isRegisteredPackage(packageName) || "com.aliyun.tongyi".equals(packageName)) {
            return "内置渠道";
        }
        if (hasEnabledCustomRule) return "规则绑定";
        if (matchesExtraAllowlist(packageName)) return "常见兜底";
        if (BankAppCatalog.isBankApp(packageName) || matchesFinanceToken(packageName)) return "银行·金融";
        if (userAllowlist != null && userAllowlist.contains(packageName)) return "已自选";
        return "";
    }

    /**
     * 是否为高频快响应渠道（保持 80ms 防抖 / 180ms 最小间隔，不拖慢支付结果页弹出）。
     */
    public static boolean isFastChannel(String packageName) {
        if (packageName == null || packageName.isEmpty()) return false;
        return ChannelRegistry.isRegisteredPackage(packageName)
                || "com.aliyun.tongyi".equals(packageName);
    }

    /** 是否属于不可监听的核心系统/桌面包名。 */
    public static boolean isCoreSystemSkipPackage(String packageName) {
        return packageName != null && CORE_SYSTEM_SKIP_PACKAGES.contains(packageName);
    }

    private static boolean matchesExtraAllowlist(String packageName) {
        return EXTRA_ALLOWLIST_PACKAGES.contains(packageName);
    }

    private static boolean matchesFinanceToken(String packageName) {
        String lower = packageName.toLowerCase(Locale.ROOT);
        int start = 0;
        int len = lower.length();
        while (start < len) {
            int dot = lower.indexOf('.', start);
            if (dot < 0) dot = len;
            if (dot > start && FINANCE_PACKAGE_SEGMENTS.contains(lower.substring(start, dot))) {
                return true;
            }
            start = dot + 1;
        }
        return false;
    }
}

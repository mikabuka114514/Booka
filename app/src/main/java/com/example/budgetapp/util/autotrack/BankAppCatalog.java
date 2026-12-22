package com.example.budgetapp.util.autotrack;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * 常见银行 / 银行信用卡 App 的包名与中文名称目录。
 *
 * <p>注意：这不是自动记账的“应用白名单”，无障碍服务对任意第三方 App 都生效，
 * 未收录的银行 App 也会走 {@link BankDetailRules} 通用交易详情识别。
 * 本目录只用于把确认过的官方包名映射成可读的银行名称，供确认卡片 / 日志 / 诊断展示，
 * 避免统一显示成“自动记账”。包名均按小米应用商店 / 应用宝公开页面核对。</p>
 */
public final class BankAppCatalog {

    private static final Map<String, String> BANK_APPS;
    private static final Map<String, String> LOWER_INDEX;

    static {
        Map<String, String> map = new LinkedHashMap<>();
        // 国有六大行
        map.put("com.icbc", "中国工商银行");
        map.put("com.android.bankabc", "中国农业银行");
        map.put("com.chinamworld.bocmbci", "中国银行");
        map.put("com.chinamworld.main", "中国建设银行");
        map.put("com.bankcomm.Bankcomm", "交通银行");
        map.put("com.bankcomm.maidanba", "交通银行买单吧");
        map.put("com.yitong.mbank.psbc", "邮储银行");

        // 股份制商业银行
        map.put("cmb.pb", "招商银行");
        map.put("com.cmbchina.ccd.pluto.cmbActivity", "招商银行掌上生活");
        map.put("cn.com.spdb.mobilebank.per", "浦发银行");
        map.put("com.spdbccc.app", "浦发银行浦大喜奔");
        map.put("com.ecitic.bank.mobile", "中信银行");
        map.put("com.citiccard.mobilebank", "中信银行动卡空间");
        map.put("com.cebbank.mobile.cemb", "光大银行");
        map.put("com.ebank.creditcard", "光大银行阳光惠生活");
        map.put("cn.com.cmbc.newmbank", "民生银行");
        map.put("com.cmbc.cc.mbank", "民生银行全民生活");
        map.put("com.pingan.paces.ccms", "平安口袋银行");
        map.put("com.cib.cibmb", "兴业银行");
        map.put("com.cgbchina.xpt", "广发银行");
        map.put("com.hxb.mobile.client", "华夏银行");
        map.put("com.czbank.mbank", "浙商银行");
        map.put("com.hfbank.mobile", "恒丰银行");
        map.put("cn.com.cbhb.mbank.per", "渤海银行");

        // 城商行 / 互联网银行
        map.put("com.bankofbeijing.mobilebanking", "北京银行");
        map.put("cn.com.shbank.mper", "上海银行");
        map.put("cn.jsb.china", "江苏银行");
        map.put("com.nbbank", "宁波银行");
        map.put("cn.com.njcb.android.mobilebank", "南京银行");
        map.put("cn.com.hzb.mobilebank.per", "杭州银行");
        map.put("com.hsbank.mobilebank", "徽商银行");
        map.put("com.webank.wemoney", "微众银行");
        map.put("com.mybank.android.phone", "网商银行");

        Map<String, String> lower = new LinkedHashMap<>();
        for (Map.Entry<String, String> e : map.entrySet()) {
            lower.put(e.getKey().toLowerCase(Locale.ROOT), e.getValue());
        }
        BANK_APPS = Collections.unmodifiableMap(map);
        LOWER_INDEX = Collections.unmodifiableMap(lower);
    }

    private BankAppCatalog() {
    }

    /**
     * @return 已收录银行 App 的中文名称；未知包名返回 {@code null}
     */
    public static String displayName(String packageName) {
        if (packageName == null) return null;
        String pkg = packageName.trim();
        if (pkg.isEmpty()) return null;
        String name = BANK_APPS.get(pkg);
        if (name != null) return name;
        return LOWER_INDEX.get(pkg.toLowerCase(Locale.ROOT));
    }

    public static boolean isBankApp(String packageName) {
        return displayName(packageName) != null;
    }

    /** 只读包名目录，供测试/诊断使用。 */
    public static Map<String, String> all() {
        return BANK_APPS;
    }
}
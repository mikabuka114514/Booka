package com.example.budgetapp.recognition;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 可审计的默认识别规则包。
 *
 * <p>规则来源是“可观察行为”的重新实现，而不是复制竞品代码：
 * - 支持包与页面触发词参考钱迹 4.5.6 的公开资源/可读规则逻辑，并补齐 Tally 已存在的平台分支；
 * - OCR 按钮/券后噪声词参考钱迹对账单文本的过滤范围，重新整理为只过滤“整行噪声”，不删除商户名中的子串；
 * - 银行别名参考钱迹资产匹配中的全称/简称映射，作为 Tally 数据库模糊匹配前的规范化。</p>
 */
public final class RecognitionRulePack {

    private RecognitionRulePack() {}

    public static final int DEFAULT_TRIGGER_SEED_VERSION = 1;

    public static final String PKG_WECHAT = "com.tencent.mm";
    public static final String PKG_ALIPAY = "com.eg.android.AlipayGphone";
    public static final String PKG_JD = "com.jingdong.app.mall";
    public static final String PKG_PINDUODUO = "com.xunmeng.pinduoduo";
    public static final String PKG_DOUYIN = "com.ss.android.ugc.aweme";
    public static final String PKG_TAOBAO = "com.taobao.taobao";
    public static final String PKG_IDLEFISH = "com.taobao.idlefish";
    public static final String PKG_MEITUAN = "com.sankuai.meituan";
    public static final String PKG_MEITUAN_WAIMAI = "com.sankuai.meituan.takeoutnew";
    public static final String PKG_UNIONPAY = "com.unionpay";
    public static final String PKG_DOUSHENGSHENG = "com.ss.android.ugc.lifeservices";
    public static final String PKG_ELEME = "me.ele";
    public static final String PKG_DIGITAL_RMB = "cn.gov.pbc.dcep";

    private static final int EXPENSE = 0;
    private static final int INCOME = 1;

    private static final Map<String, Set<String>> EXPENSE_TRIGGERS = new LinkedHashMap<>();
    private static final Map<String, Set<String>> INCOME_TRIGGERS = new LinkedHashMap<>();

    // 热更新覆盖词表（仅作为内置触发词补充/兜底，不删默认短语、不放宽未知包）
    private static volatile Set<String> remoteStrongSuccessPhrases = Collections.emptySet();
    private static volatile Set<String> remoteRefundPhrases = Collections.emptySet();

    public static void setRemotePhraseOverrides(Set<String> strongSuccess, Set<String> refund) {
        remoteStrongSuccessPhrases = strongSuccess == null
                ? Collections.emptySet()
                : Collections.unmodifiableSet(new LinkedHashSet<>(strongSuccess));
        remoteRefundPhrases = refund == null
                ? Collections.emptySet()
                : Collections.unmodifiableSet(new LinkedHashSet<>(refund));
    }

    public static void clearRemotePhraseOverrides() {
        remoteStrongSuccessPhrases = Collections.emptySet();
        remoteRefundPhrases = Collections.emptySet();
    }

    public static Set<String> getRemoteStrongSuccessPhrases() {
        return remoteStrongSuccessPhrases;
    }

    public static Set<String> getRemoteRefundPhrases() {
        return remoteRefundPhrases;
    }

    /**
     * 仅收录足够强的支付/收款结果短语，避免“付款方式”“确认付款”等确认页按钮误触发。
     * 平台专属页面优先由 SelectToSpeakService 的处理器消费，这里只作为通用兜底。
     *
     * <p>退款口径统一：退款成功/退款到账/已退款不是收入，业务契约为
     * {@code type=0 + refundInflow=true + excludeFromStats=true}（由层 2 L2-4 归类为往来冲正/退款冲正），
     * 因此全部放在支出方向触发器集合中，收入集合不再包含退款短语。</p>
     */
    static {
        addPair(PKG_WECHAT,
                set("支付成功", "付款成功", "支付完成", "退款到账", "退款成功"),
                set("收款成功", "已收款", "已收钱", "收款到账", "转账-来自", "经营收款-来自",
                        "微信红包-来自", "二维码收款-", "已存入零钱", "已转入零钱", "已转入零钱通",
                        "领取成功已存入余额"));

        addPair(PKG_ALIPAY,
                set("支付成功", "付款成功", "交易成功", "支付完成", "付款完成", "代付成功",
                        "等待确认收货", "等待卖家发货", "卖家已发货", "已发货",
                        "退款成功", "退款到账"),
                set("收款成功", "已收款", "收款到账", "到账成功", "到账提醒", "收款通知", "向你付款"));

        addPair(PKG_UNIONPAY,
                set("支付成功", "付款成功", "交易成功", "消费成功", "退款成功"),
                set("收款成功", "到账提醒"));

        Set<String> shopExpense = set("支付成功", "付款成功", "支付完成", "订单支付成功",
                "等待确认收货", "等待卖家发货", "卖家已发货", "已发货",
                "退款成功", "退款到账", "已退款",
                // 拼单/下单结果页强短语（拼多多、抖音商城、淘宝等共用购物订单页）
                "拼单成功", "下单成功", "订单提交成功", "商品已下单");
        Set<String> shopIncome = set();
        addPair(PKG_JD, shopExpense, shopIncome);
        addPair(PKG_PINDUODUO, shopExpense, shopIncome);
        addPair(PKG_DOUYIN, shopExpense, shopIncome);
        addPair(PKG_TAOBAO, shopExpense, shopIncome);
        addPair(PKG_IDLEFISH,
                set("支付成功", "付款成功", "交易成功", "支付完成", "订单支付成功",
                        "等待确认收货", "等待卖家发货", "卖家已发货", "已发货",
                        "退款成功", "退款到账", "已退款"),
                set("已到账", "钱已到账", "收款成功", "已收款"));
        addPair(PKG_MEITUAN, shopExpense, shopIncome);
        addPair(PKG_MEITUAN_WAIMAI, shopExpense, shopIncome);
        addPair(PKG_DOUSHENGSHENG, shopExpense, shopIncome);
        addPair(PKG_ELEME, shopExpense, shopIncome);
        addPair(PKG_DIGITAL_RMB,
                set("支付成功", "付款成功", "交易完成", "退款成功"),
                set("收款成功", "到账提醒"));
    }

    private static void addPair(String pkg, Set<String> expense, Set<String> income) {
        EXPENSE_TRIGGERS.put(pkg, Collections.unmodifiableSet(expense));
        INCOME_TRIGGERS.put(pkg, Collections.unmodifiableSet(income));
    }

    private static Set<String> set(String... values) {
        return new LinkedHashSet<>(Arrays.asList(values));
    }

    /** 返回默认触发短语副本；未知包或非法类型返回空集，不会放宽成“任意文本”。 */
    public static Set<String> getDefaultTriggers(String packageName, int type) {
        if (type != EXPENSE && type != INCOME) return new LinkedHashSet<>();
        Map<String, Set<String>> source = type == INCOME ? INCOME_TRIGGERS : EXPENSE_TRIGGERS;
        Set<String> found = packageName == null ? null : source.get(packageName);
        if (found == null) return new LinkedHashSet<>();
        Set<String> merged = new LinkedHashSet<>(found);
        if (type == EXPENSE) {
            merged.addAll(remoteStrongSuccessPhrases);
            merged.addAll(remoteRefundPhrases);
        }
        return merged;
    }

    public static Set<String> getSupportedDefaultPackages() {
        return Collections.unmodifiableSet(EXPENSE_TRIGGERS.keySet());
    }

    // ======================= OCR 商户行噪声 =======================

    /**
     * 只做“整行等于噪声词”过滤。不会因为商户名包含“会员”“详情”等子串就把整行删除。
     * 这些是支付/电商页面按钮、营销入口与券文案，通常不是交易对方。
     */
    private static final Set<String> OCR_UI_NOISE_LINES = Collections.unmodifiableSet(new LinkedHashSet<>(Arrays.asList(
            "收起", "展开", "收起更多", "展开更多", "返回", "返回商家", "返回聊天", "关闭", "完成", "更多", "设置",
            "回首页", "首页", "全部账单", "账单详情", "更多信息", "账单管理", "账单分类", "请选择", "查看往来记录",
            "对此订单有疑问", "对订单有疑惑", "账单服务", "交易服务", "管理扣费服务", "管理自动扣款", "关联记录",
            "查看关联记录", "公众号", "商家电话", "商家小程序", "发起群收款", "复制", "查看订单", "查看拼单拼团详情",
            "分享", "分享商品", "保存图片", "下载", "再来一单", "再买一单", "申请退款", "申请开票", "催发货",
            "详情", "修改", "查看", "交易快照", "服务保障", "运费险", "只卖好货", "联系商家", "联系商家服务顾问",
            "联系小程序客服", "客服中心", "客服", "帮助", "帮助中心", "常见问题", "投诉", "举报", "删除订单",
            "取消订单", "申请售后", "申请电子回单", "申请电子凭证", "开发票", "进入小程序", "前往小程序", "去看看",
            "去查看", "查看详情", "去领取", "立即领取", "去设置", "去申请", "去分期", "知道了", "我知道了", "屏蔽",
            "确定", "取消", "拒绝", "领取", "立即同步", "邀请好友拼单", "直接免拼", "再次拼单", "追加评价", "写评价",
            "致电商家", "送朋友", "加购物车", "查看收益明细", "查看提现到账进度", "更多功能按钮",
            "为您推荐", "为你推荐", "猜你喜欢", "推荐服务", "更多服务", "广告", "领券", "优惠活动", "凑单", "会员",
            "开通会员", "商品推荐", "视频号", "服务号", "订阅号消息", "活动规则", "立即抽奖", "谢谢参与", "查看全部",
            "快速解决问题", "商品降价怎么办", "什么时候发货", "取消订单多久完成", "订单详情", "店铺客服",
            "联系客服", "使用须知", "使用说明", "有效日期", "使用时间", "适用规则", "查看更多", "付款码", "付款条码",
            "付款二维码", "分期付款", "摇一摇", "点击领取优惠", "收款小账本", "更多设置", "支付奖励", "支付有礼",
            "本服务由财付通提供", "本服务由财付通和微众银行提供", "退款", "退款详情", "加载中", "加载中...",
            "正在加载", "公告", "展开全部", "收起全部", "全部", "暂无数据", "网络错误", "重新加载", "消息", "发现", "服务",
            // 微信「账单管理」区块等页面开关/入口文案，容易被 OCR 当成独立行。整行过滤，不影响真实商户。
            "计入收支", "不计入收支", "我的消费图鉴", "使用记账本", "使用记账本，查看自定义分类、标签统计",
            "查看自定义分类", "查看自定义分类、标签统计", "标签统计", "标签", "标签 请选择", "已选择",
            // 购物订单 / 拼单 / 抖音页面常见按钮与券信息（整行过滤，避免当商户名）
            "查看券码", "红包编号", "商品总价", "合计拼单价", "共优惠", "总优惠", "店铺优惠", "平台优惠",
            "已优惠", "领券购买", "去购买", "立即购买", "加入购物车", "加入粉丝团", "关注主播",
            "说点什么", "说点什么...", "直播间", "礼物", "点赞", "分享给朋友", "复制链接",
            // 银行 App 底部操作栏（OCR 按视觉行重建后可能被合并成一行，另见 BANK_NAV_WORDS 判定）
            "账户查询", "明细查询", "信用卡申请", "稳健投资"
    )));

    /** 银行详情页底部操作栏词：同一行命中 2 个及以上视为页面导航，不参与商户/分类提取。 */
    private static final String[] BANK_NAV_WORDS = {
            "账户查询", "明细查询", "信用卡申请", "稳健投资", "转账汇款", "投资理财", "贷款", "生活缴费"
    };

    /** OCR 常把 toast / 底部浮条 / 活动入口与正文合并成一行：整行以这些前缀开头时按纯界面噪声过滤。 */
    private static final String[] OCR_UI_NOISE_PREFIXES = {
            "当前页面未检测到账单特征", "未识别出有效账单", "上滑或轻触展开", "上滑或轻触",
            "支付服务上滑", "支付奖励", "已领取", "已解锁", "使用记账本",
            "为您推荐", "为你推荐", "本活动最终解释权", "活动时间",
            // 支付宝支付成功页金额下方的绿色能量球文案，不能当商户名
            "获得森林能量", "森林能量", "蚂蚁森林"
    };

    private static final List<Pattern> PROMO_LINE_PATTERNS = Collections.unmodifiableList(Arrays.asList(
            Pattern.compile("^立即领取\\s*\\d+\\s*积分$"),
            Pattern.compile("^已过期，下单后.*$"),
            Pattern.compile("^券后[¥￥].*$"),
            Pattern.compile("^直降[¥￥].*$"),
            Pattern.compile("^\\d+(?:\\.\\d+)?京豆$"),
            Pattern.compile("^限时领\\d+京豆$"),
            Pattern.compile("^(?:已)?抢光\\s*\\d+次?$"),
            // 银行 App 详情页底部的理财/存款广告与风险提示，不能参与分类（否则「理财」「投资」会把账单带偏）
            Pattern.compile("^.*理财非存款.*$"),
            Pattern.compile("^.*产品有风险.*$"),
            Pattern.compile("^.*投资须谨慎.*$"),
            Pattern.compile("^.*赚到钱再放心花.*$"),
            Pattern.compile("^.*活钱管理就用.*$"),
            // 购物订单/拼单优惠与商品总价行：带金额也不能当商户或实付金额
            Pattern.compile("^商品总价.*$"),
            Pattern.compile("^合计拼单价.*$"),
            Pattern.compile("^共优惠.*$"),
            Pattern.compile("^总优惠.*$"),
            Pattern.compile("^店铺优惠.*$"),
            Pattern.compile("^平台优惠.*$"),
            Pattern.compile("^已优惠.*$"),
            Pattern.compile("^查看券码.*$"),
            Pattern.compile("^红包编号.*$")
    ));

    private static final Pattern INVISIBLE_CHARS = Pattern.compile("[\\u200B-\\u200F\\u2028-\\u202F\\uFEFF]");
    private static final Pattern LINE_LEADING_TRIM = Pattern.compile("^[·•\\-—>＞›»\\s]+");
    private static final Pattern LINE_TRAILING_TRIM = Pattern.compile("[\\s>＞›»。．.!！]+$");
    private static final Pattern BALANCE_FIELD_LINE = Pattern.compile("^余额\\s*[:：].*");

    /** 是否为整行 UI 噪声或促销券文案；只用于过滤候选商户名，不用于金额行。 */
    public static boolean isOcrUiNoise(String rawLine) {
        if (rawLine == null) return true;
        String line = LINE_TRAILING_TRIM.matcher(
                LINE_LEADING_TRIM.matcher(
                        INVISIBLE_CHARS.matcher(rawLine.trim().replace('：', ':')).replaceAll("")
                ).replaceFirst("")).replaceFirst("").trim();
        if (line.isEmpty()) return true;
        if (line.length() > 1 && line.endsWith(":")) line = line.substring(0, line.length() - 1).trim();
        if (OCR_UI_NOISE_LINES.contains(line)) return true;
        for (String prefix : OCR_UI_NOISE_PREFIXES) {
            if (line.startsWith(prefix)) return true;
        }
        if (isPromotionalLine(line)) return true;
        return false;
    }

    private static final int MAX_PROMO_LINE_LEN = 256;

    public static boolean isPromotionalLine(String rawLine) {
        if (rawLine == null) return false;
        String line = rawLine.trim();
        if (line.isEmpty()) return false;
        // 超长拼接行截断后再跑含 ^.*...$ 的正则，避免回溯拖慢无障碍回调线程。
        String regexLine = line.length() > MAX_PROMO_LINE_LEN ? line.substring(0, MAX_PROMO_LINE_LEN) : line;
        for (Pattern p : PROMO_LINE_PATTERNS) {
            if (p.matcher(regexLine).matches()) return true;
        }
        // 合并后的底部导航栏（如「账户查询 明细查询 信用卡申请 稳健投资」）
        int navHits = 0;
        for (String nav : BANK_NAV_WORDS) {
            if (line.contains(nav)) navHits++;
        }
        return navHits >= 2;
    }

    /**
     * 构造用于「猜分类」的文本：保留商户/商品说明等主体信息，剔除付款方式、账单分类字段、
     * 时间、标签、优惠金额与页面开关等非主体行，避免「付款方式 红包」把消费误判成人情红包。
     */
    private static final String[] NON_SUBJECT_LINE_PREFIXES = {
            "付款方式", "支付方式", "交易方式", "创建时间", "支付时间", "交易时间", "到账时间", "订单时间",
            "交易币种", "交易类型", "交易金额", "交易账户", "交易网点", "交易地点", "交易状态", "交易渠道",
            "对方账户", "对方户名", "记账日", "可用余额", "账户余额", "账户类型", "本次余额", "入账金额",
            "记录点什么", "明细详情", "为您推荐", "为你推荐", "已解锁", "已领取", "支付奖励",
            "当前页面未检测", "未识别出有效账单", "上滑或轻触",
            "标签", "账单分类", "交易分类", "消费分类", "计入收支", "不计入收支", "请选择", "更多",
            "使用记账本", "查看自定义分类", "标签统计", "我的消费图鉴", "优惠", "原价", "已省", "立减",
            "折扣", "实付", "应付", "合计", "总计", "订单金额", "商品金额", "可用额度", "积分",
            "满减", "代金券", "红包抵扣", "找零", "¥", "￥", "-¥", "+¥", "−¥",
            // 售后/退款页面入口与说明行：不是交易主体，避免「申请退款」页面被分类信号误判
            "申请退款", "退款详情", "退款说明", "退款规则", "退款原因", "退换货", "申请售后", "退款进度",
            "查看退款", "退款编号", "售后详情", "售后进度"
    };

    /** 「余额」只作为独立字段标签时剔除；不能前缀匹配，否则「余额宝」等真实交易对方会被整行删掉。 */
    private static boolean isBalanceFieldLine(String line) {
        return "余额".equals(line) || BALANCE_FIELD_LINE.matcher(line).matches();
    }

    /** 备注类字段前缀：只保留字段值参与分类，避免「转账备注」这个标签本身把备注里的红包误判成人情红包。 */
    private static final String[] REMARK_LINE_PREFIXES = {
            "转账备注", "转账说明", "付款备注", "收款理由", "订单备注", "收款方备注", "付款附言", "转账附言"
    };

    public static String buildCategorySignalText(String rawText) {
        if (rawText == null) return "";
        String[] rawLines = rawText.replace('\r', '\n').split("\n");
        int startIndex = 0;
        int endIndex = rawLines.length;
        // 微信小程序交易详情页顶部包含「小程序 | 点外卖领国补」等导流横幅与「服务/会员」Tab，
        // 若不截断会直接混入分类信号把普通订单误判为外卖。仅在正文仍有内容时从详情标题行开始截取。
        for (int i = 0; i < rawLines.length; i++) {
            String trimmed = INVISIBLE_CHARS.matcher(rawLines[i].replace('\u00A0', ' ')).replaceAll("").trim();
            if ("交易详情".equals(trimmed) || "账单详情".equals(trimmed)) {
                if (rawLines.length - i > 2) startIndex = i + 1;
                break;
            }
        }
        for (int i = startIndex; i < rawLines.length; i++) {
            String trimmed = INVISIBLE_CHARS.matcher(rawLines[i].replace('\u00A0', ' ')).replaceAll("").trim();
            if ("交易服务".equals(trimmed)) {
                endIndex = i;
                break;
            }
        }
        StringBuilder sb = new StringBuilder();
        for (int i = startIndex; i < endIndex; i++) {
            String rawLine = rawLines[i];
            String line = INVISIBLE_CHARS.matcher(rawLine.replace('\u00A0', ' ')).replaceAll("").trim();
            if (line.isEmpty()) continue;
            // 整行 UI 噪声 / 营销广告（如银行详情页底部的理财推广与风险提示）不参与分类信号
            if (isOcrUiNoise(line)) continue;
            boolean drop = isBalanceFieldLine(line);
            for (String prefix : NON_SUBJECT_LINE_PREFIXES) {
                if (line.startsWith(prefix)) {
                    drop = true;
                    break;
                }
            }
            if (drop) continue;
            // 备注类字段仅保留值（去掉标签字），让备注内容参与分类但不带入「转账」等标签词。
            for (String prefix : REMARK_LINE_PREFIXES) {
                if (line.startsWith(prefix)) {
                    String rest = line.substring(prefix.length()).trim();
                    while (!rest.isEmpty() && (rest.charAt(0) == '：' || rest.charAt(0) == ':'
                            || rest.charAt(0) == ' ' || rest.charAt(0) == '\u3000')) {
                        rest = rest.substring(1).trim();
                    }
                    line = rest;
                    break;
                }
            }
            if (line.isEmpty()) continue;
            if (sb.length() > 0) sb.append('\n');
            sb.append(line);
        }
        return sb.toString();
    }
    public static int getOcrNoiseLineCount() {
        return OCR_UI_NOISE_LINES.size();
    }

    // ======================= 强收支方向词（无符号金额的方向兜底） =======================

    /**
     * 足够强的收入结果短语：金额节点没有 +/- 符号时用于兜底判方向
     * （如支付宝余额宝「体验金奖励发放」详情页金额显示为无符号 0.01）。
     * 只收录入账事实短语；「付款方式」「交易成功」等页面字段/中性状态不能作为收支信号。
     */
    private static final List<String> STRONG_INCOME_PHRASES = Collections.unmodifiableList(Arrays.asList(
            "收款成功", "已收款", "已收钱", "已到账", "到账金额", "入账成功", "已入账", "收入",
            "退款成功", "已退款", "退款到账", "退款金额", "奖励发放", "体验金奖励", "体验金",
            "返现", "收益发放", "收益到账", "收益提现到账", "佣金提现到账", "创作激励提现", "分红到账", "利息收入", "利息存入", "工资到账", "奖金到账",
            "报销到账", "保险理赔", "理赔到账", "收款到账", "转账-来自"));

    private static final List<String> STRONG_EXPENSE_PHRASES = Collections.unmodifiableList(Arrays.asList(
            "实付", "已支付", "支付成功", "付款成功", "支出", "消费", "付款金额", "交易金额",
            "扣款成功", "扣费成功", "已扣款", "自动扣款", "自动续费扣款"));

    /** 行内是否包含强收入/强支出短语（仅用于金额行标签识别，不单独决定收支方向）。 */
    public static boolean containsStrongDirectionKeyword(String text) {
        if (text == null || text.isEmpty()) return false;
        for (String keyword : STRONG_INCOME_PHRASES) {
            if (text.contains(keyword)) return true;
        }
        for (String keyword : STRONG_EXPENSE_PHRASES) {
            if (text.contains(keyword)) return true;
        }
        return false;
    }

    /**
     * 页面文本的强收入兜底判定：命中强收入短语、且未同时命中强支出短语时返回 true。
     * 整行 UI 噪声（如「我的消费图鉴」含「消费」）先剔除，避免把收入误判成支出；
     * 去掉「收款方」等字段标签，避免标签字样被当成收入关键词。
     */
    public static boolean looksLikeStrongIncome(String rawText) {
        if (rawText == null || rawText.isEmpty()) return false;
        StringBuilder direction = new StringBuilder();
        for (String rawLine : rawText.replace('\r', '\n').split("\n")) {
            String line = rawLine.trim();
            if (line.isEmpty() || isOcrUiNoise(line)) continue;
            if (direction.length() > 0) direction.append('\n');
            direction.append(line);
        }
        String directionText = direction.toString();
        // 提现通常是钱包→银行卡资金流转（如「零钱提现已到账」），但明确的收益/激励/佣金/稿费/分成/打赏提现仍按收入处理。
        if (directionText.contains("提现")
                && !directionText.contains("收益")
                && !directionText.contains("激励")
                && !directionText.contains("佣金")
                && !directionText.contains("稿费")
                && !directionText.contains("分成")
                && !directionText.contains("打赏")) {
            return false;
        }
        String sanitized = directionText
                .replace("收款方", "")
                .replace("收款人", "")
                .replace("收款商户", "");
        boolean hasIncome = false;
        for (String keyword : STRONG_INCOME_PHRASES) {
            if (sanitized.contains(keyword)) {
                hasIncome = true;
                break;
            }
        }
        if (!hasIncome) return false;
        for (String keyword : STRONG_EXPENSE_PHRASES) {
            if (directionText.contains(keyword)) return false;
        }
        return true;
    }

    // ======================= 银行 / 支付方式别名 =======================

    private static final Map<String, String> BANK_ALIAS_TO_CANONICAL = new LinkedHashMap<>();
    private static final List<String> BANK_CANONICALS = new ArrayList<>();

    static {
        bank("中国农业银行", "农业银行", "农行");
        bank("中国建设银行", "建设银行", "建行");
        bank("中国工商银行", "工商银行", "工行");
        bank("中国银行", "中行");
        bank("交通银行", "交行");
        bank("招商银行", "招行");
        bank("浦发银行", "浦发");
        bank("民生银行", "民生");
        bank("兴业银行", "兴业");
        bank("光大银行", "光大");
        bank("广发银行", "广发");
        bank("平安银行", "平安");
        bank("中国邮政储蓄银行", "中国邮政储蓄", "邮政储蓄银行", "邮储银行", "邮政储蓄", "邮储");
        bank("中信银行", "中信");
        bank("华夏银行", "华夏");
    }

    private static void bank(String canonical, String... aliases) {
        BANK_CANONICALS.add(canonical);
        BANK_ALIAS_TO_CANONICAL.put(canonical, canonical);
        for (String alias : aliases) BANK_ALIAS_TO_CANONICAL.put(alias, canonical);
    }

    private static final List<String> BANK_CONTEXT_HINTS = Arrays.asList(
            "银行", "储蓄", "信用", "账户", "卡", "钱包", "支付"
    );

    /**
     * 将“招行 / 招商银行储蓄卡(4260) / 农行信用卡”统一成完整银行名，便于与资产账户名双向匹配。
     * 没有银行上下文的普通商户名（例如“平安保险”）原样返回，避免把保险公司当银行卡。
     */
    public static String canonicalizeBankText(String raw) {
        if (raw == null) return "";
        String text = raw.trim();
        if (text.isEmpty()) return "";
        // 先保护已经完整的银行全称，防止“农业银行”被再次替换成“中国中国农业银行”。
        String working = text;
        for (int i = 0; i < BANK_CANONICALS.size(); i++) {
            String canonical = BANK_CANONICALS.get(i);
            if (working.contains(canonical)) {
                String token = "\u0001B" + i + "\u0001";
                working = working.replace(canonical, token);
            }
        }

        boolean hasBankContext = false;
        for (String hint : BANK_CONTEXT_HINTS) {
            if (text.contains(hint)) {
                hasBankContext = true;
                break;
            }
        }

        // 整行就是一个简称时，不需要额外上下文。
        boolean exactAlias = BANK_ALIAS_TO_CANONICAL.containsKey(text);
        if (hasBankContext || exactAlias) {
            List<Map.Entry<String, String>> aliases = new ArrayList<>(BANK_ALIAS_TO_CANONICAL.entrySet());
            aliases.sort(new Comparator<Map.Entry<String, String>>() {
                @Override
                public int compare(Map.Entry<String, String> a, Map.Entry<String, String> b) {
                    return Integer.compare(b.getKey().length(), a.getKey().length());
                }
            });
            for (Map.Entry<String, String> e : aliases) {
                String alias = e.getKey();
                if (alias.equals(e.getValue()) || working.contains(alias)) {
                    // 本表别名均为中文，统一按原样 contains / replace，避免大小写判断与替换口径不一致。
                    int canonicalIndex = BANK_CANONICALS.indexOf(e.getValue());
                    // 新替换出的全称同样先占位，避免“邮政储蓄银行”被后续短别名再次替换。
                    working = working.replace(alias, "\u0002B" + canonicalIndex + "\u0002");
                }
            }
        }
        for (int i = 0; i < BANK_CANONICALS.size(); i++) {
            working = working.replace("\u0001B" + i + "\u0001", BANK_CANONICALS.get(i));
            working = working.replace("\u0002B" + i + "\u0002", BANK_CANONICALS.get(i));
        }
        return working;
    }

    public static Map<String, String> getBankAliasSnapshot() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(BANK_ALIAS_TO_CANONICAL));
    }

    public static List<String> getAllDefaultTriggerKeywords(int type) {
        Map<String, Set<String>> source = type == INCOME ? INCOME_TRIGGERS : EXPENSE_TRIGGERS;
        List<String> all = new ArrayList<>();
        for (Set<String> set : source.values()) all.addAll(set);
        return all;
    }

    // ======================= OCR 常见形近字纠偏 =======================

    /**
     * 仅用于 OCR 文本路径的轻量形近字纠偏（不用于无障碍原始节点）。
     * 按关键词长度降序替换，避免短词破坏已修正的长词。
     */
    private static final Map<String, String> OCR_CONFUSABLES;
    static {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("支付方万式", "支付方式");
        m.put("支付万式", "支付方式");
        m.put("付款万式", "付款方式");
        m.put("收款万式", "收款方式");
        m.put("付歆方式", "付款方式");
        m.put("收欹方式", "收款方式");
        m.put("收款方金称", "收款方全称");
        m.put("二维码收歉", "二维码收款");
        m.put("钱款己退回", "钱款已退回");
        m.put("已存入零线", "已存入零钱");
        m.put("退歉状态", "退款状态");
        m.put("迟款时间", "退款时间");
        m.put("诸蓄卡", "储蓄卡");
        m.put("储盖卡", "储蓄卡");
        m.put("计入收古", "计入收支");
        OCR_CONFUSABLES = Collections.unmodifiableMap(m);
    }

    /** 修正 OCR 识别产生的常见形近字错误；null 返回空串。 */
    public static String normalizeOcrConfusables(String rawText) {
        if (rawText == null || rawText.isEmpty()) return "";
        String result = rawText;
        for (Map.Entry<String, String> e : OCR_CONFUSABLES.entrySet()) {
            if (result.contains(e.getKey())) {
                result = result.replace(e.getKey(), e.getValue());
            }
        }
        // 仅当整行金额开头的「一」「—」「–」「−」紧跟数字时还原为半角负号 '-'（避免把「周一 10:00」等误伤）
        result = result.replaceAll("(?m)^\\s*[一—–−]+\\s*(?=\\d+(?:\\.\\d{1,2})?\\s*$)", "-");
        return result;
    }

    // ======================= 简易成功页 → 详情页转交守卫 =======================

    private static final String[] DETAIL_DELEGATE_KEYWORDS = {
            "账单详情", "交易详情", "优惠", "退款", "订单金额", "原价",
            "当前状态", "交易单号", "商户单号", "订单编号", "支付时间", "交易时间"
    };

    /**
     * 简易“支付成功”页面若出现详情页复杂字段词（如优惠/退款/原价/账单详情），
     * 应放弃简易规则并交由详情页规则或人工确认，避免把原价当实付。
     */
    public static boolean shouldDelegateToDetailPage(String rawText) {
        if (rawText == null || rawText.isEmpty()) return false;
        for (String kw : DETAIL_DELEGATE_KEYWORDS) {
            if (rawText.contains(kw)) return true;
        }
        return false;
    }
}

package com.example.budgetapp.util.autotrack;

import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 商户名 / 摘要噪声过滤。
 *
 * <p>支付账单详情页的「商品说明」经常被商户填成客服 QQ、订单号、电话、网址等，
 * 这些内容不是商户名或消费摘要；如果直接写入确认窗的「商户 / 摘要」，
 * 既看不懂也会把真正的商户名（如金额上方的大标题）挤掉。</p>
 *
 * <p>这里集中维护与主流记账软件一致的过滤规则：优先保留真实商户名，
 * 拒绝联系方式、单号、验证码、链接与页面 UI 标签。</p>
 */
public final class MerchantNameFilter {

    /** 客服/售后 + QQ/微信/电话等联系方式组合。 */
    private static final Pattern CONTACT_LABEL = Pattern.compile(
            "(客服|售后|咨询|联系|投诉|加盟|商务)\\s*(QQ|Q群|QQ群|微信|微信群|电话|热线|手机)",
            Pattern.CASE_INSENSITIVE);

    /** QQ 号 / QQ 群号（5 位以上数字）。 */
    private static final Pattern QQ_NUMBER = Pattern.compile(
            "(?i)(QQ|Q群|QQ群)\\s*(号|群号)?\\s*[:：]?\\s*\\d{5,}");

    /** 订单号、交易单号、流水号等带长串编号的字段。 */
    private static final Pattern ORDER_NO = Pattern.compile(
            "(订单号|交易单号|商户单号|商家单号|付款单号|收款单号|转账单号|退款单号|"
                    + "支付单号|流水号|快递单号|快递|运单号|发票号|编号)\\s*[:：]?\\s*[A-Za-z0-9\\-]{4,}");

    /** 字母 + 长数字的订单编码（如 LD261209123456、20261209123456）。 */
    private static final Pattern ORDER_CODE = Pattern.compile(
            "(?i)(?<![A-Za-z0-9])[A-Z]{1,8}\\d{5,}(?![A-Za-z0-9])");

    /** 标准 UUID（如支付宝「交易详情」里的交易流水号）。 */
    private static final Pattern UUID_LIKE = Pattern.compile(
            "(?i)(?<![0-9a-f])[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}(?![0-9a-f])");

    /** 无连字符的纯十六进制长编号（32 位 MD5/流水号等）。 */
    private static final Pattern HEX_LONG_ID = Pattern.compile("(?i)^[0-9a-f]{24,40}$");

    /** 6 位以上连续数字（手机号、QQ、单号、验证码等）。 */
    private static final Pattern LONG_DIGITS = Pattern.compile("\\d{6,}");

    /** 遮蔽后的银行卡号/账号（如 1630****8620、6217****4085），不能当商户名。 */
    private static final Pattern MASKED_ACCOUNT = Pattern.compile("^\\d{2,6}\\*{2,}\\d{2,6}$");

    /** 网址 / 链接。 */
    private static final Pattern URL = Pattern.compile(
            "(?i)https?://|www\\.|[a-z0-9-]+\\.(com|cn|net|org|cc|top|vip)(/|\\b)");

    /** 反向域名形式的 Android 应用包名（如 com.tencent.mm、com.eg.android.AlipayGphone、com.unionpay）。 */
    private static final Pattern PACKAGE_NAME = Pattern.compile(
            "(?i)^(?:(?:com|cn|net|org|gov|edu|io)\\.(?:[a-z][a-z0-9_]*(?:\\.[a-z0-9_]+)+|[a-z][a-z0-9_]{2,})"
                    + "|[a-z]{2,}\\.[a-z][a-z0-9_]{1,}\\.[a-z0-9_]{2,}(?:\\.[a-z0-9_]+)*)$");

    /** 手机号。 */
    private static final Pattern PHONE = Pattern.compile("(?<!\\d)1[3-9]\\d{9}(?!\\d)");

    /** 多段拼接的字段说明（分号/竖线分隔且包含数字或冒号）。 */
    private static final Pattern MULTI_CLAUSE = Pattern.compile(
            "[；;|｜].*([；;|｜]|\\d{3,}|[:：])");

    /** 相邻重复段（如「禧邻安便利店-禧邻安便利店-消费」）：折叠为一段。限制组长度防回溯放大。 */
    private static final Pattern REPEATED_SEGMENT = Pattern.compile(
            "^(.{2,20}?)\\s*[-－–—·•]\\s*\\1(.*)$");

    private static final String[] NOISE_KEYWORDS = {
            "客服", "订单号", "交易单号", "商户单号", "商家单号", "付款单号", "收款单号",
            "转账单号", "退款单号", "支付单号", "流水号", "快递单号", "运单号",
            "手机号", "验证码", "客服QQ", "客服微信", "客服电话", "投诉电话", "售后电话",
            "联系电话", "加盟电话", "QQ群", "QQ号", "微信号", "公众号", "网址", "链接",
            "加QQ", "加微信", "扫码", "下载APP", "发票号", "商户编号", "商户号"
    };

    /** 页面 UI 标签 / 状态词，不能当作商户名。 */
    private static final String[] UI_WORDS = {
            "账单详情", "交易详情", "订单详情", "全部账单", "账单", "明细", "当前状态",
            "支付成功", "付款成功", "交易成功", "收款成功", "退款成功", "支付完成",
            "已完成", "处理中", "待支付", "已关闭", "已取消",
            "支付时间", "交易时间", "创建时间", "付款时间", "收款时间", "到账时间", "退款时间",
            "交易币种", "交易类型", "交易金额", "交易对象", "交易对手", "交易摘要", "交易账户",
            "交易网点", "交易地点", "交易地点/附言", "交易状态", "交易渠道",
            "对方账户", "对方户名", "记账日", "可用余额", "账户余额", "账户类型", "本次余额",
            "明细详情", "记录点什么", "入账金额", "支出金额", "收入金额",
            "付款方式", "支付方式", "交易方式", "收款方式", "退款方式", "付款信息",
            "账单分类", "交易分类", "分类", "标签", "请选择", "备注", "说明",
            "商品说明", "商品名称", "商品", "订单金额", "实付金额", "支付金额", "合计",
            "原价", "优惠", "优惠金额", "已优惠", "立减", "减免", "折扣", "满减", "服务费", "手续费",
            "收款方", "付款方", "商户全称", "商户名称", "商户简称", "付款商家", "收单机构",
            "全部", "更多", "完成", "返回", "首页", "我的", "消息", "发现", "服务", "会员", "交易服务",
            "返回商家", "查看账单详情", "对订单有疑问", "对订单有疑惑", "账单管理", "我的消费图鉴",
            "账单服务", "发起群收款", "在此商户的交易", "申请电子凭证", "本服务由财付通提供",
            "财付通支付科技有限公司",
            "累计节省", "微信支付立减金", "本次使用", "优惠银行卡", "优惠价值",
            "使用记账本", "计入收支", "不计入收支", "标签统计", "查看自定义分类",
            "支付有礼", "支付奖励", "立即领取", "去查看", "我知道了", "管理自动扣款",
            "账户余额", "余额", "零钱", "零钱通", "余额宝", "花呗", "银行卡", "信用卡",
            // 状态词（不能当商户/标题）
            "你已收款", "已收款", "已存入零钱", "已存入经营账户", "转账成功", "到账成功",
            "充值成功", "已转入", "已转出", "提现成功", "入账成功", "还款成功",
            // 下拉刷新 / 加载 / 空态等页面动作文案
            "下拉刷新", "释放刷新", "刷新", "刷新试试", "加载中", "正在加载", "加载更多",
            "点击加载更多", "没有更多了", "已经到底了", "重新加载", "返回顶部", "网络异常",
            "点击重试", "点击重试加载", "暂无内容", "暂无数据",
            // 直播 / 短视频 / 电商内容页的标签与操作文案（容易被误当成商户名「测评」「下拉刷新」）
            "测评", "评测", "开箱", "种草", "好物", "同款", "推荐", "关注", "已关注",
            "粉丝", "点赞", "评论", "分享", "收藏", "购物车", "去购买", "立即购买",
            "加入购物车", "领券", "查看详情", "更多", "举报", "不感兴趣", "清屏", "连播",
            "倍速", "投屏", "小窗播放", "打开APP", "打开App", "立即打开", "下载APP",
            "下载客户端", "复制链接", "直播", "直播中", "直播讲解", "回放", "预约",
            "在线观众", "说点什么", "说点什么...", "礼物", "连麦", "更多直播", "讲解",
            "卖点", "参数", "规格", "评价", "晒单", "问大家", "排行榜", "榜单", "店铺",
            "商品详情", "全部订单", "待付款", "待发货", "待收货", "待评价", "确认收货",
            "查看物流", "申请售后", "去支付", "提交订单", "确认订单", "收入", "支出"
    };

    /** 支付渠道 / 收单应用名：仅保留不能作为真实商户标题的纯支付通道词；
     *  美团/京东/淘宝/天猫/抖音等消费平台本身可作为有效账单商户标题，不再在此拦截。 */
    private static final String[] CHANNEL_WORDS = {
            "微信", "微信支付", "支付宝", "支付宝账单", "云闪付", "银联",
            "京东支付", "抖音支付"
    };

    private static final Set<String> UI_WORD_SET;
    private static final Set<String> CHANNEL_WORD_SET;
    private static final Pattern WHITESPACE_RUN = Pattern.compile("\\s+");
    private static final Pattern LEADING_NOISE_TRIM = Pattern.compile("^[\\s：:\\-·•>＞›»]+");
    private static final Pattern TRAILING_NOISE_TRIM = Pattern.compile("[\\s：:\\-·•<＜‹«]+$");
    private static final Pattern TRAILING_ARROW_TRIM = Pattern.compile("[\\s>＞›»]+$");

    static {
        Set<String> ui = new HashSet<>(UI_WORDS.length * 2);
        for (String w : UI_WORDS) {
            if (w != null && !w.isEmpty()) ui.add(w.toLowerCase(Locale.ROOT));
        }
        UI_WORD_SET = Collections.unmodifiableSet(ui);
        Set<String> ch = new HashSet<>(CHANNEL_WORDS.length * 2);
        for (String w : CHANNEL_WORDS) {
            if (w != null && !w.isEmpty()) ch.add(w.toLowerCase(Locale.ROOT));
        }
        CHANNEL_WORD_SET = Collections.unmodifiableSet(ch);
    }

    private MerchantNameFilter() {
    }

    /**
     * 是否属于客服 QQ、订单号、联系方式、验证码、链接或 UI 标签等噪声。
     */
    public static boolean isNoise(String raw) {
        if (raw == null) return true;
        String s = raw.trim();
        if (s.isEmpty()) return true;
        if (s.length() > 40) return true;
        if (CONTACT_LABEL.matcher(s).find()) return true;
        if (QQ_NUMBER.matcher(s).find()) return true;
        if (ORDER_NO.matcher(s).find()) return true;
        if (ORDER_CODE.matcher(s).find()) return true;
        if (UUID_LIKE.matcher(s).find()) return true;
        if (HEX_LONG_ID.matcher(s).matches()) return true;
        // A valid shop/store name may contain a short branch number, e.g.
        // "蜜雪冰城952494店". Reject pure long numeric tokens, not digits embedded in a name.
        if (LONG_DIGITS.matcher(s).matches()) return true;
        if (MASKED_ACCOUNT.matcher(s.replace(" ", "").replace('＊', '*')).matches()) return true;
        if (URL.matcher(s).find()) return true;
        if (isPackageName(s)) return true;
        if (PHONE.matcher(s).find()) return true;
        if (MULTI_CLAUSE.matcher(s).find()) return true;
        for (String keyword : NOISE_KEYWORDS) {
            if (s.contains(keyword)) return true;
        }
        return UI_WORD_SET.contains(s.toLowerCase(Locale.ROOT));
    }

    /**
     * 是否仅为页面 UI 标签 / 状态词（用于标题兜底时跳过）。
     */
    public static boolean isUiLabel(String raw) {
        if (raw == null) return true;
        String s = raw.trim();
        if (s.isEmpty()) return true;
        String lower = s.toLowerCase(Locale.ROOT);
        return UI_WORD_SET.contains(lower) || CHANNEL_WORD_SET.contains(lower);
    }

    /** 是否为支付渠道 / 平台名。 */
    /**
     * Returns true when a candidate is the same identity as an auxiliary source field
     * (acquirer, payment instrument, or issuing bank), allowing a shortened UI label.
     * Very short fragments are excluded to avoid filtering legitimate merchants.
     */
    public static boolean matchesAuxiliaryIdentity(String candidate, String auxiliary) {
        if (candidate == null || auxiliary == null) return false;
        String a = WHITESPACE_RUN.matcher(candidate.trim()).replaceAll("").toLowerCase(Locale.ROOT);
        String b = WHITESPACE_RUN.matcher(auxiliary.trim()).replaceAll("").toLowerCase(Locale.ROOT);
        if (a.isEmpty() || b.isEmpty()) return false;
        if (a.equals(b)) return true;
        return Math.min(a.length(), b.length()) >= 3 && (a.contains(b) || b.contains(a));
    }

    /** 是否为反向域名形式的 Android 应用包名（如 com.tencent.mm）。 */
    public static boolean isPackageName(String raw) {
        if (raw == null) return false;
        String s = raw.trim();
        return !s.isEmpty() && PACKAGE_NAME.matcher(s).matches();
    }

    public static boolean isChannelName(String raw) {
        if (raw == null) return false;
        return CHANNEL_WORD_SET.contains(raw.trim().toLowerCase(Locale.ROOT));
    }

    /**
     * 清洗候选商户名：去掉首尾空白、分隔符与箭头；命中噪声返回空串。
     */
    public static String sanitize(String raw) {
        if (raw == null) return "";
        String s = raw.replace("\uFEFF", "").trim();
        s = LEADING_NOISE_TRIM.matcher(s).replaceFirst("");
        s = TRAILING_NOISE_TRIM.matcher(s).replaceFirst("");
        s = TRAILING_ARROW_TRIM.matcher(s).replaceFirst("").trim();
        s = collapseRepeatedSegments(s);
        if (s.isEmpty() || isNoise(s)) return "";
        return s;
    }

    /**
     * 折叠相邻重复的商户段：部分账单页给出的摘要形如「禧邻安便利店-禧邻安便利店-消费」，
     * 把连续重复的同一段折叠为一段（→「禧邻安便利店-消费」），避免确认窗标题里的店名出现两次。
     */
    static String collapseRepeatedSegments(String raw) {
        if (raw == null || raw.isEmpty()) return "";
        String s = raw;
        // 超过 80 字符的候选必被 isNoise 拒收，直接跳过大回溯正则
        if (s.length() > 80) return s;
        for (int i = 0; i < 4; i++) {
            java.util.regex.Matcher m = REPEATED_SEGMENT.matcher(s);
            if (!m.matches()) break;
            String next = (m.group(1) + m.group(2)).trim();
            if (next.equals(s)) break;
            s = next;
        }
        return s;
    }
}
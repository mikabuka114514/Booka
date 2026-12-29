package com.example.budgetapp.recognition;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 把本地规则总库（{@link LocalAutoTrackRuleData}）使用的“标准分类树”名称，
 * 映射为 {@code CategoryPresetDefinitions} 的“预设分类树”名称，并按用户当前启用树校验。
 *
 * <p>规则总库的层 4/5/6/8 自带一套标准树（如 城市交通/共享单车、商超日用/便利店），
 * 与预设树（交通/共享单车、购物/日用百货）命名不同。直接写入标准树分类名会导致账单落到
 * 用户分类树里不存在的分类（分类管理不显示、预算细分漏算），因此统一在此转换。</p>
 */
public final class CategoryTreeMapper {

    private static final Map<String, String> EXPENSE_MAP = new HashMap<>();
    private static final Map<String, String> INCOME_MAP = new HashMap<>();
    private static final Map<String, String> FLOW_MAP = new HashMap<>();

    static {
        // ==================== 支出：标准支出树 → 预设支出树 ====================
        // 餐饮
        put(EXPENSE_MAP, "餐饮/早餐早点", "餐饮/早餐");
        put(EXPENSE_MAP, "餐饮/快餐食堂", "餐饮/快餐简餐");
        put(EXPENSE_MAP, "餐饮/粉面饺子", "餐饮/快餐简餐");
        put(EXPENSE_MAP, "餐饮/洋快餐披萨", "餐饮/快餐简餐");
        put(EXPENSE_MAP, "餐饮/中式正餐", "餐饮/聚餐");
        put(EXPENSE_MAP, "餐饮/火锅麻辣烫", "餐饮/聚餐");
        put(EXPENSE_MAP, "餐饮/烧烤烤肉", "餐饮/聚餐");
        put(EXPENSE_MAP, "餐饮/日韩西餐", "餐饮/聚餐");
        put(EXPENSE_MAP, "餐饮/现制咖啡", "餐饮/咖啡饮品");
        put(EXPENSE_MAP, "餐饮/奶茶茶饮", "餐饮/咖啡饮品");
        put(EXPENSE_MAP, "餐饮/甜品冰饮", "餐饮/咖啡饮品");
        put(EXPENSE_MAP, "餐饮/烘焙蛋糕", "餐饮/零食水果");
        put(EXPENSE_MAP, "餐饮/零食卤味", "餐饮/零食水果");
        put(EXPENSE_MAP, "餐饮/水果鲜果", "餐饮/零食水果");
        put(EXPENSE_MAP, "餐饮/酒水专卖", "餐饮/烟酒茶");
        // 商超日用
        put(EXPENSE_MAP, "商超日用/菜场生鲜", "餐饮/买菜生鲜");
        put(EXPENSE_MAP, "商超日用/线上买菜", "餐饮/买菜生鲜");
        put(EXPENSE_MAP, "商超日用/超市卖场", "购物/日用百货");
        put(EXPENSE_MAP, "商超日用/便利店", "购物/日用百货");
        put(EXPENSE_MAP, "商超日用/生活杂货", "购物/日用百货");
        put(EXPENSE_MAP, "商超日用/共享充电宝", "购物/日用百货");
        // 城市交通
        put(EXPENSE_MAP, "城市交通/地铁轨交", "交通/公交地铁");
        put(EXPENSE_MAP, "城市交通/公交轮渡", "交通/公交地铁");
        put(EXPENSE_MAP, "城市交通/共享单车", "交通/共享单车");
        put(EXPENSE_MAP, "城市交通/共享电单车", "交通/共享单车");
        put(EXPENSE_MAP, "城市交通/电动车购修", "交通/车辆保养");
        put(EXPENSE_MAP, "城市交通/电动车充换电", "交通/加油充电");
        put(EXPENSE_MAP, "城市交通/网约出租车", "交通/打车网约");
        put(EXPENSE_MAP, "城市交通/顺风车代驾", "交通/打车网约");
        // 私家车
        put(EXPENSE_MAP, "私家车/燃油加油", "交通/加油充电");
        put(EXPENSE_MAP, "私家车/新能源充换电", "交通/加油充电");
        put(EXPENSE_MAP, "私家车/停车费", "交通/停车过路");
        put(EXPENSE_MAP, "私家车/高速ETC", "交通/停车过路");
        put(EXPENSE_MAP, "私家车/洗车美容", "交通/车辆保养");
        put(EXPENSE_MAP, "私家车/保养维修", "交通/车辆保养");
        put(EXPENSE_MAP, "私家车/车险违章租车", "交通/违章罚款");
        put(EXPENSE_MAP, "私家车/违章罚款", "交通/违章罚款");
        put(EXPENSE_MAP, "私家车/租车代驾", "交通/租车代驾");
        put(EXPENSE_MAP, "私家车/车险", "金融/商业保险");
        // 差旅出行
        put(EXPENSE_MAP, "差旅出行/高铁火车", "交通/火车高铁");
        put(EXPENSE_MAP, "差旅出行/机票贵宾厅", "交通/机票船票");
        put(EXPENSE_MAP, "差旅出行/客运船票", "交通/长途客运");
        put(EXPENSE_MAP, "差旅出行/连锁星级酒店", "旅游/酒店民宿");
        put(EXPENSE_MAP, "差旅出行/民宿青旅", "旅游/酒店民宿");
        put(EXPENSE_MAP, "差旅出行/景区门票签证", "旅游/景点门票");
        // 居住生活
        put(EXPENSE_MAP, "居住生活/房租中介", "居家/房租房贷");
        put(EXPENSE_MAP, "居住生活/物业杂费", "居家/物业费");
        put(EXPENSE_MAP, "居住生活/电费", "居家/水电燃气");
        put(EXPENSE_MAP, "居住生活/水费饮水", "居家/水电燃气");
        put(EXPENSE_MAP, "居住生活/燃气供暖", "居家/水电燃气");
        put(EXPENSE_MAP, "居住生活/家政搬家", "居家/家政保洁");
        put(EXPENSE_MAP, "居住生活/维修清洗", "居家/维修安装");
        put(EXPENSE_MAP, "居住生活/洗衣改衣", "服饰/洗衣干洗");
        // 通讯物流
        put(EXPENSE_MAP, "通讯物流/手机话费", "通讯/手机话费");
        put(EXPENSE_MAP, "通讯物流/宽带固话", "居家/宽带固话");
        put(EXPENSE_MAP, "通讯物流/快递寄件", "购物/快递运费");
        put(EXPENSE_MAP, "通讯物流/同城跑腿", "购物/快递运费");
        // 服饰美妆
        put(EXPENSE_MAP, "服饰美妆/日常鞋服", "服饰/上衣外套");
        put(EXPENSE_MAP, "服饰美妆/运动户外", "运动/运动装备");
        put(EXPENSE_MAP, "服饰美妆/内衣箱包", "服饰/内衣袜子");
        put(EXPENSE_MAP, "服饰美妆/珠宝手表", "服饰/配饰帽子");
        put(EXPENSE_MAP, "服饰美妆/眼镜配镜", "医疗/牙科眼科");
        put(EXPENSE_MAP, "服饰美妆/护肤美妆", "购物/美妆护肤");
        put(EXPENSE_MAP, "服饰美妆/理发造型", "丽人/理发造型");
        put(EXPENSE_MAP, "服饰美妆/美甲医美", "丽人/美甲美睫");
        // 数码家居
        put(EXPENSE_MAP, "数码家居/手机电脑", "数码/手机电脑");
        put(EXPENSE_MAP, "数码家居/影音外设", "数码/配件外设");
        put(EXPENSE_MAP, "数码家居/大家电", "居家/家具家电");
        put(EXPENSE_MAP, "数码家居/小家电", "居家/家具家电");
        put(EXPENSE_MAP, "数码家居/家具家纺", "购物/家居用品");
        put(EXPENSE_MAP, "数码家居/五金建材绿植", "居家/装修建材");
        // 医疗健康
        put(EXPENSE_MAP, "医疗健康/医院门诊", "医疗/挂号诊费");
        put(EXPENSE_MAP, "医疗健康/药店购药", "医疗/买药保健");
        put(EXPENSE_MAP, "医疗健康/口腔牙科", "医疗/牙科眼科");
        put(EXPENSE_MAP, "医疗健康/眼科视光", "医疗/牙科眼科");
        put(EXPENSE_MAP, "医疗健康/体检疫苗", "医疗/体检疫苗");
        put(EXPENSE_MAP, "医疗健康/中医康复心理", "医疗/挂号诊费");
        put(EXPENSE_MAP, "医疗健康/保健品器械", "医疗/医疗器械");
        // 数字游戏
        put(EXPENSE_MAP, "数字游戏/影音音乐会员", "娱乐/影音会员");
        put(EXPENSE_MAP, "数字游戏/效率云盘软件", "数码/软件订阅");
        put(EXPENSE_MAP, "数字游戏/AI与云服务", "数码/AI 工具");
        put(EXPENSE_MAP, "数字游戏/阅读知识专栏", "教育/知识付费");
        put(EXPENSE_MAP, "数字游戏/电商生活会员", "娱乐/影音会员");
        put(EXPENSE_MAP, "数字游戏/主机PC游戏", "娱乐/游戏充值");
        put(EXPENSE_MAP, "数字游戏/手游与打赏", "娱乐/游戏充值");
        put(EXPENSE_MAP, "数字游戏/潮玩盲盒谷子", "娱乐/动漫周边");
        // 文娱运动
        put(EXPENSE_MAP, "文娱运动/电影院线", "娱乐/电影演出");
        put(EXPENSE_MAP, "文娱运动/演出剧场", "娱乐/电影演出");
        put(EXPENSE_MAP, "文娱运动/KTV桌游网吧", "娱乐/桌游密室");
        put(EXPENSE_MAP, "文娱运动/洗浴足浴按摩", "娱乐/足疗按摩");
        put(EXPENSE_MAP, "文娱运动/酒吧夜生活", "娱乐/休闲玩乐");
        put(EXPENSE_MAP, "文娱运动/乐园展馆", "娱乐/休闲玩乐");
        put(EXPENSE_MAP, "文娱运动/健身团课私教", "运动/健身房");
        put(EXPENSE_MAP, "文娱运动/球类户外场馆", "运动/球类场馆");
        // 学习成长
        put(EXPENSE_MAP, "学习成长/图书教材", "教育/书籍资料");
        put(EXPENSE_MAP, "学习成长/文具打印照相", "教育/文具耗材");
        put(EXPENSE_MAP, "学习成长/驾校驾考", "教育/考试报名");
        put(EXPENSE_MAP, "学习成长/考证培训自习", "教育/网课培训");
        // 亲子养老
        put(EXPENSE_MAP, "亲子养老/母婴童装", "育儿/母婴用品");
        put(EXPENSE_MAP, "亲子养老/产后托育早教", "育儿/早教托育");
        put(EXPENSE_MAP, "亲子养老/学费兴趣班", "教育/网课培训");
        put(EXPENSE_MAP, "亲子养老/长辈照护", "人情/孝敬长辈");
        // 宠物
        put(EXPENSE_MAP, "宠物/宠物医疗", "宠物/宠物医疗");
        put(EXPENSE_MAP, "宠物/宠粮用品", "宠物/宠粮零食");
        put(EXPENSE_MAP, "宠物/宠物洗护寄养", "宠物/洗澡美容");
        // 人情礼赠
        put(EXPENSE_MAP, "人情礼赠/红包礼金", "人情/红包转账");
        put(EXPENSE_MAP, "人情礼赠/烟酒茶花送礼", "人情/节日礼物");
        put(EXPENSE_MAP, "人情礼赠/公益祈福", "公益/祈福香火");
        // 金融政务
        put(EXPENSE_MAP, "金融政务/年费手续费利息", "金融/手续费");
        put(EXPENSE_MAP, "金融政务/商业保险", "金融/商业保险");
        put(EXPENSE_MAP, "金融政务/税费政务罚款", "金融/税费代缴");
        put(EXPENSE_MAP, "金融政务/办公垫付经营", "办公/差旅垫付");
        // 兜底待确认
        put(EXPENSE_MAP, "兜底待确认/外卖本地兜底", "餐饮/外卖");
        put(EXPENSE_MAP, "兜底待确认/综合网购兜底", "购物/网购拼单");
        put(EXPENSE_MAP, "兜底待确认/待确认支出", "杂项/其他支出");

        // ==================== 收入：标准收入树 → 预设收入树 ====================
        put(INCOME_MAP, "工资薪金/基本工资", "工资/基本薪资");
        put(INCOME_MAP, "工资薪金/绩效提成", "奖金/绩效奖金");
        put(INCOME_MAP, "工资薪金/年终奖金", "奖金/年终奖");
        put(INCOME_MAP, "工资薪金/餐补交补津贴", "工资/津贴补贴");
        put(INCOME_MAP, "副业兼职/外包劳务", "兼职/副业接单");
        put(INCOME_MAP, "副业兼职/创作分成", "兼职/自媒体创作");
        put(INCOME_MAP, "副业兼职/带货返佣", "兼职/副业接单");
        put(INCOME_MAP, "副业兼职/咨询讲课", "兼职/咨询家教");
        put(INCOME_MAP, "理财收益/存款结息", "投资/银行利息");
        put(INCOME_MAP, "理财收益/基金理财收益", "投资/理财收益");
        put(INCOME_MAP, "理财收益/股息分红", "投资/基金分红");
        put(INCOME_MAP, "理财收益/房租车位收入", "经营/房租收入");
        put(INCOME_MAP, "闲置返利/二手变现", "闲置/二手转卖");
        put(INCOME_MAP, "闲置返利/刷卡消费返现", "补贴/消费返现");
        put(INCOME_MAP, "闲置返利/保险理赔", "报销/保险理赔");
        put(INCOME_MAP, "报销退税/公司费用报销", "报销/办公报销");
        put(INCOME_MAP, "报销退税/医保报销", "报销/医保报销");
        put(INCOME_MAP, "报销退税/个税退税", "退款/退税退费");
        put(INCOME_MAP, "人情收款/微信红包", "礼金/节日红包");
        put(INCOME_MAP, "人情收款/礼金压岁钱", "礼金/节日红包");
        put(INCOME_MAP, "人情收款/家人转账", "礼金/长辈给钱");
        put(INCOME_MAP, "其他收入/中奖及其他", "补贴/中奖彩票");

        // ==================== 资金流转（不计收支）：往来冲正等 → 预设支出树 ====================
        put(FLOW_MAP, "往来冲正/退款冲正", "杂项/其他支出");
        put(FLOW_MAP, "往来冲正/押金往来", "杂项/临时垫付");
        put(FLOW_MAP, "往来冲正/借入借出", "杂项/临时垫付");
        put(FLOW_MAP, "往来冲正/亲属卡结算", "人情/红包转账");
    }

    private CategoryTreeMapper() {
    }

    private static void put(Map<String, String> map, String from, String to) {
        map.put(from, to);
    }

    /**
     * 把标准树分类映射为预设树分类并按用户启用树校验。
     *
     * @param type 0 支出 / 1 收入
     * @param tree 用户当前启用的分类树；为 null 时只做名称映射、不校验
     * @return {一级分类, 二级分类}；无法映射或目标分类未启用时返回 null
     */
    public static String[] map(int type, String category, String subCategory, Map<String, List<String>> tree) {
        if (category == null || category.isEmpty()) return null;
        String sub = subCategory == null ? "" : subCategory;
        Map<String, String> table = type == 1 ? INCOME_MAP : EXPENSE_MAP;
        String target = table.get(category + "/" + sub);
        if (target == null) target = table.get(category);
        String pCat;
        String pSub;
        if (target != null) {
            int i = target.indexOf('/');
            pCat = i > 0 ? target.substring(0, i) : target;
            pSub = i >= 0 && i + 1 < target.length() ? target.substring(i + 1) : "";
        } else {
            pCat = category;
            pSub = sub;
        }
        return validate(pCat, pSub, tree);
    }

    /**
     * 映射资金流转分类（往来冲正/退款冲正等）。用户树里不存在对应分类时退回「其他」。
     */
    public static String[] mapFlow(String category, String subCategory, Map<String, List<String>> tree) {
        if (category == null || category.isEmpty()) return null;
        String key = category + "/" + (subCategory == null ? "" : subCategory);
        String target = FLOW_MAP.get(key);
        String pCat;
        String pSub;
        if (target != null) {
            int i = target.indexOf('/');
            pCat = i > 0 ? target.substring(0, i) : target;
            pSub = i >= 0 && i + 1 < target.length() ? target.substring(i + 1) : "";
        } else {
            pCat = category;
            pSub = subCategory == null ? "" : subCategory;
        }
        String[] mapped = validate(pCat, pSub, tree);
        if (mapped != null || tree == null) return mapped;
        if (tree.containsKey("其他")) return new String[]{"其他", ""};
        if (!tree.isEmpty()) return new String[]{tree.keySet().iterator().next(), ""};
        return null;
    }

    private static String[] validate(String pCat, String pSub, Map<String, List<String>> tree) {
        if (pCat == null || pCat.isEmpty()) return null;
        if (tree == null) return new String[]{pCat, pSub == null ? "" : pSub};
        if (!tree.containsKey(pCat)) return null;
        List<String> subs = tree.get(pCat);
        String safeSub = (pSub != null && subs != null && subs.contains(pSub)) ? pSub : "";
        return new String[]{pCat, safeSub};
    }
}
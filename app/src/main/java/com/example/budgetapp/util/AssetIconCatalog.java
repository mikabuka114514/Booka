package com.example.budgetapp.util;

import com.example.budgetapp.R;

import androidx.annotation.DrawableRes;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 资产账户预设图标目录。
 *
 * <p>图标 PNG 提取自一木记账 6.7.7（com.wangc.bill，versionCode 488）APK：
 * 分类图标来自 mipmap/ic_asset_*（100x100，xxhdpi），银行图标来自 mipmap/ic_bank_*（200x200，xxhdpi）。
 * 分组顺序、中文名称与原应用 y.java 中的 AssetTypeInfo / Bank 映射保持一致；
 * 仅收录资产账户相关图标（不包含原应用底部导航等 UI 图标）。
 */
public final class AssetIconCatalog {

    /** 预设图标在 AssetAccount.svgIcon 字段中的存储前缀，例如 preset:ic_asset_xianjin。 */
    public static final String PRESET_PREFIX = "preset:";

    public static final class IconOption {
        /** 资源名，同时作为预设图标的稳定 key。 */
        public final String key;
        /** 选择器与摘要中展示的中文名称。 */
        public final String label;
        @DrawableRes
        public final int iconRes;

        public IconOption(String key, String label, @DrawableRes int iconRes) {
            this.key = key;
            this.label = label;
            this.iconRes = iconRes;
        }
    }

    public static final class IconGroup {
        public final String title;
        public final List<IconOption> icons;

        public IconGroup(String title, List<IconOption> icons) {
            this.title = title;
            this.icons = Collections.unmodifiableList(icons);
        }
    }

    /** 分类图标分组（顺序与截图一致：资金账户、信贷账户、充值账户、投资理财、二手货物、债务）。 */
    public static final List<IconGroup> GROUPS;
    /** 银行图标（原一木 93 家 + iCost 补充 51 家境内外/互联网银行，共 144 家）。 */
    public static final List<IconOption> BANKS;
    /** 银行列表末尾的「其他」，沿用通用银行卡图标。 */
    public static final IconOption BANK_OTHER =
            new IconOption("ic_asset_yinhangka", "其他", R.drawable.ic_asset_yinhangka);

    private static final Map<String, IconOption> BY_KEY;

    static {
        List<IconGroup> groups = new ArrayList<>();
        groups.add(new IconGroup("资金账户", Arrays.asList(
                new IconOption("ic_asset_xianjin", "现金", R.drawable.ic_asset_xianjin),
                new IconOption("ic_asset_yinhangka", "银行卡", R.drawable.ic_asset_yinhangka),
                new IconOption("ic_asset_weixin", "微信钱包", R.drawable.ic_asset_weixin),
                new IconOption("ic_asset_zhifubao", "支付宝", R.drawable.ic_asset_zhifubao),
                new IconOption("ic_asset_shuzirmb", "数字人民币", R.drawable.ic_asset_shuzirmb),
                new IconOption("ic_asset_douyin", "抖音钱包", R.drawable.ic_asset_douyin),
                new IconOption("ic_asset_jdjinrong", "京东金融", R.drawable.ic_asset_jdjinrong),
                new IconOption("ic_asset_duoduo", "多多钱包", R.drawable.ic_asset_duoduo),
                new IconOption("ic_asset_qqqianbao", "QQ钱包", R.drawable.ic_asset_qqqianbao),
                new IconOption("ic_asset_yunshanfu", "云闪付", R.drawable.ic_asset_yunshanfu),
                new IconOption("ic_asset_xiaohebao", "小荷包", R.drawable.ic_asset_xiaohebao),
                new IconOption("ic_asset_meituanqianbao", "美团钱包", R.drawable.ic_asset_meituanqianbao),
                new IconOption("ic_asset_feizhu", "飞猪钱包", R.drawable.ic_asset_feizhu),
                new IconOption("ic_asset_eleme", "饿了么钱包", R.drawable.ic_asset_eleme),
                new IconOption("ic_asset_aomenqianbao", "澳门钱包", R.drawable.ic_asset_aomenqianbao),
                new IconOption("ic_asset_paypal", "PayPal", R.drawable.ic_asset_paypal),
                new IconOption("ic_asset_appleid", "Apple ID", R.drawable.ic_asset_appleid),
                new IconOption("ic_asset_linepay", "LINE Pay", R.drawable.ic_asset_linepay),
                new IconOption("ic_asset_paypay", "PayPay", R.drawable.ic_asset_paypay),
                new IconOption("ic_asset_tng", "TNG eWallet", R.drawable.ic_asset_tng),
                new IconOption("ic_asset_xmoney", "X Money", R.drawable.ic_asset_xmoney),
                new IconOption("ic_asset_payme", "PayMe", R.drawable.ic_asset_payme),
                new IconOption("ic_asset_qinqin", "亲情账户", R.drawable.ic_asset_qinqin),
                new IconOption("ic_asset_qita", "自定义", R.drawable.ic_asset_qita)
        )));
        groups.add(new IconGroup("信贷账户", Arrays.asList(
                new IconOption("ic_asset_xinyongka", "信用卡", R.drawable.ic_asset_xinyongka),
                new IconOption("ic_asset_huabei", "花呗", R.drawable.ic_asset_huabei),
                new IconOption("ic_asset_baitiao", "白条", R.drawable.ic_asset_baitiao),
                new IconOption("ic_asset_meituan", "美团月付", R.drawable.ic_asset_meituan),
                new IconOption("ic_asset_douyinyuefu", "抖音月付", R.drawable.ic_asset_douyinyuefu),
                new IconOption("ic_asset_jiebei", "借呗", R.drawable.ic_asset_jiebei),
                new IconOption("ic_asset_jdjintiao", "京东金条", R.drawable.ic_asset_jdjintiao),
                new IconOption("ic_asset_weilidai", "微粒贷", R.drawable.ic_asset_weilidai),
                new IconOption("ic_asset_weixinfenfu", "微信分付", R.drawable.ic_asset_weixinfenfu),
                new IconOption("ic_asset_beiyongjin", "备用金", R.drawable.ic_asset_beiyongjin),
                new IconOption("ic_asset_fangxinjie", "抖音放心借", R.drawable.ic_asset_fangxinjie),
                new IconOption("ic_asset_daikuan", "贷款", R.drawable.ic_asset_daikuan),
                new IconOption("ic_asset_qita", "自定义", R.drawable.ic_asset_qita)
        )));
        groups.add(new IconGroup("充值账户", Arrays.asList(
                new IconOption("ic_asset_huiyuanka", "会员卡", R.drawable.ic_asset_huiyuanka),
                new IconOption("ic_asset_gongjiaoka", "公交卡", R.drawable.ic_asset_gongjiaoka),
                new IconOption("ic_asset_fanka", "饭卡", R.drawable.ic_asset_fanka),
                new IconOption("ic_asset_yajin", "押金", R.drawable.ic_asset_yajin),
                new IconOption("ic_asset_jiayouka", "加油卡", R.drawable.ic_asset_jiayouka),
                new IconOption("ic_asset_huafei", "话费", R.drawable.ic_asset_huafei),
                new IconOption("ic_asset_badata", "八达通", R.drawable.ic_asset_badata),
                new IconOption("ic_asset_suica", "Suica", R.drawable.ic_asset_suica),
                new IconOption("ic_asset_icoca", "ICOCA", R.drawable.ic_asset_icoca),
                new IconOption("ic_asset_pasmo", "PASMO", R.drawable.ic_asset_pasmo),
                new IconOption("ic_asset_tmoney", "Tmoney", R.drawable.ic_asset_tmoney),
                new IconOption("ic_asset_aomentong", "澳门通", R.drawable.ic_asset_aomentong),
                new IconOption("ic_asset_yibaoka", "医保卡", R.drawable.ic_asset_yibaoka),
                new IconOption("ic_asset_tmallka", "天猫超市卡", R.drawable.ic_asset_tmallka),
                new IconOption("ic_asset_jdka", "京东E卡", R.drawable.ic_asset_jdka),
                new IconOption("ic_asset_qita", "自定义", R.drawable.ic_asset_qita)
        )));
        groups.add(new IconGroup("投资理财", Arrays.asList(
                new IconOption("ic_asset_yuebao", "余额宝", R.drawable.ic_asset_yuebao),
                new IconOption("ic_asset_lingqiantong", "零钱通", R.drawable.ic_asset_lingqiantong),
                new IconOption("ic_asset_baoxian", "保险", R.drawable.ic_asset_baoxian),
                new IconOption("ic_asset_xunihuobi", "虚拟货币", R.drawable.ic_asset_xunihuobi),
                new IconOption("ic_asset_yulibao", "余利宝", R.drawable.ic_asset_yulibao),
                new IconOption("ic_asset_jdxiaojinku", "京东小金库", R.drawable.ic_asset_jdxiaojinku),
                new IconOption("ic_asset_licaitong", "腾讯理财通", R.drawable.ic_asset_licaitong),
                new IconOption("ic_asset_mayicaifu", "蚂蚁财富", R.drawable.ic_asset_mayicaifu),
                new IconOption("ic_asset_jijin", "基金", R.drawable.ic_asset_jijin),
                new IconOption("ic_asset_gupiao", "股票", R.drawable.ic_asset_gupiao),
                new IconOption("ic_asset_huangjin", "黄金", R.drawable.ic_asset_huangjin),
                new IconOption("ic_asset_dingqi", "定期存款", R.drawable.ic_asset_dingqi),
                new IconOption("ic_asset_gongjijin", "公积金", R.drawable.ic_asset_gongjijin),
                new IconOption("ic_asset_yanglaojin", "养老金", R.drawable.ic_asset_yanglaojin),
                new IconOption("ic_asset_qita", "自定义", R.drawable.ic_asset_qita)
        )));
        groups.add(new IconGroup("二手货物", Arrays.asList(
                new IconOption("ic_asset_fangzi", "房子", R.drawable.ic_asset_fangzi),
                new IconOption("ic_asset_che", "车子", R.drawable.ic_asset_che),
                new IconOption("ic_asset_qita", "自定义", R.drawable.ic_asset_qita)
        )));
        groups.add(new IconGroup("债务", Arrays.asList(
                new IconOption("ic_asset_jieru", "应付款/借入", R.drawable.ic_asset_jieru),
                new IconOption("ic_asset_jiechu", "应收款/借出", R.drawable.ic_asset_jiechu),
                new IconOption("ic_asset_baoxiao", "报销账户", R.drawable.ic_asset_baoxiao)
        )));
        GROUPS = Collections.unmodifiableList(groups);

        List<IconOption> banks = new ArrayList<>();
        banks.add(new IconOption("ic_bank_zhongguo", "中国银行", R.drawable.ic_bank_zhongguo));
        banks.add(new IconOption("ic_bank_zhaoshang", "招商银行", R.drawable.ic_bank_zhaoshang));
        banks.add(new IconOption("ic_bank_gongshang", "工商银行", R.drawable.ic_bank_gongshang));
        banks.add(new IconOption("ic_bank_nongye", "农业银行", R.drawable.ic_bank_nongye));
        banks.add(new IconOption("ic_bank_jianshe", "建设银行", R.drawable.ic_bank_jianshe));
        banks.add(new IconOption("ic_bank_youzheng", "邮政储蓄", R.drawable.ic_bank_youzheng));
        banks.add(new IconOption("ic_bank_guangfa", "广发银行", R.drawable.ic_bank_guangfa));
        banks.add(new IconOption("ic_bank_jiaotong", "交通银行", R.drawable.ic_bank_jiaotong));
        banks.add(new IconOption("ic_bank_pufa", "浦发银行", R.drawable.ic_bank_pufa));
        banks.add(new IconOption("ic_bank_zhongxin", "中信银行", R.drawable.ic_bank_zhongxin));
        banks.add(new IconOption("ic_bank_mingsheng", "民生银行", R.drawable.ic_bank_mingsheng));
        banks.add(new IconOption("ic_bank_huaxia", "华夏银行", R.drawable.ic_bank_huaxia));
        banks.add(new IconOption("ic_bank_huaqi", "花旗银行", R.drawable.ic_bank_huaqi));
        banks.add(new IconOption("ic_bank_hengfeng", "恒丰银行", R.drawable.ic_bank_hengfeng));
        banks.add(new IconOption("ic_bank_guangda", "光大银行", R.drawable.ic_bank_guangda));
        banks.add(new IconOption("ic_bank_hangzhou", "杭州银行", R.drawable.ic_bank_hangzhou));
        banks.add(new IconOption("ic_bank_tailong", "泰隆银行", R.drawable.ic_bank_tailong));
        banks.add(new IconOption("ic_bank_xingye", "兴业银行", R.drawable.ic_bank_xingye));
        banks.add(new IconOption("ic_bank_zheshang", "浙商银行", R.drawable.ic_bank_zheshang));
        banks.add(new IconOption("ic_bank_nongshe", "浙江农村信用社联合社", R.drawable.ic_bank_nongshe));
        banks.add(new IconOption("ic_bank_baoshang", "包商银行", R.drawable.ic_bank_baoshang));
        banks.add(new IconOption("ic_bank_beijing", "北京银行", R.drawable.ic_bank_beijing));
        banks.add(new IconOption("ic_bank_changsha", "长沙银行", R.drawable.ic_bank_changsha));
        banks.add(new IconOption("ic_bank_dalian", "大连银行", R.drawable.ic_bank_dalian));
        banks.add(new IconOption("ic_bank_dongguan", "东莞银行", R.drawable.ic_bank_dongguan));
        banks.add(new IconOption("ic_bank_gansu", "甘肃银行", R.drawable.ic_bank_gansu));
        banks.add(new IconOption("ic_bank_guangzhou", "广州银行", R.drawable.ic_bank_guangzhou));
        banks.add(new IconOption("ic_bank_guizhou", "贵州银行", R.drawable.ic_bank_guizhou));
        banks.add(new IconOption("ic_bank_haerbin", "哈尔滨银行", R.drawable.ic_bank_haerbin));
        banks.add(new IconOption("ic_bank_huifeng", "汇丰银行", R.drawable.ic_bank_huifeng));
        banks.add(new IconOption("ic_bank_jiangsu", "江苏银行", R.drawable.ic_bank_jiangsu));
        banks.add(new IconOption("ic_bank_jiangxi", "江西银行", R.drawable.ic_bank_jiangxi));
        banks.add(new IconOption("ic_bank_jinghua", "金华银行", R.drawable.ic_bank_jinghua));
        banks.add(new IconOption("ic_bank_lanzhou", "兰州银行", R.drawable.ic_bank_lanzhou));
        banks.add(new IconOption("ic_bank_longjiang", "龙江银行", R.drawable.ic_bank_longjiang));
        banks.add(new IconOption("ic_bank_nanjing", "南京银行", R.drawable.ic_bank_nanjing));
        banks.add(new IconOption("ic_bank_ningbo", "宁波银行", R.drawable.ic_bank_ningbo));
        banks.add(new IconOption("ic_bank_pingan", "平安银行", R.drawable.ic_bank_pingan));
        banks.add(new IconOption("ic_bank_qingdao", "青岛银行", R.drawable.ic_bank_qingdao));
        banks.add(new IconOption("ic_bank_shanghai", "上海银行", R.drawable.ic_bank_shanghai));
        banks.add(new IconOption("ic_bank_shaoxing", "绍兴银行", R.drawable.ic_bank_shaoxing));
        banks.add(new IconOption("ic_bank_shengjing", "盛京银行", R.drawable.ic_bank_shengjing));
        banks.add(new IconOption("ic_bank_shenzhengfazhan", "深圳发展银行", R.drawable.ic_bank_shenzhengfazhan));
        banks.add(new IconOption("ic_bank_suzhou", "苏州银行", R.drawable.ic_bank_suzhou));
        banks.add(new IconOption("ic_bank_taizhou", "台州银行", R.drawable.ic_bank_taizhou));
        banks.add(new IconOption("ic_bank_weizhong", "微众银行", R.drawable.ic_bank_weizhong));
        banks.add(new IconOption("ic_bank_xiamen", "厦门银行", R.drawable.ic_bank_xiamen));
        banks.add(new IconOption("ic_bank_xian", "西安银行", R.drawable.ic_bank_xian));
        banks.add(new IconOption("ic_bank_anshunshishangye", "安顺市商业银行", R.drawable.ic_bank_anshunshishangye));
        banks.add(new IconOption("ic_bank_anshan", "鞍山银行", R.drawable.ic_bank_anshan));
        banks.add(new IconOption("ic_bank_baoding", "保定银行", R.drawable.ic_bank_baoding));
        banks.add(new IconOption("ic_bank_beijingnongshang", "北京农商银行", R.drawable.ic_bank_beijingnongshang));
        banks.add(new IconOption("ic_bank_bohai", "渤海银行", R.drawable.ic_bank_bohai));
        banks.add(new IconOption("ic_bank_cangzhou", "沧州银行", R.drawable.ic_bank_cangzhou));
        banks.add(new IconOption("ic_bank_chaoyang", "朝阳银行", R.drawable.ic_bank_chaoyang));
        banks.add(new IconOption("ic_bank_chengdu", "成都银行", R.drawable.ic_bank_chengdu));
        banks.add(new IconOption("ic_bank_chengde", "承德银行", R.drawable.ic_bank_chengde));
        banks.add(new IconOption("ic_bank_daqingshishangye", "大庆市商业银行", R.drawable.ic_bank_daqingshishangye));
        banks.add(new IconOption("ic_bank_dandong", "丹东银行", R.drawable.ic_bank_dandong));
        banks.add(new IconOption("ic_bank_eerduosi", "鄂尔多斯银行", R.drawable.ic_bank_eerduosi));
        banks.add(new IconOption("ic_bank_fushun", "抚顺银行", R.drawable.ic_bank_fushun));
        banks.add(new IconOption("ic_bank_fuxin", "阜新银行", R.drawable.ic_bank_fuxin));
        banks.add(new IconOption("ic_bank_fucheng", "富滇银行", R.drawable.ic_bank_fucheng));
        banks.add(new IconOption("ic_bank_hankou", "汉口银行", R.drawable.ic_bank_hankou));
        banks.add(new IconOption("ic_bank_hebei", "河北银行", R.drawable.ic_bank_hebei));
        banks.add(new IconOption("ic_bank_huludao", "葫芦岛银行", R.drawable.ic_bank_huludao));
        banks.add(new IconOption("ic_bank_jiling", "吉林银行", R.drawable.ic_bank_jiling));
        banks.add(new IconOption("ic_bank_hubei", "湖北银行", R.drawable.ic_bank_hubei));
        banks.add(new IconOption("ic_bank_huzhou", "湖州银行", R.drawable.ic_bank_huzhou));
        banks.add(new IconOption("ic_bank_jingzhou", "锦州银行", R.drawable.ic_bank_jingzhou));
        banks.add(new IconOption("ic_bank_langfang", "廊坊银行", R.drawable.ic_bank_langfang));
        banks.add(new IconOption("ic_bank_liaoyang", "辽阳银行", R.drawable.ic_bank_liaoyang));
        banks.add(new IconOption("ic_bank_luoyang", "洛阳银行", R.drawable.ic_bank_luoyang));
        banks.add(new IconOption("ic_bank_ningxia", "宁夏银行", R.drawable.ic_bank_ningxia));
        banks.add(new IconOption("ic_bank_pingdingshan", "平顶山银行", R.drawable.ic_bank_pingdingshan));
        banks.add(new IconOption("ic_bank_qinghuangdao", "秦皇岛银行", R.drawable.ic_bank_qinghuangdao));
        banks.add(new IconOption("ic_bank_qinghai", "青海银行", R.drawable.ic_bank_qinghai));
        banks.add(new IconOption("ic_bank_shanghainongcun", "上海农村商业银行", R.drawable.ic_bank_shanghainongcun));
        banks.add(new IconOption("ic_bank_tangshan", "唐山银行", R.drawable.ic_bank_tangshan));
        banks.add(new IconOption("ic_bank_tianjing", "天津银行", R.drawable.ic_bank_tianjing));
        banks.add(new IconOption("ic_bank_tieling", "铁岭银行", R.drawable.ic_bank_tieling));
        banks.add(new IconOption("ic_bank_wenzhou", "温州银行", R.drawable.ic_bank_wenzhou));
        banks.add(new IconOption("ic_bank_wuhai", "乌海银行", R.drawable.ic_bank_wuhai));
        banks.add(new IconOption("ic_bank_xingtai", "邢台银行", R.drawable.ic_bank_xingtai));
        banks.add(new IconOption("ic_bank_yangquanshishangye", "阳泉市商业银行", R.drawable.ic_bank_yangquanshishangye));
        banks.add(new IconOption("ic_bank_yingkou", "营口银行", R.drawable.ic_bank_yingkou));
        banks.add(new IconOption("ic_bank_zhangjiakou", "张家口银行", R.drawable.ic_bank_zhangjiakou));
        banks.add(new IconOption("ic_bank_zhejiangchouzhou", "浙江稠州商业银行", R.drawable.ic_bank_zhejiangchouzhou));
        banks.add(new IconOption("ic_bank_zhejiangmingtai", "浙江民泰商行", R.drawable.ic_bank_zhejiangmingtai));
        banks.add(new IconOption("ic_bank_zhengzhou", "郑州银行", R.drawable.ic_bank_zhengzhou));
        banks.add(new IconOption("ic_bank_chongqingsanxia", "重庆三峡银行", R.drawable.ic_bank_chongqingsanxia));
        banks.add(new IconOption("ic_bank_chongqing", "重庆银行", R.drawable.ic_bank_chongqing));
        banks.add(new IconOption("ic_bank_guojiakaifa", "国家开发银行", R.drawable.ic_bank_guojiakaifa));
        banks.add(new IconOption("ic_bank_wangshang", "网商银行", R.drawable.ic_bank_wangshang));
        banks.add(new IconOption("ic_bank_baixin", "百信银行", R.drawable.ic_bank_baixin));
        banks.add(new IconOption("ic_bank_xinwang", "新网银行", R.drawable.ic_bank_xinwang));
        banks.add(new IconOption("ic_bank_jincheng", "金城银行", R.drawable.ic_bank_jincheng));
        banks.add(new IconOption("ic_bank_fumin", "富民银行", R.drawable.ic_bank_fumin));
        banks.add(new IconOption("ic_bank_yilian", "亿联银行", R.drawable.ic_bank_yilian));
        banks.add(new IconOption("ic_bank_zhongbang", "众邦银行", R.drawable.ic_bank_zhongbang));
        banks.add(new IconOption("ic_bank_sanxiang", "三湘银行", R.drawable.ic_bank_sanxiang));
        banks.add(new IconOption("ic_bank_lanhai", "蓝海银行", R.drawable.ic_bank_lanhai));
        banks.add(new IconOption("ic_bank_zhenxing", "振兴银行", R.drawable.ic_bank_zhenxing));
        banks.add(new IconOption("ic_bank_zhongguancun", "中关村银行", R.drawable.ic_bank_zhongguancun));
        banks.add(new IconOption("ic_bank_xishang", "锡商银行", R.drawable.ic_bank_xishang));
        banks.add(new IconOption("ic_bank_sushang", "苏商银行", R.drawable.ic_bank_sushang));
        banks.add(new IconOption("ic_bank_suning", "苏宁银行", R.drawable.ic_bank_suning));
        banks.add(new IconOption("ic_bank_hangseng", "恒生银行", R.drawable.ic_bank_hangseng));
        banks.add(new IconOption("ic_bank_zhada", "渣打银行", R.drawable.ic_bank_zhada));
        banks.add(new IconOption("ic_bank_dongya", "东亚银行", R.drawable.ic_bank_dongya));
        banks.add(new IconOption("ic_bank_xingzhan", "星展银行", R.drawable.ic_bank_xingzhan));
        banks.add(new IconOption("ic_bank_huaqiao", "华侨银行", R.drawable.ic_bank_huaqiao));
        banks.add(new IconOption("ic_bank_dahua", "大华银行", R.drawable.ic_bank_dahua));
        banks.add(new IconOption("ic_bank_zhongyin_hk", "中银香港", R.drawable.ic_bank_zhongyin_hk));
        banks.add(new IconOption("ic_bank_gongyin_asia", "工银亚洲", R.drawable.ic_bank_gongyin_asia));
        banks.add(new IconOption("ic_bank_yonglong", "招商永隆", R.drawable.ic_bank_yonglong));
        banks.add(new IconOption("ic_bank_nanyang", "南洋商业银行", R.drawable.ic_bank_nanyang));
        banks.add(new IconOption("ic_bank_jiyou", "集友银行", R.drawable.ic_bank_jiyou));
        banks.add(new IconOption("ic_bank_daxin", "大新银行", R.drawable.ic_bank_daxin));
        banks.add(new IconOption("ic_bank_chuangxing", "创兴银行", R.drawable.ic_bank_chuangxing));
        banks.add(new IconOption("ic_bank_zhongxin_intl", "中信银行（国际）", R.drawable.ic_bank_zhongxin_intl));
        banks.add(new IconOption("ic_bank_dafeng", "大丰银行", R.drawable.ic_bank_dafeng));
        banks.add(new IconOption("ic_bank_liqiao", "立桥银行", R.drawable.ic_bank_liqiao));
        banks.add(new IconOption("ic_bank_sanling_rilian", "三菱日联", R.drawable.ic_bank_sanling_rilian));
        banks.add(new IconOption("ic_bank_sanjing_zhuyou", "三井住友", R.drawable.ic_bank_sanjing_zhuyou));
        banks.add(new IconOption("ic_bank_ruisui", "瑞穗银行", R.drawable.ic_bank_ruisui));
        banks.add(new IconOption("ic_bank_deyi", "德意志银行", R.drawable.ic_bank_deyi));
        banks.add(new IconOption("ic_bank_faguo_bali", "法国巴黎银行", R.drawable.ic_bank_faguo_bali));
        banks.add(new IconOption("ic_bank_meiguo", "美国银行", R.drawable.ic_bank_meiguo));
        banks.add(new IconOption("ic_bank_mogen_datong", "摩根大通", R.drawable.ic_bank_mogen_datong));
        banks.add(new IconOption("ic_bank_bakelai", "巴克莱银行", R.drawable.ic_bank_bakelai));
        banks.add(new IconOption("ic_bank_fuguo", "富国银行", R.drawable.ic_bank_fuguo));
        banks.add(new IconOption("ic_bank_yunton", "美国运通", R.drawable.ic_bank_yunton));
        banks.add(new IconOption("ic_bank_faxian", "发现银行", R.drawable.ic_bank_faxian));
        banks.add(new IconOption("ic_bank_hanguo_guomin", "韩国国民银行", R.drawable.ic_bank_hanguo_guomin));
        banks.add(new IconOption("ic_bank_xinhan", "新韩银行", R.drawable.ic_bank_xinhan));
        banks.add(new IconOption("ic_bank_hanya", "韩亚银行", R.drawable.ic_bank_hanya));
        banks.add(new IconOption("ic_bank_toss", "Toss Bank", R.drawable.ic_bank_toss));
        banks.add(new IconOption("ic_bank_kakao", "KakaoBank", R.drawable.ic_bank_kakao));
        banks.add(new IconOption("ic_bank_yushan", "玉山银行", R.drawable.ic_bank_yushan));
        banks.add(new IconOption("ic_bank_guotaishihua", "国泰世华", R.drawable.ic_bank_guotaishihua));
        banks.add(new IconOption("ic_bank_zhaofeng", "兆丰银行", R.drawable.ic_bank_zhaofeng));
        banks.add(new IconOption("ic_bank_fubanghuayi", "富邦华一", R.drawable.ic_bank_fubanghuayi));
        banks.add(new IconOption("ic_bank_yuanda", "元大银行", R.drawable.ic_bank_yuanda));
        BANKS = Collections.unmodifiableList(banks);

        LinkedHashMap<String, IconOption> byKey = new LinkedHashMap<>();
        for (IconGroup group : GROUPS) {
            for (IconOption option : group.icons) {
                if (!byKey.containsKey(option.key)) {
                    byKey.put(option.key, option);
                }
            }
        }
        // 银行名称优先（例如 ic_bank_weizhong 在信贷分组叫「微粒贷」，在银行列表叫「微众银行」）。
        for (IconOption bank : BANKS) {
            byKey.put(bank.key, bank);
        }
        BY_KEY = Collections.unmodifiableMap(byKey);
    }

    /**
     * 当用户未显式设置图标时，根据账户名称与账户类型（0资产 1负债 2借出 3理财 4分期）推荐一个内置预设图标 key。
     * 纯字符串匹配，可在 JVM 单元测试中直接调用；返回 null 表示无法给出推荐。
     */
    @Nullable
    public static String suggestKeyForAccount(@Nullable String accountName, int accountType) {
        String n = accountName == null ? "" : accountName.trim();
        String lower = n.toLowerCase(java.util.Locale.ROOT);
        if (!n.isEmpty()) {
            String[][] rules = new String[][]{
                    {"余额宝", "ic_asset_yuebao"},
                    {"余利宝", "ic_asset_yulibao"},
                    {"花呗", "ic_asset_huabei"},
                    {"借呗", "ic_asset_jiebei"},
                    {"白条", "ic_asset_baitiao"},
                    {"分付", "ic_asset_weixinfenfu"},
                    {"备用金", "ic_asset_beiyongjin"},
                    {"放心借", "ic_asset_fangxinjie"},
                    {"支付宝", "ic_asset_zhifubao"},
                    {"零钱通", "ic_asset_lingqiantong"},
                    {"理财通", "ic_asset_licaitong"},
                    {"蚂蚁财富", "ic_asset_mayicaifu"},
                    {"微信", "ic_asset_weixin"},
                    {"零钱", "ic_asset_weixin"},
                    {"云闪付", "ic_asset_yunshanfu"},
                    {"小荷包", "ic_asset_xiaohebao"},
                    {"数字人民币", "ic_asset_shuzirmb"},
                    {"数字钱包", "ic_asset_shuzirmb"},
                    {"美团月付", "ic_asset_meituan"},
                    {"美团借钱", "ic_asset_meituan"},
                    {"美团", "ic_asset_meituanqianbao"},
                    {"抖音月付", "ic_asset_douyinyuefu"},
                    {"抖音", "ic_asset_douyin"},
                    {"京东金条", "ic_asset_jdjintiao"},
                    {"京东金融", "ic_asset_jdjinrong"},
                    {"京东", "ic_asset_jdjinrong"},
                    {"多多钱包", "ic_asset_duoduo"},
                    {"拼多多", "ic_asset_duoduo"},
                    {"QQ钱包", "ic_asset_qqqianbao"},
                    {"微粒贷", "ic_asset_weilidai"},
                    {"亲情", "ic_asset_qinqin"},
                    {"飞猪", "ic_asset_feizhu"},
                    {"饿了么", "ic_asset_eleme"},
                    {"天猫超市", "ic_asset_tmallka"},
                    {"E卡", "ic_asset_jdka"},
                    {"医保", "ic_asset_yibaoka"},
                    {"加油", "ic_asset_jiayouka"},
                    {"话费", "ic_asset_huafei"},
                    {"八达通", "ic_asset_badata"},
                    {"suica", "ic_asset_suica"},
                    {"西瓜卡", "ic_asset_suica"},
                    {"icoca", "ic_asset_icoca"},
                    {"pasmo", "ic_asset_pasmo"},
                    {"tmoney", "ic_asset_tmoney"},
                    {"澳门通", "ic_asset_aomentong"},
                    {"澳门钱包", "ic_asset_aomenqianbao"},
                    {"paypal", "ic_asset_paypal"},
                    {"apple id", "ic_asset_appleid"},
                    {"apple", "ic_asset_appleid"},
                    {"line pay", "ic_asset_linepay"},
                    {"paypay", "ic_asset_paypay"},
                    {"payme", "ic_asset_payme"},
                    {"tng", "ic_asset_tng"},
                    {"touch n go", "ic_asset_tng"},
                    {"公积金", "ic_asset_gongjijin"},
                    {"养老金", "ic_asset_yanglaojin"},
                    {"基金", "ic_asset_jijin"},
                    {"股票", "ic_asset_gupiao"},
                    {"证券", "ic_asset_gupiao"},
                    {"黄金", "ic_asset_huangjin"},
                    {"定期", "ic_asset_dingqi"},
                    {"理财", "ic_asset_licaitong"},
                    {"保险", "ic_asset_baoxian"},
                    {"公交", "ic_asset_gongjiaoka"},
                    {"地铁", "ic_asset_gongjiaoka"},
                    {"饭卡", "ic_asset_fanka"},
                    {"校园卡", "ic_asset_fanka"},
                    {"会员", "ic_asset_huiyuanka"},
                    {"现金", "ic_asset_xianjin"},
                    {"虚拟币", "ic_asset_xunihuobi"},
                    {"比特币", "ic_asset_xunihuobi"},
                    {"usdt", "ic_asset_xunihuobi"}
            };
            for (String[] rule : rules) {
                String kw = rule[0];
                if (n.contains(kw) || lower.contains(kw.toLowerCase(java.util.Locale.ROOT))) {
                    if (AssetIconCatalog.isKnownKey(rule[1])) return rule[1];
                }
            }
            // 银行匹配：长名称优先，避免“中国”误伤“中国银行”以外的词（仅当长度>=2且非泛词）
            String[][] bankAliases = new String[][]{
                    {"工商银行", "ic_bank_gongshang"}, {"工行", "ic_bank_gongshang"},
                    {"招商银行", "ic_bank_zhaoshang"}, {"招行", "ic_bank_zhaoshang"},
                    {"建设银行", "ic_bank_jianshe"}, {"建行", "ic_bank_jianshe"},
                    {"农业银行", "ic_bank_nongye"}, {"农行", "ic_bank_nongye"},
                    {"中国银行", "ic_bank_zhongguo"}, {"中行", "ic_bank_zhongguo"},
                    {"交通银行", "ic_bank_jiaotong"}, {"交行", "ic_bank_jiaotong"},
                    {"邮政储蓄", "ic_bank_youzheng"}, {"邮储", "ic_bank_youzheng"},
                    {"浦发银行", "ic_bank_pufa"}, {"浦发", "ic_bank_pufa"},
                    {"中信银行", "ic_bank_zhongxin"}, {"中信", "ic_bank_zhongxin"},
                    {"民生银行", "ic_bank_mingsheng"}, {"民生", "ic_bank_mingsheng"},
                    {"光大银行", "ic_bank_guangda"}, {"光大", "ic_bank_guangda"},
                    {"广发银行", "ic_bank_guangfa"}, {"广发", "ic_bank_guangfa"},
                    {"平安银行", "ic_bank_pingan"}, {"兴业", "ic_bank_xingye"},
                    {"华夏银行", "ic_bank_huaxia"}, {"华夏", "ic_bank_huaxia"},
                    {"浙商银行", "ic_bank_zheshang"}, {"恒丰", "ic_bank_hengfeng"},
                    {"宁波银行", "ic_bank_ningbo"}, {"杭州银行", "ic_bank_hangzhou"},
                    {"北京银行", "ic_bank_beijing"}, {"上海银行", "ic_bank_shanghai"},
                    {"汇丰", "ic_bank_huifeng"}, {"花旗", "ic_bank_huaqi"},
                    {"微众", "ic_bank_weizhong"}, {"网商银行", "ic_bank_wangshang"}, {"网商", "ic_bank_wangshang"},
                    {"百信银行", "ic_bank_baixin"}, {"新网银行", "ic_bank_xinwang"},
                    {"渣打", "ic_bank_zhada"}, {"恒生", "ic_bank_hangseng"},
                    {"东亚银行", "ic_bank_dongya"}, {"星展", "ic_bank_xingzhan"}
            };
            for (String[] alias : bankAliases) {
                if (n.contains(alias[0]) && AssetIconCatalog.isKnownKey(alias[1])) return alias[1];
            }
            for (IconOption b : BANKS) {
                if (n.contains(b.label) && AssetIconCatalog.isKnownKey(b.key)) return b.key;
                String shortName = b.label.replace("银行", "");
                if (shortName.length() >= 3 && n.contains(shortName) && AssetIconCatalog.isKnownKey(b.key)) {
                    return b.key;
                }
            }
            if (n.contains("信用卡")) return "ic_asset_xinyongka";
            if (n.contains("银行卡") || n.contains("储蓄卡")) return "ic_asset_yinhangka";
            if (n.contains("借出") || n.contains("应收")) return "ic_asset_jiechu";
        }
        // 类型兜底：0=资金账户，1/4=负债/信用，2=借出/债权，3=投资理财
        if (accountType == 1 || accountType == 4) return "ic_asset_xinyongka";
        if (accountType == 2) return "ic_asset_jiechu";
        if (accountType == 3) return "ic_asset_jijin";
        return "ic_asset_yinhangka";
    }

    private AssetIconCatalog() {}

    @Nullable
    public static IconOption findByKey(@Nullable String key) {
        return key == null ? null : BY_KEY.get(key);
    }

    public static boolean isKnownKey(@Nullable String key) {
        return key != null && BY_KEY.containsKey(key);
    }

    /** 以上全部预设图标 key（用于校验资源完整性）。 */
    public static List<String> allKeys() {
        return Collections.unmodifiableList(new ArrayList<>(BY_KEY.keySet()));
    }
}

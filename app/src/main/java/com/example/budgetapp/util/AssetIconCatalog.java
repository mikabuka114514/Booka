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
    /** 93 家银行图标（含原应用 Bank 列表中的 92 家与随包提供的国家开发银行）。 */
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
                new IconOption("ic_asset_qita", "自定义", R.drawable.ic_asset_qita)
        )));
        groups.add(new IconGroup("信贷账户", Arrays.asList(
                new IconOption("ic_asset_xinyongka", "信用卡", R.drawable.ic_asset_xinyongka),
                new IconOption("ic_asset_huabei", "花呗", R.drawable.ic_asset_huabei),
                new IconOption("ic_asset_baitiao", "白条", R.drawable.ic_asset_baitiao),
                new IconOption("ic_asset_meituan", "美团月付", R.drawable.ic_asset_meituan),
                new IconOption("ic_asset_douyin", "抖音月付", R.drawable.ic_asset_douyin),
                new IconOption("ic_asset_zhifubao", "借呗", R.drawable.ic_asset_zhifubao),
                new IconOption("ic_asset_jdjinrong", "京东金条", R.drawable.ic_asset_jdjinrong),
                new IconOption("ic_bank_weizhong", "微粒贷", R.drawable.ic_bank_weizhong),
                new IconOption("ic_asset_qita", "自定义", R.drawable.ic_asset_qita)
        )));
        groups.add(new IconGroup("充值账户", Arrays.asList(
                new IconOption("ic_asset_huiyuanka", "会员卡", R.drawable.ic_asset_huiyuanka),
                new IconOption("ic_asset_gongjiaoka", "公交卡", R.drawable.ic_asset_gongjiaoka),
                new IconOption("ic_asset_fanka", "饭卡", R.drawable.ic_asset_fanka),
                new IconOption("ic_asset_yajin", "押金", R.drawable.ic_asset_yajin),
                new IconOption("ic_asset_qita", "自定义", R.drawable.ic_asset_qita)
        )));
        groups.add(new IconGroup("投资理财", Arrays.asList(
                new IconOption("ic_asset_zhifubao", "余额宝", R.drawable.ic_asset_zhifubao),
                new IconOption("ic_asset_weixin", "零钱通", R.drawable.ic_asset_weixin),
                new IconOption("ic_asset_baoxian", "保险", R.drawable.ic_asset_baoxian),
                new IconOption("ic_asset_xunihuobi", "虚拟货币", R.drawable.ic_asset_xunihuobi),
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

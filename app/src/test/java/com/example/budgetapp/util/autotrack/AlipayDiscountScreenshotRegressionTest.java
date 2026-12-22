package com.example.budgetapp.util.autotrack;

import com.example.budgetapp.recognition.RecognitionRulePack;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * 用户反馈截图回归：支付宝到店支付叠加「到店支付立减券」。
 *
 * <p>支付成功页无障碍节点只暴露「支付成功 / 回首页 / 浈江区禧邻安便利店（个体工商户） / ¥6.00 / 完成」，
 * 大字实付 ¥3.22、立减券 -¥2.78、付款方式 账户余额 均需 OCR 才能拿到；
 * 旧逻辑只取节点里的 ¥6.00 且只向金额下方找商户，最终把金额记成 6.00、备注记成「支付宝支付」。</p>
 */
public class AlipayDiscountScreenshotRegressionTest {

    private static ChannelRule alipay() {
        return ChannelRouter.route("com.eg.android.AlipayGphone", null);
    }

    private static ParsedBill parseOcr(String... lines) {
        List<String> list = new ArrayList<>(Arrays.asList(lines));
        return ScreenOcrFallback.parseOcrLines(alipay(), list);
    }

    @Test
    public void alipayDiscountSuccessPage_ocrText_usesActualPaidAmountAndMerchant() {
        ParsedBill bill = parseOcr(
                "21:24",
                "支付成功",
                "回首页",
                "¥ 3.22",
                "获得森林能量 20g",
                "浈江区禧邻安便利店（个体工商户） ¥ 6.00",
                "到店支付立减券 -¥2.78",
                "付款方式 账户余额",
                "完成"
        );
        assertTrue("应识别为有效账单", bill.isValid());
        assertTrue("应有账单页证据", bill.hasBillEvidence());
        assertEquals("应取大字实付 3.22，不能取商户右侧原价 6.00", 3.22d, bill.amount, 0.001d);
        assertEquals("应为支出", 0, bill.type);
        assertEquals("商户应为便利店名称，不能是能量球文案/原价行",
                "浈江区禧邻安便利店(个体工商户)", bill.merchant);
        assertEquals("应识别付款方式", "账户余额", bill.account);
    }

    @Test
    public void alipayDiscountSuccessPage_ocrSplitDiscountLine_stillUsesActualPaidAmount() {
        ParsedBill bill = parseOcr(
                "支付成功",
                "¥3.22",
                "获得森林能量",
                "浈江区禧邻安便利店（个体工商户） ¥6.00",
                "到店支付立减券",
                "-¥2.78",
                "付款方式 账户余额"
        );
        assertTrue(bill.isValid());
        assertEquals("立减券被拆成下一行时仍应取实付 3.22", 3.22d, bill.amount, 0.001d);
        assertEquals("浈江区禧邻安便利店(个体工商户)", bill.merchant);
    }

    @Test
    public void alipayA11yPartialText_stillGetsStoreNameAboveAmount() {
        String text = "支付成功\n回首页\n浈江区禧邻安便利店（个体工商户）\n¥ 6.00\n完成";
        List<String> lines = Arrays.asList(text.split("\n"));
        assertEquals("金额上方的商户名应能被提取",
                "浈江区禧邻安便利店（个体工商户）", MerchantRules.extractFromLines(lines));

        ParsedBill bill = ParsedBill.Parser.parse(alipay(), text, lines);
        assertTrue(bill.isValid());
        assertEquals("无障碍节点缺少大字实付时只能取节点内金额", 6.00d, bill.amount, 0.001d);
        assertEquals("浈江区禧邻安便利店(个体工商户)", bill.merchant);
        assertFalse("不能退化成渠道名", "支付宝".equals(bill.merchant));
    }

    @Test
    public void forestEnergyLine_isOcrUiNoise() {
        assertTrue(RecognitionRulePack.isOcrUiNoise("获得森林能量 20g"));
        assertTrue(RecognitionRulePack.isOcrUiNoise("获得森林能量"));
        assertFalse(RecognitionRulePack.isOcrUiNoise("浈江区禧邻安便利店（个体工商户）"));
    }
}
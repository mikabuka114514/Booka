package com.example.budgetapp.ai;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class OcrPostProcessAndTemplateTest {

    @Test
    public void postProcessorFixesCurrencyAndCommonOcrErrors() {
        assertEquals("¥911.21", OcrFieldPostProcessor.normalizeLine("￥911.21"));
        assertEquals("已支付¥30.00", OcrFieldPostProcessor.normalizeLine("已支付?30.00"));
        assertEquals("¥30.00", OcrFieldPostProcessor.normalizeLine("？30.00"));
        assertEquals("2026-12-21 13:30:22", OcrFieldPostProcessor.normalizeLine("2026-12-2113:30:22"));
        assertEquals("2026年12月20日 13:08:14",
                OcrFieldPostProcessor.normalizeLine("2026年12月20日13:08:14"));
        assertEquals("12月13日 15:11", OcrFieldPostProcessor.normalizeLine("12月13日15:11"));
        assertEquals("计入收支 添加 >", OcrFieldPostProcessor.normalizeLine("计入收古 添加 >"));
        // 普通问号句、普通数字不能被误伤
        assertEquals("对此订单有疑问?", OcrFieldPostProcessor.normalizeLine("对此订单有疑问?"));
        assertEquals("订单 12345", OcrFieldPostProcessor.normalizeLine("订单  12345"));
    }

    @Test
    public void normalizeTextKeepsOrderAndDropsBlankLines() {
        String raw = "明细详情\r\n\n￥911.21  \n已支付?30.00\n";
        assertEquals("明细详情\n¥911.21\n已支付¥30.00", OcrFieldPostProcessor.normalizeText(raw));
    }

    @Test
    public void detectsCommonBillTemplates() {
        assertEquals(OcrTemplateRefiner.Template.WECHAT_GROUP_PAY,
                OcrTemplateRefiner.detectTemplate("黄景科发起的群收款\n已支付¥30.00\n4人未支付，3人已支付"));
        assertEquals(OcrTemplateRefiner.Template.UTILITY_BILL,
                OcrTemplateRefiner.detectTemplate("扣费金额(元) ¥17.57\n用电量 27.98度\n预付费扣费"));
        assertEquals(OcrTemplateRefiner.Template.BANK_DETAIL,
                OcrTemplateRefiner.detectTemplate("明细详情\n交易账户 建设银行\n交易时间 2026-12-21\n记账日 2026-12-21"));
        assertEquals(OcrTemplateRefiner.Template.ALIPAY_BILL,
                OcrTemplateRefiner.detectTemplate("账单详情\n全部账单\n创建时间 2026-12-12\n转账备注 还款"));
        assertEquals(OcrTemplateRefiner.Template.WECHAT_BILL,
                OcrTemplateRefiner.detectTemplate("微信支付\n零钱提现发起\n提现金额 ¥201.43"));
        assertEquals(OcrTemplateRefiner.Template.WECHAT_BILL,
                OcrTemplateRefiner.detectTemplate("交易详情\n-4.45\n当前状态 支付成功\n商品 蜜雪冰城"));
        assertEquals(OcrTemplateRefiner.Template.GENERIC,
                OcrTemplateRefiner.detectTemplate("这是一张普通小票\n合计 12.00"));
    }

    @Test
    public void selectsAtMostTwelveRefinementLinesWithPriority() {
        List<OcrLineBox> boxes = new ArrayList<>();
        boxes.add(new OcrLineBox("上滑或轻触展开", 0, 0, 100, 20, 0.99f)); // 噪声，不选
        for (int i = 0; i < 20; i++) {
            boxes.add(new OcrLineBox("商品名称" + i, 0, 30 + i * 20, 100, 48 + i * 20, 0.95f));
        }
        boxes.add(new OcrLineBox("已支付?30.00", 0, 500, 100, 520, 0.65f)); // 低置信，优先级最高
        boxes.add(new OcrLineBox("2026-12-2113:30:22", 0, 530, 100, 550, 0.99f)); // 数字，第二优先

        List<Integer> indices = OcrTemplateRefiner.selectRefinementIndices(
                "黄景科发起的群收款\n已支付¥30.00", boxes);
        assertEquals(12, indices.size());
        assertTrue("低置信金额行必须入选", indices.contains(21));
        assertTrue("日期数字行必须入选", indices.contains(22));
        assertFalse("噪声行不能入选", indices.contains(0));
        for (int i = 1; i < indices.size(); i++) {
            assertTrue("返回索引应升序", indices.get(i - 1) < indices.get(i));
        }
    }

    @Test
    public void genericTemplateSkipsRefinement() {
        List<OcrLineBox> boxes = Arrays.asList(
                new OcrLineBox("普通小票", 0, 0, 100, 20, 0.99f),
                new OcrLineBox("合计 12.00", 0, 30, 100, 50, 0.99f));
        assertTrue(OcrTemplateRefiner.selectRefinementIndices("普通小票\n合计 12.00", boxes).isEmpty());
    }

    @Test
    public void expandRoiClampsAndUpscalesSmallCrops() {
        OcrLineBox box = new OcrLineBox("¥0.08", 2, 2, 40, 18, 0.99f);
        int[] roi = OcrTemplateRefiner.expandRoi(box, 1080, 2400);
        assertEquals(0, roi[0]);
        assertEquals(0, roi[1]);
        assertTrue(roi[2] > box.right);
        assertTrue(roi[3] > box.bottom);

        int[] edge = OcrTemplateRefiner.expandRoi(new OcrLineBox("x", 1070, 2390, 1080, 2400, 0.9f), 1080, 2400);
        assertEquals(1080, edge[2]);
        assertEquals(2400, edge[3]);

        assertEquals(64, OcrTemplateRefiner.upscaledHeightFor(20));
        assertEquals(80, OcrTemplateRefiner.upscaledHeightFor(80));
    }

    @Test
    public void refinementAcceptanceIsConservative() {
        // 空结果一定拒绝
        assertFalse(OcrTemplateRefiner.shouldAcceptRefinement("¥30.00", 0.90f, "", 0.99f));
        // 新结果置信度明显更高、文本不短 -> 接受
        assertTrue(OcrTemplateRefiner.shouldAcceptRefinement("计入收古", 0.70f, "计入收支", 0.92f));
        // 置信度大幅下降 -> 拒绝
        assertFalse(OcrTemplateRefiner.shouldAcceptRefinement("蜜雪冰城", 0.95f, "蜜雪冰城", 0.60f));
        // 原结果好、新结果更差且文本没变长 -> 拒绝
        assertFalse(OcrTemplateRefiner.shouldAcceptRefinement("2026-12-21 13:30:22", 0.95f, "2026-12-21 13:30:22", 0.90f));
        // 数字一致，补回日期时间空格 -> 接受（即使置信度略低一点）
        assertTrue(OcrTemplateRefiner.shouldAcceptRefinement("2026-12-2113:30:22", 0.90f,
                "2026-12-21 13:30:22", 0.84f));
        // 数字一致但新结果反而粘连 -> 拒绝
        assertFalse(OcrTemplateRefiner.shouldAcceptRefinement("2026-12-21 13:30:22", 0.90f,
                "2026-12-2113:30:22", 0.95f));
    }
}
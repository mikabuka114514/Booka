package com.example.budgetapp.ai;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * {@link OcrNodeFusionHelper} 保守纠错模式（REPAIR_ONLY）单元测试：
 * 覆盖 BT.601 门控、重叠阈值、禁止孤立插入、文本相似度与高置信数字保护、大容器拒收与遮挡剔除。
 */
public class OcrNodeFusionHelperTest {

    @Test
    public void bt601Luma_andContrastThreshold12() {
        assertEquals(0, OcrNodeFusionHelper.bt601Luma(0, 0, 0));
        assertEquals(255, OcrNodeFusionHelper.bt601Luma(255, 255, 255));
        assertEquals(76, OcrNodeFusionHelper.bt601Luma(255, 0, 0));

        OcrNodeFusionHelper.PixelLumaSampler lowContrast = (x, y) -> (x % 2 == 0) ? 100 : 111;
        assertFalse(OcrNodeFusionHelper.hasVisibleTextContrast(0, 0, 100, 40, 200, 200, lowContrast));

        OcrNodeFusionHelper.PixelLumaSampler borderContrast = (x, y) -> (x % 2 == 0) ? 100 : 112;
        assertTrue(OcrNodeFusionHelper.hasVisibleTextContrast(0, 0, 100, 40, 200, 200, borderContrast));
    }

    @Test
    public void isOverlappingLine_matchesHyperPortalThresholds() {
        OcrLineBox base = new OcrLineBox("实付金额", 100, 100, 300, 140, 1.0f);

        OcrLineBox areaHit = new OcrLineBox("实付金领", 100, 100, 160, 140, 0.8f);
        assertTrue(OcrNodeFusionHelper.isOverlappingLine(base, areaHit));

        OcrLineBox vhHit = new OcrLineBox("实付", 225, 120, 425, 160, 0.7f);
        assertTrue(OcrNodeFusionHelper.isOverlappingLine(base, vhHit));

        OcrLineBox rightValue = new OcrLineBox("¥128.50", 600, 100, 780, 140, 0.95f);
        assertFalse(OcrNodeFusionHelper.isOverlappingLine(base, rightValue));
    }

    @Test
    public void shouldRepairOcrWithNode_guardsNumericAndPrefixConflicts() {
        // 普通文字 OCR 错字可安全修复（相似度 0.75 >= 0.50）
        assertTrue(OcrNodeFusionHelper.shouldRepairOcrWithNode("交昂金额", 0.72f, "交易金额"));
        // 低置信度单字符混淆可修复（¥128.S0 -> ¥128.50，相似度 0.857 >= 0.65 且 conf < 0.88）
        assertTrue(OcrNodeFusionHelper.shouldRepairOcrWithNode("¥128.S0", 0.70f, "¥128.50"));
        // 高置信度纯数字不一致必须拒收，避免背景/错位节点污染金额
        assertFalse(OcrNodeFusionHelper.shouldRepairOcrWithNode("¥128.50", 0.90f, "¥128.80"));
        // 无关价格即使低置信度也不得覆盖
        assertFalse(OcrNodeFusionHelper.shouldRepairOcrWithNode("¥128.50", 0.70f, "¥0.01"));
        // 按钮文案包裹金额不得覆盖纯金额
        assertFalse(OcrNodeFusionHelper.shouldRepairOcrWithNode("¥128.50", 0.75f, "立即支付 ¥128.50"));
    }

    @Test
    public void fusePure_repairOnlyBlocksOrphanConflictOversizedAndOccluded() {
        // 屏幕 1080x2400 -> 位图 540x1140，顶部裁剪 60px（缩放 0.5）
        List<OcrNodeFusionHelper.NodeTextBox> nodes = Arrays.asList(
                // 1. 合法纠错：映射到 (50, 140, 200, 180) -> 修「交昂金额」为「交易金额」
                new OcrNodeFusionHelper.NodeTextBox("交易金额", 100, 400, 400, 480),
                // 2. 低置信数字修复：映射到 (350, 140, 480, 180) -> 修「¥88.S0」为「¥88.50」
                new OcrNodeFusionHelper.NodeTextBox("¥88.50", 700, 400, 960, 480),
                // 3. 冲突拒收：映射到 (350, 240, 480, 280) -> 试图用「¥0.01」覆盖高置信「¥128.50」
                new OcrNodeFusionHelper.NodeTextBox("¥0.01", 700, 600, 960, 680),
                // 4. 孤立节点：映射到 (50, 340, 200, 380)，OCR 未检出 -> 绝不插入
                new OcrNodeFusionHelper.NodeTextBox("弹窗背后推荐 ¥9.9", 100, 800, 400, 880),
                // 5. 大容器节点：映射到 (50, 520, 480, 680)，包裹 OCR「支付成功」-> 拒收
                new OcrNodeFusionHelper.NodeTextBox("支付成功按钮", 100, 1160, 960, 1480),
                // 6. 低对比度节点：映射到 (50, 740, 200, 780) -> 拒收
                new OcrNodeFusionHelper.NodeTextBox("隐藏占位", 100, 1600, 400, 1680),
                // 7. 被悬浮窗遮挡的节点：映射到 (50, 840, 200, 880) -> 拒收
                new OcrNodeFusionHelper.NodeTextBox("悬浮小刀价", 100, 1800, 400, 1880)
        );
        List<OcrLineBox> ocrBoxes = Arrays.asList(
                new OcrLineBox("交昂金额", 55, 142, 195, 178, 0.72f),
                new OcrLineBox("¥88.S0", 355, 142, 475, 178, 0.70f),
                new OcrLineBox("¥128.50", 355, 242, 475, 278, 0.92f),
                new OcrLineBox("支付成功", 100, 580, 220, 616, 0.95f)
        );
        List<int[]> overlayBmpRects = Collections.singletonList(new int[]{40, 830, 260, 900});
        OcrNodeFusionHelper.PixelLumaSampler sampler = (x, y) -> {
            if (y >= 740 && y <= 780) return 245;
            return (x % 4 == 0) ? 20 : 240;
        };

        OcrNodeFusionHelper.FusionResult res = OcrNodeFusionHelper.fusePure(
                ocrBoxes, nodes, 540, 1140, sampler, overlayBmpRects, 1080, 2400, 60);

        assertEquals(7, res.candidateNodes);
        assertEquals(2, res.keptNodes);
        assertEquals(1, res.rejectedConflict);
        assertEquals(1, res.rejectedOrphan);
        assertEquals(1, res.rejectedOversized);
        assertEquals(1, res.rejectedLowContrast);
        assertEquals(1, res.rejectedOccluded);
        // 行数严禁增加，避免孤立节点污染
        assertEquals(4, res.boxes.size());

        String text = OcrLayoutReconstructor.reconstructText(res.boxes);
        assertTrue(text.contains("交易金额 ¥88.50"));
        assertTrue(text.contains("¥128.50"));
        assertTrue(text.contains("支付成功"));
        assertFalse(text.contains("交昂金额"));
        assertFalse(text.contains("¥88.S0"));
        assertFalse(text.contains("¥0.01"));
        assertFalse(text.contains("弹窗背后推荐"));
        assertFalse(text.contains("隐藏占位"));
        assertFalse(text.contains("悬浮小刀价"));

        // 保留 OCR 原紧密外接框（不被节点框拉宽/移位）
        assertEquals(55, res.boxes.get(0).left);
        assertEquals(195, res.boxes.get(0).right);
    }
}

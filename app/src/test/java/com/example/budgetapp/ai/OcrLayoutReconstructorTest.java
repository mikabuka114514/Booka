package com.example.budgetapp.ai;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * {@link OcrLayoutReconstructor} 版面重建单元测试：
 * 模拟 ML Kit 在「左列标签 + 右列数值」页面上按列输出乱序文本行的场景。
 */
public class OcrLayoutReconstructorTest {

    @Test
    public void rebuildsLabelValueRowsFromColumnOrderedBoxes() {
        List<OcrLineBox> boxes = new ArrayList<>();
        // ML Kit 原始输出顺序：先左列全部标签，再右列全部数值
        boxes.add(new OcrLineBox("交易币种", 60, 760, 260, 820));
        boxes.add(new OcrLineBox("交易时间:", 60, 880, 300, 940));
        boxes.add(new OcrLineBox("交易类型", 60, 1000, 260, 1060));
        boxes.add(new OcrLineBox("交易金额:", 60, 1120, 300, 1180));
        boxes.add(new OcrLineBox("交易对象:", 60, 1240, 300, 1300));
        boxes.add(new OcrLineBox("交易摘要:", 60, 1360, 300, 1420));
        boxes.add(new OcrLineBox("可用余额:", 60, 1750, 300, 1810));
        boxes.add(new OcrLineBox("人民币", 1120, 760, 1310, 820));
        boxes.add(new OcrLineBox("2026/12/22 14:14:51", 780, 880, 1310, 940));
        boxes.add(new OcrLineBox("收入", 1200, 1000, 1310, 1060));
        boxes.add(new OcrLineBox("9.80", 1200, 1120, 1310, 1180));
        boxes.add(new OcrLineBox("云浮市伊顿实验学校", 780, 1240, 1310, 1300));
        boxes.add(new OcrLineBox("附言：退高中2023级5班 邓振轩资料费", 700, 1360, 1310, 1420));
        boxes.add(new OcrLineBox("邓振轩资料费", 980, 1440, 1310, 1500));
        boxes.add(new OcrLineBox("921.01", 1180, 1750, 1310, 1810));

        String text = OcrLayoutReconstructor.reconstructText(boxes);
        String[] lines = text.split("\n");

        assertEquals("交易币种 人民币", lines[0]);
        assertEquals("交易时间: 2026/12/22 14:14:51", lines[1]);
        assertEquals("交易类型 收入", lines[2]);
        assertEquals("交易金额: 9.80", lines[3]);
        assertEquals("交易对象: 云浮市伊顿实验学校", lines[4]);
        assertEquals("交易摘要: 附言：退高中2023级5班 邓振轩资料费", lines[5]);
        assertEquals("邓振轩资料费", lines[6]);
        assertEquals("可用余额: 921.01", lines[7]);
        assertTrue(text.indexOf("交易对象") < text.indexOf("可用余额"));
    }

    @Test
    public void keepsUnpositionedLinesAndHandlesNull() {
        assertEquals("", OcrLayoutReconstructor.reconstructText(null));
        assertEquals("", OcrLayoutReconstructor.reconstructText(new ArrayList<OcrLineBox>()));

        List<OcrLineBox> boxes = Arrays.asList(
                new OcrLineBox("无坐标行", 0, 0, 0, 0),
                new OcrLineBox("右列", 500, 100, 700, 160),
                new OcrLineBox("左列", 50, 100, 200, 160)
        );
        String text = OcrLayoutReconstructor.reconstructText(boxes);
        assertEquals("左列 右列\n无坐标行", text);
    }
}
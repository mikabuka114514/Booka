package com.example.budgetapp.util.autotrack;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** {@link BillVocabulary} 方向词表与 desc 方向标记归一化单测。 */
public class BillVocabularyTest {

    @Test
    public void directionOfLine_recognizesWrappedDescDirectionTokens() {
        assertEquals(0, BillVocabulary.directionOfLine("支出"));
        assertEquals(1, BillVocabulary.directionOfLine("收入"));
        // 招行交易详情：Image contentDescription 形如 D:【支出】 / D:【收入】
        assertEquals(0, BillVocabulary.directionOfLine("D:【支出】"));
        assertEquals(1, BillVocabulary.directionOfLine("D:【收入】"));
        assertEquals(0, BillVocabulary.directionOfLine(" 支出 "));
        assertEquals(0, BillVocabulary.directionOfLine("【支出】"));
        assertEquals(1, BillVocabulary.directionOfLine("收入 ¥5.00"));
    }

    @Test
    public void directionOfLine_doesNotMisreadLabelLinesOrFieldNames() {
        assertEquals("交易类型 支出 是字段行，交给 directionFromTypeFields 处理",
                -1, BillVocabulary.directionOfLine("交易类型 支出"));
        assertEquals("「收款方」是字段标签不是方向", -1, BillVocabulary.directionOfLine("收款方"));
        assertEquals(-1, BillVocabulary.directionOfLine(""));
        assertEquals(-1, BillVocabulary.directionOfLine(null));
        assertEquals(-1, BillVocabulary.directionOfLine("退款"));
    }

    @Test
    public void containsAny_usesSharedDirectionLists() {
        assertTrue(BillVocabulary.containsAny("交易类型：支出", BillVocabulary.EXPENSE_DIRECTION_WORDS));
        assertTrue(BillVocabulary.containsAny("收支类型 转入", BillVocabulary.INCOME_DIRECTION_WORDS));
        assertFalse(BillVocabulary.containsAny("快捷支付", BillVocabulary.EXPENSE_DIRECTION_WORDS));
        assertFalse(BillVocabulary.containsAny(null, BillVocabulary.DIRECTION_WORDS));
    }

    @Test
    public void directionListsAreDisjointAndInlineWordsAreSubset() {
        for (String word : BillVocabulary.INCOME_DIRECTION_WORDS) {
            assertFalse("方向词不应同时出现在收入与支出词表: " + word,
                    BillVocabulary.EXPENSE_DIRECTION_WORDS.contains(word));
            assertTrue(BillVocabulary.DIRECTION_WORDS.contains(word));
        }
        for (String word : BillVocabulary.INLINE_INCOME_WORDS) {
            assertTrue(BillVocabulary.INCOME_DIRECTION_WORDS.contains(word));
        }
        for (String word : BillVocabulary.INLINE_EXPENSE_WORDS) {
            assertTrue(BillVocabulary.EXPENSE_DIRECTION_WORDS.contains(word));
        }
    }
}
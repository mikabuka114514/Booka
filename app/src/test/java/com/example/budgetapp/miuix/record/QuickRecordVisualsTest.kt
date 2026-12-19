package com.example.budgetapp.miuix.record

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QuickRecordVisualsTest {

    @Test
    fun presetExpenseCategoriesHaveDistinctPastelsAndIcons() {
        val expense = listOf(
            "餐饮", "交通", "购物", "服饰",
            "居家", "娱乐", "医疗", "教育",
            "数码", "通讯", "运动", "旅游",
            "人情", "宠物", "育儿", "丽人"
        )
        val visuals = expense.map { QuickRecordVisuals.visualFor(it) }
        assertEquals(expense.size, visuals.map { it.background.value }.toSet().size)
        assertTrue(visuals.all { it.iconRes != 0 })
        assertTrue(visuals.all { it.iconRes != QuickRecordVisuals.Tag })
        assertEquals(expense.size, visuals.map { it.iconRes }.toSet().size)
    }

    @Test
    fun presetIncomeCategoriesHaveIcons() {
        val income = listOf("工资", "奖金", "投资", "兼职", "礼金", "报销", "退款", "闲置", "经营", "补贴", "其他")
        val visuals = income.map { QuickRecordVisuals.visualFor(it) }
        assertTrue(visuals.all { it.iconRes != 0 })
        assertTrue(visuals.all { it.iconRes != QuickRecordVisuals.Tag })
    }

    @Test
    fun customCategoryStillHasIcon() {
        assertEquals(QuickRecordVisuals.CirclePlus, QuickRecordVisuals.visualFor("自定义").iconRes)
    }

    @Test
    fun unknownCategoryFallsBackToTagIconAndCyclesPalette() {
        val first = QuickRecordVisuals.visualFor("不存在的分类", 0)
        val second = QuickRecordVisuals.visualFor("不存在的分类", 1)
        assertEquals(QuickRecordVisuals.Tag, first.iconRes)
        assertEquals(QuickRecordVisuals.Tag, second.iconRes)
        assertNotEquals(first.background, second.background)
        // 负数索引不应越界
        assertNotEquals(0UL, QuickRecordVisuals.visualFor("不存在的分类", -5).background.value)
        // 超出循环长度也不应越界
        assertNotEquals(0UL, QuickRecordVisuals.visualFor("不存在的分类", 99).background.value)
    }

    @Test
    fun attributeAndKeypadIconsHaveResources() {
        val iconResList = listOf(
            QuickRecordVisuals.Backspace,
            QuickRecordVisuals.Hourglass,
            QuickRecordVisuals.EyeOff,
            QuickRecordVisuals.Clock,
            QuickRecordVisuals.CalendarDays,
            QuickRecordVisuals.Receipt,
            QuickRecordVisuals.PackageBox,
            QuickRecordVisuals.Tags,
            QuickRecordVisuals.BookOpen,
            QuickRecordVisuals.Wallet,
            QuickRecordVisuals.Image,
            QuickRecordVisuals.Coins
        )
        assertTrue(iconResList.all { it != 0 })
        assertEquals(iconResList.size, iconResList.toSet().size)
    }
}
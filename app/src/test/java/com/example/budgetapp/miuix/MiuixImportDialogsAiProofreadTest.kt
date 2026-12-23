package com.example.budgetapp.miuix

import com.example.budgetapp.ai.TransactionDraft
import com.example.budgetapp.database.Transaction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MiuixImportDialogsAiProofreadTest {

    @Test
    fun revertTransferToExpenseClearsExclusionFlags() {
        val tx = Transaction().apply {
            type = 2
            category = "资产互转"
            excludeFromStats = true
            excludeFromBudget = true
        }
        val draft = TransactionDraft().apply {
            type = 0
            isTransfer = false
            category = "餐饮"
            subCategory = "午餐"
        }

        val changed = MiuixImportDialogs.applyAiProofreadDraft(tx, "资产互转", draft)

        assertTrue(changed)
        assertEquals(0, tx.type)
        assertEquals("餐饮", tx.category)
        assertEquals("午餐", tx.subCategory)
        assertFalse(tx.excludeFromStats)
        assertFalse(tx.excludeFromBudget)
    }

    @Test
    fun revertTransferToIncomeClearsExclusionFlags() {
        val tx = Transaction().apply {
            type = 2
            category = "资产互转"
            excludeFromStats = true
            excludeFromBudget = true
        }
        val draft = TransactionDraft().apply {
            type = 1
            isTransfer = false
            category = "工资"
            subCategory = ""
        }

        val changed = MiuixImportDialogs.applyAiProofreadDraft(tx, "资产互转", draft)

        assertTrue(changed)
        assertEquals(1, tx.type)
        assertEquals("工资", tx.category)
        assertFalse(tx.excludeFromStats)
        assertFalse(tx.excludeFromBudget)
    }

    @Test
    fun nonAssetTransferCategoryDoesNotClearExclusions() {
        val tx = Transaction().apply {
            type = 2
            category = "其他"
            excludeFromStats = true
            excludeFromBudget = true
        }
        val draft = TransactionDraft().apply {
            type = 0
            isTransfer = false
            category = "购物"
            subCategory = ""
        }

        val changed = MiuixImportDialogs.applyAiProofreadDraft(tx, "其他", draft)

        assertTrue(changed)
        assertEquals(2, tx.type)
        assertTrue(tx.excludeFromStats)
        assertTrue(tx.excludeFromBudget)
    }

    @Test
    fun markAsTransferSetsExclusionFlags() {
        val tx = Transaction().apply {
            type = 0
            category = "其他支出"
            excludeFromStats = false
            excludeFromBudget = false
        }
        val draft = TransactionDraft().apply {
            type = 2
            isTransfer = true
            category = "资产互转"
            subCategory = ""
        }

        val changed = MiuixImportDialogs.applyAiProofreadDraft(tx, "其他支出", draft)

        assertTrue(changed)
        assertEquals(2, tx.type)
        assertEquals("资产互转", tx.category)
        assertTrue(tx.excludeFromStats)
        assertTrue(tx.excludeFromBudget)
    }

    @Test
    fun unknownDraftTypeDoesNotRevertTransfer() {
        val tx = Transaction().apply {
            type = 2
            category = "资产互转"
            excludeFromStats = true
            excludeFromBudget = true
        }
        val draft = TransactionDraft().apply {
            type = -1
            isTransfer = false
            category = "餐饮"
        }

        val changed = MiuixImportDialogs.applyAiProofreadDraft(tx, "资产互转", draft)

        assertTrue(changed)
        assertEquals(2, tx.type)
        assertTrue(tx.excludeFromStats)
        assertTrue(tx.excludeFromBudget)
    }

    @Test
    fun defaultDraftTypeWithoutNormalCategoryDoesNotRevertTransfer() {
        val tx = Transaction().apply {
            type = 2
            category = "资产互转"
            excludeFromStats = true
            excludeFromBudget = true
        }
        val draftEmptyCat = TransactionDraft().apply {
            isTransfer = false
            category = ""
        }
        val draftTransferCat = TransactionDraft().apply {
            isTransfer = false
            category = "资产互转"
        }

        assertFalse(MiuixImportDialogs.applyAiProofreadDraft(tx, "资产互转", draftEmptyCat))
        assertFalse(MiuixImportDialogs.applyAiProofreadDraft(tx, "资产互转", draftTransferCat))
        assertEquals(2, tx.type)
        assertTrue(tx.excludeFromStats)
        assertTrue(tx.excludeFromBudget)
    }
}

package com.example.budgetapp.miuix

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.budgetapp.util.CategoryManager
import com.example.budgetapp.design.ButtonDefaults
import com.example.budgetapp.design.CouiActionDialogHost
import com.example.budgetapp.design.Text
import com.example.budgetapp.design.BookaTheme as MiuixTheme
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.dialog.CouiDialogAction

/**
 * AI 建议新建分类的 Miuix 确认弹窗。
 * 只有在用户点击「创建并使用」时才写入 CategoryManager（会自动触发 WebDAV 同步）。
 */
@Composable
fun MiuixSuggestedCategoryDialog(
    show: Boolean,
    type: Int, // 0=支出, 1=收入
    suggestedCategory: String,
    suggestedSubCategory: String = "",
    reason: String = "",
    onDismiss: () -> Unit,
    onCreated: (category: String, subCategory: String) -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var categoryName by remember(suggestedCategory) { mutableStateOf(suggestedCategory.trim()) }
    var subCategoryName by remember(suggestedSubCategory) { mutableStateOf(suggestedSubCategory.trim()) }

    val onCreateAndUse = {
        val cat = categoryName.trim()
        val sub = subCategoryName.trim()
        if (cat.isEmpty()) {
            MiuixToastHelper.showShort(context, "一级分类名称不能为空")
        } else {
            saveCustomCategory(context, type, cat, sub)
            onCreated(cat, sub)
        }
    }
    val formFields: @Composable () -> Unit = {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            TextField(
                value = categoryName,
                onValueChange = { categoryName = it },
                label = "一级分类",
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            TextField(
                value = subCategoryName,
                onValueChange = { subCategoryName = it },
                label = "二级分类（可选）",
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
    val summaryText = if (reason.isNotBlank()) "原因：$reason" else "现有分类没有非常合适的匹配，是否新建以下分类？"
    if (MiuixTheme.isCoui) {
        CouiActionDialogHost(
            visible = show,
            title = "AI 建议新建分类",
            message = summaryText,
            actionRows = listOf(
                listOf(
                    CouiDialogAction(
                        text = "暂不创建",
                        onClick = onDismiss,
                        style = CouiButtonStyle.Secondary
                    ),
                    CouiDialogAction(
                        text = "创建并使用",
                        onClick = onCreateAndUse,
                        style = CouiButtonStyle.Primary
                    )
                )
            ),
            onDismissRequest = onDismiss
        ) {
            formFields()
        }
    } else {
        WindowDialog(
            show = show,
            title = "AI 建议新建分类",
            onDismissRequest = onDismiss
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = summaryText,
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
                formFields()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(
                        text = "暂不创建",
                        onClick = onDismiss
                    )
                    Spacer(Modifier.width(8.dp))
                    TextButton(
                        text = "创建并使用",
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        onClick = onCreateAndUse
                    )
                }
            }
        }
    }
}

private fun saveCustomCategory(
    context: Context,
    type: Int,
    category: String,
    subCategory: String
) {
    val existing = if (type == 1) {
        CategoryManager.getIncomeCategories(context).toMutableList()
    } else {
        CategoryManager.getExpenseCategories(context).toMutableList()
    }
    if (!existing.contains(category)) {
        existing.add(category)
        if (type == 1) {
            CategoryManager.saveIncomeCategories(context, existing)
        } else {
            CategoryManager.saveExpenseCategories(context, existing)
        }
    }
    if (subCategory.isNotEmpty()) {
        val subs = CategoryManager.getSubCategories(context, category).toMutableList()
        if (!subs.contains(subCategory)) {
            subs.add(subCategory)
            CategoryManager.saveSubCategories(context, category, subs)
        }
    }
}

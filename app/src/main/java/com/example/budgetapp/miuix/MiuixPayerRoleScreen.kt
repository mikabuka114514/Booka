package com.example.budgetapp.miuix

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.budgetapp.util.LedgerManager
import com.example.budgetapp.util.PayerRoleManager
import com.example.budgetapp.util.ThemeConfig
import com.example.budgetapp.design.Text
import com.example.budgetapp.design.BookaTheme as MiuixTheme

/**
 * 付款人/角色管理设置页：按当前账本维护有序角色列表，支持新增、排序、
 * 改名（同步迁移该账本历史账单）与使用中角色删除保护。
 */
@Composable
internal fun MiuixPayerRoleScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val ledgerId = remember { LedgerManager.getEffectiveLedgerId(context) }
    var roles by remember { mutableStateOf(PayerRoleManager.getRoles(context, ledgerId)) }
    var input by remember { mutableStateOf("") }
    var editingRole by remember { mutableStateOf<String?>(null) }
    val isDark = MiuixTheme.isDark

    fun refresh() {
        roles = PayerRoleManager.getRoles(context, ledgerId)
    }

    MiuixAdaptiveScaffold(
        title = "付款人角色管理",
        onBack = onBack
    ) { paddingValues, listState ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = paddingValues.calculateTopPadding() + 10.dp,
                bottom = paddingValues.calculateBottomPadding() + 28.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "payer_roles_summary") {
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "共 ${roles.size} 个角色 · 按当前账本保存",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = MiuixTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "角色顺序会用于记账页付款人快捷选项；改名会同步迁移该账本下的历史账单，仍有账单使用的角色禁止删除。",
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                    }
                }
            }
            item(key = "payer_roles_list") {
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (roles.isEmpty()) {
                            Text(
                                text = "当前账本暂无角色，可在下方新增。",
                                fontSize = 12.5.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        }
                        roles.forEachIndexed { index, role ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MiuixTheme.colorScheme.onSurface.copy(alpha = if (isDark) 0.08f else 0.05f))
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = role,
                                    fontSize = 14.sp,
                                    color = MiuixTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f)
                                )
                                PayerRoleAction("↑", enabled = index > 0) {
                                    if (PayerRoleManager.moveRole(context, ledgerId, role, -1)) refresh()
                                }
                                PayerRoleAction("↓", enabled = index < roles.lastIndex) {
                                    if (PayerRoleManager.moveRole(context, ledgerId, role, 1)) refresh()
                                }
                                PayerRoleAction("改名") {
                                    editingRole = role
                                    input = role
                                }
                                PayerRoleAction("删除") {
                                    PayerRoleManager.deleteRole(context, ledgerId, role) { result ->
                                        MiuixToastHelper.showLong(context, result.message)
                                        if (result.success) refresh()
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(2.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            MiuixInlineTextField(
                                value = input,
                                onValueChange = { input = it },
                                textStyle = TextStyle(
                                    fontSize = 14.sp,
                                    color = MiuixTheme.colorScheme.onSurface
                                ),
                                placeholder = if (editingRole != null) "输入新的角色名称" else "新增角色名称",
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = if (editingRole != null) "保存" else "添加",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                color = MiuixTheme.colorScheme.primary,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        val name = input.trim()
                                        if (name.isEmpty()) {
                                            MiuixToastHelper.showShort(context, "请输入角色名称")
                                            return@clickable
                                        }
                                        val oldRole = editingRole
                                        if (oldRole != null) {
                                            PayerRoleManager.renameRoleWithMigration(
                                                context,
                                                ledgerId,
                                                oldRole,
                                                name
                                            ) { result ->
                                                MiuixToastHelper.showLong(context, result.message)
                                                if (result.success) {
                                                    refresh()
                                                    editingRole = null
                                                    input = ""
                                                }
                                            }
                                        } else {
                                            if (PayerRoleManager.addRole(context, ledgerId, name)) {
                                                refresh()
                                                input = ""
                                            } else {
                                                MiuixToastHelper.showShort(context, "角色已存在或数量已达上限")
                                            }
                                        }
                                    }
                                    .padding(horizontal = 8.dp, vertical = 6.dp)
                            )
                            if (editingRole != null) {
                                Text(
                                    text = "取消",
                                    fontSize = 12.5.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable {
                                            editingRole = null
                                            input = ""
                                        }
                                        .padding(horizontal = 6.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PayerRoleAction(
    label: String,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Text(
        text = label,
        fontSize = 12.5.sp,
        color = if (enabled) MiuixTheme.colorScheme.primary
        else MiuixTheme.colorScheme.disabledOnSurface,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 4.dp)
    )
}

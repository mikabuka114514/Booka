package com.example.budgetapp.miuix

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.AppData
import top.yukonga.miuix.kmp.icon.symbol.BackupData
import top.yukonga.miuix.kmp.icon.symbol.BankCard
import top.yukonga.miuix.kmp.icon.symbol.Book
import top.yukonga.miuix.kmp.icon.symbol.ComputerBackupRestore
import top.yukonga.miuix.kmp.icon.symbol.Currency
import top.yukonga.miuix.kmp.icon.symbol.Data
import top.yukonga.miuix.kmp.icon.symbol.Document
import top.yukonga.miuix.kmp.icon.symbol.Download
import top.yukonga.miuix.kmp.icon.symbol.FileDownloads
import top.yukonga.miuix.kmp.icon.symbol.Financial
import top.yukonga.miuix.kmp.icon.symbol.Import
import top.yukonga.miuix.kmp.icon.symbol.ListView
import top.yukonga.miuix.kmp.icon.symbol.Messages
import top.yukonga.miuix.kmp.icon.symbol.OpenWithOtherApp
import top.yukonga.miuix.kmp.icon.symbol.PhoneBackupRestore
import top.yukonga.miuix.kmp.icon.symbol.QuickNotes
import top.yukonga.miuix.kmp.icon.symbol.ThirdPartyAppsData
import top.yukonga.miuix.kmp.icon.symbol.UploadCloud
import top.yukonga.miuix.kmp.icon.symbol.Wallet
import com.example.budgetapp.util.AssistantConfig
import com.example.budgetapp.design.ButtonDefaults
import com.example.budgetapp.design.Text
import com.example.budgetapp.design.ArrowPreference
import com.example.budgetapp.design.BookaTheme as MiuixTheme

private fun Float.toInputText(): String = if (this > 0f) this.toString() else ""

// =========================================================================
// 加班薪资标准页
// =========================================================================

@Composable
fun MiuixOvertimeSettingsPage(onBack: () -> Unit) {
    val context = LocalContext.current
    val config = remember { AssistantConfig(context) }
    var base by remember { mutableStateOf(config.monthlyBaseSalary.toInputText()) }
    var weekday by remember { mutableStateOf(config.weekdayOvertimeRate.toInputText()) }
    var holiday by remember { mutableStateOf(config.holidayOvertimeRate.toInputText()) }

    MiuixAdaptiveScaffold(title = "加班薪资标准", onBack = onBack) { paddingValues, listState ->
        LazyColumn(
            overscrollEffect = rememberBookaOverscrollEffect(),
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = paddingValues.calculateTopPadding() + 10.dp,
                bottom = paddingValues.calculateBottomPadding() + 20.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                SmallTitle(text = "薪资标准")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        val keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                        TextField(
                            value = base,
                            onValueChange = { base = it },
                            label = "每月底薪",
                            keyboardOptions = keyboard,
                            singleLine = true
                        )
                        TextField(
                            value = weekday,
                            onValueChange = { weekday = it },
                            label = "工作日时薪",
                            keyboardOptions = keyboard,
                            singleLine = true
                        )
                        TextField(
                            value = holiday,
                            onValueChange = { holiday = it },
                            label = "节假日(周末)时薪",
                            keyboardOptions = keyboard,
                            singleLine = true
                        )
                    }
                }
            }

            item {
                Text(
                    text = "留空表示 0。保存后用于记账助手的加班费自动计算。",
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(horizontal = 6.dp)
                )
            }

            item {
                TextButton(
                    text = "保存",
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    onClick = {
                        try {
                            val b = if (base.isBlank()) 0f else base.trim().toFloat()
                            val w = if (weekday.isBlank()) 0f else weekday.trim().toFloat()
                            val h = if (holiday.isBlank()) 0f else holiday.trim().toFloat()
                            config.monthlyBaseSalary = b
                            config.weekdayOvertimeRate = w
                            config.holidayOvertimeRate = h
                            MiuixToastHelper.showShort(context, "设置已保存")
                            onBack()
                        } catch (_: NumberFormatException) {
                            MiuixToastHelper.showShort(context, "输入格式错误")
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

// =========================================================================
// 数据备份与恢复页
// =========================================================================

@Composable
fun MiuixBackupRestorePage(
    onBack: () -> Unit,
    onAction: (String) -> Unit
) {
    MiuixAdaptiveScaffold(title = "数据备份与恢复", onBack = onBack) { paddingValues, listState ->
        LazyColumn(
            overscrollEffect = rememberBookaOverscrollEffect(),
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = paddingValues.calculateTopPadding() + 10.dp,
                bottom = paddingValues.calculateBottomPadding() + 20.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                SmallTitle(text = "备份与恢复")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    ArrowPreference(
                        title = "导出数据 (Zip)",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.UploadCloud, Color(0xFF2F7BFF)) },
                        onClick = { onAction("export_zip") }
                    )
                    ArrowPreference(
                        title = "导入数据 (Zip)",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Download, Color(0xFF24B54B)) },
                        onClick = { onAction("import_zip") }
                    )
                    ArrowPreference(
                        title = "导出账单 (Excel)",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Document, Color(0xFF14B8A6)) },
                        onClick = { onAction("export_excel") }
                    )
                    ArrowPreference(
                        title = "导入账单 (Excel)",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Import, Color(0xFFFF8F1F)) },
                        onClick = { onAction("import_excel") }
                    )
                    ArrowPreference(
                        title = "导入批次管理",
                        summary = "查看已确认写入的导入批次，撤销其中仍未修改的账单",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.ListView, Color(0xFF5B6DF6)) },
                        onClick = { onAction("import_batches") }
                    )
                }
            }

            item {
                SmallTitle(text = "分类预设")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    ArrowPreference(
                        title = "导出分类预设 (JSON)",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.UploadCloud, Color(0xFF7B61FF)) },
                        onClick = { onAction("export_category") }
                    )
                    ArrowPreference(
                        title = "导入分类预设 (JSON)",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Download, Color(0xFF7B61FF)) },
                        onClick = { onAction("import_category") }
                    )
                }
            }

            item {
                SmallTitle(text = "账单导入")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    ArrowPreference(
                        title = "微信账单 (xlsx)",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Messages, Color(0xFF24B54B)) },
                        onClick = { onAction("import_wechat") }
                    )
                    ArrowPreference(
                        title = "支付宝账单 (CSV)",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Wallet, Color(0xFF2F7BFF)) },
                        onClick = { onAction("import_alipay") }
                    )
                    ArrowPreference(
                        title = "小米钱包 (xls)",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.BankCard, Color(0xFFFF8F1F)) },
                        onClick = { onAction("import_xiaomi") }
                    )
                    ArrowPreference(
                        title = "银行流水 (PDF)",
                        summary = "支持常见银行电子版流水与加密 PDF，全程本地解析不上传",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Document, Color(0xFFEF4444)) },
                        onClick = { onAction("import_bank_pdf") }
                    )
                    ArrowPreference(
                        title = "下载通用 Excel 模板",
                        summary = "含支出 / 收入 / 转账示例行与填写说明，导入前删除示例行",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.FileDownloads, Color(0xFF14B8A6)) },
                        onClick = { onAction("download_import_template") }
                    )
                    ArrowPreference(
                        title = "导出账单模板 (CSV)",
                        summary = "含多账本、币种、标签字段，可在 Excel 编辑后通过「导入账单」导入",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.QuickNotes, Color(0xFF5B6DF6)) },
                        onClick = { onAction("export_template") }
                    )
                    ArrowPreference(
                        title = "通用智能导入 (CSV / Excel / JSON / ZIP)",
                        summary = "自动识别日期、收支、金额、分类、备注与账户列",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.BackupData, Color(0xFF7B61FF)) },
                        onClick = { onAction("import_generic") }
                    )
                }
            }

            item {
                SmallTitle(text = "从其他记账应用导入")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    ArrowPreference(title = "钱迹 (JSON/CSV)", startAction = { SettingsIconBadge(MiuixIcons.Symbol.Book, Color(0xFF2F7BFF)) }, onClick = { onAction("import_external") })
                    ArrowPreference(title = "蜜蜂记账 (CSV)", startAction = { SettingsIconBadge(MiuixIcons.Symbol.Data, Color(0xFFFF8F1F)) }, onClick = { onAction("import_beecount") })
                    ArrowPreference(title = "一木记账 (xls)", startAction = { SettingsIconBadge(MiuixIcons.Symbol.Financial, Color(0xFF24B54B)) }, onClick = { onAction("import_yimu") })
                    ArrowPreference(title = "咔皮记账 (xlsx)", startAction = { SettingsIconBadge(MiuixIcons.Symbol.PhoneBackupRestore, Color(0xFF7B61FF)) }, onClick = { onAction("import_kapi") })
                    ArrowPreference(title = "小青账 (CSV)", startAction = { SettingsIconBadge(MiuixIcons.Symbol.QuickNotes, Color(0xFF14B8A6)) }, onClick = { onAction("import_xiaoqing") })
                    ArrowPreference(title = "飞鸭记账 (CSV)", startAction = { SettingsIconBadge(MiuixIcons.Symbol.OpenWithOtherApp, Color(0xFF5B6DF6)) }, onClick = { onAction("import_feiya") })
                    ArrowPreference(title = "小星记账 (xlsx/xls/CSV)", startAction = { SettingsIconBadge(MiuixIcons.Symbol.AppData, Color(0xFFFF8F1F)) }, onClick = { onAction("import_xiaoxing") })
                    ArrowPreference(title = "Verifin (Zip/JSON)", startAction = { SettingsIconBadge(MiuixIcons.Symbol.ComputerBackupRestore, Color(0xFF6B7280)) }, onClick = { onAction("import_verifin") })
                    ArrowPreference(title = "随手记 (CSV / Excel)", startAction = { SettingsIconBadge(MiuixIcons.Symbol.Wallet, Color(0xFFFF8F1F)) }, onClick = { onAction("import_suishouji") })
                    ArrowPreference(title = "鲨鱼记账 (CSV / Excel)", startAction = { SettingsIconBadge(MiuixIcons.Symbol.Currency, Color(0xFF2F7BFF)) }, onClick = { onAction("import_shayu") })
                    ArrowPreference(title = "松鼠记账 (CSV)", startAction = { SettingsIconBadge(MiuixIcons.Symbol.ThirdPartyAppsData, Color(0xFF24B54B)) }, onClick = { onAction("import_songshu") })
                    ArrowPreference(title = "喵喵记账 (CSV)", startAction = { SettingsIconBadge(MiuixIcons.Symbol.Book, Color(0xFFEF4444)) }, onClick = { onAction("import_miaomiao") })
                    ArrowPreference(title = "有鱼记账 (CSV)", startAction = { SettingsIconBadge(MiuixIcons.Symbol.BankCard, Color(0xFF14B8A6)) }, onClick = { onAction("import_youyu") })
                    ArrowPreference(title = "挖财记账 (CSV / Excel)", startAction = { SettingsIconBadge(MiuixIcons.Symbol.Financial, Color(0xFFEF4444)) }, onClick = { onAction("import_wacai") })
                    ArrowPreference(title = "网易有钱 (CSV)", startAction = { SettingsIconBadge(MiuixIcons.Symbol.BankCard, Color(0xFF5B6DF6)) }, onClick = { onAction("import_wangyiyouqian") })
                    ArrowPreference(title = "Toshl Finance (CSV)", startAction = { SettingsIconBadge(MiuixIcons.Symbol.Import, Color(0xFF7B61FF)) }, onClick = { onAction("import_toshl") })
                }
            }
        }
    }
}

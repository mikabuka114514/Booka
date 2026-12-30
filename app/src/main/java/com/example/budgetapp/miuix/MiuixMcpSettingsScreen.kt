package com.example.budgetapp.miuix

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Edit
import top.yukonga.miuix.kmp.icon.symbol.Link
import com.example.budgetapp.mcp.McpConfig
import com.example.budgetapp.mcp.McpLocalServer
import com.example.budgetapp.design.ButtonDefaults
import com.example.budgetapp.design.Text
import com.example.budgetapp.design.BookaTheme as MiuixTheme

/**
 * 「本地 MCP 服务」设置页。
 *
 * 面向 AI 客户端（Claude Desktop / Cherry Studio / DSH 等）的标准 Model Context Protocol 服务：
 * 只监听 127.0.0.1，默认关闭，由用户在本页手动开启；提供账本查询工具，并可选择开启账单写入工具。
 */
@Composable
fun MiuixMcpSettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(McpConfig.isEnabled(context)) }
    var allowWrite by remember { mutableStateOf(McpConfig.isWriteEnabled(context)) }
    var portText by remember { mutableStateOf(McpConfig.getPort(context).toString()) }
    var token by remember { mutableStateOf(McpConfig.ensureToken(context)) }
    var running by remember { mutableStateOf(McpLocalServer.isRunning()) }
    var lastError by remember { mutableStateOf(McpLocalServer.getLastError()) }
    var refresh by remember { mutableStateOf(0) }

    fun refreshState() {
        running = McpLocalServer.isRunning()
        lastError = McpLocalServer.getLastError()
        enabled = McpConfig.isEnabled(context)
        allowWrite = McpConfig.isWriteEnabled(context)
        token = McpConfig.ensureToken(context)
        refresh++
    }

    fun copyText(label: String, text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText(label, text))
        MiuixToastHelper.showShort(context, "已复制")
    }

    val endpoint = "http://127.0.0.1:${McpConfig.getPort(context)}/mcp"
    val configJson = "{\n  \"mcpServers\": {\n    \"buka-ledger\": {\n" +
            "      \"type\": \"http\",\n" +
            "      \"url\": \"$endpoint\",\n" +
            "      \"headers\": { \"Authorization\": \"Bearer $token\" }\n" +
            "    }\n  }\n}"

    MiuixAdaptiveScaffold(title = "MCP 服务", onBack = onBack) { paddingValues, listState ->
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
                SmallTitle(text = "本地 MCP 服务")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    MiuixSwitchPreference(
                        title = "启用本地 MCP 服务",
                        summary = "仅监听本机 127.0.0.1，默认关闭；供支持 Model Context Protocol 的 AI 客户端读取与管理账本",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Link, Color(0xFF7B61FF)) },
                        checked = enabled,
                        onCheckedChange = { checked ->
                            if (checked) {
                                McpConfig.setEnabled(context, true)
                                McpConfig.ensureToken(context)
                                val ok = McpLocalServer.start(context)
                                if (!ok) {
                                    McpConfig.setEnabled(context, false)
                                    McpLocalServer.stop()
                                    MiuixToastHelper.showLong(context, "启动失败：${McpLocalServer.getLastError()}")
                                } else {
                                    MiuixToastHelper.showShort(context, "本地 MCP 服务已开启")
                                }
                            } else {
                                McpConfig.setEnabled(context, false)
                                McpLocalServer.stop()
                                MiuixToastHelper.showShort(context, "本地 MCP 服务已关闭")
                            }
                            refreshState()
                        }
                    )
                    MiuixSwitchPreference(
                        title = "允许 AI 修改账单",
                        summary = "开启后 AI 可调用 update_transaction / add_transaction / delete_transaction 改账单并自动同步资产余额；关闭后不展示写入工具",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Edit, Color(0xFFFF8F1F)) },
                        checked = allowWrite,
                        onCheckedChange = { checked ->
                            allowWrite = checked
                            McpConfig.setWriteEnabled(context, checked)
                            MiuixToastHelper.showShort(context, if (checked) "已允许 AI 修改账单" else "已关闭 AI 修改账单")
                        }
                    )
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                        Text(
                            text = if (running) "状态：运行中 · $endpoint" else "状态：已停止",
                            fontSize = 13.sp,
                            color = if (running) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                        if (!running && lastError.isNotBlank()) {
                            Text(
                                text = "上次启动错误：$lastError",
                                fontSize = 12.sp,
                                color = MiuixTheme.colorScheme.error
                            )
                        }
                    }
                }
            }

            item {
                SmallTitle(text = "连接参数")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextField(
                                value = portText,
                                onValueChange = { portText = it.filter { c -> c.isDigit() }.take(5) },
                                label = "端口（1024-65535）",
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                text = "保存端口",
                                onClick = {
                                    val p = portText.toIntOrNull()
                                    if (p == null || !McpConfig.isValidPort(p)) {
                                        MiuixToastHelper.showShort(context, "端口需在 1024-65535 之间")
                                    } else {
                                        McpConfig.setPort(context, p)
                                        if (McpConfig.isEnabled(context)) {
                                            McpLocalServer.stop()
                                            McpLocalServer.start(context)
                                        }
                                        refreshState()
                                        MiuixToastHelper.showShort(context, "端口已保存")
                                    }
                                },
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                        Text(
                            text = "访问令牌（Bearer）：$token",
                            fontSize = 13.sp,
                            color = MiuixTheme.colorScheme.onSurface
                        )
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(
                                text = "复制令牌",
                                onClick = { copyText("MCP Token", token) },
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                text = "重置令牌",
                                onClick = {
                                    token = McpConfig.resetToken(context)
                                    if (McpLocalServer.isRunning()) {
                                        McpLocalServer.stop()
                                        McpLocalServer.start(context)
                                    }
                                    refreshState()
                                    MiuixToastHelper.showShort(context, "令牌已重置")
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        TextButton(
                            text = "复制 MCP 客户端配置（JSON）",
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                            onClick = { copyText("MCP Config", configJson) },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            text = "配置文件可直接粘贴到支持 MCP 的客户端（如 Claude Desktop、Cherry Studio）。手机端客户端填上面的地址与 Bearer 令牌；电脑端可先执行 adb forward tcp:${McpConfig.getPort(context)} tcp:${McpConfig.getPort(context)} 再连接 127.0.0.1。",
                            fontSize = 12.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                    }
                }
            }

            item {
                SmallTitle(text = "可用工具")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(text = "list_transactions · 账单查询（类型/分类/关键词/日期范围/翻页）", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = MiuixTheme.colorScheme.onSurface)
                        Text(text = "get_transaction · 单笔账单完整详情", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = MiuixTheme.colorScheme.onSurface)
                        Text(text = "get_summary · 指定月份收入、支出、结余与笔数", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = MiuixTheme.colorScheme.onSurface)
                        Text(text = "list_categories · 支出/收入分类与二级分类", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = MiuixTheme.colorScheme.onSurface)
                        Text(text = "list_assets · 资产账户与余额", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = MiuixTheme.colorScheme.onSurface)
                        Text(text = "list_ledgers · 账本列表与当前生效账本", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = MiuixTheme.colorScheme.onSurface)
                        Text(text = "get_budget · 月度预算与执行情况", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = MiuixTheme.colorScheme.onSurface)
                        Text(text = "list_goals · 存钱目标与进度", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = MiuixTheme.colorScheme.onSurface)
                        Text(text = "list_saving_plans · 存钱计划与存取明细", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = MiuixTheme.colorScheme.onSurface)
                        Text(text = "list_recurring_rules · 周期记账规则与自动续费", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = MiuixTheme.colorScheme.onSurface)
                        Text(text = "list_reimbursements · 报销账单与报销单", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = MiuixTheme.colorScheme.onSurface)
                        Text(text = "get_asset_trend · 资产快照净值趋势", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = MiuixTheme.colorScheme.onSurface)
                        Text(text = "get_category_stats · 月度分类收支统计", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = MiuixTheme.colorScheme.onSurface)
                        if (allowWrite) {
                            Text(text = "update_transaction · 修改账单并同步资产余额（写入）", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = MiuixTheme.colorScheme.primary)
                            Text(text = "add_transaction · 新增账单并同步资产余额（写入）", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = MiuixTheme.colorScheme.primary)
                            Text(text = "delete_transaction · 删除符合条件的账单（写入，不可恢复）", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = MiuixTheme.colorScheme.primary)
                        }
                        Text(
                            text = "前 13 个工具只读；写入工具仅在「允许 AI 修改账单」开启时提供，且受安全白名单限制（AA 账本、存钱计划/大件关联、已报销账单等会被拒绝）。服务只在应用进程存活且开关开启时可用。",
                            fontSize = 12.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                    }
                }
            }
        }
    }
}

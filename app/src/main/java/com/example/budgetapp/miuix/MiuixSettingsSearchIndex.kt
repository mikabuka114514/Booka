package com.example.budgetapp.miuix

import android.content.Context

sealed class SettingsSearchAction {
    data class Route(val route: MiuixSettingsRoute) : SettingsSearchAction()
    data class Launch(val launch: (Context) -> Unit) : SettingsSearchAction()
    data object ClearSearch : SettingsSearchAction()
}

data class SettingsSearchItem(
    val title: String,
    val path: String,
    val keywords: String,
    val action: SettingsSearchAction
)

object MiuixSettingsSearchIndex {
    val items: List<SettingsSearchItem> = listOf(
        // 外观与交互
        SettingsSearchItem(
            title = "主题设置",
            path = "外观与交互",
            keywords = "暗色 深色 浅色 配色 颜色 莫奈 壁纸 theme dark color os4 cmf",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.ThemeSettings)
        ),
        SettingsSearchItem(
            title = "应用图标",
            path = "外观与交互 › 主题设置",
            keywords = "桌面图标 换图标 图标 自定义 三月七 巡猎 樱花 icon launcher",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.ThemeSettings)
        ),
        SettingsSearchItem(
            title = "应用默认页面设置",
            path = "外观与交互",
            keywords = "启动页 首页 默认 tab 账单 记账 资产 预算 统计",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.DefaultPage)
        ),
        SettingsSearchItem(
            title = "振动反馈",
            path = "外观与交互",
            keywords = "震动 触感 haptic 马达 开关",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.HapticSettings)
        ),
        SettingsSearchItem(
            title = "桌面小部件",
            path = "外观与交互",
            keywords = "widget 桌面 今日收支 预算 小组件",
            action = SettingsSearchAction.Launch { MiuixWidgetPickerActivity.start(it) }
        ),
        SettingsSearchItem(
            title = "效率工具箱",
            path = "外观与交互",
            keywords = "模板 批量编辑 报销单 财务体检 报告 工具",
            action = SettingsSearchAction.Launch { MiuixFeatureCenterActivity.start(it) }
        ),
        SettingsSearchItem(
            title = "快捷按钮设置",
            path = "外观与交互",
            keywords = "快捷 按钮 记一笔 账单详情 ai记账助手 quick",
            action = SettingsSearchAction.ClearSearch
        ),
        SettingsSearchItem(
            title = "账单备注单行显示",
            path = "外观与交互",
            keywords = "备注 单行 省略 列表 显示",
            action = SettingsSearchAction.ClearSearch
        ),

        // 记账管理（常藏在较深入口）
        SettingsSearchItem(
            title = "分类设置",
            path = "记账管理",
            keywords = "支出分类 收入分类 二级分类 分类管理 图标",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.CategorySettings)
        ),
        SettingsSearchItem(
            title = "预算管理",
            path = "记账管理",
            keywords = "月预算 分类预算 超支 结转 budget",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.BudgetManagement)
        ),
        SettingsSearchItem(
            title = "标签管理",
            path = "记账管理",
            keywords = "tag 标签 统计",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.TagManager)
        ),
        SettingsSearchItem(
            title = "账单记录管理",
            path = "记账管理",
            keywords = "记账管理 快捷 账单 备注",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.RecordManagement)
        ),
        SettingsSearchItem(
            title = "资产分类设置",
            path = "记账管理",
            keywords = "账户 资产类型 银行卡 现金 信用卡 负债",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.AssetCategorySettings)
        ),
        SettingsSearchItem(
            title = "自动资产识别",
            path = "记账管理",
            keywords = "账户识别 支付方式 支付宝 微信 银行卡 尾号",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.AutoAsset)
        ),
        SettingsSearchItem(
            title = "周期记账",
            path = "记账管理",
            keywords = "定期 房租 工资 重复 周期性",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.RecurringTransaction)
        ),
        SettingsSearchItem(
            title = "自动续费管理",
            path = "记账管理",
            keywords = "订阅 续费 会员 提醒",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.AutoRenewal)
        ),
        SettingsSearchItem(
            title = "资产提醒",
            path = "记账管理",
            keywords = "余额 不足 阈值 定期 到期 通知 提醒 asset reminder",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.AssetReminder)
        ),
        SettingsSearchItem(
            title = "统计模块设置",
            path = "记账管理",
            keywords = "报表 卡片 隐藏 排序 统计页",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.StatsSections)
        ),
        SettingsSearchItem(
            title = "货币单位设置",
            path = "记账与 AI",
            keywords = "多币种 汇率 默认货币 美元 日元 港币 currency",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.CurrencySettings)
        ),
        SettingsSearchItem(
            title = "加班薪资标准",
            path = "高级与诊断",
            keywords = "加班 工资 时薪 overtime",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.OvertimeSettings)
        ),

        // AI 与自动记账
        SettingsSearchItem(
            title = "AI 记账配置",
            path = "记账与 AI",
            keywords = "大模型 api key openai deepseek gemini 模型 mobiinfer 本地模型 端侧 ollama lmstudio",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.AiSetting)
        ),
        SettingsSearchItem(
            title = "本地模型（MobiInfer）",
            path = "记账与 AI",
            keywords = "拉取模型 本地模型 端侧 mobiinfer local model 手机",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.LocalModel)
        ),
        SettingsSearchItem(
            title = "模型预设管理",
            path = "记账与 AI",
            keywords = "模型 预设 api preset openai deepseek gemini",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.AiModelManager())
        ),
        SettingsSearchItem(
            title = "AI 能力中心",
            path = "记账与 AI",
            keywords = "ai 功能 开关 智能 助手",
            action = SettingsSearchAction.Launch { MiuixAiFeatureCenterActivity.start(it) }
        ),
        SettingsSearchItem(
            title = "AI 分类规则",
            path = "记账与 AI › AI",
            keywords = "规则 商户 品牌 自动分类",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.AiCategoryRule)
        ),
        SettingsSearchItem(
            title = "AI 使用指南",
            path = "记账与 AI › AI",
            keywords = "教程 帮助 配置指南",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.AiGuide)
        ),
        SettingsSearchItem(
            title = "记账助手设置",
            path = "记账与 AI",
            keywords = "无障碍 识别 截图 通道 支付宝 微信 美团 京东 短信 小爱 自动记账",
            action = SettingsSearchAction.Launch {
                it.startActivity(
                    android.content.Intent(
                        it,
                        com.example.budgetapp.ui.AssistantManagerActivity::class.java
                    )
                )
            }
        ),
        SettingsSearchItem(
            title = "识别设置",
            path = "记账与 AI",
            keywords = "ocr 置信度 识别方式 弹窗 自动记账",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.RecognitionSettings)
        ),
        SettingsSearchItem(
            title = "截图设置",
            path = "记账与 AI",
            keywords = "截屏 悬浮气泡 截图方式 root 自动记账",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.ScreenshotSettings)
        ),
        SettingsSearchItem(
            title = "关键词设置",
            path = "记账与 AI",
            keywords = "关键词 识别短语 付款 收款 自动记账",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.KeywordSetting)
        ),
        SettingsSearchItem(
            title = "AI 记账质量",
            path = "记账与 AI",
            keywords = "准确率 采纳率 统计 质量",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.AccuracyMetrics)
        ),
        SettingsSearchItem(
            title = "无障碍监听范围",
            path = "记账与 AI",
            keywords = "无障碍 白名单 监听 应用 省电 耗电 allowlist",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.AutoTrackAllowlist)
        ),
        SettingsSearchItem(
            title = "无障碍诊断",
            path = "记账与 AI",
            keywords = "无障碍 诊断 自检 解析 失败 统计 OCR 遮挡 valueLines",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.AutoTrackDiagnostics)
        ),
        SettingsSearchItem(
            title = "记账成功提醒",
            path = "记账与 AI",
            keywords = "提醒 通知 超级岛 小米超级岛 island",
            action = SettingsSearchAction.ClearSearch
        ),
        SettingsSearchItem(
            title = "自动记账",
            path = "记账与 AI",
            keywords = "无障碍 监听 支付 自动入账 autotrack",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.AutoTrack)
        ),

        // 数据与安全
        SettingsSearchItem(
            title = "数据备份与恢复",
            path = "数据与安全",
            keywords = "导出 导入 zip csv 本地备份 恢复 迁移",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.BackupRestore)
        ),
        SettingsSearchItem(
            title = "WebDAV 云端备份",
            path = "数据与安全",
            keywords = "云备份 同步 坚果云 webdav 自动上传",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.WebdavSettings)
        ),
        SettingsSearchItem(
            title = "疑似重复账单处理",
            path = "数据与安全",
            keywords = "防重复 疑似重复 重复记账 重复账单 去重 清理 处理 合并",
            action = SettingsSearchAction.Launch { MiuixDuplicateCleanupActivity.start(it) }
        ),
        SettingsSearchItem(
            title = "照片备注设置",
            path = "数据与安全",
            keywords = "图片 目录 备份路径 凭证",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.PhotoBackup)
        ),
        SettingsSearchItem(
            title = "密码与生物识别",
            path = "数据与安全",
            keywords = "指纹 面容 锁屏 安全 隐私 密码",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.SecuritySettings)
        ),

        // 高级与诊断
        SettingsSearchItem(
            title = "极简模式",
            path = "高级与诊断",
            keywords = "极简 隐藏设置按钮 长按统计 minimalist",
            action = SettingsSearchAction.ClearSearch
        ),
        SettingsSearchItem(
            title = "隐藏加班",
            path = "高级与诊断",
            keywords = "隐藏 加班 入口 统计 overtime",
            action = SettingsSearchAction.ClearSearch
        ),
        SettingsSearchItem(
            title = "后台隐藏与保活",
            path = "高级与诊断",
            keywords = "保活 电池优化 白名单 常驻通知 隐藏任务 卡片",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.KeepAliveSettings)
        ),
        SettingsSearchItem(
            title = "通知栏显示",
            path = "高级与诊断",
            keywords = "通知栏 常驻通知 快捷按钮 预览 截图识别 记一笔 今日收支",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.NotificationDisplay)
        ),
        SettingsSearchItem(
            title = "MCP 服务",
            path = "高级与诊断",
            keywords = "mcp 本地服务 127.0.0.1 ai 客户端",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.McpSettings)
        ),
        SettingsSearchItem(
            title = "无障碍规则集",
            path = "高级与诊断",
            keywords = "自定义规则 规则集 无障碍 导入 导出 a11y 抓包 快照",
            action = SettingsSearchAction.Launch { ctx ->
                ctx.startActivity(android.content.Intent(ctx, MiuixA11yRuleManagerActivity::class.java))
            }
        ),
        SettingsSearchItem(
            title = "日志",
            path = "高级与诊断",
            keywords = "自动记账日志 调试 log 排查",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.AutoTrackLog)
        ),

        // 关于
        SettingsSearchItem(
            title = "版本更新",
            path = "关于",
            keywords = "版本 更新 亮点 更新日志 自动检测 新版本 update release",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.ReleaseHighlights)
        ),
        SettingsSearchItem(
            title = "关于",
            path = "关于",
            keywords = "版本 更新 开源 协议 隐私政策",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.About)
        ),
        SettingsSearchItem(
            title = "用户须知",
            path = "关于",
            keywords = "条款 说明 notice",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.UserNotice)
        ),
        SettingsSearchItem(
            title = "隐私政策",
            path = "关于",
            keywords = "隐私 数据安全 privacy",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.PrivacyPolicy)
        ),
        SettingsSearchItem(
            title = "开源许可",
            path = "关于",
            keywords = "license 开源 第三方库",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.OpenSourceLicense)
        )
    )

    fun search(query: String): List<SettingsSearchItem> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return emptyList()
        return items.filter { item ->
            item.title.lowercase().contains(q) ||
                item.path.lowercase().contains(q) ||
                item.keywords.lowercase().contains(q)
        }
    }
}

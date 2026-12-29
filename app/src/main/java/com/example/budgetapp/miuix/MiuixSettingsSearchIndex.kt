package com.example.budgetapp.miuix

import com.example.budgetapp.pack.FeaturePackManager

sealed class SettingsSearchAction {
    data class Route(val route: MiuixSettingsRoute) : SettingsSearchAction()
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
            keywords = "暗色 深色 浅色 配色 颜色 莫奈 壁纸 theme dark color os4 cmf 深浅色 配色来源 顶栏样式 调色板 种子色 液态玻璃 动态边缘高光",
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
            title = "顶栏图标",
            path = "外观与交互",
            keywords = "顶栏 图标 按钮 自定义 显示 隐藏 收起 更多 菜单 顺序 排序 上移 下移 拖动 跨板块 移动 板块 底栏 记账 首页 overflow topbar 资产 明细 预算",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.TopBarIcons)
        ),
        SettingsSearchItem(
            title = "振动反馈",
            path = "外观与交互",
            keywords = "震动 触感 haptic 马达 开关 滚动 边界 回弹 边缘 列表",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.HapticSettings)
        ),
        SettingsSearchItem(
            title = "桌面小部件",
            path = "外观与交互",
            keywords = "widget 桌面 今日收支 预算 小组件",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.WidgetPicker)
        ),
        SettingsSearchItem(
            title = "效率工具箱",
            path = "外观与交互",
            keywords = "模板 批量编辑 报销单 财务体检 报告 理财台账 基金 股票 买入 卖出 工具",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.FeatureCenter)
        ),
        SettingsSearchItem(
            title = "快捷按钮设置",
            path = "外观与交互",
            keywords = "快捷 按钮 记一笔 账单详情 ai记账助手 quick",
            action = SettingsSearchAction.ClearSearch
        ),
        SettingsSearchItem(
            title = "一键金额隐私遮罩",
            path = "外观与交互",
            keywords = "隐私 遮罩 金额 隐藏 眼睛 打码 **** mask privacy",
            action = SettingsSearchAction.ClearSearch
        ),
        SettingsSearchItem(
            title = "账单备注单行显示",
            path = "外观与交互",
            keywords = "备注 单行 省略 列表 显示",
            action = SettingsSearchAction.ClearSearch
        ),
        SettingsSearchItem(
            title = "记账加号按钮位置",
            path = "外观与交互",
            keywords = "加号 记账按钮 悬浮按钮 圆钮 底栏 fab 位置 底部 placement",
            action = SettingsSearchAction.ClearSearch
        ),
        SettingsSearchItem(
            title = "记账模板",
            path = "外观与交互 › 效率工具箱",
            keywords = "模板 快速记账 预设 分类 账户 标签 金额 template",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.EntryTemplateManager)
        ),
        SettingsSearchItem(
            title = "批量编辑账单",
            path = "外观与交互 › 效率工具箱",
            keywords = "批量 多选 批量修改 改分类 改标签 改备注 批量删除 撤销",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.BatchEdit)
        ),
        SettingsSearchItem(
            title = "报销单",
            path = "外观与交互 › 效率工具箱",
            keywords = "报销 垫付 归集 分摊 到账 撤销 报销单归集",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.ReimbursementClaims)
        ),
        SettingsSearchItem(
            title = "财务体检报告",
            path = "外观与交互 › 效率工具箱",
            keywords = "月报 年报 月度 年度 储蓄率 消费结构 消费习惯 报告 report",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.FinancialReport)
        ),
        SettingsSearchItem(
            title = "关联与对账",
            path = "记账与资产",
            keywords = "报销 退款 待报销 已抵扣 冲抵 净额 对账 报销与退款",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.ReimburseRefund)
        ),
        SettingsSearchItem(
            title = "付款人角色管理",
            path = "记账与资产",
            keywords = "付款人 角色 本人 配偶 父母 子女 朋友 同事 改名 排序 删除保护",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.PayerRoles)
        ),
        SettingsSearchItem(
            title = "常用转账组合",
            path = "记账与资产",
            keywords = "转账 互转 手续费 费率 组合 常用 卡片 用途 预设",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.TransferPresets)
        ),
        SettingsSearchItem(
            title = "净资产趋势",
            path = "外观与交互 › 效率工具箱",
            keywords = "资产走势 资产趋势 快照 净资产 负债 趋势图 trend",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.AssetTrend)
        ),
        SettingsSearchItem(
            title = "理财台账",
            path = "外观与交互 › 效率工具箱",
            keywords = "基金 股票 买入 卖出 浮盈 已实现盈亏 持仓 移动加权成本 投资 investment",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.Investment)
        ),
        SettingsSearchItem(
            title = "存钱计划",
            path = "外观与交互 › 效率工具箱",
            keywords = "365天 52周 存单法 攒钱 储蓄 目标 存钱 计划 saving",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.SavingPlan)
        ),
        SettingsSearchItem(
            title = "预算对比与年度视图",
            path = "外观与交互 › 效率工具箱",
            keywords = "年度预算 预算对比 月度对比 上月 沿用上月预算 年度视图 汇总 overview",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.BudgetOverview)
        ),
        SettingsSearchItem(
            title = "信用卡免息期速查",
            path = "外观与交互 › 效率工具箱",
            keywords = "免息 免息期 账单日 还款日 免息天数 信用卡 速查 interest free",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.InterestFree)
        ),

        // 记账管理（常藏在较深入口）
        SettingsSearchItem(
            title = "分类设置",
            path = "记账管理",
            keywords = "支出分类 收入分类 二级分类 分类管理 图标 分类预设 预设分类 启用二级分类 详细分类 自定义分类 分类图标",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.CategorySettings)
        ),
        SettingsSearchItem(
            title = "预算管理",
            path = "记账管理",
            keywords = "月预算 分类预算 超支 结转 budget 启用预算模块 详细预算 日历预算底色 预算卡片",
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
            title = "多账本",
            path = "记账管理",
            keywords = "多账本 开关 切换账本 长按 记账 账本",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.RecordManagement)
        ),
        SettingsSearchItem(
            title = "账本管理",
            path = "记账管理",
            keywords = "多账本 账本 切换账本 新建账本 归档 账本列表 AA 多人记账 ledger 场景模板 旅行模板 装修模板 宝宝模板 生意模板 人情模板",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.LedgerManager)
        ),
        SettingsSearchItem(
            title = "账本内容隔离",
            path = "记账管理",
            keywords = "账本隔离 隐藏分类 隐藏标签 隐藏商户 仅当前账本隐藏 全账本删除 分类隔离 标签隔离 商户隔离 多账本",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.LedgerIsolation)
        ),
        SettingsSearchItem(
            title = "AA 同步服务器",
            path = "记账管理",
            keywords = "AA 多人 同步 服务器 地址 建房 口令 cloudflare worker 多人记账",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.RecordManagement)
        ),
        SettingsSearchItem(
            title = "资产分类设置",
            path = "记账管理",
            keywords = "账户 资产类型 银行卡 现金 信用卡 负债 开启资产分类 资产分类 分类 添加分类",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.AssetCategorySettings)
        ),
        SettingsSearchItem(
            title = "资产设置",
            path = "记账管理 › 资产设置",
            keywords = "自动资产 自动资产识别 自动资产关联 关联规则 来源应用 目标账户 默认资产账户 默认资产 总资产显示所有类型 每日活期计息 利息 账户识别 支付方式 支付宝 微信 银行卡 尾号",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.AutoAsset)
        ),
        SettingsSearchItem(
            title = "按分类记忆关联资产",
            path = "记账管理 › 资产设置",
            keywords = "类别 分类 自动绑定 绑定资产 绑定账户 资产账户 记住 上次账户 上次使用 记一笔 自动带出 记忆 开关",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.AutoAsset)
        ),
        SettingsSearchItem(
            title = "关联资产记忆",
            path = "记账管理 › 资产设置",
            keywords = "按分类记忆 记住的上次账户 分类账户记忆 查看 删除 清理 移除 记忆列表",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.QuickAssetMemory)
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
            title = "管理统计板块",
            path = "记账管理",
            keywords = "统计模块设置 统计模块显示 统计页 统计模块 板块 卡片 显示 隐藏 排序 报表",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.StatsSections)
        ),
        SettingsSearchItem(
            title = "货币单位设置",
            path = "记账与分类",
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
            keywords = "大模型 api key openai deepseek gemini 模型 mobiinfer 本地模型 端侧 ollama lmstudio 启用 AI 记账 截图自动保存 照片备注 对话历史 预设问题 允许模型思考 展示思考过程 快速填充预设",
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
            action = SettingsSearchAction.Route(MiuixSettingsRoute.AiFeatureCenter)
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
            keywords = "教程 帮助 配置指南 使用指南 AI 记账使用指南 指南 apikey",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.AiGuide)
        ),
        SettingsSearchItem(
            title = "AI 识别提示词编辑",
            path = "记账与 AI › AI 记账配置",
            keywords = "提示词 prompt 编辑器 自定义 导入 导出 恢复默认 清空",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.AiPromptEditor)
        ),
        SettingsSearchItem(
            title = "记账助手设置",
            path = "记账与 AI",
            keywords = "无障碍 识别 截图 通道 支付宝 微信 美团 京东 短信 剪贴板 剪贴板短信 复制短信 自动识别 小爱 自动记账 无障碍自动记账 银行短信自动记账 复制短信自动识别 短信核对方式 显示资产模块 显示明细模块 本地向量智能分类 向量学习 离线识别组件 小爱 AI 记账劫持 接管小爱 三指上滑 澎湃 AI 系统识图 Shizuku 保活 收支关键字管理 系统无障碍服务设置 支付通知监听授权 系统悬浮窗权限设置",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.AssistantManager)
        ),
        SettingsSearchItem(
            title = "分类规则",
            path = "记账与 AI › 记账助手设置",
            keywords = "自动标签 自动归类 关键词 金额区间 自动分类 分类规则 备注关键词",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.AutoTagSettings)
        ),
        SettingsSearchItem(
            title = "向量学习与样本管理",
            path = "记账与 AI › 记账助手设置",
            keywords = "本地智能分类学习 本地向量智能分类 向量 向量库 模型 样本 学习 训练 BGE 离线语义",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.VectorLearning)
        ),
        SettingsSearchItem(
            title = "离线识别组件",
            path = "记账与 AI › 记账助手设置",
            keywords = "OCR 向量模型 组件 离线包 下载 更新 导入 组件管理",
            action = SettingsSearchAction.Route(
                MiuixSettingsRoute.FeaturePack(FeaturePackManager.Pack.VECTOR.id, false)
            )
        ),
        SettingsSearchItem(
            title = "短信记账",
            path = "记账与 AI › 记账助手设置",
            keywords = "银行短信自动记账 复制短信自动识别 剪贴板 剪贴板短信 复制短信 动账短信 短信 核对方式 通知栏 弹出式 实况 弹窗",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.AssistantManager)
        ),
        SettingsSearchItem(
            title = "小爱 AI 记账劫持",
            path = "记账与 AI › 记账助手设置",
            keywords = "澎湃 OS 小爱 劫持 LSPosed 接管 三指上滑 系统框架 钱包 未触发 内置 AI",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.AssistantManager)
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
            keywords = "提醒 通知 超级岛 小米超级岛 island 提醒样式 弹出悬浮通知 悬浮通知 OPPO ColorOS 流体云 实况通知",
            action = SettingsSearchAction.ClearSearch
        ),
        SettingsSearchItem(
            title = "自动记账",
            path = "记账与 AI",
            keywords = "无障碍 监听 支付 自动入账 autotrack 附加功能 早中晚餐 自动定位 自动关联账户 自动记忆类别 自动截图账单 无感 AI 兜底 无感记账 AI 识屏 疑似重复账单提示 疑似退款原单 退款原单 退款抵扣 退款关联 退款提示 自动添加标签 大额消费强制确认 静默入账轻提示 去除备注单号 低置信度弹窗确认 自动静默入账 银行短信 剪贴板 剪贴板短信 复制短信 复制短信自动识别 短信记账 通知栏 弹出式通知 实况通知 超级岛 流体云 弹窗核对 短信核对方式",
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
            title = "导入批次管理",
            path = "数据与安全 › 数据备份与恢复",
            keywords = "导入批次 撤销导入 整批撤销 导入记录 回滚",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.BackupRestore)
        ),
        SettingsSearchItem(
            title = "银行流水导入 (PDF)",
            path = "数据与安全 › 数据备份与恢复",
            keywords = "pdf 银行流水 账单导入 流水 解析",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.BackupRestore)
        ),
        SettingsSearchItem(
            title = "通用智能导入",
            path = "数据与安全 › 数据备份与恢复",
            keywords = "csv excel json zip 智能导入 模板 导出模板 导入账单",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.BackupRestore)
        ),
        SettingsSearchItem(
            title = "纯本地模式",
            path = "数据与安全",
            keywords = "纯本地 离线 断网 零联网 本地模式 隐私 local offline",
            action = SettingsSearchAction.ClearSearch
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
            action = SettingsSearchAction.Route(MiuixSettingsRoute.DuplicateCleanup)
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
        SettingsSearchItem(
            title = "后台隐私遮罩",
            path = "数据与安全",
            keywords = "应用锁 后台 隐私 遮罩 模糊 毛玻璃 最近任务 截屏",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.SecuritySettings)
        ),

        // 高级与诊断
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
            keywords = "mcp 本地服务 127.0.0.1 ai 客户端 启用本地 mcp 允许 ai 修改账单 写入 增删改 账单",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.McpSettings)
        ),
        SettingsSearchItem(
            title = "允许 AI 修改账单",
            path = "高级与诊断 › MCP 服务",
            keywords = "mcp 写入 修改 删除 新增 账单 授权 权限 ai 客户端",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.McpSettings)
        ),
        SettingsSearchItem(
            title = "无障碍规则集",
            path = "自动记账",
            keywords = "自定义规则 规则集 无障碍 导入 导出 a11y 抓包 快照",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.A11yRuleManager)
        ),
        SettingsSearchItem(
            title = "日志",
            path = "高级与诊断",
            keywords = "自动记账日志 调试 log 排查 应用运行日志 无障碍文本抓取 按模块筛选 按应用筛选",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.AutoTrackLog)
        ),

        // 关于
        SettingsSearchItem(
            title = "版本更新",
            path = "关于",
            keywords = "版本 更新 亮点 更新日志 自动检测 检查更新 新版本 update release",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.ReleaseHighlights)
        ),
        SettingsSearchItem(
            title = "关于",
            path = "关于",
            keywords = "版本 更新 开源 协议 隐私政策",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.About)
        ),
        SettingsSearchItem(
            title = "新手引导",
            path = "关于",
            keywords = "功能指南 引导 教程 手势 onboarding",
            action = SettingsSearchAction.Route(MiuixSettingsRoute.About)
        ),
        SettingsSearchItem(
            title = "GitHub 开源地址",
            path = "关于",
            keywords = "github 开源 仓库 源码 地址 booka",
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
        val localOnly = com.example.budgetapp.util.LocalOnlyModeManager.isLocalOnly
        return items.filter { item ->
            if (localOnly && (item.title == "WebDAV 云端备份" || item.title == "AI 记账配置" || item.title == "AI 能力中心" || item.title == "模型预设管理")) {
                return@filter false
            }
            item.title.lowercase().contains(q) ||
                item.path.lowercase().contains(q) ||
                item.keywords.lowercase().contains(q)
        }
    }
}

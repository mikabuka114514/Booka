# 领域业务、数据库与导入导出细则

> 拆分自仓库根目录 [AGENTS.md](../../AGENTS.md)，保留全文无损约定；修改数据库、交易/资产/预算/报销/理财/导入导出/批量操作/AI Base URL 时请先阅读本文档。

### 模板、存钱计划、资产快照与批量操作约定
- 新表自数据库 v39 起：`entry_templates`、`asset_snapshots`、`saving_plans`、`saving_plan_entries`；升级必须保留历史数据。
- 模板只预填并走普通记账确认，不自动入账；`EntryTemplateManager` 使用时间戳作为内部 `note`，避免触发旧版按备注匹配负债/借出账户的副作用。
- 存钱计划的真实转账只能走 `SavingPlanManager` 的事务路径：资产双边更新、生成 `type=2` 交易、写存取明细与计划状态必须同事务；只记进度时不得改资产。
- 资产快照按 `(accountId, snapshotDay)` 唯一，只记录真实采样；历史日不因后续调账而重写，多币种不混算。
- 批量编辑只允许安全文本/标记字段；批量删除必须经过 `BulkTransactionManager` 白名单并在同一事务回退资产，复杂账单跳过，禁止直接循环调用不更新余额的 `deleteTransaction`。
- 数据库 v40 的报销单（`reimbursement_claims/items/payouts/allocations`）只聚合已经存在于 `Transaction.reimbursedAmount` 的报销；整单到账及撤销必须走 `ReimbursementClaimManager` 单事务 FIFO 路径，不能重复记收入或重复加资产。已有账单的报销单禁止改币种；存在整单分摊的账单禁止直接移出。
- 数据库 v41 新增导入批次表 `import_batches/import_batch_items`；v42 为 `transactions` 增加独立统计排除位 `excludeFromStats`（默认 0）；v50 新增理财买卖台账 `investment_trades`（只新建表，不动既有数据）。新增迁移必须保留旧数据，导出架构到 `app/schemas/`。
- 理财买卖台账唯一入口 `InvestmentTradeManager`：台账插入/删除、移动加权成本（`InvestmentCostEngine`）、`investmentHoldingJson` 与账户金额回写必须在同一事务；卖出不得超过持仓；账户删除时一并清理台账。台账只影响该理财账户自身，不联动其他账户余额。
- 退款与原单只做「候选提示 + 手动抵扣」：候选匹配集中在 `refund/RefundMatchEngine`（近 90 天、剩余可抵扣金额容差 5%、商户相似度 + 时间权重，低于 45 分不提示），匹配结果不得自动入账；抵扣统一走 `FinanceViewModel.offsetRefundToOriginal`，只写原单 `reimbursedAmount/reimburseStatus`，**绝不再动资产余额**（退款流水入账时已同步过），并把 type=1 的退款收入置为 `excludeFromStats` 防止双重计提。提示开关 `key_auto_track_refund_match_hint`（默认开启）位于「自动记账 → 确认与入账」，关闭后账单详情与确认窗均不查询候选；搜索关键词挂在自动记账条目，账本场景模板关键词挂在账本管理条目。
- 导入预演只在解析阶段展示、不写库；确认后必须通过 `BackupManager.importBackupDataToDb(context, data, deduplicate, sourceInfo)` 在同一事务内写账单与批次。按批次撤销走 `ImportBatchManager.undoBatchSync`：只删除指纹未变化且通过 `BulkDeletePolicy` 等关联校验的账单；导入路径不改账户余额，撤销也不得反向加减资产。覆盖式恢复（WebDAV 整库覆盖/同步）必须清空导入批次。
- `excludeFromStats`（不计收支统计）与 `excludeFromBudget`（不计预算）必须独立：统计查询/循环与报表排除前者，`BudgetMath`、`MonthlyBudget` 与 `TodayBudgetWidget` 的预算查询只看后者；两者都不影响资产余额。复制交易、分期生成、撤销恢复和导入指纹都要保留这两个字段。
- 预算对比/年度视图的预算读取统一走 `MonthlyBudget.resolve`，实际支出口径走 `BudgetMath.spentInMonth`；沿用上月预算只写所选月份独立预算（仅总额模式），设为默认月预算只写 `monthly_budget`，详细分类预算不做按月沿用。
- 信用卡免息期计算统一走 `CreditCardInterestFreeCalculator`，账单日当天按本期账单保守处理；不包含银行宽限期，避免把估算值说成银行承诺。
- 数据库 v51 的 `transactions.originalAmount`（优惠前金额，0=无优惠，实付仍存 `amount`）与 `transactions.reconciled`（已核对徽章，独立字段不影响余额/统计/预算）由 `MIGRATION_50_51` 只加列；优惠三字段联动一律走 `util/DiscountCalculator`（按分四舍五入，优惠前≥优惠后、优惠后>0），优惠与手续费暂不支持同时使用；复制交易/分期合成/导入导出/批量合并必须保留这两个字段。
- 数据库 v52 的 `auto_track_fingerprints.bootCount` 由 `MIGRATION_51_52` 只加列（默认 -1，表示旧行按墙钟回退比较），用于避免设备重启 `elapsedRealtime` 归零后把跨重启的过期指纹误判为有效重复记录；新增指纹必须写入当前开机周期计数。
- 转账手续费计算统一走 `util/TransferFeeCalculator`：支持固定金额与万分比费率、等效费率反算；默认手续费从转账金额扣除（转入实到 amount-fee），关闭后另记一笔转出账户 `转账手续费` 支出（`excludeFromBudget=true`）且转入全额到账；带手续费转账走 `FinanceViewModel.transferAssetWithFee` 单事务，常用转账组合统一由 `util/TransferPresetStore` 读写 `app_prefs` 的 `transfer_quick_presets_v1_json`（转账页与设置页「常用转账组合」共用）；设置页开关 `key_transfer_fee_separate_default` 控制手续费默认模式，`key_show_reconciled_badge` 控制已核对徽章显示，手动记查重复用 `TransactionDedupEngine` 的 `dedup_protection_enabled`。
- 统计页「总账单」与历年对比/多维排行只在 `StatsAggregator` 聚合（排除 `excludeFromStats` 与资产互转）；历年对比弹窗数据按需后台查询，不常驻订阅全量账单。
- 批量操作：`reconciled` 批量标记走 `ReconcileMarkerManager.setReconciled`；批量迁移账本走 `BulkTransactionManager.migrateLedger`（仅改 `ledgerId`、不改资产、跳过未结算）；多选导出走 `BatchTransactionExporter`（合并 Excel/逐笔 Excel/长图小票）。疑似重复提示 SQL 与 `SemanticDuplicateMatcher` 需同时匹配 `amount` 与 `originalAmount`，提示窗口为交易时间前后 2 分钟，仅提示不改自动保存事务。
- AI 配置 Base URL 统一经 `AiAccountingClient.resolveUrlWithBase`：仅填域名时按服务商官方路径补齐（智谱 `/api/paas/v4`、百炼 `/compatible-mode/v1`、千帆 `/v2`、方舟 `/api/v3`、Gemini `/v1beta/openai`、OpenRouter `/api/v1`），剥离误填的 `/responses`；400/422 参数降级由能力缓存（`temperature`/`max_completion_tokens`/思考字段/`response_format`）自动重试；视觉模型不支持图片时按域名推荐视觉模型。

### 数据库规范
- 所有实体类使用 Room 注解
- DAO 接口返回 LiveData 用于 UI 观察
- 数据库版本变更需要提供迁移策略
- 数据库 v49 仅精简经 5 万行 `EXPLAIN QUERY PLAN` 验证冗余的单列索引（`ledgerId`/`isSettled`/`type`），保留单列 `date` 与各组合索引，`MIGRATION_48_49` 只做 `DROP INDEX IF EXISTS` 不动任何表数据；App 对降级有 `fallbackToDestructiveMigrationOnDowngrade`，发版提醒勿降级安装旧包。`getTotalAmountByTypeLive` 与 `getTotalAmountByTypeSync` 统一包含 `includeInTotal = 1` 账本过滤（供保活通知与小组件同口径）；明细普通浏览（`assetName == null`）走 `getFilteredTransactionsByLedgerNoJoin` 不 `LEFT JOIN` 资产表（避免资产余额变动连带重查账单）。
- P2 性能契约：`SettingsActivity` 不常驻订阅全表账单（导出 Excel 按需后台查 `getAllTransactionsOrderByDateDescSync`）；报销单页只订阅 `type=0` 支出（`getExpenseTransactionsLive`）；预算历史用 `getExpenseDayAmountsLive` + `BudgetDailyExpenseMath` 日预聚合，禁止恢复 O(天数×N) 全表双重循环；明细页按行 `LazyListScope.items` 懒加载并使用同款 `squircleSurface` 与 `surfaceContainer` 保持圆角/间距等价；统计页上一期与当前期共用 `getSettledTransactionsByRangeLive`；首页月历预取窗口为 `anchorMonth` ±2 月网格，`LaunchedEffect(month)` 更新锚点，月视图日常记账不清年视图缓存。
- 导入/调度/日志/小组件约定：导入查重走 `TransactionImportDedup` 紧凑散字段索引与 `buildBatched`（游标分页 2000 条/批，不驻留全量 `Transaction` 实体）；资产规则批量恢复必须走 `AutoAssetManager.addRulesBatch`（单次 `apply`）。周期 Worker 首次迁移后统一 `ExistingPeriodicWorkPolicy.KEEP` 并按启用规则/待激活账单存在性门控（规则增删启停后调 `MyApplication.refreshRecurringTransactionWorker`），周期激活事务前先只读预查为空直接返回；计息闹钟仅在进程内幂等去重（重启进程后必须重设防丢闹钟）。`AutoTrackLogManager` 落盘统一走 `AtomicLogFileWriter`（临时文件 fsync 后原子替换、内容未变跳过写盘，严禁先删后改名），主扫描不做 `loadLogsIfNeeded` 同步读盘，脱敏在 `addEntryInternal` 对整条日志统一执行一次 `LogRedactor.redact`。桌面小组件刷新统一走 `WidgetUpdateCoordinator`（`WidgetUtils.updateAllWidgets` 委托它：300ms 防抖合并、覆盖全部 18 个组件、无实例零 SQL、Summary/Budget 快照共享），`widget_info` 的 `updatePeriodMillis` 与 Provider/布局/PendingIntent 不得改动。

## 发布包与系统页面往返约定

- 项目已移除 Apache POI（`poi-ooxml`）：`.xlsx` 读/写由零依赖的 `util/SimpleExcelReader.java`（`ZipInputStream` + `SAXParser`，兼容 JVM 单测）与 `util/SimpleXlsxWriter.java` 处理，`.xls` 由轻量 `net.sourceforge.jexcelapi:jxl:2.6.12`（排除 `log4j`）读取。无需再保留 log4j / commons-compress / xmlbeans 反射 keep 规则。
- 账单导入解析必须在后台线程执行，并在 `catch (Throwable)` 里带上异常类型提示；大批量 Excel 解析放主线程会卡死设置页。
- `SettingsActivity` 发起系统文件选择器前会 `PickerGuard.begin()`：`background_hide_recents_enabled` 开启时 `KeepAliveController` 会在应用退到后台 260ms 后 `finishAndRemoveTask()`，正在返回的 `ActivityResult` 会被一起吞掉，表现为「选完文件什么都没发生」。新增使用 `registerForActivityResult` 的页面时同样要在发起前置位，否则该页面的选择结果也会丢。
- 账单导入的交易单号只作为文件内去重键，**不写进 `remark`**；`RemarkText.stripOrderNo` 负责在展示层剥掉历史数据里的「单号 xxx」，文件导入去重统一由 `util/TransactionImportDedup.java` 的 `TransactionImportDedup.Index` 承担（`BackupManager` 与 `ui/SettingsActivity` 均使用该索引，`Index` 内部已用 `RemarkText.stripOrderNo` 剥离单号后比较，保证新旧备注等价、重复导入仍能拦住）；旧的 `isDuplicateTransaction` 方法已移除。

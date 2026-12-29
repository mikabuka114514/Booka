# Budget App - Android 预算管理应用

## 项目概述

这是一个 Android 原生预算管理应用，使用 Java 开发，帮助用户跟踪收支、管理资产账户、设置预算目标。

## 技术栈

- **语言**: Java
- **平台**: Android (原生应用)
- **数据库**: Room (SQLite)
- **架构**: MVVM (ViewModel + LiveData)
- **构建工具**: Gradle

## 核心功能模块

1. **交易记录** (Transaction)
   - 收入/支出记录
   - 分类管理
   - 关键词自动识别
   - 照片备份

2. **资产账户** (Asset Account)
   - 多账户管理
   - 自动资产跟踪
   - 账户余额计算

3. **预算管理** (Budget)
   - 预算设置
   - 预算历史
   - 超支提醒

4. **目标管理** (Goal)
   - 储蓄目标
   - 进度跟踪

5. **自动续费** (Auto Renewal)
   - 订阅管理
   - 续费提醒

6. **数据备份** (Backup)
   - WebDAV 云端备份
   - 自动同步功能
   - 本地导出/导入 (ZIP, CSV)
   - 第三方记账应用数据导入 (一木记账、蜜蜂记账)

## 项目结构

```
app/app/src/main/java/com/example/budgetapp/
├── database/           # 数据库实体和 DAO
│   ├── AppDatabase.java
│   ├── Transaction.java
│   ├── TransactionDao.java
│   ├── AssetAccount.java
│   ├── AssetAccountDao.java
│   ├── Goal.java
│   └── GoalDao.java
├── ui/                 # UI 界面
│   ├── MainActivity.java
│   ├── RecordFragment.java
│   ├── DetailsFragment.java
│   ├── BudgetFragment.java
│   ├── AssetsFragment.java
│   └── StatsFragment.java
├── viewmodel/          # ViewModel 层
│   └── FinanceViewModel.java
├── util/               # 工具类
│   ├── CategoryManager.java
│   ├── KeywordManager.java
│   ├── CurrencyUtils.java
│   └── AutoAssetManager.java
├── service/            # 后台服务
│   └── QuickAddTileService.java
├── entrytemplate/      # 记账模板校验与记录转换
├── savingplan/         # 存钱计划规则计算、事务管理与存取
├── assets/             # 资产每日真实快照与净资产口径
├── batch/              # 交易批量编辑、安全删除与撤销
├── BackupManager.java  # 备份管理
└── MyApplication.java  # Application 类
```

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
- 转账手续费计算统一走 `util/TransferFeeCalculator`：支持固定金额与万分比费率、等效费率反算；默认手续费从转账金额扣除（转入实到 amount-fee），关闭后另记一笔转出账户 `转账手续费` 支出（`excludeFromBudget=true`）且转入全额到账；带手续费转账走 `FinanceViewModel.transferAssetWithFee` 单事务，常用转账组合统一由 `util/TransferPresetStore` 读写 `app_prefs` 的 `transfer_quick_presets_v1_json`（转账页与设置页「常用转账组合」共用）；设置页开关 `key_transfer_fee_separate_default` 控制手续费默认模式，`key_show_reconciled_badge` 控制已核对徽章显示，手动记查重复用 `TransactionDedupEngine` 的 `dedup_protection_enabled`。
- 统计页「总账单」与历年对比/多维排行只在 `StatsAggregator` 聚合（排除 `excludeFromStats` 与资产互转）；历年对比弹窗数据按需后台查询，不常驻订阅全量账单。
- 批量操作：`reconciled` 批量标记走 `ReconcileMarkerManager.setReconciled`；批量迁移账本走 `BulkTransactionManager.migrateLedger`（仅改 `ledgerId`、不改资产、跳过未结算）；多选导出走 `BatchTransactionExporter`（合并 Excel/逐笔 Excel/长图小票）。疑似重复提示 SQL 与 `SemanticDuplicateMatcher` 需同时匹配 `amount` 与 `originalAmount`，提示窗口为交易时间前后 2 分钟，仅提示不改自动保存事务。
- AI 配置 Base URL 统一经 `AiAccountingClient.resolveUrlWithBase`：仅填域名时按服务商官方路径补齐（智谱 `/api/paas/v4`、百炼 `/compatible-mode/v1`、千帆 `/v2`、方舟 `/api/v3`、Gemini `/v1beta/openai`、OpenRouter `/api/v1`），剥离误填的 `/responses`；400/422 参数降级由能力缓存（`temperature`/`max_completion_tokens`/思考字段/`response_format`）自动重试；视觉模型不支持图片时按域名推荐视觉模型。

### 识别与分类规则约定
- 默认识别规则集中在 `recognition/RecognitionRulePack.java`，只放支付/收款的强结果短语；不要加入“付款方式”“确认付款”等确认页字段。
- 资产账户识别统一走 `recognition/AssetAccountRules.java`：账单「支付方式 / 收付款方式」按 `&` 拆组合支付，剔除红包 / 立减 / 满减 / 券 / 专享等优惠片段后再归一（账户余额、余额 → 支付宝余额；零钱、零钱通 → 微信零钱 / 微信零钱通；花呗分期 → 花呗；银行卡保留卡名与尾号 `(1234)`，不把不同尾号的卡合并）；纯优惠串（如「支付宝打车券」「阿宝专享」）不新建账户；匹配已有资产按「规范名 → 原始名 → 别名 → 银行全称规范化 → 卡号尾号」逐级进行，禁止再用无脑双向 `contains`（「余额」会误配「余额宝」）；旧版导入留下的 `账户余额&...` 等脏账户名不参与匹配；`util/AutoAssetManager.java` 已收敛到同一套规范：用户自定义「包名+关键词」精确规则最高优先（规则列表按原始 StringSet 缓存，内部只读遍历，公开 `getRules` 返回副本防外部增删污染），模糊层改为内存资产快照（`names`/`ids` 同一不可变 holder 原子替换、60s TTL 后台单飞刷新）委托 `AssetAccountRules.findExistingAssetIndex`，禁止改回双向 `contains`；`DecisionEngine.resolveAsset` 保持 `key_enable_auto_asset` 总开关默认关闭时不猜模糊账户的原策略不变，开关开启时顺序为「用户规则（先 `bill.account` 后 `rawText` 保留页面关键词规则）→ `bill.account` 的 `AssetAccountRules` 匹配 → 账户画像 hints → 默认资产」，不再拿整页 `rawText` 做模糊扫账户；**严禁**在 `AutoAssetManager` 或任何无障碍主线程路径重新引入 `CountDownLatch` 同步等待数据库查询。
- `KeywordManager.initDefaults()` 使用带版本的种子；已存在的关键词键（包括用户主动清空后的空集合）不得重新写回默认值。
- OCR 噪声只按整行过滤，不能做无条件 `contains` 删除，避免误删真实商户名；银行简称规范化必须保留已完整名称，并拒绝把无银行上下文的“平安保险”等改成银行。
- 剪贴板短信自动识别（`util/autotrack/ClipboardSmsIntake.java`、`util/autotrack/SmsIntakeDispatcher.java`）：默认关闭（`SmsBillParser.isClipboardIntakeEnabled`），仅在应用回到前台且已解锁时读取一次剪贴板文本（禁止后台轮询/后台读剪贴板），按内容 SHA-256 指纹去重；解析与核对统一走 `SmsIntakeDispatcher` 复用 `SmsBillParser` + `AutoAccountingEngine` 实时确认链路与现有四种短信核对方式，不新增静默入账路径。
- 无感 AI 兜底（`util/autotrack/SeamlessAiFallback.java`，开关 `key_auto_track_seamless_ai_fallback` 默认关闭）：仅在已注册渠道页面「节点为空」或「本地 OCR 兜底失败」时触发，先校验当前页未切换且 `SensitivePageGuard` 为 `CLEAR`，截图交 `AutoAccountingEngine`（`allowAiClassification=true, realtime=true`）并震动提示；未识别出账单必须静默结束，命中后仍 100% 由确认窗确认，绝不静默入账；弹窗前再次 fail-closed 校验当前页。
- 多账本内容隔离（`util/LedgerItemScope.java`）：分类/标签/商户规则支持「仅当前账本隐藏」与「全账本删除」区分；当前处于具体物理账本时新建的分类/标签/商户规则绑定到该账本，其他账本默认不可用（总账本视图显示全部）；隔离配置存 `app_prefs`（`ledger_item_hidden_*` / `ledger_item_origin_*`）随备份恢复，恢复配置前调用 `clearAll` 清理残留；记账选择器使用 `get*ForCurrentLedger`，`AiCategoryRuleManager` 匹配会跳过当前账本不可用的商户规则。
- 账本场景模板（`util/LedgerScenarioTemplates.java`）：新建普通账本可选通用/旅行/装修/宝宝/生意/人情模板，预设分类通过 `CategoryManager.appendScenarioCategories` 追加并把新增项绑定新账本，专属标签经 `TagManager.addTagBoundToLedger` 加入常用词库并绑定新账本。
- 分类兜底在 `recognition/DefaultCategoryRules.java`：用户规则 > 有效向量/明确模型分类 > 内置规则 > 泛化默认。内置规则不得改写收支类型，也不得返回用户当前未启用的分类。
- 无障碍自动记账置信度门控与确认窗契约（`util/autotrack/DecisionEngine.java`、`automation/AutoAccountingEngine.java`）：`Decision` 必须带 `confidence / decisionSource / candidates`；`CONFIDENCE_AUTO_POST = 0.85` 与 `CONFIDENCE_PENDING_REVIEW = 0.60` 仅为置信度分级参考值，金额缺失或方向未知（type=-1）在 `DecisionEngine` 硬条件否决、置信度清零，无障碍无效金额直接跳过不弹窗。**实时自动记账（`req.realtime` 或 `normalizedTransaction.requiresRealtimeConfirmation()`）必须 100% 弹用户确认窗**：`AutoAccountingEngine.processOne` 中无论 `AutoAccountingPolicy` 判定 `AUTO_POST` 还是 `PENDING`，实时链路在只读 `TransactionFingerprintStore.isPersistedDuplicate`（Room 指纹）检查后**不做 SP `reserve`/`release` 空转**，直接返回 `action = "CONFIRM_POPUP"` 及 `confirmItem`（绝不静默落库；仅非实时真正调 `persistTransactionSync` 落库的分支才调 `reserve` 防并发双写），由用户确认/修改/取消后入账；只有显式导入、AI 对话草稿等非实时来源才按 `AutoAccountingPolicy` 非弹窗策略处理，不进入「待确认账单」（`PendingAutoTrackStore` 已于 2026-12-18 下线），实时并发待弹项由内存 `AutoTrackConfirmQueue` + 加密恢复快照 `AutoTrackConfirmRecoveryStore` 管理。
- 敏感页硬中止（`util/autotrack/SensitivePageGuard.java`）：明确命中密码框 / 密码 inputType / 安全键盘或密码控件类名 / 敏感控件 ID / 验证码与支付密码等敏感短语的页面在 `SelectToSpeakService` 分发任何 Parser 前直接中止（普通可编辑文本框如搜索框/备注框不单独视为敏感页）。主扫描与 OCR 复核统一使用分级接口 `analyzeSensitiveNode`（返回 `CLEAR / SENSITIVE / SKIP_RETRY`）：仅 `SENSITIVE` 调用 `PaymentVisitTracker.markEntryPageSeen` 并写敏感页日志；`SKIP_RETRY`（节点属性瞬时读取异常或超过 2500 节点 / 64 层预算）在主扫描本轮 fail-closed 安全跳过、不标入口页冷却，在 OCR 异步复核中同样丢弃本次结果防密码页弹窗（fail-closed），均不写误导性敏感日志；旧方法 `detectSensitiveNode` 保持原非空字符串中止契约向后兼容；无障碍监听范围不在 XML 写死包名，运行期由 `util/autotrack/AutoTrackPackagePolicy.java` 动态判断（默认宽松智能白名单：放行 `ChannelRegistry` 已注册渠道、`com.aliyun.tongyi`、常见银行/金融/支付包名特征、QQ/出行等兜底包、用户自选白名单与启用规则绑定的包，并可通过 `AssistantConfig.isAllowlistModeEnabled()` 切回全部第三方应用），始终排除本应用与系统界面包（`SKIP_SYSTEM_PACKAGES`，含系统界面、选择器与各厂商桌面 Launcher，避免长按桌面快捷菜单被当作页面抓取/写日志）；节点文本与 `AutoTrackLogManager.addLog` 统一经 `LogRedactor` 脱敏（长编号 / 手机号 / 卡号）。
- 渠道 Parser 注册表（`util/autotrack/ParserRegistry.java`、`SelectToSpeakService.buildParserRegistry`）：渠道专属 Parser 统一在 `buildParserRegistry()` 声明式注册，顺序即优先级（支付宝 → 微信 → 拼多多 → 抖音 → 美团 → 京东 → 通义千问 → 云闪付 → 抖省省），不得随意调整；任一 Parser 返回 true 即结束本次扫描；统一规则管道 `tryUnifiedPipeline` 与 `scanAndAnalyze` 仍在注册表之后执行；新增渠道只追加注册项，不在 `scanRunnable` 里堆 if。
- 主扫描共享页面快照（`util/autotrack/PageSnapshot.java`）：`scanRunnable` 在 `SensitivePageGuard.analyzeSensitiveNode(rootNode)` 判定 `CLEAR` 且日志抓取完成后，对 `rootNode` 执行一次 `PageSnapshot.capture` 存入 `activeScanSnapshot` 并在 `finally` 清空、回收 root（密码/敏感页守卫严禁改为在快照之后跑）；已注册渠道 Handler 内部文本遍历（`flattenSnapshotNodes` / `collectVisibleSnapshotLines`）、统一管道 `NodeTextCollector.collectBoth(snapshot)` / `hasReadableText(snapshot)` 与 `findAmountRecursive` 必须复用该快照，不在 Handler 内重新 `flattenNodes(root, ...)` 制造多轮 Binder IPC 与未回收节点列表；快照视图重放算法与 `NodeTextCollector`/`flattenNodesBounded`/`collectVisibleNodeTexts` 原逻辑保持逐项等价（由 `PageSnapshotEquivalenceTest` 约束）。统一管道在提交后台正则 parse 前经 `UnifiedPipelinePrefilter.shouldSubmitParse` 做宽松账单信号预筛（非账单页跳过 parse 交后续规则，不得误杀真账单）；valueLines 首轮解析失败后，只要 rawLines 存在非图标/按钮噪声的有效增量行（不要求含金额/数字，方向词等语义 desc 也算）就用含 contentDescription 的 rawLines 回退重 parse 一次，否则必须记录 `fallbackSkipped` 诊断计数与跳过日志（不得静默跳过）；收支方向词表统一由 `BillVocabulary` 维护（`ParsedBill` 方向兜底、`BankDetailRules.directionFromTypeFields` 与 `UnifiedPipelinePrefilter` 门控共用，解析器与门控不得另写关键词白名单），desc 行方向标记经 `BillVocabulary.directionOfLine` 归一化（兼容 `D:【支出】` 等包裹/前缀）；`finishUnifiedParse` 投递确认前与 `resumeTrailingScanAfterUnifiedPipeline` 续扫前必须经 `isUnifiedResultPageStillCurrent` / 类名校验确认当前前台页未切走且非敏感页。
- 支付访问标识与弹窗去重（`util/autotrack/PaymentVisitTracker.java`、`util/autotrack/ConfirmDedupPolicy.java`、`util/autotrack/PromptSuppressTable.java`）：同一支付流程用进程内 `visitId` 串联（TTL 10 分钟）；仅在明确敏感入口页 `markEntryPageSeen`（3 秒去抖），`visitTag(pkg, now)` 仅作无订单/无时间时的兜底键成分。实时确认弹窗去重统一收敛在 `SelectToSpeakService.openConfirmPopup`：由 `ConfirmDedupPolicy` 生成稳定业务键 `bizKey`（优先订单号/交易号，其次秒级交易时间，再退分钟级时间，最后 `visitTag+金额`；不含 `sourceText.hashCode()`，不使用 `金额|方向` 跨来源粗键拦截；批次项 `batchIndex >= 0` 或 `disableFingerprint` 保留独立身份），队列 `AutoTrackConfirmQueue` 直接以 `bizKey` 为键去重（恢复快照沿用 `key` 字符串存储，无需改快照格式）。展示即把 `bizKey` 写入有界 LRU 32 条的 `PromptSuppressTable` 防原页取消后回弹（强身份 TTL 10 分钟、仅分钟级或无可靠时间的弱身份 TTL 10 秒，避免误吞稍后真实同额交易），SP 仅作进程重启后最后一笔短兜底；`deliverUnifiedBill` 不再维护第二套 `promptSig` 预检。上游防抖：`AutoAccountingEngine` 只在 `processAsync` 入队前 / `process` 执行前按 inflight 在途集合去重并在 `finally` 释放（无固定 30s 时间窗、不用 `raw.hashCode()` 单独判等）；Engine 执行器按快慢物理隔离：`REALTIME_EXECUTOR`（2 线程 / 128 有界队列，只收无图片、有文本、不开首轮 AI 的纯文本实时请求）与 `BACKGROUND_EXECUTOR`（2 线程 / 32 有界队列，收图片 OCR、`allowAiClassification=true`、非实时与 `processDraftsAsync`），均用 `AbortPolicy` **严禁 `CallerRunsPolicy`**，且**最多 4 个待处理带图任务**；队列满拒绝或图片配额满时必须立即释放 `INFLIGHT_REQUESTS` 占位与图片槽位，并在独立轻量回调线程回调 `FAILED`（`reason` 说明繁忙），禁止回主线程跑任务或静默吞掉回调；支付通知监听本地仅按 `sbn.getKey()` 做 2 秒同实例回调合并，不再用 60 秒 `pkg|title|body` 文案键拦截（原 `PendingAutoTrackStore` 已于 2026-12-18 下线）。确认恢复快照 `AutoTrackConfirmRecoveryStore`：调用线程只同步拷贝纯字段 `Snapshot`，Gson/Keystore AES-GCM/SP commit 全部投递后台单线程 `booka-recovery-io` 按「最新状态覆盖合并」落盘（沿用原 SP `snapshot_v1` 键格式）；恢复读取统一走 `loadAsync` 后台解密后回主线程合并（队列按 key 合并，已有新活动草稿时恢复的 activeItem 排入队列末尾而不覆盖），禁止在主线程或 `PENDING_CONFIRM_LOCK` 内同步执行快照加解密或 `load`。
- 自动通道保存事务防重红线（`SelectToSpeakService.persistTransactionSyncInternal`）：账单插入与资产/负债余额更新在同一 `db.runInTransaction` 内完成，事务内**只保留精确指纹幂等门禁**（`TransactionFingerprintStore.isPersistedDuplicate` 命中即抛 `DuplicateFingerprintException` 并回调 `onDuplicate`），**严禁在自动保存事务中调用 `TransactionDedupEngine.tryMergeAutoDuplicateSync` 做 ±N 分钟同额模糊合并**（会把真实同额新消费合并进旧账单并跳过资产变动，导致漏记与余额错账）；`tryMergeAutoDuplicateSync` 已标 `@Deprecated`，同店同额先后两笔真实交易确认后必须各自新增一行并各自同步一次资产。
- 无障碍服务监听范围不在 `accessibility_service_config.xml` 或 `serviceInfo.packageNames` 里写死包名：运行时由 `AutoTrackPackagePolicy` 动态控制（默认宽松智能白名单以降低无关 App 刷新带来的耗电，可随时切回全部第三方应用）；`ChannelRegistry` 负责给已知渠道提供更精准的状态词/字段规则（支持前缀兜底），未注册渠道（如银行 App）以 `channel == null` 走通用银行详情规则与 OCR 兜底；扫描间隔按渠道分层（已注册渠道与 `com.aliyun.tongyi` 保持 80ms/180ms，其余放行包用 200ms/500ms）。
- 用户分类规则治理（`util/CategoryRule.java`、`AiCategoryRuleManager`）：`CategoryRule` 带 `scope`（`SKU > MERCHANT > BRAND > KEYWORD`）、`priority`（默认 0）、`enabled`（默认 true），JSON 缺省向后兼容；`compareForMatch` 按 priority 大 → scope 窄排序；`applyRules` / `findMatchingRule` 必须跳过停用规则；保存规则以 `upsertRule(ctx, keyword, category, sub, type)` 为准（同 type + keyword 忽略大小写更新，新规则默认 `SCOPE_BRAND`）。内部匹配缓存契约：`applyRules` / `findMatchingRule` 复用按原始 `rules` JSON 内容同步判等失效的「预过滤 enabled + `compareForMatch` 预排序」不可变列表（不依赖异步 listener）；缓存列表及其中的 `CategoryRule` 仅供内部只读遍历，返回给外部必须 `new CategoryRule` 或新建列表副本，禁止修改缓存元素字段。分类列表底层 `CategoryManager.getList` 同样以原始 SP 字符串同步比对缓存解析结果并返回 `new ArrayList` 副本。
- 三选一增量学习（`MiuixAutoTrackConfirmScreen.kt`）：用户手动改分类后保存时，若 `memoryKey(type, note)` 非空且非「自定义」，弹「记住这次分类修改？」：仅当前商户 → `MerchantCategoryMemory.remember`；该品牌所有商户 → `AiCategoryRuleManager.upsertRule(brandOf(note), ...)`（`brandOf` 为空不显示该选项）；不记住 → 直接保存。`MerchantCategoryMemory` 的 `lookup` 必须过滤并清理旧数据里的泛化分类（`isUsableCategory` / `DefaultCategoryRules.isGenericCategoryName`）；`remember` 同时按「收支类型 + 父分类」记录最近确认过的二级分类，记忆里的二级分类在当前启用树失效时由 `DecisionEngine` 回退到该父分类最近使用子分类。
- 支付方式原文强记忆（`util/autotrack/PayMethodAccountMemory.java`）：键统一经 `AssetAccountRules.canonicalAssetName` 归一化（组合支付剥离红包/立减/券，无渠道上下文的「余额 / 可用余额 / 默认资产 / 默认账户」不建立记忆）；`DecisionEngine.resolveAsset` 顺序固定为「用户精确规则 → 支付方式强记忆 → AssetAccountRules 快照匹配 → 账户画像 → 默认资产」，且整段受 `AutoAssetManager.isEnabled` 开关控制；`AutoAccountingEngine.resolveAsset` 同样在 AI 草稿资产猜测之前应用用户规则与支付方式记忆；只有确认窗用户实际改选账户（`assetIdInt != state.matchedAssetId`）且存在支付方式原文时才 `remember`，`AutoTrackConfirmItem/AutoTrackConfirmState/AutoTrackConfirmRecoveryStore` 需透传 `payMethodRaw`；设置页「关联资产记忆」页面提供查看/删除入口。
- 付款人/角色记忆（`util/PayerLabelMemory.java`）：开关键 `bookkeeping_remember_last_payer`（`app_prefs`，默认开启），按 `ledgerId` 分别记住最近一次新建保存的 `payerLabel`；`MiuixRecordEditorActivity` 仅在新建账单且账本初始化完成后预填，不覆盖已有输入或编辑既有账单，保存时记录/清空对应账本记忆；开关入口在设置页「记账与资产」卡片。
- 通话中跳过识屏（`util/autotrack/CallStateGuard.java`）：`SelectToSpeakService.onAccessibilityEvent` 与 `scanRunnable` 在 `AudioManager.MODE_IN_COMMUNICATION / MODE_IN_CALL` 或当前 Activity 命中已知语音/视频通话、会议类名时直接 return，不抓节点、不投递确认；不做权限/网络查询。
- 微信 8.0.81+ 对页面节点有保护，读取不到文本时不猜测入账；引导文案在 `MiuixAboutSubPages.kt`「无障碍原理」卡片维护（系统分享识账 → AI 记账助手、确认窗手动补齐、敏感页保护）。
- 支付宝转账方向 OCR 补签统一走 `AlipayTransferOcrRules.applyDirectionSign`：仅对 `type == -1` 的 OCR 结果按强方向短语（支出：扣款/支付成功/付款成功/转出/消费/支出；收入：提现/返现/返利/收款成功/转入/收入）补全方向，同时命中或均未命中时保持未知；不得覆盖解析器已确定的收支类型。
- 语音记账（`miuix/MiuixVoiceBookkeepingActivity.kt`）：`SpeechRecognizer.isRecognitionAvailable()` 为 true 不代表已选中默认服务——HyperOS 上 `Settings.Secure.VOICE_RECOGNITION_SERVICE` 可能为空，直接 `createSpeechRecognizer(context)` 会报 `no selected voice recognition service` 并回调 `ERROR_CLIENT`；必须从 `PackageManager.queryIntentServices(RecognitionService.SERVICE_INTERFACE)` 选出可用组件（默认服务有效则用默认，否则优先系统预装/小爱等常见语音服务）并 `createSpeechRecognizer(context, component)` 显式创建；组件解析与错误文案统一走 `util/SystemSpeechRecognitionHelper`，语音记账弹窗与 AI 记账助手对话内联语音（`ui/AiChatActivity.java`）共用，不得再退回 `candidates.get(0)` 或把系统识别失败一律提示成「未配置音频模型」。销毁时只调 `destroy()`（内部会 cancel），未连接时不要先调 `cancel()` 额外触发一次连接。
- 运行日志噪声（`util/AutoTrackLogManager.java`）：除已有 contentcatcher / QoS 外，还需过滤 HyperOS 进程级噪声（`hiddenapi ... Ldev/dragshare/catcher`、`backgroundBlur prePrepareTree`、`RenderInspector: QueueBuffer time out`、`SKIA: CreateGraphicsPipeline shader cache missed`）与 Compose 已知无害告警（`AccessibilityDelegate: Drawing order is not available...`）。

## 关键约定

### 代码规范
- Java/Kotlin 编译目标：`app/build.gradle.kts` 的 `sourceCompatibility` / `targetCompatibility` 为 `JavaVersion.VERSION_21`、Kotlin `jvmTarget` 为 `JVM_21`；业务代码使用 Java 8+ 常规语法特性与 minSdk（26）可用的 Android/JDK API，避免未启用 desugaring 的高版本专属 API
- 遵循 Android 开发最佳实践
- 数据库操作必须在后台线程执行
- UI 更新必须在主线程

### 数据库规范
- 所有实体类使用 Room 注解
- DAO 接口返回 LiveData 用于 UI 观察
- 数据库版本变更需要提供迁移策略
- 数据库 v49 仅精简经 5 万行 `EXPLAIN QUERY PLAN` 验证冗余的单列索引（`ledgerId`/`isSettled`/`type`），保留单列 `date` 与各组合索引，`MIGRATION_48_49` 只做 `DROP INDEX IF EXISTS` 不动任何表数据；App 对降级有 `fallbackToDestructiveMigrationOnDowngrade`，发版提醒勿降级安装旧包。`getTotalAmountByTypeLive` 与 `getTotalAmountByTypeSync` 统一包含 `includeInTotal = 1` 账本过滤（供保活通知与小组件同口径）；明细普通浏览（`assetName == null`）走 `getFilteredTransactionsByLedgerNoJoin` 不 `LEFT JOIN` 资产表（避免资产余额变动连带重查账单）。
- P2 性能契约：`SettingsActivity` 不常驻订阅全表账单（导出 Excel 按需后台查 `getAllTransactionsOrderByDateDescSync`）；报销单页只订阅 `type=0` 支出（`getExpenseTransactionsLive`）；预算历史用 `getExpenseDayAmountsLive` + `BudgetDailyExpenseMath` 日预聚合，禁止恢复 O(天数×N) 全表双重循环；明细页按行 `LazyListScope.items` 懒加载并使用同款 `squircleSurface` 与 `surfaceContainer` 保持圆角/间距等价；统计页上一期与当前期共用 `getSettledTransactionsByRangeLive`；首页月历预取窗口为 `anchorMonth` ±2 月网格，`LaunchedEffect(month)` 更新锚点，月视图日常记账不清年视图缓存。
- 导入/调度/日志/小组件约定：导入查重走 `TransactionImportDedup` 紧凑散字段索引与 `buildBatched`（游标分页 2000 条/批，不驻留全量 `Transaction` 实体）；资产规则批量恢复必须走 `AutoAssetManager.addRulesBatch`（单次 `apply`）。周期 Worker 首次迁移后统一 `ExistingPeriodicWorkPolicy.KEEP` 并按启用规则/待激活账单存在性门控（规则增删启停后调 `MyApplication.refreshRecurringTransactionWorker`），周期激活事务前先只读预查为空直接返回；计息闹钟仅在进程内幂等去重（重启进程后必须重设防丢闹钟）。`AutoTrackLogManager` 落盘统一走 `AtomicLogFileWriter`（临时文件 fsync 后原子替换、内容未变跳过写盘，严禁先删后改名），主扫描不做 `loadLogsIfNeeded` 同步读盘，脱敏在 `addEntryInternal` 对整条日志统一执行一次 `LogRedactor.redact`。桌面小组件刷新统一走 `WidgetUpdateCoordinator`（`WidgetUtils.updateAllWidgets` 委托它：300ms 防抖合并、覆盖全部 18 个组件、无实例零 SQL、Summary/Budget 快照共享），`widget_info` 的 `updatePeriodMillis` 与 Provider/布局/PendingIntent 不得改动。

### UI 规范
- Fragment 用于主要界面
- Activity 用于独立功能页面
- 使用 Material Design 组件

### Miuix 与自动记账弹窗约定
- 弹窗内次级对话框优先使用 `MiuixDialogHelper`（如 `showTextInputDialog`、`showConfirmDialog`）的 Compose Miuix 实现，不要直接用原生 `AlertDialog.Builder`，以保持明暗主题与玻璃效果一致。
- 悬浮窗（AI 识别气泡、自动记账 Peek 条、悬浮 Toast 等 `TYPE_APPLICATION_OVERLAY` 窗口）不要设置 `FLAG_BLUR_BEHIND` / `setBlurBehindRadius`：HyperOS 等 ROM 会把窗口级背景模糊铺满整块屏幕，导致浮窗一出现整页背景全部被模糊。玻璃质感只用半透明的 `MiuixOs4GlassDrawable` 本体实现。
- 快捷设置磁贴「记一笔」走 `MiuixQuickAddActivity`（全屏官方 `QuickRecordSheet`），不再使用旧 XML 悬浮窗与 `MiuixQuickOverlayController`。
- 支付渠道词（`微信`、`支付宝`、`微信支付`、`零钱`、`零钱通`、`余额宝`、`花呗`、`银行卡`）需通过 `SampleFilter.isExcludedChannelCategory()` 排除，防止向量学习把渠道写入消费分类。

### WebDAV 自动同步规范
- 自动同步开关保存在 SharedPreferences (`webdav_prefs`, key: `webdav_auto_sync`)
- 使用 `BackupManager.triggerAutoUploadIfEnabled(Context)` 触发自动上传（内置 `3s` 防抖、`15s/60s` 失败重试、`webdav_sync_dirty` 前台补传、`.tmp` + `MOVE` 原子替换与 `restoreDepth` / `runWithAutoSyncSuppressed` 恢复期抑制）；不支持 MOVE 的服务端记忆在 `webdav_prefs` 中并直接 PUT 正式文件，MKCOL 已验证目录不重复创建（PUT 409 时补 MKCOL 重试一次）
- WebDAV 上传与导出统一由 `util/WebDavUploadExecutor.java` 执行：Gson 流式写入 64KB 缓冲的本地临时 zip（`cacheDir/webdav_tmp/upload_*.zip`，JSON 字符串与原 `gson.toJson(data)` 逐字节一致，禁止改回内存 `byte[]` 打包或删减导出字段），OkHttp 基于 `File` 的 `RequestBody` 上传并共用同一个 `OkHttpClient`（MKCOL/PUT/MOVE/DELETE 不混用 `HttpURLConnection`）；`15s/60s` 重试若 `DATA_DIRTY_GENERATION` 未变（无新数据变更）直接复用上次未传成功的临时 zip，上传成功或重试耗尽立即删除，超 24h 孤儿临时 zip 在上传前自动清理；`populateV9Data` 的存钱明细通过 `SavingPlanDao.getAllEntriesSync()` 单次查询后按 planId 分组拼接（不得改回逐计划 N+1 查询）
- 自动上传在后台线程执行，不阻塞主线程
- 上传成功后自动保存备份时间戳 (`webdav_last_backup_time`)
- 上传失败静默处理，不打扰用户

#### 自动同步触发点
所有数据变更操作都已集成自动同步触发器：

**FinanceViewModel.java** (通过 ViewModel 的记账操作):
- `addTransaction()` - 普通手动记账
- `addTransactionWithAssetSync()` - AI 记账和带资产同步的记账
- `deleteTransaction()` - 删除交易
- `updateTransaction()` - 更新交易
- `updateTransactionWithAssetSync()` - 同步更新交易和资产
- `revokeTransaction()` - 撤回交易
- `addAsset()` / `updateAsset()` / `deleteAsset()` - 资产管理
- `insertGoal()` / `updateGoal()` / `deleteGoal()` / `setPriorityGoal()` - 目标管理
- `processAutoRenewal()` - 自动续费处理
- `transferAsset()` - 资产转移

**SelectToSpeakService.java** (无障碍自动记账):
- `saveToDatabase()` - 无障碍服务监听通知自动记账

**QuickAddTileService.java** (控制中心磁贴记账):
- 点击拉起 `MiuixQuickAddActivity`（全屏 Miuix 记一笔），入账由 `FinanceViewModel` 触发自动同步

**CategoryManager.java** (分类设置变更):
- `saveExpenseCategories()` / `saveIncomeCategories()` - 保存分类
- `saveSubCategories()` - 保存二级分类
- `setSubCategoryEnabled()` / `setDetailedCategoryEnabled()` - 分类开关

#### 实现细节
```java
// 在所有数据变更操作后调用
com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(context);
```

该方法会：
1. 检查自动同步开关是否启用
2. 验证 WebDAV 配置是否完整
3. 在后台线程执行上传
4. 成功后保存备份时间戳
5. 失败时静默记录日志

## 发布包与系统页面往返约定

- 项目已移除 Apache POI（`poi-ooxml`）：`.xlsx` 读/写由零依赖的 `util/SimpleExcelReader.java`（`ZipInputStream` + `SAXParser`，兼容 JVM 单测）与 `util/SimpleXlsxWriter.java` 处理，`.xls` 由轻量 `net.sourceforge.jexcelapi:jxl:2.6.12`（排除 `log4j`）读取。无需再保留 log4j / commons-compress / xmlbeans 反射 keep 规则。
- 账单导入解析必须在后台线程执行，并在 `catch (Throwable)` 里带上异常类型提示；大批量 Excel 解析放主线程会卡死设置页。
- `SettingsActivity` 发起系统文件选择器前会 `PickerGuard.begin()`：`background_hide_recents_enabled` 开启时 `KeepAliveController` 会在应用退到后台 260ms 后 `finishAndRemoveTask()`，正在返回的 `ActivityResult` 会被一起吞掉，表现为「选完文件什么都没发生」。新增使用 `registerForActivityResult` 的页面时同样要在发起前置位，否则该页面的选择结果也会丢。
- 账单导入的交易单号只作为文件内去重键，**不写进 `remark`**；`RemarkText.stripOrderNo` 负责在展示层剥掉历史数据里的「单号 xxx」，文件导入去重统一由 `util/TransactionImportDedup.java` 的 `TransactionImportDedup.Index` 承担（`BackupManager` 与 `ui/SettingsActivity` 均使用该索引，`Index` 内部已用 `RemarkText.stripOrderNo` 剥离单号后比较，保证新旧备注等价、重复导入仍能拦住）；旧的 `isDuplicateTransaction` 方法已移除。

## 开发流程

1. **需求分析**: 明确功能需求和验收标准
2. **设计方案**: 确定技术方案和实现路径
3. **编码实现**: 按照规范编写代码
4. **测试验证**: 功能测试和问题修复
5. **代码提交**: 提交代码并更新文档

> 不主动向上游仓库发起 PR，由开发者定期批量提交；本地 `build.cmd` 与 `gradle.properties` 不纳入 git 提交。
> 提交 commit 信息直接写中文（例如 `feat(自动记账): 确认弹窗新增疑似重复账单提示`）。

## 构建和运行

```bash
# 构建项目
gradlew build

# 安装到设备
gradlew installDebug

# 清理构建
gradlew clean
```

### 本机构建与正式签名约定
- 本机默认 `PATH` JDK 不是 JDK 21，直接运行 `.\gradlew` 会报 `无效的源发行版：21`。**统一使用 `.\build.cmd`**（内部已设置 `JAVA_HOME=D:\AndroidToolchain\jdk21` 与 `ANDROID_HOME=D:\Android\sdk`）：
  - Debug 构建：`.\build.cmd`（等价 `:app:assembleDebug`）
  - 正式签名 Release 构建：`.\build.cmd :app:assembleRelease`（产物在 `app/build/outputs/apk/release/`）
  - 单元测试：`.\build.cmd :app:testDebugUnitTest --tests "<类全名>"`
- 在受限沙箱环境下访问 `D:\DevCache\gradle` 可能报拒绝访问；需要时使用 `BypassSandbox: true` 运行 Gradle。
- 正式签名配置文件 `keystore.properties` 与 `booka-release.jks`（alias: `booka`）已在 `.gitignore` 中忽略：**禁止提交到 git，禁止在日志或回复中打印/保存密码**。
- 版本亮点 `app/src/main/assets/release_highlights.json`：发布工作流在打包前自动执行 `.github/scripts/sync_release_highlights.py <tag> release_notes.md` 补齐当前版本条目（已有手写条目优先保留），并在同步 README/官网时一并提交回仓库；本地想提前生成条目可在仓库根目录运行 `python .github/scripts/sync_release_highlights.py v4.2.4 [release_notes.md]`。`ReleaseHighlightsTest` 会校验内置文件包含当前 `versionName`。

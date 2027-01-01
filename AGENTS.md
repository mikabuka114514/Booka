# Budget App（Booka） - Android 预算管理应用

## 项目概述与技术栈

Android 原生预算管理应用（核心代码为 Java + Kotlin/Jetpack Compose，Miuix/COUI 双皮肤），Room (SQLite) + MVVM (`ViewModel` + `LiveData`) + Gradle 构建。编译目标 `JavaVersion.VERSION_21` / `JVM_21`，业务代码兼容 `minSdk = 26`（避免未启用 desugaring 的高版本专属 API）。

核心模块：交易记录、资产账户、预算管理、储蓄目标、自动续费、数据备份（WebDAV 自动同步、ZIP/CSV/Excel 本地导入导出、第三方记账导入）、无障碍/通知/剪贴板自动记账与 AI 助手。

## 项目结构

```
app/src/main/java/com/example/budgetapp/
├── database/           # Room 实体与 DAO（AppDatabase / Transaction / AssetAccount / Goal ...）
├── ui/                 # 传统 View Fragment / Activity
├── miuix/              # Compose 页面（Miuix OS4 / COUI 双皮肤）
├── design/             # 跨引擎封装层（BookaTheme / BookaTopBar / BookaControls / BookaPreferences）
├── viewmodel/          # FinanceViewModel
├── util/               # CategoryManager / KeywordManager / CurrencyUtils / AutoAssetManager / autotrack/
├── recognition/        # RecognitionRulePack / AssetAccountRules / DefaultCategoryRules
├── automation/         # AutoAccountingEngine
├── service/            # QuickAddTileService 等后台服务
├── entrytemplate/      # 记账模板校验与记录转换
├── savingplan/         # 存钱计划规则计算、事务管理与存取
├── assets/             # 资产每日真实快照与净资产口径
├── batch/              # 交易批量编辑、安全删除、合并、核对与撤销
├── refund/             # 退款候选匹配 RefundMatchEngine
└── BackupManager.java / MyApplication.java
```

## 细则文档索引（改对应模块前按需阅读）

为避免超出桌面端 24KB 规则截断上限，全文无损细则已按领域拆分至 `docs/agents/`：

- [docs/agents/domain-and-data.md](docs/agents/domain-and-data.md)：数据库 v39–v52 约定与迁移、模板/存钱计划/资产快照/批量操作/报销单/导入批次/理财台账/退款抵扣/优惠与已核对/转账手续费/统计聚合/AI Base URL、P2 性能契约、发布包与 `PickerGuard` / Excel 导入约定。
- [docs/agents/recognition-and-autotrack.md](docs/agents/recognition-and-autotrack.md)：识别规则、资产账户归一与匹配、剪贴板短信/无感 AI、多账本隔离与场景模板、分类兜底与增量学习、置信度门控与确认窗、敏感页守卫、Parser 注册表与共享页面快照、去重/执行器隔离/恢复快照、自动保存防重红线、支付方式与付款人记忆、通话跳过、微信 8.0.81+、支付宝 OCR、语音记账、日志噪声与 Miuix 弹窗约定。
- [docs/agents/sync-and-build.md](docs/agents/sync-and-build.md)：代码与 UI 规范、WebDAV 自动同步机制与全部触发点、开发/提交流程、本机构建、正式签名与版本亮点同步。

## 核心红线速查

### 数据库与业务事务
- 数据库操作必须在后台线程执行，UI 更新必须在主线程；新增迁移必须保留历史数据并导出 schema 到 `app/schemas/`；降级会触发破坏性迁移，发版提醒勿降级安装旧包。
- **单事务入口**：存钱计划真实转账只走 `SavingPlanManager`；报销单整单到账/撤销只走 `ReimbursementClaimManager`（FIFO）；理财买卖只走 `InvestmentTradeManager`；批量删除必须走 `BulkTransactionManager`（禁止直接循环 `deleteTransaction`）；带手续费转账走 `FinanceViewModel.transferAssetWithFee`；确认导入走 `BackupManager.importBackupDataToDb`，批次撤销走 `ImportBatchManager.undoBatchSync`（导入与撤销均不改账户余额）；覆盖式恢复必须清空导入批次。
- **不混算 / 不重计**：`excludeFromStats`（统计排除）与 `excludeFromBudget`（预算排除）必须独立且不影响资产余额；退款抵扣 `offsetRefundToOriginal` 绝不再动资产余额且退款收入置 `excludeFromStats`；资产快照按 `(accountId, snapshotDay)` 唯一，不重写历史日、多币种不混算；统计总览/历年对比只在 `StatsAggregator` 聚合。
- **导入与系统返回**：已移除 Apache POI（`.xlsx` 用 `SimpleExcelReader`/`SimpleXlsxWriter`，`.xls` 用 `jxl`）；导入解析必须在后台线程；发起系统文件选择器前必须调用 `PickerGuard.begin()`；交易单号只用于文件内去重，不写进 `remark`。

### 自动记账、识别与弹窗
- **实时确认 100% 弹窗**：`req.realtime` 或 `requiresRealtimeConfirmation()` 一律返回 `CONFIRM_POPUP` 交用户确认，绝不静默落库；无感 AI 兜底与剪贴板短信同样不得静默入账；`PendingAutoTrackStore` 已下线。
- **自动保存事务防重红线**：`persistTransactionSyncInternal` 事务内只保留精确指纹幂等检查（`TransactionFingerprintStore.isPersistedDuplicate`），**严禁**调用已废弃的 `tryMergeAutoDuplicateSync` 做 ±N 分钟模糊合并。
- **性能与线程红线**：严禁在 `AutoAssetManager` 或无障碍主线程重新引入 `CountDownLatch` 同步查库；`AutoAccountingEngine` 隔离 `REALTIME_EXECUTOR` 与 `BACKGROUND_EXECUTOR`，均用 `AbortPolicy`（**严禁 `CallerRunsPolicy`**）；确认恢复快照加解密统一后台异步；主扫描复用 `PageSnapshot`（敏感页守卫必须在快照之前跑）。
- **隐私与安全**：`SensitivePageGuard.analyzeSensitiveNode` 对 `SENSITIVE` / `SKIP_RETRY` 均 fail-closed；无障碍监听范围不在 XML 写死包名（由 `AutoTrackPackagePolicy` 运行期控制）；日志统一经 `LogRedactor` 脱敏、`AtomicLogFileWriter` 原子落盘；资产匹配走 `AssetAccountRules`，禁止恢复无脑双向 `contains`。
- **弹窗与悬浮窗**：次级对话框优先 `MiuixDialogHelper`；`TYPE_APPLICATION_OVERLAY` 悬浮窗**禁止设置 `FLAG_BLUR_BEHIND` / `setBlurBehindRadius`**（避免 HyperOS 全屏模糊）；快捷磁贴统一拉起 `MiuixQuickAddActivity`。

### 同步、构建与提交
- 数据变更后调用 `BackupManager.triggerAutoUploadIfEnabled(context)`（流式临时 zip 统一由 `WebDavUploadExecutor` 执行，禁止改回内存 `byte[]` 打包）。
- **本机构建统一使用 `.\build.cmd`**（内部设 `JAVA_HOME=<JDK 21 目录>` 与 `ANDROID_HOME=<Android SDK 目录>`；直接跑 `.\gradlew` 会因默认 JDK 非 21 报错）：
  - Debug：`.\build.cmd`（等价 `:app:assembleDebug`）
  - Release：`.\build.cmd :app:assembleRelease`（产物在 `app/build/outputs/apk/release/`）
  - 单测：`.\build.cmd :app:testDebugUnitTest --tests "<类全名>"`
- `keystore.properties`、`booka-release.jks`（alias: `booka`）、`build.cmd` 与 `gradle.properties` 不纳入 git 提交；**禁止在日志或回复中打印/保存签名密码**。
- 提交 commit 信息直接写中文；不主动向上游仓库发起 PR。

### 协作、验证与交接规范
- **简短指令默认推进与取舍告知**：开发者发简短指令（如「解决 issue」「全都要」「发版」）时，可按仓库惯例采用合理默认项推进，但回复必须用 1–2 行写明**默认选了什么、未做什么、原因或潜在风险**。
- **先定位给方案，关键变更再确认**：涉及多文件修改、跨线程/并发、数据库迁移或对外发布时，先输出精确定位（文件 + 行号）、修改方案与风险边界，确认后再改代码或发版。
- **验证分级与环境边界如实汇报**：明确区分「已编译 / 单测通过 / Lint 通过 / 已真机实跑 / 环境阻塞」；无真机/AVD 时默认只跑编译与 `:app:testDebugUnitTest`，严禁将「仅编译通过」描述为「已验证无误」。Windows 下遇 `Gradle Test Executor exit value 5` 或 `AAPT2 Daemon startup failed` 时，优先排查残留 Daemon（`.\build.cmd --stop` 后重跑一次）。
- **交接留底与脱敏红线**：每轮排查、多文件修复或重要改动后，在 `docs/` 下维护简洁留底 MD（日期、分支/commit、改动摘要、验证结果、**遗留风险清单**）；入库文档、测试与配置**严禁**写入本机绝对路径、个人用户名、签名密码或 secret 值。
- **分支、PR 留档与发版**：修复与审查改动优先走分支 → 开 PR（主开发者发起时可直接批准并合并，仅作为改动留档）→ 本地 `dev/main` fast-forward 同步；发版走 `.github/workflows/android-ci.yml` 的 `workflow_dispatch`，触发前先核对远端已有 Release tag 序列（当前无 `v` 前缀，如 `5.1.0` → `5.1.1` → `5.1.2` → `5.1.3`）。
- **需求暂存与回复风格**：任务中途顺口提的新需求先记入「已记录待办」，不混入当前修复/发版范围；回复保持结论先行、短列表、带 `file://` 链接，不复述原需求、不贴大段未改动代码。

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
- 数据库 v41 新增导入批次表 `import_batches/import_batch_items`；v42 为 `transactions` 增加独立统计排除位 `excludeFromStats`（默认 0）。新增迁移必须保留旧数据，导出架构到 `app/schemas/`。
- 导入预演只在解析阶段展示、不写库；确认后必须通过 `BackupManager.importBackupDataToDb(context, data, deduplicate, sourceInfo)` 在同一事务内写账单与批次。按批次撤销走 `ImportBatchManager.undoBatchSync`：只删除指纹未变化且通过 `BulkDeletePolicy` 等关联校验的账单；导入路径不改账户余额，撤销也不得反向加减资产。覆盖式恢复（WebDAV 整库覆盖/同步）必须清空导入批次。
- `excludeFromStats`（不计收支统计）与 `excludeFromBudget`（不计预算）必须独立：统计查询/循环与报表排除前者，`BudgetMath`、`MonthlyBudget` 与 `TodayBudgetWidget` 的预算查询只看后者；两者都不影响资产余额。复制交易、分期生成、撤销恢复和导入指纹都要保留这两个字段。
- 预算对比/年度视图的预算读取统一走 `MonthlyBudget.resolve`，实际支出口径走 `BudgetMath.spentInMonth`；沿用上月预算只写所选月份独立预算（仅总额模式），设为默认月预算只写 `monthly_budget`，详细分类预算不做按月沿用。
- 信用卡免息期计算统一走 `CreditCardInterestFreeCalculator`，账单日当天按本期账单保守处理；不包含银行宽限期，避免把估算值说成银行承诺。

### 识别与分类规则约定
- 默认识别规则集中在 `recognition/RecognitionRulePack.java`，只放支付/收款的强结果短语；不要加入“付款方式”“确认付款”等确认页字段。
- 资产账户识别统一走 `recognition/AssetAccountRules.java`：账单「支付方式 / 收付款方式」按 `&` 拆组合支付，剔除红包 / 立减 / 满减 / 券 / 专享等优惠片段后再归一（账户余额、余额 → 支付宝余额；零钱、零钱通 → 微信零钱 / 微信零钱通；花呗分期 → 花呗；银行卡保留卡名与尾号 `(1234)`，不把不同尾号的卡合并）；纯优惠串（如「支付宝打车券」「阿宝专享」）不新建账户；匹配已有资产按「规范名 → 原始名 → 别名 → 银行全称规范化 → 卡号尾号」逐级进行，禁止再用无脑双向 `contains`（「余额」会误配「余额宝」）；旧版导入留下的 `账户余额&...` 等脏账户名不参与匹配。
- `KeywordManager.initDefaults()` 使用带版本的种子；已存在的关键词键（包括用户主动清空后的空集合）不得重新写回默认值。
- OCR 噪声只按整行过滤，不能做无条件 `contains` 删除，避免误删真实商户名；银行简称规范化必须保留已完整名称，并拒绝把无银行上下文的“平安保险”等改成银行。
- 分类兜底在 `recognition/DefaultCategoryRules.java`：用户规则 > 有效向量/明确模型分类 > 内置规则 > 泛化默认。内置规则不得改写收支类型，也不得返回用户当前未启用的分类。
- 无障碍自动记账置信度门控（`util/autotrack/DecisionEngine.java`）：`Decision` 必须带 `confidence / decisionSource / candidates`；金额缺失或方向未知（type=-1）时硬条件否决、置信度清零，任何层级命中都不得自动入账。`confidence >= 0.85`（且非转账/退款/不计收支/大额 >= 500 元）才静默入账 + 轻提示；`0.60–0.85`、`< 0.60`、特殊流转、大额一律直接弹确认窗由用户确认/修改/取消，不进入「待确认账单」，不自动落库。
- 敏感页硬中止（`util/autotrack/SensitivePageGuard.java`）：含密码 / 验证码 / 安全键盘 / 可编辑输入框的页面在 `SelectToSpeakService` 分发任何 Parser 前直接中止；无障碍监听范围不在 XML 写死包名，运行期由 `util/autotrack/AutoTrackPackagePolicy.java` 动态判断（默认宽松智能白名单：放行 `ChannelRegistry` 已注册渠道、`com.aliyun.tongyi`、常见银行/金融/支付包名特征、QQ/出行等兜底包、用户自选白名单与启用规则绑定的包，并可通过 `AssistantConfig.isAllowlistModeEnabled()` 切回全部第三方应用），始终排除本应用与系统界面包（`SKIP_SYSTEM_PACKAGES`，含系统界面、选择器与各厂商桌面 Launcher，避免长按桌面快捷菜单被当作页面抓取/写日志）；节点文本与 `AutoTrackLogManager.addLog` 统一经 `LogRedactor` 脱敏（长编号 / 手机号 / 卡号）。
- 渠道 Parser 注册表（`util/autotrack/ParserRegistry.java`、`SelectToSpeakService.buildParserRegistry`）：渠道专属 Parser 统一在 `buildParserRegistry()` 声明式注册，顺序即优先级（支付宝 → 微信 → 拼多多 → 抖音 → 美团 → 京东 → 通义千问 → 云闪付 → 抖省省），不得随意调整；任一 Parser 返回 true 即结束本次扫描；统一规则管道 `tryUnifiedPipeline` 与 `scanAndAnalyze` 仍在注册表之后执行；新增渠道只追加注册项，不在 `scanRunnable` 里堆 if。
- 支付访问标识（`util/autotrack/PaymentVisitTracker.java`）：同一支付流程用进程内 `visitId` 串联（TTL 10 分钟）；命中敏感页/入口页时 `markEntryPageSeen`（3 秒去抖）；`visitTag(pkg, now)` 并入同页抑制签名 `promptSig`，`deliverUnifiedBill` / `openConfirmPopup` 在弹确认窗前调用 `isSamePagePromptSuppressed` / `rememberPromptSignature`，跨页面/跨参数识别同一笔不重复提示（原 `PendingAutoTrackStore` 待确认队列已于 2026-12-18 下线）。
- 无障碍服务监听范围不在 `accessibility_service_config.xml` 或 `serviceInfo.packageNames` 里写死包名：运行时由 `AutoTrackPackagePolicy` 动态控制（默认宽松智能白名单以降低无关 App 刷新带来的耗电，可随时切回全部第三方应用）；`ChannelRegistry` 负责给已知渠道提供更精准的状态词/字段规则（支持前缀兜底），未注册渠道（如银行 App）以 `channel == null` 走通用银行详情规则与 OCR 兜底；扫描间隔按渠道分层（已注册渠道与 `com.aliyun.tongyi` 保持 80ms/180ms，其余放行包用 200ms/500ms）。
- 用户分类规则治理（`util/CategoryRule.java`、`AiCategoryRuleManager`）：`CategoryRule` 带 `scope`（`SKU > MERCHANT > BRAND > KEYWORD`）、`priority`（默认 0）、`enabled`（默认 true），JSON 缺省向后兼容；`compareForMatch` 按 priority 大 → scope 窄排序；`applyRules` / `findMatchingRule` 必须跳过停用规则；保存规则以 `upsertRule(ctx, keyword, category, sub, type)` 为准（同 type + keyword 忽略大小写更新，新规则默认 `SCOPE_BRAND`）。
- 三选一增量学习（`MiuixAutoTrackConfirmScreen.kt`）：用户手动改分类后保存时，若 `memoryKey(type, note)` 非空且非「自定义」，弹「记住这次分类修改？」：仅当前商户 → `MerchantCategoryMemory.remember`；该品牌所有商户 → `AiCategoryRuleManager.upsertRule(brandOf(note), ...)`（`brandOf` 为空不显示该选项）；不记住 → 直接保存。
- 微信 8.0.81+ 对页面节点有保护，读取不到文本时不猜测入账；引导文案在 `MiuixAboutSubPages.kt`「无障碍原理」卡片维护（系统分享识账 → AI 记账助手、确认窗手动补齐、敏感页保护）。
- 语音记账（`miuix/MiuixVoiceBookkeepingActivity.kt`）：`SpeechRecognizer.isRecognitionAvailable()` 为 true 不代表已选中默认服务——HyperOS 上 `Settings.Secure.VOICE_RECOGNITION_SERVICE` 可能为空，直接 `createSpeechRecognizer(context)` 会报 `no selected voice recognition service` 并回调 `ERROR_CLIENT`；必须从 `PackageManager.queryIntentServices(RecognitionService.SERVICE_INTERFACE)` 选出可用组件（默认服务有效则用默认，否则优先系统预装/小爱等常见语音服务）并 `createSpeechRecognizer(context, component)` 显式创建。销毁时只调 `destroy()`（内部会 cancel），未连接时不要先调 `cancel()` 额外触发一次连接。
- 运行日志噪声（`util/AutoTrackLogManager.java`）：除已有 contentcatcher / QoS 外，还需过滤 HyperOS 进程级噪声（`hiddenapi ... Ldev/dragshare/catcher`、`backgroundBlur prePrepareTree`、`RenderInspector: QueueBuffer time out`、`SKIA: CreateGraphicsPipeline shader cache missed`）与 Compose 已知无害告警（`AccessibilityDelegate: Drawing order is not available...`）。

## 关键约定

### 代码规范
- 使用 Java 8 特性
- 遵循 Android 开发最佳实践
- 数据库操作必须在后台线程执行
- UI 更新必须在主线程

### 数据库规范
- 所有实体类使用 Room 注解
- DAO 接口返回 LiveData 用于 UI 观察
- 数据库版本变更需要提供迁移策略

### UI 规范
- Fragment 用于主要界面
- Activity 用于独立功能页面
- 使用 Material Design 组件

### Miuix 与自动记账弹窗约定
- `MyApplication.onActivityStarted()` 会全局调用 `MiuixViewStyler.applyToActivity()`，会覆写透明 Activity 的根背景并重绘子 View。需要自定义半透明遮罩的弹窗 Activity（如 `AutoTrackConfirmActivity`）必须在 `applyToActivity()` 中跳过。
- `CustomHighlightEditText` 会在 `onAttachedToWindow()` 调用 `MiuixViewStyler.styleEditTextIfMiuix()`；需要无边框/自定义样式的输入框须设置 `editText.setTag(R.id.tag_miuix_text_styled, true)` 并清空背景。
- 弹窗内次级对话框优先使用 `MiuixDialogHelper`（如 `showTextInputDialog`）的 Compose Miuix 实现，不要直接用原生 `AlertDialog.Builder`，以保持明暗主题与玻璃效果一致。
- BottomSheet 遮罩层（`view_window_scrim`）与卡片容器（`card_window_container`）应为兄弟节点；拖拽、收起、展开动画只调整遮罩层 alpha，避免整张卡片跟着变透明。
- 悬浮窗（AI 识别气泡、自动记账 Peek 条、悬浮 Toast 等 `TYPE_APPLICATION_OVERLAY` 窗口）不要设置 `FLAG_BLUR_BEHIND` / `setBlurBehindRadius`：HyperOS 等 ROM 会把窗口级背景模糊铺满整块屏幕，导致浮窗一出现整页背景全部被模糊。玻璃质感只用半透明的 `MiuixOs4GlassDrawable` 本体实现。
- 保持 `window_confirm_transaction.xml` 原样，供 `QuickAddTileService` 和 `FloatingConfirmWindowHelper` 复用。
- 支付渠道词（`微信`、`支付宝`、`微信支付`、`零钱`、`零钱通`、`余额宝`、`花呗`、`银行卡`）需通过 `SampleFilter.isExcludedChannelCategory()` 排除，防止向量学习把渠道写入消费分类。

### WebDAV 自动同步规范
- 自动同步开关保存在 SharedPreferences (`webdav_prefs`, key: `webdav_auto_sync`)
- 使用 `BackupManager.triggerAutoUploadIfEnabled(Context)` 触发自动上传（内置 `3s` 防抖、`15s/60s` 失败重试、`webdav_sync_dirty` 前台补传、`.tmp` + `MOVE` 原子替换与 `restoreDepth` / `runWithAutoSyncSuppressed` 恢复期抑制）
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
- `saveToDatabase()` - 快捷磁贴手动记账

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
- 账单导入的交易单号只作为文件内去重键，**不写进 `remark`**；`RemarkText.stripOrderNo` 负责在展示层剥掉历史数据里的「单号 xxx」，`BackupManager.isDuplicateTransaction` 与 `SettingsActivity.isDuplicateTransaction` 比较前也要先剥离，保证新旧备注等价、重复导入仍能拦住。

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

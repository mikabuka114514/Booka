# Booka（布卡记账）项目架构与模块概览

> 审计阶段：仅第一阶段（源码审计、调用链梳理、问题评级与优化/测试方案制定）。
> 本次审计**未修改任何业务代码、未修改版本号、未切分支、未 stash、未 commit、未合并、未运行 Gradle 构建/测试、未触发任何 GitHub Actions、未安装真机**。

> **审计基准与仓库演进时间线说明（重要）**：
> - **审计启动时（2026-12-26 15:30 核实）**：本地 `dev/main` 与 GitHub 远端 `origin/dev/main` 均为提交 **`fe1c337876260dab0d316716933882893a925c82`**（`versionName=4.4.4.1`，`versionCode=125`），工作区完全干净（`git status --short` 为空）。本套报告正文中引用的全部源码行号均严格对应这一不可变提交 `fe1c3378`（已用 `git show fe1c3378...:<path>` 逐点复核）。
> - **审计进行期间（16:21:18）**：仓库的其他会话/发布流水线在主工作区执行了提交与同步，将 `dev/main` 推进至 **`5bf1c432e57498eed95217fbd6e8f55b8a9191aa`**（`fix(UI): 修复效率工具箱独立打开闪退并精简统一三页顶栏更多菜单`），其父链包含发布流水线自动生成的版本同步提交 **`561b0b2f`**（`chore: sync version 4.4.4.2 to Gradle and release highlights [skip ci]`，把 `versionName` 改为 `4.4.4.2`）。截至交付前 `origin/dev/main` 已指向 `5bf1c432`，工作区除本审计新增的 7 个未跟踪 `.md` 报告外无未提交改动。
> - **本审计的独立性声明**：上述代码提交与版本号变更**均非本审计所为**；本审计未修改任何 `.kt`/`.java`/`.xml`/Gradle/CI/`AGENTS.md` 文件，未执行 commit/stash/checkout，未修改版本号，未触发任何 CI。工作区出现上述演进后，本审计立即改用不可变哈希 `fe1c3378...` 复核了所有引用行号。
> - **对审计结论的影响评估**：`git diff --stat fe1c3378..5bf1c432` 显示两提交之间仅改动 **6 个文件**——4 个 UI 文件的顶栏按钮/下拉菜单、`app/build.gradle.kts` 的版本号行、`release_highlights.json` 的新增亮点文本。**完全未触及**无障碍服务、节点采集、规则引擎、自动记账引擎、去重/指纹、数据库 SQL、导入导出、WebDAV 或后台 Worker；已逐项核对 diff 未触及 `prevTx`/`aggregate`/`produceState`/订阅逻辑。因此本审计全部性能与业务保护问题在当前最新 `dev/main`（`5bf1c432`）上依然成立。
> - **4 个 UI 文件行号对照（报告正文用 `fe1c3378` 值；当前磁盘 `5bf1c432` 值如下，方便直接翻阅最新源码）**：
>   - `miuix/record/MiuixRecordPage.kt`：死类 `class MiuixRecordPage` 在 `fe1c3378` 为 `132–703`（在 `5bf1c432` 中该类起始约 `138` 行）；活跃入口 `MiuixRecordTabScreen` 在 `fe1c3378` 为 `750` 行起（在 `5bf1c432` 为 `791` 行起），活跃订阅段在 `fe1c3378` 为 `860–887`（`firstDay` 864、`LaunchedEffect` 873、`produceState` 879；在 `5bf1c432` 对应为约 `900–928`，`firstDay` 905、`LaunchedEffect` 914、`produceState` 920）。
>   - `miuix/details/MiuixDetailsPage.kt`：`HorizontalPager` 与订阅段在 `fe1c3378` 为 `490–543`（在 `5bf1c432` 为 `477`、`490` 起）；`summary`/`groupedByDay` remember 为 `772/787`（在 `5bf1c432` 为 `778/793`）；`LazyColumn` 与按天 `groupedByDay.forEach` 列表块为 `801–884`（`hdr`/`card` key 852/858；在 `5bf1c432` 对应为 `807` 起、`groupedByDay.forEach` 857、`hdr/card` key 858/864）。
>   - `miuix/stats/MiuixStatsPage.kt`：`live`/`prevTx` 段在 `fe1c3378` 为 `421–455`（`prevTx` SQL 451；在 `5bf1c432` 对应约 `424–458`、`prevTx` SQL 454），`snapshot` 聚合 `457–494`（`aggregate` 485；在 `5bf1c432` 约 `460–497`、`aggregate` 488），`recurringCandidates` `496–504`（`detect` 502；在 `5bf1c432` 约 `499–507`、`detect` 505）。

---

## 1. 仓库与审计基准核实

| 项目 | 实测结果（命令核验） |
| --- | --- |
| 本地路径 | `D:\Tally` |
| 远端仓库 | `origin` → `https://github.com/mikabuka114514/Booka.git` |
| 当前分支 | `dev/main` |
| 审计启动时 HEAD（15:30 快照；最新演进见下述时间线说明） | `fe1c337876260dab0d316716933882893a925c82`（`style(顶栏): 统一首页/明细/统计页顶栏按钮为标准更多与设置样式 (#10)`，提交时间 `2026-12-26T15:30:22+08:00`） |
| 远端默认分支 | `git ls-remote --symref origin HEAD` 返回 `ref: refs/heads/dev/main HEAD`，HEAD 同为 `fe1c337876260dab0d316716933882893a925c82` |
| 启动时本地与远端一致性 | 启动时（15:30）`dev/main` 跟踪 `origin/dev/main` 无 ahead/behind，`git status --short` 为空；审计期间推进情况见上方时间线说明 |
| 其他远端分支（`ls-remote` 快照） | `master`：`09fd5e980b7ec4929ef9a56d20100f925d11ff2d`（非默认分支；本地 `master` 引用与远端分叉 ahead 16 / behind 14，不作为本次审计基准）；另有 `feature/autotrack-v2.0`、`feature/autotrack-v2.0-squashed`、`fix/autotrack-balance-switch`、`feat/bank-pdf-classification`、`fix/resume-assets-cardfaces`、`refactor/trim-bank-merchant-dict` |
| 本地额外工作树提示 | 仓库 `.agents/worktrees/` 下存在多个并行工作树分支（`dsh-*`、`integration/all` 等）。**本次审计严格只读取 `D:\Tally` 主工作区在 `fe1c3378` 下的 Git 跟踪文件，未混入任何 worktree 或 `build/` 产物源码**。 |

**结论：本次审计对象就是 GitHub 仓库默认分支 `dev/main` 最新提交 `fe1c3378` 的真实源码，访问无限制，不存在“未能读取远端代码”的情况。**

---

## 2. 技术栈与构建配置清单

| 维度 | 真实配置（文件与行号） | 说明 |
| --- | --- | --- |
| Gradle | `gradle/wrapper/gradle-wrapper.properties`：`gradle-9.3.1-bin.zip` | Gradle 9.3.1 |
| Android Gradle Plugin | `gradle/libs.versions.toml:2`：`agp = "9.1.1"` | AGP 9.1.1 |
| Kotlin / Compose 编译插件 | `gradle/libs.versions.toml:3`：`kotlin = "2.4.21"`；`app/build.gradle.kts:6` `alias(libs.plugins.kotlin.compose)` | Kotlin 2.4.21；项目为 **Java + Kotlin 混编**（Java 395 个跟踪文件、Kotlin 204 个跟踪文件，含测试） |
| Java 字节码版本 | `app/build.gradle.kts:163-171`：`sourceCompatibility/targetCompatibility = VERSION_21`，`jvmTarget = JVM_21` | **实际为 Java 21**（注意 `AGENTS.md` 仍写“使用 Java 8 特性”，已过时） |
| SDK 级别 | `app/build.gradle.kts:39-44`：`compileSdk = 37`，`targetSdk = 36`，`minSdk = 26` | **minSdk 26 意味着 Android 8.0~12（API 26–32）设备仍属支持范围**，在这些系统上 `AccessibilityNodeInfo.recycle()` 仍是必须的手动资源释放 API |
| 应用 ID / Namespace | `applicationId = "io.github.poorka.booka"`，`namespace = "com.example.budgetapp"`（`app/build.gradle.kts:33,38`） | 源码包名保留历史 `com.example.budgetapp`，类目录与包名一致；无障碍宿主类特殊放在 `com/google/android/accessibility/selecttospeak/` 路径下，但**其源码 `package` 声明需以文件头为准**：实测文件首行为 `package com.google.android.accessibility.selecttospeak;`（`SelectToSpeakService.java:1`），Manifest `android:name="com.google.android.accessibility.selecttospeak.SelectToSpeakService"`（Manifest:724） |
| 版本 | `versionCode = 125`，`versionName = "4.4.4.1"`（`app/build.gradle.kts:45-46`） | 本次未改动版本号；版本号由发布工作流同步 |
| Gradle 模块结构 | `settings.gradle.kts:37` 仅 `include(":app")` | **单 Android 应用模块**。根目录 `aa-sync-worker/` 是独立的 TypeScript Cloudflare Worker（AA 账本云端同步后端与查看页），不参与 Android Gradle 构建，不在本次 Android 客户端性能审计范围内 |
| Release 优化 | `app/build.gradle.kts:110-124`：`isMinifyEnabled = true`、`isShrinkResources = true`、正式签名（缺 keystore 时拒绝 release 打包）；`ndk.abiFilters = arm64-v8a`（`:53`） | Release 仅分发 `arm64-v8a`；`jniLibs.useLegacyPackaging = true`（`.so` 压缩存储） |
| 配置缓存 / 构建优化 | `gradle.properties`：`-Xmx4g`、Parallel GC、`org.gradle.parallel=true`、`org.gradle.caching=true`、`org.gradle.configuration-cache=true` | 历史 `build-release-20261223-fix.log` 中出现多次 `R8: An error occurred when parsing kotlin metadata` 警告（Kotlin 2.4 元数据与 R8 版本提示，建议发版前核对 R8 兼容性，非本次性能结论） |
| Baseline Profile | `app/src/main/baseline-prof.txt`（59 行），依赖含 `androidx.profileinstaller:profileinstaller:1.4.1` | 仅有少量手写类级规则，无独立 Macrobenchmark Baseline Profile 生成模块 |

### 主要第三方与 AndroidX 依赖（`app/build.gradle.kts:194-279`）

- **UI**：AppCompat 1.7.1、Material 1.13.0、ConstraintLayout 2.2.1、CardView 1.0.0、Flexbox 3.0.0、Activity Compose 1.13.0、Compose runtime-livedata 1.10.5、Core Splashscreen 1.0.1、Miuix `0.9.5-rc06`（ui/glass/blur/material/preference/squircle/icons-symbol/nav）、AndroidSVG 1.4、MPAndroidChart v3.1.0（JitPack）。
- **数据与并发**：Room `2.6.1`（`room-runtime` + Java `annotationProcessor("androidx.room:room-compiler")`）、Lifecycle ViewModel/LiveData/Process `2.7.0`、WorkManager `2.9.0`、Gson `2.10.1`。
- **识别 / AI / OCR**：ML Kit 中文 OCR `text-recognition-chinese:16.0.1`（编译依赖；运行时按组件包加载）、ONNX Runtime Android `1.22.0`（运行真实库由按需下载的离线识别组件包提供，见 `pack/FeaturePackManager.java` 与 `build.gradle.kts:131` 注释）、OkHttp `4.12.0`、ZXing `3.5.3`、Shizuku `13.1.5`（api + provider）。
- **导入与文档**：`jxl:2.6.12`（排除 log4j，读 `.xls`）、自研 `SimpleExcelReader`/`SimpleXlsxWriter`（`.xlsx`）、`pdfbox-android:2.0.27.0`（银行 PDF 流水解析，测试用纯 Java pdfbox）。
- **其他**：Biometric `1.1.0`、Lunar `1.3.15`；测试仅 JUnit4 `4.13.2`（单测另加 `org.json:json:20240303`）、`androidx.test.ext:junit:1.3.0`、Espresso `3.7.0`、`room-testing:2.6.1`、PDFBox JVM 测试库。
- **未引入**：无 Hilt/Dagger/Koin 等 DI 框架；无 Retrofit；无 Paging 3（`androidx.paging`）；无 Robolectric；无 `androidx.benchmark`（Macrobenchmark / Microbenchmark 依赖均未引入）。

---

## 3. 目录与代码规模

基于 `git ls-files` 且仅统计 `app/src/main/` 下 Java/Kotlin 文件：

- 主源码文件数：**466 个**（其中 1 个位于 `com/google/android/accessibility/selecttospeak/SelectToSpeakService.java`，其余 465 个在 `com/example/budgetapp/`）。
- 主源码总行数：约 **18.06 万行**（约 180,220~180,591 行，取决于末行换行计数口径）。
- **44 个文件超过 1000 行**，5 个超过 2000 行，3 个超过 3000 行：

| 行数 | 文件 |
| --- | --- |
| 6748 | `SelectToSpeakService.java`（无障碍宿主 + 20 余个渠道 Handler + 确认队列 + 入库持久化） |
| 4432 | `BackupManager.java`（备份导出、WebDAV、15 个以上第三方/格式导入方法） |
| 3294 | `miuix/MiuixAutoTrackConfirmScreen.kt`（自动记账确认弹窗 Compose） |
| 2333 | `ui/AiChatActivity.java` |
| 2270 | `miuix/stats/MiuixStatsPage.kt` |
| 1981 | `miuix/record/QuickRecordSheet.kt` |
| 1951 | `miuix/MiuixRecordEditorActivity.kt` |
| 1859 | `mcp/McpLocalServer.java` |
| 1852 | `miuix/MiuixAaLedgerActivity.kt` |
| 1843 | `viewmodel/FinanceViewModel.java` |
| 1435 | `automation/AutoAccountingEngine.java` |
| 1300 | `util/autotrack/DecisionEngine.java` |
| 1267 | `util/autotrack/TransactionFingerprintStore.java` |
| 1317 | `recognition/LocalAutoTrackRulePack.java` |
| 1080 | `a11y/A11yRuleRepository.kt` |

顶层子包文件分布（465 个业务文件按一级子包统计前几名）：`miuix` 90、`util` 62（其中 `util/autotrack` 40）、`database` 43、`ai` 32、`ui` 32、`widget` 15、`recognition` 12、`vector` 12、`service` 11，其余分布在 `assets`、`batch`、`keepalive`、`capture`、`mcp`、`automation`、`a11y` 等约 30 个一级子包。

---

## 4. AndroidManifest 与系统入口

`app/src/main/AndroidManifest.xml` 实测包含：

- **60 个 `<activity>`**（另有 5 个 `activity-alias` 动态桌面图标别名）：
  - 主入口：`MainActivity`（LAUNCHER 在 `MainActivityDefault` 别名上，`MainActivity` 自身注册 `budgetapp://xiaoai` VIEW deeplink）。
  - 自动记账确认弹窗：`.ui.AutoTrackConfirmActivity`（`launchMode="singleInstance"`、`taskAffinity=""`、`excludeFromRecents="true"`、`windowSoftInputMode="adjustResize"`，透明 Overlay 主题 `Theme.BudgetApp.AutoTrackOverlay`）。
  - 其余功能 Activity：AI 对话/弹窗、语音记账、截图快捷识别、设置、多账本、AA 账本、报销、存钱计划、批量编辑、导入批次、资产卡面、引导等大量 `Miuix*Activity`。
- **6 个 `<service>`**：
  1. `.service.ScreenCaptureService`（前台服务 `specialUse`，截图记账）
  2. `.service.VolumeShortcutAccessibilityService`（第二个无障碍服务，`volume_shortcut_accessibility_service.xml` 仅监听 `typeWindowStateChanged`，`canRetrieveWindowContent="false"`，50ms 超时）
  3. `.service.KeepAliveService`（常驻保活前台服务，`specialUse`，`stopWithTask="false"`）
  4. `.service.PaymentNotificationListenerService`（支付通知监听）
  5. `com.google.android.accessibility.selecttospeak.SelectToSpeakService`（主自动记账无障碍服务，配置 `res/xml/accessibility_service_config.xml`）
  6. `.service.AiScanTileService`（快捷设置磁贴）
  - 另有 `QuickAddTileService` 是否注册需以 Manifest 为准（Manifest 中可见 `AiScanTileService`，本列表按 XML 标签逐一统计共 6 个 `<service>`）。
- **23 个 `<receiver>`**：
  - 18 个桌面小组件 `AppWidgetProvider`（6 个经典小组件 + 12 个 Miuix 小组件）。
  - 其余：`KeepAliveBootReceiver`（BOOT_COMPLETED / LOCKED_BOOT_COMPLETED / QUICKBOOT_POWERON / MY_PACKAGE_REPLACED，exported=true）、`RecordUndoReceiver`、`SmsBillReceiver`（SMS_RECEIVED，priority=100，默认关闭）、`DailyInterestService`（**类名以 Service 结尾但实际 `extends BroadcastReceiver`**，负责每日理财计息闹钟）、`XiaoAiBillReceiver`（小爱 Hook 广播）。
- **`<provider>` 标签 5 个**：其中 `ai.onnxruntime.TelemetryInitializer` 是 `tools:node="remove"`（移除 ONNX 遥测初始化，属启动优化措施）；实际生效 4 个（FileProvider、ShizukuProvider、XiaoAiConfigProvider、HyperAiBridgeProvider）。
  - 另外，Manifest 合并产物 `app/build/intermediates/merged_manifests/release/processReleaseManifest/AndroidManifest.xml`（构建时间 2026-12-26 12:31，早于当前 HEAD 约 3 小时，仅作启动初始化机制参考）包含 AndroidX Startup `InitializationProvider`，自动注册：`WorkManagerInitializer`、`EmojiCompatInitializer`、`ProcessLifecycleInitializer`、`ProfileInstallerInitializer`。即 WorkManager 与 EmojiCompat 在 `Application.onCreate()` **之前**就开始初始化。
- **权限**：18 个 `uses-permission`，含 `SYSTEM_ALERT_WINDOW`、前台服务与 `FOREGROUND_SERVICE_SPECIAL_USE`/`DATA_SYNC`、`RECEIVE_BOOT_COMPLETED`、`REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`、`WRITE_SECURE_SETTINGS`、`READ_MEDIA_IMAGES`、`QUERY_ALL_PACKAGES`、`RECEIVE_SMS`/`READ_SMS`、定位权限等。

### 无障碍配置（`app/src/main/res/xml/accessibility_service_config.xml`）

- 事件类型：`typeWindowStateChanged|typeWindowContentChanged`（**不含** `typeNotificationStateChanged`、滚动/点击事件）。
- 标志：`flagDefault|flagIncludeNotImportantViews|flagRetrieveInteractiveWindows|flagReportViewIds`（**包含非重要视图 + 获取全部交互窗口**，窗口遍历范围更大）。
- `notificationTimeout = 100`（系统侧 100ms 事件合并窗口）；`canRetrieveWindowContent = true`、`canTakeScreenshot = true`（API 30+ 无障碍截屏）。
- 不在 XML 写死监听包名，运行期由 `AutoTrackPackagePolicy.shouldMonitorPackage` 判定（默认“智能白名单”：已注册渠道 + 金融段词/银行目录 + 约 23 个社交/出行/消费兜底包 + 用户白名单 + 已启用自定义规则绑定包；可切换为“全部第三方应用”）。

---

## 5. 核心模块清单与职责现状

项目**没有独立 Repository 层**，也没有 Clean Architecture 分层模块；数据读写由 DAO、`FinanceViewModel`（1843 行）、各 Manager 静态方法与 `BackupManager` 静态方法直接完成。

| 模块/包 | 关键类 | 实际职责与耦合现状 |
| --- | --- | --- |
| 入口与全局状态 | `MyApplication`、`MainActivity`、`AppDatabase` | Application 负责日志中心初始化、MCP 自启、主题/热更新规则覆盖、Shizuku 自愈监听、全局 Activity 样式注入（`MiuixViewStyler.applyToActivity`）、延迟 1.2s 初始化 WorkManager 周期任务/向量预热；`AppDatabase` 单例（Room v48，22 个 `@Entity`，自定义 4 线程 `databaseWriteExecutor`） |
| 无障碍宿主与渠道 Parser | `SelectToSpeakService`（6748 行）、`ParserRegistry`、`ChannelRegistry`、`ChannelRouter`、`ChannelRule` | 事件节流、敏感页守卫、多窗口根节点选择、渠道专属 Parser 注册表（10 个注册项）、统一规则管道、自定义无障碍规则调用、确认队列（内存 FIFO 上限 100 + Keystore 加密恢复）、入库事务。外部有 **19 个文件、50 处**直接静态调用该类（`openConfirmPopup`/`saveTransactionToDatabase`/`persistTransactionSync` 等） |
| 通用解析与语义 | `ParsedBill`（778 行）、`NormalizedTransaction`（491）、`NormalizedTransactionAdapter`（579）、`AmountRules`、`LabelValueExtractor`、`MerchantRules`、`MerchantNameFilter`、`TimeRules`（含 13.8KB `time_exp_pattern.txt`）、`TransactionStatusResolver`、`TransactionAmountResolver`、`BankDetailRules` | 文本/行列表解析为结构化账单；`NormalizedTransaction` 是新语义模型，但 `ParsedBill` 仍以 `@Deprecated` 形式在 `AutoAccountingEngine.Request` 与转换器中并存 |
| 自定义无障碍规则 | `a11y/A11yRuleRepository.kt`、`A11yRuleEngine.kt`、`A11yRuleModels.kt` | 规则 JSON 存于 `filesDir`（内存 `cachedRules` 缓存），节点快照 `CapturedNode`（上限 180），字段选择器支持 viewId/锚点/正则/智能金额/智能时间 |
| 分类与账户决策 | `DecisionEngine`（1300）、`LocalAutoTrackRulePack`（1317，预编译 `CompiledGroup` 正则层 1~8）、`DefaultCategoryRules`、`ExplicitCategoryRules`、`AiCategoryRuleManager`、`CategoryRule`、`MerchantCategoryMemory`、`AutoTagStore` | 分类层级：AutoTag → 用户关键词规则 → 商户历史记忆 → 平台显式分类 → 本地规则层 4/5/6/7 → 内置默认 → 兜底；账户解析走 `AutoAssetManager.matchAsset` |
| 账户匹配（两套并存） | `AutoAssetManager`（163 行，旧）与 `recognition/AssetAccountRules.java`（343 行，规范实现） | **AGENTS.md 规定“资产账户识别统一走 `AssetAccountRules`”，但实测全仓 `AssetAccountRules` 仅被 2 个账单导入器调用 4 次**（`WeChatAlipayStatementImporter`、`UniversalBookkeepingImporter`）；自动记账 `DecisionEngine` 与旧无障碍 Handler 全部仍走 `AutoAssetManager` |
| 统一自动记账引擎 | `AutoAccountingEngine`（1435）、`AutoAccountingPolicy`、`AutoAccountingClassifier`、`DecisionEngine`、`AutoAccountingBatchProcessor`、`automation/AccountingHistoryProvider` | 统一入口 `process/processAsync/processDrafts`；实时自动识别一律产出 `CONFIRM_POPUP` 确认项；非实时/草稿入口仍有 `AUTO_POSTED` 分支 |
| 交易指纹与去重（多层） | `TransactionFingerprintStore`（1267，SP 短窗/精确表 + Room `auto_track_fingerprints` 表 + HMAC）、`TransactionDedupEngine`（Kotlin，`findPotentialDuplicatesSync` 合并）、`TransactionImportDedup`（导入分桶索引）、`PaymentVisitTracker`、`AutoTrackConfirmQueue`、`AutoTrackConfirmRecoveryStore`（AES-GCM Keystore 加密快照） | 去重与防重至少分布在 6 处，规则窗口与键构成各不相同，互相掩盖/冲突（详见 `PERFORMANCE_ARCHITECTURE.md`） |
| 数据层 | `database/`（22 个实体、18 个 DAO）、`FinanceViewModel` | Room v48，WAL，自定义 4 线程固定池 `databaseWriteExecutor`（被 34 个文件引用 95 处，既跑 DB 事务也跑非 DB 逻辑）；`Transaction` 有 **12 个索引**；`app/schemas/com.example.budgetapp.database.AppDatabase/` 存有 28~48 中的 **21 个 schema JSON**（最高 48） |
| OCR 与截图 | `OfflineScreenshotRecognizer`、`ScreenshotOcrHelper`、`OnnxOcrEngine`、`ScreenOcrFallback`、`OcrLayoutReconstructor`、`OcrFieldPostProcessor`、`OcrTemplateRefiner`、`capture/ScreenshotBubbleWatcher`、`ScreenCaptureService` | 优先级：LSPosed HyperAI（开启且可用时）→ PP-OCRv6 Small ONNX（组件包已安装时，`OnnxOcrEngine` 单例持有 det/rec `OrtSession`）→ ML Kit 兜底（每次 `getClient` 用后 `close()`）；无障碍截屏 OCR 有 600ms 间隔、8s 同页冷却、30s 失败退避与持久化退避；截图气泡观察者默认关闭 |
| 短信/通知/小爱 | `SmsBillReceiver`、`SmsBillParser`、`SmsRuleEngine`（`sms_rules.json` 约 921 条）、`PaymentNotificationListenerService`、`xiaoai/XiaoAiBillReceiver` | 短信默认关闭、后台线程解析后走 `AutoAccountingEngine`；通知监听主线程做本地规则/字段提取后走引擎并 `openConfirmPopup` |
| 分类向量学习 | `vector/`（`BgeEmbedder`、`BgeTokenizer`、`CategoryPredictor`、`CategoryVectorStore`、`VectorLearningPipeline`、`VectorLearningQueue`） | 默认由 `VectorConfig.isEnabled` 控制，启动延迟 1.2s 后异步预热，保存账单后异步入队学习（`VectorLearningQueue.enqueueSaved`） |
| 备份/同步/导入 | `BackupManager`（4432 行）、`importbatch/`（含 PDF 银行流水解析、批次撤销）、`util/statement/`、`SimpleExcelReader/SimpleXlsxWriter`、`jxl` | WebDAV 自动上传（3s 防抖、15s/60s 重试、脏标记补传、tmp+MOVE 原子替换）默认关闭；15 个以上 `importFromXxx` 导入实现集中于 `BackupManager` |
| 保活与后台 | `KeepAliveService`、`KeepAliveController`、`KeepAliveSettings`、`AccessibilityGuardWorker`、`RecurringTransactionWorker`、`AssetReminderWorker`、`DailyInterestService`（BroadcastReceiver）、`PrivilegedKeepAliveHelper` | 常驻前台保活（默认由 `KeepAliveSettings` 控制）、15min 无障碍守护 Worker、1h 周期记账 Worker、1 天资产提醒 Worker、每天 01:00 `RTC_WAKEUP` 计息闹钟 |
| UI 层 | `MainActivity` + `MiuixMainShell.kt`（Compose 主壳，`AnimatedContent` 切 Tab，仅当前页在组合中）+ `miuix/`（约 90 个文件）+ `ui/`（32 个 Java Activity） | 混合架构：主界面走 Compose Miuix，部分旧 Activity 仍 XML View + 全局 `MiuixViewStyler` 遍历 View 树改样式 |
| 其他内置子系统 | `mcp/`（本地回环 HTTP JSON-RPC MCP 服务，默认关闭）、`xposed/` + `xiaoai/` + `hyperai/`（LSPosed 模块 Hook 小爱/系统识图）、`pack/FeaturePackManager`（按需下载 OCR/模型运行时包） | 与主 App 同进程运行（MCP 默认同进程启动） |

---

## 6. 核心调用关系（总览，详细图见 `PERFORMANCE_ARCHITECTURE.md`）

### 6.1 实时自动记账主链路

```
AccessibilityEvent (typeWindowStateChanged / typeWindowContentChanged, notificationTimeout=100ms)
  └─ SelectToSpeakService.onAccessibilityEvent() [主线程]
       ├─ 本应用/SKIP_SYSTEM_PACKAGES/AssistantConfig.isEnabled/AutoTrackPackagePolicy.shouldMonitorPackage 过滤
       ├─ 微信 TYPE_WINDOW_STATE_CHANGED → detectWeChatVerifyTransitionFromEvent [主线程同步遍历有界节点]
       └─ scanPending 去抖（快渠道 80ms 防抖/180ms 最小间隔；其他放行包 200ms/500ms）→ handler.postDelayed(scanRunnable)
            └─ scanRunnable.run() [主线程]
                 ├─ AccessibilityRootSelector.pickBestRoot()（getWindows + 窗口打分，最多 60 节点/窗口打分）
                 ├─ SensitivePageGuard.detectSensitiveNode()（上限 2500 节点/64 层，每节点 7 项属性 + 短语扫描）
                 ├─ [可选] 日志开关开启 → logNodeTreeSnapshot()（上限 1200 节点）
                 ├─ parserRegistry.dispatch()（支付宝 4 / 微信 preScan+12 / 拼多多 2 / 抖音 1 / 美团 1 / 京东 1 / 通义 1 / 云闪付 2 / 抖省省 1 / 淘宝 1 个回调）
                 │     └─ 任一 Handler 命中 → 各字段校验后 postConfirmWindow()/deliverUnifiedBill() → AutoAccountingEngine
                 ├─ 未命中 → tryUnifiedPipeline()（NodeTextCollector.collectBoth 有界采集 400 行/1200 节点）
                 │     └─ text 非空 → submitUnifiedParse() 投递 UNIFIED_PARSE_EXECUTOR（单线程）并返回 true
                 │            └─ ParsedBill.Parser.parse()（失败且 valueLines≠rawLines 时可能 parse 第 2 次）
                 │                 └─ handler.post 回主线程 finishUnifiedParse()
                 │                      ├─ bill 有效 → deliverUnifiedBill()（同页签名抑制）→ AutoAccountingEngine.processAsync()
                 │                      └─ bill 无效 → channel.hasBillSignal / BankDetailRules 判断 → OCR 兜底 或 resumeTrailingScanAfterUnifiedPipeline()
                 │                                           └─ 再次 pickBestRoot + tryCustomA11yRules(user/builtin) + scanAndAnalyze()
                 └─ （仅 text 为空且统一管道返回 false 时当场执行）tryCustomA11yRules(user/builtin) → scanAndAnalyze()
```

进入 `AutoAccountingEngine.processAsync` 后：

```
AutoAccountingEngine.EXECUTOR [固定 2 线程，无界队列]
  └─ process()
       ├─ claimRecentRequest()（sourceKind + raw.hashCode，30s 窗口，工作线程内才判重）
       ├─ buildLocalRef()：NormalizedTransaction → toLegacyParsedBill() 反向转 ParsedBill
       │     → reconcileDiscountedPageAmount()（再次 findAmountCandidates）
       │     → DecisionEngine.decide()（LocalAutoTrackRulePack 多层正则 + AiCategoryRuleManager 规则 + MerchantCategoryMemory + AutoAssetManager.matchAsset）
       ├─ （仅 imageBytes 非空且未直接得解析结果/开启 AI 时）同步 OCR / AI 分类
       └─ processOne() → prepare() → TransactionFingerprintStore.isPersistedDuplicate() [Room 查询]
             → reserve() [SP commit] → realtimeConfirm 分支 releaseQuietly() [SP commit]
             → buildConfirmItem() → callback [在 Engine 工作线程触发]
                  └─ 调用方 handler.post 回主线程 SelectToSpeakService.openConfirmPopup()
                       ├─ 同页签名 / 跨来源金额+方向 120s 抑制 / AutoTrackConfirmQueue(上限100) 查重
                       ├─ persistConfirmationRecovery() → Keystore AES-GCM 加密 + SP commit [主线程]
                       └─ presentConfirmPopup() → startActivity(AutoTrackConfirmActivity)
                            └─ Compose MiuixAutoTrackConfirmScreen（加载分类、2 次资产 SQL 查询等）
                                 └─ 用户点保存 [主线程 onClick]：persistActiveConfirmationRecovery()（加密+commit）
                                      + 指纹 build + isDuplicateExcludingReservation() [主线程同步]
                                      → saveTransactionToDatabase() [databaseWriteExecutor]
                                           → persistTransactionSyncInternal()：Room runInTransaction
                                                ├─ isPersistedDuplicate()（事务内查 Room）
                                                ├─ TransactionDedupEngine.tryMergeAutoDuplicateSync()（±3min 合并，查 findPotentialDuplicatesSync）
                                                ├─ insertAndReturnId + 资产余额更新 + recordInDatabase(指纹)
                                                └─ 提交后：MerchantCategoryMemory.remember、标签记录、向量学习入队、updateAllWidgets、triggerAutoUploadIfEnabled、超级岛通知
```

---

## 7. 现有测试体系与 CI 现状

### 7.1 测试数量与分布（只读统计，本次未运行任何测试）

- **JVM 单元测试**：`app/src/test/` 下跟踪测试文件 **128 个**，`@Test` 注解总数约 **940 个**（不含 `ExampleUnitTest` 占位外的辅助类 `ReplayEvaluator.java` 等）。覆盖了：
  - 解析与语义：`TransactionAmountResolverTest`、`TransactionStatusResolver` 相关、`AmountRules`/`TimeRules`/`LabelValueExtractor`/`MerchantNameFilter`、`ParsedBill` 相关、`NormalizedTransaction` 相关、`CategoryGoldenSetEvaluationTest`、`CategoryTreeMapperCoverageTest`、`ReplayEvaluationTest`（回放评估）等；
  - 规则与门控：`AutoTrackFourDefensesTest`、`DecisionEngine`/`AutoAccountingPolicyTest`、`A11yRuleEngineTruncationTest`、`A11yRuleModelsTest`；
  - 数据规则纯逻辑：预算 `BudgetMath`/`MonthlyBudget`、摊销、资产规则 `AssetAccountRulesTest`、批量删除白名单、报销/存钱计划纯计算、导入去重 `TransactionImportDedupTest`、银行 PDF 解析测试集、OCR 后处理/模板/裁剪纯逻辑等。
- **仪器测试 `androidTest`**：仅 **5 个文件**：
  - `ExampleInstrumentedTest.java`（占位）
  - `AppDatabaseMigration44To45Test.java`、`45To46Test`、`46To47Test`、`47To48Test`（仅覆盖 44→48 四段迁移）
  - **没有任何** Service/无障碍测试、Compose UI 测试、RecyclerView/列表滚动测试、备份/导入端到端数据库测试、OCR 真机测试或性能测试。
- **性能测试与基准设施**：`settings.gradle.kts` 无 `:benchmark` 模块，`build.gradle.kts` 无 `androidx.benchmark` 依赖，无 Macrobenchmark、无 Baseline Profile 生成测试、无 SQL `EXPLAIN QUERY PLAN` 测试、无启动/内存/电池基准。

### 7.2 CI 工作流与实际副作用审查（未触发任何工作流）

| 工作流文件 | 触发条件 | 实际 Job 与副作用 | 本次审计结论 |
| --- | --- | --- | --- |
| `.github/workflows/android-ci.yml`（名为 `Build & Publish Signed Release`） | **仅 `workflow_dispatch`**（手动输入 tag/prerelease/notes），非 push 自动跑 | 单 job `release`：`contents: write` 权限；写 `booka-release.jks` 与 `keystore.properties`（来自 Secrets）；`sed` 修改 `versionName`；生成 `release_notes.md`；执行 `./gradlew :app:testDebugUnitTest :app:assembleRelease --no-daemon`；用 `softprops/action-gh-release` 发布正式 GitHub Release；最后可能 `git commit` + `git push` 回推版本同步提交 | 本质是**发布流水线**（名字易误导为普通 CI）。绝不可为了验证测试而触发 |
| `.github/workflows/autotrack-v2-tests.yml`（`AutoTrack V2.0 Unit Tests`） | **仅 `workflow_dispatch`**（注释明确“Tests are manual-only by request. Code pushes must not start the full unit-test suite”） | 单 job `unit-tests`：`ubuntu-latest`、JDK21、SDK `platforms;android-37.0`，执行 `./gradlew :app:testDebugUnitTest --no-daemon --stacktrace`（`TZ=Asia/Tokyo`），上传报告 artifact | **用户明确禁止运行**历史链接 `actions/runs/51270547072/job/158374176797` 及对应 `unit-tests` Job；本次**完全不触发**，本地也不运行 `:app:testDebugUnitTest` |
| `.github/workflows/pages.yml` | `push` 到 `dev/main`/`main` 且变更 `website/**` 或自身，或手动 | 部署 GitHub Pages | 本次不改文件提交，不触发 |

**CI 测试缺口**：即便手动触发测试工作流，也只运行 JVM `testDebugUnitTest`，**不运行任何 `androidTest`（包括已有的 4 个 Room 迁移测试）**，不跑 lint、不跑性能基准。

### 7.3 历史测试/构建日志旁证（非本次执行、非性能数据）

仓库根目录存在多份未跟踪或历史遗留日志（仅只读查看尾部，**不能视为当前 `fe1c3378` 的验证结果**）：

- `test-all.log`（文件修改时间 2026-12-20 03:44）：`:app:testDebugUnitTest` `BUILD SUCCESSFUL in 11s`。
- `test-all-fix.log`（文件修改时间 2026-12-23 00:47）：`:app:testDebugUnitTest` `BUILD SUCCESSFUL in 8s`。
- `build-release-20261223-fix.log`（文件修改时间 2026-12-23 10:22）：`:app:assembleRelease` `BUILD SUCCESSFUL in 2m 41s`，含多条 `R8: An error occurred when parsing kotlin metadata` 警告。
- 上述日志时间均早于当前 HEAD（2026-12-26 15:30），只能说明该代码库在较早快照上曾通过单测/Release 打包，**不能据此宣称当前 HEAD 测试通过**。当前 HEAD 的测试通过率：**待授权后在隔离环境本地实测**（且按项目纪律须用户明确要求后才执行）。

---

## 8. 初步识别的潜在性能风险（详见专项报告）

1. **无障碍主线程高 IPC 密度与重复遍历**：主线程在每次扫描做敏感页全树属性扫描 + 最多十余个渠道 Handler 各自展平/采集同一节点树 + 统一管道采集；大量节点对象在 API 26–32 上未 `recycle()`，部分递归无深度上限（`PERF-001`、`PERF-004`）。
2. **去重机制相互冲突**：外层“金额+方向 120s”粗键防重误杀真实同额交易，内层确认保存事务里“±3 分钟同额合并”又会吞掉已确认的真实账单并跳过余额变动（`PERF-002`、`PERF-003`）。
3. **非账单页全量正则解析空转与规则延后**：统一管道文本非空即全量解析、失败再解析一次，之后才检查是否有账单信号；用户自定义规则被异步链延后且每次抓 180 节点快照（`PERF-005`、`PERF-007`）。
4. **跨线程池同步阻塞查库与账户双轨**：`AutoAssetManager.matchAsset` 用 `CountDownLatch(500ms)` 跨池等 SQL，循环按 hint 多次查库，超时丢弃结果；规范的 `AssetAccountRules` 未接入自动记账主链（`PERF-006`）。
5. **主线程加密落盘与 SP commit 锁竞争**：确认恢复快照在弹窗展示、`ON_PAUSE`、保存点击等主线程路径做 Keystore AES-GCM 与同步 `commit()`；指纹 SP 也在锁内 `commit()`（`PERF-008`、`PERF-009`）。
6. **数据库写放大与低效 SQL**：12 个索引维护成本、低选择度 `type` 索引被 `findPotentialDuplicatesSync` 扫描、资金明细 OR 查询、关键词前导 `LIKE '%...%'`、全账本 LiveData 重查（`PERF-003`、`PERF-012`、`PERF-013`）。
7. **UI 宽窗口与多页预加载重查/重算**：首页一次订阅约 7 个月全列数据且任意表变动失效年缓存；明细/统计 Pager 预加载页重复订阅与聚合（`PERF-014`、`PERF-015`）。
8. **后台与同步放大**：WebDAV 自动同步全量内存打包多份拷贝与重复 HTTP 握手（默认关）、周期 Worker 过度使用 `UPDATE`、每日 `RTC_WAKEUP` 重设、Miuix 12 个新小组件不参与即时刷新只靠 30min 周期（`PERF-011`、`PERF-017`、`PERF-018`、`PERF-020`）。

---

## 9. 审计覆盖范围声明

### 深度阅读核心方法级源码（行号级引用）
`MyApplication`、`MainActivity`、`AndroidManifest.xml`、无障碍 XML 配置、`build.gradle.kts` / `settings.gradle.kts` / `libs.versions.toml` / `gradle.properties`、3 个 CI YAML；`SelectToSpeakService`（字段、注册表、`scanRunnable`、事件入口、`tryCustomA11yRules`、统一管道全链、根节点/敏感检测/采集协作类、确认队列与恢复、弹窗快照、入库与转账持久化、销毁清理，以及 20 余个渠道 Handler 的遍历与正则模式抽样+全量静态扫描）、`AccessibilityRootSelector`、`SensitivePageGuard`、`NodeTextCollector`、`PaymentVisitTracker`、`AutoTrackPackagePolicy`、`AutoTrackConfirmQueue`、`AutoTrackConfirmRecoveryStore`、`TransactionFingerprintStore`、`A11yRuleRepository`（缓存/加载段）、`A11yRuleEngine`（全文件）、`ParsedBill.Parser`（主体段）、`AmountRules`/`OcrLineCleaner`/`LabelValueExtractor`（模式与主体）、`TimeRules`（TimeExp 加载与预算保护）、`AutoAccountingEngine`（主处理链、`processOne`/`prepare` 前中段、`buildLocalRef`、`claimRecentRequest`）、`DecisionEngine`（分类主链与账户解析段）、`AutoAssetManager`（全文件）、`AssetAccountRules`（调用点全量核查）、`AiCategoryRuleManager`（加载与匹配段）、`LocalAutoTrackRulePack`（规则匹配入口/正则编译点检索）、`AppDatabase`、`TransactionDao`、`Transaction`、`AutoTrackFingerprintDao`、`TransactionDedupEngine`（主链段）、`TransactionImportDedup`（索引段）、`FinanceViewModel`（构造、LiveData、保存与触发器段）、`MiuixMainShell`、`MiuixRecordPage`（订阅与预算段）、`MiuixDetailsPage`（Pager 与分组汇总段）、`MiuixStatsPage`（数据订阅与聚合段）、`MiuixAutoTrackConfirmScreen`（初始化/资产加载/恢复观察/保存按钮段）、`KeepAliveService`、`KeepAliveController`、`AccessibilityGuardWorker`、`RecurringTransactionWorker`、`AssetReminderWorker`、`DailyInterestService`、`RecurringTransactionManager`（激活段）、`PaymentNotificationListenerService`、`SmsBillReceiver`、`ScreenshotBubbleWatcher`、`ScreenshotBubbleSettings`、`OfflineScreenshotRecognizer`、`ScreenshotOcrHelper`（主链与 finally）、`OnnxOcrEngine`（session 与推理分配段）、`ScreenOcrFallback`（节流与截屏回收段）、`BackupManager`（自动同步链、WebDAV 上传与 `populateV9Data`、导入入口方法索引）、`SecretStore`、`LogRedactor`、`AutoTrackLogManager`（初始化/捕获/落盘/读取段）、`WidgetUtils`、`TodaySummaryWidget`、`MiuixSummaryWidgets`、`MiuixWidgetEngine`（背景与部分绘图段）。

### 部分覆盖 / 未逐行审计模块（明确标注，避免宣称全量审计）
- **15 个以上 `importFromXxx` 第三方账单导入方法的逐行循环细节**：仅审查了入口签名、长度跨度、共享去重索引与写库事务段，未逐行核对每种第三方格式所有列解析分支。
- **AI 云端客户端**（`AiAccountingClient.java` 1021 行、`AiChatActivity.java` 2333 行、`MobiInferClient`、AutoTrackAiRefiner）：确认其在实时自动记账中默认不由首轮自动触发（`allowAiClassification` 默认 false，确认页 AI 按钮由用户点击触发），未逐行审计其流式读取/重试/Token 计算。
- **MCP 服务 1859 行中的全部工具 SQL** 与 `McpLedgerTools.java`（1036 行）：仅审查生命周期、线程池、accept 超时与权限/工具清单，未逐个审计 20 余个工具的 SQL 计划。
- **向量模型内部**（`BgeEmbedder`、`BgeTokenizer`、`CategoryPredictor` 推理数值循环）：确认了单例、异步预热与队列封装，未逐行审计 tokenizer/推理矩阵计算热点。
- **LSPosed Hook 类**（`xposed/AicrHook` 等）与被 Hook 的目标 App 进程内行为：属于注入其他进程运行的代码，不影响 Booka 主进程基准口径，未纳入主进程性能数据。
- **AA 云同步 `aa-sync-worker/`（TypeScript Cloudflare Worker）** 与 `website/` 静态站点：非 Android 运行时，未做代码级性能审计。
- **运行时性能指标**：本次无真机连接测试、无 Profiler/Perfetto 实测、未运行 benchmark；所有运行时延迟、内存、耗电数据在 `PERFORMANCE_BASELINE.md` 中一律标为 **待测**。

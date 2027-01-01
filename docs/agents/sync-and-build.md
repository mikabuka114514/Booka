# 代码规范、WebDAV 同步与构建发布细则

> 拆分自仓库根目录 [AGENTS.md](../../AGENTS.md)，保留全文无损约定；修改 WebDAV 自动同步、发布打包、正式签名、版本亮点或遵循代码/提交流程时请先阅读本文档。

## 关键约定

### 代码规范
- Java/Kotlin 编译目标：`app/build.gradle.kts` 的 `sourceCompatibility` / `targetCompatibility` 为 `JavaVersion.VERSION_21`、Kotlin `jvmTarget` 为 `JVM_21`；业务代码使用 Java 8+ 常规语法特性与 minSdk（26）可用的 Android/JDK API，避免未启用 desugaring 的高版本专属 API
- 遵循 Android 开发最佳实践
- 数据库操作必须在后台线程执行
- UI 更新必须在主线程

### UI 规范
- Fragment 用于主要界面
- Activity 用于独立功能页面
- 使用 Material Design 组件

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

## 开发流程

1. **需求分析**: 明确功能需求和验收标准
2. **设计方案**: 确定技术方案和实现路径
3. **编码实现**: 按照规范编写代码
4. **测试验证**: 功能测试和问题修复
5. **代码提交**: 提交代码并更新文档

> 不主动向上游仓库发起 PR，由开发者定期批量提交；本地 `build.cmd` 与 `gradle.properties` 不纳入 git 提交。
> 本仓内修复与审查改动优先走分支 → 开 PR（主开发者发起时可直接批准并合并，作为改动留档）→ 同步 `dev/main`；每轮重要排查/修复建议在 `docs/` 留底 MD（含改动、验证级别与遗留风险，禁止含本机绝对路径/用户名/密码）。
> Release 发版走 `.github/workflows/android-ci.yml`（`workflow_dispatch`），触发前先核对远端 Release tag 序列（无 `v` 前缀，如 `5.1.0` → `5.1.1` → `5.1.2` → `5.1.3`）；本地 `.\build.cmd :app:assembleRelease` 仅用于试测打包。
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
- 本机默认 `PATH` JDK 不是 JDK 21，直接运行 `.\gradlew` 会报 `无效的源发行版：21`。**统一使用 `.\build.cmd`**（内部已设置 `JAVA_HOME=<JDK 21 目录>` 与 `ANDROID_HOME=<Android SDK 目录>`）：
  - Debug 构建：`.\build.cmd`（等价 `:app:assembleDebug`）
  - 正式签名 Release 构建：`.\build.cmd :app:assembleRelease`（产物在 `app/build/outputs/apk/release/`）
  - 单元测试：`.\build.cmd :app:testDebugUnitTest --tests "<类全名>"`
- 在受限沙箱环境下访问 `<Gradle 缓存目录>` 可能报拒绝访问；需要时使用 `BypassSandbox: true` 运行 Gradle。
- 正式签名配置文件 `keystore.properties` 与 `booka-release.jks`（alias: `booka`）已在 `.gitignore` 中忽略：**禁止提交到 git，禁止在日志或回复中打印/保存密码**。
- 版本亮点 `app/src/main/assets/release_highlights.json`：发布工作流在打包前自动执行 `.github/scripts/sync_release_highlights.py <tag> release_notes.md` 补齐当前版本条目（已有手写条目优先保留），并在同步 README/官网时一并提交回仓库；本地想提前生成条目可在仓库根目录运行 `python .github/scripts/sync_release_highlights.py v4.2.4 [release_notes.md]`。`ReleaseHighlightsTest` 会校验内置文件包含当前 `versionName`。

# 布卡记账 (Booka)

> **本地优先（Local-First）的 Android 原生个人与多人财务管理应用**

布卡记账采用 **Kotlin + Java** 混合开发，深度融合 **Jetpack Compose + Miuix 澎湃风格双主题引擎**、**本地离线向量推理自动记账**、**多模态 AI 智能记账** 以及 **免账号端到端加密（E2EE）AA 多人协同记账**。

- **开源仓库**：[https://github.com/mikabuka114514/Booka](https://github.com/mikabuka114514/Booka)
- **辅助软件（Shizuku）**：[123 网盘链接](https://www.123pan.com/s/Ih5uVv-nYapd.html)

**快速导航**：[项目速览](#项目速览) · [核心特性](#核心特性) · [默认状态与权限](#默认状态与权限) · [AA 同步服务端](#aa-多人同步服务端可选) · [项目结构](#项目结构) · [本地构建](#本地构建与开发) · [开源致谢](#开源致谢)

## 项目速览

| 项目 | 说明 |
| :--- | :--- |
| 应用包名 | `io.github.poorka.booka` |
| 代码命名空间 | `com.example.budgetapp`（与 `applicationId` 解耦） |
| 系统要求 | Android 8.0+（`minSdk 26` / `targetSdk 36`） |
| 开发语言 | Kotlin + Java |
| 核心框架 | Jetpack Compose、Miuix、Room、ONNX Runtime |
| 数据策略 | 本地优先，零广告、零统计追踪 SDK |

## 核心特性

### 1. Miuix 澎湃风格视觉与实时 GPU 毛玻璃

- **双主题架构**：基于 [compose-miuix-ui/miuix](https://github.com/compose-miuix-ui/miuix) 与 [chrisbanes/haze](https://github.com/chrisbanes/haze) 深度定制，同时完整保留传统 Material 主题，可随时自由切换。
- **自定义背景**：支持独立配置**日间 / 夜间双壁纸**（仅设置单壁纸时自动锁定对应明暗模式）。
- **实时 GPU 毛玻璃**：日历卡片、预算目标、资产列表、悬浮胶囊底栏、顶栏渐进模糊以及所有弹窗与系统悬浮窗，在 Android 12+ 设备上均由 `RenderNode + RenderEffect` 实时采样底层壁纸。
- **细节与交互**：支持纯黑 OLED 暗黑模式、Android 12+ 莫奈动态取色、层级滑动视差转场、按控件细分（导航栏、日历、选择器、开关等）的物理触感反馈，以及隐藏标题栏设置入口的「极简模式」。

### 2. 三态手势日历与多维度收支追踪

- **三态手势日历**：支持「周历 / 标准月历 / 拉伸月历」三阶段跟手滑动折叠与展开，集成 `lunar-java` 农历、干支纪年与节假日显示，年月视图平滑过渡。
- **多维收支视图**：按日 / 月查看收入、支出、结余及加班工时与薪资（可一键隐藏加班元素），支持二级分类、自定义标签、账单照片备注与撤回保护。

### 3. 多账本与 AA 多人端到端加密记账

- **独立多账本**：开启「多账本」后，长按底部导航栏「记账」图标即可切换或管理账本；普通账本支持自定义名称、描述及是否计入虚拟「总账本」汇总。
- **AA 账本闭环**：
  - 强制不计入个人「总账本」，避免多人旅行 / 合租垫付流水干扰个人收支统计。
  - 支持 **均摊 / 按金额 / 按权重** 三种分摊方式，内部统一以「分」为单位整数运算并自动分配余数，零精度误差。
  - 按当前设备认领的成员视角区分 **「我买单（绿色应收）」「我参与（橙红应付）」「未参与」**，支持最少转账次数的最优清账方案，并可一键将净额结转入个人账本。
- **免账号 E2EE 云同步**：
  - 无需注册账号，房间成员与账单在客户端经 **AES-256-GCM** 加密后再同步至云端；解密密钥仅附带在邀请链接锚点（`#k=`）与二维码中，不经过服务器，服务端只中转和暂存密文（连续 90 天无活动自动回收）。
  - **一码双用**：好友用微信 / 浏览器扫码即可免装 App 只读查看账单与应付金额；已安装 App 可在「多账本 → 加入 AA」中粘贴口令或从相册识码，认领既有成员视角或新建昵称共同记账。
- **自动化接管与 AI 批量导入**：
  - 在 AA 账本内开启「接管自动 / 静默记账」后，常规记账、控制中心磁贴及小爱 / 无障碍半静默弹窗会自动预选该 AA 账本（默认自己买单 + 全员均摊），记账页顶栏也会出现快捷进入该 AA 账本的群组按钮。
  - 支持在 AA 账本内通过 AI 识别聊天记录或账单截图，按日期自动归组并附带总金额备注一键批量导入。

### 4. 本地离线识别与多模态 AI 智能记账

- **无障碍自动记账（全程本地离线）**：
  - 监听已勾选消费应用的界面文本节点，结合内置 **ONNX Runtime + `BAAI/bge-small-zh-v1.5`** 中文文本向量模型与本地关键词规则引擎，无需联网即可识别金额、商户与账单分类，并自动匹配关联资产账户。
  - 兼容控制中心「快捷磁贴」记账与澎湃小爱 / 支付界面半静默接管。
- **本地识别数据**：
  - **自动记账规则库**：921 条银行短信规则（877 条解析 + 44 条营销过滤，覆盖 204 家银行 / 机构）、20 个支付 / 电商渠道路由，以及金额、时间、商户、银行正则、OCR 行清洗、标签 → 值配对提取、AutoTag（关键词 + 金额区间 → 分类）与表格列识别；已接入无障碍统一管道、银行短信广播（默认关闭，需用户授权短信权限）与「从其他表格导入数据（CSV，自动识别列）」入口。
  - **分类数据**：预设同义词 467 条支出 + 139 条收入，另含 1600+ 条高置信品牌 / 连锁 / 机构规则（仅写入用户当前启用的分类树）。
  - **分类优先级**：用户规则 > 平台显式「账单分类」字段 > 有效向量 / 明确模型分类 > 内置数据 > 渠道默认 / 泛化兜底。
  - **离线截图识别**：过滤整行按钮 / 券文案与「计入收支」等账单管理噪声；支持「已支付 35.00」「¥+200.00」「+0.01」等写法；覆盖体验金、奖励发放、收益到账等收入线索；「付款方式 红包」不会被误判为消费分类或收入。
  - 用户配置的分类关键字规则统一接入离线截图、小爱快速分类与无障碍确认窗，且始终优先；触发词按版本首次写入后，用户删除不会被升级写回。
- **多模态 AI 记账助手**：
  - 支持所有兼容 OpenAI 接口的模型服务（通义千问、DeepSeek、Kimi、豆包、智谱、Longcat 等），可分别为 **文本 / 视觉 / 音频** 配置独立模型与多组预设。
  - 支持自然语言描述、拍照 / 相册截图、语音输入识账，支持系统「分享」面板直接发送账单截图，以及自定义 AI 分类规则与系统提示词。

### 5. 资产、预算与长期规划

- **资产与负债体系**：支持现金、银行卡、信用账户、理财、负债、借出与分期管理，支持自定义 iconfont SVG 矢量图标与自动资产扣款 / 入账规则。
- **预算与周期规划**：支持月度总预算与分类预算进度条、储蓄目标跟踪、周期记账、自动续费到期提醒、多币种汇率换算。
- **信用卡免息期速查**：按信用账户的账单日与还款规则计算今天消费的免息天数、本期 / 下期账单日与到期还款日，并标出最长免息卡（账单日当天按本期账单保守处理，不含银行宽限期）。
- **资产快照与净资产趋势**：进入资产页或应用前台时节流记录当日各账户真实余额（同日幂等更新，不篡改历史日），按原币种分别汇总；趋势页提供资产、负债、净资产曲线，不编造汇率、不倒推假历史。
- **结构化存钱计划**：内置定额、365 天递增、52 周递增 / 逆向递减、12 / 36 存单与灵活目标；支持存入 / 取出 / 暂停 / 继续 / 归档。存入可选只记进度，或生成真实资产互转；到期仅提示，不会未经确认自动划款。

### 6. 效率工具箱

- **记账模板**：保存收支类型、分类、默认账户、标签、备注与不计预算设置；模板确认页仍可按实际修改金额，不自动入账。
- **桌面模板组件**：「快捷记账模板」展示最近使用的 3 个模板，点击仅打开已预填的确认页；保存、归档或使用模板后自动刷新。
- **多选批量编辑**：明细长按任意已生效账单进入批量管理；支持按关键字筛选、全选当前结果，批量修改分类 / 二级分类 / 标签 / 备注 / 不计预算。符合策略的简单收支可批量删除并保留 5 分钟进程内撤销，涉及报销 / 退款、周期、摊销、大件、存钱计划或复杂资产的账单自动跳过。
- **报销单分组与整单核销**：多张垫付账单归入同一报销项目，按账单原始日期 FIFO 分配一次到账；支持同币种校验、资产入账 / 仅核销、部分到账与整次撤销。单笔报销字段始终是唯一金额来源，报销单只做聚合与审计。
- **导入预演与批次撤销**：通用智能导入、微信、支付宝、小米钱包、Verifin、咔皮记账、小星记账先展示预演，确认后才写入；记录导入批次、文件哈希与账单指纹，可在「数据备份与恢复 → 导入批次管理」撤销未修改且无关联的账单。
- **预算对比与年度视图**：一页对比所选月预算、实际支出与上月，并汇总全年 12 个月；总额模式下可显式「沿用上月预算」或「设为默认月预算」。
- **独立“不计入收支统计”**：与「不计入预算」相互独立；统计页、明细 / 记录汇总、日历、标签 / 分类 / 单日详情、财务报表、账本摘要、桌面摘要组件与 AI 月度摘要均排除该标记，预算与资产余额不受影响。
- **统一入口与备份范围**：设置 →「效率工具箱」汇总效率能力；模板、存钱计划与明细、资产快照、报销单 / 明细 / 到账 / 分摊均已纳入手动 ZIP 与 WebDAV 备份（备份版本 v10，兼容旧备份）；导入批次不进入备份，覆盖式恢复会清空本机批次。

### 7. 数据备份与隐私安全

- **本地导出 / 导入**：支持 **ZIP / CSV / Excel**，可导入「一木记账」「蜜蜂记账」历史账单。
- **WebDAV 自动云备份**：兼容坚果云、Teracloud、Box 等；记账与资产变更后后台静默增量上传，支持照片备注纯本地目录备份。
- **应用级防护**：支持系统生物识别（指纹 / 面容）应用锁与「演示数据」沙盒模式。
- **本地优先**：所有个人数据默认本地存储，**零广告、零统计追踪 SDK**。

---

## 默认状态与权限

<details>
<summary><b>默认开关状态</b></summary>

| 模块 | 默认状态说明 |
| :--- | :--- |
| 多账本与 AA 同步 | 「多账本」默认关闭；「AA 接管自动/静默记账」默认关闭 |
| 自动记账与资产 | 「开启屏幕自动记账」关闭；「开启资产功能」开启；「开启自动资产」关闭 |
| 分类与界面 | 「开启二级分类」关闭；记账页默认显示「结余」；「隐藏加班」与「备注单行显示」关闭 |
| 预算、周期与币种 | 「预算管理」「周期记账」「自动续费」「开启货币单位（默认 ￥）」均默认关闭 |
| 备份与 AI | 「照片备份」「WebDAV 自动同步」「启用 AI 记账」均默认关闭，需用户主动配置后启用 |
| 主题与安全 | 主题默认「跟随系统」；「振动」默认开启；「极简模式」「生物识别锁」「演示数据」默认关闭 |

</details>

<details>
<summary><b>权限用途清单</b></summary>

- **无障碍服务**：读取已勾选消费应用的界面文本节点以触发自动记账（屏幕文本仅在本地处理，绝不上传）。
- **悬浮窗**：用于自动记账与快捷磁贴记账时的确认弹窗交互及后台保活。
- **通知与前台服务 / 自启动**：用于自动记账进程保活、实时状态提示及自动续费 / 周期记账提醒。
- **网络访问**：仅在用户主动启用 WebDAV 云备份、云端 AI 记账或 AA 多人同步时使用。
- **相机与存储 / 相册**：用于账单拍照备注、AI 截图 / 拍照识账、本地备份导出及相册识别 AA 邀请二维码。
- **麦克风录音**：仅在主动使用 AI 语音记账时录制音频并发送至用户配置的语音识别接口。
- **已安装应用列表查询**：仅用于在「记账助手设置」中展示本机应用供用户勾选监听对象，绝不上传。
- **生物识别**：仅在开启应用锁时调用系统指纹 / 面容验证接口，不读取或存储生物特征数据。

</details>

> **隐藏彩蛋**：在「关于 → 用户须知」页面长按「项目简介」卡片，可取消激活高级设置。

---

## AA 多人同步服务端（可选）

服务端模板位于仓库 [`aa-sync-worker/`](./aa-sync-worker)，基于 **Cloudflare Workers + SQLite Durable Objects**，个人免费额度即可满足日常多人出行与合租记账。

### 部署 Cloudflare Worker

完整步骤与注意事项见 [`aa-sync-worker/README.md`](./aa-sync-worker/README.md)，核心流程如下：

```bash
cd aa-sync-worker
npm install
cp wrangler.toml.example wrangler.toml
npx wrangler secret put SERVER_SECRET        # 必填：服务端 HMAC 私钥
npx wrangler secret put CREATE_ROOM_PASSCODE # 可选：建房口令
npm run deploy
```

- 在 `wrangler.toml` 中绑定自定义域名（国内直连建议，避免使用 `*.workers.dev`）；该文件已加入 `.gitignore`，切勿提交。
- 建议在 Cloudflare 控制台 `Security → Security rules → Rate limiting rules` 为 `POST /rooms` 添加速率限制。

### App 客户端配置

1. 打开 App → 开启「设置 → 多账本」→ 长按底部「记账」进入 **「多账本管理」**。
2. 点击右上角 **「AA 同步服务器」**（或 AA 账本页「多人同步」面板右上角 **「服务器」**）。
3. 填写自定义 Worker 域名（如 `https://<your-domain.example.com>`），若服务端设置了建房口令一并填写，保存即可（配置仅保存在本机）。

---

## 项目结构

```text
Booka/
├── app/                                      # Android 客户端主模块（compileSdk 37 / minSdk 26）
│   └── src/main/
│       ├── assets/                           # 词表、银行短信规则等内置资源
│       ├── java/com/example/budgetapp/       # 代码命名空间（applicationId 为 io.github.poorka.booka）
│       │   ├── aa/                           # AA 分账、AES-256-GCM 加密与同步引擎
│       │   ├── ai/                           # 多模态 AI 记账与提示词模板
│       │   ├── assets/                       # 资产每日快照与净资产口径
│       │   ├── batch/                        # 账单批量编辑与安全删除
│       │   ├── budget/                       # 月度 / 分类预算计算
│       │   ├── capture/                      # 截图记账悬浮窗监听
│       │   ├── database/                     # Room 实体、DAO 与多版本迁移
│       │   ├── entrytemplate/                # 记账模板校验与转换
│       │   ├── importbatch/                  # 导入批次管理与撤销
│       │   ├── keepalive/                    # 进程保活与自启动
│       │   ├── mcp/                          # MCP 本地服务
│       │   ├── metrics/                      # 统计口径计算
│       │   ├── miuix/                        # Miuix 主题、实时毛玻璃与 Compose 页面
│       │   ├── pack/                         # 离线识别组件包管理
│       │   ├── recognition/                  # 识别规则包与分类兜底
│       │   ├── reimbursement/                # 报销单与核销
│       │   ├── savingplan/                   # 存钱计划
│       │   ├── service/                      # 快捷磁贴、保活、计息与短信等后台服务
│       │   ├── ui/                           # 传统 XML 页面与 AI 记账入口
│       │   ├── util/                         # 分类、自动资产、WebDAV、导入导出与触感工具
│       │   ├── vector/                       # 本地向量推理
│       │   ├── viewmodel/                    # MVVM ViewModel 与 LiveData
│       │   ├── widget/                       # 桌面小组件
│       │   ├── xiaoai/                       # 小爱同学 / 支付弹窗半静默记账
│       │   └── xposed/                       # LSPosed / Xposed Hook 入口
│       ├── AndroidManifest.xml
│       └── res/                              # 布局、资源与权限配置
├── aa-sync-worker/                           # Cloudflare Workers 端到端加密同步后端
├── dist/packs/                               # 离线识别组件包说明与校验值
├── docs/                                     # 需求、设计与实现说明
├── build.gradle.kts
└── settings.gradle.kts
```

---

## 本地构建与开发

### 环境要求

- **JDK**：JDK 21
- **Android SDK**：`compileSdk = 37`，`minSdk = 26`，`targetSdk = 36`
- **构建工具**：Gradle Wrapper（内置，已配置阿里云与 Maven Central / Google / JitPack 镜像）

### 构建步骤

1. 克隆仓库并进入根目录：
   ```bash
   git clone https://github.com/mikabuka114514/Booka.git
   cd Booka
   ```
2. （可选）如需预置默认 AA 同步域名，可在根目录创建 `aa_sync.local.properties`（已加入 `.gitignore`）：
   ```properties
   AA_SYNC_HOST=https://<your-domain.example.com>
   ```
3. （可选）如需构建正式签名 Release 包，可参考 `keystore.properties.template` 与 `build.gradle.kts.signing-example` 配置签名信息。
4. 执行构建：
   ```bash
   # 编译 NPU 版 Release APK（骁龙 Hexagon HTP 加速，仅 arm64-v8a）
   ./gradlew assembleNpuRelease

   # 编译通用版 Release APK
   ./gradlew assembleStandardRelease

   # 安装 NPU 版 Debug 到已连接的设备
   ./gradlew installNpuDebug
   ```
5. 离线识别模型与原生库按需下载：组件包、校验值与自定义静态源说明见 [`dist/packs/README.md`](./dist/packs/README.md)。

---

## 开源致谢

感谢以下优秀开源项目对本应用的支持（完整列表可在 App 内「设置 → 关于 → 开源许可」查看）：

- [Miuix (compose-miuix-ui)](https://github.com/compose-miuix-ui/miuix) — Apache 2.0
- [Haze (chrisbanes/haze)](https://github.com/chrisbanes/haze) — Apache 2.0
- [Jetpack Compose & AndroidX](https://developer.android.com/jetpack) — Apache 2.0
- [ONNX Runtime](https://github.com/microsoft/onnxruntime) & [BAAI/bge-small-zh-v1.5](https://huggingface.co/BAAI/bge-small-zh-v1.5) — MIT
- [OkHttp](https://square.github.io/okhttp/) & [ZXing](https://github.com/zxing/zxing) — Apache 2.0
- [MPAndroidChart](https://github.com/PhilJay/MPAndroidChart) & [Apache POI](https://poi.apache.org/) — Apache 2.0
- [lunar-java](https://github.com/6tail/lunar-java) — MIT ｜ [AndroidSVG](https://github.com/BigBadaboom/androidsvg) — Apache 2.0 ｜ [Shizuku API](https://github.com/RikkaApps/Shizuku-API) — Apache 2.0
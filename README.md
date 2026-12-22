<div align="center">

<img src="app/src/main/res/drawable-nodpi/ic_app_icon.png" width="112" height="112" alt="布卡记账 · Booka" />

# 布卡记账 · Booka

**本地优先的 Android 记账应用：自动记账、AI 助手、AA 分账，账本始终在你自己手里。**

[![Version](https://img.shields.io/badge/version-4.3.1-6C5CE7?style=flat-square)](https://github.com/mikabuka114514/Booka/releases)
[![Android](https://img.shields.io/badge/Android-8.0%2B-3DDC84?style=flat-square&logo=android&logoColor=white)](https://developer.android.com)
[![ABI](https://img.shields.io/badge/ABI-arm64--v8a-FF6B6B?style=flat-square)](https://developer.android.com/ndk/guides/abis)
[![UI](https://img.shields.io/badge/UI-Jetpack%20Compose%20%2B%20Miuix%20OS4-4285F4?style=flat-square)](https://github.com/compose-miuix-ui/miuix)
[![Local-First](https://img.shields.io/badge/Data-Local--First-2ECC71?style=flat-square)](#数据备份与隐私)

[下载安装](#下载与安装) · [功能地图](#功能地图) · [自动记账](#自动记账四条通道) · [AA 分账](#aa-多人记账与端到端加密) · [源码构建](#从源码构建) · [项目结构](#项目结构)

</div>

---

## 这是一个什么样的 App

布卡记账是一款 Android 原生个人财务应用。它不要求注册账号，不内嵌广告，也不依赖任何云端服务才能记账：账单、资产、预算和分类规则默认都保存在本机 Room 数据库里，核心功能断网可用。

在此之上，它把「记账很麻烦」这件事拆成了几条自动化通道——无障碍读屏、银行短信、系统截图、澎湃小爱——并配了一套本地规则引擎与离线向量模型；只有在你主动配置后，AI 与云端同步才会参与进来。

三条设计原则：

- **账单属于用户**：本地优先，云备份、AI、多人同步均为可选项，默认关闭。
- **自动化必须可解释**：每条自动账单都带来源与置信度，高风险场景一律弹确认，而不是悄悄写库。
- **体验不将就**：统一的 Miuix OS4 液态玻璃界面、三态手势日历、实时资产快照，记账工具也可以有原生质感。

> 当前版本 **4.3.1**（versionCode 125） · 数据库 schema **v44** · 包名 `io.github.poorka.booka`
>
> 本项目基于 [cypressincloud/Tally](https://github.com/cypressincloud/Tally) 进行个人二次开发，在此感谢原作者的开源贡献。

---

## 功能地图

| 模块 | 能做什么 |
|---|---|
| **记账** | 收入 / 支出 / 转账 / 分期 / 报销，三态日历，多账本，模板，周期记账，批量编辑与撤销 |
| **自动记账** | 无障碍 + 本地向量、银行短信、截图 OCR、澎湃小爱 / 小米钱包 Hook 四条通道 |
| **AI 助手** | 文本 / 图片 / 语音记账与查账问答，AI 功能中心（周期支出、报销候选、语义去重、规则优化），兼容任意 OpenAI 风格接口 |
| **资产** | 现金、银行卡、信用、理财、负债、借出、分期；每日真实快照与净资产趋势；信用卡免息期 |
| **预算** | 月度总预算、分类预算、预算对比、年度视图、今日预算组件 |
| **存钱与目标** | 储蓄目标，365 天递增、52 周递增 / 递减、12 / 36 存单等结构化存钱计划 |
| **统计** | 收支趋势、分类占比、标签、大件摊销、年度热力图、离线财务体检报告 |
| **多人分账** | AA 账本、三种分摊、最少转账清账、端到端加密同步与免安装 H5 查账 |
| **数据** | ZIP / CSV / Excel / 银行账单 PDF 导入，ZIP / CSV 导出；WebDAV 自动备份、照片本地备份、生物识别应用锁 |

---

## 下载与安装

- **发布页**：[github.com/mikabuka114514/Booka/releases](https://github.com/mikabuka114514/Booka/releases)
- **系统要求**：Android 8.0（API 26）及以上
- **安装包**：仅 `arm64-v8a`，不包含 32 位与 x86 原生库
- **版本策略**：Release 附件仅提供单一版本（CPU ONNX Runtime + ML Kit 中文 OCR，面向所有 arm64 设备）

首次启动会进入引导页，可以按需选择预设分类、是否开启二级分类、月度预算、极简模式与多账本。所有自动化能力（无障碍、短信、截图、AI、WebDAV）都需要在设置里单独开启；不开也能完整手工记账。

> 离线 OCR / 向量模型以组件包形式按需下载，首次使用相关功能时需要网络，或手动导入 `dist/packs` 中的 zip。

---

## 记账与账本

### 三态手势日历
「周历 / 标准月历 / 拉伸月历」随手指跟手折叠展开，格子里同时显示当日支出与收入；支持农历、节气与节日、热力背景和年度视图。加班时长和薪资统计可以一键隐藏。

### 多账本
除了日常账本，还可以建立旅行、装修、副业等独立账本。物理账本可选择是否计入虚拟「总账本」；**AA 账本强制不计入总账本**，避免多人垫付流水污染个人收支统计。

### 记账入口
悬浮底栏、桌面小组件、控制中心快捷磁贴，以及系统分享、小爱、自动记账确认窗，都可以直接进入记账流程。记账成功后，HyperOS 3+ 会以「小米超级岛」展示结果，其他系统降级为普通通知。

### 效率工具
- **记账模板**：预填金额、分类、账户与备注，确认后才入账，不会自动写库。
- **周期记账与自动续费**：按日 / 周 / 月 / 年生成账单，可设步长与结束日期；订阅到期前提醒，避免忘记取消。
- **分期**：记录总期数与每期金额，标记已还期数，自动计算剩余应还与已还金额。
- **报销单**：把多笔支出归入同一张报销单；整单到账时按 FIFO 自动分摊核销，撤销到账不会重复加资产。
- **批量编辑 / 删除**：多选后只允许改安全字段；批量删除走白名单与同事务资产回退，并保留 **5 分钟**内的整批撤销。
- **导入预演**：解析阶段只展示结果不写库，确认后在同一事务内写入账单与导入批次；支持按批次撤销，只删除指纹未变化且通过关联校验的账单。

### 导入来源
- 微信、支付宝官方账单（含加密压缩包）
- 银行账单 PDF（`BankStatementPdfParser`，支持多银行流水解析与预演）
- 一木记账（xls / xlsx）、蜜蜂记账（CSV）、小米钱包（xlsx）
- 飞鸭、咔皮、小青账、小星、Verifin 等第三方 CSV / Excel / JSON 账单
- 随手记、鲨鱼记账等通用 CSV / Excel / JSON，通过表头自动匹配
- 本应用自己的 ZIP / CSV 备份

---

## 自动记账：四条通道

### 1. 无障碍读屏 + 本地模型
开启无障碍服务并勾选需要监听的应用后，服务读取界面文本节点；只有节点文本不足时，才在 Android 11+ 通过无障碍接口截取当前屏幕做本地 OCR 兜底。截图不保存、不上传。

1. **渠道 Parser**：支付宝 → 微信 → 拼多多 → 抖音 → 美团 → 京东 → 通义千问 → 云闪付 → 抖省省，命中即结束本次扫描。
2. **统一规则管道**：金额、商户、时间、收支方向与关联资产，由本地规则包和银行 / 商户词库处理。
3. **本地向量分类**：`BAAI/bge-small-zh-v1.5` + ONNX Runtime 在设备上做中文语义匹配，辅以用户自定义分类规则。
4. **置信度门控**：只有置信度 ≥ 0.85 且不属于转账、退款、不计收支、大额（≥ 500 元）时才静默入账；其余情况弹确认窗，由你决定是否入账。
5. **硬性否决**：金额缺失、收支方向未知、命中密码 / 验证码 / 安全键盘 / 可编辑输入框等敏感页面时，直接中止，不猜测、不落库。

同一笔支付会用进程内的访问 ID 串联多个页面，避免在详情页、结果页重复提示。自动记账的本地准确度度量默认开启，可在设置里查看或清空，数据不会离开设备。

> **微信 8.0.81+** 加强了页面节点保护，部分支付 / 账单页可能读不到文本。遇到时请改用系统分享识账、截图识别或手动确认。

### 2. 银行短信
监听银行账单短信，解析金额、商户、卡号尾号与时间。该通道默认关闭，需要在设置中开启并授予短信权限。

### 3. 截图记账
支持三种截图方式，按设备能力选择：

| 方式 | 说明 |
|---|---|
| MediaProjection | 系统录屏授权，无需 Root / Shizuku |
| Shizuku | 已安装并授权 Shizuku 时免弹窗截图 |
| Root | 已 Root 设备直接调用系统截图 |

开启截图监听后，系统截图落盘时右下角会浮出「✦ AI 识别」胶囊，点一下即进入识别流程。识别优先走本地：ML Kit 中文 OCR 取字，再由本地账单解析器提取金额、商户、分类与时间；没有配置 AI 也能用。

### 4. 澎湃小爱 / 小米钱包
这是一个可选的 LSPosed 模块，仅适用于 **HyperOS 4**：

- 三指上滑唤起小爱时，接管 AI 记账入口，把账单转给布卡记账；
- 同时接管小米钱包的「自动记账」（微信、支付宝、短信、美团、抖音、滴滴、云闪付、小米支付等）；
- 先落基础账单保证不丢，再异步补全商户备注与二级分类；
- 小爱未触发原生记账时，可将截图兜底重定向到本应用；
- 通过只读 Provider 向小爱 / 钱包暴露开关状态，修改后即时生效，无需重启宿主。

其他 ROM 或无 LSPosed 的环境不会启用该模块，也不影响手工记账与其他自动通道。

---

## AI 记账助手

AI 是可选能力，需要自备兼容 OpenAI 的接口（`/v1/chat/completions` 与 `/v1/audio/transcriptions`）。文本、视觉、音频可以分别配置模型、Base URL 与 API Key，互不绑定。

**入口**
- AI 对话页：自然语言记账、查账，按问题定向检索本地账单与统计；
- 系统分享：从微信 / 支付宝 / 相册把截图直接分享给布卡记账；
- 截图气泡、拍照、语音输入；
- AI 对话里可以直接引用当前账本的真实数据（本地账本上下文），不需要把整库上传。

**能力**
- 图片 → 账单草稿：金额、商户、分类、时间、账户，可编辑后确认入账；
- 语音 → 文本 → 账单草稿；
- 根据最近三个完整自然月的预算口径支出生成下月预算建议草案；只提供分类汇总，不包含逐笔商户备注，也不会自动修改预算设置；
- 自定义提示词、模型档案、分类规则与学习记忆；
- AI 功能中心：周期支出检测、报销候选发现、语义去重与规则优化，按需开关；
- 财务体检报告的「AI 点评」：只发送脱敏后的统计摘要，且结果本地缓存。

**隐私处理**
- API Key 使用 Android Keystore 中不可导出的 AES-256-GCM 密钥加密存储；
- 请求前经 `AiPrivacySanitizer` 清洗明显的敏感字段；
- 不配置 AI 时，截图识别与自动记账仍然完全离线可用。

---

## 本地 MCP 服务

应用内置一个本地 MCP（Model Context Protocol）服务，让桌面 AI 客户端直接查询账本。**默认关闭**，只监听 `127.0.0.1`，每个请求都要令牌（`Authorization: Bearer <token>` 或 `X-MCP-Token`）。

- 地址：`http://127.0.0.1:8765/mcp`（端口可改，合法范围 1024–65535）
- 协议：JSON-RPC 2.0 / Streamable HTTP，默认协商版本 `2025-03-26`
- 令牌：首次开启时生成 32 位十六进制随机令牌，使用 Keystore 加密保存
- 开关路径：**设置 → 本地 MCP 服务**
- 手机与电脑不在同一回环时，先执行 `adb forward tcp:8765 tcp:8765`

**只读工具（13 个）**

`list_transactions`、`get_transaction`、`get_summary`、`list_categories`、`list_assets`、`list_ledgers`、`get_budget`、`list_goals`、`list_saving_plans`、`list_recurring_rules`、`list_reimbursements`、`get_asset_trend`、`get_category_stats`

**写入工具（3 个，可在设置中关闭）**

`add_transaction`、`update_transaction`、`delete_transaction`。写入会同步资产余额，并受安全边界限制：只处理已生效的普通收入 / 支出，拒绝 AA 账本、存钱计划、大件、理财 / 分期账户关联的账单，任何校验失败整笔回滚。

客户端配置示例：

```json
{
  "mcpServers": {
    "booka-ledger": {
      "type": "http",
      "url": "http://127.0.0.1:8765/mcp",
      "headers": {
        "Authorization": "Bearer 你的令牌"
      }
    }
  }
}
```

---

## 资产

- **账户类型**：现金、银行卡、信用账户、理财、负债、借出、分期。
- **自动资产**：按商户 / 渠道关键词匹配默认支付账户，记账时自动扣减或入账。
- **导入时的资产识别**：支付宝 / 微信账单的「收/付款方式」会按 `&` 拆开，只取真实支付资产（账户余额 → 支付宝余额、零钱 → 微信零钱、余额宝、花呗等），红包 / 立减 / 券等优惠片段不会生成新账户；银行卡保留尾号，不同尾号不混用。
- **真实快照**：按 `(账户, 日期)` 记录真实采样余额，历史日不会因为后续调账被重写；多币种不混算。
- **净资产趋势**：可选择哪些账户计入总资产，查看日 / 月净值曲线。
- **信用卡免息期**：根据账单日与还款规则计算当日消费的免息天数、到期还款日，并标出最长免息卡；账单日当天按本期账单保守处理，不包含银行宽限期。
- **负债与借出**：记录借款、还款与利息，支持文字说明和多张图片备注。
- **资产转移**：账户间转账生成 `type=2` 交易，双边余额同事务更新。
- **活期计息**：每天凌晨按年化利率计算理财 / 活期账户收益，更新余额并生成交易，可在设置中开关。

---

## 预算、目标与存钱计划

- **月度预算**：总预算或分类预算，支持「沿用上月」与「设为默认月预算」。沿用只写所选月份的独立预算，不污染其他月份。
- **预算对比 / 年度视图**：实际支出与预算逐月对比，查看超支月份与分类。
- **预算历史**：每次调整都留痕，方便回看当月为何超支。
- **储蓄目标**：设定目标金额与已存金额，支持优先级排序、完成标记与进度展示。
- **存钱计划**：内置定额、365 天递增、52 周递增、52 周逆向递减、12 存单、36 存单，也可自定义规则。
  - 只记进度时不动资产；
  - 真实转账必须走 `SavingPlanManager` 的单事务路径：双边资产更新、生成转账交易、写存取明细、更新计划状态一起成功或一起失败。

预算与统计口径相互独立：**「不计入预算」**只影响预算计算，**「不计入收支统计」**只影响统计与报表，两者都不改变资产余额。

---

## 统计与报告

- 收支趋势、结余、分类占比、二级分类下钻；
- 标签维度统计与标签详情，支持自定义标签；
- 财务报告里的高频商户与消费习惯分析；
- 年度账单与日历热力图；
- 大件记录与按月摊销视角，财务报告里的「大件日均成本」；
- **离线财务体检报告**：收支环比归因、高频商户、消费习惯、待报销金额、下月固定支出预警，全部本地秒算；
- 可选的 AI 财务点评：只发送脱敏摘要。

---

## AA 多人记账与端到端加密

AA 账本与个人账本隔离，适合旅行、合租、聚餐等场景。

**分账**
- 均摊、按金额、按权重三种方式；内部统一用「分」整数运算，余数按最大余数法分配，分摊之和严格等于总额；
- 自动计算每位成员的应收 / 应付；
- 用贪心算法生成**最少转账次数**的清账方案；
- 支持把结算结果按日逐笔结转到个人账本，并自动匹配一 / 二级分类；
- 可在 AA 账本开启「接管自动 / 静默记账」：常规记账、快捷磁贴与自动弹窗会预选该账本，按「自己买单 + 全员均摊」入账。

**免账号同步**
- 房间密钥（AES-256）只在客户端生成，**永不上传**；
- 账单与成员在客户端用 **AES-256-GCM** 加密后上传，服务端只保存密文与同步所需的元数据（房间、序号、时间）；
- 邀请链接把密钥放在 `#k=` 片段里，同时生成二维码；配置了域名时是 `https://<host>/join?...`，好友免安装即可用 H5 只读查账，已安装用户点击链接直接加入；
- 加入时可选择认领已有成员视角，或创建新昵称；
- 同步采用本地优先：离线操作留在 `pending_ops`，联网后幂等重推，冲突按 `updatedAt` 的 LWW 合并；
- WebSocket 只做低延迟 Poke 提醒，收到后触发增量拉取；
- 建房前需要计算轻量 PoW（服务端默认 4 个十六进制前导零，可通过 `POW_DIFFICULTY` 调整），配合边缘限流可以挡住批量刷房；
- 房间 90 天无活动自动销毁。

### 自建同步服务端

服务端模板在 [`aa-sync-worker/`](./aa-sync-worker)，基于 Cloudflare Workers + SQLite Durable Objects：

```bash
cd aa-sync-worker
npm install
cp wrangler.toml.example wrangler.toml
npx wrangler secret put SERVER_SECRET          # 必填：服务端 HMAC 私钥
npx wrangler secret put CREATE_ROOM_PASSCODE   # 可选：建房口令
npm run deploy
```

详细域名绑定与限流建议见 [`aa-sync-worker/README.md`](./aa-sync-worker/README.md)。部署后，在 App 的「多账本管理 → AA 同步服务器」填入域名与口令即可。

---

## 桌面组件

六个 RemoteViews 组件，不需要打开 App 就能看数：

- 今日收支
- 本月收支
- 收支合并
- 加班统计
- 今日预算
- 记账模板快捷入口

---

## 数据、备份与隐私

### 数据在哪里
个人账单、资产、预算、目标、模板、周期规则、分类设置、AA 账本都保存在本机私有目录的 Room 数据库中。不注册账号、不上传通讯录、不读取无关应用内容，应用内没有广告或第三方行为追踪 SDK。

### 备份与恢复
- 本地备份：ZIP 整库导出 / 导入，CSV 导出（Excel 可直接打开），ZIP / CSV / Excel 导入；
- **WebDAV 自动备份**：记账、资产、目标、分类等主要数据变更后，后台静默上传；支持坚果云、TeraCloud、Box 等，失败不阻塞记账；
- 照片备注与账单图片可备份到本地目录；
- 覆盖式恢复（WebDAV 整库覆盖 / 同步）会清空导入批次，避免批次与实际账单错位。

> 导出的 ZIP / CSV / Excel 与 WebDAV 备份都是明文文件，请放在可信位置，或自行加密后再上传。

### 应用防护
- 生物识别应用锁（指纹 / 面容），退到后台立即重新上锁；
- 「演示数据」沙盒模式，可安全展示界面而不暴露真实账单。

### 权限与默认状态

| 权限 / 能力 | 用途 | 默认 |
|---|---|---|
| 无障碍服务 | 读取已勾选应用的界面文本；文本不足时本地 OCR 兜底，截图不保存 | 关闭 |
| 悬浮窗 | 自动记账确认弹窗、截图识别胶囊 | 按需开启 |
| 通知 | 记账结果、周期提醒、保活 | 按需开启 |
| 短信 | 银行账单短信识别 | 关闭 |
| 相机 / 相册 | 拍照备注、图片识账、扫描 AA 邀请二维码 | 使用时授权 |
| 麦克风 | AI 语音记账 | 使用时授权 |
| 已安装应用列表 | 在设置中展示应用供勾选监听对象 | 仅本地展示 |
| 网络 | WebDAV、AI、AA 同步 | 仅在使用对应功能时 |
| 屏幕截图 | MediaProjection / Shizuku / Root 截图记账 | 关闭 |

**默认关闭**：多账本、AA 同步、自动记账、短信记账、截图记账、AI 记账、WebDAV、预算管理、周期记账与自动续费、生物识别锁、极简模式、演示数据、本地 MCP 服务。

**默认开启**：资产模块、振动反馈、日历热力背景、自动记账准确度度量（仅本地）。

---

## 从源码构建

**环境要求**

| 项目 | 版本 |
|---|---|
| JDK | 21 |
| Gradle | 9.3.1（Wrapper） |
| AGP | 9.1.1 |
| Kotlin | 2.4.21 |
| compileSdk | 37 |
| targetSdk | 36 |
| minSdk | 26 |

```bash
git clone https://github.com/mikabuka114514/Booka.git
cd Booka

# 正式签名（release 包强制要求，缺失会直接构建失败）
cp keystore.properties.template keystore.properties
# 编辑 keystore.properties：storeFile / storePassword / keyAlias / keyPassword

# 构建 Release（仅 arm64-v8a）
./gradlew :app:assembleRelease

# 安装 Debug 到已连接设备
./gradlew :app:installDebug
```

产物位置：

```text
app/build/outputs/apk/release/app-release.apk
```

Release APK 只有十几 MB：真实的 ONNX / ML Kit 原生库与模型不在包内，而是按需下载的组件包。

### 离线识别组件包

组件包位于 [`dist/packs/`](./dist/packs)，包含 `vector-pack-v1`（CPU 向量模型）与 `ocr-pack-v1`（ML Kit 中文 OCR）两个 zip。发布时请把 zip 上传到 GitHub Release 附件（或任意静态 HTTPS 目录），文件名和 SHA-256 必须与 [`dist/packs/README.md`](./dist/packs/README.md) 一致。

默认下载地址是 `https://github.com/mikabuka114514/Booka/releases/latest/download/`，也可在构建时覆盖：

```bash
./gradlew :app:assembleRelease -PfeaturePackBaseUrl=https://your-cdn.example.com/packs
```

下载失败时应用会尝试镜像前缀并用 HTTP Range 断点续传；也可以把 zip 传到手机，在「设置 → 记账助手设置 → 离线识别组件」中手动导入。

### 可选配置

- `aa_sync.local.properties`：写入 `AA_SYNC_HOST=你的域名`，编译进默认 AA 同步地址；
- `keystore.properties` 与本地 `build.cmd` 不纳入 Git 提交；`build.cmd` 只是本机 Windows 构建脚本，请不要把个人工具链路径写进版本库。

### 测试

```bash
./gradlew test                 # JVM 单测
./gradlew connectedAndroidTest # 需要连接设备
```

JVM 单测覆盖预算计算、批量编辑 / 删除、导入批次、报销分摊、资产快照、存钱计划、识别规则、统计聚合、本地账单解析与准确度度量等核心逻辑。

---

## 项目结构

```text
Booka/
├── app/
│   ├── src/main/java/com/example/budgetapp/
│   │   ├── aa/              # AA 分账、AES-256-GCM 加密、同步引擎
│   │   ├── ai/              # AI 记账、OCR、提示词、账单草稿
│   │   ├── assets/          # 资产每日快照与净资产口径
│   │   ├── batch/           # 批量编辑、安全删除、5 分钟撤销
│   │   ├── budget/          # 预算计算
│   │   ├── capture/         # 截图记账（MediaProjection / Shizuku / Root）
│   │   ├── database/        # Room 实体、DAO、迁移（schema v44）
│   │   ├── entrytemplate/   # 记账模板
│   │   ├── importbatch/     # 导入批次与撤销
│   │   ├── keepalive/       # 后台保活
│   │   ├── mcp/             # 本地 MCP 服务
│   │   ├── metrics/         # 自动记账准确度度量（仅本地）
│   │   ├── miuix/           # Compose OS4 页面与主题
│   │   ├── pack/            # 离线组件包下载与校验
│   │   ├── recognition/     # 识别规则包、分类兜底
│   │   ├── reimbursement/   # 报销单与 FIFO 核销
│   │   ├── savingplan/      # 存钱计划规则与事务
│   │   ├── service/         # 快捷磁贴、短信、保活、截图服务
│   │   ├── ui/              # 仍保留的部分独立页面与辅助类
│   │   ├── util/            # 工具与导入导出
│   │   ├── util/autotrack/  # 无障碍自动记账引擎
│   │   ├── vector/          # 本地向量推理与学习
│   │   ├── viewmodel/       # MVVM ViewModel
│   │   ├── widget/          # 六个桌面组件
│   │   ├── xiaoai/          # 小爱 / 小米钱包桥接
│   │   └── xposed/          # LSPosed Hook（HyperOS 4）
│   ├── schemas/             # 导出的 Room schema
├── aa-sync-worker/          # Cloudflare Workers E2EE 同步后端
├── dist/packs/              # 离线模型与 OCR 组件包
├── docs/                    # 需求、设计、规则与实现说明
├── tools/native_stub/       # 打包用原生库占位
├── tools/pdf-corpus/        # 银行 PDF 导入语料与回归脚本
├── gradle/libs.versions.toml
├── AGENTS.md                # 工程约定（改代码前先读）
└── README.md
```

> `namespace` 仍为 `com.example.budgetapp`（源码目录与 Room schema 路径不变），对外 `applicationId` 是 `io.github.poorka.booka`。

---

## 技术栈

| 层 | 选型 |
|---|---|
| 语言 | Java 21 + Kotlin 2.4.21 |
| UI | Jetpack Compose + Miuix 0.9.5-rc06 OS4（glass / blur / material / squircle / preference / symbols / nav），少量 ViewBinding XML |
| 架构 | 主界面单 Activity + Compose Shell，功能页独立 Activity；MVVM + LiveData |
| 存储 | Room 2.6.1，schema v44，导出到 `app/schemas` |
| 推理 | ONNX Runtime 1.22（CPU）、ML Kit 中文 OCR |
| 网络 | OkHttp 4.12、WebSocket、WebDAV |
| 导入导出 | Apache POI（xlsx）、CSV / JSON、ZIP |
| 安全 | Android Keystore AES-256-GCM、BiometricPrompt |
| 构建 | Gradle 9.3.1、AGP 9.1.1、JDK 21 |

---

## 架构与数据约定

**UI**
- `MainActivity` 承载 `MiuixMainShell`，五个主 Tab 共享一个 `LayerBackdrop`，底部悬浮导航栏实时采样折射；
- Compose 页面统一使用 Miuix OS4 组件；API < 33 时玻璃与陀螺仪高光安全降级；
- 大部分页面已迁移到 Compose Miuix OS4；`ui/` 下仅保留少量独立页面与辅助类，由 `MiuixViewStyler` 套用统一明暗与样式。

**数据**
- 所有数据库读写走后台线程，UI 只观察 LiveData；
- 记账与资产余额必须同事务：新增、修改、删除、撤回都不能只改其中一边；
- 数据库迁移必须保留历史数据，新增表 / 字段同时导出 schema；
- 复制交易、分期生成、撤销恢复、导入指纹都要保留 `excludeFromStats` 与 `excludeFromBudget`。

**自动记账扩展点**
- 渠道 Parser 在 `ParserRegistry` 声明式注册，顺序即优先级，新增渠道只追加注册项；
- 识别规则集中在 `RecognitionRulePack`，只放支付 / 收款强结果短语，不放确认页字段；
- 分类兜底顺序：用户规则 → 有效向量 / 模型分类 → 内置规则 → 泛化默认；
- 敏感页守卫在任何 Parser 之前执行，节点文本与日志统一脱敏。

**同步**
- 主要数据变更后调用 `BackupManager.triggerAutoUploadIfEnabled()`；
- 自动上传在后台执行，失败静默，不阻塞主线程。

更细的硬性约定见 [`AGENTS.md`](./AGENTS.md)。

---

## 兼容性与已知限制

- **仅 arm64-v8a**：不提供 32 位与 x86 安装包，x86 模拟器无法安装。
- **Android 8.0+**：OS4 实时模糊、陀螺仪边缘高光在 Android 13 以下会降级为普通材质。
- **微信节点保护**：微信 8.0.81+ 部分页面不向无障碍服务暴露文本，自动记账可能不触发，需改用分享 / 截图 / 手动确认。
- **小爱 Hook**：仅 HyperOS 4 + LSPosed；其他 ROM 不生效，也不影响其他功能。
- **离线组件包**：首次使用离线 OCR / 向量分类需要下载组件包；GitHub 直连受限时依赖镜像或手动导入。
- **AI**：需要自备 API Key；发送给模型的内容受服务商隐私政策约束。
- **AA 同步**：需要自建 Cloudflare Worker 或已配置的同步服务器，没有官方公共服务器；房间 90 天无活动会被销毁。
- **MCP**：只监听回环地址，桌面客户端需要 `adb forward`；写入工具默认允许，可在设置中关闭。

---

## 开发与文档

- 需求、设计与规则文档在 [`docs/`](./docs)，包括无障碍识别规范、分类防误判审查、报销核销、预算对比、导入批次、MIUIX OS4 设计等。
- 改代码前请先读 [`AGENTS.md`](./AGENTS.md)：数据库迁移、自动记账判定、Miuix 样式、WebDAV 触发点都有明确约束。
- 欢迎提 Issue 反馈问题；提交 PR 前请确保 `./gradlew test` 与 `./gradlew :app:assembleDebug` 编译通过，并同步更新相关文档。

---

## 致谢

- [cypressincloud/Tally](https://github.com/cypressincloud/Tally) — 上游基础项目，本项目基于此进行个人二次开发
- [Miuix](https://github.com/compose-miuix-ui/miuix) · [Jetpack Compose](https://developer.android.com/jetpack) — Apache 2.0
- [ONNX Runtime](https://github.com/microsoft/onnxruntime) · [BAAI/bge-small-zh-v1.5](https://huggingface.co/BAAI/bge-small-zh-v1.5) — MIT
- [OkHttp](https://square.github.io/okhttp/) · [ZXing](https://github.com/zxing/zxing) · [MPAndroidChart](https://github.com/PhilJay/MPAndroidChart) · [Apache POI](https://poi.apache.org/) · [AndroidSVG](https://github.com/BigBadaboom/androidsvg) · [Shizuku API](https://github.com/RikkaApps/Shizuku-API) — Apache 2.0
- [lunar-java](https://github.com/6tail/lunar-java) — MIT
- [Hyper-pick-up-code](https://github.com/badnng/Hyper-pick-up-code) — AGPL 3.0，截图方案与无障碍快捷触发的实现参考

完整第三方许可清单可在 App 的「设置 → 关于 → 开源许可」中查看。

## 许可

本仓库目前**未附带 LICENSE 文件**。在补充许可证之前，默认保留所有权利；如需转载、分发或二次开发，请先联系作者。


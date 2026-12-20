# 银行流水 PDF 公开合成样本集

本目录服务于 Tally「银行流水 (PDF)」导入功能的回归测试。样本全部是公开仓库中的**合成账单**，不含真实客户账单；`sources.json` 固定到具体 commit 并记录每个 PDF 的 SHA-256。

## 样本构成

| 语料 | 数量 | 来源 | 说明 |
| --- | ---: | --- | --- |
| `bean-sieve` | 24 | [`Xm798/bean-sieve`](https://github.com/Xm798/bean-sieve/tree/985c4a23744b720c6126f167cc9150c61cc98485/examples) `examples/` | MIT（README 的 License 段）；2030/2031 年日期、示例户名、零号段卡号，覆盖 24 个银行/卡种版式（内地、香港、海外）。上游针对每份 PDF 做金标准对账测试；`expected.json` 是用其 provider 解析器得到的逐笔真值。 |
| `jsinnovco` | 6 | [`jsinnovco/rag-multi-modal-search`](https://github.com/jsinnovco/rag-multi-modal-search/tree/ab2cebaed2dd2e3ab6b1fffff4cb0f9a61eee4ea/data) `data/` | MIT；BankA/B/C × John Doe/Jessica Smith 的英文合成流水，用作非中文版式冒烟，不计入准确率分母。 |

原始 PDF 保存在 `samples/`（被本目录 `.gitignore` 忽略），不随源码提交。其他网上候选若返回 LFS 指针、占位文本或疑似真实个人账单，未纳入本数据集。

## 文件

- `sources.json`：可复现下载清单，含来源仓库、commit、MIT 声明、原始链接、大小与 SHA-256。
- `collect.py`：仅用 Python 标准库下载并校验 PDF 魔数与 SHA-256；重复运行会跳过已校验文件。
- `expected.json`：24 份 bean-sieve 样本的参考交易（日期、可选时间、金额、币种、方向、摘要）。
- `compare.py`：把 JVM probe 的 JSON 与 `expected.json` 比对，输出笔数、核心字段、方向与时间统计。
- `samples/`：`collect.py` 生成的本地 PDF 目录（不入库）。
- `results/`：本次测试的 probe 输出与汇总（见仓库中生成的文件）。

## 复现步骤

```powershell
# 1. 下载并校验 30 份 PDF（约 0.64 MB）
python tools/pdf-corpus/collect.py

# 2. 跑解析器单测 + 外部语料 probe（Gradle 的环境变量必须对 test JVM 可见）
$env:TALLY_PDF_CORPUS_DIR = "$PWD\tools\pdf-corpus\samples"
$env:TALLY_PDF_CORPUS_OUT  = "$PWD\tools\pdf-corpus\results\probe.json"
$env:TALLY_PDF_CORPUS_TEXT_DIR = "$PWD\tools\pdf-corpus\results\text"
.\gradlew.bat :app:testDebugUnitTest `
  --tests "com.example.budgetapp.importbatch.BankStatementPdfParserTest" `
  --tests "com.example.budgetapp.importbatch.BankStatementPdfCorpusProbeTest"

# 3. 与参考真值比较
python tools/pdf-corpus/compare.py --probe tools/pdf-corpus/results/probe.json `
  --json-out tools/pdf-corpus/results/summary.json
```

> 本机若直接运行 `gradlew.bat` 报 JDK 版本错误，按仓库 AGENTS.md 设置 `JAVA_HOME=D:\AndroidToolchain\jdk21`、`ANDROID_HOME=D:\Android\sdk` 后再调用（等价于 `build.cmd` 的环境设置）。

## 覆盖边界

- Probe 用 JVM 版 Apache PDFBox 2.0.27 做文本抽取，与 APP 使用的 PDFBox-Android 2.0.27.0 同属 2.0.27 系列，但不是 Android 运行时本身；不覆盖系统文件选择器、`PickerGuard`、主线程切换、加密弹窗、去重弹窗、导入预览、落库/批次/撤销、Release R8。
- `parseLines` 是纯 JVM 可测的解析层；probe 另外镜像了当前 `parsePdf` 的「视觉排序优先、交易过少时尝试内容流顺序并择优」逻辑。`parsePdf` 的 `Context` 初始化与输入流异常处理仍需真机/模拟器 instrumentation 验证。
- 24 份 bean-sieve 样本均带独立参考解析器给出的真值；另 6 份英文合成样本只做鲁棒性冒烟，无中文银行预期，不与参考笔数混算。

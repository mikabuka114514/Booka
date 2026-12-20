# 测试结果文件

- `probe.json`：修改后对 30 份公开合成 PDF 的 JVM 探针输出（含逐笔解析结果、抽取状态与 sorted/alternate 信息）。
- `summary.json` / `cases.md`：`compare.py` 对 `probe.json` 与 `expected.json` 的比对结果（24 份 bean-sieve 有参考真值）。
- `baseline-summary.json`：**修改前**的同一 24 份样本指标快照，用于对比；对应旧版 probe 的路径已归一化，不随当前代码重新生成。

这些结果只覆盖 `parseLines` 与镜像的 `parsePdf` 抽取回退逻辑，不等于真机/Release E2E 结果。

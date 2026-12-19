# 离线识别组件包

将以下 zip 上传到 GitHub Release 的发布附件（或任意静态 HTTPS 目录）：

| 文件 | 大小（字节） | SHA-256 |
|---|---:|---|
| `vector-pack-v1.zip`（CPU 向量模型） | 22,841,906 | `81a746d1091be95703fe39a6ad4743a123bc803f1d3888c99bf4879f7b2e7608` |
| `ocr-pack-v1.zip`（ML Kit 中文 OCR） | 4,395,483 | `400968281a01d1385829db23d46131684040f0ad0cf0c642230a6d0070e495bf` |

应用只下载这两个标准组件包，不再提供 NPU 版向量模型或 PaddleOCR 离线包。

默认下载地址为 `https://github.com/mikabuka114514/Booka/releases/latest/download/<文件名>`，
也可以在构建时通过 `-PfeaturePackBaseUrl=https://你的静态目录` 覆盖。
直连 GitHub 失败（404 / 连接中断等）时，应用会依次改用 `https://gh-proxy.org/`、`https://gh-proxy.com/`
镜像前缀重试，同一线路中断后用 HTTP Range 断点续传。

应用内会把下载或用户选择的离线 zip 复制到 `filesDir/feature_packs/` 私有目录，
校验整个 zip 与每个文件的 SHA-256、大小后解压并原子切换目录。用户也可以把 zip 传到手机，
在「设置 → 记账助手设置 → 离线识别组件」或触发功能后出现的下载页中点击「导入离线包」。

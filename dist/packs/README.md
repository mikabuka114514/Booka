# 离线识别组件包

将以下 zip 上传到 GitHub Release 的发布附件（或任意静态 HTTPS 目录）：

| 文件 | 大小（字节） | SHA-256 |
|---|---:|---|
| `vector-pack-v1.zip`（CPU 向量模型） | 22,841,906 | `81a746d1091be95703fe39a6ad4743a123bc803f1d3888c99bf4879f7b2e7608` |
| `ocr-pack-v2.zip`（PP-OCRv6 Small 本地 ONNX OCR，含 ML Kit 兜底库） | 38,133,942 | `8a8cfde28c317ff1db56aebe3fe2b8e2435764353fcb84b4be6282d015827071` |
| `ocr-pack-v1.zip`（旧版 ML Kit 中文 OCR，保留给旧版 App） | 4,395,483 | `400968281a01d1385829db23d46131684040f0ad0cf0c642230a6d0070e495bf` |

`ocr-pack-v2.zip` 内的模型与文件：

| 文件 | 大小（字节） | SHA-256 |
|---|---:|---|
| `models/PP-OCRv6_det_small.onnx` | 9,929,594 | `090f04abcd9d9a7498bc4ebf677e4cb9bdce1fe4197ddb7e529f1ef44e1ff94f` |
| `models/PP-OCRv6_rec_small.onnx` | 21,234,383 | `6f327246b50388f3c176ae304bd95767ea6dc0c9ae92153ef8cbe210b3c14884` |
| `lib/arm64-v8a/libonnxruntime.so` | 18,214,224 | `999ecfdb5b5a13e4097487773b6d71ce8a075408a237daab072e8f5e817bd78e` |
| `lib/arm64-v8a/libonnxruntime4j_jni.so` | 100,600 | `5614bd018cca9031c4dbcfc2a3bece42fae52861a92ff09c4bd2491bd93ac758` |
| `lib/arm64-v8a/libmlkit_google_ocr_pipeline.so` | 11,064,544 | `fa41d509a661e8aa8b3e3ac1a28541f8823f308414fcad733fe26d61feea2646` |

新版本 App 的离线 OCR 主引擎只使用 PP-OCRv6 Small（det/rec 均为 small，不使用 tiny/medium），
ML Kit 原生库仅用于低置信度/异常/缺包时的兜底。旧版 `ocr-pack-v1.zip` 必须保留，避免旧版 App 下载失效；
应用只下载向量包与 OCR 组件包，不再提供 NPU 版向量模型或其它 PaddleOCR 变体。

默认下载地址为 `https://github.com/mikabuka114514/Booka/releases/download/packs-v1/<文件名>`，
也可以在构建时通过 `-PfeaturePackBaseUrl=https://你的静态目录` 覆盖。
直连 GitHub 失败（404 / 连接中断等）时，应用会依次改用 `https://gh-proxy.org/`、`https://gh-proxy.com/`
镜像前缀重试，同一线路中断后用 HTTP Range 断点续传。

应用内会把下载或用户选择的离线 zip 复制到 `filesDir/feature_packs/` 私有目录，
校验整个 zip 与每个文件的 SHA-256、大小后解压并原子切换目录。用户也可以把 zip 传到手机，
在「设置 → 记账助手设置 → 离线识别组件」或触发功能后出现的下载页中点击「导入离线包」。

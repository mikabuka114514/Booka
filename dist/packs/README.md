# 离线识别组件包

将以下 zip 上传到 GitHub Release 的发布附件（或任意静态 HTTPS 目录）：

| 文件 | 大小（字节） | SHA-256 |
|---|---:|---|
| `vector-pack-v1.zip`（standard 版向量模型） | 22,841,906 | `81a746d1091be95703fe39a6ad4743a123bc803f1d3888c99bf4879f7b2e7608` |
| `vector-pack-qnn-v1.zip`（NPU 版向量模型） | 25,511,783 | `56c40f37ef86f24c00011a7f511ac295d5a47f6a31ca334dc33c9df6fa5bf11e` |
| `ocr-pack-v1.zip` | 4,395,483 | `400968281a01d1385829db23d46131684040f0ad0cf0c642230a6d0070e495bf` |
| `paddle-pack-v1.zip`（NPU 版 PaddleOCR） | 20,026,491 | `2f9a35859308dd510a535e38d599edfa55d2ad120931c40396fba3d961dd2242` |

standard 版与 NPU 版共用 `vector` / `ocr` 组件目录，但应用会按产品风味选择各自的原生库与对应离线包文件名：
standard 版下载 `vector-pack-v1.zip`，NPU 版下载 `vector-pack-qnn-v1.zip` 与 `paddle-pack-v1.zip`。

默认下载地址为 `https://github.com/mikabuka114514/Booka/releases/latest/download/<文件名>`，
也可以在构建时通过 `-PfeaturePackBaseUrl=https://你的静态目录` 覆盖。

应用内会把下载或用户选择的离线 zip 复制到 `filesDir/feature_packs/` 私有目录，
校验整个 zip 与每个文件的 SHA-256、大小后解压并原子切换目录。用户也可以把 zip 传到手机，
在「设置 → 记账助手设置 → 离线识别组件」或触发功能后出现的下载页中点击「导入离线包」。

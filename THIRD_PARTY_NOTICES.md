# Third-party notices / 第三方声明

本项目基于多个开源项目与协议参考；除本仓库根目录 `LICENSE`（Apache-2.0）外，
以下第三方组件的版权与许可同样适用。原始版权与许可文本请以各上游仓库为准。

| 组件 | 用途 | 许可 | 位置/说明 |
|---|---|---|---|
| [walkman-tv](https://github.com/SincereXing/walkman-tv) | Android TV 播放器底座（本仓库为其修改版） | Apache-2.0 | 保留根目录 `LICENSE`；修改说明见 `README.md` / `NOTICE` |
| [androidx.media3](https://github.com/androidx/media) `decoder_flac` | Media3 官方 FLAC 解码扩展（Java 源码 + JNI 封装） | Apache-2.0 | `app/src/main/java/androidx/media3/decoder/flac/`（保留文件头部版权声明）、`third_party/decoder_flac_jni/` |
| [xiph/flac](https://github.com/xiph/flac) 1.4.3 | libFLAC 音源解码库，编译为 `libflacJNI.so` | BSD-3-Clause | `third_party/decoder_flac_jni/libflac/`；许可文本见 `third_party/decoder_flac_jni/libflac/COPYING.Xiph` |
| [Yohoia/yoho-music-plugin](https://github.com/Yohoia/yoho-music-plugin) 的 `yoho-bodian` | 波点登录/取流协议参考 | 上游未声明 LICENSE（GitHub API license=None） | 仅协议参考，未复制源码；本仓库的 `BodianSession` / `BodianResolver` 为独立 Kotlin 实现 |
| [Mintcolour/bodian-music-api](https://github.com/Mintcolour/bodian-music-api)、[joe12801/MeowMusicServer-multisource](https://github.com/joe12801/MeowMusicServer-multisource) | 波点接口参数与 `br` 取值线索 | Mintcolour: AGPL-3.0（仅文档参考）/ Meow: 未核实 | 仅文档/协议参考，未复制代码 |
| [lyswhut/lx-music-mobile](https://github.com/lyswhut/lx-music-mobile) | lx-music v4 自定义源脚本协议与预加载兼容层（`app/src/main/assets/script/user-api-preload.js`） | Apache-2.0 | 协议兼容；与该项目无隶属关系 |

## Gradle 依赖（由各自上游发布）

主要运行时依赖均通过 Gradle 从 Maven 仓库解析，其版权与许可归各自作者所有，包括但不限于：
AndroidX / Jetpack Compose / TV Material（Apache-2.0）、AndroidX Media3（Apache-2.0）、
OkHttp（Apache-2.0）、kotlinx.coroutines / serialization（Apache-2.0）、Coil（Apache-2.0）、
NanoHTTPD（BSD-3-Clause）、ZXing core（Apache-2.0）、QuickJS Wrapper（Apache-2.0，POM 已核实）。

## 说明

- 分发本项目的源码或构建产物（APK）时，请保留 `LICENSE`、`NOTICE`、`THIRD_PARTY_NOTICES.md`
  以及 `third_party/` 中的许可文件与版权声明。
- 本项目不包含任何音乐内容或音源脚本；音乐版权归各平台及版权方所有。

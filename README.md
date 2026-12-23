# 啵啵听

> 给 Android TV / 老款小米电视用的 **波点音乐会员版 TV 音乐播放器** —— 基于开源项目 [walkman-tv](https://github.com/SincereXing/walkman-tv) 二次开发，接入波点音乐账号扫码登录与会员取流，并内置 FLAC 软解让没有系统 FLAC 解码器的老电视也能听无损。

<p>
  <img alt="platform" src="https://img.shields.io/badge/platform-Android%20TV-3DDC84">
  <img alt="language" src="https://img.shields.io/badge/Kotlin-Compose%20for%20TV-7F52FF">
  <img alt="minSdk" src="https://img.shields.io/badge/minSdk-23%20(Android%206.0%2B)-blue">
  <img alt="license" src="https://img.shields.io/badge/license-Apache--2.0-green">
</p>

![啵啵听设置页：播放音质 / 波点会员 / 支持开发者](docs/screenshots/settings.png)

## ✨ 亮点（相对上游 walkman-tv 的改动）

- **波点音乐会员登录**：设置页「波点会员」板块，遥控器点一下弹出二维码，用手机「波点音乐」App 扫码并在手机上确认即可登录（自动轮询状态，token 绑定本机 devid 持久化）。
- **波点会员身份取流**：登录后，酷我曲库（`kw`）的歌曲优先用你的波点会员身份取流，VIP 歌曲不再只有酷我匿名 DRM 占位。码率映射（实测）：
  - `br=128kmp3` → 128k MP3
  - `br=320kmp3` → **真 320k MP3（HQ）**
  - `br=2000` / `20000` → **FLAC 无损**（源文件规格按歌曲，16bit/44.1kHz、16bit/48kHz、24bit/48kHz 等都有）
- **内置 FLAC 软解（关键）**：这台电视的 Android 6 系统没有 FLAC 解码器（`media_codecs.xml` 无 FLAC decoder），导致无损档「播放中无声」。本工程直接内置了 Media3 官方 `decoder_flac` 扩展（libFLAC 1.4.3 + JNI，编译为 `libflacJNI.so` 随 APK 打包），由 `LibflacAudioRenderer` 做纯软件解码，不依赖电视系统解码器。
- **播放页点击音质角标切档**：播放页左下角 `SQ` / `HQ` 角标可聚焦，按 OK 弹出「播放音质」弹窗，选档后**当前曲目立即按新档位重新加载并保留播放进度**（不用切歌、不用进设置）。
- **Hi-Res 24bit 按实测位深显示**：选「Hi-Res 24bit」时由 `AudioSpecProbe` 读取音频文件头判断：24bit 源显示 `Hi-Res` + `FLAC 24bit/48kHz`，16bit 源自动降级为 `SQ` + `FLAC 16bit/44.1kHz`，不虚标。
- **老电视兼容**：定制包强制关闭 audio offload（硬件直通）避免小米电视 HAL 播无损无声；`applicationId` 为 `com.summereat.boboting`（仅应用 ID 独立，Java 包名仍沿用 `com.walkman.tv` 表示来源），可与上游 `com.walkman.tv` / 「随便听」共存；已禁用应用内更新，且 CI 不再自动发布 APK。
- **品牌与赞赏**：应用名「啵啵听」，设置页打赏已替换为本项目作者的微信赞赏码。

> 音质档位说明：波点会员接口实测最高只有「128k MP3 / 320k MP3 / FLAC 无损」三档，没有真正的 Hi-Res 高解析 / 臻品全景声 / 臻品母带音源（那些是 QQ 音乐系加密格式，波点接口拿不到）。选择更高档位时会按实际 FLAC 规格播放并在界面上如实标注。

## 📱 功能（继承自上游）

- 遥控器 D-pad 优先的暗色 TV 界面、旋转黑胶、逐行滚动歌词、实时波形、动态适配电视屏幕。
- 推荐 / 排行榜 / 歌单广场 / 搜索 / 我的列表 / 收藏 / 播放历史 / 自建歌单。
- 单曲与整单批量下载、多音质、ID3v2.4 / FLAC 元数据写入、SAF 自定义下载目录。
- 本地音乐导入（SAF 文件夹递归扫描）、在线歌单导入（网易云/QQ/酷狗/酷我）。
- MV 视频播放。
- 手机扫码输入文字（局域网轻量 HTTP 服务），免去遥控器打字。
- 自定义音源（兼容 lx-music v4 脚本）：波点会员只覆盖酷我曲库，其他平台仍可在「设置 → 自定义音源」导入脚本使用。

## 🚀 构建

环境：JDK 17+、Android SDK（compileSdk 36 / minSdk 23 / targetSdk 34）、Gradle 8.13（或使用仓库自带 wrapper）。

```bash
# 1. 配置本机 SDK 路径（该文件被 .gitignore 忽略）
echo "sdk.dir=/path/to/Android/Sdk" > local.properties

# 2. 构建 Release（按 ABI 拆分，产物在 app/build/outputs/apk/release/）
./gradlew assembleRelease
```

- `libflacJNI.so` 已预编译放入 `app/src/main/jniLibs/armeabi-v7a/`，直接构建即可；如需从源码重编，见 [`third_party/decoder_flac_jni/README.md`](third_party/decoder_flac_jni/README.md)。
- Release 签名：在仓库根目录创建 `keystore.properties`（`storeFile` / `storePassword` / `keyAlias` / `keyPassword`，指向你的 keystore），不提供时回落到 debug 签名。**该文件与 keystore 已被 `.gitignore` 排除，不要提交。**

## 🧩 来源与致谢

本项目是在以下开源工作基础上的**修改版衍生作品**，感谢原作者：

| 来源 | 用途 | 许可证 |
|---|---|---|
| [SincereXing/walkman-tv](https://github.com/SincereXing/walkman-tv) | TV 底座（界面、播放器、音源框架等） | Apache-2.0 |
| [Yohoia/yoho-music-plugin](https://github.com/Yohoia/yoho-music-plugin)（`yoho-bodian`） | 波点登录 / 取流协议参考（独立 Kotlin 实现，未复制源码） | 上游未声明 LICENSE |
| [Mintcolour/bodian-music-api](https://github.com/Mintcolour/bodian-music-api)、[joe12801/MeowMusicServer-multisource](https://github.com/joe12801/MeowMusicServer-multisource) | 波点协议 / `br` 参数线索参考（仅文档，未复制代码） | AGPL-3.0（仅参考）/ 未核实 |
| [androidx/media3](https://github.com/androidx/media) `decoder_flac` | FLAC 解码扩展 Java 源码与 JNI 封装 | Apache-2.0 |
| [xiph/flac](https://github.com/xiph/flac) 1.4.3 | libFLAC（编译进 `libflacJNI.so`） | BSD-3-Clause |
| [洛雪音乐 lx-music](https://github.com/lyswhut/lx-music-mobile) | 自定义源脚本协议 / 预加载兼容层 | Apache-2.0 |

详细声明见 [`NOTICE`](NOTICE) 与 [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md)。

## ⚠️ 免责声明

- 本项目**仅供个人学习、研究与自用**，是第三方非官方客户端，与波点音乐 / 酷我音乐 / 腾讯音乐等任何平台均无关联。
- 本项目不提供、不内置任何音频内容；所有音乐版权归各平台与版权方所有。请支持正版，并遵守所在地法律法规。
- 不得将本项目用于商业用途；下载或使用后请在 24 小时内删除。
- 非官方接口随时可能变更或失效，由此产生的任何问题由使用者自行承担。
- 本项目与上游 [walkman-tv](https://github.com/SincereXing/walkman-tv) 原作者（SincereXing）**无隶属、合作或背书关系**；「波点音乐」「酷我」「QQ 音乐」等名称仅用于说明兼容/接入对象，相关商标归其权利人所有。

## ☕ 支持开发者

如果觉得好用，欢迎用微信扫一扫赞赏支持后续维护（App 内：设置 → 支持开发者）：

<p align="center">
  <img src="docs/donate-code.png" alt="微信赞赏码" width="260">
</p>

## 📄 License

[Apache License 2.0](LICENSE)。第三方组件的版权与许可见 `NOTICE`、`THIRD_PARTY_NOTICES.md` 以及 `third_party/` 目录。

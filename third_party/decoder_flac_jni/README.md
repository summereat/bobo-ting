# decoder_flac_jni — 内置 FLAC 软解 JNI 源码

本目录用于**从源码重新编译** `app/src/main/jniLibs/armeabi-v7a/libflacJNI.so`（已预编译并提交在 `app/src/main/jniLibs/armeabi-v7a/`，普通构建不需要执行这里的步骤）。

内容来源：

- `flac_jni.cc`、`flac_parser.cc`、`include/`、`CMakeLists.txt`
  —— 来自 [androidx/media](https://github.com/androidx/media) 的 `libraries/decoder_flac/src/main/jni`（Apache-2.0）。
- `libflac/`
  —— [xiph/flac](https://github.com/xiph/flac) 1.4.3 源码（BSD-3-Clause，见 `libflac/COPYING.Xiph`）。

对应 Java 类位于 `app/src/main/java/androidx/media3/decoder/flac/`（Media3 `decoder_flac` 模块，Apache-2.0）。

## 重新编译（Windows / Linux，NDK）

环境：Android NDK（r27 测试通过）、CMake ≥ 3.21、Ninja。

```bash
cmake -S third_party/decoder_flac_jni -B third_party/decoder_flac_jni/build -G Ninja \
  -DCMAKE_TOOLCHAIN_FILE=$ANDROID_NDK/build/cmake/android.toolchain.cmake \
  -DANDROID_ABI=armeabi-v7a -DANDROID_PLATFORM=android-21 \
  -DCMAKE_BUILD_TYPE=Release \
  -DCMAKE_C_FLAGS="-Dfseeko=fseek -Dftello=ftell" \
  -DWITH_OGG=OFF -DINSTALL_MANPAGES=OFF -DBUILD_TESTING=OFF \
  -DBUILD_PROGRAMS=OFF -DBUILD_EXAMPLES=OFF -DBUILD_DOCS=OFF -DBUILD_CXXLIBS=OFF

cmake --build third_party/decoder_flac_jni/build --target flacJNI

cp third_party/decoder_flac_jni/build/libflacJNI.so app/src/main/jniLibs/armeabi-v7a/libflacJNI.so
```

### ⚠️ 两个坑

1. **`fseeko` / `ftello` 在 Android API < 24 不存在**。libFLAC 的 `metadata_iterators.c` 直接调用了它们，
   在 `ANDROID_PLATFORM=android-21` 下编译会报 `call to undeclared function 'fseeko'`。
   解决：加 `-DCMAKE_C_FLAGS="-Dfseeko=fseek -Dftello=ftell"`（音频文件 < 2GB，32 位偏移足够）。
2. 如果 CMake 目标链接 Android NDK 找不到 `android` / `log`，确认 `ANDROID_NDK` 路径与 toolchain 文件正确。

编译产物应为 ELF32 ARM（`armeabi-v7a`），导出 `Java_androidx_media3_decoder_flac_FlacDecoderJni_flac*` 符号。

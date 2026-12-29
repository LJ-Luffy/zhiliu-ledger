# 第三方许可

[MIT 许可证](LICENSE)适用于知流记账的原创部分。以下组件保留各自的版权和许可。打包或再分发时，请一并保留适用的许可和声明。

## 应用内资源

| 资源 | 使用方式 | 许可及版权声明 |
| --- | --- | --- |
| [Inter](https://github.com/rsms/inter) | 字体 | [SIL OFL 1.1](app/src/main/assets/INTER-LICENSE.txt) |
| [Noto Sans CJK SC、Noto Serif CJK SC](https://github.com/notofonts/noto-cjk) | 中文字体子集，去除部首别名，黑体轮廓转为 TrueType 以匹配 Android 的 PDF 字体类型 | [SIL OFL 1.1](app/src/main/assets/NOTO-LICENSE.txt) |
| [Lucide](https://github.com/lucide-icons/lucide) 0.562.0、[Feather](https://github.com/feathericons/feather) | 将选用的图标转为 Android 矢量资源，文件名以 `g_` 开头 | [ISC 及 MIT](app/src/main/assets/LUCIDE-LICENSE.txt) |

这三个许可文件随 APK 提供，可在「我的 → 使用说明与隐私」查看。

## 运行时组件与构建工具

AndroidX（包括 Jetpack Compose）、Kotlin 标准库、kotlinx.coroutines、kotlinx.serialization、JetBrains Annotations、Guava ListenableFuture 和 JSpecify 采用 [Apache License 2.0](licenses/Apache-2.0.txt)。[1.3.1 依赖清单](licenses/runtime-1.3.1.txt)列出构建时解析的模块与版本。R8 会移除未使用的代码。

可运行 `./gradlew :app:dependencies --configuration releaseRuntimeClasspath` 检查依赖树。版本声明见 [app/build.gradle](app/build.gradle) 和 [build.gradle](build.gradle)。

[Gradle Wrapper](https://github.com/gradle/gradle) 及启动脚本沿用 Gradle 的 [Apache License 2.0](licenses/Apache-2.0.txt) 与原始声明。构建与测试还使用 Android Gradle Plugin、Kotlin 插件、JUnit 和 JSON-java。测试依赖与测试用例不随正式 APK 分发。

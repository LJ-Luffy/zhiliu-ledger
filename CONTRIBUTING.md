# 参与知流记账

欢迎改进通知识别、兼容性和无障碍体验。讨论问题时请使用虚构的交易、账户和商户。涉及隐私或安全漏洞请[私密报告](SECURITY.md)。

## 构建与测试

准备 JDK 17、Android SDK Platform 36 和 Build Tools 35.0.0。可以直接用 Android Studio 打开项目，或配置好 `JAVA_HOME` 和 `ANDROID_HOME` 后在项目根目录运行以下命令。首次构建会下载 Gradle 和依赖，Android 应用本身没有联网权限。

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

Windows 下使用 `gradlew.bat`。开发版包名为 `dev.shisui.ledger.debug`，显示为「知流记账·开发」。调试时请使用模拟器或独立测试设备，不要将真实账本导入测试包。无需准备服务端、支付 API 密钥或项目发布证书。

### 可选的设备性能测试

确认 ADB 仅连接到测试设备后执行以下命令。测试器只接受开发包，使用缓存目录里的合成账本，完成后移除临时数据。

```sh
./gradlew :app:installDebug :app:installDebugAndroidTest
adb shell am instrument -w -e count 10000 dev.shisui.ledger.debug.test/dev.shisui.ledger.LedgerBench
```

## 代码入口

业务与界面位于 [app/src/main/kotlin/dev/shisui/ledger](app/src/main/kotlin/dev/shisui/ledger)，[单元测试](app/src/test/kotlin/dev/shisui/ledger)与[设备测试](app/src/androidTest/kotlin/dev/shisui/ledger/LedgerBench.kt)分别维护。

| 工作内容 | 入口 |
| --- | --- |
| 监听、授权、重连 | `AndroidServices.kt`、`ListenerMonitor.kt`、`ConnectionPlan.kt` |
| 新增来源、解析、合并相关通知 | `Sources.kt`、`NotificationFields.kt`、`PaymentParser.kt`、`Reconcile.kt` |
| 持久化、备份与换机 | `Repository.kt`、`Vault.kt`、`Archive.kt`、`Transfer.kt` |
| 统计、时段与 PDF | `Periods.kt`、`Statistics.kt`、`ReportPdf.kt` |
| 主界面、外观和交互 | `MainActivity.kt`、`Home.kt`、`UiKit.kt`、`ThemeGallery.kt` |

资源已随源码提交。常规编译无需运行 `tools/` 下的素材生成脚本。改动字体或图标时，请核对[第三方声明](THIRD_PARTY_NOTICES.md)。

## 提交改动前

- 新增通知规则时，提供一个能正确入账的虚构例子和容易误记的反例。比如「已支付 12.30 元」和「待支付 12.30 元」。同步维护[来源表](docs/1.2/通知来源.md)，检查跨来源去重。
- 修改账本格式时，请测试旧数据升级、加密备份恢复、重复合并和异常中断，确保失败时保留原账本。
- 不在日志中记录通知原文或账目。不要提交本机路径、密码、签名、数据库、备份或真实截屏。
- 提交合并请求时说明复现步骤、改动范围、运行过的测试和未覆盖的设备。界面改动可附虚构数据截图。

## 发布与独立分发

正式发布任务会核对首发证书和包名，缺少原签名时主动停止。此检查用于保护已有安装的覆盖更新。发布私钥不随仓库分发。

如果维护独立分支并向他人分发，请为自己的应用选择独立的应用标识、显示名称和长久保存的签名。在自己的分支相应调整 [Gradle 签名与标识检查](app/build.gradle) 和 [发布脚本](tools/release.sh)，保留项目及第三方许可声明。不要让用户卸载现有应用来解决签名冲突。

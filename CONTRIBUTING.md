# 参与知流记账

欢迎改进通知识别、兼容性和无障碍体验。讨论问题时请使用虚构的交易、账户和商户。涉及隐私或安全漏洞请[私密报告](SECURITY.md)。

## 构建与测试

准备 JDK 17、Android SDK Platform 36 和 Build Tools 35.0.0。可以直接用 Android Studio 打开项目，或配置好 `JAVA_HOME` 和 `ANDROID_HOME` 后在项目根目录运行以下命令。首次构建会下载 Gradle 和依赖，Android 应用本身没有联网权限。

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

Windows 下使用 `gradlew.bat`。开发版包名为 `dev.shisui.ledger.debug`，显示为「知流记账·开发」。调试时请使用模拟器或独立测试设备，不要将真实账本导入测试包。无需准备服务端、支付 API 密钥或项目发布证书。

### 维护中文字形和 PDF 报表

源码已包含打包用的字体，正常构建不需要安装字库。界面新增汉字后，在安装了 Noto Sans CJK 和 Noto Serif CJK 简体中文字库的环境里，按 [子集脚本](tools/font-subset.py) 配置字体路径。1.3.0 在 Python 3 和 FontTools 4.29.1 下生成。运行 `python3 tools/font-subset.py`，检查常规、中等、粗体和衬线四个文件。保持字形授权声明与应用内资源一起分发。

Android 写出的测试 PDF 使用 `FontFile2`。脚本把黑体的轮廓转换为 TrueType，并核对字符覆盖与字宽。把 OpenType 文件改扩展名无法完成转换。涉及报表的改动还要检查中文搜索、退款金额、续页、首尾页码以及附带明细时是否排除了备注。可用 [FontTools 子集工具](https://fonttools.readthedocs.io/en/latest/subset/index.html)和[曲线转换说明](https://fonttools.readthedocs.io/en/latest/pens/cu2quPen.html)对照脚本。

### 回放通知

[回放说明和来源索引](docs/通知回放.md)列出了公开材料和测试边界。用虚构数据补充 [receipts.tsv](app/src/test/resources/receipts.tsv)。同一条样例会经过通知提取、解析、入账、重发和备份合并，新增的可入账样例还会自动派生失败、待审核和附加金额等反例。请按需在 [ReceiptSequenceTest.kt](app/src/test/kotlin/dev/shisui/ledger/ReceiptSequenceTest.kt) 中增加跨应用到达顺序和重复更新案例。

```sh
./gradlew :app:testDebugUnitTest --tests 'dev.shisui.ledger.Receipt*'
```

### 可选的通知和设备性能测试

确认 ADB 仅连接到测试设备后执行以下命令。测试器只接受开发包，使用缓存目录里的合成账本，完成后移除临时数据。它先用 [Android 原生通知样例](app/src/androidTest/kotlin/dev/shisui/ledger/BankNotificationFixtures.kt) 检查分组、隐私占位、支付与退款、重复回调和加密重开账本，并用同一份 TSV 在 Android 系统中回放通知字段，再用系统 PDF 阅读器渲染包含退款和 43 笔明细的测试月报，最后运行性能测试。样例在进程内创建，不会连接银行或投递到系统通知栏。

```sh
./gradlew :app:installDebug :app:installDebugAndroidTest
adb shell am instrument -w -e count 10000 dev.shisui.ledger.debug.test/dev.shisui.ledger.LedgerBench
```

同一轮会输出 `12-month-scan` 与 `12-month-index`。两者计算同一账本连续十二个月的合计，分别使用逐笔扫描、时间区间查找。先断言每个月的笔数、收入、付款和退款完全相同，再各记录 11 次耗时。结果用于排查回退，不作为帧率、整页打开速度或特定机型的承诺。

如需验证真实的断开和重连回调，另用隔离的模拟器，允许开发包使用通知，保留至少一个来源并关闭「重连时自动补记」。以下测试会短暂断开开发包自己的通知服务，等待系统重新接通，核对新连接和时间记录。不会变更系统授权。

```sh
adb shell am instrument -w -r -e checkConnection rebind dev.shisui.ledger.debug.test/dev.shisui.ledger.LedgerBench
```

同一台模拟器也可以运行下面的整组回归测试。将示例中的序列号换成目标模拟器。使用一次性的主用户环境，保持屏幕唤醒，勿使用装有个人数据的设备。测试会结束开发包进程，不能对正式包使用。

```sh
tools/check-connection.sh emulator-5554
```

- `audit` 移除开发包的周期检查，模拟回到前台，验证任务补回且连接未切换。
- `rebind` 调用安卓的 `requestUnbind()`，确认出现新的连接回调。
- `interrupted` 在已有连接上注入断开回调，核对一次性任务的参数。测试进程结束后，脚本只观察系统绑定和任务列表，不以命令启动检查。系统有可能在观察开始前就重新绑定，也可能因省电推迟检查。超时请确认系统状态再复查。

脚本在模拟器端过滤系统输出，不写入通知内容。测试本身不会申请授权、修改来源或开启银行提醒补记。不要把个人通知、设备日志或账本提交到仓库。

## 代码入口

业务与界面位于 [app/src/main/kotlin/dev/shisui/ledger](app/src/main/kotlin/dev/shisui/ledger)，[单元测试](app/src/test/kotlin/dev/shisui/ledger)与[设备测试](app/src/androidTest/kotlin/dev/shisui/ledger/LedgerBench.kt)分别维护。

| 工作内容 | 入口 |
| --- | --- |
| 监听、授权、重连 | `AndroidServices.kt`、`AndroidReceipt.kt`、`ListenerMonitor.kt`、`ConnectionPlan.kt`、`ConnectionCheckJob.kt`、`ConnectionHelp.kt` |
| 处理记录与银行通知补记 | `DeliveryLog.kt`、`BankCheck.kt`、`BankCheckPage.kt`、`Repository.kt` |
| 新增来源、解析、合并相关通知 | `Sources.kt`、`NotificationFields.kt`、`BankReceipts.kt`、`ReceiptAmounts.kt`、`ReceiptTemplates.kt`、`PaymentParser.kt`、`Reconcile.kt` |
| 持久化、备份与换机 | `Repository.kt`、`Vault.kt`、`Archive.kt`、`Transfer.kt` |
| 时间区间、账单和搜索 | `EntryTimeline.kt`、`LedgerOverview.kt`、`EntryQuery.kt`、`EntriesPage.kt` |
| 统计、时段与 PDF | `Periods.kt`、`Statistics.kt`、`ReportSeries.kt`、`Trend.kt`、`ReportPdf.kt` |
| 记账键盘和预算 | `Editor.kt`、`AmountDraft.kt`、`QuickPad.kt`、`BudgetPage.kt` |
| 主界面、外观和交互 | `MainActivity.kt`、`Home.kt`、`Dock.kt`、`CalendarPage.kt`、`UiKit.kt`、`Lake.kt`、`ThemeGallery.kt` |

资源已随源码提交。常规编译无需运行 `tools/` 下的素材生成脚本。改动字体或图标时，请核对[第三方声明](THIRD_PARTY_NOTICES.md)。

## 提交改动前

- 新增通知规则时，提供一个能正确入账的虚构例子和容易误记的反例。比如「已支付 12.30 元」和「待支付 12.30 元」。同步维护[来源表](docs/1.2/通知来源.md)，检查跨来源去重。
- 修改账本格式时，请测试旧数据升级、加密备份恢复、重复合并和异常中断，确保失败时保留原账本。
- 不在日志中记录通知原文或账目。不要提交本机路径、密码、签名、数据库、备份或真实截屏。
- 提交合并请求时说明复现步骤、改动范围、运行过的测试和未覆盖的设备。界面改动可附虚构数据截图。

## 自行签名的独立版

`main` 分支在 1.2.0 发布后新增了 `standalone` 构建类型。它沿用正式版的代码优化和资源压缩，输出未签名 APK。使用时无需修改正式发布检查。

| 构建类型 | 默认应用标识 | 适用场景 |
| --- | --- | --- |
| `debug` | `dev.shisui.ledger.debug` | 本地调试和设备测试 |
| `standalone` | `dev.shisui.ledger.standalone` | 使用自己的证书签名和维护 |
| `release` | `dev.shisui.ledger` | 原应用更新，核对首发证书和包名 |

在项目根目录运行以下命令。签名示例使用 Android SDK Build Tools，请将 `/path/to/your-release.jks` 换成自己的密钥库路径，按工具提示输入密码。原始密钥和密码应保存在仓库外。

```sh
./gradlew :app:assembleStandalone
apk=app/build/outputs/apk/standalone/app-standalone-unsigned.apk
zipalign -c -P 16 4 "$apk"
apksigner sign --ks /path/to/your-release.jks --out app-standalone.apk "$apk"
apksigner verify --print-certs app-standalone.apk
```

可查阅 Android 的[签名指南](https://developer.android.com/studio/publish/app-signing)、[对齐检查](https://developer.android.com/tools/zipalign)和 [apksigner 说明](https://developer.android.com/tools/apksigner)。

对外分发自己的版本时，建议先在 [standalone 配置](app/build.gradle)中选择专用的应用标识后缀，并调整[显示名称](app/src/standalone/res/values/strings.xml)。后续更新保持相同标识与签名，递增版本号，并保留项目及第三方许可声明。不同包名的账本相互独立，需要迁移时请先[导出加密备份](docs/使用指南.md#换机与更新)。

原项目的[发布脚本](tools/release.sh)仅用于已有正式版的覆盖更新。缺少原签名会主动停止。不要让用户卸载现有应用来解决签名冲突。

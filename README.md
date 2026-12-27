# 知流记账 · Zhiliu Ledger

一款为 Android 设计的本地人民币账本。收到支付通知时帮你记一笔，晚上再一起核对。**无需注册，没有联网权限，账本保存在手机上。**

[下载 Android 安装包](https://github.com/LJ-Luffy/zhiliu-ledger/releases/download/v1.2.0/zhiliu-ledger-1.2.0.apk)　·　[版本与校验值](https://github.com/LJ-Luffy/zhiliu-ledger/releases/latest)　·　[使用指南](docs/使用指南.md)　·　[通知来源](docs/1.2/通知来源.md)　·　[参与开发](CONTRIBUTING.md)

![知流记账 1.2.0 的账本、月报、通知连接自检和来源选择，使用模拟器与虚构账目](docs/1.2/预览.png)

## 开始使用

需要 Android 8.0 或更高版本。新安装会得到一本[空账本](docs/1.2/首次打开.png)。点底部的「＋」就能手动记账，自动记账按需开启。

1. 在「我的 → 自动记账」开启系统的**通知使用权**，在「通知来源」中只保留需要的应用。
2. 打开微信、支付宝或银行应用自己的交易提醒。回到知流，点「连接自检」查看系统能否送达测试通知。
3. 在「我的 → 每日晚报」允许**发送通知**，默认每天 21:30 静默汇总一次。可改时间或关掉晚报。

**已经安装过「余白」或「知流记账」？** 先在「我的 → 备份与换机」导出加密备份，再直接安装新版并选择「更新」。遇到签名冲突请保留旧应用，切勿卸载或清除数据。[查看换机和合并步骤](docs/使用指南.md#换机与更新)

## 日常能做什么

| 场景 | 操作 |
| --- | --- |
| 同一笔消费收到多条通知 | 尝试关联钱包、银行与商户提醒。疑似重复的记录可在「待确认」核对 |
| 查一笔钱花在哪里 | 在[账本](docs/1.2/账本.png)按日或月查看，跨月搜索，按账户、类别或来源查明细 |
| 看收支变化 | [统计](docs/1.2/报告.png)支持日、周、月、年和自选起止日期。可导出 PDF 和 CSV，见[虚构账目年报](docs/1.2/年报样例-虚构账目.pdf) |
| 换手机或合并两本账 | 导出带密码的 `.sui`，在新手机预览后恢复或合并。同一记录编号不会重复导入 |
| 选择外观 | [12 套账本主题](docs/1.2/账本主题.png)支持先预览再应用，桌面统一使用[轻舟图标](docs/1.2/知流.png) |

## 隐私与识别范围

系统的通知使用权范围很广。知流在本机筛选来源、识别交易，不保存通知原文，不读取短信箱，不登录支付账户。内置 149 个应用包名和 1 个银行短信通知入口，支持自定义来源。

只能处理**授权并连接后新送达、内容可读**的通知。没有提醒、金额被隐藏、系统限制后台运行或通知文案变化，都可能导致漏记或误判。请以支付渠道的实际账单为准。[排查漏记](docs/使用指南.md#已授权但没记上) · [查看验证范围](docs/验证与兼容.md)

本机副本不能代替换机备份。请将加密备份和密码分开保存。PDF 与 CSV 是未加密的报表，不能用于恢复账本。反馈问题时请使用虚构示例，勿上传真实账单、通知或备份文件。

## 从源码构建

使用 JDK 17、Android SDK Platform 36 和随仓库提供的 Gradle Wrapper。通过 Android Studio 打开项目，或设置 `ANDROID_HOME` 后运行以下命令。Windows 使用 `gradlew.bat`。

```sh
git clone https://github.com/LJ-Luffy/zhiliu-ledger.git
cd zhiliu-ledger
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

开发版位于 `app/build/outputs/apk/debug/app-debug.apk`，包名以 `.debug` 结尾，与正式版分开存储。需要自己签名时，可运行 `./gradlew :app:assembleStandalone` 生成[独立版](CONTRIBUTING.md#自行签名的独立版)。这两种构建均不需要项目的发布密钥。

[开发与测试说明](CONTRIBUTING.md) · [报告安全问题](SECURITY.md)

## 许可证

项目原创部分使用 [MIT 许可证](LICENSE) © 2026 LJ-Luffy。允许商用、修改和再分发，请保留版权及许可声明。字体、部分界面图标、Gradle Wrapper 和依赖库遵循[各自的许可](THIRD_PARTY_NOTICES.md)。

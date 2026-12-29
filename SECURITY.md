# 安全问题与隐私

发现可能暴露账目、通知、密钥或绕过账本锁的问题时，请使用 [GitHub 私密报告](https://github.com/LJ-Luffy/zhiliu-ledger/security/advisories/new)。请先用虚构账本复现，提供受影响版本、系统版本、操作步骤和可能的影响。

请勿在公开问题、合并请求或私密报告里附带真实账单、通知正文、完整日志、银行卡信息、验证码、备份文件、密码或任何签名材料。一般使用问题可查看[使用指南](docs/使用指南.md)或使用虚构数据[提交问题](https://github.com/LJ-Luffy/zhiliu-ledger/issues/new/choose)。

## 核对安装包

建议从[本项目的版本页](https://github.com/LJ-Luffy/zhiliu-ledger/releases)获取 APK。每个文件的 SHA-256 应与对应版本的校验表一致。Android 安装包还可以用 Android SDK Build Tools 中的 `apksigner` 核对。

```sh
sha256sum -c SHA256SUMS.txt
apksigner verify --print-certs zhiliu-ledger-1.2.5.apk
```

- 正式版应用标识为 `dev.shisui.ledger`。
- 发布证书 SHA-256 为 `6156b6379af98519e1d4d24d820bff282946d20f4a02c889c28dcfe4e23b3948`。
- 升级前请另存加密备份。安装时若提示签名不符，请停止安装，保留原应用及数据。

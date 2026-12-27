# 参与开发

先从 [README](README.md) 构建调试版。欢迎改进移动端体验、增加协议兼容性测试或移植到其他平台。当前发布的是 Android 原生实现，iOS 和原生鸿蒙需要适配 SSH 库、密钥存储、界面、后台策略与文件选择器。跨平台开发可以先借用[协议分层和状态管理](docs/architecture.md)的思路。

## 提交改动

1. 在自己的分支做一项明确的改动。涉及连接的变更请写出适用平台、服务版本、是否依赖共享模式，以及失败时的表现。
2. 运行 `./gradlew testDebugUnitTest compileDebugAndroidTestKotlin assembleDebug`，Windows 使用 `.\gradlew.bat`。界面改动建议覆盖小屏、深色模式以及两台主机切换。
3. 在隔离测试设备上按需运行 `connectedDebugAndroidTest`，先阅读[设备测试](app/src/androidTest/java/com/codex/remote/)，不要拿存有真实凭据和工作会话的手机做破坏性测试。
4. 更新相关文档和测试。按 [Apache 2.0](LICENSE) 保留原有署名、许可和修改说明。提交前检查 `git diff --cached --check` 和 `git diff --cached`。

## 报告问题

请附应用和系统版本、电脑系统、Codex 版本、当前连接方式、触发步骤、预期结果和实际现象。网络问题请区分直连、中继、SSH 往返与服务响应。附件问题请说明格式、大小区间和有没有看到重试按钮。用虚构数据替代实际地址、账号、路径、对话编号和项目名。

涉及账号、凭据或访问权限的问题请先看[安全说明](SECURITY.md)。

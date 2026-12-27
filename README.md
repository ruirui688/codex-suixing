<div align="center">

# Codex 随行

**在手机上继续电脑里的 Codex 对话。**

Android · Kotlin · Jetpack Compose · SSH

[为什么用 SSH](docs/why-ssh.md) · [开始连接](docs/setup.md) · [直连和延迟实测](docs/networking.md) · [常见问题](docs/troubleshooting.md) · [实现原理](docs/architecture.md) · [安全说明](SECURITY.md)

<img src="docs/images/hosts.png" alt="同时连接两台电脑" width="30%"> &nbsp; <img src="docs/images/chat.png" alt="远程对话与工具调用" width="30%"> &nbsp; <img src="docs/images/quota.png" alt="远程账号、剩余额度、重置时间和延迟" width="30%">

<sub>多台电脑　·　远程对话　·　账号与额度。预览使用虚构数据。</sub>

</div>

离开电脑时，任务还在跑。打开手机，切到那台电脑，看看刚刚改了哪些文件，回复一个待确认的问题，或者补一句「先把测试跑完」。

Codex 随行是一款独立开发者维护的 Android 客户端，基于 [Codex Remote for Android](https://github.com/liuhao-labs/codex-remote-android) 改进。它通过 SSH 调用电脑上的 Codex，支持使用现有的 Tailscale 网络。手机无需登录同一个 ChatGPT 账号，电脑需要有可用的 Codex 身份。项目与命令留在远端环境执行，模型请求仍按那台电脑上的 Codex 配置发送。

> **能否接着操作桌面正在运行的对话？** 取决于两端是否接入同一个支持共享的 Codex 服务。如果远端只允许读取历史，应用会明确显示「只读」，保留桌面上的任务和写入锁。详见[两种连接模式](docs/architecture.md#共享服务和独立进程)。

## ChatGPT 已经有远程功能，为什么还做随行？

假设你家里和办公室各有一台电脑，两边都配好了 Codex，却用着不同的账号。出门时，你只想知道测试跑完了没，再给其中一台补一句「先别部署」。

[ChatGPT 原生远程](https://developers.openai.com/codex/remote-connections/)支持多台主机。手机与配对的桌面端需要使用同一 ChatGPT 账号和工作区。对已经用 SSH 管理多台电脑、每台电脑有独立开发环境的人来说，这个要求有时不方便。

随行参考桌面端连接 SSH 项目的方式，把 SSH 客户端放到手机里。手机用各台电脑认可的密钥登录，Codex 沿用目标环境的身份。你可以在家用局域网，在外用 Tailscale 等私有网络。**手机能连上目标电脑的 SSH 服务就够了，模型访问仍由电脑负责。** [了解两种方式的取舍、账号边界和网络要求](docs/why-ssh.md)。

## 能做什么

| 使用场景 | 手机上的操作 |
| --- | --- |
| 家里和办公室各有一台电脑 | 给主机取别名，同时保持多条 SSH 连接，切换项目、草稿和待审批事项。 |
| 在外面跟进长任务 | 查看流式输出、命令、文件变更、Markdown 表格。在服务支持时追加指令、回答问题、批准或中断任务。 |
| 取回电脑上的输出 | 生成和查看的图片直接在聊天中预览，可双指缩放、保存原图。详见[图片传输](docs/attachments.md)。 |
| 确认正在使用哪个账号 | 查看远端返回的账号、订阅类型、剩余额度和重置时间。缺少数据时明确提示，不拿上下文余量推算。 |
| 从 Wi-Fi 切到移动网络 | 对可恢复的中断自动重连，尝试回到原对话，不自动重复发送上一条任务。 |
| 排查卡顿 | 分别显示 SSH 往返和 Codex 服务响应。可选局域网优先和前台 Wi-Fi 低延迟模式。 |

## 第一次使用

1. 准备一台 Android 8.0 或更高版本的手机，以及一台允许你通过 SSH 登录、可运行 Codex 的 Windows、Linux 或 macOS 电脑。先在目标账号环境确认 `codex --version`。
2. [从源码构建](#从源码构建)并安装调试版。外出使用时，先保证两端在可互访的 Tailscale 网络中。仅在家里使用时，也可以直接填局域网地址。
3. 打开「远程 → 添加电脑」，填写别名、电脑地址、SSH 端口和电脑用户名。推荐选择「手机密钥」，把公钥授权到这台电脑。首次连接请通过可信渠道核对主机指纹。
4. 选择项目和对话。需要第二台电脑时再添加一条连接，分别确认它的公钥授权和主机指纹。

[完整配置指南](docs/setup.md) 包括 Windows 管理员账户、SSH 登录环境、手机密钥、多设备和共享服务检查。电脑不需要安装本项目的配套程序，连接时会通过 SSH 调用已有的 Codex 可执行文件。

## 从源码构建

首个公开版本提供源码，不附带预签名 APK。使用 JDK 17 或 21、Android SDK Platform 35 和 Build Tools 34.0.0。用 Android Studio 打开项目，或设置 `ANDROID_HOME` 后在命令行执行以下步骤。首次构建需能访问 Gradle、Google Maven 和 Maven Central。

```sh
git clone https://github.com/ruirui688/codex-suixing.git
cd codex-suixing
./gradlew testDebugUnitTest assembleDebug
```

在 Windows PowerShell 中最后一行改为 `.\gradlew.bat testDebugUnitTest assembleDebug`。安装包位于 `app/build/outputs/apk/debug/app-debug.apk`。连接自己的测试设备后可执行 `adb install -r app/build/outputs/apk/debug/app-debug.apk`。已有同包名应用时，升级要求签名一致。卸载会丢失本地连接和手机密钥，请先确认有其他登录方式。

项目固定使用 Gradle 8.9，分发包 SHA-256 来自 [Gradle 官方校验值](https://gradle.org/release-checksums/)。`assembleRelease` 默认生成未签名 APK。自行分发请使用自己的签名，详见[发布安全](SECURITY.md)。

## 为什么会有这些设计

- [同一个 Wi-Fi 下，为什么走 Tailscale 还会绕远？](docs/networking.md) 从 NAT 打洞、DERP、对端中继讲到如何验证实际路径，附三组匿名对照数据。
- [为什么退出界面后反复重连？为什么能看到项目却发不出消息？](docs/troubleshooting.md) 从系统冻结、连接探测、SSH 身份和对话写锁分别定位。
- [从屏幕上的按钮到电脑上的任务](docs/architecture.md) 包括多设备会话隔离、SSH 内的两种传输、历史分页、恢复策略和额度来源。

## 参与和许可

请先阅读 [贡献指南](CONTRIBUTING.md)。一般问题可提交 [Issue](https://github.com/ruirui688/codex-suixing/issues)，涉及隐私、密钥或访问控制的问题请走[私密报告渠道](SECURITY.md)。

基于 Hao Liu 的 [Codex Remote for Android v0.1.2](https://github.com/liuhao-labs/codex-remote-android/tree/372581ad5cc66677d5322a9a447a03277d36ce15)，按 [Apache License 2.0](LICENSE) 发布。见 [NOTICE](NOTICE) 和 [变更记录](CHANGELOG.md)。本项目与 OpenAI、Tailscale 无官方隶属关系。

*An independent Android SSH client for Codex on your computers. Connect multiple hosts, follow shared sessions when supported, and inspect latency and usage limits from your phone.*

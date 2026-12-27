# Android 客户端架构

客户端通过 SSH 调用电脑上的 Codex app-server。模型请求、文件操作和命令执行都发生在目标电脑的运行环境中。手机负责选择主机、展示对话、发送指令和处理审批。手机不需要登录与电脑相同的 ChatGPT 账号，目标电脑仍需要可用的 Codex 身份和相应权限。

```mermaid
flowchart TD
    UI["Compose 界面"] --> DS["DeviceSessions"]
    DS --> VM["每台电脑独立的 AppViewModel"]
    VM --> Store["连接记录与 Android Keystore"]
    VM --> RPC["CodexRpcClient"]
    RPC --> SSH["SSH 执行通道"]
    SSH -->|共享服务可用| Proxy["app-server proxy"]
    Proxy --> Shared["已有的共享服务"]
    SSH -->|允许独立连接| Local["独立 app-server 进程"]
    Shared --> Threads["目标电脑的项目与对话"]
    Local --> Threads
```

## 一台手机，多个独立会话

`DeviceSessions` 用保存的连接 ID 关联会话。每个会话有自己的 `ViewModelStore`、`AppViewModel`、RPC 客户端、对话选择、待审批请求和恢复任务。设备列表只汇总各连接的状态、延迟、局域网路径、共享模式及重连标记。工作区通过 `current` 订阅当前主机，切换时重新绑定组件和操作回调。

- 切换到已经连接的电脑会复用会话，其他电脑仍可继续接收事件。主动断开只清理指定会话，删除连接还会移除保存的记录。
- 每台电脑在内存中最多保留 12 份最近使用的草稿，包括文本、提及、附件和目标模式。主动断开、进程终止或超出缓存容量均可能清除草稿。
- 冷启动仅尝试恢复最近使用的一条连接。设备别名用于展示，修改别名不会重新指定 SSH 目标。

## 连接与身份验证

主机验证和用户登录是两个步骤。首次连接时，客户端先取得 SSH 主机公钥的 SHA-256 指纹并暂停，待用户核对、确认后重新连接。已保存的指纹与目标不符时，客户端拒绝该目标。修改主地址或端口会清除原指纹，需要重新确认。

连接记录保存在 Preferences DataStore。主机名、端口、登录名和主机指纹等元数据与加密凭据分开处理。密码、导入的私钥和私钥口令由 Android Keystore 管理的 AES 密钥以 GCM 模式加密后保存。SSHJ 从内存加载导入的私钥。更改主机、端口、用户名或认证方式后，不能沿用原记录中保存的密码和导入私钥。

选择手机密钥时，应用通过 Android Keystore 创建或复用本次安装的 ECDSA P-256 密钥。每台电脑须分别授权公钥。SSH 登录权限取决于远端账户和服务端配置，可能超出当前 Codex 项目。删除手机上的连接不会撤销电脑上的公钥授权。

### 地址选择

首次信任始终通过主地址建立。若另行填写了有效的私有 IPv4 地址，后续连接优先尝试该地址，并核验同一主机指纹。局域网地址不可达或身份不符时，可回到主地址重新验证。用户认证失败不会通过更换地址反复尝试。

客户端不扫描局域网。使用 Tailscale 地址时，直连或中继由网络层选择。应用能判断是否使用显式配置的局域网地址，无法仅凭 SSH 延迟识别具体中继节点。

## 共享服务和独立进程

登录成功后，客户端确认远端平台和 Codex 版本，并用 `codex app-server daemon version` 探测已有服务。Windows 使用 PowerShell 查找命令行程序或桌面应用附带的可执行文件，其他受支持的平台通过登录 shell 调用 Codex。

| 连接方式 | 数据通道 | 行为边界 |
| --- | --- | --- |
| 共享服务 | `codex app-server proxy`，在 SSH 执行通道上收发 WebSocket 帧 | 两端接入同一服务并打开同一对话，才有机会看到相同的实时事件。可用操作取决于服务端返回的任务状态和权限。 |
| 独立进程 | `codex app-server --listen stdio://`，通过标准输入输出传递 JSON 消息 | 普通连接在共享探测或握手失败时可以使用此路径。即使能列出同一条历史，也可能无法取得写入权。 |

两种方式都复用已认证的 SSH 连接，无需开放额外的应用监听端口。原会话通过共享服务连接时，自动恢复仍要求共享服务可用，避免重连后悄悄切换到独立进程。

## RPC 与对话历史

`CodexRpcClient` 为请求分配 ID，串行写入并按 ID 匹配响应。接收循环还会分发增量消息、任务状态、审批和账号事件。共享通道的接收队列有容量上限，队列满时读取线程等待消费者，减少切回前台时大量事件同时到达造成的断流。

1. **初始化。** 完成 `initialize` 后并发获取账号、模型、对话列表、协作模式和权限配置。客户端按项目组织对话。
2. **打开对话。** `thread/resume` 优先请求最近 5 轮的完整内容。服务端未返回初始页或内联记录时，客户端优先调用 `thread/turns/list`，必要时才调用 `thread/read`。明确不支持分页时采用兼容请求。
3. **向前翻页。** 客户端用 `thread/turns/list` 和游标加载更早的轮次，按消息 ID 合并时间线，遇到重复游标就停止翻页。
4. **遇到独占写入。** 服务端报告已有写入者时，客户端切到只读模式，优先请求摘要。必要时补读最新轮次的条目、单轮完整记录，或通过 `thread/read` 获取内联历史。页面在前台时约每 8 秒刷新一次。只读模式保留已显示内容，不强制解除写锁，也不追加指令。

已保存的历史可能晚于实时输出。恢复对话后，追加指令和中断操作需要可用的活动任务 ID。客户端不会在重连时自动重发上一条用户指令。

### 轮次、延迟输出和代码变更

轮次标记为 `summary` 或 `notLoaded` 时，客户端使用 `thread/items/list` 按游标补齐该轮。若返回的条目带有 `outputDeferred: true`，再按原会话和轮次调用 `thread/items/read`，每批最多 100 个条目。返回顺序可能不同，按条目 ID 和类型核对后归回原位。未读完就超时、游标循环或指定输出缺失时，当前加载失败，避免把部分记录当成完整结果。图片字段的处理见[图片传输说明](attachments.md)。

实时的 `turn/diff/updated` 携带该轮全部改动的最新快照。手机按会话和轮次替换旧内容，收到空值便清除汇总。展开本轮最后一张文件修改卡片可切换「查看本轮汇总」和「查看这次修改」。如果服务只推送了汇总，界面单独显示一次「本轮更改」。重新连接后，以服务保存的历史为准，临时汇总可能消失。

## 生命周期和故障恢复

`MainActivity` 将前后台变化和默认网络可用事件传给各会话。开启后台保持且至少有一个连接在线或正在恢复时，应用会在可见期间尝试启动 `connectedDevice` 前台服务并显示通知。SSH 连接归各会话持有。前台服务不独立运行对话，也不保证系统不会冻结应用或回收进程。

已连接的 SSH 套接字开启 TCP 保活并取消空闲读超时，SSHJ 的保活间隔为 15 秒。客户端另用 `account/read` 检查 Codex 是否仍有响应，正常前台间隔约 15 秒，允许后台保持时约 35 秒。远端返回 RPC 错误也表明通道有响应。连续两次检查失败或数据流已结束才触发断线处理。

遇到可恢复的临时故障，客户端按约 0.65、1.5、3、6、12、20 秒的间隔尝试重连。每次尝试前检查主机 ID、已信任指纹、编辑状态及前后台条件。身份验证失败、待确认的主机指纹和不兼容的远端环境需要用户处理。重连成功后，若原对话 ID 仍在该主机返回的列表中，客户端尝试重新打开它。

## 图片与文件

结构化图片事件复用已有连接的 Codex 文件接口。普通聊天文字不会触发文件读取。详见[附件传输](attachments.md)。

## 如何理解延迟

| 指标 | 采样方法 | 用途 |
| --- | --- | --- |
| SSH 往返时间 | 通过已有 SSH 连接发送要求应答的 `keepalive@openssh.com` 全局请求。明确的否定应答同样算完成一次往返。 | 观察连接路径和 SSH 端点的响应。单次超时不会触发重连。 |
| Codex 服务响应时间 | 计量一次 `account/read` 调用所用时间。 | 包含网络、远端处理和客户端解析，不代表模型生成速度。 |

SSH 采样只在应用可见时运行。初始样本间隔约 520 毫秒，之后约每 10 秒采样。收集满 3 个有效值后显示最近 3 次的中位数，连续两次无有效值则清空显示。单次等待上限为 2.5 秒。SSH 全局请求按顺序匹配，旧请求尚未收到回复时不会继续叠加探测。

在支持的 Android 版本上，应用可在前台有活动连接时请求 Wi-Fi 低延迟模式。该选项不改变蜂窝网络或中继路由。

## 账号与剩余额度

客户端通过 `account/read` 读取电脑端的账号状态，设置 `refreshToken=false`。收到 `account/updated` 时重新查询账号与模型。周期检查若发现账号已变化，会清除旧额度并尝试重新加载。

连接完成或打开连接状态页时，应用会请求 `account/rateLimits/read`。收到 `account/rateLimits/updated` 后按额度 ID 更新对应数据。客户端兼容单组和多组额度，按时间窗口计算剩余百分比，并在有重置时间时按本地时间显示。

服务端未提供额度时，界面会标明缺少数据。刷新失败后仍有缓存时，详情会提示数据来自上次读取。对话的上下文令牌用量单独来自 `thread/tokenUsage/updated`，无法据此推算账号剩余额度。

## 技术选型与源码导航

| 模块 | 技术与入口 |
| --- | --- |
| 构建与界面 | [Android 构建配置](../app/build.gradle.kts) 采用 Kotlin、Jetpack Compose、Material 3。工作区见 [WorkspaceScreen](../app/src/main/java/com/codex/remote/ui/screens/WorkspaceScreen.kt)，Markdown 与表格渲染见 [ChatTable](../app/src/main/java/com/codex/remote/ui/screens/ChatTable.kt)。 |
| 状态管理 | [DeviceSessions](../app/src/main/java/com/codex/remote/DeviceSessions.kt) 管理主机切换，[AppViewModel](../app/src/main/java/com/codex/remote/AppViewModel.kt) 使用协程与 StateFlow 驱动连接和对话，[HostDrafts](../app/src/main/java/com/codex/remote/ui/HostDrafts.kt) 管理内存草稿。 |
| 保存和认证 | [ConnectionStore](../app/src/main/java/com/codex/remote/data/store/ConnectionStore.kt)、[SecretCipher](../app/src/main/java/com/codex/remote/data/security/SecretCipher.kt)、[PhoneKey](../app/src/main/java/com/codex/remote/data/security/PhoneKey.kt) |
| 传输 | [SshAppServerTransport](../app/src/main/java/com/codex/remote/data/ssh/SshAppServerTransport.kt) 封装 SSHJ，[SharedRpcSocket](../app/src/main/java/com/codex/remote/data/ssh/SharedRpcSocket.kt) 适配 Java-WebSocket，[LanRoute](../app/src/main/java/com/codex/remote/domain/LanRoute.kt) 筛选候选地址。 |
| 协议与额度 | [CodexRpcClient](../app/src/main/java/com/codex/remote/data/rpc/CodexRpcClient.kt) 使用 Kotlin Serialization 处理 JSON，[QuotaParser](../app/src/main/java/com/codex/remote/data/rpc/QuotaParser.kt) 解析额度，[Quota](../app/src/main/java/com/codex/remote/ui/screens/Quota.kt) 展示快照。 |
| 系统生命周期 | [MainActivity](../app/src/main/java/com/codex/remote/MainActivity.kt)、[SessionService](../app/src/main/java/com/codex/remote/SessionService.kt)、[WifiLatencyMode](../app/src/main/java/com/codex/remote/WifiLatencyMode.kt) |
| 回归测试 | [单元测试](../app/src/test/java/com/codex/remote/) 与 [Android 界面测试](../app/src/androidTest/java/com/codex/remote/) |

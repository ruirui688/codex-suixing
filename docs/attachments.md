# 电脑生成的图片，怎样到达手机

## 使用方法

在对话中让 Codex 生成一张图。工具查看图片时，结构化的 `imageView` 事件也会显示缩略图。收到可读取的生成结果后，聊天中会出现缩略图。点开可双指缩放和拖动，点「保存原图」通过系统文件选择器指定位置。预览会降采样，保存时写入收到的原始字节。原图可能带有元数据。

## 为什么旧版只显示路径

旧版将 `imageGeneration.savedPath` 拼进工具消息。这个字段指向电脑的文件系统，Android 无法把它当成本机文件打开。我们核对了 [Codex app-server 的文件接口](https://developers.openai.com/codex/app-server/)、[生成事件的公开类型](https://github.com/openai/codex/blob/main/codex-rs/app-server-protocol/schema/typescript/ImageGenerationItem.ts) 和[文件返回类型](https://github.com/openai/codex/blob/main/codex-rs/app-server-protocol/schema/typescript/v2/FsReadFileResponse.ts)，还用本机 `codex app-server generate-ts` 导出的类型对照了不同版本。

在一次 Windows 主机的只读复测中，使用同一条历史分别请求普通分页和延迟取图分页。服务都在 `result` 中直接返回了图片。解码后的 3,353,450 字节与原文件逐字节相同。这种情况只需渲染消息，完全可以省去额外的文件读取。

下面是随行在 SSH 上使用的官方接口。手机消费结构化事件，沿用当前服务和账号，不需要另建文件服务器。界面由 Android Compose 绘制，未打包官方桌面应用的界面资源。

```mermaid
sequenceDiagram
    participant P as Android 聊天页
    participant C as 电脑的 Codex 服务
    C-->>P: imageGeneration、imageView 或历史条目
    alt 提供内联图片 result
        P->>P: 检查大小并解码
    else 提供 imageRef
        P->>C: thread/images/read，携带会话、轮次、条目和内容序号
        C-->>P: result 或内联 url
    else 提供 savedPath 或 path
        P->>C: fs/getMetadata 检查目录和文件
        P->>C: fs/readFile 请求原文件
        C-->>P: dataBase64
        P->>C: 再次检查文件元数据
        P->>P: 比对大小、解码、生成预览
    else 只有 fileId
        P->>P: 提示在电脑端查看
    end
    P->>P: 用户选择位置后保存原始字节
```

## 统一处理历史和实时消息

服务返回已有历史时，按官方 `ThreadItem` 解码。实时的 `item/started` 和 `item/completed` 走同一个入口。用户发出的图片、生成图、查看图和工具返回的图片都交给同一预览组件。只有服务明确提供的图片来源才会触发读取。上传图片仍使用 Codex 用户输入块。

当服务支持延迟取图时，分页请求可以带 `deferImages`。记录中的 `imageRef` 标明所属轮次、条目和原始内容序号，手机使用选中的 `threadId` 和这些字段调用 `thread/images/read`，并传递可选的 `sourceKey`。该能力随 Codex 版本变化，可通过 `codex app-server generate-ts --experimental --out ./protocol` 查看本机类型。未提供引用的服务可以直接返回图片内容或远程路径。云端 `fileId` 本身不包含图片字节。

## 限制与排查

- 每个文件限制 **12 MiB**。单次读取有 30 秒超时，并限制同时进行的传输数量。连接、用户或对话变化时取消旧请求。大文件请另用可信文件传输工具。
- 只读取符合规则的本地绝对路径。拒绝 UNC 网络路径、目录穿越与符号链接，要求服务报告文件大小。元数据检查和文件读取是分开的请求，无法抵御恶意主机在检查间隙替换文件。请仅连接自己信任的电脑。
- 仅接受协议中的结构化图片来源。手机不会扫描聊天正文或 Markdown 链接并尝试读取文件。动画格式仅预览静态帧。
- 老版本服务可能没有提供文件大小，或者只读历史省略了图片条目。远程文件也可能已经清理。遇到这种情况请先在电脑端确认原图是否仍可查看。
- 手机查看远端输出和向模型上传图片是两条不同的通路。上传仍取决于模型是否支持图片输入。当前不提供通用双向目录同步。

[传输实现](../app/src/main/java/com/codex/remote/data/rpc/RemoteAttachments.kt) · [界面实现](../app/src/main/java/com/codex/remote/ui/screens/ChatAttachment.kt) · [回归测试](../app/src/test/java/com/codex/remote/data/rpc/RemoteAttachmentTest.kt) · [回到首页](../README.md)

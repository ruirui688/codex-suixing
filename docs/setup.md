# 第一次连接电脑

[返回首页](../README.md) · [原生远程与 SSH 怎么选](why-ssh.md) · [网络与实测](networking.md) · [常见问题](troubleshooting.md)

手机通过 SSH 登录你指定的电脑，再调用该用户环境里的 Codex。**手机无需登录电脑使用的 ChatGPT 账号。** 电脑需要开机、能接受 SSH 登录，并且目标用户能正常使用 Codex。已有这些条件时，直接跳到[添加电脑](#添加电脑)，无需额外部署随行的服务端。

尚未安装客户端？请按[从源码构建](../README.md#从源码构建)安装。下文的命令都在你有权管理的电脑上运行。使用受管设备前，请确认允许远程登录。

## 先选对运行环境

在**平时使用 Codex 的那个环境**中运行以下命令，记下用户名和版本。`codex login status` 用来检查已有的登录方式。采用其他模型提供方时，还需确认它在这个用户环境中可用。

```sh
whoami
codex --version
codex login status
```

| 项目和对话所在位置 | 应当连接的 SSH 服务 | 手机上选「电脑系统」 |
| --- | --- | --- |
| Windows 原生用户环境 | Windows OpenSSH Server | 自动或 Windows |
| Linux 或 macOS | 该系统的 SSH 服务 | 自动或 Linux / macOS |
| WSL 中的 Linux 发行版 | 能直接进入该发行版目标用户的 SSH 服务 | Linux / macOS |

**Windows 与 WSL 可能各有一份历史。** 在 PowerShell 运行 `wsl.exe --list --verbose` 查看发行版。分别在 Windows 和目标发行版里执行上面三条命令，核对用户和 Codex。还可分别查看 PowerShell 的 `$env:CODEX_HOME` 与 Linux 的 `printenv CODEX_HOME`。未设置时通常使用相应用户目录下的 `.codex`。

随行的 Windows 模式通过 PowerShell 启动 Windows 程序，不会自动进入 WSL。手机连接到 Windows 的 SSH 端口后，单改平台选项无法转到 Linux。若打算直接连 WSL，请先确认发行版正在运行、该环境的 SSH 地址和端口能从手机访问，并单独核对它的主机指纹。WSL 2 默认 NAT 下，Windows 能通过本机回环地址访问的服务，手机未必能访问。详见微软的 [WSL 网络说明](https://learn.microsoft.com/zh-cn/windows/wsl/networking)与 [WSL 基本命令](https://learn.microsoft.com/zh-cn/windows/wsl/basic-commands)。

## 准备网络和 SSH

### 选择地址

- **出门后用移动网络**。依照 [Tailscale 快速入门](https://tailscale.com/docs/how-to/quickstart)让手机与目标电脑加入能互访的设备网络，确认访问策略允许手机访问目标 SSH 端口。手机里选中目标电脑，复制它的 Tailscale 地址或可解析的 MagicDNS 名称。每台电脑各填自己的地址。
- **只在局域网使用**。可直接填电脑在该网络上的地址。访客 Wi-Fi 或客户端隔离可能阻止设备间访问。离开这个网络后，该地址通常不再可达。

本指南使用系统的 OpenSSH。若目标启用了 [Tailscale SSH](https://tailscale.com/docs/features/tailscale-ssh)，经 Tailscale 到该设备的 22 端口会由 Tailscale 接管，认证规则和主机指纹可能不同。需要使用本指南的公钥授权方式时，请选择确实指向系统 OpenSSH 的端口。无需把电脑的 SSH 或 Codex 端口映射到公网。

### Windows

在 PowerShell 检查是否已有服务。以下检查假设使用默认端口 22，自定义端口请替换数字。

```powershell
Get-Service -Name sshd
Get-NetTCPConnection -State Listen -LocalPort 22
```

若服务不存在，在管理员 PowerShell 中按需安装 **OpenSSH Server**。已装好但未运行时只执行启动命令。需要电脑重启后自动提供 SSH 时再执行最后一行。

```powershell
Add-WindowsCapability -Online -Name OpenSSH.Server~~~~0.0.1.0
Start-Service -Name sshd
Set-Service -Name sshd -StartupType Automatic
```

检查 Windows 防火墙中 OpenSSH 入站规则的适用网络和来源范围，仅允许需要的来源。已有管理员维护的规则时先核实策略。详见[微软安装指南](https://learn.microsoft.com/zh-cn/windows-server/administration/openssh/openssh_install_firstuse)。

### Linux 与 macOS

- **Linux**。在 Ubuntu 上用 `systemctl status ssh` 检查，其他发行版服务名可能为 `sshd`。缺少服务时按 [Ubuntu OpenSSH 指南](https://ubuntu.com/server/docs/how-to/security/openssh-server/)安装 `openssh-server`。按实际监听端口和来源配置访问策略。
- **macOS**。在「系统设置 → 通用 → 共享 → 远程登录」开启服务，仅允许需要登录的用户。参见 [Apple 远程登录说明](https://support.apple.com/zh-cn/guide/mac-help/mchlp1066/mac)。

## 添加电脑

在手机打开「远程 → 添加电脑」。第一台成功后，第二台按同样流程添加。

| 字段 | 怎么填 |
| --- | --- |
| 电脑名称 | 取一个容易区分的别名，列表与对话顶部都会使用它。 |
| 主机地址 | 目标电脑的 Tailscale 地址、主机名或局域网地址。别填中继服务器的地址。 |
| 端口 | SSH 实际监听端口，通常为 22。 |
| 电脑登录用户名 | 有权登录这台电脑、运行 Codex 的系统用户。Windows 本地账户可在 PowerShell 查看 `$env:USERNAME`。 |
| 登录方式 | 推荐「手机密钥」。已有 SSH 凭据的用户也可选「密码」或「私钥」。 |
| 电脑系统 | 先选「自动」，识别不准时按实际 SSH 环境指定。 |
| 局域网地址（可选） | 第一次先留空。日后可填同一 SSH 服务的私有 IPv4 地址，详见[局域网优先](networking.md#局域网优先)。 |

### 把手机公钥授权到电脑

选择「手机密钥 → 复制手机公钥」。把以 `ecdsa-sha2-nistp256` 开头的**完整一行**通过可信渠道送到电脑，并和「查看公钥」里的内容核对。手机保留私钥。每台电脑分别授权这行公钥，原有的其他公钥要保留。

**Windows 普通账户**。以目标用户打开 PowerShell，准备目录并用文本编辑器打开授权文件。

```powershell
$dir = Join-Path $env:USERPROFILE '.ssh'
New-Item -ItemType Directory -Path $dir -Force | Out-Null
notepad.exe (Join-Path $dir 'authorized_keys')
```

在末尾另起一行粘贴公钥，保存为 UTF-8 无 BOM 的纯文本。检查文件名没有多出 `.txt`。如使用了自定义配置，以 `sshd_config` 的 `AuthorizedKeysFile` 和 `Match` 规则为准。

**Windows 管理员账户**。默认配置一般读取 `%ProgramData%\ssh\administrators_authorized_keys`。这份文件可能供多个管理员账户共用，授权会赋予超出当前项目的 SSH 登录能力。仅当你接受这个范围时，才请管理员将公钥追加到该文件，并按[微软密钥管理指南](https://learn.microsoft.com/zh-cn/windows-server/administration/openssh/openssh_keymanagement)核对权限，默认应仅允许 Administrators 与 SYSTEM 访问。需要限制到特定用户时，请先与管理员确认单独授权方案。可用以下命令只读检查规则和权限。

```powershell
Select-String -Path "$env:ProgramData\ssh\sshd_config" -Pattern 'Match|AuthorizedKeysFile'
icacls.exe "$env:ProgramData\ssh\administrators_authorized_keys"
```

**Linux、WSL 或 macOS**。以目标登录用户执行以下命令。最后一行打开编辑器，将公钥追加为单独一行后保存。已配置其他授权文件位置时以服务端设置为准。

```sh
mkdir -p ~/.ssh
chmod 700 ~/.ssh
touch ~/.ssh/authorized_keys
chmod 600 ~/.ssh/authorized_keys
vi ~/.ssh/authorized_keys
```

**其他登录方式**。选择「密码」时填写系统账户密码，Windows Hello PIN 无法用于 SSH。选择「私钥」时导入已获授权的 OpenSSH 或 PEM 私钥，必要时填写私钥口令。`.pub` 文件和 `SHA256:…` 指纹均不能当作私钥。请勿通过聊天、截图或 Issue 发送密码和私钥。

### 首次连接要核对主机指纹

点「保存并连接」。手机显示指纹后，在电脑本地或已验证的管理终端运行对应命令，核对同一算法的完整 SHA-256 指纹。系统可能同时列出多把主机公钥。只在找到完全匹配的那一条后确认。

**Windows PowerShell**

```powershell
Get-ChildItem "$env:ProgramData\ssh\ssh_host_*_key.pub" | ForEach-Object {
    ssh-keygen -lf $_.FullName -E sha256
}
```

**Linux、WSL 或 macOS**

```sh
for key in /etc/ssh/ssh_host_*_key.pub
do
  ssh-keygen -lf "$key" -E sha256
done
```

若服务使用自定义 `HostKey`，请对实际主机公钥运行 [ssh-keygen](https://man.openbsd.org/ssh-keygen)。找不到匹配值时先取消连接，检查地址、端口和实际运行的 SSH 服务。**手机公钥让电脑识别手机，主机指纹让手机核验电脑。**

## 确认能否接续正在运行的对话

打开一条熟悉的对话，检查电脑别名、项目和最近的消息。可以用无敏感内容的测试对话观察桌面输出是否同步，避免在重要任务中测试中断或审批。

| 手机上的状态 | 说明 |
| --- | --- |
| 共享服务 | 已接入一个运行中的 Codex 服务。桌面还需连接同一服务、打开同一对话并允许相关操作，才可能实时协作。 |
| SSH | 已通过 SSH 调用独立的 Codex 进程。可操作该进程有权写入的对话。 |
| 只读 | 当前服务未取得这条对话的写入权。页面会尝试刷新已保存的内容，桌面任务继续保留写锁。 |

在和 SSH 相同的用户、环境及 Codex 版本中可运行 `codex app-server daemon version`。当前客户端检查该命令是否成功且返回的 JSON 中 `status` 为 `running`，再尝试 `app-server proxy` 握手。命令不受支持、没有运行中的兼容服务或握手失败，普通连接可能退回独立进程。已有共享会话自动恢复时仍要求共享服务可用。**另开一个服务不能让正在运行的桌面对话自动迁移。**

这套探测逻辑见[客户端传输实现](../app/src/main/java/com/codex/remote/data/ssh/SshAppServerTransport.kt)。通用协议见 [Codex App Server](https://developers.openai.com/codex/app-server)。若只能看到项目或只读历史，请按[对话排查步骤](troubleshooting.md#能看到项目但对话只读或空白)检查。

## 多台电脑与离线准备

1. 在「远程」添加下一台电脑。只要手机上的应用没有重装或清除数据，通常可以复用同一把手机公钥。每台电脑仍需单独确认主机指纹和系统用户。
2. 在线设备点「切换」，离线设备点「连接」。每台电脑的「⋯ → 断开连接」仅断开这一台。切换前可点侧栏的「剩余额度」查看当前电脑的账号和模型。
3. 出门前关掉手机 Wi-Fi，用移动网络分别打开两台电脑上的测试对话，再切出应用一会儿后返回。检查连接状态、消息是否继续更新和上次中断原因。
4. 进程重启后只会尝试恢复最近使用的连接。草稿保存在内存中，重要内容请另存。卸载、清除应用数据或更换手机前，保留另一种可用的登录方式。新安装需要重新授权公钥。

删除本地记录不会撤销电脑上的授权。手机遗失或停用时，请在每台电脑的授权文件里移除对应的公钥行，并撤销旧设备的网络访问权限。另见[安全说明](../SECURITY.md)。

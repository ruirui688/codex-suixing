// Modified for Codex Suixing, based on Codex Remote for Android v0.1.2.
package com.codex.remote.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.window.SecureFlagPolicy
import com.codex.remote.data.security.PhoneKey
import com.codex.remote.domain.keyProblem
import com.codex.remote.domain.withAddressAndAlias
import com.codex.remote.domain.displayAlias
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.codex.remote.domain.AppUiState
import com.codex.remote.domain.AuthType
import com.codex.remote.domain.ConnectionDraft
import com.codex.remote.domain.ConnectionDraftIssue
import com.codex.remote.domain.RemotePlatform
import com.codex.remote.domain.SavedConnection
import com.codex.remote.domain.validationIssues
import com.codex.remote.domain.reusableCredentials

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConnectionsScreen(
    state: AppUiState,
    onBack: () -> Unit,
    onAdd: () -> Unit,
    onEdit: (SavedConnection?) -> Unit,
    onDelete: (SavedConnection) -> Unit,
    onConnect: (SavedConnection) -> Unit,
    onSave: (ConnectionDraft, Boolean) -> Unit,
    onCloseEditor: () -> Unit,
    onDismissNotice: () -> Unit,
    onDisconnectHost: (SavedConnection) -> Unit = {},
) {
    val snackbarHostState = remember { SnackbarHostState() }
    var pendingDelete by remember { mutableStateOf<SavedConnection?>(null) }
    LaunchedEffect(state.notice) {
        state.notice?.let {
            snackbarHostState.showSnackbar(it)
            onDismissNotice()
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        RemoteHome(
            state, onBack, onAdd, onEdit, onConnect, { pendingDelete = it },
            Modifier.fillMaxSize().padding(padding), onDisconnectHost,
        )
    }

    if (state.showConnectionEditor) {
        ConnectionEditor(
            original = state.editingConnection,
            busy = state.isBusy,
            onDismiss = onCloseEditor,
            onSave = onSave,
        )
    }

    pendingDelete?.let { connection ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("删除「${connection.displayAlias()}」？", style = MaterialTheme.typography.titleLarge) },
            text = { Text("这台手机将移除该连接及保存的登录信息。电脑上的项目和对话会保留。") },
            confirmButton = {
                TextButton(onClick = {
                    pendingDelete = null
                    onDelete(connection)
                }) { Text("删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("取消") } },
        )
    }
}

@Composable
private fun ConnectionEditor(
    original: SavedConnection?,
    busy: Boolean,
    onDismiss: () -> Unit,
    onSave: (ConnectionDraft, Boolean) -> Unit,
) {
    var draft by remember(original?.id) { mutableStateOf(original.toDraft()) }
    var attemptedSave by remember(original?.id) { mutableStateOf(false) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var fileError by remember { mutableStateOf<String?>(null) }
    val importKey = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)!!.use { stream ->
                        val buffer = ByteArray(65537)
                        var used = 0
                        while (used < buffer.size) {
                            val count = stream.read(buffer, used, buffer.size - used)
                            if (count <= 0) break
                            used += count
                        }
                        require(used < buffer.size)
                        String(buffer, 0, used, Charsets.UTF_8)
                    }
                }
            }.onSuccess { key ->
                val problem = keyProblem(key)
                fileError = problem?.message
                if (problem == null) draft = draft.copy(privateKey = key, passphrase = "")
            }.onFailure { fileError = "无法读取，请选取小于 64 KB 的私钥文件。" }
        }
    }
    val colors = MaterialTheme.colorScheme
    val fieldShape = RoundedCornerShape(15.dp)
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = colors.tertiary,
        focusedLabelColor = colors.tertiary,
        cursorColor = colors.tertiary,
        unfocusedBorderColor = colors.outline,
    )
    val reusable = draft.reusableCredentials(original)
    val validationIssues = draft.validationIssues(original)
    val validationIssue = validationIssues.firstOrNull()
    val submit: (Boolean) -> Unit = { connectAfterSave ->
        attemptedSave = true
        if (validationIssues.isEmpty() && (draft.authType != AuthType.PRIVATE_KEY || fileError == null)) onSave(draft, connectAfterSave)
    }
    Dialog(
        onDismissRequest = { if (!busy) onDismiss() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            securePolicy = SecureFlagPolicy.SecureOn,
        ),
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
        ) {
            // The full-screen dialog has its own window. Reserve the larger of the IME
            // and system bar insets once, before measuring the fixed header and footer.
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onDismiss, modifier = Modifier.width(68.dp), enabled = !busy) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "关闭")
                    }
                    Text(if(original == null) "添加电脑" else "编辑连接", Modifier.weight(1f),
                        textAlign = TextAlign.Center, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    Box(Modifier.width(68.dp).height(48.dp),contentAlignment=Alignment.Center) {
                        if(busy) CircularProgressIndicator(Modifier.size(21.dp), strokeWidth=2.dp)
                        else TextButton(onClick={submit(false)}) {Text("保存", softWrap = false, color = colors.tertiary)}
                    }
                }
                Column(
                    modifier = Modifier.weight(1f).widthIn(max = 580.dp).fillMaxWidth()
                        .align(Alignment.CenterHorizontally).verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(11.dp),
                ) {
                    SectionLabel("连接信息")
                    Text(
                        if (original == null) "填写电脑别名，在主机地址里输入 Tailscale 地址或粘贴 SSH 命令。"
                        else "聊天和电脑列表会显示你填写的电脑名称。",
                        color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium,
                    )
                    OutlinedTextField(
                        shape = fieldShape, colors = fieldColors,
                        value = draft.name,
                        onValueChange = { draft = draft.copy(name = it) },
                        label = { Text("电脑名称") },
                        placeholder = { Text("如 家里电脑、公司主机") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        isError = attemptedSave && ConnectionDraftIssue.CONNECTION_NAME in validationIssues,
                        supportingText = if (attemptedSave && ConnectionDraftIssue.CONNECTION_NAME in validationIssues) {
                            { Text("请填写这一项") }
                        } else null,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            shape = fieldShape, colors = fieldColors,
                            value = draft.host,
                            onValueChange = { draft = if (original == null) draft.withAddressAndAlias(it) else draft.copy(host = it) },
                            label = { Text("主机地址") },
                            placeholder = { Text("IP 或主机名") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                            isError = attemptedSave && ConnectionDraftIssue.HOST in validationIssues,
                            supportingText = if (attemptedSave && ConnectionDraftIssue.HOST in validationIssues) {
                                { Text(ConnectionDraftIssue.HOST.message) }
                            } else null,
                        )
                        OutlinedTextField(
                            shape = fieldShape, colors = fieldColors,
                            value = draft.port,
                            onValueChange = { draft = draft.copy(port = it.filter(Char::isDigit)) },
                            label = { Text("端口") },
                            singleLine = true,
                            modifier = Modifier.width(87.dp),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            isError = attemptedSave && ConnectionDraftIssue.PORT in validationIssues,
                            supportingText = if (attemptedSave && ConnectionDraftIssue.PORT in validationIssues) {
                                { Text("1-65535") }
                            } else null,
                        )
                    }
                    OutlinedTextField(
                        shape = fieldShape, colors = fieldColors,
                        value = draft.username,
                        onValueChange = { draft = draft.copy(username = it) },
                        label = { Text("电脑登录用户名") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        isError = attemptedSave && ConnectionDraftIssue.USERNAME in validationIssues,
                        supportingText = if (attemptedSave && ConnectionDraftIssue.USERNAME in validationIssues) {
                            { Text("请填写这一项") }
                        } else null,
                    )
                    SectionLabel("登录方式")
                    if (original != null && reusable == null && draft.authType != AuthType.PHONE) {
                        Text("连接信息已更改，请重新填写登录凭据。", style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().background(colors.surfaceVariant, RoundedCornerShape(15.dp)).padding(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        listOf(AuthType.PASSWORD to "密码",AuthType.PHONE to "手机密钥",AuthType.PRIVATE_KEY to "私钥").forEach { (type, text) ->
                            Choice(text, draft.authType == type, Modifier.weight(1f)) { draft = draft.copy(authType = type) }
                        }
                    }
                    if (draft.authType == AuthType.PHONE) {
                        PhoneKeyPanel()
                    } else if (draft.authType == AuthType.PASSWORD) {
                        Text("请使用电脑账户密码。Windows Hello PIN 无法用于 SSH。",
                            color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                        OutlinedTextField(
                            shape = fieldShape, colors = fieldColors,
                            value = draft.password,
                            onValueChange = { draft = draft.copy(password = it) },
                            label = { Text(if (reusable?.encryptedPassword.isNullOrBlank()) "密码" else "密码（留空保留原密码）") },
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            isError = attemptedSave && ConnectionDraftIssue.PASSWORD in validationIssues,
                            supportingText = if (attemptedSave && ConnectionDraftIssue.PASSWORD in validationIssues) {
                                { Text("请填写这一项") }
                            } else null,
                        )
                    } else {
                        TextButton(onClick = { importKey.launch(arrayOf("*/*")) }) {
                            Icon(Icons.Outlined.Key, null, Modifier.size(17.dp), tint = colors.tertiary)
                            Spacer(Modifier.width(7.dp))
                            Text("从手机文件导入私钥", color = colors.tertiary)
                        }
                        val keyIssue = keyProblem(draft.privateKey)?.takeIf {
                            draft.privateKey.isNotEmpty() || (attemptedSave && it in validationIssues)
                        }
                        OutlinedTextField(
                            shape = fieldShape, colors = fieldColors,
                            value = draft.privateKey,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            onValueChange = { fileError = null; draft = draft.copy(privateKey = it) },
                            label = { Text(if (reusable?.encryptedPrivateKey.isNullOrBlank()) "OpenSSH 或 PEM 私钥" else "私钥（留空保留已存私钥）") },
                            minLines = 2,
                            maxLines = 3,
                            modifier = Modifier.fillMaxWidth(),
                            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            isError = fileError != null || keyIssue != null,
                            supportingText = {
                                Text(fileError ?: keyIssue?.message ?: "包含 BEGIN 和 END 两行。主机指纹仅用于核对电脑身份。")
                            },
                        )
                        OutlinedTextField(
                            shape = fieldShape, colors = fieldColors,
                            value = draft.passphrase,
                            onValueChange = { draft = draft.copy(passphrase = it) },
                            label = { Text("私钥口令（未设置可留空）") },
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    SectionLabel("电脑系统")
                    Row(
                        modifier = Modifier.fillMaxWidth().background(colors.surfaceVariant, RoundedCornerShape(15.dp)).padding(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RemotePlatform.entries.forEach { platform ->
                            Choice(platform.displayName,draft.platform == platform,Modifier.weight(if(platform==RemotePlatform.POSIX)1.5f else 1f)) {
                                draft = draft.copy(platform=platform)
                            }
                        }
                    }
                    OutlinedTextField(
                        shape = fieldShape, colors = fieldColors,
                        value = draft.lanHost,
                        onValueChange = { draft = draft.copy(lanHost = it.trim()) },
                        label = { Text("局域网地址（可选）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        isError = attemptedSave && ConnectionDraftIssue.LAN_HOST in validationIssues,
                        supportingText = {
                            Text(if (attemptedSave && ConnectionDraftIssue.LAN_HOST in validationIssues)
                                "请填写有效的局域网 IPv4 地址" else
                                "验证主机指纹后优先用此地址连接，连不上时自动切回主机地址。")
                        },
                    )
                    if (draft.hostKeyFingerprint.isNotBlank()) {
                        SectionLabel("电脑身份验证")
                        OutlinedTextField(
                            shape = fieldShape, colors = fieldColors,
                            value = draft.hostKeyFingerprint,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("已信任的主机指纹") },
                            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            modifier = Modifier.fillMaxWidth(),
                            trailingIcon = {
                                TextButton(onClick = {
                                    draft = draft.copy(hostKeyFingerprint = "", clearHostKeyFingerprint = true)
                                }) { Text("清除") }
                            },
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                }
                HorizontalDivider()
                if (attemptedSave && validationIssue != null) {
                    Text(
                        validationIssue.message,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Box(
                    Modifier.widthIn(max = 580.dp).fillMaxWidth().align(Alignment.CenterHorizontally)
                        .padding(horizontal = 20.dp, vertical = 12.dp)
                ) {
                    SolidAction("保存并连接", enabled = !busy) { submit(true) }
                }
            }
        }
    }
}

@Composable
private fun Choice(text: String, chosen: Boolean, modifier: Modifier, select: () -> Unit) {
    val palette = MaterialTheme.colorScheme
    Surface(
        selected = chosen, onClick = select, modifier = modifier, shape = RoundedCornerShape(12.dp),
        color = if (chosen) palette.surface else Color.Transparent,
        shadowElevation = if (chosen) 1.dp else 0.dp,
        contentColor = if (chosen) palette.onSurface else palette.onSurfaceVariant,
    ) {
        Text(text, textAlign = TextAlign.Center, modifier = Modifier.padding(vertical = 10.dp),
            fontSize = 14.sp, lineHeight = 19.sp, fontWeight = if (chosen) FontWeight.Medium else FontWeight.Normal)
    }
}

private val ConnectionDraftIssue.message: String
    get() = when (this) {
        ConnectionDraftIssue.CONNECTION_NAME -> "请填写电脑名称"
        ConnectionDraftIssue.LAN_HOST -> "请填写有效的局域网 IPv4 地址"
        ConnectionDraftIssue.HOST -> "请填写主机名或 IP 地址，勿包含密码或命令参数"
        ConnectionDraftIssue.PORT -> "端口应在 1 到 65535 之间"
        ConnectionDraftIssue.USERNAME -> "请填写电脑用户名"
        ConnectionDraftIssue.PASSWORD -> "请填写登录密码"
        ConnectionDraftIssue.FINGERPRINT -> "这是主机指纹，只用来核对电脑身份。请选择私钥文件或改用手机密钥。"
        ConnectionDraftIssue.PUBLIC_KEY -> "这是公钥。请勿选择 .pub 文件。"
        ConnectionDraftIssue.KEY_FORMAT -> "私钥格式不完整，请检查 BEGIN 和 END 行，或重新选择文件。"
        ConnectionDraftIssue.PRIVATE_KEY -> "请选择私钥文件或粘贴完整私钥。"
    }

@Composable
private fun SectionLabel(text: String) {
    Text(text, Modifier.padding(top = 4.dp), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
}

private fun SavedConnection?.toDraft(): ConnectionDraft = if (this == null) ConnectionDraft(authType = AuthType.PASSWORD, platform = RemotePlatform.AUTO) else ConnectionDraft(
    id = id,
    name = displayAlias(),
    host = host,
    port = port.toString(),
    username = username,
    authType = authType,
    hostKeyFingerprint = hostKeyFingerprint,
    lanHost = lanHost,
    platform = platform,
)

private val RemotePlatform.displayName: String
    get() = when (this) {
        RemotePlatform.AUTO -> "自动"
        RemotePlatform.POSIX -> "Linux / macOS"
        RemotePlatform.WINDOWS -> "Windows"
    }

@Composable
private fun PhoneKeyPanel() {
    val clipboard = LocalClipboardManager.current
    var publicKey by remember { mutableStateOf("") }
    var failed by remember { mutableStateOf(false) }
    var copied by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        runCatching { withContext(Dispatchers.IO) { PhoneKey.publicLine() } }
            .onSuccess { publicKey = it }.onFailure { failed = true }
    }
    Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(14.dp)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Key, null, Modifier.size(18.dp))
                Spacer(Modifier.width(7.dp))
                Text("私钥留在手机上", style = MaterialTheme.typography.titleSmall)
            }
            Text(
                if (failed) "手机无法读取或生成密钥，请检查设备后重试。"
                else "每台电脑只需授权一次相同的公钥。卸载应用后需要重新授权。",
                color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
            )
            if (publicKey.isNotEmpty()) {
                if (expanded) Text(publicKey,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = {
                        clipboard.setText(AnnotatedString(publicKey))
                        copied = true
                    }) { Text(if (copied) "已复制手机公钥" else "复制手机公钥", fontSize = 13.sp) }
                    TextButton(onClick = { expanded = !expanded }) {
                        Text(if (expanded) "收起" else "查看公钥", fontSize = 13.sp)
                    }
                }
            }
        }
    }
}

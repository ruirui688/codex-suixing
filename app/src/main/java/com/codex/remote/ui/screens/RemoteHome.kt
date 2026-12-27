package com.codex.remote.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.codex.remote.domain.*
import kotlinx.coroutines.launch

internal val ChatBlue = Color(0xFF347DF5)
internal val Online = Color(0xFF00B655)

@Composable
internal fun RoundAction(action: () -> Unit, content: @Composable () -> Unit) {
    Surface(onClick = action, shape = CircleShape, color = MaterialTheme.colorScheme.onSurface.copy(alpha=.038f),
        shadowElevation = 0.dp, modifier = Modifier.size(42.dp)) {
        Box(contentAlignment = Alignment.Center) { content() }
    }
}

@Composable
internal fun MenuGlyph(label: String) {
    val ink = MaterialTheme.colorScheme.onSurface
    Canvas(Modifier.size(24.dp).semantics { contentDescription = label }) {
        drawLine(ink, Offset(size.width*.13f,size.height*.32f), Offset(size.width*.87f,size.height*.32f), 1.8.dp.toPx(), StrokeCap.Round)
        drawLine(ink, Offset(size.width*.13f,size.height*.68f), Offset(size.width*.61f,size.height*.68f), 1.8.dp.toPx(), StrokeCap.Round)
    }
}

@Composable
internal fun RemoteGlyph(side: Dp = 26.dp, tint: Color = MaterialTheme.colorScheme.onSurface) {
    Canvas(Modifier.size(side)) {
        val u = size.width/60f
        val line = Stroke(5*u, cap = StrokeCap.Round, join = StrokeJoin.Round)
        drawRoundRect(tint, Offset(12*u,4*u),Size(36*u,23*u),CornerRadius(4*u),style=line)
        drawRoundRect(tint, Offset(7*u,26*u),Size(46*u,9*u),CornerRadius(2.8f*u),style=line)
        drawCircle(tint,3.2f*u,Offset(30*u,44*u))
        for(i in 0..4) drawCircle(tint,3.3f*u,Offset((10+10*i)*u,54*u))
    }
}

@Composable
internal fun RemoteFolder() {
    Box(Modifier.size(26.dp)) {
        Icon(Icons.Outlined.FolderOpen, null, Modifier.size(24.dp).align(Alignment.CenterStart))
        Box(Modifier.align(Alignment.BottomEnd).size(13.dp).background(MaterialTheme.colorScheme.surface,CircleShape),
            contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.Language, null, Modifier.size(12.dp), tint = Color(0xFF00A9E7))
        }
    }
}

@Composable
internal fun SolidAction(label: String, enabled: Boolean = true, action: () -> Unit) {
    Button(onClick = action, enabled = enabled, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.onBackground,
            contentColor = MaterialTheme.colorScheme.background)) {
        Text(label, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
    }
}

@Composable
private fun RemoteHint(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 9.dp), verticalAlignment = Alignment.Top) {
        val gray = MaterialTheme.colorScheme.onSurfaceVariant
        Icon(icon, null, Modifier.padding(top = 1.dp).size(22.dp), tint = gray)
        Spacer(Modifier.width(16.dp))
        Text(text, color = gray, fontSize = 15.sp, lineHeight = 23.sp)
    }
}

@Composable
private fun Welcome(add: () -> Unit, help: () -> Unit) {
    Column(Modifier.widthIn(max = 490.dp).fillMaxSize().padding(horizontal = 32.dp).padding(bottom = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(top = 50.dp, bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            RemoteGlyph(62.dp)
            Spacer(Modifier.height(13.dp))
            Text("设置远程功能", fontSize = 25.sp, lineHeight = 33.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            Text("出门在外，也能继续处理\n电脑上的 Codex 任务。", textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 16.sp, lineHeight = 25.sp)
            Spacer(Modifier.height(42.dp))
            RemoteHint(Icons.Outlined.DesktopWindows, "连接家里或办公室的电脑，继续之前的对话。")
            Spacer(Modifier.height(24.dp))
            RemoteHint(Icons.Outlined.Key, "用 SSH 密钥或密码登录电脑，手机无需登录 ChatGPT。")
        }
        SolidAction("添加电脑", action = add)
        Spacer(Modifier.height(14.dp))
        OutlinedButton(onClick = help, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            border = BorderStroke(1.dp,MaterialTheme.colorScheme.onSurface.copy(alpha = .24f))) {
            Text("如何连接电脑", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun Guide(onAdd: () -> Unit) {
    Column(Modifier.widthIn(max = 490.dp).fillMaxSize().padding(horizontal = 28.dp).padding(bottom = 20.dp)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp)) {
            Text("连接前的准备", fontSize = 24.sp, fontWeight = FontWeight.Bold)
            RemoteHint(Icons.Outlined.Wifi, "使用 5G 时，打开手机和电脑的 Tailscale，确认两台设备可以互访。")
            RemoteHint(Icons.Outlined.Computer, "保持电脑开机，确认 SSH 和 Codex 均可使用。")
            RemoteHint(Icons.Outlined.PersonOutline, "给电脑取个别名，再填 Tailscale 地址、SSH 端口和电脑用户名。")
            RemoteHint(Icons.Outlined.Key, "两台电脑都授权同一把手机公钥后，登录时都选「手机密钥」。也可以使用电脑密码。")
            RemoteHint(Icons.Outlined.VerifiedUser, "首次连接请核对电脑主机指纹。SHA256 开头的指纹只用来核对身份。")
            RemoteHint(Icons.Outlined.Forum, "要跟进正在运行的任务，两端需打开同一共享服务里的同一条对话。显示只读时只能查看已保存的记录。")
        }
        SolidAction("添加电脑", action = onAdd)
    }
}

private fun AppUiState.sessionFor(item: SavedConnection): HostSessionStatus =
    hostSessions[item.id] ?: if (item.id == activeConnection?.id) {
        HostSessionStatus(
            status = connectionStatus,
            viaLan = remoteServer?.viaLan == true,
            shared = remoteServer?.shared == true,
            restoring = restoringSession,
        )
    } else HostSessionStatus(status = ConnectionStatus.DISCONNECTED)

private val HostSessionStatus.pending: Boolean
    get() = restoring || status == ConnectionStatus.CONNECTING

private val HostSessionStatus.online: Boolean
    get() = status == ConnectionStatus.CONNECTED && !restoring

private fun HostSessionStatus.summary(): String = when {
    restoring -> "正在重连…"
    pending -> "连接中…"
    online -> listOfNotNull(
        "在线",
        latencyMs?.takeIf { it >= 0 }?.let { "$it ms" },
        if (viaLan) "局域网" else null,
        if (shared) "共享服务" else "SSH",
    ).joinToString(" · ")
    status == ConnectionStatus.ERROR -> "连接失败"
    else -> "已断开"
}

@Composable
private fun ComputerLine(
    item: SavedConnection, current: Boolean, session: HostSessionStatus,
    select: () -> Unit, edit: () -> Unit, reconnect: () -> Unit,
    disconnect: () -> Unit, delete: () -> Unit,
) {
    var menu by remember(item.id) { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val alias = item.displayAlias()
    val accent = colors.tertiary
    val dot = when {
        session.pending -> accent
        session.online -> Online
        session.status == ConnectionStatus.ERROR -> colors.error
        else -> colors.onSurfaceVariant.copy(alpha = .40f)
    }
    Surface(
        onClick = select,
        enabled = current || !session.pending,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = if (current) accent.copy(alpha = .055f) else colors.surface,
        border = BorderStroke(1.dp, if (current) accent.copy(alpha = .25f) else colors.outlineVariant),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 14.dp, end = 3.dp, top = 14.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(44.dp).background(
                    if (current) accent.copy(alpha = .11f) else colors.surfaceVariant, RoundedCornerShape(14.dp)
                ),
                contentAlignment = Alignment.Center,
            ) {
                val icon = if (item.platform == RemotePlatform.POSIX) Icons.Outlined.Terminal else Icons.Outlined.DesktopWindows
                Icon(icon, null, Modifier.size(23.dp), tint = if (current) accent else colors.onSurfaceVariant)
            }
            Spacer(Modifier.width(13.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(alias, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(7.dp).background(dot, CircleShape))
                    Spacer(Modifier.width(6.dp))
                    Text(session.summary(), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
            }
            when {
                session.pending -> CircularProgressIndicator(Modifier.size(17.dp), color = accent, strokeWidth = 2.dp)
                current && session.online -> Icon(Icons.Outlined.ChevronRight, "返回聊天", Modifier.size(20.dp), tint = accent)
                else -> Text(if (session.online) "切换" else "连接", Modifier.padding(start = 5.dp),
                    style = MaterialTheme.typography.labelLarge, color = accent)
            }
            Box {
                IconButton(onClick = { menu = true }) {
                    Icon(Icons.Outlined.MoreHoriz, "管理 $alias", tint = colors.onSurfaceVariant, modifier = Modifier.size(21.dp))
                }
                DropdownMenu(
                    expanded = menu, onDismissRequest = { menu = false },
                    shape = RoundedCornerShape(19.dp), containerColor = colors.surface,
                ) {
                    if (current && session.online) DropdownMenuItem(
                        text = { Text("重新连接") }, leadingIcon = { Icon(Icons.Outlined.Refresh, null) },
                        onClick = { menu = false; reconnect() },
                    )
                    if (session.online || session.pending) DropdownMenuItem(
                        text = { Text(if (session.pending) "取消连接" else "断开连接") },
                        leadingIcon = { Icon(Icons.Outlined.LinkOff, null) },
                        onClick = { menu = false; disconnect() },
                    )
                    DropdownMenuItem(
                        text = { Text("编辑连接") }, leadingIcon = { Icon(Icons.Outlined.Edit, null) },
                        enabled = !session.pending, onClick = { menu = false; edit() },
                    )
                    DropdownMenuItem(
                        text = { Text("删除连接", color = colors.error) },
                        leadingIcon = { Icon(Icons.Outlined.DeleteOutline, null, tint = colors.error) },
                        enabled = !session.pending, onClick = { menu = false; delete() },
                    )
                }
            }
        }
    }
}

@Composable
internal fun RemoteHome(
    state: AppUiState, back: () -> Unit, add: () -> Unit, edit: (SavedConnection) -> Unit,
    connect: (SavedConnection) -> Unit, delete: (SavedConnection) -> Unit, modifier: Modifier,
    onDisconnectHost: (SavedConnection) -> Unit,
) {
    var help by remember { mutableStateOf(false) }
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val active = state.activeConnection
    val items = state.savedConnections.sortedBy {
        when {
            it.id == active?.id -> 0
            state.sessionFor(it).online -> 1
            state.sessionFor(it).pending -> 2
            else -> 3
        }
    }
    val open = { scope.launch { drawer.open() }; Unit }
    fun close() { scope.launch {drawer.close()} }
    fun choose(item: SavedConnection) {
        val session = state.sessionFor(item)
        if (item.id == active?.id && (session.online || session.pending)) back()
        else if (!session.pending) connect(item)
    }
    BackHandler(enabled = help || active != null || drawer.isOpen) {
        if(drawer.isOpen) close() else if(help) help=false else back()
    }
    ModalNavigationDrawer(modifier=modifier, drawerState=drawer, gesturesEnabled=active == null || drawer.isOpen, scrimColor=Color.Black.copy(alpha=.47f),
        drawerContent = {
            ModalDrawerSheet(Modifier.fillMaxWidth(.88f).widthIn(max=376.dp), drawerShape=RoundedCornerShape(0.dp),
                drawerContainerColor=MaterialTheme.colorScheme.background) {
                Column(Modifier.padding(horizontal=15.dp, vertical=12.dp).verticalScroll(rememberScrollState())) {
                    Text("Codex",Modifier.padding(start=10.dp,top=6.dp,bottom=17.dp),fontSize=23.sp,fontWeight=FontWeight.SemiBold)
                    SidebarAction(Icons.Outlined.Computer,"远程电脑"){help=false;close()}
                    SidebarAction(Icons.Outlined.Add,"添加电脑"){close();add()}
                    SidebarAction(Icons.AutoMirrored.Outlined.HelpOutline,"连接指南"){help=true;close()}
                    if(items.isNotEmpty()) {
                        Spacer(Modifier.height(24.dp))
                        Text("我的电脑",Modifier.padding(10.dp),fontSize=16.sp,fontWeight=FontWeight.SemiBold)
                        items.forEach { h -> SidebarAction(Icons.Outlined.DesktopWindows,h.displayAlias()) { close();choose(h) } }
                    }
                    if(active!=null) SidebarAction(Icons.Outlined.Forum,"返回聊天"){close();back()}
                }
            }
        }) {
        Column(Modifier.fillMaxSize(), horizontalAlignment=Alignment.CenterHorizontally) {
            Box(Modifier.fillMaxWidth().height(60.dp).padding(horizontal=14.dp),contentAlignment=Alignment.Center) {
                Box(Modifier.align(Alignment.CenterStart)) {
                    RoundAction({ if(help) help=false else if (active!=null) back() else open() }) {
                        if(help || active!=null) Icon(Icons.AutoMirrored.Outlined.ArrowBack,"返回")
                        else MenuGlyph("打开菜单")
                    }
                }
                Text(if(help) "连接指南" else "远程",fontSize=16.sp,fontWeight=FontWeight.Medium)
                if(items.isNotEmpty() && !help) Box(Modifier.align(Alignment.CenterEnd)) {
                    RoundAction({help=true}) { Icon(Icons.AutoMirrored.Outlined.HelpOutline,"连接指南",Modifier.size(21.dp)) }
                }
            }
            when {
                help -> Guide(add)
                items.isEmpty() -> Welcome(add) {help=true}
                else -> Column(Modifier.widthIn(max = 580.dp).fillMaxSize().padding(horizontal = 18.dp)) {
                    Column(
                        Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(top = 17.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(start = 4.dp, end = 5.dp, bottom = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("我的电脑", Modifier.weight(1f), fontSize = 24.sp,
                                lineHeight = 30.sp, fontWeight = FontWeight.SemiBold)
                            Text("${items.count { state.sessionFor(it).online }} 台在线",
                                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        items.forEach { item ->
                            key(item.id) {
                                ComputerLine(
                                    item = item,
                                    current = item.id == active?.id,
                                    session = state.sessionFor(item),
                                    select = { choose(item) },
                                    edit = { edit(item) },
                                    reconnect = { connect(item) },
                                    disconnect = { onDisconnectHost(item) },
                                    delete = { delete(item) },
                                )
                            }
                        }
                        if (items.size > 1) {
                            Text("切换电脑时保留其他连接。可在每台电脑的菜单中单独断开。",
                                Modifier.padding(start = 5.dp, end = 5.dp, bottom = 14.dp),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Box(Modifier.padding(horizontal = 6.dp, vertical = 18.dp)) {
                        SolidAction("添加电脑", action = add)
                    }
                }
            }
        }
    }
}

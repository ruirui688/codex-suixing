package com.codex.remote.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.codex.remote.domain.*
import kotlin.math.roundToInt

internal enum class ComposerPanel { EFFORT, MODEL, TIER, PERMISSIONS }

internal fun String.modelTitle() = replaceFirst(Regex("^gpt-", RegexOption.IGNORE_CASE), "GPT-")
    .replace(Regex("(?i)-astra$"), " Astra")

@Composable
internal fun fullAccessColor() = if (MaterialTheme.colorScheme.surface.luminance() > .5f)
    Color(0xffb9440c) else Color(0xffffa373)

@Composable
internal fun ComposerPanelOverlay(
    panel: ComposerPanel, state: AppUiState, change: (ComposerPanel?) -> Unit,
    setModel: (String) -> Unit, setEffort: (String) -> Unit, setTier: (String?) -> Unit,
    setMode: (PermissionMode) -> Unit, setProfile: (String?) -> Unit,
) {
    val model = state.models.firstOrNull { it.id == state.selectedModel }
    val colors = MaterialTheme.colorScheme
    val back = { change(if (panel == ComposerPanel.MODEL || panel == ComposerPanel.TIER) ComposerPanel.EFFORT else null) }
    BackHandler(onBack = back)
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.matchParentSize().background(Color.Black.copy(alpha=.045f))
            .clickable(remember { MutableInteractionSource() }, indication=null, onClickLabel="收起面板") { change(null) })
        Surface(Modifier.align(Alignment.BottomCenter).padding(horizontal=12.dp,vertical=3.dp)
            .widthIn(max=390.dp).fillMaxWidth(),color=colors.surface,shape=RoundedCornerShape(22.dp),
            shadowElevation=6.dp, border=BorderStroke(1.dp,colors.outlineVariant)) {
            key(panel) {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal=8.dp,vertical=9.dp)) {
                    when (panel) {
                        ComposerPanel.EFFORT -> EffortPicker(state,model,change,setEffort,setTier)
                        ComposerPanel.PERMISSIONS -> {
                            Text("操作权限",Modifier.padding(start=12.dp,top=5.dp,bottom=6.dp),
                                color=colors.onSurfaceVariant,fontSize=13.sp)
                            val active = permissionModeFor(state.selectedPermissionProfile,state.approvalPolicy,state.approvalsReviewer)
                            fun choose(mode: PermissionMode) { setMode(mode); change(null) }
                            Option("请求批准",active==PermissionMode.ASK,"访问网络或修改工作区外的文件前询问") { choose(PermissionMode.ASK) }
                            Option("替我审批",active==PermissionMode.AUTO_REVIEW,"自动审核操作，有风险时再询问") { choose(PermissionMode.AUTO_REVIEW) }
                            Option("只读",active==PermissionMode.READ_ONLY,"仅查看文件，不修改内容") { choose(PermissionMode.READ_ONLY) }
                            Option("完全访问权限",active==PermissionMode.FULL_ACCESS,"可访问网络和电脑上的所有文件",
                                warning=true) { choose(PermissionMode.FULL_ACCESS) }
                            state.permissionProfiles.filter { it.id !in builtInPermissionProfiles }.forEach { profile ->
                                Option(profile.id,state.selectedPermissionProfile==profile.id,profile.description.orEmpty(),
                                    enabled=profile.allowed) { setProfile(profile.id); change(null) }
                            }
                        }
                        else -> {
                            Row(verticalAlignment=Alignment.CenterVertically) {
                                IconButton(onClick=back) { Icon(Icons.Outlined.ChevronLeft,"返回") }
                                Text(if(panel==ComposerPanel.MODEL) "模型" else "速度",fontWeight=FontWeight.Medium)
                            }
                            if (panel==ComposerPanel.MODEL) {
                                state.models.forEach {
                                    Option(it.displayName.ifBlank { it.id }.modelTitle(),it.id==state.selectedModel) {
                                        setModel(it.id)
                                        change(ComposerPanel.EFFORT)
                                    }
                                }
                                if (state.models.isEmpty()) Text("电脑未返回可用模型",Modifier.padding(12.dp))
                            } else {
                                Option("默认",state.selectedServiceTier==null) { setTier(null); back() }
                                model?.serviceTiers.orEmpty().forEach {
                                    Option(if(it.name.equals("fast",true)) "快速" else it.name,it.id==state.selectedServiceTier) {
                                        setTier(it.id); back()
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Option(title:String, selected:Boolean, detail:String="", warning:Boolean=false,
    enabled:Boolean=true, click:()->Unit) {
    val colors = MaterialTheme.colorScheme
    val tint = if (warning) fullAccessColor() else colors.onSurface.copy(alpha=if(enabled) 1f else .42f)
    Surface(onClick=click,enabled=enabled,shape=RoundedCornerShape(14.dp),
        color=if(selected) tint.copy(alpha=.055f) else Color.Transparent) {
        Row(Modifier.fillMaxWidth().heightIn(min=46.dp).padding(horizontal=12.dp,vertical=6.dp)
            .semantics { this.selected = selected },verticalAlignment=Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title,fontSize=15.sp,lineHeight=21.sp,color=tint)
                if(detail.isNotBlank()) Text(detail,style=MaterialTheme.typography.bodySmall,
                    color=if(warning) tint else colors.onSurfaceVariant)
            }
            if(selected) Icon(Icons.Outlined.Check,"已选",Modifier.padding(start=7.dp).size(19.dp),tint=tint)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EffortPicker(state: AppUiState, model: RemoteModel?, change: (ComposerPanel?) -> Unit,
    setEffort: (String) -> Unit, setTier: (String?) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val levels = model?.supportedReasoningEfforts.orEmpty().map { it.value }.distinct()
    val default = model?.defaultReasoningEffort?.takeIf { it in levels }
    val active = state.selectedReasoningEffort?.takeIf { it in levels } ?: default ?: levels.firstOrNull()
    val tiers = model?.serviceTiers.orEmpty()
    val fast = tiers.singleOrNull()?.takeIf { it.id.equals("fast",true) || it.name.equals("fast",true) }
    val blue = if(colors.surface.luminance()>.5f) Color(0xff0978e5) else Color(0xff61b3ff)
    val label = active?.displayEffort() ?: "默认"
    Column(horizontalAlignment=Alignment.CenterHorizontally) {
        Row(verticalAlignment=Alignment.CenterVertically) {
            IconButton(enabled=tiers.isNotEmpty(),onClick={
                if(fast==null) change(ComposerPanel.TIER)
                else setTier(fast.id.takeUnless { it == state.selectedServiceTier })
            }) {
                Icon(Icons.Outlined.Bolt,if(state.selectedServiceTier==null) "速度" else "已启用快速模式",
                    tint=if(state.selectedServiceTier!=null) blue else LocalContentColor.current)
            }
            Column(Modifier.weight(1f),horizontalAlignment=Alignment.CenterHorizontally) {
                Text(label,color=blue,fontWeight=FontWeight.SemiBold,fontSize=18.sp)
                Row(Modifier.clickable { change(ComposerPanel.MODEL) }.padding(vertical=4.dp),
                    verticalAlignment=Alignment.CenterVertically) {
                    Text((model?.displayName?.ifBlank { model.id } ?: state.selectedModel ?: "模型").modelTitle(),
                        Modifier.weight(1f,fill=false),fontSize=14.sp,color=colors.onSurfaceVariant,
                        maxLines=2,overflow=TextOverflow.Ellipsis)
                    Icon(Icons.Outlined.ChevronRight,null,Modifier.size(16.dp),tint=colors.onSurfaceVariant)
                }
            }
            IconButton(enabled=default!=null && default!=active,onClick={ default?.let(setEffort) }) {
                Icon(Icons.Outlined.RestartAlt,"恢复默认强度",Modifier.size(22.dp))
            }
        }
        if (levels.size>1) {
            val index = levels.indexOf(active).coerceAtLeast(0)
            val last = levels.lastIndex
            val trackColor = colors.onSurface.copy(alpha=.1f)
            Slider(value=index.toFloat(),valueRange=0f..last.toFloat(),steps=last-1,
                modifier=Modifier.fillMaxWidth().padding(horizontal=10.dp).testTag("effort-slider")
                    .semantics { contentDescription="推理强度"; stateDescription=label },
                onValueChange={ val next=levels[it.roundToInt().coerceIn(0,last)]; if(next!=active) setEffort(next) },
                thumb={ Box(Modifier.size(30.dp).shadow(3.dp,CircleShape).background(Color.White,CircleShape)) },
                track={
                    Canvas(Modifier.fillMaxWidth().height(24.dp)) {
                        val y = size.height/2
                        val x = size.width*index/last
                        drawLine(trackColor,Offset(0f,y),Offset(size.width,y),size.height,StrokeCap.Round)
                        drawLine(blue,Offset(0f,y),Offset(x,y),size.height,StrokeCap.Round)
                        for(i in levels.indices) drawCircle(if(i<=index) Color.White.copy(alpha=.48f)
                            else colors.onSurface.copy(alpha=.27f),2.25.dp.toPx(),Offset(size.width*i/last,y))
                    }
                })
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                // Match the centers of the slider stops, including half the thumb.
                val stride = (maxWidth - 50.dp) / last
                val labelWidth = minOf(50.dp, stride)
                if (stride >= 33.dp && androidx.compose.ui.platform.LocalDensity.current.fontScale < 1.3f) {
                    levels.forEachIndexed { i,value ->
                        Box(Modifier.offset(x=25.dp - labelWidth/2 + stride*i).width(labelWidth)
                            .heightIn(min=32.dp).clickable { setEffort(value) },contentAlignment=Alignment.Center) {
                            Text(value.displayEffort(),fontSize=12.sp,color=if(i==index) blue else colors.onSurfaceVariant)
                        }
                    }
                } else {
                    Row(Modifier.fillMaxWidth().padding(horizontal=15.dp),horizontalArrangement=Arrangement.SpaceBetween) {
                        Text(levels.first().displayEffort(),fontSize=12.sp,color=colors.onSurfaceVariant)
                        Text(levels.last().displayEffort(),fontSize=12.sp,color=colors.onSurfaceVariant)
                    }
                }
            }
        } else Text(if(levels.isEmpty()) "此模型不支持调节推理强度" else "此模型仅提供一个档位",
            color=colors.onSurfaceVariant,style=MaterialTheme.typography.bodySmall)
    }
}

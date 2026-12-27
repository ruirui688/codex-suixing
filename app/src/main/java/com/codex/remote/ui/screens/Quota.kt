package com.codex.remote.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.codex.remote.domain.AppUiState
import com.codex.remote.domain.RateLimitWindowSnapshot
import com.codex.remote.domain.RemoteRateLimits
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

internal fun RateLimitWindowSnapshot.periodLabel(fallback: String): String {
    val mins = windowDurationMinutes?.takeIf { it > 0 } ?: return fallback
    return when {
        mins == 10_080L -> "每周"
        mins == 1_440L -> "每天"
        mins % 1_440L == 0L -> "${mins / 1_440} 天"
        mins % 60L == 0L -> "${mins / 60} 小时"
        else -> "$mins 分钟"
    }
}

internal fun RateLimitWindowSnapshot.remainingLabel(): String {
    val left = remainingPercent
    return when {
        left == left.toInt().toDouble() -> "${left.toInt()}%"
        left < 0.1 -> "<0.1%"
        left > 99.9 -> ">99.9%"
        else -> String.format(Locale.ROOT, "%.1f%%", left)
    }
}

private val resetFormat = DateTimeFormatter.ofPattern("M月d日 HH:mm", Locale.CHINA)

internal fun RateLimitWindowSnapshot.resetLabel(zone: ZoneId = ZoneId.systemDefault()): String? =
    resetsAt?.let { seconds ->
        runCatching { resetFormat.withZone(zone).format(Instant.ofEpochSecond(seconds)) }.getOrNull()
    }

private fun RemoteRateLimits?.windows(): List<Pair<String, RateLimitWindowSnapshot>> = listOfNotNull(
    this?.primary?.let { it.periodLabel("主要额度") to it },
    this?.secondary?.let { it.periodLabel("其他额度") to it },
)

private fun RemoteRateLimits?.creditLabel(): String? = when {
    this == null -> null
    creditsUnlimited -> "积分不限"
    !creditsBalance.isNullOrBlank() -> "积分余额 $creditsBalance"
    else -> null
}

private fun String?.planLabel(): String? {
    val raw = this?.trim()?.takeIf { it.isNotEmpty() && !it.equals("unknown", ignoreCase = true) } ?: return null
    return when (raw.lowercase(Locale.ROOT)) {
        "prolite" -> "Pro Lite"
        "promax" -> "Pro Max"
        else -> raw.split('_').joinToString(" ") { it.replaceFirstChar { c -> c.uppercase() } }
    }
}

@Composable
private fun AccountIdentity(state: AppUiState) {
    val colors = MaterialTheme.colorScheme
    val account = state.remoteAccount
    val email = account?.email?.trim()?.takeIf { it.isNotEmpty() }
    val plan = account?.planType.planLabel() ?: state.rateLimits?.planType.planLabel()
    val provider = when (account?.type?.lowercase(Locale.ROOT)) {
        "chatgpt", "chatgptauthtokens" -> "ChatGPT"
        "apikey" -> "API 密钥"
        "amazonbedrock" -> "Amazon Bedrock"
        else -> account?.type?.takeIf { it.isNotBlank() } ?: "Codex 账号"
    }
    Row(Modifier.fillMaxWidth().testTag("remote-account").padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(40.dp).background(colors.surfaceVariant, CircleShape), contentAlignment = Alignment.Center) {
            val initial = email?.firstOrNull()?.takeIf(Char::isLetterOrDigit)
            if (initial != null) {
                Text(initial.uppercase(), fontSize = 17.sp, fontWeight = FontWeight.Medium, color = colors.onSurface)
            } else {
                Icon(Icons.Outlined.Person, null, Modifier.size(21.dp), tint = colors.onSurfaceVariant)
            }
        }
        Column(Modifier.weight(1f).padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(provider, Modifier.weight(1f, fill = false), color = colors.onSurface,
                    fontWeight = FontWeight.Medium, fontSize = 15.sp, lineHeight = 20.sp)
                Spacer(Modifier.width(7.dp))
                Text(plan ?: "未返回套餐", Modifier.widthIn(max = 118.dp)
                    .background(colors.surfaceVariant, RoundedCornerShape(9.dp)).padding(horizontal = 8.dp, vertical = 2.dp),
                    color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
            }
            if (email != null) {
                androidx.compose.foundation.text.selection.SelectionContainer {
                    Text(email, color = colors.onSurfaceVariant, fontSize = 13.sp, lineHeight = 19.sp)
                }
            } else {
                val hint = when {
                    account?.type == null && account?.requiresOpenaiAuth == true -> "电脑端未登录 Codex"
                    else -> "电脑端未返回账号邮箱"
                }
                Text(hint, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun QuotaMeter(label: String, window: RateLimitWindowSnapshot, compact: Boolean, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val low = window.remainingPercent <= 10
    val accent = if (low) colors.error else colors.onSurface
    val labelStyle = if (compact) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium
    val percentStyle = if (compact) MaterialTheme.typography.labelMedium else MaterialTheme.typography.titleSmall
    Column(modifier, verticalArrangement = Arrangement.spacedBy(if (compact) 5.dp else 7.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f).padding(end = 4.dp),
                color = if (compact) colors.onSurfaceVariant else colors.onSurface, style = labelStyle)
            Text(window.remainingLabel(), color = accent, style = percentStyle.copy(fontFeatureSettings = "tnum"))
        }
        Box(Modifier.fillMaxWidth().height(if (compact) 3.dp else 5.dp)
            .background(colors.onSurface.copy(alpha = .095f), CircleShape)) {
            Box(Modifier.fillMaxHeight().fillMaxWidth((window.remainingPercent / 100).toFloat())
                .background(accent, CircleShape))
        }
        if (!compact) window.resetLabel()?.let {
            Text("$it 重置", color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
internal fun QuotaSummary(state: AppUiState, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val snapshot = state.rateLimits
    val windows = snapshot.windows()
    val restricted = snapshot?.ordinaryUsageAllowed == false || snapshot?.spendControlReached == true
    val ready = windows.isNotEmpty() && snapshot?.limitId == "codex" && state.statusError == null && !restricted
    HorizontalDivider(Modifier.padding(horizontal = 15.dp), thickness = .65.dp, color = colors.onSurface.copy(alpha = .08f))
    Column(
        Modifier.fillMaxWidth().testTag("quota-summary")
            .clickable(onClickLabel = "查看账号和额度", onClick = onClick)
            .heightIn(min = 44.dp).padding(horizontal = 15.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("剩余额度", style = MaterialTheme.typography.labelMedium, color = colors.onSurface)
            Spacer(Modifier.weight(1f))
            val hint = when {
                ready -> "账号详情"
                state.isStatusLoading -> "读取中…"
                state.statusError != null -> "点此重试"
                restricted -> "用量受限"
                windows.isNotEmpty() || !snapshot?.additionalLimits.isNullOrEmpty() -> "按模型查看"
                else -> snapshot.creditLabel() ?: "暂未提供"
            }
            Text(hint, Modifier.widthIn(max = 130.dp), style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Icon(Icons.Outlined.ChevronRight, null, Modifier.size(15.dp), tint = colors.onSurfaceVariant)
        }
        if (ready) {
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                windows.forEach { (label, window) -> QuotaMeter(label, window, true, Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
internal fun QuotaDetails(state: AppUiState) {
    val colors = MaterialTheme.colorScheme
    val snapshot = state.rateLimits
    Column(Modifier.fillMaxWidth().testTag("quota-details"),
        verticalArrangement = Arrangement.spacedBy(13.dp)) {
        AccountIdentity(state)
        HorizontalDivider(color = colors.outlineVariant, thickness = .7.dp)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("剩余额度", Modifier.weight(1f), color = colors.onSurface, style = MaterialTheme.typography.titleMedium)
            if (snapshot?.windows()?.any { it.second.resetsAt != null } == true) {
                Text("本地时间", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
        }
        if (state.statusError != null) {
            Text(if (snapshot == null) "暂时无法读取额度，请稍后刷新。" else "刷新失败，以下为上次读取的数据。",
                color = colors.error, style = MaterialTheme.typography.bodySmall)
        }
        val buckets = listOfNotNull(snapshot) + snapshot?.additionalLimits.orEmpty()
        val visible = buckets.filter { it.windows().isNotEmpty() || it.creditLabel() != null || it.spendControlReached == true }
        if (visible.isEmpty() && state.statusError == null) {
            Text(if (state.isStatusLoading) "正在读取额度…" else "这台电脑的 Codex 没有返回账号额度。",
                color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        }
        if (snapshot?.ordinaryUsageAllowed == false) {
            Text("当前套餐的常规用量受限。", color = colors.error, style = MaterialTheme.typography.bodySmall)
        }
        visible.forEach { limits ->
            if (visible.size > 1 || limits.limitId != "codex") {
                Text(limits.limitName ?: limits.limitId, color = colors.onSurface,
                    style = MaterialTheme.typography.labelLarge)
            }
            limits.windows().forEach { (label, window) ->
                QuotaMeter(label, window, false, Modifier.fillMaxWidth())
            }
            limits.creditLabel()?.let { Text(it, color = colors.onSurface, style = MaterialTheme.typography.bodyMedium) }
            if (limits.spendControlReached == true) {
                Text("已达到支出上限。", color = colors.error, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

package com.codex.remote.data.rpc

import com.codex.remote.domain.RateLimitWindowSnapshot
import com.codex.remote.domain.RemoteRateLimits
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull

/** Accept both account/rateLimits/read and account/rateLimits/updated envelopes. */
internal fun parseAccountLimits(payload: JsonObject): RemoteRateLimits? {
    val groups = linkedMapOf<String, RemoteRateLimits>()
    val legacy = payload["rateLimits"] as? JsonObject
    legacy?.snapshot("codex")?.let { groups[it.limitId] = it }
    val keyed = payload["rateLimitsByLimitId"] as? JsonObject
    keyed?.forEach { (id, value) ->
        val bucket = (value as? JsonObject)?.snapshot(id) ?: return@forEach
        groups[bucket.limitId] = bucket
    }
    val main = groups["codex"] ?: groups.values.firstOrNull() ?: return null
    return main.copy(
        additionalLimits = groups.values.filterNot { it.limitId == main.limitId },
        ordinaryUsageAllowed = payload.field("ordinaryUsageAllowed")?.booleanOrNull,
    )
}

private fun JsonObject.field(key: String) = this[key] as? JsonPrimitive
private fun JsonObject.label(key: String) = field(key)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }

private fun JsonObject.snapshot(fallbackId: String): RemoteRateLimits {
    val credits = this["credits"] as? JsonObject
    return RemoteRateLimits(
        limitId = label("limitId") ?: fallbackId,
        limitName = label("limitName"),
        planType = label("planType"),
        primary = window("primary"),
        secondary = window("secondary"),
        creditsBalance = credits?.label("balance"),
        creditsUnlimited = credits?.field("unlimited")?.booleanOrNull == true,
        spendControlReached = field("spendControlReached")?.booleanOrNull,
    )
}

private fun JsonObject.window(key: String): RateLimitWindowSnapshot? {
    val data = this[key] as? JsonObject ?: return null
    val used = data.field("usedPercent")?.doubleOrNull?.takeIf { it.isFinite() && it >= 0 } ?: return null
    return RateLimitWindowSnapshot(
        usedPercent = used,
        windowDurationMinutes = data.field("windowDurationMins")?.longOrNull?.takeIf { it > 0 },
        resetsAt = data.field("resetsAt")?.longOrNull?.takeIf { it > 0 },
    )
}

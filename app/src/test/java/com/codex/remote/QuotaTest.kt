package com.codex.remote

import com.codex.remote.data.rpc.parseAccountLimits
import com.codex.remote.domain.AppUiState
import com.codex.remote.domain.RateLimitWindowSnapshot
import com.codex.remote.domain.RemoteAccount
import com.codex.remote.domain.withQuotaUpdate
import com.codex.remote.ui.screens.periodLabel
import com.codex.remote.ui.screens.remainingLabel
import com.codex.remote.ui.screens.resetLabel
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import java.time.ZoneOffset

class QuotaTest {
    private fun parse(json: String) = parseAccountLimits(Json.parseToJsonElement(json).jsonObject)

    @Test fun accountChangeDropsQuotaEvenForTheSamePlan() {
        val current = RemoteAccount("chatgpt", "first@example.org", "plus", true)
        val previous = AppUiState(
            remoteAccount = current,
            rateLimits = requireNotNull(parse("""{"rateLimits":{"primary":{"usedPercent":17}}}""")),
            isStatusLoading = true,
            statusError = "previous failure",
            isFeedbackSubmitting = true,
            feedbackError = "previous feedback",
        )
        assertSame(previous, previous.withRemoteAccount(current.copy()))
        val next = current.copy(email = "second@example.org")
        val switched = previous.withRemoteAccount(next)
        assertEquals(next, switched.remoteAccount)
        assertNull(switched.rateLimits)
        assertFalse(switched.isStatusLoading)
        assertNull(switched.statusError)
        assertFalse(switched.isFeedbackSubmitting)
        assertNull(switched.feedbackError)
    }

    @Test fun reconnectAndLoginNotificationInvalidateIndistinguishableAccounts() {
        val profile = RemoteAccount("apiKey", null, null, false)
        val previous = AppUiState(
            remoteAccount = profile,
            rateLimits = requireNotNull(parse("""{"rateLimits":{"primary":{"usedPercent":85}}}""")),
        )
        val pending = previous.withRemoteAccount(null)
        assertNull(pending.remoteAccount)
        assertNull(pending.rateLimits)
        assertNull(pending.withRemoteAccount(profile).rateLimits)
    }

    @Test fun oldServersAndSingleWindowRemainSupported() {
        val limits = requireNotNull(parse("""
            {"rateLimits":{"primary":{"usedPercent":17,"windowDurationMins":300,"resetsAt":1704067200},
            "secondary":null,"credits":{"balance":"14.3","unlimited":false},"planType":"plus"}}
        """))
        val primary = requireNotNull(limits.primary)
        assertEquals("83%", primary.remainingLabel())
        assertEquals("5 小时", primary.periodLabel("fallback"))
        assertEquals("1月1日 08:00", primary.resetLabel(ZoneOffset.ofHours(8)))
        assertEquals("12月31日 16:00", primary.resetLabel(ZoneOffset.ofHours(-8)))
        assertNull(limits.secondary)
        assertEquals("14.3", limits.creditsBalance)
    }

    @Test fun primaryBucketAppearsOnceAndModelNotificationsStaySeparate() {
        val limits = requireNotNull(parse("""
            {"rateLimits":{"limitId":"codex","primary":{"usedPercent":33}},
             "rateLimitsByLimitId":{
                "special":{"limitName":"Special","primary":{"usedPercent":99}},
                "codex":{"primary":{"usedPercent":33},"secondary":{"windowDurationMins":10080,"usedPercent":84}}
             }}
        """))
        assertEquals("67%", limits.primary?.remainingLabel())
        assertEquals("每周", limits.secondary?.periodLabel("fallback"))
        assertEquals("16%", limits.secondary?.remainingLabel())
        assertEquals("Special", limits.additionalLimits.single().limitName)
        val model = requireNotNull(parse("""{"rateLimits":{"limitId":"special","primary":{"usedPercent":100}}}"""))
        val updated = limits.withQuotaUpdate(model)
        assertEquals("0%", updated.additionalLimits.single().primary?.remainingLabel())
        assertEquals("67%", updated.primary?.remainingLabel())
        val main = requireNotNull(parse("""{"rateLimits":{"limitId":"codex","primary":{"usedPercent":50}}}"""))
        assertEquals("special", updated.withQuotaUpdate(main).additionalLimits.single().limitId)
        assertEquals("codex", model.withQuotaUpdate(main).limitId)
    }

    @Test fun missingAndBrokenDataAreNotFullQuota() {
        assertNull(parse("""{"rateLimits":null}"""))
        val limits = requireNotNull(parse("""
            {"rateLimitsByLimitId":{"codex":{"primary":{"usedPercent":"NaN"},"secondary":{"usedPercent":-1},
                "credits":{"balance":null}}},"ordinaryUsageAllowed":false}
        """))
        assertNull(limits.primary)
        assertNull(limits.secondary)
        assertNull(limits.creditsBalance)
        assertEquals(false, limits.ordinaryUsageAllowed)
        assertNull(RateLimitWindowSnapshot(5.0, null, Long.MAX_VALUE).resetLabel())
    }

    @Test fun percentagesAndDurationsAreNotHardCoded() {
        fun remaining(used: Double) = RateLimitWindowSnapshot(used, null, null).remainingLabel()
        assertEquals("100%", remaining(0.0))
        assertEquals("0%", remaining(115.0))
        assertEquals("46.5%", remaining(53.5))
        assertEquals("<0.1%", remaining(99.99))
        assertEquals("90 分钟", RateLimitWindowSnapshot(5.0,90,null).periodLabel("主要"))
        assertEquals("主要", RateLimitWindowSnapshot(5.0,null,null).periodLabel("主要"))
    }
}

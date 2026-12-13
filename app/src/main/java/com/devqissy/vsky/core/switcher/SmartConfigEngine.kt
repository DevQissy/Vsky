package com.devqissy.vsky.core.switcher

import com.devqissy.vsky.core.ping.PingResult
import com.devqissy.vsky.core.ping.RealPingEngine
import com.devqissy.vsky.model.AppSettings
import com.devqissy.vsky.model.VpnProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

data class SwitchCandidate(
    val profile: VpnProfile,
    val pingResult: PingResult
)

object SmartConfigEngine {

    /**
     * Exponential circuit-breaker cooldown so flapping or dead servers
     * are not immediately retried by the auto-switcher.
     */
    fun nextCooldownDurationMs(failCount: Int): Long = when {
        failCount <= 1 -> 60_000L
        failCount == 2 -> 180_000L
        else -> 420_000L
    }

    /**
     * Orders candidate profiles for racing:
     * 1. Non-cooldown profiles with highest quality score / lowest known ping
     * 2. Untested profiles (to discover newly working nodes)
     * 3. Cooldown profiles last (only if nothing else is available)
     */
    fun rankCandidates(
        profiles: List<VpnProfile>,
        excludeId: String? = null,
        nowMs: Long = System.currentTimeMillis()
    ): List<VpnProfile> {
        val pool = if (excludeId != null && profiles.size > 1) {
            profiles.filter { it.id != excludeId }
        } else {
            profiles
        }

        val active = pool.filterNot { it.isInCooldown(nowMs) }
        val effective = active.ifEmpty { pool }

        return effective.sortedWith(
            compareByDescending<VpnProfile> { it.qualityScore }
                .thenBy {
                    when {
                        it.pingMs >= 0L -> it.pingMs
                        it.pingMs == VpnProfile.PING_UNTESTED -> Long.MAX_VALUE - 1
                        else -> Long.MAX_VALUE
                    }
                }
        )
    }

    /**
     * Parallel-races top candidates with live real-delay verification so failover
     * always lands on a genuinely fast, low-jitter, working server in ~1-3 seconds.
     */
    suspend fun raceAndSelectBest(
        profiles: List<VpnProfile>,
        settings: AppSettings,
        excludeId: String? = null,
        maxCandidates: Int = 12,
        concurrency: Int = 12,
        onEvaluated: (PingResult) -> Unit = {}
    ): SwitchCandidate? = withContext(Dispatchers.IO) {
        val ranked = rankCandidates(profiles, excludeId).take(maxCandidates)
        if (ranked.isEmpty()) return@withContext null

        val semaphore = Semaphore(concurrency)
        val evaluated = coroutineScope {
            ranked.map { profile ->
                async {
                    semaphore.withPermit {
                        val res = RealPingEngine.measureRealDelay(
                            profile = profile,
                            settings = settings,
                            allowAdaptiveProbe = true,
                            multiSample = settings.doubleSamplePing
                        )
                        onEvaluated(res)
                        SwitchCandidate(profile, res)
                    }
                }
            }.awaitAll()
        }

        evaluated
            .filter { it.pingResult.realDelayMs >= 0L }
            .maxWithOrNull(
                compareBy<SwitchCandidate> { it.pingResult.qualityScore }
                    .thenByDescending { -it.pingResult.realDelayMs }
            )
    }
}

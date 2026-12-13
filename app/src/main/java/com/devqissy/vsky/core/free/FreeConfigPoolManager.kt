package com.devqissy.vsky.core.free

import com.devqissy.vsky.core.dns.PoisonedDnsDetector
import com.devqissy.vsky.core.ping.RealPingEngine
import com.devqissy.vsky.core.protocol.ConfigParser
import com.devqissy.vsky.model.AppSettings
import com.devqissy.vsky.model.Protocol
import com.devqissy.vsky.model.VpnProfile
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.InetAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

data class FreeSource(
    val id: String,
    val label: String,
    val rawUrl: String,
    val mirrorUrl: String,
    val maxSample: Int,
    val priorityWeight: Int
)

/**
 * Curated, live-verified open-source GitHub aggregators publishing hourly-tested
 * free Xray/V2Ray configs (VLESS Reality, Hysteria2, Trojan, VMess, Shadowsocks).
 *
 * Optimized for instant Free-mode connection & seamless failover:
 * - Parallel race-to-first-working server (connects in seconds instead of waiting for full batch)
 * - Background 3-server hot-standby verification pool for instant drop-free failover
 */
object FreeConfigPoolManager {

    private const val CANDIDATE_CACHE_TTL_MS = 15 * 60 * 1000L
    const val STANDBY_TARGET_COUNT = 3

    @Volatile
    private var cachedCandidates: List<VpnProfile> = emptyList()

    @Volatile
    private var cachedAtMs: Long = 0L

    private val standbyPool = CopyOnWriteArrayList<VpnProfile>()

    val CURATED_SOURCES: List<FreeSource> = listOf(
        FreeSource(
            id = "pool_1",
            label = "Pool-1",
            rawUrl = "https://raw.githubusercontent.com/mahsanet/MahsaFreeConfig/main/mci/sub_1.txt",
            mirrorUrl = "https://cdn.jsdelivr.net/gh/mahsanet/MahsaFreeConfig@main/mci/sub_1.txt",
            maxSample = 14,
            priorityWeight = 100
        ),
        FreeSource(
            id = "pool_2",
            label = "Pool-2",
            rawUrl = "https://raw.githubusercontent.com/mahsanet/MahsaFreeConfig/main/mtn/sub_1.txt",
            mirrorUrl = "https://cdn.jsdelivr.net/gh/mahsanet/MahsaFreeConfig@main/mtn/sub_1.txt",
            maxSample = 14,
            priorityWeight = 100
        ),
        FreeSource(
            id = "pool_3",
            label = "Pool-3",
            rawUrl = "https://raw.githubusercontent.com/Au1rxx/free-vpn-subscriptions/main/output/v2ray-base64.txt",
            mirrorUrl = "https://cdn.jsdelivr.net/gh/Au1rxx/free-vpn-subscriptions@main/output/v2ray-base64.txt",
            maxSample = 18,
            priorityWeight = 95
        ),
        FreeSource(
            id = "pool_4",
            label = "Pool-4",
            rawUrl = "https://raw.githubusercontent.com/itsyebekhe/PSG/main/subscriptions/xray/mix",
            mirrorUrl = "https://cdn.jsdelivr.net/gh/itsyebekhe/PSG@main/subscriptions/xray/mix",
            maxSample = 14,
            priorityWeight = 90
        ),
        FreeSource(
            id = "pool_5",
            label = "Pool-5",
            rawUrl = "https://raw.githubusercontent.com/barry-far/V2ray-Config/main/Splitted-By-Protocol/vless.txt",
            mirrorUrl = "https://cdn.jsdelivr.net/gh/barry-far/V2ray-Config@main/Splitted-By-Protocol/vless.txt",
            maxSample = 12,
            priorityWeight = 85
        ),
        FreeSource(
            id = "pool_6",
            label = "Pool-6",
            rawUrl = "https://raw.githubusercontent.com/mahdibland/V2RayAggregator/master/Eternity",
            mirrorUrl = "https://cdn.jsdelivr.net/gh/mahdibland/V2RayAggregator@master/Eternity",
            maxSample = 8,
            priorityWeight = 80
        )
    )

    fun getStandbyCount(): Int = standbyPool.size

    fun popFastestStandby(excludeKeys: Set<String> = emptySet()): VpnProfile? {
        val sorted = standbyPool
            .filter { it.fingerprintKey() !in excludeKeys }
            .sortedBy { if (it.pingMs >= 0L) it.pingMs else Long.MAX_VALUE }
        val best = sorted.firstOrNull() ?: return null
        standbyPool.remove(best)
        return best
    }

    internal fun addStandbyForTest(profile: VpnProfile) {
        standbyPool.add(profile)
    }

    fun clearStandbyPool() {
        standbyPool.clear()
    }

    suspend fun fetchCandidatePool(
        settings: AppSettings,
        forceRefresh: Boolean = false,
        onLog: (String) -> Unit = {}
    ): List<VpnProfile> = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        if (!forceRefresh && cachedCandidates.isNotEmpty() && now - cachedAtMs < CANDIDATE_CACHE_TTL_MS) {
            return@withContext cachedCandidates
        }

        onLog("Fetching curated GitHub free sources (${CURATED_SOURCES.size} feeds)...")
        val client = buildResilientClient(settings)
        val fetchedPerSource = coroutineScope {
            CURATED_SOURCES.map { src ->
                async {
                    val body = fetchWithMirrorFallback(client, src)
                    if (body.isNullOrBlank()) {
                        src to emptyList<VpnProfile>()
                    } else {
                        val parsed = ConfigParser.parseBatch(body, subscriptionId = VpnProfile.FREE_POOL_ID)
                        src to parsed
                    }
                }
            }.awaitAll()
        }

        val candidates = selectSmartCandidates(fetchedPerSource)
        if (candidates.isNotEmpty()) {
            cachedCandidates = candidates
            cachedAtMs = now
            onLog("Loaded ${candidates.size} free candidates for probing")
        }
        candidates
    }

    /**
     * Races free candidates concurrently and returns the VERY FIRST verified working
     * server immediately (canceling remaining probes) so Free connection feels instant.
     */
    suspend fun findFirstWorkingFreeServer(
        settings: AppSettings,
        excludeKeys: Set<String> = emptySet(),
        concurrency: Int = 14,
        onLog: (String) -> Unit = {}
    ): VpnProfile? = withContext(Dispatchers.IO) {
        // 1. Check pre-verified hot-standby pool first for instant zero-wait connect
        val cachedStandby = popFastestStandby(excludeKeys)
        if (cachedStandby != null) {
            val quickCheck = RealPingEngine.measureRealDelay(
                profile = cachedStandby,
                settings = settings,
                allowAdaptiveProbe = true,
                multiSample = false
            )
            if (quickCheck.realDelayMs >= 0L) {
                val fresh = cachedStandby.copy(
                    pingMs = quickCheck.realDelayMs,
                    tcpPingMs = quickCheck.tcpPingMs,
                    qualityScore = quickCheck.qualityScore,
                    detectedFragmentPreset = quickCheck.winningFragmentPreset,
                    lastTestedAt = System.currentTimeMillis()
                )
                onLog("Verified standby node: ${fresh.name} (${fresh.pingMs}ms)")
                return@withContext fresh
            }
        }

        val pool = fetchCandidatePool(settings, forceRefresh = false, onLog = onLog)
            .filterNot { it.fingerprintKey() in excludeKeys }
            .ifEmpty {
                fetchCandidatePool(settings, forceRefresh = true, onLog = onLog)
                    .filterNot { it.fingerprintKey() in excludeKeys }
            }

        if (pool.isEmpty()) {
            onLog("No free candidates available to probe")
            return@withContext null
        }

        onLog("Racing free server pool in parallel...")
        coroutineScope {
            val winner = CompletableDeferred<VpnProfile?>()
            val semaphore = Semaphore(concurrency)

            val jobs = pool.map { candidate ->
                launch {
                    semaphore.withPermit {
                        if (!isActive || winner.isCompleted) return@withPermit
                        val res = RealPingEngine.measureRealDelay(
                            profile = candidate,
                            settings = settings,
                            allowAdaptiveProbe = true,
                            multiSample = false
                        )
                        if (res.realDelayMs >= 0L) {
                            val verified = candidate.copy(
                                pingMs = res.realDelayMs,
                                tcpPingMs = res.tcpPingMs,
                                jitterMs = res.jitterMs,
                                qualityScore = res.qualityScore,
                                detectedFragmentPreset = res.winningFragmentPreset,
                                lastTestedAt = System.currentTimeMillis()
                            )
                            winner.complete(verified)
                        }
                    }
                }
            }

            launch {
                jobs.forEach { it.join() }
                winner.complete(null)
            }

            val result = winner.await()
            coroutineContext.cancelChildren()
            if (result != null) {
                onLog("Verified free node: ${result.name} (${result.pingMs}ms)")
            } else {
                onLog("No reachable free node responded")
            }
            result
        }
    }

    /**
     * Quietly verifies [targetCount] (default 3) backup Free servers in the background
     * while the user is connected to a Free server, ready for instant zero-delay failover.
     */
    suspend fun warmUpStandbyBackups(
        settings: AppSettings,
        activeServerKey: String,
        targetCount: Int = STANDBY_TARGET_COUNT,
        concurrency: Int = 6,
        onStandbyUpdated: (Int) -> Unit = {},
        onLog: (String) -> Unit = {}
    ): List<VpnProfile> = withContext(Dispatchers.IO) {
        standbyPool.removeAll { it.fingerprintKey() == activeServerKey }
        val needed = (targetCount - standbyPool.size).coerceAtLeast(0)
        if (needed == 0) {
            onStandbyUpdated(standbyPool.size)
            return@withContext standbyPool.toList()
        }

        val existingKeys = (standbyPool.map { it.fingerprintKey() } + activeServerKey).toSet()
        val candidates = fetchCandidatePool(settings, forceRefresh = false)
            .filterNot { it.fingerprintKey() in existingKeys }

        if (candidates.isEmpty()) {
            onStandbyUpdated(standbyPool.size)
            return@withContext standbyPool.toList()
        }

        onLog("Warming up $needed backup free nodes in background...")
        val semaphore = Semaphore(concurrency)
        val foundCounter = AtomicInteger(0)

        coroutineScope {
            val doneSignal = CompletableDeferred<Unit>()
            val jobs = candidates.map { candidate ->
                launch {
                    semaphore.withPermit {
                        if (!isActive || doneSignal.isCompleted) return@withPermit
                        val res = RealPingEngine.measureRealDelay(
                            profile = candidate,
                            settings = settings,
                            allowAdaptiveProbe = true,
                            multiSample = false
                        )
                        if (res.realDelayMs >= 0L && !doneSignal.isCompleted) {
                            val verified = candidate.copy(
                                pingMs = res.realDelayMs,
                                tcpPingMs = res.tcpPingMs,
                                jitterMs = res.jitterMs,
                                qualityScore = res.qualityScore,
                                detectedFragmentPreset = res.winningFragmentPreset,
                                lastTestedAt = System.currentTimeMillis()
                            )
                            val countNow = foundCounter.incrementAndGet()
                            if (countNow <= needed) {
                                standbyPool.add(verified)
                                onStandbyUpdated(standbyPool.size)
                                onLog("Standby backup #${standbyPool.size}/$targetCount ready: ${verified.name} (${verified.pingMs}ms)")
                                if (countNow >= needed) {
                                    doneSignal.complete(Unit)
                                }
                            }
                        }
                    }
                }
            }
            launch {
                jobs.forEach { it.join() }
                doneSignal.complete(Unit)
            }
            doneSignal.await()
            coroutineContext.cancelChildren()
        }

        standbyPool.toList()
    }

    fun selectSmartCandidates(
        perSource: List<Pair<FreeSource, List<VpnProfile>>>
    ): List<VpnProfile> {
        val seenKeys = HashSet<String>()
        val selected = mutableListOf<VpnProfile>()

        for ((source, rawProfiles) in perSource.sortedByDescending { it.first.priorityWeight }) {
            val ranked = rawProfiles
                .filter { it.address.isNotBlank() && it.port in 1..65535 }
                .sortedByDescending { protocolResilienceScore(it) }

            var taken = 0
            for (p in ranked) {
                if (taken >= source.maxSample) break
                val key = p.fingerprintKey()
                if (seenKeys.add(key)) {
                    val cleanName = p.name.trim().ifBlank { "${p.address}:${p.port}" }
                    val taggedName = if (cleanName.startsWith("[")) cleanName else "[${source.label}] $cleanName"
                    selected.add(
                        p.copy(
                            name = taggedName,
                            subscriptionId = VpnProfile.FREE_POOL_ID
                        )
                    )
                    taken++
                }
            }
        }
        return selected
    }

    fun protocolResilienceScore(profile: VpnProfile): Int = when {
        profile.protocol == Protocol.VLESS && profile.security.equals("reality", true) -> 100
        profile.protocol == Protocol.VLESS && profile.network.lowercase() in setOf("xhttp", "splithttp") -> 95
        profile.protocol == Protocol.HYSTERIA2 -> 90
        profile.protocol == Protocol.VLESS && profile.security.equals("tls", true) -> 85
        profile.protocol == Protocol.TROJAN && profile.security.equals("tls", true) -> 80
        profile.protocol == Protocol.VMESS && profile.security.equals("tls", true) -> 72
        profile.protocol == Protocol.WIREGUARD -> 65
        profile.protocol == Protocol.SHADOWSOCKS -> 60
        else -> 40
    }

    private fun fetchWithMirrorFallback(client: OkHttpClient, source: FreeSource): String? {
        for (url in listOf(source.rawUrl, source.mirrorUrl)) {
            val text = runCatching {
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", "VSky/1.0 (Android)")
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) resp.body?.string() else null
                }
            }.getOrNull()
            if (!text.isNullOrBlank()) return text
        }
        return null
    }

    private fun buildResilientClient(settings: AppSettings): OkHttpClient {
        return OkHttpClient.Builder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(9, TimeUnit.SECONDS)
            .followRedirects(true)
            .dns(object : Dns {
                override fun lookup(hostname: String): List<InetAddress> {
                    if (settings.dnsGuardEnabled && settings.preResolveServerViaDoh) {
                        val racedIp = runBlocking {
                            PoisonedDnsDetector.resolveCleanServerIp(hostname, settings)
                        }
                        if (!racedIp.isNullOrBlank()) {
                            return listOf(InetAddress.getByName(racedIp))
                        }
                    }
                    return Dns.SYSTEM.lookup(hostname)
                }
            })
            .build()
    }
}

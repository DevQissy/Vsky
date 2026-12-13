package com.devqissy.vsky.core.ping

import com.devqissy.vsky.core.cdn.CleanIpScanner
import com.devqissy.vsky.core.dns.PoisonedDnsDetector
import com.devqissy.vsky.core.protocol.XrayConfigBuilder
import com.devqissy.vsky.model.AppSettings
import com.devqissy.vsky.model.DpiBypassMode
import com.devqissy.vsky.model.Protocol
import com.devqissy.vsky.model.VpnProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import libv2ray.Libv2ray
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.util.concurrent.TimeUnit
import kotlin.math.abs

data class PingResult(
    val profileId: String,
    val realDelayMs: Long,
    val tcpPingMs: Long,
    val jitterMs: Long = VpnProfile.PING_UNTESTED,
    val qualityScore: Int = -1,
    val winningFragmentPreset: String = ""
)

data class SpeedTestResult(
    val downloadMbps: Double,
    val bytesRead: Long,
    val durationMs: Long,
    val error: String? = null
)

object RealPingEngine {

    /**
     * Measures real end-to-end HTTP delay through Xray-core's outbound dialer.
     * - Pre-resolves poisoned server hostnames via raced DoH + DoT
     * - Injects Cloudflare Clean IP automatically for CDN configs if enabled
     * - Auto-probes TLS Fragment presets when dpiBypassMode == AUTO and direct attempt fails
     * - Performs optional 2nd sample for jitter & composite quality scoring
     */
    suspend fun measureRealDelay(
        profile: VpnProfile,
        settings: AppSettings,
        allowAdaptiveProbe: Boolean = true,
        multiSample: Boolean = settings.doubleSamplePing
    ): PingResult = withContext(Dispatchers.IO) {
        val dohIp = PoisonedDnsDetector.resolveCleanServerIp(profile.address, settings)
        val (effectiveAddress, _) = CleanIpScanner.resolveEffectiveAddress(profile, settings, dohIp)

        // Fast TCP pre-gate: immediately reject dead/unreachable TCP hosts in <=1.3s
        // instead of blocking Xray-core for several seconds per dead server.
        val isTcpProtocol = profile.protocol in setOf(
            Protocol.VLESS,
            Protocol.VMESS,
            Protocol.TROJAN,
            Protocol.SHADOWSOCKS,
            Protocol.SOCKS,
            Protocol.HTTP
        )
        val tcpMs = if (isTcpProtocol) {
            measureTcpPing(effectiveAddress, profile.port, timeoutMs = 1_300)
        } else {
            VpnProfile.PING_UNTESTED
        }

        if (isTcpProtocol && tcpMs == VpnProfile.PING_FAILED) {
            return@withContext PingResult(
                profileId = profile.id,
                realDelayMs = VpnProfile.PING_FAILED,
                tcpPingMs = VpnProfile.PING_FAILED,
                jitterMs = VpnProfile.PING_UNTESTED,
                qualityScore = 0
            )
        }

        val initialFragment = XrayConfigBuilder.resolveEffectiveFragmentMode(profile, settings)
        var winningMode = initialFragment
        var firstDelay = probeOnce(profile, settings, effectiveAddress, initialFragment, timeoutMs = 4_200L)

        // Adaptive DPI Bypass: only probe TLS fragment when TCP handshake already succeeded (DPI SNI drop)
        if (firstDelay < 0L && allowAdaptiveProbe && shouldAutoProbeFragment(profile, settings, initialFragment)) {
            val probeMode = if (initialFragment == DpiBypassMode.BALANCED) {
                DpiBypassMode.AGGRESSIVE
            } else {
                DpiBypassMode.BALANCED
            }
            val d = probeOnce(profile, settings, effectiveAddress, probeMode, timeoutMs = 3_800L)
            if (d >= 0L) {
                firstDelay = d
                winningMode = probeMode
            }
        }

        if (firstDelay < 0L) {
            return@withContext PingResult(
                profileId = profile.id,
                realDelayMs = VpnProfile.PING_FAILED,
                tcpPingMs = tcpMs,
                jitterMs = VpnProfile.PING_UNTESTED,
                qualityScore = 0
            )
        }

        var avgDelay = firstDelay
        var jitter = 0L

        if (multiSample) {
            val secondDelay = probeOnce(profile, settings, effectiveAddress, winningMode, timeoutMs = 3_200L)
            if (secondDelay >= 0L) {
                avgDelay = (firstDelay + secondDelay) / 2L
                jitter = abs(secondDelay - firstDelay)
            } else {
                jitter = 500L
            }
        }

        val score = computeQualityScore(
            profile = profile,
            realDelayMs = avgDelay,
            jitterMs = jitter,
            failCount = profile.failCount
        )

        val savedPreset = if (settings.dpiBypassMode == DpiBypassMode.AUTO && winningMode != DpiBypassMode.OFF) {
            winningMode.name
        } else {
            profile.detectedFragmentPreset
        }

        PingResult(
            profileId = profile.id,
            realDelayMs = avgDelay,
            tcpPingMs = tcpMs,
            jitterMs = jitter,
            qualityScore = score,
            winningFragmentPreset = savedPreset
        )
    }

    private suspend fun probeOnce(
        profile: VpnProfile,
        settings: AppSettings,
        effectiveAddress: String,
        fragmentMode: DpiBypassMode,
        timeoutMs: Long
    ): Long {
        val xrayJson = XrayConfigBuilder.build(
            profile = profile,
            settings = settings,
            resolvedServerIp = effectiveAddress,
            forPingOnly = true,
            fragmentOverride = fragmentMode
        )
        return withTimeoutOrNull(timeoutMs) {
            runCatching {
                val delay = Libv2ray.measureOutboundDelay(xrayJson, settings.realPingUrl)
                if (delay >= 0L) delay else VpnProfile.PING_FAILED
            }.getOrDefault(VpnProfile.PING_FAILED)
        } ?: VpnProfile.PING_FAILED
    }

    private fun shouldAutoProbeFragment(
        profile: VpnProfile,
        settings: AppSettings,
        initialFragment: DpiBypassMode
    ): Boolean {
        if (settings.dpiBypassMode != DpiBypassMode.AUTO) return false
        if (profile.protocol !in setOf(Protocol.VLESS, Protocol.VMESS, Protocol.TROJAN)) return false
        if (!profile.security.equals("tls", ignoreCase = true)) return false
        return initialFragment == DpiBypassMode.OFF || initialFragment == DpiBypassMode.BALANCED
    }

    fun computeQualityScore(
        profile: VpnProfile,
        realDelayMs: Long,
        jitterMs: Long,
        failCount: Int = 0
    ): Int {
        if (realDelayMs < 0L) return 0

        val latencyScore = when {
            realDelayMs <= 180L -> 92
            realDelayMs <= 350L -> 92 - ((realDelayMs - 180L) * 16 / 170L).toInt()
            realDelayMs <= 700L -> 76 - ((realDelayMs - 350L) * 26 / 350L).toInt()
            realDelayMs <= 1500L -> 50 - ((realDelayMs - 700L) * 30 / 800L).toInt()
            else -> (20 - ((realDelayMs - 1500L) / 250L).toInt()).coerceAtLeast(5)
        }

        val jitterPenalty = when {
            jitterMs < 0L -> 0
            jitterMs <= 40L -> 0
            jitterMs <= 120L -> 4
            jitterMs <= 250L -> 10
            jitterMs <= 500L -> 18
            else -> 26
        }

        val protocolBonus = when {
            profile.security.equals("reality", ignoreCase = true) -> 6
            profile.network.equals("xhttp", ignoreCase = true) ||
                profile.network.equals("splithttp", ignoreCase = true) -> 6
            profile.protocol == Protocol.HYSTERIA2 -> 5
            profile.network.equals("ws", ignoreCase = true) ||
                profile.network.equals("grpc", ignoreCase = true) -> 3
            else -> 0
        }

        val failPenalty = (failCount * 8).coerceAtMost(24)
        return (latencyScore + protocolBonus - jitterPenalty - failPenalty).coerceIn(1, 100)
    }

    fun measureTcpPing(host: String, port: Int, timeoutMs: Int = 1300): Long {
        if (host.isBlank() || port <= 0) return VpnProfile.PING_FAILED
        return runCatching {
            val start = System.currentTimeMillis()
            Socket().use { socket ->
                socket.connect(InetSocketAddress(host, port), timeoutMs)
            }
            System.currentTimeMillis() - start
        }.getOrDefault(VpnProfile.PING_FAILED)
    }

    suspend fun measureBatch(
        profiles: List<VpnProfile>,
        settings: AppSettings,
        concurrency: Int = 14,
        onResult: (PingResult, Int, Int) -> Unit
    ): List<PingResult> = coroutineScope {
        val semaphore = Semaphore(concurrency)
        var completed = 0
        val total = profiles.size
        val lock = Any()

        profiles.map { profile ->
            async(Dispatchers.IO) {
                semaphore.withPermit {
                    val result = measureRealDelay(profile, settings)
                    val doneNow = synchronized(lock) {
                        completed += 1
                        completed
                    }
                    onResult(result, doneNow, total)
                    result
                }
            }
        }.awaitAll()
    }

    /**
     * Measures real download throughput through the active local HTTP proxy (127.0.0.1:10809).
     */
    suspend fun measureActiveDownloadSpeed(bytesToFetch: Long = 524_288L): SpeedTestResult =
        withContext(Dispatchers.IO) {
            runCatching {
                val proxy = Proxy(Proxy.Type.HTTP, InetSocketAddress("127.0.0.1", 10809))
                val client = OkHttpClient.Builder()
                    .proxy(proxy)
                    .connectTimeout(5, TimeUnit.SECONDS)
                    .readTimeout(8, TimeUnit.SECONDS)
                    .build()

                val request = Request.Builder()
                    .url("https://speed.cloudflare.com/__down?bytes=$bytesToFetch")
                    .header("Cache-Control", "no-cache")
                    .build()

                val start = System.currentTimeMillis()
                var totalRead = 0L
                client.newCall(request).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        return@withContext SpeedTestResult(0.0, 0L, 0L, "HTTP ${resp.code}")
                    }
                    val stream = resp.body?.byteStream()
                        ?: return@withContext SpeedTestResult(0.0, 0L, 0L, "Empty response")
                    val buf = ByteArray(16 * 1024)
                    while (true) {
                        val n = stream.read(buf)
                        if (n <= 0) break
                        totalRead += n
                    }
                }
                val duration = (System.currentTimeMillis() - start).coerceAtLeast(1L)
                val mbps = (totalRead * 8.0) / (duration * 1000.0)
                SpeedTestResult(downloadMbps = mbps, bytesRead = totalRead, durationMs = duration)
            }.getOrElse { e ->
                SpeedTestResult(0.0, 0L, 0L, e.message ?: "Speed test failed")
            }
        }
}

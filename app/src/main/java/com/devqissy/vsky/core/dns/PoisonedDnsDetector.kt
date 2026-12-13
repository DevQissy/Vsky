package com.devqissy.vsky.core.dns

import android.content.Context
import android.net.ConnectivityManager
import androidx.annotation.StringRes
import com.devqissy.vsky.R
import com.devqissy.vsky.core.protocol.XrayConfigBuilder
import com.devqissy.vsky.model.AppSettings
import com.devqissy.vsky.model.DnsMode
import com.devqissy.vsky.model.DnsPreset
import com.devqissy.vsky.model.DnsPresets
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.ConnectionPool
import okhttp3.Dns
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.URI
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

enum class DnsHealthStatus(@StringRes val labelRes: Int) {
    CLEAN(R.string.dns_status_clean),
    POISONED(R.string.dns_status_poisoned),
    HIJACKED(R.string.dns_status_hijacked),
    BLOCKED(R.string.dns_status_blocked),
    UNKNOWN(R.string.dns_status_unknown)
}

data class DomainDnsCheck(
    val domain: String,
    val systemIps: List<String>,
    val cleanDohIps: List<String>,
    val systemLatencyMs: Long,
    val dohLatencyMs: Long,
    val status: DnsHealthStatus,
    val reason: String
)

data class PresetBenchmark(
    val preset: DnsPreset,
    val latencyMs: Long,
    val reachable: Boolean
)

data class DnsAuditReport(
    val timestamp: Long = System.currentTimeMillis(),
    val overallStatus: DnsHealthStatus = DnsHealthStatus.UNKNOWN,
    val activeSystemDns: List<String> = emptyList(),
    val checks: List<DomainDnsCheck> = emptyList(),
    val benchmarks: List<PresetBenchmark> = emptyList(),
    val recommendedPreset: DnsPreset? = null,
    val poisonedCount: Int = 0,
    val hijackedCount: Int = 0
)

object PoisonedDnsDetector {
    private val DNS_MESSAGE_MEDIA_TYPE = "application/dns-message".toMediaType()
    private const val CACHE_TTL_MS = 5 * 60 * 1000L

    private data class CachedIp(val ip: String, val expiresAtMs: Long)
    private val cleanIpCache = ConcurrentHashMap<String, CachedIp>()
    private val dohClients = ConcurrentHashMap<String, OkHttpClient>()

    fun clearCache() {
        cleanIpCache.clear()
    }

    val CANARY_DOMAINS = listOf(
        "youtube.com",
        "telegram.org",
        "instagram.com",
        "x.com",
        "google.com",
        "github.com"
    )

    // Known sinkhole/bogon IPs commonly returned by poisoned DNS resolvers
    private val KNOWN_SINKHOLE_IPS = setOf(
        "10.10.34.34",
        "10.10.34.35",
        "10.10.34.36",
        "10.10.34.37",
        "0.0.0.0",
        "127.0.0.1"
    )

    fun isPoisonedIp(ip: String): Boolean {
        if (ip in KNOWN_SINKHOLE_IPS) return true
        val parts = ip.split('.').mapNotNull { it.toIntOrNull() }
        if (parts.size != 4) return false
        val a = parts[0]
        val b = parts[1]
        return when {
            a == 0 -> true
            a == 10 -> true                         // RFC1918 10.0.0.0/8 (includes 10.10.34.x)
            a == 127 -> true                        // Loopback
            a == 169 && b == 254 -> true            // Link-local
            a == 172 && b in 16..31 -> true         // RFC1918 172.16.0.0/12
            a == 192 && b == 168 -> true            // RFC1918 192.168.0.0/16
            a == 100 && b in 64..127 -> true        // CGNAT 100.64.0.0/10
            else -> false
        }
    }

    fun classifyDomainResult(
        systemIps: List<String>,
        cleanIps: List<String>,
        systemRcode: Int
    ): Pair<DnsHealthStatus, String> {
        if (systemIps.any { isPoisonedIp(it) }) {
            val bad = systemIps.filter { isPoisonedIp(it) }.joinToString(", ")
            return DnsHealthStatus.POISONED to "Poisoned/fake IP detected: $bad"
        }

        if (systemIps.isEmpty()) {
            return if (cleanIps.isNotEmpty()) {
                if (systemRcode == DnsWireCodec.RCODE_NXDOMAIN) {
                    DnsHealthStatus.POISONED to "Fake NXDOMAIN response from system DNS"
                } else {
                    DnsHealthStatus.BLOCKED to "System DNS timed out while clean DoH succeeded"
                }
            } else {
                DnsHealthStatus.BLOCKED to "Both system DNS and DoH unreachable"
            }
        }

        if (cleanIps.isNotEmpty()) {
            // Compare /16 prefixes so CDN geo-differences don't false-positive, while hijacks are caught
            val sysPrefixes = systemIps.map { prefix16(it) }.toSet()
            val cleanPrefixes = cleanIps.map { prefix16(it) }.toSet()
            if (sysPrefixes.intersect(cleanPrefixes).isEmpty()) {
                return DnsHealthStatus.HIJACKED to "Suspicious IP mismatch between system DNS and DoH"
            }
        }

        return DnsHealthStatus.CLEAN to "Clean response matching DoH"
    }

    suspend fun runFullAudit(
        context: Context,
        onLog: (String) -> Unit = {}
    ): DnsAuditReport = withContext(Dispatchers.IO) {
        val systemDnsServers = getActiveSystemDns(context)
        val probeUdpServer = systemDnsServers.firstOrNull { !it.contains(':') } ?: "8.8.8.8"
        onLog("Starting DNS poison audit — System DNS: ${systemDnsServers.ifEmpty { listOf("System Default") }.joinToString()}")

        // 1. Benchmark DoH presets first so we use a reachable clean DoH resolver as ground truth
        val benchmarks = coroutineScope {
            DnsPresets.ALL.map { preset ->
                async {
                    val start = System.currentTimeMillis()
                    val ips = resolveViaDoh("google.com", preset.dohUrl, preset.bootstrapIp)
                    val elapsed = System.currentTimeMillis() - start
                    PresetBenchmark(preset = preset, latencyMs = if (ips.isNotEmpty()) elapsed else -1L, reachable = ips.isNotEmpty())
                }
            }.awaitAll()
        }

        val fastestClean = benchmarks.filter { it.reachable }.minByOrNull { it.latencyMs }?.preset
            ?: DnsPresets.ALL.first()
        onLog("Fastest clean DoH: ${fastestClean.name}")

        // 2. Check all canary domains in parallel
        val checks = coroutineScope {
            CANARY_DOMAINS.map { domain ->
                async {
                    val sysStart = System.currentTimeMillis()
                    val sysRes = resolveViaSystemOrUdp(domain, probeUdpServer)
                    val sysMs = System.currentTimeMillis() - sysStart

                    val dohStart = System.currentTimeMillis()
                    val cleanIps = resolveViaDoh(domain, fastestClean.dohUrl, fastestClean.bootstrapIp)
                    val dohMs = System.currentTimeMillis() - dohStart

                    val (status, reason) = classifyDomainResult(sysRes.ips, cleanIps, sysRes.rcode)
                    onLog("[$domain] sys=${sysRes.ips.ifEmpty { listOf("-") }} | doh=${cleanIps.ifEmpty { listOf("-") }} => ${status.name}")

                    DomainDnsCheck(
                        domain = domain,
                        systemIps = sysRes.ips,
                        cleanDohIps = cleanIps,
                        systemLatencyMs = sysMs,
                        dohLatencyMs = dohMs,
                        status = status,
                        reason = reason
                    )
                }
            }.awaitAll()
        }

        val poisonedCount = checks.count { it.status == DnsHealthStatus.POISONED }
        val hijackedCount = checks.count { it.status == DnsHealthStatus.HIJACKED }
        val blockedCount = checks.count { it.status == DnsHealthStatus.BLOCKED }

        val overall = when {
            poisonedCount > 0 -> DnsHealthStatus.POISONED
            hijackedCount > 0 -> DnsHealthStatus.HIJACKED
            blockedCount >= 2 -> DnsHealthStatus.BLOCKED
            else -> DnsHealthStatus.CLEAN
        }

        DnsAuditReport(
            overallStatus = overall,
            activeSystemDns = systemDnsServers,
            checks = checks,
            benchmarks = benchmarks.sortedBy { if (it.reachable) it.latencyMs else Long.MAX_VALUE },
            recommendedPreset = fastestClean,
            poisonedCount = poisonedCount,
            hijackedCount = hijackedCount
        )
    }

    fun applyAutoFix(current: AppSettings, report: DnsAuditReport?): AppSettings {
        val best = report?.recommendedPreset ?: DnsPresets.ALL.first()
        val secondary = report?.benchmarks
            ?.filter { it.reachable && it.preset.id != best.id }
            ?.minByOrNull { it.latencyMs }
            ?.preset ?: DnsPresets.ALL.first { it.id != best.id }

        return current.copy(
            dnsGuardEnabled = true,
            dnsMode = DnsMode.DOH,
            primaryDnsUrl = best.dohUrl,
            secondaryDnsUrl = secondary.dohUrl,
            bootstrapDnsIp = best.bootstrapIp,
            fakeDnsEnabled = true,
            preResolveServerViaDoh = true,
            blockUdp53Leaks = true,
            preferIpv4 = true
        )
    }

    suspend fun resolveCleanServerIp(hostname: String, settings: AppSettings): String? = withContext(Dispatchers.IO) {
        if (hostname.isBlank() || XrayConfigBuilder.isIpAddress(hostname)) return@withContext hostname
        if (!settings.dnsGuardEnabled || !settings.preResolveServerViaDoh) return@withContext null

        val key = hostname.lowercase()
        val now = System.currentTimeMillis()
        cleanIpCache[key]?.let { cached ->
            if (cached.expiresAtMs > now && !isPoisonedIp(cached.ip)) {
                return@withContext cached.ip
            }
        }

        // Parallel race across primary DoH, fallback DoH resolvers, and DoT (TLS port 853)
        // Returns the very first clean non-poisoned IP and cancels slower probes immediately.
        val resolved = withTimeoutOrNull(4_500L) {
            coroutineScope {
                val winner = CompletableDeferred<String?>()
                val candidates = buildList {
                    add(Triple(settings.primaryDnsUrl, settings.bootstrapDnsIp, false))
                    add(Triple("https://8.8.8.8/dns-query", "8.8.8.8", false))
                    add(Triple("https://223.5.5.5/dns-query", "223.5.5.5", false))
                    add(Triple("https://9.9.9.9/dns-query", "9.9.9.9", false))
                    add(Triple("dns.google", "8.8.8.8", true))
                    add(Triple("cloudflare-dns.com", "1.1.1.1", true))
                }.distinctBy { "${it.first}:${it.third}" }

                val jobs = candidates.map { (target, bootstrap, isDot) ->
                    launch {
                        val ips = if (isDot) {
                            resolveViaDot(hostname, bootstrap, target)
                        } else {
                            resolveViaDoh(hostname, target, bootstrap)
                        }
                        val clean = ips.firstOrNull { !isPoisonedIp(it) }
                        if (clean != null) {
                            winner.complete(clean)
                        }
                    }
                }

                launch {
                    jobs.forEach { it.join() }
                    winner.complete(null)
                }

                val result = winner.await()
                coroutineContext.cancelChildren()
                result
            }
        }

        if (resolved != null) {
            cleanIpCache[key] = CachedIp(resolved, now + CACHE_TTL_MS)
        }
        resolved
    }

    private fun getPooledDohClient(host: String, bootstrapIp: String): OkHttpClient {
        val cacheKey = "${host.lowercase()}|$bootstrapIp"
        return dohClients.computeIfAbsent(cacheKey) {
            OkHttpClient.Builder()
                .connectTimeout(3, TimeUnit.SECONDS)
                .readTimeout(3, TimeUnit.SECONDS)
                .writeTimeout(3, TimeUnit.SECONDS)
                .connectionPool(ConnectionPool(4, 2, TimeUnit.MINUTES))
                .dns(object : Dns {
                    override fun lookup(hostname: String): List<InetAddress> {
                        if (hostname.equals(host, ignoreCase = true) && bootstrapIp.isNotBlank()) {
                            return listOf(InetAddress.getByName(bootstrapIp))
                        }
                        return Dns.SYSTEM.lookup(hostname)
                    }
                })
                .build()
        }
    }

    fun resolveViaDoh(domain: String, dohUrl: String, bootstrapIp: String): List<String> {
        return runCatching {
            val host = URI(dohUrl).host ?: return emptyList()
            val client = getPooledDohClient(host, bootstrapIp)

            val queryBytes = DnsWireCodec.buildQuery(domain, DnsWireCodec.TYPE_A)
            val req = Request.Builder()
                .url(dohUrl)
                .header("Accept", "application/dns-message")
                .post(queryBytes.toRequestBody(DNS_MESSAGE_MEDIA_TYPE))
                .build()

            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return emptyList()
                val body = resp.body?.bytes() ?: return emptyList()
                DnsWireCodec.parseResponse(body).ips
            }
        }.getOrDefault(emptyList())
    }

    /**
     * RFC-7858 DNS-over-TLS (port 853) fallback when DoH over 443 is throttled.
     */
    fun resolveViaDot(domain: String, serverIp: String, sniHost: String): List<String> {
        return runCatching {
            val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
            (factory.createSocket() as SSLSocket).use { socket ->
                val params = socket.sslParameters
                if (sniHost.isNotBlank()) {
                    params.serverNames = listOf(SNIHostName(sniHost))
                }
                socket.sslParameters = params
                socket.soTimeout = 3000
                socket.connect(InetSocketAddress(serverIp, 853), 3000)
                socket.startHandshake()

                val query = DnsWireCodec.buildQuery(domain, DnsWireCodec.TYPE_A)
                val out = DataOutputStream(socket.outputStream)
                out.writeShort(query.size)
                out.write(query)
                out.flush()

                val input = DataInputStream(socket.inputStream)
                val respLen = input.readUnsignedShort()
                if (respLen <= 0 || respLen > 4096) return emptyList()
                val respBytes = ByteArray(respLen)
                input.readFully(respBytes)
                DnsWireCodec.parseResponse(respBytes).ips
            }
        }.getOrDefault(emptyList())
    }

    private fun resolveViaSystemOrUdp(domain: String, dnsServerIp: String): DnsParsedResponse {
        // First try raw UDP-53 query to the active network DNS so we also capture exact RCODE & raw hijacks
        val udpRes = runCatching {
            DatagramSocket().use { socket ->
                socket.soTimeout = 2500
                val query = DnsWireCodec.buildQuery(domain, DnsWireCodec.TYPE_A)
                val serverAddr = InetAddress.getByName(dnsServerIp)
                socket.send(DatagramPacket(query, query.size, serverAddr, 53))
                val buf = ByteArray(1024)
                val packet = DatagramPacket(buf, buf.size)
                socket.receive(packet)
                DnsWireCodec.parseResponse(buf.copyOf(packet.length))
            }
        }.getOrNull()

        if (udpRes != null && (udpRes.ips.isNotEmpty() || udpRes.rcode == DnsWireCodec.RCODE_NXDOMAIN)) {
            return udpRes
        }

        // Fallback to Android system resolver
        val sysIps = runCatching {
            InetAddress.getAllByName(domain)
                .filterIsInstance<Inet4Address>()
                .mapNotNull { it.hostAddress }
        }.getOrDefault(emptyList())

        return DnsParsedResponse(
            rcode = if (sysIps.isNotEmpty()) DnsWireCodec.RCODE_NOERROR else -1,
            ips = sysIps
        )
    }

    fun getActiveSystemDns(context: Context): List<String> {
        return runCatching {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return emptyList()
            val network = cm.activeNetwork ?: return emptyList()
            val props = cm.getLinkProperties(network) ?: return emptyList()
            props.dnsServers.mapNotNull { it.hostAddress }
        }.getOrDefault(emptyList())
    }

    private fun prefix16(ip: String): String {
        val parts = ip.split('.')
        return if (parts.size == 4) "${parts[0]}.${parts[1]}" else ip
    }
}

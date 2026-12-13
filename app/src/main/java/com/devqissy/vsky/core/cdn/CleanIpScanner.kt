package com.devqissy.vsky.core.cdn

import com.devqissy.vsky.model.AppSettings
import com.devqissy.vsky.model.VpnProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetSocketAddress
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import kotlin.random.Random

data class CleanIpResult(
    val ip: String,
    val latencyMs: Long,
    val tlsVerified: Boolean
)

object CleanIpScanner {

    private data class Cidr(val network: Long, val mask: Long, val prefixLen: Int)

    // Official Cloudflare IPv4 edge CIDRs commonly used for CDN edge routing
    private val CLOUDFLARE_CIDRS = listOf(
        "104.16.0.0/13",
        "104.24.0.0/14",
        "172.64.0.0/13",
        "162.158.0.0/15",
        "188.114.96.0/22",
        "198.41.128.0/17",
        "141.101.64.0/18",
        "190.93.240.0/20",
        "197.234.240.0/22",
        "108.162.192.0/18"
    ).map { parseCidr(it) }

    // Subnets with historically high success rate on restricted mobile and broadband ISPs
    private val SCAN_SUBNETS = listOf(
        "104.16.0.0/16",
        "104.17.0.0/16",
        "104.18.0.0/16",
        "104.19.0.0/16",
        "104.21.0.0/16",
        "104.24.0.0/16",
        "104.26.0.0/16",
        "172.67.0.0/16",
        "162.159.192.0/24",
        "162.159.195.0/24",
        "188.114.96.0/24",
        "188.114.97.0/24",
        "188.114.98.0/24",
        "188.114.99.0/24"
    ).map { parseCidr(it) }

    fun isCloudflareIp(ip: String): Boolean {
        val value = ipv4ToLong(ip) ?: return false
        return CLOUDFLARE_CIDRS.any { cidr -> (value and cidr.mask) == cidr.network }
    }

    /**
     * Only injects a Clean IP when the target profile is a TLS CDN transport AND
     * its host or resolved IP actually belongs to Cloudflare edge space.
     * Direct VPS configs (Hetzner/DO/etc.) are never altered.
     */
    fun resolveEffectiveAddress(
        profile: VpnProfile,
        settings: AppSettings,
        dohResolvedIp: String?
    ): Pair<String, Boolean> {
        val cleanIp = settings.preferredCleanIp.trim()
        if (settings.useCleanIpForCdn && cleanIp.isNotBlank() && profile.isCdnCandidate()) {
            val isCf = isCloudflareIp(profile.address) ||
                (!dohResolvedIp.isNullOrBlank() && isCloudflareIp(dohResolvedIp))
            if (isCf) {
                return cleanIp to true
            }
        }
        val fallback = dohResolvedIp?.takeIf { it.isNotBlank() } ?: profile.address
        return fallback to false
    }

    suspend fun scanCleanIps(
        sampleCount: Int = 28,
        concurrency: Int = 10,
        onProgress: (Int, Int) -> Unit = { _, _ -> }
    ): List<CleanIpResult> = withContext(Dispatchers.IO) {
        val candidates = generateCandidates(sampleCount)
        val semaphore = Semaphore(concurrency)
        val lock = Any()
        var done = 0

        val results = coroutineScope {
            candidates.map { ip ->
                async {
                    semaphore.withPermit {
                        val res = probeCloudflareIp(ip)
                        val count = synchronized(lock) {
                            done += 1
                            done
                        }
                        onProgress(count, candidates.size)
                        res
                    }
                }
            }.awaitAll()
        }

        results.filterNotNull().sortedBy { it.latencyMs }
    }

    private fun probeCloudflareIp(ip: String, timeoutMs: Int = 2200): CleanIpResult? {
        return runCatching {
            val start = System.currentTimeMillis()
            val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
            (factory.createSocket() as SSLSocket).use { socket ->
                val params = socket.sslParameters
                params.serverNames = listOf(SNIHostName("cp.cloudflare.com"))
                socket.sslParameters = params
                socket.soTimeout = timeoutMs
                socket.connect(InetSocketAddress(ip, 443), timeoutMs)
                socket.startHandshake()

                val out = socket.outputStream
                out.write(
                    "HEAD /generate_204 HTTP/1.1\r\nHost: cp.cloudflare.com\r\nConnection: close\r\n\r\n"
                        .toByteArray(Charsets.US_ASCII)
                )
                out.flush()

                val reader = BufferedReader(InputStreamReader(socket.inputStream))
                val statusLine = reader.readLine().orEmpty()
                val elapsed = System.currentTimeMillis() - start

                if (statusLine.contains(" 204") || statusLine.contains(" 200") || statusLine.contains(" 301")) {
                    CleanIpResult(ip = ip, latencyMs = elapsed, tlsVerified = true)
                } else {
                    null
                }
            }
        }.getOrNull()
    }

    private fun generateCandidates(count: Int): List<String> {
        val ips = LinkedHashSet<String>()
        var attempts = 0
        while (ips.size < count && attempts < count * 5) {
            attempts++
            val cidr = SCAN_SUBNETS[Random.nextInt(SCAN_SUBNETS.size)]
            val hostBits = 32 - cidr.prefixLen
            val maxHost = (1L shl hostBits) - 2L
            if (maxHost <= 1L) continue
            val randomHost = Random.nextLong(1L, maxHost)
            val ipVal = cidr.network or randomHost
            ips.add(longToIpv4(ipVal))
        }
        return ips.toList()
    }

    private fun parseCidr(cidr: String): Cidr {
        val parts = cidr.split('/')
        val ip = ipv4ToLong(parts[0]) ?: 0L
        val prefix = parts[1].toInt()
        val mask = if (prefix == 0) 0L else (-1L shl (32 - prefix)) and 0xFFFFFFFFL
        return Cidr(ip and mask, mask, prefix)
    }

    internal fun ipv4ToLong(ip: String): Long? {
        val parts = ip.trim().split('.')
        if (parts.size != 4) return null
        var acc = 0L
        for (p in parts) {
            val n = p.toIntOrNull() ?: return null
            if (n !in 0..255) return null
            acc = (acc shl 8) or n.toLong()
        }
        return acc
    }

    private fun longToIpv4(v: Long): String =
        "${(v ushr 24) and 0xFF}.${(v ushr 16) and 0xFF}.${(v ushr 8) and 0xFF}.${v and 0xFF}"
}

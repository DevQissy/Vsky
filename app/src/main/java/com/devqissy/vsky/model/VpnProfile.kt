package com.devqissy.vsky.model

import java.util.UUID

enum class Protocol(val label: String, val scheme: String) {
    VLESS("VLESS", "vless"),
    VMESS("VMess", "vmess"),
    TROJAN("Trojan", "trojan"),
    SHADOWSOCKS("Shadowsocks", "ss"),
    HYSTERIA2("Hysteria2", "hysteria2"),
    WIREGUARD("WireGuard", "wireguard"),
    SOCKS("SOCKS5", "socks"),
    HTTP("HTTP", "http"),
    CUSTOM_JSON("JSON", "json")
}

data class VpnProfile(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "Unnamed",
    val protocol: Protocol = Protocol.VLESS,
    val address: String = "",
    val port: Int = 443,
    val subscriptionId: String? = null,
    val uuid: String = "",
    val password: String = "",
    val username: String = "",
    val encryption: String = "none",
    val alterId: Int = 0,
    val flow: String = "",
    val network: String = "tcp",
    val headerType: String = "none",
    val host: String = "",
    val path: String = "",
    val serviceName: String = "",
    val mode: String = "",
    val security: String = "none",
    val sni: String = "",
    val fingerprint: String = "chrome",
    val alpn: String = "",
    val allowInsecure: Boolean = false,
    val publicKey: String = "",
    val shortId: String = "",
    val spiderX: String = "",
    val wgPrivateKey: String = "",
    val wgPublicKey: String = "",
    val wgPresharedKey: String = "",
    val wgLocalAddress: String = "172.16.0.2/32",
    val wgReserved: String = "",
    val wgMtu: Int = 1420,
    val hy2Obfs: String = "",
    val hy2ObfsPassword: String = "",
    val hy2UpMbps: Int = 50,
    val hy2DownMbps: Int = 100,
    val rawJson: String = "",
    val rawUri: String = "",
    val pingMs: Long = PING_UNTESTED,
    val tcpPingMs: Long = PING_UNTESTED,
    val jitterMs: Long = PING_UNTESTED,
    val qualityScore: Int = -1,
    val detectedFragmentPreset: String = "",
    val failCount: Int = 0,
    val cooldownUntilMs: Long = 0L,
    val lastTestedAt: Long = 0L,
    val addedAt: Long = System.currentTimeMillis()
) {
    val isReachable: Boolean get() = pingMs >= 0L

    val isFreePool: Boolean get() = subscriptionId == FREE_POOL_ID

    fun isInCooldown(nowMs: Long = System.currentTimeMillis()): Boolean =
        cooldownUntilMs > nowMs

    fun isCdnCandidate(): Boolean =
        protocol in setOf(Protocol.VLESS, Protocol.VMESS, Protocol.TROJAN) &&
            network.lowercase() in setOf("ws", "grpc", "httpupgrade", "xhttp", "splithttp") &&
            security.equals("tls", ignoreCase = true) &&
            (sni.isNotBlank() || host.isNotBlank())

    fun fingerprintKey(): String = when (protocol) {
        Protocol.CUSTOM_JSON -> "json:${rawJson.hashCode()}"
        else -> "${protocol.name}:$address:$port:$uuid:$password:$network:$security:$path:$sni:$publicKey"
    }

    companion object {
        const val FREE_POOL_ID = "__vsky_free_pool__"
        const val PING_UNTESTED = -1L
        const val PING_FAILED = -2L
        const val PING_TESTING = -3L
    }
}

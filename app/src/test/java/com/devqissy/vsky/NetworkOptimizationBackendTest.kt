package com.devqissy.vsky

import com.devqissy.vsky.core.cdn.CleanIpScanner
import com.devqissy.vsky.core.ping.RealPingEngine
import com.devqissy.vsky.core.protocol.XrayConfigBuilder
import com.devqissy.vsky.core.switcher.SmartConfigEngine
import com.devqissy.vsky.model.AppSettings
import com.devqissy.vsky.model.DpiBypassMode
import com.devqissy.vsky.model.Protocol
import com.devqissy.vsky.model.VpnProfile
import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkOptimizationBackendTest {

    @Test
    fun detectsCloudflareCidrsAndInjectsCleanIpOnlyForCdnProfiles() {
        assertTrue(CleanIpScanner.isCloudflareIp("104.21.45.10"))
        assertTrue(CleanIpScanner.isCloudflareIp("172.67.140.22"))
        assertTrue(CleanIpScanner.isCloudflareIp("188.114.97.3"))
        assertFalse(CleanIpScanner.isCloudflareIp("95.216.10.20")) // Hetzner VPS
        assertFalse(CleanIpScanner.isCloudflareIp("8.8.8.8"))

        val settings = AppSettings(useCleanIpForCdn = true, preferredCleanIp = "104.18.12.34")

        val cfProfile = VpnProfile(
            protocol = Protocol.VLESS,
            address = "cf.example.com",
            network = "ws",
            security = "tls",
            sni = "cf.example.com"
        )
        val (cfAddr, cfInjected) = CleanIpScanner.resolveEffectiveAddress(cfProfile, settings, "104.21.55.1")
        assertEquals("104.18.12.34", cfAddr)
        assertTrue(cfInjected)

        val directVps = VpnProfile(
            protocol = Protocol.VLESS,
            address = "95.216.10.20",
            network = "ws",
            security = "tls",
            sni = "vps.example.com"
        )
        val (vpsAddr, vpsInjected) = CleanIpScanner.resolveEffectiveAddress(directVps, settings, "95.216.10.20")
        assertEquals("95.216.10.20", vpsAddr)
        assertFalse(vpsInjected)
    }

    @Test
    fun buildsOptimizedXrayConfigWithQuicBlockSplitDnsAndWireGuardNoise() {
        val wgProfile = VpnProfile(
            name = "WG-Node",
            protocol = Protocol.WIREGUARD,
            address = "162.159.192.1",
            port = 2408,
            wgPrivateKey = "priv",
            wgPublicKey = "pub"
        )
        val settings = AppSettings(
            networkOptimizeEnabled = true,
            blockQuicUdp443 = true,
            udpNoiseEnabled = true,
            bypassDomestic = true,
            tunMtu = 1280
        )

        val root = JsonParser.parseString(XrayConfigBuilder.build(wgProfile, settings)).asJsonObject

        // TUN MTU 1280
        val tunInbound = root.getAsJsonArray("inbounds")[0].asJsonObject
        assertEquals("tun", tunInbound.get("protocol").asString)
        assertEquals(1280, tunInbound.getAsJsonObject("settings").get("mtu").asInt)

        // Routing: AsIs + QUIC UDP-443 block + dns-module -> proxy
        val routing = root.getAsJsonObject("routing")
        assertEquals("AsIs", routing.get("domainStrategy").asString)
        val rules = routing.getAsJsonArray("rules").map { it.asJsonObject }
        assertTrue(rules.any {
            it.has("network") && it.get("network").asString == "udp" &&
                it.has("port") && it.get("port").asInt == 443 &&
                it.get("outboundTag").asString == "block"
        })
        assertTrue(rules.any {
            it.has("inboundTag") && it.getAsJsonArray("inboundTag")[0].asString == "dns-module" &&
                it.get("outboundTag").asString == "proxy"
        })

        // WireGuard UDP Noise outbound
        val outbounds = root.getAsJsonArray("outbounds").map { it.asJsonObject }
        val wgOut = outbounds[0]
        assertEquals("udp-noise", wgOut.getAsJsonObject("streamSettings").getAsJsonObject("sockopt").get("dialerProxy").asString)
        assertTrue(outbounds.any { it.get("tag").asString == "udp-noise" && it.getAsJsonObject("settings").has("noises") })
    }

    @Test
    fun ranksCandidatesByQualityScoreAndAppliesCircuitBreakerCooldown() {
        val now = 1_000_000L
        val fastReality = VpnProfile(
            id = "p1",
            protocol = Protocol.VLESS,
            security = "reality",
            pingMs = 190,
            jitterMs = 15,
            qualityScore = RealPingEngine.computeQualityScore(
                VpnProfile(protocol = Protocol.VLESS, security = "reality"),
                190,
                15
            )
        )
        val spikyTcp = VpnProfile(
            id = "p2",
            protocol = Protocol.VMESS,
            security = "tls",
            pingMs = 180,
            jitterMs = 450,
            qualityScore = RealPingEngine.computeQualityScore(
                VpnProfile(protocol = Protocol.VMESS, security = "tls"),
                180,
                450
            )
        )
        val cooledDown = VpnProfile(
            id = "p3",
            protocol = Protocol.VLESS,
            pingMs = 120,
            qualityScore = 95,
            failCount = 2,
            cooldownUntilMs = now + SmartConfigEngine.nextCooldownDurationMs(2)
        )

        assertTrue(fastReality.qualityScore > spikyTcp.qualityScore)

        val ranked = SmartConfigEngine.rankCandidates(
            profiles = listOf(spikyTcp, cooledDown, fastReality),
            nowMs = now
        )
        assertEquals(listOf("p1", "p2"), ranked.map { it.id })
    }

    @Test
    fun resolvesAutoFragmentFromCachedProfilePreset() {
        val cached = VpnProfile(
            protocol = Protocol.VLESS,
            security = "tls",
            detectedFragmentPreset = DpiBypassMode.BALANCED.name
        )
        val settings = AppSettings(dpiBypassMode = DpiBypassMode.AUTO)
        assertEquals(DpiBypassMode.BALANCED, XrayConfigBuilder.resolveEffectiveFragmentMode(cached, settings))
    }
}

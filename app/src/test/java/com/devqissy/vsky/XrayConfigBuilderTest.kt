package com.devqissy.vsky

import com.devqissy.vsky.core.protocol.XrayConfigBuilder
import com.devqissy.vsky.model.AppSettings
import com.devqissy.vsky.model.DnsMode
import com.devqissy.vsky.model.Protocol
import com.devqissy.vsky.model.VpnProfile
import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class XrayConfigBuilderTest {

    @Test
    fun buildsConfigWithDnsGuardFakeDnsFragmentAndCleanIp() {
        val profile = VpnProfile(
            name = "Test VLESS",
            protocol = Protocol.VLESS,
            address = "vpn.example.com",
            port = 443,
            uuid = "11111111-2222-3333-4444-555555555555",
            network = "ws",
            path = "/vsky",
            host = "vpn.example.com",
            security = "tls",
            sni = "vpn.example.com"
        )
        val settings = AppSettings(
            dnsGuardEnabled = true,
            dnsMode = DnsMode.DOH,
            primaryDnsUrl = "https://1.1.1.1/dns-query",
            fakeDnsEnabled = true,
            blockUdp53Leaks = true,
            dpiBypassMode = com.devqissy.vsky.model.DpiBypassMode.AGGRESSIVE,
            fragmentEnabled = true,
            fragmentLength = "10-20",
            fragmentInterval = "10-20"
        )

        val jsonStr = XrayConfigBuilder.build(
            profile = profile,
            settings = settings,
            resolvedServerIp = "104.21.10.5",
            forPingOnly = false
        )

        val root = JsonParser.parseString(jsonStr).asJsonObject
        assertTrue(root.has("fakedns"))
        assertEquals("104.21.10.5", root.getAsJsonObject("dns").getAsJsonObject("hosts").get("vpn.example.com").asString)

        val outbounds = root.getAsJsonArray("outbounds")
        val proxy = outbounds[0].asJsonObject
        assertEquals("vless", proxy.get("protocol").asString)
        assertEquals(
            "fragment",
            proxy.getAsJsonObject("streamSettings").getAsJsonObject("sockopt").get("dialerProxy").asString
        )

        val rules = root.getAsJsonObject("routing").getAsJsonArray("rules")
        assertTrue(rules.any { it.asJsonObject.get("outboundTag").asString == "dns-out" })
    }

    @Test
    fun hotspotSharingDefaultsToLocalhostAndBindsAllInterfacesWhenEnabled() {
        val profile = VpnProfile(
            name = "Test Node",
            protocol = Protocol.VLESS,
            address = "1.2.3.4",
            port = 443,
            uuid = "11111111-2222-3333-4444-555555555555"
        )

        val defaultSettings = AppSettings()
        assertEquals(false, defaultSettings.hotspotShareEnabled)

        val defaultRoot = JsonParser.parseString(XrayConfigBuilder.build(profile, defaultSettings)).asJsonObject
        val defaultInbounds = defaultRoot.getAsJsonArray("inbounds").map { it.asJsonObject }
        assertEquals("127.0.0.1", defaultInbounds.first { it.get("tag").asString == "socks-in" }.get("listen").asString)
        assertEquals("127.0.0.1", defaultInbounds.first { it.get("tag").asString == "http-in" }.get("listen").asString)

        val hotspotSettings = AppSettings(hotspotShareEnabled = true)
        val hotspotRoot = JsonParser.parseString(XrayConfigBuilder.build(profile, hotspotSettings)).asJsonObject
        val hotspotInbounds = hotspotRoot.getAsJsonArray("inbounds").map { it.asJsonObject }
        val socks = hotspotInbounds.first { it.get("tag").asString == "socks-in" }
        val http = hotspotInbounds.first { it.get("tag").asString == "http-in" }
        assertEquals("0.0.0.0", socks.get("listen").asString)
        assertEquals(10808, socks.get("port").asInt)
        assertEquals("0.0.0.0", http.get("listen").asString)
        assertEquals(10809, http.get("port").asInt)
    }

    @Test
    fun skipsFragmentForPlaintextAndAutoRealityAndInjectsTunIntoCustomJson() {
        val plain = VpnProfile(
            protocol = Protocol.VLESS,
            address = "1.2.3.4",
            port = 80,
            uuid = "11111111-2222-3333-4444-555555555555",
            security = "none"
        )
        val aggressive = AppSettings(dpiBypassMode = com.devqissy.vsky.model.DpiBypassMode.AGGRESSIVE)
        assertEquals(
            com.devqissy.vsky.model.DpiBypassMode.OFF,
            XrayConfigBuilder.resolveEffectiveFragmentMode(plain, aggressive)
        )

        val reality = VpnProfile(
            protocol = Protocol.VLESS,
            address = "1.2.3.4",
            port = 443,
            uuid = "11111111-2222-3333-4444-555555555555",
            security = "reality",
            detectedFragmentPreset = com.devqissy.vsky.model.DpiBypassMode.BALANCED.name
        )
        assertEquals(
            com.devqissy.vsky.model.DpiBypassMode.OFF,
            XrayConfigBuilder.resolveEffectiveFragmentMode(reality, AppSettings(dpiBypassMode = com.devqissy.vsky.model.DpiBypassMode.AUTO))
        )

        val customJson = VpnProfile(
            protocol = Protocol.CUSTOM_JSON,
            rawJson = """{"inbounds":[],"outbounds":[{"protocol":"freedom","tag":"proxy"}]}"""
        )
        val builtCustom = JsonParser.parseString(XrayConfigBuilder.build(customJson, AppSettings())).asJsonObject
        val inbounds = builtCustom.getAsJsonArray("inbounds").map { it.asJsonObject }
        assertTrue(inbounds.any { it.get("protocol").asString == "tun" })

        val wsSniOnly = VpnProfile(
            protocol = Protocol.VLESS,
            address = "104.16.1.1",
            port = 443,
            uuid = "11111111-2222-3333-4444-555555555555",
            network = "ws",
            security = "tls",
            sni = "cdn.example.com"
        )
        val wsRoot = JsonParser.parseString(XrayConfigBuilder.build(wsSniOnly, AppSettings())).asJsonObject
        val wsProxy = wsRoot.getAsJsonArray("outbounds")[0].asJsonObject
        assertEquals(
            "cdn.example.com",
            wsProxy.getAsJsonObject("streamSettings")
                .getAsJsonObject("wsSettings")
                .getAsJsonObject("headers")
                .get("Host").asString
        )
    }
}

package com.devqissy.vsky

import com.devqissy.vsky.core.protocol.ConfigParser
import com.devqissy.vsky.model.Protocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class ConfigParserTest {

    @Test
    fun parsesVlessReality() {
        val uri = "vless://11111111-2222-3333-4444-555555555555@example.com:443" +
            "?encryption=none&flow=xtls-rprx-vision&security=reality&sni=www.google.com" +
            "&fp=chrome&pbk=TEST_PBK&sid=ab12&type=tcp#Germany-Reality"
        val profile = ConfigParser.parseSingle(uri)
        assertNotNull(profile)
        assertEquals(Protocol.VLESS, profile!!.protocol)
        assertEquals("example.com", profile.address)
        assertEquals(443, profile.port)
        assertEquals("reality", profile.security)
        assertEquals("TEST_PBK", profile.publicKey)
        assertEquals("ab12", profile.shortId)
        assertEquals("xtls-rprx-vision", profile.flow)
        assertEquals("Germany-Reality", profile.name)
    }

    @Test
    fun parsesVmessBase64() {
        val json = """{"v":"2","ps":"NL-WS","add":"nl.example.org","port":"443","id":"aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee","aid":"0","net":"ws","type":"none","host":"cdn.example.org","path":"/ws","tls":"tls","sni":"cdn.example.org"}"""
        val b64 = Base64.getEncoder().encodeToString(json.toByteArray(Charsets.UTF_8))
        val profile = ConfigParser.parseSingle("vmess://$b64")
        assertNotNull(profile)
        assertEquals(Protocol.VMESS, profile!!.protocol)
        assertEquals("NL-WS", profile.name)
        assertEquals("ws", profile.network)
        assertEquals("tls", profile.security)
        assertEquals("/ws", profile.path)
    }

    @Test
    fun parsesTrojanAndShadowsocksAndHysteria2AndWireGuard() {
        val trojan = ConfigParser.parseSingle("trojan://secretpass@tr.example.com:443?type=grpc&serviceName=mygrpc&sni=tr.example.com#Trojan-1")
        assertNotNull(trojan)
        assertEquals(Protocol.TROJAN, trojan!!.protocol)
        assertEquals("grpc", trojan.network)
        assertEquals("mygrpc", trojan.serviceName)

        val cred = Base64.getUrlEncoder().withoutPadding().encodeToString("aes-256-gcm:myPass".toByteArray())
        val ss = ConfigParser.parseSingle("ss://$cred@ss.example.com:8388#SS-Node")
        assertNotNull(ss)
        assertEquals(Protocol.SHADOWSOCKS, ss!!.protocol)
        assertEquals("aes-256-gcm", ss.encryption)
        assertEquals("myPass", ss.password)

        val hy2 = ConfigParser.parseSingle("hysteria2://hy2pass@hy.example.com:8443?sni=hy.example.com&insecure=1#Hy2-Fast")
        assertNotNull(hy2)
        assertEquals(Protocol.HYSTERIA2, hy2!!.protocol)
        assertEquals("hy2pass", hy2.password)
        assertTrue(hy2.allowInsecure)

        val wg = ConfigParser.parseSingle("wireguard://privKey123@162.159.192.1:2408?publickey=pubKey456&address=172.16.0.2/32&mtu=1280#WARP")
        assertNotNull(wg)
        assertEquals(Protocol.WIREGUARD, wg!!.protocol)
        assertEquals("privKey123", wg.wgPrivateKey)
        assertEquals("pubKey456", wg.wgPublicKey)
        assertEquals(1280, wg.wgMtu)
    }

    @Test
    fun parsesBase64SubscriptionBatch() {
        val raw = """
            vless://11111111-2222-3333-4444-555555555555@a.example.com:443?security=tls#One
            trojan://pass123@b.example.com:443#Two
            socks://user:pass@c.example.com:1080#Three
        """.trimIndent()
        val encoded = Base64.getEncoder().encodeToString(raw.toByteArray(Charsets.UTF_8))
        val profiles = ConfigParser.parseBatch(encoded)
        assertEquals(3, profiles.size)
        assertEquals(Protocol.VLESS, profiles[0].protocol)
        assertEquals(Protocol.TROJAN, profiles[1].protocol)
        assertEquals(Protocol.SOCKS, profiles[2].protocol)
    }

    @Test
    fun parsesUrisWithSpecialCharactersInRemarksAndQuery() {
        val vless = ConfigParser.parseSingle(
            "vless://11111111-2222-3333-4444-555555555555@node.example.com:443" +
                "?security=tls&type=ws&peer=cdn.example.com&path=/ws?ed=2048#🇩🇪 [VIP] Fast | 100% {DE}"
        )
        assertNotNull(vless)
        assertEquals("cdn.example.com", vless!!.sni)
        assertEquals("🇩🇪 [VIP] Fast | 100% {DE}", vless.name)

        val trojan = ConfigParser.parseSingle(
            "trojan://pass123@tr.example.com:443?type=tcp#🔥 Node [A] | Fast"
        )
        assertNotNull(trojan)
        assertEquals("🔥 Node [A] | Fast", trojan!!.name)
    }
}

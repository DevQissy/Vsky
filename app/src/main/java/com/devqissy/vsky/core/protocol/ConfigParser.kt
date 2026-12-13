package com.devqissy.vsky.core.protocol

import com.devqissy.vsky.model.Protocol
import com.devqissy.vsky.model.VpnProfile
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.Base64

object ConfigParser {
    private val gson = Gson()

    fun parseBatch(rawInput: String, subscriptionId: String? = null): List<VpnProfile> {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return emptyList()

        if (trimmed.startsWith("{") && trimmed.endsWith("}")) {
            parseRawJson(trimmed, subscriptionId)?.let { return listOf(it) }
        }

        val lines = extractLines(trimmed)
        val result = mutableListOf<VpnProfile>()
        for (line in lines) {
            val cleaned = line.trim()
            if (cleaned.isEmpty() || cleaned.startsWith("#")) continue
            parseSingle(cleaned, subscriptionId)?.let { result.add(it) }
        }
        return result
    }

    fun parseSingle(uri: String, subscriptionId: String? = null): VpnProfile? {
        val trimmed = uri.trim()
        if (trimmed.isEmpty()) return null
        if (trimmed.startsWith("{") && trimmed.endsWith("}")) {
            return parseRawJson(trimmed, subscriptionId)
        }
        val scheme = trimmed.substringBefore("://", "").lowercase()
        return runCatching {
            when (scheme) {
                "vless" -> parseVless(trimmed, subscriptionId)
                "vmess" -> parseVmess(trimmed, subscriptionId)
                "trojan" -> parseTrojan(trimmed, subscriptionId)
                "ss" -> parseShadowsocks(trimmed, subscriptionId)
                "hysteria2", "hy2" -> parseHysteria2(trimmed, subscriptionId)
                "wireguard", "wg" -> parseWireGuard(trimmed, subscriptionId)
                "socks", "socks5" -> parseSocks(trimmed, subscriptionId)
                "http", "https" -> parseHttpProxy(trimmed, subscriptionId)
                else -> null
            }
        }.getOrNull()
    }

    private fun extractLines(text: String): List<String> {
        val hasKnownScheme = listOf(
            "vless://", "vmess://", "trojan://", "ss://",
            "hysteria2://", "hy2://", "wireguard://", "wg://", "socks://", "socks5://"
        ).any { text.contains(it, ignoreCase = true) }

        if (hasKnownScheme) {
            return text.lines()
        }

        val decoded = decodeBase64Flexible(text)
        return if (decoded != null && decoded != text) {
            decoded.lines()
        } else {
            text.lines()
        }
    }

    private fun parseVless(raw: String, subscriptionId: String?): VpnProfile? {
        val (base, rawFrag) = splitFragment(raw)
        val uri = URI(sanitizeUri(base))
        val host = uri.host?.trim('[', ']') ?: return null
        val port = if (uri.port > 0) uri.port else 443
        val uuid = decodeUrl(uri.rawUserInfo ?: return null)
        val params = parseQuery(uri.rawQuery)
        val remark = decodeUrl(rawFrag).ifBlank { "$host:$port" }

        return VpnProfile(
            name = remark,
            protocol = Protocol.VLESS,
            address = host,
            port = port,
            subscriptionId = subscriptionId,
            uuid = uuid,
            encryption = params["encryption"].orEmpty().ifBlank { "none" },
            flow = params["flow"].orEmpty(),
            network = params["type"].orEmpty().ifBlank { "tcp" }.lowercase(),
            headerType = params["headerType"].orEmpty().ifBlank { "none" },
            host = params["host"].orEmpty(),
            path = params["path"].orEmpty(),
            serviceName = params["serviceName"].orEmpty(),
            mode = params["mode"].orEmpty(),
            security = params["security"].orEmpty().ifBlank { "none" }.lowercase(),
            sni = params["sni"].orEmpty().ifBlank { params["peer"].orEmpty() }.ifBlank { params["host"].orEmpty() },
            fingerprint = params["fp"].orEmpty().ifBlank { "chrome" },
            alpn = params["alpn"].orEmpty(),
            allowInsecure = params["allowInsecure"] == "1" || params["insecure"] == "1" || params["allowInsecure"] == "true",
            publicKey = params["pbk"].orEmpty(),
            shortId = params["sid"].orEmpty(),
            spiderX = params["spx"].orEmpty(),
            rawUri = raw
        )
    }

    private fun parseVmess(raw: String, subscriptionId: String?): VpnProfile? {
        val payload = raw.substringAfter("://").trim()
        val decoded = decodeBase64Flexible(payload)
        if (decoded != null && decoded.trim().startsWith("{")) {
            val obj = JsonParser.parseString(decoded).asJsonObject
            val address = obj.str("add")
            val port = obj.str("port").toIntOrNull() ?: return null
            if (address.isBlank()) return null
            val tls = obj.str("tls").lowercase()
            val security = when (tls) {
                "tls", "1", "true" -> "tls"
                "reality" -> "reality"
                else -> "none"
            }
            val remark = obj.str("ps").ifBlank { "$address:$port" }

            return VpnProfile(
                name = remark,
                protocol = Protocol.VMESS,
                address = address,
                port = port,
                subscriptionId = subscriptionId,
                uuid = obj.str("id"),
                alterId = obj.str("aid").toIntOrNull() ?: 0,
                encryption = obj.str("scy").ifBlank { "auto" },
                network = obj.str("net").ifBlank { "tcp" }.lowercase(),
                headerType = obj.str("type").ifBlank { "none" },
                host = obj.str("host"),
                path = obj.str("path"),
                serviceName = if (obj.str("net").equals("grpc", true)) obj.str("path") else "",
                security = security,
                sni = obj.str("sni").ifBlank { obj.str("host") },
                fingerprint = obj.str("fp").ifBlank { "chrome" },
                alpn = obj.str("alpn"),
                allowInsecure = obj.str("allowInsecure") == "1" || obj.str("insecure") == "1",
                rawUri = raw
            )
        }

        // AEAD / URI-style vmess://uuid@host:port?...#remark
        val (base, rawFrag) = splitFragment(raw)
        val uri = URI(sanitizeUri(base))
        val host = uri.host?.trim('[', ']') ?: return null
        val port = if (uri.port > 0) uri.port else 443
        val uuid = decodeUrl(uri.rawUserInfo ?: return null)
        val params = parseQuery(uri.rawQuery)
        val remark = decodeUrl(rawFrag).ifBlank { "$host:$port" }

        return VpnProfile(
            name = remark,
            protocol = Protocol.VMESS,
            address = host,
            port = port,
            subscriptionId = subscriptionId,
            uuid = uuid,
            encryption = params["encryption"].orEmpty().ifBlank { "auto" },
            network = params["type"].orEmpty().ifBlank { "tcp" }.lowercase(),
            host = params["host"].orEmpty(),
            path = params["path"].orEmpty(),
            serviceName = params["serviceName"].orEmpty(),
            security = params["security"].orEmpty().ifBlank { "none" }.lowercase(),
            sni = params["sni"].orEmpty().ifBlank { params["host"].orEmpty() },
            fingerprint = params["fp"].orEmpty().ifBlank { "chrome" },
            alpn = params["alpn"].orEmpty(),
            allowInsecure = params["allowInsecure"] == "1" || params["insecure"] == "1" || params["allowInsecure"] == "true",
            rawUri = raw
        )
    }

    private fun parseTrojan(raw: String, subscriptionId: String?): VpnProfile? {
        val (base, rawFrag) = splitFragment(raw)
        val uri = URI(sanitizeUri(base))
        val host = uri.host?.trim('[', ']') ?: return null
        val port = if (uri.port > 0) uri.port else 443
        val password = decodeUrl(uri.rawUserInfo ?: return null)
        val params = parseQuery(uri.rawQuery)
        val remark = decodeUrl(rawFrag).ifBlank { "$host:$port" }

        return VpnProfile(
            name = remark,
            protocol = Protocol.TROJAN,
            address = host,
            port = port,
            subscriptionId = subscriptionId,
            password = password,
            network = params["type"].orEmpty().ifBlank { "tcp" }.lowercase(),
            headerType = params["headerType"].orEmpty().ifBlank { "none" },
            host = params["host"].orEmpty(),
            path = params["path"].orEmpty(),
            serviceName = params["serviceName"].orEmpty(),
            mode = params["mode"].orEmpty(),
            security = params["security"].orEmpty().ifBlank { "tls" }.lowercase(),
            sni = params["sni"].orEmpty().ifBlank { params["peer"].orEmpty() }.ifBlank { host },
            fingerprint = params["fp"].orEmpty().ifBlank { "chrome" },
            alpn = params["alpn"].orEmpty(),
            allowInsecure = params["allowInsecure"] == "1" || params["insecure"] == "1",
            publicKey = params["pbk"].orEmpty(),
            shortId = params["sid"].orEmpty(),
            spiderX = params["spx"].orEmpty(),
            rawUri = raw
        )
    }

    private fun parseShadowsocks(raw: String, subscriptionId: String?): VpnProfile? {
        val withoutScheme = raw.substringAfter("://")
        val remark = if ('#' in withoutScheme) decodeUrl(withoutScheme.substringAfterLast('#')) else ""
        val mainPart = withoutScheme.substringBefore('#').substringBefore('?')

        val (method, password, host, port) = if ('@' in mainPart) {
            val userPart = mainPart.substringBefore('@')
            val hostPort = mainPart.substringAfter('@')
            val decodedUser = if (':' in userPart) decodeUrl(userPart) else (decodeBase64Flexible(userPart) ?: userPart)
            val m = decodedUser.substringBefore(':')
            val p = decodedUser.substringAfter(':', "")
            val (h, pt) = splitHostPort(hostPort, 8388)
            Quad(m, p, h, pt)
        } else {
            val decoded = decodeBase64Flexible(mainPart) ?: return null
            val userPart = decoded.substringBefore('@')
            val hostPort = decoded.substringAfter('@', "")
            if (hostPort.isBlank()) return null
            val m = userPart.substringBefore(':')
            val p = userPart.substringAfter(':', "")
            val (h, pt) = splitHostPort(hostPort, 8388)
            Quad(m, p, h, pt)
        }

        if (host.isBlank() || method.isBlank()) return null
        return VpnProfile(
            name = remark.ifBlank { "$host:$port" },
            protocol = Protocol.SHADOWSOCKS,
            address = host,
            port = port,
            subscriptionId = subscriptionId,
            encryption = method,
            password = password,
            rawUri = raw
        )
    }

    private fun parseHysteria2(raw: String, subscriptionId: String?): VpnProfile? {
        val (base, rawFrag) = splitFragment(raw)
        val uri = URI(sanitizeUri(base))
        val host = uri.host?.trim('[', ']') ?: return null
        val port = if (uri.port > 0) uri.port else 443
        val password = decodeUrl(uri.rawUserInfo ?: "")
        val params = parseQuery(uri.rawQuery)
        val remark = decodeUrl(rawFrag).ifBlank { "$host:$port" }

        return VpnProfile(
            name = remark,
            protocol = Protocol.HYSTERIA2,
            address = host,
            port = port,
            subscriptionId = subscriptionId,
            password = password,
            security = "tls",
            sni = params["sni"].orEmpty().ifBlank { host },
            alpn = params["alpn"].orEmpty().ifBlank { "h3" },
            allowInsecure = params["insecure"] == "1" || params["allowInsecure"] == "1",
            hy2Obfs = params["obfs"].orEmpty(),
            hy2ObfsPassword = params["obfs-password"].orEmpty(),
            hy2UpMbps = params["upmbps"]?.toIntOrNull() ?: 50,
            hy2DownMbps = params["downmbps"]?.toIntOrNull() ?: 100,
            rawUri = raw
        )
    }

    private fun parseWireGuard(raw: String, subscriptionId: String?): VpnProfile? {
        val (base, rawFrag) = splitFragment(raw)
        val uri = URI(sanitizeUri(base))
        val host = uri.host?.trim('[', ']') ?: return null
        val port = if (uri.port > 0) uri.port else 51820
        val privateKey = decodeUrl(uri.rawUserInfo ?: return null)
        val params = parseQuery(uri.rawQuery)
        val remark = decodeUrl(rawFrag).ifBlank { "$host:$port" }

        return VpnProfile(
            name = remark,
            protocol = Protocol.WIREGUARD,
            address = host,
            port = port,
            subscriptionId = subscriptionId,
            wgPrivateKey = privateKey,
            wgPublicKey = params["publickey"].orEmpty().ifBlank { params["pbk"].orEmpty() },
            wgPresharedKey = params["presharedkey"].orEmpty(),
            wgLocalAddress = params["address"].orEmpty().ifBlank { "172.16.0.2/32" },
            wgReserved = params["reserved"].orEmpty(),
            wgMtu = params["mtu"]?.toIntOrNull() ?: 1420,
            rawUri = raw
        )
    }

    private fun parseSocks(raw: String, subscriptionId: String?): VpnProfile? {
        val (base, rawFrag) = splitFragment(raw)
        val uri = URI(sanitizeUri(base))
        val host = uri.host?.trim('[', ']') ?: return null
        val port = if (uri.port > 0) uri.port else 1080
        val userInfo = uri.rawUserInfo?.let {
            if (':' in it) decodeUrl(it) else (decodeBase64Flexible(it) ?: decodeUrl(it))
        }.orEmpty()
        val username = userInfo.substringBefore(':', "")
        val password = if (':' in userInfo) userInfo.substringAfter(':') else ""
        val remark = decodeUrl(rawFrag).ifBlank { "$host:$port" }

        return VpnProfile(
            name = remark,
            protocol = Protocol.SOCKS,
            address = host,
            port = port,
            subscriptionId = subscriptionId,
            username = username,
            password = password,
            rawUri = raw
        )
    }

    private fun parseHttpProxy(raw: String, subscriptionId: String?): VpnProfile? {
        val (base, rawFrag) = splitFragment(raw)
        val uri = URI(sanitizeUri(base))
        val host = uri.host?.trim('[', ']') ?: return null
        val port = if (uri.port > 0) uri.port else if (uri.scheme == "https") 443 else 8080
        val userInfo = uri.rawUserInfo?.let { decodeUrl(it) }.orEmpty()
        val username = userInfo.substringBefore(':', "")
        val password = if (':' in userInfo) userInfo.substringAfter(':') else ""
        val remark = decodeUrl(rawFrag).ifBlank { "$host:$port" }

        return VpnProfile(
            name = remark,
            protocol = Protocol.HTTP,
            address = host,
            port = port,
            subscriptionId = subscriptionId,
            username = username,
            password = password,
            security = if (uri.scheme == "https") "tls" else "none",
            rawUri = raw
        )
    }

    private fun parseRawJson(json: String, subscriptionId: String?): VpnProfile? {
        return runCatching {
            val root = JsonParser.parseString(json).asJsonObject
            if (!root.has("outbounds")) return null
            val remarks = root.str("remarks").ifBlank { "Custom Xray JSON" }
            VpnProfile(
                name = remarks,
                protocol = Protocol.CUSTOM_JSON,
                address = "custom-json",
                port = 0,
                subscriptionId = subscriptionId,
                rawJson = json,
                rawUri = json
            )
        }.getOrNull()
    }

    fun toUri(profile: VpnProfile): String {
        if (profile.protocol == Protocol.CUSTOM_JSON) return profile.rawJson
        if (profile.rawUri.isNotBlank()) return profile.rawUri

        val encodedName = encodeUrl(profile.name)
        val hostFormatted = if (':' in profile.address && !profile.address.startsWith("[")) {
            "[${profile.address}]"
        } else {
            profile.address
        }

        return when (profile.protocol) {
            Protocol.VLESS -> {
                val q = buildList {
                    add("encryption=${encodeUrl(profile.encryption.ifBlank { "none" })}")
                    add("type=${encodeUrl(profile.network)}")
                    add("security=${encodeUrl(profile.security)}")
                    if (profile.sni.isNotBlank()) add("sni=${encodeUrl(profile.sni)}")
                    if (profile.fingerprint.isNotBlank()) add("fp=${encodeUrl(profile.fingerprint)}")
                    if (profile.host.isNotBlank()) add("host=${encodeUrl(profile.host)}")
                    if (profile.path.isNotBlank()) add("path=${encodeUrl(profile.path)}")
                    if (profile.serviceName.isNotBlank()) add("serviceName=${encodeUrl(profile.serviceName)}")
                    if (profile.flow.isNotBlank()) add("flow=${encodeUrl(profile.flow)}")
                    if (profile.publicKey.isNotBlank()) add("pbk=${encodeUrl(profile.publicKey)}")
                    if (profile.shortId.isNotBlank()) add("sid=${encodeUrl(profile.shortId)}")
                    if (profile.spiderX.isNotBlank()) add("spx=${encodeUrl(profile.spiderX)}")
                    if (profile.allowInsecure) add("allowInsecure=1")
                }.joinToString("&")
                "vless://${profile.uuid}@$hostFormatted:${profile.port}?$q#$encodedName"
            }

            Protocol.VMESS -> {
                val obj = JsonObject().apply {
                    addProperty("v", "2")
                    addProperty("ps", profile.name)
                    addProperty("add", profile.address)
                    addProperty("port", profile.port.toString())
                    addProperty("id", profile.uuid)
                    addProperty("aid", profile.alterId.toString())
                    addProperty("scy", profile.encryption.ifBlank { "auto" })
                    addProperty("net", profile.network)
                    addProperty("type", profile.headerType)
                    addProperty("host", profile.host)
                    addProperty("path", profile.path)
                    addProperty("tls", if (profile.security == "tls") "tls" else "")
                    addProperty("sni", profile.sni)
                    addProperty("fp", profile.fingerprint)
                }
                val b64 = Base64.getEncoder().encodeToString(gson.toJson(obj).toByteArray(Charsets.UTF_8))
                "vmess://$b64"
            }

            Protocol.TROJAN -> {
                val q = buildList {
                    add("type=${encodeUrl(profile.network)}")
                    add("security=${encodeUrl(profile.security)}")
                    if (profile.sni.isNotBlank()) add("sni=${encodeUrl(profile.sni)}")
                    if (profile.fingerprint.isNotBlank()) add("fp=${encodeUrl(profile.fingerprint)}")
                    if (profile.host.isNotBlank()) add("host=${encodeUrl(profile.host)}")
                    if (profile.path.isNotBlank()) add("path=${encodeUrl(profile.path)}")
                    if (profile.serviceName.isNotBlank()) add("serviceName=${encodeUrl(profile.serviceName)}")
                    if (profile.allowInsecure) add("allowInsecure=1")
                }.joinToString("&")
                "trojan://${encodeUrl(profile.password)}@$hostFormatted:${profile.port}?$q#$encodedName"
            }

            Protocol.SHADOWSOCKS -> {
                val cred = Base64.getUrlEncoder().withoutPadding()
                    .encodeToString("${profile.encryption}:${profile.password}".toByteArray(Charsets.UTF_8))
                "ss://$cred@$hostFormatted:${profile.port}#$encodedName"
            }

            Protocol.HYSTERIA2 -> {
                val q = buildList {
                    if (profile.sni.isNotBlank()) add("sni=${encodeUrl(profile.sni)}")
                    if (profile.allowInsecure) add("insecure=1")
                    if (profile.hy2Obfs.isNotBlank()) add("obfs=${encodeUrl(profile.hy2Obfs)}")
                    if (profile.hy2ObfsPassword.isNotBlank()) add("obfs-password=${encodeUrl(profile.hy2ObfsPassword)}")
                }.joinToString("&")
                "hysteria2://${encodeUrl(profile.password)}@$hostFormatted:${profile.port}?$q#$encodedName"
            }

            Protocol.WIREGUARD -> {
                val q = buildList {
                    add("publickey=${encodeUrl(profile.wgPublicKey)}")
                    add("address=${encodeUrl(profile.wgLocalAddress)}")
                    add("mtu=${profile.wgMtu}")
                    if (profile.wgPresharedKey.isNotBlank()) add("presharedkey=${encodeUrl(profile.wgPresharedKey)}")
                    if (profile.wgReserved.isNotBlank()) add("reserved=${encodeUrl(profile.wgReserved)}")
                }.joinToString("&")
                "wireguard://${encodeUrl(profile.wgPrivateKey)}@$hostFormatted:${profile.port}?$q#$encodedName"
            }

            Protocol.SOCKS -> {
                val auth = if (profile.username.isNotBlank()) "${encodeUrl(profile.username)}:${encodeUrl(profile.password)}@" else ""
                "socks://$auth$hostFormatted:${profile.port}#$encodedName"
            }

            Protocol.HTTP -> {
                val scheme = if (profile.security == "tls") "https" else "http"
                val auth = if (profile.username.isNotBlank()) "${encodeUrl(profile.username)}:${encodeUrl(profile.password)}@" else ""
                "$scheme://$auth$hostFormatted:${profile.port}#$encodedName"
            }

            Protocol.CUSTOM_JSON -> profile.rawJson
        }
    }

    private fun parseQuery(query: String?): Map<String, String> {
        if (query.isNullOrBlank()) return emptyMap()
        val map = LinkedHashMap<String, String>()
        for (part in query.split('&')) {
            if (part.isBlank()) continue
            val idx = part.indexOf('=')
            if (idx > 0) {
                val k = decodeUrl(part.substring(0, idx))
                val v = decodeUrl(part.substring(idx + 1))
                map[k] = v
            }
        }
        return map
    }

    private fun splitHostPort(hostPort: String, defaultPort: Int): Pair<String, Int> {
        return if (hostPort.startsWith("[")) {
            val endBracket = hostPort.indexOf(']')
            val h = if (endBracket > 0) hostPort.substring(1, endBracket) else hostPort
            val p = hostPort.substringAfter("]:", "").toIntOrNull() ?: defaultPort
            h to p
        } else {
            val lastColon = hostPort.lastIndexOf(':')
            if (lastColon > 0) {
                hostPort.substring(0, lastColon) to (hostPort.substring(lastColon + 1).toIntOrNull() ?: defaultPort)
            } else {
                hostPort to defaultPort
            }
        }
    }

    private fun splitFragment(raw: String): Pair<String, String> {
        val idx = raw.indexOf('#')
        return if (idx >= 0) raw.substring(0, idx) to raw.substring(idx + 1) else raw to ""
    }

    private fun sanitizeUri(raw: String): String {
        val qIdx = raw.indexOf('?')
        val head = if (qIdx >= 0) raw.substring(0, qIdx) else raw
        val query = if (qIdx >= 0) raw.substring(qIdx) else ""
        val cleanHead = head.replace(" ", "%20")
        if (query.isEmpty()) return cleanHead
        val cleanQuery = buildString(query.length) {
            for (ch in query) {
                when (ch) {
                    ' ' -> append("%20")
                    '|' -> append("%7C")
                    '{' -> append("%7B")
                    '}' -> append("%7D")
                    '[' -> append("%5B")
                    ']' -> append("%5D")
                    '^' -> append("%5E")
                    '<' -> append("%3C")
                    '>' -> append("%3E")
                    '"' -> append("%22")
                    '`' -> append("%60")
                    '\\' -> append("%5C")
                    else -> append(ch)
                }
            }
        }
        return cleanHead + cleanQuery
    }

    private fun decodeUrl(s: String): String = runCatching {
        URLDecoder.decode(s.replace("+", "%2B"), "UTF-8")
    }.getOrDefault(s)

    private fun encodeUrl(s: String): String = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

    fun decodeBase64Flexible(input: String): String? {
        val cleaned = input.trim().replace("\r", "").replace("\n", "").replace(" ", "")
        if (cleaned.isEmpty()) return null
        val normalized = cleaned.replace('-', '+').replace('_', '/')
        val padded = when (normalized.length % 4) {
            2 -> "$normalized=="
            3 -> "$normalized="
            else -> normalized
        }
        return runCatching {
            String(Base64.getDecoder().decode(padded), Charsets.UTF_8)
        }.getOrNull()
    }

    private fun JsonObject.str(key: String): String {
        val el = get(key) ?: return ""
        return if (el.isJsonNull) "" else el.asString
    }

    private data class Quad(val a: String, val b: String, val c: String, val d: Int)
}

package com.devqissy.vsky.core.protocol

import com.devqissy.vsky.model.AppSettings
import com.devqissy.vsky.model.DnsMode
import com.devqissy.vsky.model.DpiBypassMode
import com.devqissy.vsky.model.Protocol
import com.devqissy.vsky.model.VpnProfile
import com.google.gson.GsonBuilder
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser

object XrayConfigBuilder {
    private val gson = GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create()

    // Regional domestic services that bypass the tunnel directly when bypassDomestic is enabled
    val DOMESTIC_DIRECT_DOMAINS = listOf(
        "regexp:\\.ir$",
        "domain:digikala.com",
        "domain:aparat.com",
        "domain:filimo.com",
        "domain:telewebion.com",
        "domain:torob.com",
        "domain:sheypoor.com",
        "domain:divarcdn.com",
        "domain:snapp.market",
        "domain:snappfood.ir",
        "domain:eitaa.com",
        "domain:bale.ai",
        "domain:rubika.ir",
        "domain:splus.ir",
        "domain:cafebazaar.ir",
        "domain:myket.ir",
        "domain:varzesh3.com"
    )

    fun resolveEffectiveFragmentMode(
        profile: VpnProfile,
        settings: AppSettings,
        overrideMode: DpiBypassMode? = null
    ): DpiBypassMode {
        if (overrideMode != null) return overrideMode
        if (profile.protocol !in setOf(Protocol.VLESS, Protocol.VMESS, Protocol.TROJAN)) {
            return DpiBypassMode.OFF
        }
        // Plaintext transports have no TLS ClientHello to fragment
        if (profile.security.equals("none", ignoreCase = true) || profile.security.isBlank()) {
            return DpiBypassMode.OFF
        }
        if (settings.fragmentEnabled && settings.dpiBypassMode == DpiBypassMode.OFF) {
            return DpiBypassMode.CUSTOM
        }
        return when (settings.dpiBypassMode) {
            DpiBypassMode.AUTO -> {
                // Reality (xtls-rprx-vision) performs best unfragmented in AUTO mode
                if (profile.security.equals("reality", ignoreCase = true)) {
                    return DpiBypassMode.OFF
                }
                val cached = runCatching {
                    if (profile.detectedFragmentPreset.isNotBlank()) {
                        DpiBypassMode.valueOf(profile.detectedFragmentPreset)
                    } else null
                }.getOrNull()
                cached ?: DpiBypassMode.OFF
            }
            else -> settings.dpiBypassMode
        }
    }

    fun build(
        profile: VpnProfile,
        settings: AppSettings,
        resolvedServerIp: String? = null,
        forPingOnly: Boolean = false,
        fragmentOverride: DpiBypassMode? = null
    ): String {
        if (profile.protocol == Protocol.CUSTOM_JSON && profile.rawJson.isNotBlank()) {
            return if (forPingOnly) profile.rawJson else ensureTunInboundInCustomJson(profile.rawJson, settings)
        }

        val effectiveAddress = resolvedServerIp?.takeIf { it.isNotBlank() } ?: profile.address
        val effectiveFragment = resolveEffectiveFragmentMode(profile, settings, fragmentOverride)
        val useFragment = effectiveFragment != DpiBypassMode.OFF &&
            profile.protocol in setOf(Protocol.VLESS, Protocol.VMESS, Protocol.TROJAN) &&
            !profile.security.equals("none", ignoreCase = true) &&
            profile.security.isNotBlank()
        val useUdpNoise = settings.udpNoiseEnabled && profile.protocol == Protocol.WIREGUARD

        val root = JsonObject()
        root.add("log", JsonObject().apply {
            addProperty("loglevel", if (forPingOnly) "none" else "warning")
        })

        if (!forPingOnly) {
            root.add("stats", JsonObject())
            root.add("policy", JsonObject().apply {
                add("levels", JsonObject().apply {
                    add("8", JsonObject().apply {
                        addProperty("handshake", 4)
                        addProperty("connIdle", 180)
                        addProperty("uplinkOnly", 1)
                        addProperty("downlinkOnly", 1)
                        addProperty("bufferSize", 4)
                        addProperty("statsUserUplink", true)
                        addProperty("statsUserDownlink", true)
                    })
                })
                add("system", JsonObject().apply {
                    addProperty("statsOutboundUplink", true)
                    addProperty("statsOutboundDownlink", true)
                })
            })
        }

        if (settings.dnsGuardEnabled && settings.fakeDnsEnabled && !forPingOnly) {
            root.add("fakedns", JsonArray().apply {
                add(JsonObject().apply {
                    addProperty("ipPool", "198.18.0.0/15")
                    addProperty("poolSize", 32768)
                })
            })
        }

        root.add("dns", buildDnsConfig(settings, profile, resolvedServerIp, forPingOnly))

        if (!forPingOnly) {
            root.add("inbounds", buildInbounds(settings))
        }

        root.add(
            "outbounds",
            buildOutbounds(
                profile = profile,
                effectiveAddress = effectiveAddress,
                settings = settings,
                forPingOnly = forPingOnly,
                effectiveFragment = effectiveFragment,
                useFragment = useFragment,
                useUdpNoise = useUdpNoise
            )
        )

        if (!forPingOnly) {
            root.add("routing", buildRouting(settings))
        }

        return gson.toJson(root)
    }

    private fun buildDnsConfig(
        settings: AppSettings,
        profile: VpnProfile,
        resolvedServerIp: String?,
        forPingOnly: Boolean
    ): JsonObject {
        val dns = JsonObject()
        dns.addProperty("tag", "dns-module")
        dns.addProperty("queryStrategy", if (settings.preferIpv4) "UseIPv4" else "UseIP")
        dns.addProperty("disableCache", false)
        dns.addProperty("disableFallbackIfMatch", true)

        // Pin pre-resolved clean server IP + standard DoH hosts to prevent DNS bootstrap loops
        val hosts = JsonObject().apply {
            addProperty("dns.google", "8.8.8.8")
            addProperty("cloudflare-dns.com", "1.1.1.1")
            addProperty("dns.quad9.net", "9.9.9.9")
            addProperty("dns.adguard-dns.com", "94.140.14.14")
            if (!resolvedServerIp.isNullOrBlank() && profile.address.isNotBlank() && !isIpAddress(profile.address)) {
                addProperty(profile.address, resolvedServerIp)
            }
        }
        dns.add("hosts", hosts)

        val servers = JsonArray()

        // Domestic Split-DNS: resolve whitelisted local domains via fast local resolver (5-15ms)
        if (!forPingOnly && settings.bypassDomestic) {
            servers.add(JsonObject().apply {
                addProperty("address", "localhost")
                add("domains", JsonArray().apply {
                    DOMESTIC_DIRECT_DOMAINS.forEach { add(it) }
                })
                addProperty("skipFallback", true)
            })
        }

        if (settings.dnsGuardEnabled) {
            if (settings.fakeDnsEnabled && !forPingOnly) {
                servers.add("fakedns")
            }
            when (settings.dnsMode) {
                DnsMode.DOH -> {
                    servers.add(toXrayDoh(settings.primaryDnsUrl, local = forPingOnly))
                    if (settings.secondaryDnsUrl.isNotBlank()) {
                        servers.add(toXrayDoh(settings.secondaryDnsUrl, local = forPingOnly))
                    }
                }
                DnsMode.DOT -> {
                    val primary = settings.primaryDnsUrl.removePrefix("https://").substringBefore("/")
                    val scheme = if (forPingOnly) "tls+local://" else "tls://"
                    servers.add(if (primary.startsWith("tls")) primary else "$scheme$primary")
                    servers.add("${scheme}8.8.8.8")
                }
                DnsMode.PLAIN_CLEAN -> {
                    servers.add(settings.bootstrapDnsIp.ifBlank { "1.1.1.1" })
                    servers.add("8.8.8.8")
                }
                DnsMode.SYSTEM -> {
                    servers.add("localhost")
                }
            }
        } else {
            servers.add("1.1.1.1")
            servers.add("8.8.8.8")
        }

        dns.add("servers", servers)
        return dns
    }

    private fun toXrayDoh(url: String, local: Boolean): String {
        val trimmed = url.trim()
        val normalized = when {
            trimmed.startsWith("https+local://") -> trimmed.removePrefix("https+local://")
            trimmed.startsWith("https://") -> trimmed.removePrefix("https://")
            else -> "1.1.1.1/dns-query"
        }
        return if (local) "https+local://$normalized" else "https://$normalized"
    }

    private fun buildInbounds(settings: AppSettings): JsonArray {
        val inbounds = JsonArray()
        val mtu = settings.tunMtu.coerceIn(1200, 1500)
        val proxyListen = if (settings.hotspotShareEnabled) "0.0.0.0" else "127.0.0.1"
        val socksPort = settings.hotspotSocksPort.takeIf { it in 1024..65535 } ?: 10808
        val httpPort = settings.hotspotHttpPort.takeIf { it in 1024..65535 } ?: 10809

        // Native TUN inbound consumed via tunFd passed to CoreController.startLoop(config, tunFd)
        inbounds.add(JsonObject().apply {
            addProperty("tag", "tun")
            addProperty("protocol", "tun")
            add("settings", JsonObject().apply {
                addProperty("name", "tun0")
                addProperty("mtu", mtu)
                addProperty("userLevel", 8)
            })
            add("sniffing", buildSniffing(settings, includeFakeDns = true))
        })

        // SOCKS5 inbound (127.0.0.1 locally, or 0.0.0.0 when Hotspot/LAN sharing is enabled)
        inbounds.add(JsonObject().apply {
            addProperty("tag", "socks-in")
            addProperty("port", socksPort)
            addProperty("listen", proxyListen)
            addProperty("protocol", "socks")
            add("settings", JsonObject().apply {
                addProperty("auth", "noauth")
                addProperty("udp", true)
                addProperty("userLevel", 8)
            })
            add("sniffing", buildSniffing(settings, includeFakeDns = false))
        })

        // HTTP proxy inbound (127.0.0.1 locally, or 0.0.0.0 when Hotspot/LAN sharing is enabled)
        inbounds.add(JsonObject().apply {
            addProperty("tag", "http-in")
            addProperty("port", httpPort)
            addProperty("listen", proxyListen)
            addProperty("protocol", "http")
            add("settings", JsonObject().apply {
                addProperty("allowTransparent", false)
                addProperty("userLevel", 8)
            })
            add("sniffing", buildSniffing(settings, includeFakeDns = false))
        })

        return inbounds
    }

    private fun buildSniffing(settings: AppSettings, includeFakeDns: Boolean = true): JsonObject {
        return JsonObject().apply {
            addProperty("enabled", true)
            add("destOverride", JsonArray().apply {
                add("http")
                add("tls")
                add("quic")
                if (includeFakeDns && settings.dnsGuardEnabled && settings.fakeDnsEnabled) {
                    add("fakedns")
                }
            })
            addProperty("routeOnly", false)
        }
    }

    private fun buildOutbounds(
        profile: VpnProfile,
        effectiveAddress: String,
        settings: AppSettings,
        forPingOnly: Boolean,
        effectiveFragment: DpiBypassMode,
        useFragment: Boolean,
        useUdpNoise: Boolean
    ): JsonArray {
        val outbounds = JsonArray()
        val proxyOutbound = buildProxyOutbound(
            profile = profile,
            address = effectiveAddress,
            settings = settings,
            useFragment = useFragment,
            useUdpNoise = useUdpNoise
        )
        outbounds.add(proxyOutbound)

        if (useFragment) {
            val (packets, length, interval) = if (effectiveFragment == DpiBypassMode.CUSTOM) {
                Triple(
                    settings.fragmentPackets.ifBlank { "tlshello" },
                    settings.fragmentLength.ifBlank { "50-100" },
                    settings.fragmentInterval.ifBlank { "10-20" }
                )
            } else {
                Triple(effectiveFragment.packets, effectiveFragment.length, effectiveFragment.interval)
            }

            outbounds.add(JsonObject().apply {
                addProperty("tag", "fragment")
                addProperty("protocol", "freedom")
                add("settings", JsonObject().apply {
                    add("fragment", JsonObject().apply {
                        addProperty("packets", packets)
                        addProperty("length", length)
                        addProperty("interval", interval)
                    })
                })
                add("streamSettings", JsonObject().apply {
                    add("sockopt", buildSpeedSockopt(settings, dialerProxy = null))
                })
            })
        }

        if (useUdpNoise) {
            outbounds.add(JsonObject().apply {
                addProperty("tag", "udp-noise")
                addProperty("protocol", "freedom")
                add("settings", JsonObject().apply {
                    add("noises", JsonArray().apply {
                        add(JsonObject().apply {
                            addProperty("type", "rand")
                            addProperty("packet", "10-50")
                            addProperty("delay", "5-10")
                        })
                    })
                })
                add("streamSettings", JsonObject().apply {
                    add("sockopt", buildSpeedSockopt(settings, dialerProxy = null))
                })
            })
        }

        if (!forPingOnly) {
            outbounds.add(JsonObject().apply {
                addProperty("tag", "direct")
                addProperty("protocol", "freedom")
                add("settings", JsonObject())
                add("streamSettings", JsonObject().apply {
                    add("sockopt", buildSpeedSockopt(settings, dialerProxy = null))
                })
            })
            outbounds.add(JsonObject().apply {
                addProperty("tag", "block")
                addProperty("protocol", "blackhole")
                add("settings", JsonObject().apply {
                    add("response", JsonObject().apply {
                        addProperty("type", "http")
                    })
                })
            })
            outbounds.add(JsonObject().apply {
                addProperty("tag", "dns-out")
                addProperty("protocol", "dns")
            })
        }

        return outbounds
    }

    private fun buildSpeedSockopt(settings: AppSettings, dialerProxy: String?): JsonObject {
        return JsonObject().apply {
            addProperty("tcpNoDelay", true)
            if (settings.networkOptimizeEnabled) {
                addProperty("tcpFastOpen", true)
                addProperty("tcpKeepAliveIdle", 60)
                addProperty("tcpKeepAliveInterval", 15)
            }
            if (settings.preferIpv4) {
                addProperty("domainStrategy", "UseIPv4")
            }
            if (!dialerProxy.isNullOrBlank()) {
                addProperty("dialerProxy", dialerProxy)
            }
        }
    }

    private fun buildProxyOutbound(
        profile: VpnProfile,
        address: String,
        settings: AppSettings,
        useFragment: Boolean,
        useUdpNoise: Boolean
    ): JsonObject {
        val outbound = JsonObject()
        outbound.addProperty("tag", "proxy")

        when (profile.protocol) {
            Protocol.VLESS -> {
                outbound.addProperty("protocol", "vless")
                outbound.add("settings", JsonObject().apply {
                    add("vnext", JsonArray().apply {
                        add(JsonObject().apply {
                            addProperty("address", address)
                            addProperty("port", profile.port)
                            add("users", JsonArray().apply {
                                add(JsonObject().apply {
                                    addProperty("id", profile.uuid)
                                    addProperty("encryption", profile.encryption.ifBlank { "none" })
                                    addProperty("level", 8)
                                    if (profile.flow.isNotBlank()) {
                                        addProperty("flow", profile.flow)
                                    }
                                })
                            })
                        })
                    })
                })
                outbound.add("streamSettings", buildStreamSettings(profile, settings, useFragment))
            }

            Protocol.VMESS -> {
                outbound.addProperty("protocol", "vmess")
                outbound.add("settings", JsonObject().apply {
                    add("vnext", JsonArray().apply {
                        add(JsonObject().apply {
                            addProperty("address", address)
                            addProperty("port", profile.port)
                            add("users", JsonArray().apply {
                                add(JsonObject().apply {
                                    addProperty("id", profile.uuid)
                                    addProperty("alterId", profile.alterId)
                                    addProperty("security", profile.encryption.ifBlank { "auto" })
                                    addProperty("level", 8)
                                })
                            })
                        })
                    })
                })
                outbound.add("streamSettings", buildStreamSettings(profile, settings, useFragment))
            }

            Protocol.TROJAN -> {
                outbound.addProperty("protocol", "trojan")
                outbound.add("settings", JsonObject().apply {
                    add("servers", JsonArray().apply {
                        add(JsonObject().apply {
                            addProperty("address", address)
                            addProperty("port", profile.port)
                            addProperty("password", profile.password)
                            addProperty("level", 8)
                        })
                    })
                })
                outbound.add("streamSettings", buildStreamSettings(profile, settings, useFragment))
            }

            Protocol.SHADOWSOCKS -> {
                outbound.addProperty("protocol", "shadowsocks")
                outbound.add("settings", JsonObject().apply {
                    add("servers", JsonArray().apply {
                        add(JsonObject().apply {
                            addProperty("address", address)
                            addProperty("port", profile.port)
                            addProperty("method", profile.encryption.ifBlank { "aes-256-gcm" })
                            addProperty("password", profile.password)
                            addProperty("level", 8)
                        })
                    })
                })
                outbound.add("streamSettings", JsonObject().apply {
                    addProperty("network", "tcp")
                    add("sockopt", buildSpeedSockopt(settings, dialerProxy = null))
                })
            }

            Protocol.HYSTERIA2 -> {
                outbound.addProperty("protocol", "hysteria")
                outbound.add("settings", JsonObject().apply {
                    addProperty("version", 2)
                    addProperty("address", address)
                    addProperty("port", profile.port)
                })
                outbound.add("streamSettings", JsonObject().apply {
                    addProperty("network", "hysteria")
                    addProperty("security", "tls")
                    add("hysteriaSettings", JsonObject().apply {
                        addProperty("version", 2)
                        addProperty("auth", profile.password)
                        if (profile.hy2UpMbps > 0) addProperty("up", "${profile.hy2UpMbps} mbps")
                        if (profile.hy2DownMbps > 0) addProperty("down", "${profile.hy2DownMbps} mbps")
                        if (profile.hy2Obfs.equals("salamander", ignoreCase = true) && profile.hy2ObfsPassword.isNotBlank()) {
                            add("obfs", JsonObject().apply {
                                addProperty("type", "salamander")
                                addProperty("password", profile.hy2ObfsPassword)
                            })
                        }
                        add("udphop", JsonObject())
                    })
                    add("tlsSettings", JsonObject().apply {
                        addProperty("serverName", profile.sni.ifBlank { profile.address })
                        addProperty("allowInsecure", profile.allowInsecure || settings.allowInsecureGlobal)
                        add("alpn", JsonArray().apply { add("h3") })
                    })
                    add("sockopt", buildSpeedSockopt(settings, dialerProxy = null))
                })
            }

            Protocol.WIREGUARD -> {
                outbound.addProperty("protocol", "wireguard")
                outbound.add("settings", JsonObject().apply {
                    addProperty("secretKey", profile.wgPrivateKey)
                    add("address", JsonArray().apply {
                        profile.wgLocalAddress.split(",").map { it.trim() }.filter { it.isNotEmpty() }.forEach {
                            add(it)
                        }
                    })
                    add("peers", JsonArray().apply {
                        add(JsonObject().apply {
                            addProperty("publicKey", profile.wgPublicKey)
                            if (profile.wgPresharedKey.isNotBlank()) {
                                addProperty("preSharedKey", profile.wgPresharedKey)
                            }
                            addProperty("endpoint", "$address:${profile.port}")
                            addProperty("keepAlive", 25)
                        })
                    })
                    addProperty("mtu", profile.wgMtu.coerceAtMost(1280))
                    if (profile.wgReserved.isNotBlank()) {
                        val nums = profile.wgReserved.split(",").mapNotNull { it.trim().toIntOrNull() }
                        if (nums.size == 3) {
                            add("reserved", JsonArray().apply { nums.forEach { add(it) } })
                        }
                    }
                })
                if (useUdpNoise) {
                    outbound.add("streamSettings", JsonObject().apply {
                        add("sockopt", buildSpeedSockopt(settings, dialerProxy = "udp-noise"))
                    })
                }
            }

            Protocol.SOCKS -> {
                outbound.addProperty("protocol", "socks")
                outbound.add("settings", JsonObject().apply {
                    add("servers", JsonArray().apply {
                        add(JsonObject().apply {
                            addProperty("address", address)
                            addProperty("port", profile.port)
                            if (profile.username.isNotBlank()) {
                                add("users", JsonArray().apply {
                                    add(JsonObject().apply {
                                        addProperty("user", profile.username)
                                        addProperty("pass", profile.password)
                                    })
                                })
                            }
                        })
                    })
                })
                outbound.add("streamSettings", JsonObject().apply {
                    add("sockopt", buildSpeedSockopt(settings, dialerProxy = null))
                })
            }

            Protocol.HTTP -> {
                outbound.addProperty("protocol", "http")
                outbound.add("settings", JsonObject().apply {
                    add("servers", JsonArray().apply {
                        add(JsonObject().apply {
                            addProperty("address", address)
                            addProperty("port", profile.port)
                            if (profile.username.isNotBlank()) {
                                add("users", JsonArray().apply {
                                    add(JsonObject().apply {
                                        addProperty("user", profile.username)
                                        addProperty("pass", profile.password)
                                    })
                                })
                            }
                        })
                    })
                })
                outbound.add("streamSettings", JsonObject().apply {
                    add("sockopt", buildSpeedSockopt(settings, dialerProxy = null))
                })
            }

            Protocol.CUSTOM_JSON -> Unit
        }

        if (settings.muxEnabled && profile.protocol in setOf(Protocol.VLESS, Protocol.VMESS, Protocol.TROJAN) && profile.flow.isBlank()) {
            outbound.add("mux", JsonObject().apply {
                addProperty("enabled", true)
                addProperty("concurrency", settings.muxConcurrency.coerceIn(1, 32))
                addProperty("xudpConcurrency", 8)
                addProperty("xudpProxyUDP443", "reject")
            })
        }

        return outbound
    }

    private fun buildStreamSettings(
        profile: VpnProfile,
        settings: AppSettings,
        useFragment: Boolean
    ): JsonObject {
        val stream = JsonObject()
        val network = when (profile.network.lowercase()) {
            "splithttp" -> "xhttp"
            else -> profile.network.lowercase().ifBlank { "tcp" }
        }
        stream.addProperty("network", network)

        val security = profile.security.lowercase().ifBlank { "none" }
        stream.addProperty("security", security)

        // Ensure uTLS fingerprint is always populated to mask Go's default TLS JA3 signature
        val effectiveFingerprint = profile.fingerprint.ifBlank { "chrome" }

        when (security) {
            "tls" -> {
                stream.add("tlsSettings", JsonObject().apply {
                    val sni = profile.sni.ifBlank { profile.host }.ifBlank { profile.address }
                    if (sni.isNotBlank()) addProperty("serverName", sni)
                    addProperty("allowInsecure", profile.allowInsecure || settings.allowInsecureGlobal)
                    addProperty("fingerprint", effectiveFingerprint)
                    if (profile.alpn.isNotBlank()) {
                        add("alpn", JsonArray().apply {
                            profile.alpn.split(",").map { it.trim() }.filter { it.isNotEmpty() }.forEach { add(it) }
                        })
                    }
                })
            }
            "reality" -> {
                stream.add("realitySettings", JsonObject().apply {
                    addProperty("serverName", profile.sni.ifBlank { profile.address })
                    addProperty("fingerprint", effectiveFingerprint)
                    addProperty("publicKey", profile.publicKey)
                    addProperty("shortId", profile.shortId)
                    addProperty("spiderX", profile.spiderX.ifBlank { "/" })
                })
            }
        }

        when (network) {
            "ws" -> {
                val wsHost = profile.host.ifBlank { profile.sni }
                stream.add("wsSettings", JsonObject().apply {
                    addProperty("path", profile.path.ifBlank { "/" })
                    if (wsHost.isNotBlank()) {
                        add("headers", JsonObject().apply {
                            addProperty("Host", wsHost)
                        })
                    }
                })
            }
            "grpc" -> {
                stream.add("grpcSettings", JsonObject().apply {
                    addProperty("serviceName", profile.serviceName.ifBlank { profile.path.trimStart('/') })
                    addProperty("multiMode", profile.mode.equals("multi", ignoreCase = true))
                    addProperty("idle_timeout", 60)
                    addProperty("health_check_timeout", 20)
                    addProperty("permit_without_stream", false)
                })
            }
            "httpupgrade" -> {
                stream.add("httpupgradeSettings", JsonObject().apply {
                    addProperty("path", profile.path.ifBlank { "/" })
                    if (profile.host.isNotBlank()) addProperty("host", profile.host)
                })
            }
            "xhttp" -> {
                stream.add("xhttpSettings", JsonObject().apply {
                    addProperty("path", profile.path.ifBlank { "/" })
                    if (profile.host.isNotBlank()) addProperty("host", profile.host)
                    if (profile.mode.isNotBlank()) addProperty("mode", profile.mode)
                })
            }
            "tcp" -> {
                if (profile.headerType.equals("http", ignoreCase = true)) {
                    stream.add("tcpSettings", JsonObject().apply {
                        add("header", JsonObject().apply {
                            addProperty("type", "http")
                            add("request", JsonObject().apply {
                                add("path", JsonArray().apply { add(profile.path.ifBlank { "/" }) })
                                if (profile.host.isNotBlank()) {
                                    add("headers", JsonObject().apply {
                                        add("Host", JsonArray().apply { add(profile.host) })
                                    })
                                }
                            })
                        })
                    })
                }
            }
        }

        stream.add(
            "sockopt",
            buildSpeedSockopt(
                settings = settings,
                dialerProxy = if (useFragment) "fragment" else null
            )
        )

        return stream
    }

    private fun buildRouting(settings: AppSettings): JsonObject {
        val rules = JsonArray()

        // 1. Capture all DNS port-53 traffic inside TUN -> Xray encrypted DNS engine (zero leaks)
        if (settings.dnsGuardEnabled && settings.blockUdp53Leaks) {
            rules.add(JsonObject().apply {
                addProperty("type", "field")
                addProperty("port", 53)
                addProperty("outboundTag", "dns-out")
            })
        }

        // 2. Route Xray's own remote DoH/DoT queries safely through the encrypted VPN proxy
        if (settings.dnsGuardEnabled && settings.dnsMode in setOf(DnsMode.DOH, DnsMode.DOT)) {
            rules.add(JsonObject().apply {
                addProperty("type", "field")
                add("inboundTag", JsonArray().apply { add("dns-module") })
                addProperty("outboundTag", "proxy")
            })
        }

        // 3. Block QUIC (UDP 443) inside tunnel to eliminate UDP-443 throttling stalls
        if (settings.networkOptimizeEnabled && settings.blockQuicUdp443) {
            rules.add(JsonObject().apply {
                addProperty("type", "field")
                addProperty("network", "udp")
                addProperty("port", 443)
                addProperty("outboundTag", "block")
            })
        }

        // 4. Bypass private LAN subnets
        if (settings.bypassLan) {
            rules.add(JsonObject().apply {
                addProperty("type", "field")
                add("ip", JsonArray().apply {
                    add("10.0.0.0/8")
                    add("127.0.0.0/8")
                    add("172.16.0.0/12")
                    add("192.168.0.0/16")
                    add("::1/128")
                    add("fc00::/7")
                })
                addProperty("outboundTag", "direct")
            })
        }

        // 5. Bypass regional domestic domains directly
        if (settings.bypassDomestic) {
            rules.add(JsonObject().apply {
                addProperty("type", "field")
                add("domain", JsonArray().apply {
                    DOMESTIC_DIRECT_DOMAINS.forEach { add(it) }
                })
                addProperty("outboundTag", "direct")
            })
        }

        return JsonObject().apply {
            // AsIs avoids blocking DNS lookup before domain rules (instant routing with FakeDNS + sniffing)
            addProperty("domainStrategy", "AsIs")
            add("rules", rules)
        }
    }

    private fun ensureTunInboundInCustomJson(rawJson: String, settings: AppSettings): String {
        return runCatching {
            val root = JsonParser.parseString(rawJson).asJsonObject
            val inbounds = root.getAsJsonArray("inbounds") ?: JsonArray().also { root.add("inbounds", it) }
            val hasTun = inbounds.any {
                it.isJsonObject && it.asJsonObject.get("protocol")?.asString.equals("tun", ignoreCase = true)
            }
            if (!hasTun) {
                val tunInbound = JsonObject().apply {
                    addProperty("tag", "tun")
                    addProperty("protocol", "tun")
                    add("settings", JsonObject().apply {
                        addProperty("name", "tun0")
                        addProperty("mtu", settings.tunMtu.coerceIn(1200, 1500))
                        addProperty("userLevel", 8)
                    })
                    add("sniffing", buildSniffing(settings, includeFakeDns = false))
                }
                val updated = JsonArray().apply {
                    add(tunInbound)
                    inbounds.forEach { add(it) }
                }
                root.add("inbounds", updated)
            }
            gson.toJson(root)
        }.getOrDefault(rawJson)
    }

    fun isIpAddress(host: String): Boolean {
        val h = host.trim('[', ']')
        if (h.isEmpty()) return false
        val ipv4 = Regex("^\\d{1,3}(\\.\\d{1,3}){3}$")
        return ipv4.matches(h) || ':' in h
    }
}

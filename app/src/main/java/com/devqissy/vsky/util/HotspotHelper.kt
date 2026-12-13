package com.devqissy.vsky.util

import java.net.Inet4Address
import java.net.NetworkInterface

data class HotspotNetworkInfo(
    val ip: String,
    val interfaceName: String,
    val isHotspotActive: Boolean
)

object HotspotHelper {
    private const val DEFAULT_HOTSPOT_IP = "192.168.43.1"

    private val HOTSPOT_IFACE_PREFIXES = listOf(
        "ap", "swlan", "softap", "rndis", "wlan1", "wlan2", "tether", "usb"
    )

    fun detectHotspotInfo(): HotspotNetworkInfo {
        var hotspotCandidate: HotspotNetworkInfo? = null
        var lanCandidate: HotspotNetworkInfo? = null

        runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching
            for (iface in interfaces.toList()) {
                if (!iface.isUp || iface.isLoopback || iface.isPointToPoint) continue
                val name = iface.name.lowercase()
                if (name.startsWith("tun") || name.startsWith("rmnet") || name.startsWith("ccmni")) continue

                for (addr in iface.inetAddresses.toList()) {
                    if (addr !is Inet4Address || addr.isLoopbackAddress) continue
                    val ip = addr.hostAddress ?: continue
                    if (ip == "10.0.0.2" || ip.startsWith("127.")) continue

                    val isLikelyHotspot = HOTSPOT_IFACE_PREFIXES.any { name.startsWith(it) } ||
                        ip.startsWith("192.168.43.") ||
                        ip.startsWith("192.168.42.") ||
                        ip.startsWith("192.168.49.") ||
                        ip.startsWith("192.168.137.")

                    if (isLikelyHotspot) {
                        hotspotCandidate = HotspotNetworkInfo(ip, iface.name, isHotspotActive = true)
                        break
                    } else if (addr.isSiteLocalAddress && lanCandidate == null) {
                        lanCandidate = HotspotNetworkInfo(ip, iface.name, isHotspotActive = false)
                    }
                }
                if (hotspotCandidate != null) break
            }
        }

        return hotspotCandidate
            ?: lanCandidate
            ?: HotspotNetworkInfo(DEFAULT_HOTSPOT_IP, "ap0", isHotspotActive = false)
    }
}

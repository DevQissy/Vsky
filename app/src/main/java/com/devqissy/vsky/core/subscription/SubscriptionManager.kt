package com.devqissy.vsky.core.subscription

import com.devqissy.vsky.core.dns.PoisonedDnsDetector
import com.devqissy.vsky.core.protocol.ConfigParser
import com.devqissy.vsky.model.AppSettings
import com.devqissy.vsky.model.Subscription
import com.devqissy.vsky.model.VpnProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.InetAddress
import java.util.concurrent.TimeUnit

data class SubscriptionFetchResult(
    val subscription: Subscription,
    val profiles: List<VpnProfile>,
    val error: String? = null
)

object SubscriptionManager {

    suspend fun fetchSubscription(
        subscription: Subscription,
        settings: AppSettings
    ): SubscriptionFetchResult = withContext(Dispatchers.IO) {
        runCatching {
            val client = OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .followRedirects(true)
                .dns(object : Dns {
                    override fun lookup(hostname: String): List<InetAddress> {
                        if (settings.dnsGuardEnabled && settings.preResolveServerViaDoh) {
                            val racedIp = runBlocking {
                                PoisonedDnsDetector.resolveCleanServerIp(hostname, settings)
                            }
                            if (!racedIp.isNullOrBlank()) {
                                return listOf(InetAddress.getByName(racedIp))
                            }
                        }
                        return Dns.SYSTEM.lookup(hostname)
                    }
                })
                .build()

            val request = Request.Builder()
                .url(subscription.url.trim())
                .header("User-Agent", "v2rayNG/1.9.16 (VSky)")
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext SubscriptionFetchResult(
                        subscription = subscription,
                        profiles = emptyList(),
                        error = "HTTP ${response.code}"
                    )
                }

                val body = response.body?.string().orEmpty()
                val profiles = ConfigParser.parseBatch(body, subscription.id)
                val userInfo = parseUserInfo(response.header("Subscription-Userinfo"))

                val updatedSub = subscription.copy(
                    lastUpdated = System.currentTimeMillis(),
                    uploadBytes = userInfo.upload,
                    downloadBytes = userInfo.download,
                    totalBytes = userInfo.total,
                    expireTimestamp = userInfo.expire
                )

                SubscriptionFetchResult(
                    subscription = updatedSub,
                    profiles = profiles,
                    error = if (profiles.isEmpty()) "No valid configs found in subscription" else null
                )
            }
        }.getOrElse { e ->
            SubscriptionFetchResult(
                subscription = subscription,
                profiles = emptyList(),
                error = e.message ?: "Subscription fetch failed"
            )
        }
    }

    private data class SubUserInfo(
        val upload: Long = -1L,
        val download: Long = -1L,
        val total: Long = -1L,
        val expire: Long = -1L
    )

    private fun parseUserInfo(header: String?): SubUserInfo {
        if (header.isNullOrBlank()) return SubUserInfo()
        val values = header.split(';').mapNotNull { part ->
            val kv = part.trim().split('=')
            if (kv.size == 2) kv[0].lowercase() to kv[1].toLongOrNull() else null
        }.toMap()
        return SubUserInfo(
            upload = values["upload"] ?: -1L,
            download = values["download"] ?: -1L,
            total = values["total"] ?: -1L,
            expire = values["expire"] ?: -1L
        )
    }
}

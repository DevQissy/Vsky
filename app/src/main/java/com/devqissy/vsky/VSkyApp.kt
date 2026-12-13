package com.devqissy.vsky

import android.app.Application
import com.devqissy.vsky.data.VSkyRepository
import libv2ray.Libv2ray
import java.security.MessageDigest
import java.util.Base64

class VSkyApp : Application() {
    lateinit var repository: VSkyRepository
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        repository = VSkyRepository(this)
        runCatching {
            // Xray requires xray.xudp.basekey to decode to exactly 32 bytes (Raw URL-safe Base64)
            val key32Bytes = MessageDigest.getInstance("SHA-256")
                .digest("$packageName:vsky-xudp-basekey".toByteArray(Charsets.UTF_8))
            val base64Key = Base64.getUrlEncoder().withoutPadding().encodeToString(key32Bytes)

            Libv2ray.initCoreEnv(filesDir.absolutePath, base64Key)
            val version = Libv2ray.checkVersionX()
            repository.log("Core", "Xray core initialized: $version")
        }.onFailure { e ->
            repository.log("Core", "Core initialization failed: ${e.message}", isError = true)
        }
    }

    companion object {
        lateinit var instance: VSkyApp
            private set
    }
}

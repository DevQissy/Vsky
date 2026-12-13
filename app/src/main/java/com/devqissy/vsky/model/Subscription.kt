package com.devqissy.vsky.model

import java.util.UUID

data class Subscription(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val url: String,
    val lastUpdated: Long = 0L,
    val uploadBytes: Long = -1L,
    val downloadBytes: Long = -1L,
    val totalBytes: Long = -1L,
    val expireTimestamp: Long = -1L,
    val autoUpdate: Boolean = true
) {
    val usedBytes: Long
        get() = if (uploadBytes >= 0 && downloadBytes >= 0) uploadBytes + downloadBytes else -1L
}

package com.devqissy.vsky.core.dns

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import kotlin.random.Random

data class DnsParsedResponse(
    val rcode: Int,
    val ips: List<String>
)

object DnsWireCodec {
    const val TYPE_A = 1
    const val RCODE_NOERROR = 0
    const val RCODE_NXDOMAIN = 3

    fun buildQuery(domain: String, queryType: Int = TYPE_A, txId: Int = Random.nextInt(1, 65535)): ByteArray {
        val baos = ByteArrayOutputStream()
        val out = DataOutputStream(baos)

        // Header: ID, Flags (RD=1 -> 0x0100), QDCOUNT=1, ANCOUNT=0, NSCOUNT=0, ARCOUNT=0
        out.writeShort(txId and 0xFFFF)
        out.writeShort(0x0100)
        out.writeShort(1)
        out.writeShort(0)
        out.writeShort(0)
        out.writeShort(0)

        val labels = domain.trim().trimEnd('.').split('.')
        for (label in labels) {
            val bytes = label.toByteArray(Charsets.US_ASCII)
            out.writeByte(bytes.size)
            out.write(bytes)
        }
        out.writeByte(0)
        out.writeShort(queryType)
        out.writeShort(1) // CLASS IN

        out.flush()
        return baos.toByteArray()
    }

    fun parseResponse(data: ByteArray): DnsParsedResponse {
        if (data.size < 12) return DnsParsedResponse(rcode = -1, ips = emptyList())

        val flags = ((data[2].toInt() and 0xFF) shl 8) or (data[3].toInt() and 0xFF)
        val rcode = flags and 0x0F
        val qdCount = ((data[4].toInt() and 0xFF) shl 8) or (data[5].toInt() and 0xFF)
        val anCount = ((data[6].toInt() and 0xFF) shl 8) or (data[7].toInt() and 0xFF)

        var offset = 12
        repeat(qdCount) {
            offset = skipName(data, offset)
            if (offset < 0 || offset + 4 > data.size) {
                return DnsParsedResponse(rcode, emptyList())
            }
            offset += 4 // QTYPE + QCLASS
        }

        val ips = mutableListOf<String>()
        repeat(anCount) {
            offset = skipName(data, offset)
            if (offset < 0 || offset + 10 > data.size) {
                return DnsParsedResponse(rcode, ips)
            }
            val type = ((data[offset].toInt() and 0xFF) shl 8) or (data[offset + 1].toInt() and 0xFF)
            val rdLength = ((data[offset + 8].toInt() and 0xFF) shl 8) or (data[offset + 9].toInt() and 0xFF)
            offset += 10
            if (offset + rdLength > data.size) {
                return DnsParsedResponse(rcode, ips)
            }
            if (type == TYPE_A && rdLength == 4) {
                val ip = "${data[offset].toInt() and 0xFF}." +
                    "${data[offset + 1].toInt() and 0xFF}." +
                    "${data[offset + 2].toInt() and 0xFF}." +
                    "${data[offset + 3].toInt() and 0xFF}"
                ips.add(ip)
            }
            offset += rdLength
        }

        return DnsParsedResponse(rcode = rcode, ips = ips)
    }

    private fun skipName(data: ByteArray, start: Int): Int {
        var idx = start
        while (idx < data.size) {
            val len = data[idx].toInt() and 0xFF
            if (len == 0) return idx + 1
            if ((len and 0xC0) == 0xC0) return idx + 2
            idx += len + 1
        }
        return -1
    }
}

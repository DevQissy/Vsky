package com.devqissy.vsky

import com.devqissy.vsky.core.dns.DnsHealthStatus
import com.devqissy.vsky.core.dns.DnsWireCodec
import com.devqissy.vsky.core.dns.PoisonedDnsDetector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream

class PoisonedDnsTest {

    @Test
    fun detectsKnownPoisonedAndPrivateIps() {
        assertTrue(PoisonedDnsDetector.isPoisonedIp("10.10.34.34"))
        assertTrue(PoisonedDnsDetector.isPoisonedIp("10.10.34.35"))
        assertTrue(PoisonedDnsDetector.isPoisonedIp("127.0.0.1"))
        assertTrue(PoisonedDnsDetector.isPoisonedIp("0.0.0.0"))
        assertTrue(PoisonedDnsDetector.isPoisonedIp("192.168.1.1"))

        assertFalse(PoisonedDnsDetector.isPoisonedIp("142.250.185.78"))
        assertFalse(PoisonedDnsDetector.isPoisonedIp("149.154.167.99"))
        assertFalse(PoisonedDnsDetector.isPoisonedIp("1.1.1.1"))
    }

    @Test
    fun classifiesPoisonedAndCleanResponses() {
        val (poisonStatus, _) = PoisonedDnsDetector.classifyDomainResult(
            systemIps = listOf("10.10.34.35"),
            cleanIps = listOf("142.250.185.78"),
            systemRcode = DnsWireCodec.RCODE_NOERROR
        )
        assertEquals(DnsHealthStatus.POISONED, poisonStatus)

        val (cleanStatus, _) = PoisonedDnsDetector.classifyDomainResult(
            systemIps = listOf("142.250.185.78"),
            cleanIps = listOf("142.250.186.14"),
            systemRcode = DnsWireCodec.RCODE_NOERROR
        )
        assertEquals(DnsHealthStatus.CLEAN, cleanStatus)

        val (nxStatus, _) = PoisonedDnsDetector.classifyDomainResult(
            systemIps = emptyList(),
            cleanIps = listOf("149.154.167.99"),
            systemRcode = DnsWireCodec.RCODE_NXDOMAIN
        )
        assertEquals(DnsHealthStatus.POISONED, nxStatus)
    }

    @Test
    fun encodesAndParsesRfc1035Packet() {
        val query = DnsWireCodec.buildQuery("youtube.com", txId = 0x1234)
        assertTrue(query.size > 12)
        assertEquals(0x12, query[0].toInt() and 0xFF)
        assertEquals(0x34, query[1].toInt() and 0xFF)

        // Build a synthetic RFC-1035 response with 1 A record (10.10.34.35)
        val baos = ByteArrayOutputStream()
        val out = DataOutputStream(baos)
        out.writeShort(0x1234)
        out.writeShort(0x8180) // QR=1, RD=1, RA=1, RCODE=0
        out.writeShort(1)      // QDCOUNT=1
        out.writeShort(1)      // ANCOUNT=1
        out.writeShort(0)
        out.writeShort(0)
        // Question: youtube.com
        out.writeByte(7); out.writeBytes("youtube")
        out.writeByte(3); out.writeBytes("com")
        out.writeByte(0)
        out.writeShort(1); out.writeShort(1)
        // Answer: pointer to offset 12 (0xC00C), TYPE A, CLASS IN, TTL 60, RDLENGTH 4, 10.10.34.35
        out.writeShort(0xC00C)
        out.writeShort(1)
        out.writeShort(1)
        out.writeInt(60)
        out.writeShort(4)
        out.write(byteArrayOf(10, 10, 34, 35))
        out.flush()

        val parsed = DnsWireCodec.parseResponse(baos.toByteArray())
        assertEquals(0, parsed.rcode)
        assertEquals(listOf("10.10.34.35"), parsed.ips)
    }
}

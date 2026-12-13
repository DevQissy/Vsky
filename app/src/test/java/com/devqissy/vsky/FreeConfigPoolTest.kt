package com.devqissy.vsky

import com.devqissy.vsky.core.free.FreeConfigPoolManager
import com.devqissy.vsky.core.free.FreeSource
import com.devqissy.vsky.model.Protocol
import com.devqissy.vsky.model.VpnProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FreeConfigPoolTest {

    @Test
    fun prioritizesRealityAndHysteria2AndDeduplicatesAcrossSources() {
        val srcA = FreeSource("a", "Mahsa", "https://example.com/a", "https://cdn.example.com/a", maxSample = 2, priorityWeight = 100)
        val srcB = FreeSource("b", "Au1rxx", "https://example.com/b", "https://cdn.example.com/b", maxSample = 2, priorityWeight = 90)

        val plainSs = VpnProfile(name = "SS1", protocol = Protocol.SHADOWSOCKS, address = "1.1.1.1", port = 8388, password = "p")
        val reality = VpnProfile(name = "R1", protocol = Protocol.VLESS, address = "2.2.2.2", port = 443, uuid = "u1", security = "reality")
        val hy2 = VpnProfile(name = "H1", protocol = Protocol.HYSTERIA2, address = "3.3.3.3", port = 443, password = "h")
        val duplicateReality = reality.copy(id = "dup-id")

        val selected = FreeConfigPoolManager.selectSmartCandidates(
            listOf(
                srcA to listOf(plainSs, reality, hy2),
                srcB to listOf(duplicateReality, plainSs.copy(id = "ss2", address = "4.4.4.4"))
            )
        )

        assertEquals(3, selected.size)
        assertTrue(selected.all { it.isFreePool })
        assertEquals("[Mahsa] R1", selected[0].name)
        assertEquals("[Mahsa] H1", selected[1].name)
        assertEquals("[Au1rxx] SS1", selected[2].name)
    }

    @Test
    fun curatedSourcesAllHaveMirrorFallbacksAndStandbyTargetIsThree() {
        assertEquals(3, FreeConfigPoolManager.STANDBY_TARGET_COUNT)
        assertTrue(FreeConfigPoolManager.CURATED_SOURCES.size >= 5)
        assertTrue(FreeConfigPoolManager.CURATED_SOURCES.all {
            it.rawUrl.startsWith("https://raw.githubusercontent.com/") &&
                it.mirrorUrl.startsWith("https://cdn.jsdelivr.net/gh/")
        })
    }

    @Test
    fun popFastestStandbyRespectsFullExcludeSet() {
        FreeConfigPoolManager.clearStandbyPool()
        val p1 = VpnProfile(name = "A", protocol = Protocol.VLESS, address = "1.1.1.1", port = 443, uuid = "u1", pingMs = 120)
        val p2 = VpnProfile(name = "B", protocol = Protocol.VLESS, address = "2.2.2.2", port = 443, uuid = "u2", pingMs = 180)
        val p3 = VpnProfile(name = "C", protocol = Protocol.VLESS, address = "3.3.3.3", port = 443, uuid = "u3", pingMs = 240)
        FreeConfigPoolManager.addStandbyForTest(p1)
        FreeConfigPoolManager.addStandbyForTest(p2)
        FreeConfigPoolManager.addStandbyForTest(p3)

        val picked = FreeConfigPoolManager.popFastestStandby(setOf(p1.fingerprintKey(), p2.fingerprintKey()))
        assertEquals("C", picked?.name)
        FreeConfigPoolManager.clearStandbyPool()
    }
}

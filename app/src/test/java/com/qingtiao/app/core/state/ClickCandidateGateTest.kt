package com.qingtiao.app.core.state

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ClickCandidateGateTest {
    private val gate = ClickCandidateGate(settleMs = 120L, maxDistancePx = 32f)

    @Test
    fun waitsForStableSecondDetection() {
        assertFalse(gate.onDetected("跳过", 980f, 160f, now = 0L))
        assertFalse(gate.onDetected("跳过", 982f, 162f, now = 100L))
        assertTrue(gate.onDetected("跳过", 981f, 161f, now = 120L))
    }

    @Test
    fun differentKeywordRestartsWindow() {
        assertFalse(gate.onDetected("跳过", 980f, 160f, now = 0L))
        assertFalse(gate.onDetected("关闭", 980f, 160f, now = 200L))
        assertFalse(gate.onDetected("关闭", 980f, 160f, now = 250L))
        assertTrue(gate.onDetected("关闭", 980f, 160f, now = 320L))
    }

    @Test
    fun largePositionChangeRestartsWindow() {
        assertFalse(gate.onDetected("跳过", 980f, 160f, now = 0L))
        assertFalse(gate.onDetected("跳过", 900f, 160f, now = 200L))
        assertFalse(gate.onDetected("跳过", 900f, 160f, now = 250L))
        assertTrue(gate.onDetected("跳过", 900f, 160f, now = 320L))
    }
}

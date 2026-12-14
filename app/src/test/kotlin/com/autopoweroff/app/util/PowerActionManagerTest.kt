package com.autopoweroff.app.util

import com.autopoweroff.app.data.PowerOffMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PowerActionManagerTest {

    @Test
    fun powerOffModes_haveTitlesDescriptionsAndRequirements() {
        for (mode in PowerOffMode.entries) {
            assertTrue(mode.title.isNotBlank())
            assertTrue(mode.description.isNotBlank())
            // Every mode needs exactly one of accessibility or root.
            assertTrue(mode.needsAccessibility xor mode.needsRoot)
        }
        assertTrue(PowerOffMode.ROOT_SHUTDOWN.needsRoot)
        assertFalse(PowerOffMode.ACCESSIBILITY_POWER_OFF.needsRoot)
    }

    @Test
    fun failureResult_keepsReason() {
        val failure = PowerActionManager.ExecutionResult.Failure("Accessibility service is off")
        assertEquals("Accessibility service is off", failure.reason)
    }
}

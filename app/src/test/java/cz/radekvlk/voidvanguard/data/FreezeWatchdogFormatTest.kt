package cz.radekvlk.voidvanguard.data

import org.junit.Assert.assertEquals
import org.junit.Test

class FreezeWatchdogFormatTest {

    @Test
    fun `exitReasonName maps known Android 11+ exit reason codes cleanly`() {
        assertEquals("EXIT_SELF", FreezeWatchdog.exitReasonName(1))
        assertEquals("LOW_MEMORY", FreezeWatchdog.exitReasonName(3))
        assertEquals("CRASH", FreezeWatchdog.exitReasonName(4))
        assertEquals("CRASH_NATIVE", FreezeWatchdog.exitReasonName(5))
        assertEquals("ANR", FreezeWatchdog.exitReasonName(6))
        assertEquals("USER_REQUESTED", FreezeWatchdog.exitReasonName(10))
        assertEquals("FREEZER", FreezeWatchdog.exitReasonName(14))
        assertEquals("REASON_99", FreezeWatchdog.exitReasonName(99))
    }
}

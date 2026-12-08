package com.aura.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class RecorderTest {
    @Test
    fun recordsAppAndTapsButNotPinDigits() {
        val r = Recorder()
        r.inApp("Settings")
        r.tap("WLAN", null, null)
        r.inApp("Settings")
        r.tap("7", null, null)
        r.tap(null, null, "a:id/more", long = true)
        assertEquals("launch Settings\nwait 1500\nclick text:WLAN\nlongclick id:more", r.script())
    }
}

package com.aura.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SafetyRulesTest {
    private val rules = SafetyRules.parse(
        """
        # comment
        deny * in com.*bank*
        allow click in com.android.settings
        ask type matching (?i)password|otp
        """.trimIndent(),
    )

    @Test
    fun firstMatchWins() {
        assertEquals(SafetyRules.Verdict.DENY, rules.decide("click", "Pay", "com.my.bank.app")?.verdict)
        assertEquals(SafetyRules.Verdict.ALLOW, rules.decide("click", "Wi-Fi", "com.android.settings")?.verdict)
        assertEquals(SafetyRules.Verdict.ASK, rules.decide("type", "Password field", "com.x")?.verdict)
    }

    @Test
    fun noMatchGivesNull() {
        assertNull(rules.decide("swipe", "up", "com.x"))
        assertNull(rules.decide("type", "name", "com.x"))
    }

    @Test
    fun badPatternLineIsDropped() {
        assertNull(SafetyRules.parse("deny click matching (").decide("click", "x", "p"))
    }

    @Test
    fun sensitiveAppsAreRecognised() {
        assertEquals(true, SafetyRules.sensitiveApp("com.paypal.android") != null)
        assertNull(SafetyRules.sensitiveApp("com.whatsapp"))
    }
}

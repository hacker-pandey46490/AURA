package com.aura.core.brain

import org.junit.Assert.assertTrue
import org.junit.Test

class ManualPromptTest {
    @Test
    fun containsInstructionsRequestAndChatNote() {
        val prompt = PlannerPrompt.manualPrompt("  open settings  ")
        assertTrue(prompt.contains("SCRIPT LANGUAGE"))
        assertTrue(prompt.contains("CHAT APP NOTE"))
        assertTrue(prompt.trimEnd().endsWith("USER REQUEST\nopen settings"))
    }

    @Test
    fun appNamesAreIncludedOnlyWhenGiven() {
        assertTrue(!PlannerPrompt.manualPrompt("x").contains("INSTALLED APPS"))
        assertTrue(PlannerPrompt.manualPrompt("x", listOf("YouTube")).contains("YouTube"))
    }
}

package com.ahmedbadr.myai

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CompactUserMessageTest {

    @Test
    fun blankOrShortMessagesDoNotOfferToggle() {
        assertFalse(shouldOfferCompactUserToggle(""))
        assertFalse(shouldOfferCompactUserToggle("   \n\t"))
        assertFalse(shouldOfferCompactUserToggle("A short message."))
    }

    @Test
    fun exactlyEightShortLinesDoNotOfferToggle() {
        val content = (1..8).joinToString("\n") { "Line $it" }

        assertFalse(shouldOfferCompactUserToggle(content))
    }

    @Test
    fun nineLinesOfferToggle() {
        val content = (1..9).joinToString("\n") { "Line $it" }

        assertTrue(shouldOfferCompactUserToggle(content))
    }

    @Test
    fun longSingleParagraphOffersToggle() {
        val content = "a".repeat(361)

        assertTrue(shouldOfferCompactUserToggle(content))
    }
}

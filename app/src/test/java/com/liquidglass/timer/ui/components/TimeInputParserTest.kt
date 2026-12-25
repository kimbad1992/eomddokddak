package com.liquidglass.timer.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TimeInputParserTest {

    @Test
    fun sanitizeDigitsStripsNonDigitsAndCapsAtTwo() {
        assertEquals("", TimeInputParser.sanitizeDigits(""))
        assertEquals("", TimeInputParser.sanitizeDigits("ab:cd"))
        assertEquals("7", TimeInputParser.sanitizeDigits("a7b"))
        assertEquals("12", TimeInputParser.sanitizeDigits("1234"))
        assertEquals("09", TimeInputParser.sanitizeDigits("09"))
    }

    @Test
    fun parseClampedHandlesEmptyValidAndOutOfRangeValues() {
        assertNull(TimeInputParser.parseClamped("", 23))
        assertNull(TimeInputParser.parseClamped("   ", 59))
        assertEquals(0, TimeInputParser.parseClamped("0", 23))
        assertEquals(7, TimeInputParser.parseClamped("07", 23))
        assertEquals(23, TimeInputParser.parseClamped("23", 23))
        assertEquals(23, TimeInputParser.parseClamped("29", 23))
        assertEquals(59, TimeInputParser.parseClamped("99", 59))
    }

    @Test
    fun formatTwoDigitsPadsSingleDigits() {
        assertEquals("00", TimeInputParser.formatTwoDigits(0))
        assertEquals("05", TimeInputParser.formatTwoDigits(5))
        assertEquals("19", TimeInputParser.formatTwoDigits(19))
        assertEquals("00", TimeInputParser.formatTwoDigits(-3))
    }
}

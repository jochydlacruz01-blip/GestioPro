package com.gestiopro.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class WhatsAppPhoneTest {
    @Test
    fun dominicanTenDigitNumbersReceiveCountryCodeOne() {
        assertEquals("18095551234", normalizeWhatsAppPhone("(809) 555-1234"))
        assertEquals("18295551234", normalizeWhatsAppPhone("829-555-1234"))
        assertEquals("18495551234", normalizeWhatsAppPhone("849 555 1234"))
    }

    @Test
    fun internationalNumberKeepsItsCountryCode() {
        assertEquals("18095551234", normalizeWhatsAppPhone("+1 809 555 1234"))
        assertEquals("34600111222", normalizeWhatsAppPhone("+34 600 111 222"))
    }

    @Test
    fun occasionalSaleWithoutPhoneUsesShareSheet() {
        assertEquals(true, shouldUseWhatsAppShareSheet(""))
        assertEquals(true, shouldUseWhatsAppShareSheet("   "))
        assertEquals(false, shouldUseWhatsAppShareSheet("8095551234"))
    }

    @Test
    fun rejectsNumbersOutsideWhatsappLengthRange() {
        assertThrows(IllegalArgumentException::class.java) { normalizeWhatsAppPhone("12345") }
        assertThrows(IllegalArgumentException::class.java) { normalizeWhatsAppPhone("1234567890123456") }
    }
}

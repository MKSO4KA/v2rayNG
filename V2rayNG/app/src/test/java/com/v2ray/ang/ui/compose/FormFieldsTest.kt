package com.v2ray.ang.ui.compose

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * Filtering of an editable dropdown's options by the typed text (upstream `6e3945ec`, #6390):
 * the subscription's proxy-chain fields offer profile names and must find a partly remembered one.
 */
class FormFieldsTest {
    private val names = listOf("123abc", "hk-hongkong", "Japan-Tokyo")

    @Test
    fun `blank query keeps every option`() {
        assertEquals(names, filterDropdownOptions(names, ""))
        assertEquals(names, filterDropdownOptions(names, "   "))
    }

    @Test
    fun `exact match keeps every option so the field still browses`() {
        assertEquals(names, filterDropdownOptions(names, "123abc"))
    }

    @Test
    fun `query from the middle matches`() {
        assertEquals(listOf("123abc"), filterDropdownOptions(names, "ab"))
    }

    @Test
    fun `every matching option is kept in its original order`() {
        assertEquals(listOf("123abc", "Japan-Tokyo"), filterDropdownOptions(names, "a"))
    }

    @Test
    fun `query ignores case`() {
        assertEquals(listOf("Japan-Tokyo"), filterDropdownOptions(names, "TOKYO"))
    }

    @Test
    fun `query is trimmed before matching`() {
        assertEquals(listOf("hk-hongkong"), filterDropdownOptions(names, " ng "))
    }

    @Test
    fun `unmatched query keeps nothing`() {
        assertEquals(emptyList<String>(), filterDropdownOptions(names, "zzz"))
    }
}

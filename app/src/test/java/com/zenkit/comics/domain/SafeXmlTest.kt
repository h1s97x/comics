package com.zenkit.comics.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SafeXmlTest {
    @Test
    fun `well formed xml is parsed`() {
        val document = SafeXml.parse("<?xml version=\"1.0\"?><root><child>值</child></root>")

        assertEquals("root", document?.documentElement?.nodeName)
        assertEquals("值", document?.getElementsByTagName("child")?.item(0)?.textContent)
    }

    @Test
    fun `predefined entities are still decoded`() {
        val document = SafeXml.parse("<root>a &amp; b &lt;c&gt;</root>")

        assertEquals("a & b <c>", document?.documentElement?.textContent)
    }

    @Test
    fun `doctype declarations are rejected`() {
        val internal = "<!DOCTYPE root [<!ENTITY x \"boom\">]><root>&x;</root>"
        val external = "<!DOCTYPE root SYSTEM \"http://example.com/x.dtd\"><root>boom</root>"

        assertNull(SafeXml.parse(internal))
        assertNull(SafeXml.parse(external))
    }

    @Test
    fun `blank and malformed input return null`() {
        assertNull(SafeXml.parse(""))
        assertNull(SafeXml.parse("   "))
        assertNull(SafeXml.parse("<root>"))
        assertNull(SafeXml.parse("not xml at all"))
    }
}

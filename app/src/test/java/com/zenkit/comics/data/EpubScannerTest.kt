package com.zenkit.comics.data

import kotlin.test.Test
import kotlin.test.assertEquals

class EpubScannerTest {
    @Test
    fun `relative references resolve against the base directory`() {
        assertEquals("OEBPS/images/a.jpg", EpubScanner.resolveArchivePath("images/a.jpg", "OEBPS"))
        assertEquals("OEBPS/images/a.jpg", EpubScanner.resolveArchivePath("./images/a.jpg", "OEBPS"))
        assertEquals("OEBPS/a.jpg", EpubScanner.resolveArchivePath("../a.jpg", "OEBPS/text"))
    }

    @Test
    fun `absolute references ignore the base directory`() {
        assertEquals("images/a.jpg", EpubScanner.resolveArchivePath("/images/a.jpg", "OEBPS/text"))
    }

    @Test
    fun `fragments and queries are stripped`() {
        assertEquals("OEBPS/a.jpg", EpubScanner.resolveArchivePath("a.jpg#page1", "OEBPS"))
        assertEquals("OEBPS/a.jpg", EpubScanner.resolveArchivePath("a.jpg?v=2", "OEBPS"))
    }

    @Test
    fun `percent escapes are decoded without touching plus`() {
        assertEquals("OEBPS/a b.jpg", EpubScanner.resolveArchivePath("a%20b.jpg", "OEBPS"))
        assertEquals("OEBPS/第1页.jpg", EpubScanner.resolveArchivePath("%E7%AC%AC1%E9%A1%B5.jpg", "OEBPS"))
        assertEquals("OEBPS/a+b.jpg", EpubScanner.resolveArchivePath("a+b.jpg", "OEBPS"))
    }

    @Test
    fun `references cannot escape the archive root`() {
        assertEquals("a.jpg", EpubScanner.resolveArchivePath("../../a.jpg", "OEBPS/text"))
        assertEquals("a.jpg", EpubScanner.resolveArchivePath("../../../../a.jpg", ""))
    }

    @Test
    fun `backslashes are unified`() {
        assertEquals("OEBPS/images/a.jpg", EpubScanner.resolveArchivePath("images\\a.jpg", "OEBPS"))
    }
}

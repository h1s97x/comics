package com.zenkit.comics.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PathInferenceTest {
    @Test
    fun `archive extension is stripped from title`() {
        assertEquals("My Comic", PathInference.inferTitle("My Comic.cbz"))
        assertEquals("My Comic", PathInference.inferTitle("My Comic.zip"))
        assertEquals("vol.1", PathInference.inferTitle("vol.1"))
    }

    @Test
    fun `folder paths use the leaf name`() {
        assertEquals("Some Dir", PathInference.inferTitle("C:\\books\\Some Dir"))
        assertEquals("Some Dir", PathInference.inferTitle("/storage/books/Some Dir/"))
    }

    @Test
    fun `saf primary prefix is stripped`() {
        assertEquals("Download", PathInference.inferTitle("primary:Download"))
    }

    @Test
    fun `blank names fall back to untitled`() {
        assertEquals(PathInference.UNTITLED, PathInference.inferTitle(""))
        assertEquals(PathInference.UNTITLED, PathInference.inferTitle("   "))
        assertEquals(PathInference.UNTITLED, PathInference.inferTitle("/"))
    }

    @Test
    fun `archive format is detected from extension`() {
        assertEquals(ComicFormat.ZIP, PathInference.archiveFormat("a.zip"))
        assertEquals(ComicFormat.CBZ, PathInference.archiveFormat("a.CBZ"))
        assertEquals(ComicFormat.ZIP, PathInference.archiveFormat("/books/a.Zip"))
    }

    @Test
    fun `unsupported archives return null`() {
        assertNull(PathInference.archiveFormat("a.rar"))
        assertNull(PathInference.archiveFormat("a.7z"))
        assertNull(PathInference.archiveFormat("a.epub"))
        assertNull(PathInference.archiveFormat("noext"))
        assertNull(PathInference.archiveFormat(".zip"))
        assertNull(PathInference.archiveFormat("a."))
    }
}

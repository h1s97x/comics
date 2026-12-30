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
        assertEquals(ComicFormat.RAR, PathInference.archiveFormat("a.rar"))
        assertEquals(ComicFormat.CBR, PathInference.archiveFormat("a.CBR"))
        assertEquals(ComicFormat.SEVEN_Z, PathInference.archiveFormat("a.7z"))
        assertEquals(ComicFormat.CB7, PathInference.archiveFormat("a.Cb7"))
        assertEquals(ComicFormat.EPUB, PathInference.archiveFormat("a.epub"))
    }

    @Test
    fun `unsupported archives return null`() {
        assertNull(PathInference.archiveFormat("a.pdf"))
        assertNull(PathInference.archiveFormat("a.mobi"))
        assertNull(PathInference.archiveFormat("a.azw3"))
        assertNull(PathInference.archiveFormat("noext"))
        assertNull(PathInference.archiveFormat(".zip"))
        assertNull(PathInference.archiveFormat("a."))
    }

    @Test
    fun `new archive extensions are stripped from title`() {
        assertEquals("My Comic", PathInference.inferTitle("My Comic.rar"))
        assertEquals("My Comic", PathInference.inferTitle("My Comic.7Z"))
        assertEquals("My Comic", PathInference.inferTitle("My Comic.epub"))
        assertEquals("vol.1", PathInference.inferTitle("vol.1"))
    }
}

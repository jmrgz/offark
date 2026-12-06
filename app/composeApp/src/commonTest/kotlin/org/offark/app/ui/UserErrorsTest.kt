package org.offark.app.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Plain error messages: technical texts are mapped to a few kinds the user understands. */
class UserErrorsTest {
    private fun check(kind: ErrorKind, vararg details: String) {
        for (d in details) assertEquals(kind, UserErrors.kind(d), d)
    }

    @Test
    fun spaceAndBigFiles() {
        check(
            ErrorKind.NO_SPACE,
            "cannot write zim/wiki.zim: write failed: ENOSPC (No space left on device)",
            "There is not enough space on the disk",
        )
        check(ErrorKind.TOO_BIG_FOR_DRIVE, "cannot write zim/x.zim: write failed: EFBIG (File too large)", "over 4 GB: the drive is FAT32, it needs exFAT")
    }

    @Test
    fun drivesAndFolders() {
        check(
            ErrorKind.DRIVE_REMOVED,
            "cannot write maps/x.pmtiles: write failed: EIO (I/O error)",
            "open failed: ENOENT (No such file or directory)",
            "Volume is not mounted: not mounted",
        )
        check(
            ErrorKind.CANT_WRITE,
            "no write access to the kit folder",
            "open failed: EACCES (Permission denied)",
            "java.lang.SecurityException: Permission Denial",
            "EROFS (Read-only file system)",
        )
    }

    @Test
    fun damagedFiles() {
        check(
            ErrorKind.DAMAGED,
            "SHA-256 mismatch",
            "signature does not match",
            "ZimFormatException: bad magic",
            "header checksum",
            "java.io.EOFException",
            "unexpected end of stream",
            "invalid JSON at line 3",
        )
    }

    @Test
    fun networkAndServers() {
        check(
            ErrorKind.NO_CONNECTION,
            "java.net.UnknownHostException: Unable to resolve host \"download.kiwix.org\"",
            "java.net.SocketTimeoutException: timeout",
            "javax.net.ssl.SSLHandshakeException: connection closed",
            "Connection reset",
            "cut",
        )
        check(ErrorKind.SERVER, "HTTP 503", "http 404 for https://example.org/x", "Service Unavailable", "server error 502")
    }

    @Test
    fun anythingElseIsOther() {
        check(ErrorKind.OTHER, "", "   ", "IllegalStateException", "execute failed")
        assertEquals(ErrorKind.OTHER, UserErrors.kind(null))
    }

    @Test
    fun shortWordsMatchOnlyAsWords() {
        // "eio" inside another word, "cut" inside "execute", "hash" inside "hashcache".
        assertEquals(ErrorKind.OTHER, UserErrors.kind("rodeio execute"))
        assertEquals(ErrorKind.OTHER, UserErrors.kind("hashcache rebuilt"))
    }

    @Test
    fun consoleTextsAreSentencesInBothLanguages() {
        for (k in ErrorKind.entries) for (es in listOf(true, false)) {
            val t = UserErrors.consoleText(k, es)
            assertTrue(t.isNotBlank() && t.endsWith("."), "$k $es: $t")
            assertTrue("%" !in t && "Exception" !in t, t)
        }
    }

    @Test
    fun detailIsTrimmedAndBounded() {
        assertEquals("", UserErrors.detail(null))
        assertEquals("x", UserErrors.detail("  x \n"))
        assertEquals(400, UserErrors.detail("a".repeat(1000)).length)
    }
}

package org.offark.app.ui

/**
 * Plain error messages (owner's decision, pre-release review): the user reads one short sentence about what
 * happened, picked from the kind of error; the technical text (exception message, path, HTTP code) stays
 * behind "Más información" ([ErrorNote]) or, in the PC console, on a secondary line.
 */
enum class ErrorKind {
    /** The phone, drive or card is full. */
    NO_SPACE,
    /** A file over 4 GB on a FAT32 drive. */
    TOO_BIG_FOR_DRIVE,
    /** The drive or card went away (unplugged, unmounted, I/O error). */
    DRIVE_REMOVED,
    /** The folder cannot be written (permission lost, read-only). */
    CANT_WRITE,
    /** The file arrived damaged or did not pass the check (size, hash, signature, format). */
    DAMAGED,
    /** No internet, or the connection was cut. */
    NO_CONNECTION,
    /** The download server answered with an error or is not reachable. */
    SERVER,
    OTHER,
}

object UserErrors {
    // Substrings (exception class names and messages run words together: "SSLHandshakeException").
    private val noSpace = listOf("enospc", "no space", "not enough space", "disk full", "insufficient space", "no_space")
    private val tooBig = listOf("efbig", "too large", "exfat", "fat32")
    private val removed = listOf(
        "i/o error", "enodev", "enxio", "no such device", "unmounted", "not mounted", "unplugged", "ejected", "enoent",
        "no such file",
    )
    private val cantWrite = listOf(
        "eacces", "eperm", "erofs", "permission denied", "read-only", "read only", "write access", "cannot write",
        "securityexception", "not writable", "cannot create",
    )
    private val damaged = listOf(
        "sha-256", "sha256", "checksum", "damaged", "corrupt", "zimformat", "bad magic", "truncated", "short file",
        "unexpected end", "eofexception", "signature", "not an index", "trailer", "bad counts", "too small", "size mismatch",
        "wrong size", "malformed", "invalid json",
    )
    private val network = listOf(
        "unknownhost", "unable to resolve host", "connectexception", "failed to connect", "network is unreachable", "enetunreach",
        "timeout", "timed out", "connection reset", "econnreset", "econnrefused", "connection refused", "no network", "no internet",
        "sslhandshake", "sslexception", "socketexception", "broken pipe", "connection abort",
    )
    // Whole words only (short, or common inside other words).
    private val removedWords = listOf("eio", "removed")
    private val damagedWords = listOf("eof", "hash", "damaged")
    private val networkWords = listOf("cut", "offline")
    private val server = Regex("""\bhttp\s*[45]\d\d\b|\bserver\b|\b5\d\d\b|service unavailable|bad gateway|not found|\b404\b""")

    /** Kind of a technical error text (exception message, our own reason codes). Order matters: the most specific first. */
    fun kind(detail: String?): ErrorKind {
        val d = detail?.lowercase()?.trim().orEmpty()
        if (d.isEmpty()) return ErrorKind.OTHER
        return when {
            noSpace.any { it in d } -> ErrorKind.NO_SPACE
            tooBig.any { it in d } -> ErrorKind.TOO_BIG_FOR_DRIVE
            removed.any { it in d } || removedWords.any { word(d, it) } -> ErrorKind.DRIVE_REMOVED
            cantWrite.any { it in d } -> ErrorKind.CANT_WRITE
            damaged.any { it in d } || damagedWords.any { word(d, it) } -> ErrorKind.DAMAGED
            network.any { it in d } || networkWords.any { word(d, it) } -> ErrorKind.NO_CONNECTION
            server.containsMatchIn(d) -> ErrorKind.SERVER
            else -> ErrorKind.OTHER
        }
    }

    /** [w] in [d] as a whole word (so "eio" does not match "rodeio" and "cut" does not match "execute"). */
    private fun word(d: String, w: String): Boolean {
        var i = d.indexOf(w)
        while (i >= 0) {
            val before = i == 0 || !d[i - 1].isLetterOrDigit()
            val after = i + w.length >= d.length || !d[i + w.length].isLetterOrDigit()
            if (before && after) return true
            i = d.indexOf(w, i + 1)
        }
        return false
    }

    /**
     * The technical detail worth showing behind "Más información": empty when it adds nothing (blank, or
     * already a plain sentence of ours). Trimmed to a readable length.
     */
    fun detail(text: String?): String = text?.trim()?.take(400).orEmpty()

    /** Plain sentence for the PC console (the app uses the err_kind_* string resources). */
    fun consoleText(kind: ErrorKind, es: Boolean): String = when (kind) {
        ErrorKind.NO_SPACE -> if (es) "No queda espacio en el disco o pendrive." else "There is no space left on the disk or drive."
        ErrorKind.TOO_BIG_FOR_DRIVE -> if (es) "El archivo pasa de 4 GB y el pendrive está en FAT32: formatéalo en exFAT." else "The file is over 4 GB and the drive is FAT32: format it as exFAT."
        ErrorKind.DRIVE_REMOVED -> if (es) "No se encuentra el pendrive o disco. Comprueba que sigue conectado." else "The drive cannot be found. Check it is still connected."
        ErrorKind.CANT_WRITE -> if (es) "No se puede guardar en esa carpeta (¿protegida contra escritura?)." else "Cannot save in that folder (is it read-only?)."
        ErrorKind.DAMAGED -> if (es) "El archivo está dañado o incompleto: no ha pasado la comprobación." else "The file is damaged or incomplete: it did not pass the check."
        ErrorKind.NO_CONNECTION -> if (es) "Sin conexión a internet, o se ha cortado." else "No internet connection, or it was cut."
        ErrorKind.SERVER -> if (es) "El servidor de descarga no está disponible ahora. Prueba más tarde." else "The download server is not available right now. Try later."
        ErrorKind.OTHER -> if (es) "Algo ha fallado." else "Something went wrong."
    }
}

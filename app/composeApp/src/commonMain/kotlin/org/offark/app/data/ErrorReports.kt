package org.offark.app.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import org.offark.app.platform.KeyValueStore

/**
 * M9 «Informar de un error»: what a reader says is wrong in a guide, kept on the phone (there may be no internet for
 * weeks) and sent by e-mail when the reader chooses. Nothing leaves the phone by itself.
 */
@Serializable
data class ErrorReport(val guideId: String, val title: String, val lang: String, val text: String, val at: Long)

object ErrorReports {
    const val ADDRESS = "juanrororodriguez@gmail.com"
    private const val KEY = "reports.pending"
    private const val MAX = 50
    private const val MAX_TEXT = 2_000
    private val json = Json { ignoreUnknownKeys = true }

    fun all(): List<ErrorReport> =
        runCatching { json.decodeFromString(ListSerializer(ErrorReport.serializer()), KeyValueStore.get(KEY) ?: "[]") }.getOrDefault(emptyList())

    fun add(r: ErrorReport) {
        val clean = r.copy(text = r.text.trim().take(MAX_TEXT))
        if (clean.text.isEmpty()) return
        save((all() + clean).takeLast(MAX))
    }

    fun clear() = save(emptyList())

    private fun save(list: List<ErrorReport>) =
        KeyValueStore.put(KEY, if (list.isEmpty()) null else json.encodeToString(ListSerializer(ErrorReport.serializer()), list))

    /** The e-mail: one block per report, with what is needed to find the passage (guide id, language, version). */
    fun body(list: List<ErrorReport>, version: String, date: (Long) -> String): String = buildString {
        append("OffArk ").append(version).append("\n\n")
        list.forEach { r ->
            append("— ").append(r.title).append(" [").append(r.guideId).append(", ").append(r.lang).append("] ").append(date(r.at)).append('\n')
            append(r.text).append("\n\n")
        }
    }

    /** A mailto: link (RFC 6068: everything percent-encoded as UTF-8). */
    fun mailto(subject: String, body: String): String = "mailto:$ADDRESS?subject=" + enc(subject) + "&body=" + enc(body)

    private fun enc(s: String): String = buildString {
        for (b in s.encodeToByteArray()) {
            val c = b.toInt() and 0xFF
            if (c in 'A'.code..'Z'.code || c in 'a'.code..'z'.code || c in '0'.code..'9'.code || c.toChar() in "-._~") append(c.toChar())
            else append('%').append("0123456789ABCDEF"[c shr 4]).append("0123456789ABCDEF"[c and 15])
        }
    }
}

package org.offark.app.kit.pc

import java.io.BufferedReader
import java.io.PrintStream
import java.util.Locale
import org.offark.app.ui.ErrorKind
import org.offark.app.ui.UserErrors

/**
 * Console of the PC kit builder: plain Spanish or English lines, plus one progress line that is rewritten
 * in place (\r) on a terminal, or printed every [plainEveryMs] when the output goes to a file or a pipe.
 */
class PcConsole(
    private val out: PrintStream,
    val es: Boolean,
    private val input: BufferedReader? = null,
    private val tty: Boolean = System.console() != null,
    private val plainEveryMs: Long = 15_000,
) {
    fun t(es: String, en: String): String = if (this.es) es else en

    private var statusLen = 0
    private var lastPlain = 0L

    @Synchronized fun line(s: String = "") {
        clearStatus()
        out.println(s)
        out.flush()
    }

    /**
     * An error said plainly: [lead] (what failed) and the sentence for the kind of [detail]; the technical
     * text goes on a second, indented "Más información" line. [plain] replaces the sentence when the caller knows better.
     */
    @Synchronized fun problem(lead: String, detail: String?, indent: String = "", plain: String? = null) {
        val kind = UserErrors.kind(detail)
        val sentence = plain ?: if (kind == ErrorKind.OTHER && lead.isNotBlank()) "" else UserErrors.consoleText(kind, es)
        line(indent + lead + if (sentence.isEmpty()) "" else " $sentence")
        val d = UserErrors.detail(detail)
        if (d.isNotEmpty()) line(indent + "    " + t("Más información: ", "More info: ") + d)
    }

    @Synchronized fun status(s: String) {
        if (!tty) {
            val now = System.currentTimeMillis()
            if (now - lastPlain >= plainEveryMs) { lastPlain = now; out.println(s); out.flush() }
            return
        }
        val text = s.take(WIDTH)
        out.print("\r" + text + " ".repeat((statusLen - text.length).coerceAtLeast(0)))
        statusLen = text.length
        out.flush()
    }

    @Synchronized fun clearStatus() {
        if (statusLen > 0) { out.print("\r" + " ".repeat(statusLen) + "\r"); statusLen = 0 }
    }

    /** A question; null at end of input (no keyboard: scripted run, closed window). */
    fun ask(q: String): String? {
        clearStatus()
        out.print("$q ")
        out.flush()
        return input?.readLine()?.trim()
    }

    /** Yes/no question: Enter = [default]. */
    fun yesNo(q: String, default: Boolean): Boolean {
        val hint = if (default) t("[S/n]", "[Y/n]") else t("[s/N]", "[y/N]")
        while (true) {
            val a = ask("$q $hint")?.lowercase() ?: return default
            if (a.isEmpty()) return default
            if (a in YES) return true
            if (a in NO) return false
            line(t("  Responde s (sí) o n (no).", "  Answer y (yes) or n (no)."))
        }
    }

    fun bytes(b: Long): String = formatBytes(b, es)

    fun duration(seconds: Long): String = when {
        seconds < 60 -> t("menos de 1 min", "under 1 min")
        seconds < 3600 -> "${(seconds + 59) / 60} min"
        else -> "${seconds / 3600} h ${(seconds % 3600) / 60} min"
    }

    companion object {
        const val WIDTH = 110
        private val YES = setOf("s", "si", "sí", "y", "yes")
        private val NO = setOf("n", "no")

        /** "1,2 GB" (Spanish) / "1.2 GB": decimal units, as drives are sold. */
        fun formatBytes(b: Long, es: Boolean): String {
            val loc = if (es) Locale.forLanguageTag("es") else Locale.ENGLISH
            return when {
                b < 0 -> "?"
                b < 1_000_000 -> "%d KB".format(loc, (b + 999) / 1000)
                b < 1_000_000_000 -> "%.1f MB".format(loc, b / 1e6)
                else -> "%.1f GB".format(loc, b / 1e9)
            }
        }
    }
}

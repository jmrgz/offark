package org.offark.app.messages

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.offark.app.mesh.BoardAlertKind
import org.offark.app.platform.KeyValueStore

/**
 * Notifications for new board notices (owner, 21 nov 2026). A ringing phone can give away someone who
 * hides, so by default only what matters rings:
 *  - the author marked the notice urgent ("Que suene al recibirlo", default on for Peligro and Ayuda);
 *  - it names someone I am looking for (names saved from the board's search: "Avisarme si aparece").
 * The rest arrives as one silent, grouped line. The receiver's mode always wins over the author's wish.
 */
object BoardAlerts {
    enum class Mode(val key: String) { ALL("all"), URGENT("urgent"), NONE("none") }

    private const val KEY_MODE = "board.notify"
    private const val KEY_WATCH = "board.watch"
    const val MAX_WATCHED = 20

    var mode by mutableStateOf(Mode.entries.firstOrNull { it.key == KeyValueStore.get(KEY_MODE) } ?: Mode.ALL); private set
    var watched by mutableStateOf(KeyValueStore.get(KEY_WATCH)?.split('\n')?.filter { it.isNotBlank() } ?: emptyList()); private set

    fun updateMode(m: Mode) { mode = m; KeyValueStore.put(KEY_MODE, m.key) }

    fun watch(name: String) {
        val n = name.trim().take(80)
        if (n.length < 2 || watched.any { Tablon.fold(it) == Tablon.fold(n) }) return
        watched = (watched + n).takeLast(MAX_WATCHED); KeyValueStore.put(KEY_WATCH, watched.joinToString("\n"))
    }

    fun unwatch(name: String) { watched = watched - name; KeyValueStore.put(KEY_WATCH, watched.joinToString("\n")) }

    fun matchesWatched(text: String): Boolean = BoardAlertRules.matchesWatched(text, watched)

    /** What to notify for notices that just arrived from other phones. */
    fun classify(fresh: List<Tablon.Entry>) = BoardAlertRules.classify(fresh, mode, watched)
}

/** The pure rules (tests: no stored state). */
object BoardAlertRules {
    /** Every word of a watched name appears in the text (no case, no accents). */
    fun matchesWatched(text: String, names: List<String>): Boolean {
        val t = " " + Tablon.fold(text) + " "
        return names.any { n -> val w = Tablon.fold(n).split(' ').filter { it.isNotBlank() }; w.isNotEmpty() && w.all { " $it " in t } }
    }

    /** What to notify for notices that just arrived from other phones. */
    fun classify(
        fresh: List<Tablon.Entry>, m: BoardAlerts.Mode, names: List<String>,
    ): Pair<List<Pair<BoardAlertKind, String>>, Int> {
        if (m == BoardAlerts.Mode.NONE) return emptyList<Pair<BoardAlertKind, String>>() to 0
        val loud = ArrayList<Pair<BoardAlertKind, String>>()
        var quiet = 0
        for (e in fresh) {
            if (e.mine) continue
            val text = e.notice.category.emoji + " " + e.notice.text
            when {
                matchesWatched(e.notice.text, names) -> loud += BoardAlertKind.WATCHED to text
                e.notice.urgent -> loud += BoardAlertKind.URGENT to text
                m == BoardAlerts.Mode.ALL -> quiet++
            }
        }
        return loud to quiet
    }
}

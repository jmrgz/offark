package org.offark.app.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.offark.app.platform.KeyValueStore

/**
 * Home v3 (H2): "Seguir leyendo". Only the id of the last guide opened is kept (not sensitive, so
 * "Borrar mis datos" leaves it); Home hides the card, and forgets the id, if that guide no longer exists.
 * Forms (type "template", the Mi plan forms) are not recorded: they have their own place on Home.
 */
object ReadingHistory {
    private const val KEY = "home.lastGuide"

    var lastGuide by mutableStateOf(KeyValueStore.get(KEY)); private set

    fun opened(guide: Guide) {
        if (guide.type == "template" || guide.id == lastGuide) return
        lastGuide = guide.id
        KeyValueStore.put(KEY, guide.id)
    }

    /** The last guide if it still exists in [library]; a stale id is forgotten. */
    fun current(library: Library): Guide? {
        val id = lastGuide ?: return null
        val g = library.guide(id)
        if (g == null && library.guides.isNotEmpty()) { lastGuide = null; KeyValueStore.put(KEY, null) }
        return g
    }
}

/** The five steps of "Tu preparación" on Home, in display order. */
enum class ReadyStep { KIT, MEDICAL, PLAN, CONTACTS, MAP }

/**
 * "Tu preparación" (Home v3): what is already prepared, computed from real state only, without
 * decrypting anything (Mi plan forms keep a plain "last updated" timestamp per form, see [PlanStore.updated]).
 *
 * - KIT: a Mi kit catalogue was read ([Kit.state] READY).
 * - MEDICAL: the "Salud de la familia" form (source of the Ficha médica) has some data.
 * - PLAN: the family plan form ("Plan familiar") has some data.
 * - CONTACTS: the "Contactos de emergencia" form has some data (also feeds the Ficha médica).
 * - MAP: at least one map zone is installed on the phone (the bundled world map does not count).
 */
data class Readiness(val done: Set<ReadyStep>) {
    val count: Int get() = done.size
    val total: Int get() = ReadyStep.entries.size
    val complete: Boolean get() = count == total
    fun isDone(step: ReadyStep) = step in done

    companion object {
        fun compute(kitReady: Boolean, filledForms: Set<String>, planFormId: String?, zonesInstalled: Int): Readiness =
            Readiness(buildSet {
                if (kitReady) add(ReadyStep.KIT)
                if (MedicalCardData.HEALTH_PLAN in filledForms) add(ReadyStep.MEDICAL)
                if (planFormId != null && planFormId in filledForms) add(ReadyStep.PLAN)
                if (MedicalCardData.CONTACTS_PLAN in filledForms) add(ReadyStep.CONTACTS)
                if (zonesInstalled > 0) add(ReadyStep.MAP)
            })
    }
}

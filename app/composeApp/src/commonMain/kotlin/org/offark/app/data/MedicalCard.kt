package org.offark.app.data

import androidx.compose.runtime.mutableStateOf
import org.offark.app.platform.KeyValueStore

/**
 * "Ficha médica" (ICE card, F35): a read-only view built from two Mi plan forms, decrypted on
 * the device only — salud-familia (one entry per person) and contactos-emergencia. Nothing is
 * stored separately and nothing leaves the device.
 */
data class MedPerson(
    val name: String,
    val birth: String,
    val bloodType: String,
    val allergies: String,
    val conditions: String,
    val meds: String,
    val medsCold: Boolean,
    val devices: String,
    val doctor: String,
    val doctorPhone: String,
    val notes: String,
) {
    val isEmpty: Boolean
        get() = listOf(name, birth, bloodType, allergies, conditions, meds, devices, doctor, doctorPhone, notes).all { it.isBlank() } && !medsCold
}

data class MedContact(val name: String, val relation: String, val phone: String, val phone2: String) {
    val isEmpty: Boolean get() = listOf(name, relation, phone, phone2).all { it.isBlank() }
}

data class MedicalCard(
    val people: List<MedPerson>,
    val contacts: List<MedContact>,
    /** "Número de emergencias" typed in Contactos; the UI falls back to the selected country's number. */
    val emergencyNumber: String,
    val updated: Long?,
    val sample: Boolean = false,
) {
    val isEmpty: Boolean get() = people.isEmpty() && contacts.isEmpty() && emergencyNumber.isBlank()
}

object MedicalCardData {
    const val HEALTH_PLAN = "mi_plan-salud-familia"
    const val CONTACTS_PLAN = "mi_plan-contactos-emergencia"
    private const val LOCKSCREEN = "ficha.lockscreen"

    /** Settings: show the card activity over the lock screen (default OFF). */
    private val lockState by lazy { mutableStateOf(KeyValueStore.get(LOCKSCREEN) == "1") } // lazy: build() is unit-tested
    val showOnLockScreen: Boolean get() = lockState.value

    fun updateShowOnLockScreen(value: Boolean) {
        lockState.value = value
        KeyValueStore.put(LOCKSCREEN, if (value) "1" else null)
    }

    suspend fun load(): MedicalCard = build(PlanStore.load(HEALTH_PLAN), PlanStore.load(CONTACTS_PLAN))

    /** Pure mapping from the stored forms (field keys of the forms in content/es/mi_plan/ and content/en/mi_plan/). */
    fun build(health: StoredPlan?, contacts: StoredPlan?): MedicalCard {
        fun Map<String, String>.v(k: String) = this[k]?.trim().orEmpty()
        val people = health?.lists?.get("list:name").orEmpty().map { p ->
            MedPerson(
                name = p.v("name"), birth = p.v("birth_date"), bloodType = p.v("blood_type"),
                allergies = p.v("allergies"), conditions = p.v("conditions"), meds = p.v("meds"),
                medsCold = p["meds_cold"] == "true", devices = p.v("devices"),
                doctor = p.v("doctor"), doctorPhone = p.v("doctor_phone"), notes = p.v("notes"),
            )
        }.filterNot { it.isEmpty }
        val contactList = contacts?.lists?.get("list:name").orEmpty().map { c ->
            MedContact(c.v("name"), c.v("relation"), c.v("phone"), c.v("phone2"))
        }.filterNot { it.isEmpty }
        val updated = listOfNotNull(
            health?.updated?.takeIf { !health.isEmpty }, contacts?.updated?.takeIf { !contacts.isEmpty },
        ).maxOrNull()
        return MedicalCard(people, contactList, contacts?.values?.v("emergency_number").orEmpty(), updated)
    }

    /** Made-up example ("Ver un ejemplo"), never stored. */
    fun sample(lang: String): MedicalCard = if (lang == "es") MedicalCard(
        people = listOf(
            MedPerson("Ana García López", "12/03/1958", "A+", "Penicilina\nPicadura de avispa", "Diabetes tipo 2\nHipertensión",
                "Metformina 850 mg, desayuno y cena\nEnalapril 10 mg, por la mañana", true, "Gafas de cerca", "Dra. Ruiz (centro de salud)", "900 000 000", ""),
            MedPerson("Leo García", "05/09/2017", "", "Frutos secos (anafilaxia): lleva autoinyector", "Asma", "Salbutamol inhalador si le falta el aire", false, "", "", "", ""),
        ),
        contacts = listOf(
            MedContact("Marta López", "Hija", "600 000 001", ""),
            MedContact("Juan Pérez", "Vecino (tiene llave)", "600 000 002", "910 000 003"),
        ),
        emergencyNumber = "112", updated = null, sample = true,
    ) else MedicalCard(
        people = listOf(
            MedPerson("Ann Smith", "1958-03-12", "A+", "Penicillin\nWasp sting", "Type 2 diabetes\nHigh blood pressure",
                "Metformin 850 mg, breakfast and dinner\nEnalapril 10 mg, morning", true, "Reading glasses", "Dr Brown (health centre)", "000 000 0000", ""),
            MedPerson("Leo Smith", "2017-09-05", "", "Nuts (anaphylaxis): carries an auto-injector", "Asthma", "Salbutamol inhaler if short of breath", false, "", "", "", ""),
        ),
        contacts = listOf(
            MedContact("Mary Smith", "Daughter", "000 000 0001", ""),
            MedContact("John Doe", "Neighbour (has a key)", "000 000 0002", "000 000 0003"),
        ),
        emergencyNumber = "112", updated = null, sample = true,
    )
}

package org.offark.app.tools.algo

import kotlin.math.ceil

/**
 * Calculators of the "Calculadoras" tool (F32). The constants are the ones the guides use, so the
 * tool and the guides never disagree:
 *  - bleach: content/es/agua/potabilizar.md (5–6 %: 2 drops/L, 4 if turbid; ~8 %: 1–2 drops/L, 3 if turbid)
 *  - water: content/es/agua/cuanta-guardar.md (4 L per person and day)
 *  - food: content/es/comida/raciones.md (2,100 kcal per person and day; dry food ~3,500 kcal/kg)
 */
object Calcs {
    // --- bleach --------------------------------------------------------------------------------
    enum class Bleach(val dropsClear: Double, val dropsTurbid: Double) {
        PCT_5_6(2.0, 4.0),
        PCT_8(1.5, 3.0),
    }

    /** A drop of bleach is ~0.05 ml (20 drops per ml). */
    const val ML_PER_DROP = 0.05
    const val BLEACH_WAIT_MIN = 30

    data class BleachDose(val drops: Int, val ml: Double)

    fun bleach(liters: Double, kind: Bleach, turbid: Boolean): BleachDose {
        if (liters <= 0) return BleachDose(0, 0.0)
        val drops = ceil(liters * (if (turbid) kind.dropsTurbid else kind.dropsClear) - 1e-9).toInt()
        return BleachDose(drops, drops * ML_PER_DROP)
    }

    // --- rations -------------------------------------------------------------------------------
    const val WATER_L_PER_PERSON_DAY = 4.0
    const val KCAL_PER_PERSON_DAY = 2100.0
    const val DRY_FOOD_KCAL_PER_KG = 3500.0

    data class Rations(val waterL: Double, val kcal: Double, val dryFoodKg: Double)

    fun rations(people: Int, days: Int, waterPerDay: Double = WATER_L_PER_PERSON_DAY, kcalPerDay: Double = KCAL_PER_PERSON_DAY): Rations {
        val pd = people.coerceAtLeast(0).toDouble() * days.coerceAtLeast(0)
        val kcal = pd * kcalPerDay
        return Rations(pd * waterPerDay, kcal, ceil(kcal / DRY_FOOD_KCAL_PER_KG * 10 - 1e-9) / 10)
    }

    /** Days a stock lasts: [waterL] litres for [people]. */
    fun waterDays(waterL: Double, people: Int, waterPerDay: Double = WATER_L_PER_PERSON_DAY): Double =
        if (people <= 0 || waterPerDay <= 0) 0.0 else waterL / (people * waterPerDay)

    // --- batteries -----------------------------------------------------------------------------
    /** Nominal cell voltage printed on power banks (their mAh figure is at 3.6–3.7 V). */
    const val CELL_V = 3.7
    /** Phone batteries: nominal ~3.85 V. */
    const val PHONE_V = 3.85
    /**
     * Share of a power bank's rated energy that ends up in a phone battery (boost converter + charging
     * losses). Measured power banks usually deliver 60–70 %; 0.65 is a middle value.
     */
    const val POWERBANK_EFFICIENCY = 0.65

    fun wh(mAh: Double, volts: Double = CELL_V): Double = mAh * volts / 1000

    data class Autonomy(
        /** Usable energy (Wh). */
        val usableWh: Double,
        /** Hours running a device that uses [deviceW] watts (null if not given). */
        val hours: Double?,
        /** Full phone charges for a [phoneMah] phone (null if not given). */
        val phoneCharges: Double?,
    )

    fun autonomy(capacityWh: Double, efficiency: Double = POWERBANK_EFFICIENCY, deviceW: Double? = null, phoneMah: Double? = null): Autonomy {
        val usable = (capacityWh * efficiency).coerceAtLeast(0.0)
        return Autonomy(
            usable,
            deviceW?.takeIf { it > 0 }?.let { usable / it },
            phoneMah?.takeIf { it > 0 }?.let { usable / wh(it, PHONE_V) },
        )
    }

    // --- units ---------------------------------------------------------------------------------
    enum class Unit(val group: Int) { C(0), F(0), KM(1), MI(1), L(2), GAL(2), KG(3), LB(3), M(4), FT(4) }

    /** US liquid gallon. */
    const val L_PER_GAL = 3.785411784
    const val KM_PER_MI = 1.609344
    const val KG_PER_LB = 0.45359237
    const val M_PER_FT = 0.3048

    /** The other unit of each pair. */
    fun partner(u: Unit): Unit = when (u) {
        Unit.C -> Unit.F; Unit.F -> Unit.C
        Unit.KM -> Unit.MI; Unit.MI -> Unit.KM
        Unit.L -> Unit.GAL; Unit.GAL -> Unit.L
        Unit.KG -> Unit.LB; Unit.LB -> Unit.KG
        Unit.M -> Unit.FT; Unit.FT -> Unit.M
    }

    fun convert(v: Double, from: Unit): Double = when (from) {
        Unit.C -> v * 9 / 5 + 32
        Unit.F -> (v - 32) * 5 / 9
        Unit.KM -> v / KM_PER_MI
        Unit.MI -> v * KM_PER_MI
        Unit.L -> v / L_PER_GAL
        Unit.GAL -> v * L_PER_GAL
        Unit.KG -> v / KG_PER_LB
        Unit.LB -> v * KG_PER_LB
        Unit.M -> v / M_PER_FT
        Unit.FT -> v * M_PER_FT
    }
}

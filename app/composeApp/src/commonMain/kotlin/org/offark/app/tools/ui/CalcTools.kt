package org.offark.app.tools.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.offark.app.generated.resources.*
import org.offark.app.tools.algo.Calcs

private enum class CalcTab { BLEACH, RATIONS, BATTERY, UNITS, FEELS }

/**
 * "Calculadoras" (F32): bleach for water, rations, battery autonomy and unit conversions. Pure maths
 * in tools/algo/Calcs.kt (constants shared with the guides); works the same in the browser.
 * [initial] comes from `tool:calculadoras?v=lejia|raciones|bateria|unidades`.
 */
@Composable
fun CalculatorsTool(initial: String?, onLink: (String) -> Unit) {
    var tab by remember {
        mutableStateOf(
            when (initial?.lowercase()) {
                "raciones", "rations", "agua", "water", "comida", "food" -> CalcTab.RATIONS
                "bateria", "battery", "powerbank" -> CalcTab.BATTERY
                "unidades", "units" -> CalcTab.UNITS
                "sensacion", "sensacion-termica", "feels-like", "wind-chill", "frio", "calor", "heat" -> CalcTab.FEELS
                else -> CalcTab.BLEACH
            },
        )
    }
    ToolColumn {
        ChoiceChips(
            listOf(
                CalcTab.BLEACH to stringResource(Res.string.calc_tab_bleach),
                CalcTab.RATIONS to stringResource(Res.string.calc_tab_rations),
                CalcTab.BATTERY to stringResource(Res.string.calc_tab_battery),
                CalcTab.UNITS to stringResource(Res.string.calc_tab_units),
                CalcTab.FEELS to stringResource(Res.string.calc_tab_feels),
            ),
            tab, { tab = it },
        )
        HorizontalDivider()
        when (tab) {
            CalcTab.BLEACH -> BleachCalc(onLink)
            CalcTab.RATIONS -> RationsCalc()
            CalcTab.BATTERY -> BatteryCalc()
            CalcTab.UNITS -> UnitsCalc()
            CalcTab.FEELS -> FeelsCalc()
        }
    }
}

@Composable
private fun BleachCalc(onLink: (String) -> Unit) {
    var liters by remember { mutableStateOf("5") }
    var kind by remember { mutableStateOf(Calcs.Bleach.PCT_5_6) }
    var turbid by remember { mutableStateOf(false) }
    NumberField(liters, { liters = it }, stringResource(Res.string.bleach_liters))
    Text(stringResource(Res.string.bleach_conc), style = MaterialTheme.typography.titleSmall)
    ChoiceChips(listOf(Calcs.Bleach.PCT_5_6 to stringResource(Res.string.bleach_5), Calcs.Bleach.PCT_8 to stringResource(Res.string.bleach_8)), kind, { kind = it })
    ChoiceChips(listOf(false to stringResource(Res.string.bleach_clear), true to stringResource(Res.string.bleach_turbid)), turbid, { turbid = it })
    val l = parseNum(liters)
    if (l != null && l > 0) {
        val dose = Calcs.bleach(l, kind, turbid)
        BigValue(stringResource(Res.string.bleach_result_drops, dose.drops.toString()))
        if (dose.drops >= 20) Text(stringResource(Res.string.bleach_result_ml, num(dose.ml, 1)), style = MaterialTheme.typography.titleMedium)
    }
    NoteCard(stringResource(Res.string.bleach_wait))
    val label = stringResource(Res.string.calc_tab_bleach)
    OutlinedButton(onClick = { onLink("tool:temporizador?min=${Calcs.BLEACH_WAIT_MIN}&label=" + urlEncode(label)) }) {
        Icon(painterResource(Res.drawable.tool_timer), null, modifier = Modifier.size(18.dp))
        Text("  " + stringResource(Res.string.bleach_timer))
    }
    NoteCard(stringResource(Res.string.bleach_only), warning = true)
}

@Composable
private fun RationsCalc() {
    var people by remember { mutableStateOf("2") }
    var days by remember { mutableStateOf("3") }
    var have by remember { mutableStateOf("") }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        NumberField(people, { people = it.filter { c -> c.isDigit() } }, stringResource(Res.string.rations_people), modifier = Modifier.weight(1f))
        NumberField(days, { days = it.filter { c -> c.isDigit() } }, stringResource(Res.string.rations_days), modifier = Modifier.weight(1f))
    }
    val p = people.toIntOrNull() ?: 0
    val d = days.toIntOrNull() ?: 0
    if (p > 0 && d > 0) {
        val r = Calcs.rations(p, d)
        Text(stringResource(Res.string.rations_water, num(r.waterL)), style = MaterialTheme.typography.headlineSmall)
        Text(stringResource(Res.string.rations_kcal, num(r.kcal)), style = MaterialTheme.typography.headlineSmall)
        Text(stringResource(Res.string.rations_dry, num(r.dryFoodKg, 1)), style = MaterialTheme.typography.titleMedium)
    }
    Text(stringResource(Res.string.rations_basis), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    HorizontalDivider()
    NumberField(have, { have = it }, stringResource(Res.string.rations_have))
    val h = parseNum(have)
    if (h != null && h > 0 && p > 0) Text(stringResource(Res.string.rations_lasts, num(Calcs.waterDays(h, p), 1)), style = MaterialTheme.typography.headlineSmall)
}

@Composable
private fun BatteryCalc() {
    var unitWh by remember { mutableStateOf(false) }
    var capacity by remember { mutableStateOf("10000") }
    var phone by remember { mutableStateOf("4000") }
    var device by remember { mutableStateOf("3") }
    ChoiceChips(listOf(false to stringResource(Res.string.battery_unit_mah), true to stringResource(Res.string.battery_unit_wh)), unitWh, { unitWh = it })
    NumberField(capacity, { capacity = it }, stringResource(if (unitWh) Res.string.battery_capacity_wh else Res.string.battery_capacity))
    NumberField(phone, { phone = it }, stringResource(Res.string.battery_phone))
    NumberField(device, { device = it }, stringResource(Res.string.battery_device), supporting = stringResource(Res.string.battery_device_hint))
    val cap = parseNum(capacity)
    if (cap != null && cap > 0) {
        val wh = if (unitWh) cap else Calcs.wh(cap)
        val a = Calcs.autonomy(wh, deviceW = parseNum(device), phoneMah = parseNum(phone))
        Text(stringResource(Res.string.battery_usable, num(a.usableWh, 1)), style = MaterialTheme.typography.titleMedium)
        a.phoneCharges?.let { Text(stringResource(Res.string.battery_charges, num(it, 1)), style = MaterialTheme.typography.headlineSmall) }
        a.hours?.let { Text(stringResource(Res.string.battery_hours, (parseNum(device) ?: 0.0).let { w -> num(w, if (w % 1.0 == 0.0) 0 else 1) }, num(it, 1)), style = MaterialTheme.typography.headlineSmall) }
    }
    NoteCard(stringResource(Res.string.battery_note))
}

@Composable
private fun UnitsCalc() {
    var value by remember { mutableStateOf("1") }
    var from by remember { mutableStateOf(Calcs.Unit.C) }
    fun sym(u: Calcs.Unit) = when (u) {
        Calcs.Unit.C -> "°C"; Calcs.Unit.F -> "°F"; Calcs.Unit.KM -> "km"; Calcs.Unit.MI -> "mi"
        Calcs.Unit.L -> "L"; Calcs.Unit.GAL -> "gal"; Calcs.Unit.KG -> "kg"; Calcs.Unit.LB -> "lb"
        Calcs.Unit.M -> "m"; Calcs.Unit.FT -> "ft"
    }
    ChoiceChips(Calcs.Unit.entries.map { it to sym(it) + " → " + sym(Calcs.partner(it)) }, from, { from = it })
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        NumberField(value, { value = it }, stringResource(Res.string.units_value) + " (" + sym(from) + ")", modifier = Modifier.weight(1f), signed = true)
    }
    val v = parseNum(value)
    if (v != null) BigValue(num(Calcs.convert(v, from), 2), sym(Calcs.partner(from)))
    OutlinedButton(onClick = {
        val r = v?.let { Calcs.convert(it, from) }
        from = Calcs.partner(from)
        if (r != null) value = num(r, 2)
    }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(Res.string.units_swap)) }
    Text(stringResource(Res.string.units_note), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Wind chill, heat index and the temperature at another altitude (FeelsLike). */
@Composable
private fun FeelsCalc() {
    var temp by remember { mutableStateOf("-5") }
    var wind by remember { mutableStateOf("30") }
    var hum by remember { mutableStateOf("50") }
    NumberField(temp, { temp = it }, stringResource(Res.string.feels_temp), signed = true)
    NumberField(wind, { wind = it }, stringResource(Res.string.feels_wind), supporting = stringResource(Res.string.feels_wind_hint))
    NumberField(hum, { hum = it }, stringResource(Res.string.feels_hum))
    val t = parseNum(temp)
    if (t != null) {
        val wc = parseNum(wind)?.let { org.offark.app.tools.algo.FeelsLike.windChill(t, it) }
        val hi = parseNum(hum)?.takeIf { it in 0.0..100.0 }?.let { org.offark.app.tools.algo.FeelsLike.heatIndex(t, it) }
        when {
            wc != null -> {
                Text(stringResource(Res.string.feels_result, num(wc, 0)), style = MaterialTheme.typography.headlineSmall)
                org.offark.app.tools.algo.FeelsLike.coldBand(wc)?.let { b ->
                    NoteCard(stringResource(when (b) {
                        org.offark.app.tools.algo.FeelsLike.Cold.COLD -> Res.string.feels_cold
                        org.offark.app.tools.algo.FeelsLike.Cold.FROSTBITE_30MIN -> Res.string.feels_frost30
                        org.offark.app.tools.algo.FeelsLike.Cold.FROSTBITE_10MIN -> Res.string.feels_frost10
                        org.offark.app.tools.algo.FeelsLike.Cold.FROSTBITE_5MIN -> Res.string.feels_frost5
                    }), warning = b != org.offark.app.tools.algo.FeelsLike.Cold.COLD)
                }
            }
            hi != null -> {
                Text(stringResource(Res.string.feels_result, num(hi, 0)), style = MaterialTheme.typography.headlineSmall)
                org.offark.app.tools.algo.FeelsLike.heatBand(hi)?.let { b ->
                    NoteCard(stringResource(when (b) {
                        org.offark.app.tools.algo.FeelsLike.Heat.CAUTION -> Res.string.feels_heat1
                        org.offark.app.tools.algo.FeelsLike.Heat.EXTREME_CAUTION -> Res.string.feels_heat2
                        org.offark.app.tools.algo.FeelsLike.Heat.DANGER -> Res.string.feels_heat3
                        org.offark.app.tools.algo.FeelsLike.Heat.EXTREME_DANGER -> Res.string.feels_heat4
                    }), warning = true)
                }
            }
            else -> Text(stringResource(Res.string.feels_none), style = MaterialTheme.typography.bodyMedium)
        }
    }
    HorizontalDivider()
    Text(stringResource(Res.string.feels_alt_title), style = MaterialTheme.typography.titleSmall)
    var here by remember { mutableStateOf("500") }
    var there by remember { mutableStateOf("2000") }
    NumberField(here, { here = it }, stringResource(Res.string.feels_alt_here))
    NumberField(there, { there = it }, stringResource(Res.string.feels_alt_there))
    val h1 = parseNum(here); val h2 = parseNum(there)
    if (t != null && h1 != null && h2 != null) {
        Text(stringResource(Res.string.feels_alt_result, num(org.offark.app.tools.algo.FeelsLike.atAltitude(t, h1, h2), 0)), style = MaterialTheme.typography.headlineSmall)
    }
    NoteCard(stringResource(Res.string.feels_note))
}

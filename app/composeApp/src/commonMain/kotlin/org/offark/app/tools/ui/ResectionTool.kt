package org.offark.app.tools.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import org.offark.app.generated.resources.*
import org.offark.app.maps.mine.CoordParse
import org.offark.app.maps.mine.MyMap
import org.offark.app.maps.mine.MyPoint
import org.offark.app.platform.nowMillis
import org.offark.app.tools.Device
import org.offark.app.tools.ToolsData
import org.offark.app.tools.algo.Angles
import org.offark.app.tools.algo.Coords
import org.offark.app.tools.algo.Resection
import kotlin.math.roundToInt

/** Where am I without GPS (F87): bearings to two known places give my position. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ResectionTool() = ToolColumn {
    Text(stringResource(Res.string.rs_intro), style = MaterialTheme.typography.bodyLarge)
    LaunchedEffect(Unit) { runCatching { MyMap.ensureLoaded() } }
    // Live true heading (the declination from the last known place, else none)
    var heading by remember { mutableStateOf<Double?>(null) }
    val place = declinationPlace()
    val decl = remember(place?.lat, place?.lon) { place?.let { runCatching { fieldAt(it.lat, it.lon).declination }.getOrNull() } ?: 0.0 }
    if (Device.hasCompass()) LaunchedEffect(decl) { Device.compass().collect { heading = Angles.normalize(it.magneticAzimuth + decl) } }
    val west = westLetter()

    val coords = remember { arrayOf(mutableStateOf(""), mutableStateOf("")) }
    val bearings = remember { arrayOf(mutableStateOf(""), mutableStateOf("")) }
    for (i in 0..1) {
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(if (i == 0) Res.string.rs_place1 else Res.string.rs_place2), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                OutlinedTextField(coords[i].value, { coords[i].value = it }, label = { Text(stringResource(Res.string.rs_coords)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                val mine = MyMap.points
                if (mine.isNotEmpty()) {
                    var open by remember { mutableStateOf(false) }
                    Box {
                        OutlinedButton(onClick = { open = true }) { Text(stringResource(Res.string.rs_from_points)) }
                        DropdownMenu(open, { open = false }) {
                            mine.sortedBy { it.name.lowercase() }.forEach { p: MyPoint ->
                                DropdownMenuItem(text = { Text(p.name) }, onClick = { coords[i].value = Coords.toDecimal(p.lat, p.lon, 6); open = false })
                            }
                        }
                    }
                }
                NumberField(bearings[i].value, { bearings[i].value = it }, stringResource(Res.string.rs_bearing))
                val h = heading
                if (h != null) Button(onClick = { bearings[i].value = h.roundToInt().toString() }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(stringResource(Res.string.rs_take, h.roundToInt().toString(), Angles.cardinal(h, west)))
                }
            }
        }
    }
    val p1 = CoordParse.parse(coords[0].value); val p2 = CoordParse.parse(coords[1].value)
    val b1 = parseNum(bearings[0].value); val b2 = parseNum(bearings[1].value)
    if (p1 != null && p2 != null && b1 != null && b2 != null) {
        val fix = Resection.locate(p1.first, p1.second, b1, p2.first, p2.second, b2)
        if (fix == null) NoteCard(stringResource(Res.string.rs_no_cross), warning = true)
        else {
            Text(Coords.toDecimal(fix.lat, fix.lon, 5), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(stringResource(Res.string.rs_error, Coords.formatDistance(fix.errorM)), style = MaterialTheme.typography.bodyMedium)
            if (fix.crossingDeg < 30) NoteCard(stringResource(Res.string.rs_bad_angle, fix.crossingDeg.roundToInt().toString()), warning = true)
            var done by remember(fix) { mutableStateOf<String?>(null) }
            val savedName = stringResource(Res.string.rs_point_name)
            val usedMsg = stringResource(Res.string.rs_used)
            val savedMsg = stringResource(Res.string.rs_saved)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { ToolsData.setManualPlace(fix.lat, fix.lon, savedName + " " + Coords.toDecimal(fix.lat, fix.lon, 3)); done = usedMsg }) { Text(stringResource(Res.string.rs_use)) }
                OutlinedButton(onClick = {
                    MyMap.upsertPoint(MyPoint(id = MyMap.newId(), name = savedName, lat = fix.lat, lon = fix.lon, note = "±" + Coords.formatDistance(fix.errorM), created = nowMillis()))
                    done = savedMsg
                }) { Text(stringResource(Res.string.rs_save)) }
            }
            done?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
        }
    }
    NoteCard(stringResource(Res.string.rs_note))
}

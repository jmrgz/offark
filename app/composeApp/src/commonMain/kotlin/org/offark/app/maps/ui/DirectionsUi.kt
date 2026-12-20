package org.offark.app.maps.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.offark.app.data.AppSettings
import org.offark.app.generated.resources.*
import org.offark.app.maps.mine.RouteFollow
import org.offark.app.maps.route.Directions
import org.offark.app.tools.algo.Coords
import kotlin.math.roundToInt

private fun dirNum(s: String) = org.offark.app.data.localDecimal(s, AppSettings.effectiveLanguage)

@Composable
private fun duration(seconds: Double): String {
    val min = (seconds / 60).roundToInt().coerceAtLeast(1)
    return if (min < 60) stringResource(Res.string.dir_min, min) else stringResource(Res.string.dir_hours, min / 60, min % 60)
}

/** «Cómo llegar» (F81): the walking route to the target, bike and car estimates, the warning, and «Ir». */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DirectionsCard(
    modifier: Modifier, onGo: () -> Unit, onRetry: () -> Unit, onClose: () -> Unit,
    onFrom: (Double, Double) -> Unit = { _, _ -> },
) {
    val t = Directions.target ?: return
    val st = Directions.state
    val cs = MaterialTheme.colorScheme
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = cs.surfaceContainer),
        modifier = modifier.fillMaxWidth().widthIn(max = 520.dp).border(1.dp, cs.outlineVariant, RoundedCornerShape(16.dp)),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(Res.string.dir_title), style = MaterialTheme.typography.titleSmall)
                    Text("→ " + t.name, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Icon(
                    painterResource(Res.drawable.ic_close), stringResource(Res.string.usb_close),
                    modifier = Modifier.size(32.dp).clip(CircleShape).clickable(onClick = onClose).padding(4.dp),
                )
            }
            when (st) {
                null, Directions.State.WaitingGps -> if (Directions.pickingStart) {
                    Text(stringResource(Res.string.dir_picking), style = MaterialTheme.typography.bodyMedium, color = cs.primary)
                    TextButton(onClick = { Directions.pickingStart = false }) { Text(stringResource(Res.string.cancel)) }
                } else {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text(stringResource(Res.string.dir_waiting_gps), style = MaterialTheme.typography.bodyMedium)
                    // Indoors the GPS may never answer: the last position known, or a start picked on the map.
                    val last = listOfNotNull(runCatching { org.offark.app.tools.Device.lastKnownFix() }.getOrNull(), org.offark.app.tools.ToolsData.lastFix)
                        .maxByOrNull { it.timeMillis }
                    if (last != null) {
                        val mins = ((org.offark.app.platform.nowMillis() - last.timeMillis) / 60_000).coerceAtLeast(1)
                        val age = when {
                            mins < 60 -> stringResource(Res.string.dir_age_min, mins.toInt())
                            mins < 48 * 60 -> stringResource(Res.string.dir_age_h, (mins / 60).toInt())
                            else -> stringResource(Res.string.dir_age_d, (mins / 1440).toInt())
                        }
                        OutlinedButton(onClick = { onFrom(last.lat, last.lon) }) { Text(stringResource(Res.string.dir_from_last, age)) }
                    }
                    TextButton(onClick = { Directions.pickingStart = true }) { Text(stringResource(Res.string.dir_pick_start)) }
                }
                is Directions.State.Working -> {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    if (st.built > 0) Text(stringResource(Res.string.dir_working_n, st.built), style = MaterialTheme.typography.bodyMedium)
                }
                is Directions.State.Done -> {
                    Text(
                        stringResource(Res.string.dir_foot, dirNum(Coords.formatDistance(st.foot.metres)), duration(st.foot.seconds)),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(stringResource(Res.string.dir_bike, st.bike?.let { duration(it.seconds) } ?: stringResource(Res.string.dir_none)), style = MaterialTheme.typography.bodyMedium)
                    Text(stringResource(Res.string.dir_car, st.car?.let { duration(it.seconds) } ?: stringResource(Res.string.dir_none)), style = MaterialTheme.typography.bodyMedium)
                    val following = RouteFollow.state?.routeId == Directions.ROUTE_ID
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (following) OutlinedButton(onClick = { RouteFollow.stop() }) { Text(stringResource(Res.string.rf_stop)) }
                        else Button(onClick = onGo) {
                            Icon(painterResource(Res.drawable.ic_route), null, modifier = Modifier.size(18.dp)); Text("  " + stringResource(Res.string.dir_go))
                        }
                    }
                    if (!following) Text(stringResource(Res.string.rf_follow_note), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                }
                is Directions.State.Failed -> {
                    Text(stringResource(problemText(st.problem)), style = MaterialTheme.typography.bodyMedium, color = cs.error)
                    if (st.problem != Directions.Problem.NO_ZONE && st.problem != Directions.Problem.NO_ZONE_TARGET && st.problem != Directions.Problem.NO_DETAIL) {
                        OutlinedButton(onClick = onRetry) { Text(stringResource(Res.string.dir_retry)) }
                    }
                }
            }
            Text(stringResource(Res.string.dir_warning), style = MaterialTheme.typography.bodySmall, color = cs.tertiary)
        }
    }
}

private fun problemText(p: Directions.Problem) = when (p) {
    Directions.Problem.NO_ZONE -> Res.string.dir_no_zone
    Directions.Problem.NO_ZONE_TARGET -> Res.string.dir_no_zone_target
    Directions.Problem.NO_DETAIL -> Res.string.dir_no_detail
    Directions.Problem.NO_ROAD -> Res.string.dir_no_road
    Directions.Problem.NOT_FOUND -> Res.string.dir_not_found
    Directions.Problem.TOO_BIG -> Res.string.dir_too_big
    Directions.Problem.ERROR -> Res.string.dir_error
}

/** Top banner while the walking route is followed: on/off the route, «Recalcular desde aquí», stop. */
@Composable
internal fun DirectionsBanner(onRecalc: () -> Unit, onOpen: () -> Unit) {
    val f = RouteFollow.state?.takeIf { it.routeId == Directions.ROUTE_ID } ?: return
    val cs = MaterialTheme.colorScheme
    val working = Directions.state is Directions.State.Working
    Column(
        Modifier.clip(RoundedCornerShape(12.dp)).background((if (f.off) cs.errorContainer else cs.primaryContainer).copy(alpha = 0.96f))
            .border(1.dp, cs.outlineVariant, RoundedCornerShape(12.dp)).clickable(onClick = onOpen)
            .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 2.dp),
    ) {
        val fg = if (f.off) cs.onErrorContainer else cs.onPrimaryContainer
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f, fill = false)) {
                Text("🚶 " + f.name, style = MaterialTheme.typography.titleSmall, color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    when {
                        f.distanceM == null -> stringResource(Res.string.rf_waiting)
                        f.off -> stringResource(Res.string.rf_off, dirNum(Coords.formatDistance(f.distanceM)))
                        else -> stringResource(Res.string.rf_on, dirNum(Coords.formatDistance(f.leftM ?: 0.0)))
                    },
                    style = MaterialTheme.typography.bodyMedium, color = fg,
                )
            }
            Icon(
                painterResource(Res.drawable.ic_close), stringResource(Res.string.rf_stop), tint = fg,
                modifier = Modifier.padding(start = 4.dp).size(36.dp).clip(CircleShape).clickable { RouteFollow.stop() }.padding(6.dp),
            )
        }
        if (working) LinearProgressIndicator(Modifier.fillMaxWidth().padding(end = 8.dp, top = 4.dp, bottom = 4.dp))
        else if (f.off) TextButton(onClick = onRecalc) { Text(stringResource(Res.string.dir_recalc), color = fg) }
    }
}

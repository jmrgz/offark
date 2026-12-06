package org.offark.app.maps.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.offark.app.generated.resources.*
import org.offark.app.maps.MapZones
import org.offark.app.maps.relief.MapRelief

/**
 * Layers panel → "Relieve" (F5): contour lines and hill shading on/off when a relief zone is installed;
 * otherwise how to get one (the zone manager offers "Añadir relieve" on each map zone).
 */
@Composable
internal fun ReliefLayersSection(onZones: () -> Unit) {
    Text(stringResource(Res.string.relief_title), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 2.dp))
    if (MapZones.relief.isEmpty()) {
        Text(stringResource(Res.string.relief_none), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton(onClick = onZones, modifier = Modifier.fillMaxWidth()) {
            Icon(painterResource(Res.drawable.ic_mountain), null, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(10.dp))
            Text(stringResource(Res.string.relief_add), modifier = Modifier.weight(1f))
        }
        return
    }
    Column {
        ReliefSwitch(stringResource(Res.string.relief_contours), MapRelief.contours) { MapRelief.updateContours(it) }
        ReliefSwitch(stringResource(Res.string.relief_shade), MapRelief.shade) { MapRelief.updateShade(it) }
        Text(stringResource(Res.string.relief_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ReliefSwitch(label: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Switch(checked = on, onCheckedChange = onChange)
    }
}

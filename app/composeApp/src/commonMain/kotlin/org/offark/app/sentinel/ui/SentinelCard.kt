package org.offark.app.sentinel.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import org.offark.app.generated.resources.*
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.offark.app.sentinel.SentinelWatch
import org.offark.app.sentinel.WatchState

/**
 * The sentinel as a feature of its own (owner, 17 dec 2026), not one more tool: a wide card on Home and at the
 * top of Tools. Marked "beta" while it has not been tried between two real phones. Says so when it is armed.
 */
@Composable
fun SentinelFeatureCard(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    val armed = WatchState.isOn(SentinelWatch.state)
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = cs.secondaryContainer),
        modifier = modifier.fillMaxWidth().heightIn(min = 72.dp),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(Res.drawable.tool_sentinel), null, tint = cs.onSecondaryContainer, modifier = Modifier.size(40.dp))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(Res.string.sen_feature_title), style = MaterialTheme.typography.titleMedium, color = cs.onSecondaryContainer)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        stringResource(Res.string.sen_beta), style = MaterialTheme.typography.labelSmall, color = cs.onTertiary,
                        modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(cs.tertiary).padding(horizontal = 6.dp, vertical = 1.dp),
                    )
                }
                Text(
                    stringResource(if (armed) Res.string.sen_state_armed else Res.string.sen_feature_sub),
                    style = MaterialTheme.typography.bodyMedium, color = if (armed) cs.error else cs.onSecondaryContainer,
                )
            }
            Icon(painterResource(Res.drawable.ic_chevron), null, tint = cs.onSecondaryContainer)
        }
    }
}

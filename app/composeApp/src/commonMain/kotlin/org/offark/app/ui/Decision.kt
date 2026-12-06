package org.offark.app.ui

import androidx.compose.foundation.border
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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.offark.app.generated.resources.*

/** ```decision block: start node + nodes that either ask (yes/no -> node id) or give a result (+ guide). */
@Serializable
data class DecisionNode(val ask: String? = null, val yes: String? = null, val no: String? = null, val result: String? = null, val guide: String? = null)

@Serializable
data class DecisionSpec(val start: String = "", val nodes: Map<String, DecisionNode> = emptyMap())

private val decisionJson = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }

@Composable
fun DecisionCard(json: String, ctx: MdContext, modifier: Modifier = Modifier) {
    val spec = remember(json) { runCatching { decisionJson.decodeFromString<DecisionSpec>(json) }.getOrNull() }
    if (spec == null || spec.nodes[spec.start] == null) { ComingSoonCard(modifier); return }
    // path of visited node ids; last = current
    val path = remember(json) { mutableStateListOf(spec.start) }
    val node = spec.nodes[path.last()]

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        shape = RoundedCornerShape(16.dp),
        modifier = modifier.fillMaxWidth().border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(16.dp)),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(Res.drawable.ic_decision), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(Res.string.decision_title), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            }
            when {
                node == null -> ComingSoonCard(Modifier)
                node.result != null -> ResultView(node, ctx)
                else -> {
                    Text(stringResource(Res.string.decision_step, path.size), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(ctx.inline.parse(node.ask ?: ""), style = MaterialTheme.typography.headlineSmall, fontSize = 24.sp, lineHeight = 30.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        AnswerButton(stringResource(Res.string.yes), enabled = node.yes != null, modifier = Modifier.weight(1f)) { node.yes?.let { path.add(it) } }
                        AnswerButton(stringResource(Res.string.no), enabled = node.no != null, modifier = Modifier.weight(1f)) { node.no?.let { path.add(it) } }
                    }
                }
            }
            if (path.size > 1) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { path.removeAt(path.lastIndex) }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Icon(painterResource(Res.drawable.ic_undo), null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(Res.string.back))
                }
                TextButton(onClick = { path.clear(); path.add(spec.start) }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Icon(painterResource(Res.drawable.ic_restart), null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(Res.string.decision_restart))
                }
            }
        }
    }
}

@Composable
private fun AnswerButton(label: String, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Button(
        onClick = onClick, enabled = enabled,
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
        modifier = modifier.heightIn(min = 64.dp),
    ) { Text(label, fontSize = 22.sp, fontWeight = FontWeight.Bold) }
}

@Composable
private fun ResultView(node: DecisionNode, ctx: MdContext) {
    val target = node.guide?.let { ctx.library.resolveSlug(it) }
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(ctx.inline.parse(node.result ?: ""), style = MaterialTheme.typography.headlineSmall, fontSize = 24.sp, lineHeight = 30.sp)
            if (target != null && target.id != ctx.guide.id) Button(
                onClick = { ctx.onGuide(target.id) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                shape = RoundedCornerShape(12.dp),
            ) {
                Text(stringResource(Res.string.decision_open_guide, target.title), modifier = Modifier.weight(1f, fill = false))
                Spacer(Modifier.width(6.dp))
                Icon(painterResource(Res.drawable.ic_chevron), null, modifier = Modifier.size(20.dp))
            }
        }
    }
}

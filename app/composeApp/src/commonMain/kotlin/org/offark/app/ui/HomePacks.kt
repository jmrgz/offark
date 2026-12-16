package org.offark.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.offark.app.data.DriveState
import org.offark.app.generated.resources.*
import org.offark.app.kit.KitCatalogs
import org.offark.app.llm.LlmModels
import org.offark.app.llm.LocalLlm
import org.offark.app.maps.MapZones
import org.offark.app.translate.Translator
import org.offark.app.zim.ZimLibrary

/** What the downloadable packs add, as installed on this phone (or its Mi kit folder). */
internal data class PacksInstalled(val libraries: Int, val aiModels: Int, val translateDirections: Int)

/**
 * Home v4 (21 nov 2026, owner): "Packs" — what OffArk can learn with a download, each with its state:
 * knowledge (ZIM libraries), maps and relief, the local assistant and the translator. Installed → opens it;
 * missing → the wizard that downloads it. The app works without any of them.
 */
@Composable
internal fun PacksSection(nav: AppNav) {
    val localVersion = DriveState.localVersion
    val zimVersion = ZimLibrary.version
    val installed by produceState<PacksInstalled?>(null, localVersion, zimVersion, DriveState.status) {
        value = runCatching {
            val specs = if (LocalLlm.supported) LlmModels.fromCatalog(KitCatalogs.bundled()) else emptyList()
            PacksInstalled(
                libraries = ZimLibrary.books().size,
                aiModels = if (LocalLlm.supported) org.offark.app.llm.LlmSources.available(specs).size else 0,
                translateDirections = if (Translator.supported) org.offark.app.translate.MtModels.withPacks(
                    Translator.installed(),
                    org.offark.app.translate.MtModels.directions(if (DriveState.live) DriveState.manifest?.items.orEmpty().filter { it.type == "mt" }.map { it.path } else emptyList()),
                ).map { org.offark.app.translate.MtKit.pairKey(it.from, it.to) }.distinct().size else 0,
            )
        }.getOrDefault(PacksInstalled(0, 0, 0))
    }
    val p = installed ?: PacksInstalled(0, 0, 0)
    val zones = MapZones.zones.size
    val relief = MapZones.relief.isNotEmpty()
    // Zones in the packs that the map does not have yet (the basic world map comes with the app).
    val zonesInPacks = if (!DriveState.live) 0 else DriveState.manifest?.items.orEmpty().count { it.type == "pmtiles" }

    val cs = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(20.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(cs.surfaceContainer).border(1.dp, cs.outlineVariant, shape),
    ) {
        PackRow(
            Res.drawable.ic_book, stringResource(Res.string.packs_knowledge),
            if (p.libraries > 0) pluralStringResource(Res.plurals.packs_knowledge_on, p.libraries, p.libraries)
            else stringResource(Res.string.packs_knowledge_off),
            p.libraries > 0,
        ) { if (p.libraries > 0) nav.openUsb() else nav.openKitPrep() }
        HorizontalDivider(color = cs.outlineVariant)
        PackRow(
            Res.drawable.ic_mountain, stringResource(Res.string.packs_maps),
            when {
                zones > 0 && relief -> stringResource(Res.string.packs_maps_relief)
                zones > 0 -> stringResource(Res.string.packs_maps_on)
                zonesInPacks > 0 -> stringResource(Res.string.packs_maps_waiting, zonesInPacks)
                else -> stringResource(Res.string.packs_maps_off)
            },
            zones > 0,
        ) { nav.openTool("tool:mapa?v=zonas") }
        if (LocalLlm.supported) {
            HorizontalDivider(color = cs.outlineVariant)
            PackRow(
                Res.drawable.ic_bot, stringResource(Res.string.packs_ai),
                stringResource(if (p.aiModels > 0) Res.string.packs_ai_on else Res.string.packs_ai_off),
                p.aiModels > 0,
            ) { if (p.aiModels > 0) nav.openAiChat() else nav.openKitPrep() }
        }
        if (Translator.supported) {
            HorizontalDivider(color = cs.outlineVariant)
            PackRow(
                Res.drawable.tool_translate, stringResource(Res.string.packs_translate),
                if (p.translateDirections > 0) pluralStringResource(Res.plurals.packs_translate_on, p.translateDirections, p.translateDirections)
                else stringResource(Res.string.packs_translate_off),
                p.translateDirections > 0,
            ) { nav.openTool("tool:traducir") }
        }
    }
}

@Composable
private fun PackRow(icon: DrawableResource, title: String, text: String, installed: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(cs.primaryContainer), contentAlignment = Alignment.Center) {
            Icon(painterResource(icon), null, tint = cs.primary, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(text, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(8.dp))
        val label = stringResource(if (installed) Res.string.packs_installed else Res.string.packs_add)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                painterResource(if (installed) Res.drawable.ic_check_circle else Res.drawable.ic_plus), null,
                tint = cs.primary, modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(4.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, color = cs.primary)
        }
    }
}

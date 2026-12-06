package org.offark.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.offark.app.data.EmergencyNumbers
import org.offark.app.data.MedContact
import org.offark.app.data.MedPerson
import org.offark.app.data.MedicalCard
import org.offark.app.data.MedicalCardData
import org.offark.app.data.PlanStore
import org.offark.app.generated.resources.*
import org.offark.app.platform.formatDateTime

/**
 * "Ficha médica" (ICE): big, high-contrast, read-only. Used inside the app (Screen.MedicalCard)
 * and by the Android MedicalCardActivity (launcher shortcut / lock screen), where [onOpenGuide]
 * is null and nothing else of the app is reachable.
 */
@Composable
fun MedicalCardScreen(lang: String, onOpenGuide: ((String) -> Unit)?, locked: Boolean = false) {
    var card by remember { mutableStateOf<MedicalCard?>(null) }
    var showSample by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        EmergencyNumbers.load()
        card = MedicalCardData.load()
    }
    val loaded = card
    val shown = if (showSample) MedicalCardData.sample(lang) else loaded

    Centered {
        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(key = "head") { IceHeader(locked) }
            if (shown == null) return@LazyColumn
            if (shown.sample) item(key = "sample") { SampleBanner { showSample = false } }
            if (shown.isEmpty) {
                item(key = "empty") { EmptyCard(onOpenGuide) { showSample = true } }
            } else {
                val number = shown.emergencyNumber.ifBlank { if (shown.sample) "" else EmergencyNumbers.selected?.primary.orEmpty() }
                if (number.isNotBlank()) item(key = "number") { EmergencyNumberRow(number) }
                items(shown.people.size, key = { "p$it" }) { PersonCard(shown.people[it]) }
                if (shown.contacts.isNotEmpty()) item(key = "contacts") { ContactsCard(shown.contacts) }
                if (!shown.sample && onOpenGuide != null) item(key = "edit") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { onOpenGuide(MedicalCardData.HEALTH_PLAN) }, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text(stringResource(Res.string.ficha_open_health))
                        }
                        TextButton(onClick = { onOpenGuide(MedicalCardData.CONTACTS_PLAN) }, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text(stringResource(Res.string.ficha_open_contacts))
                        }
                    }
                }
            }
            item(key = "foot") {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    shown.updated?.let {
                        Text(stringResource(Res.string.my_plan_updated, formatDateTime(it, lang)), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(
                        stringResource(if (PlanStore.encrypted) Res.string.ficha_private_note else Res.string.ficha_web_note),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun IceHeader(locked: Boolean) {
    val brand = LocalBrand.current
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(brand.emergency).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(Res.drawable.ic_heart_pulse), null, tint = brand.onEmergency, modifier = Modifier.size(40.dp))
        Spacer(Modifier.width(12.dp))
        Column {
            Text(
                stringResource(Res.string.ficha_title), color = brand.onEmergency,
                style = MaterialTheme.typography.headlineMedium, modifier = Modifier.semantics { heading() },
            )
            Text(stringResource(Res.string.ficha_ice), color = brand.onEmergency, style = MaterialTheme.typography.titleMedium)
            if (locked) Text(stringResource(Res.string.ficha_locked), color = brand.onEmergency, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun SampleBanner(onHide: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.tertiaryContainer).padding(start = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(Res.string.ficha_sample_banner), fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onTertiaryContainer, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onHide, modifier = Modifier.heightIn(min = 48.dp)) {
            Text(stringResource(Res.string.phr_close), color = MaterialTheme.colorScheme.onTertiaryContainer)
        }
    }
}

@Composable
private fun EmptyCard(onOpenGuide: ((String) -> Unit)?, onSample: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceContainer)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(stringResource(Res.string.ficha_empty), style = MaterialTheme.typography.bodyLarge)
        if (onOpenGuide != null) {
            OutlinedButton(onClick = { onOpenGuide(MedicalCardData.HEALTH_PLAN) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(stringResource(Res.string.ficha_open_health))
            }
            OutlinedButton(onClick = { onOpenGuide(MedicalCardData.CONTACTS_PLAN) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(stringResource(Res.string.ficha_open_contacts))
            }
        }
        TextButton(onClick = onSample, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(Res.string.ficha_sample)) }
    }
}

@Composable
private fun EmergencyNumberRow(number: String) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.primaryContainer).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(Res.drawable.ic_phone), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
        Spacer(Modifier.width(12.dp))
        Text(stringResource(Res.string.ficha_emergency_number), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        Text(number, fontSize = 34.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun PersonCard(p: MedPerson) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainer)
            .border(2.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                if (p.name.isNotBlank()) Text(p.name, style = MaterialTheme.typography.headlineSmall, fontSize = 26.sp, lineHeight = 31.sp, modifier = Modifier.semantics { heading() })
                if (p.birth.isNotBlank()) Text("${stringResource(Res.string.ficha_birth)}: ${p.birth}", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (p.bloodType.isNotBlank()) Column(
                Modifier.clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.primaryContainer).padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(stringResource(Res.string.ficha_blood), style = MaterialTheme.typography.labelMedium)
                Text(p.bloodType, fontSize = 30.sp, fontWeight = FontWeight.Bold)
            }
        }
        if (p.allergies.isNotBlank()) {
            val brand = LocalBrand.current
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(brand.emergency).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(Res.drawable.ic_alert), null, tint = brand.onEmergency, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(Res.string.ficha_allergies).uppercase(), color = brand.onEmergency, style = MaterialTheme.typography.titleMedium)
                }
                Text(p.allergies, color = brand.onEmergency, fontSize = 22.sp, lineHeight = 29.sp, fontWeight = FontWeight.Bold)
            }
        }
        Field(Res.string.ficha_conditions, p.conditions)
        Field(Res.string.ficha_meds, p.meds)
        if (p.medsCold) Text(stringResource(Res.string.ficha_meds_cold), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        Field(Res.string.ficha_devices, p.devices)
        Field(Res.string.ficha_doctor, listOf(p.doctor, p.doctorPhone).filter { it.isNotBlank() }.joinToString(" · "))
        Field(Res.string.ficha_notes, p.notes)
    }
}

@Composable
private fun Field(label: org.jetbrains.compose.resources.StringResource, value: String) {
    if (value.isBlank()) return
    Column {
        Text(stringResource(label), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyLarge, fontSize = 20.sp, lineHeight = 27.sp)
    }
}

@Composable
private fun ContactsCard(contacts: List<MedContact>) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainer)
            .border(2.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(stringResource(Res.string.ficha_contacts), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.semantics { heading() })
        contacts.forEachIndexed { i, c ->
            if (i > 0) HorizontalDivider()
            Column {
                Text(
                    listOf(c.name, c.relation.takeIf { it.isNotBlank() }?.let { "($it)" }.orEmpty()).filter { it.isNotBlank() }.joinToString(" "),
                    style = MaterialTheme.typography.titleMedium,
                )
                listOf(c.phone, c.phone2).filter { it.isNotBlank() }.forEach {
                    Text(it, fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

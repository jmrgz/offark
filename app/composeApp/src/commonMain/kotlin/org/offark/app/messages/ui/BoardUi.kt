package org.offark.app.messages.ui

import androidx.compose.foundation.clickable
import org.offark.app.messages.BoardAlerts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.offark.app.data.AppSettings
import org.offark.app.generated.resources.*
import org.offark.app.maps.mine.Leg
import org.offark.app.maps.mine.MyMap
import org.offark.app.maps.mine.MyPoint
import org.offark.app.maps.mine.PointType
import org.offark.app.maps.mine.Stock
import org.offark.app.maps.ui.legText
import org.offark.app.maps.ui.nightRed
import org.offark.app.mesh.Board
import org.offark.app.mesh.BoardCategory
import org.offark.app.mesh.BoardPrecision
import org.offark.app.messages.Lxmf
import org.offark.app.messages.Messages
import org.offark.app.messages.SharedPoint
import org.offark.app.messages.Tablon
import org.offark.app.platform.formatDateTime
import org.offark.app.platform.nowMillis
import org.offark.app.tools.ToolsData
import org.offark.app.tools.algo.Coords
import org.offark.app.tools.ui.BigButton
import org.offark.app.tools.ui.NoteCard
import org.offark.app.tools.ui.OnlyAndroidCard
import org.offark.app.tools.ui.ToolColumn
import org.offark.app.tools.ui.ago

/*
 * Tablón (F11, docs/DISENO_MESH.md §14): `tool:tablon` (list), `tool:tablon?v=new[&pt=<point id>]`
 * (write a notice, optionally from one of my points), `tool:tablon?id=<notice id>` (list with that
 * notice first, e.g. from the map). Uses MessagesNav (same back stack as Messages).
 */

/** One-shot note on the list after publishing. */
internal object BoardNotes { var justPosted by mutableStateOf(false) }

internal fun catRes(c: BoardCategory): StringResource = when (c) {
    BoardCategory.NOTICE -> Res.string.tb_cat_aviso
    BoardCategory.WATER -> Res.string.tb_cat_agua
    BoardCategory.FOOD -> Res.string.tb_cat_comida
    BoardCategory.HELP -> Res.string.tb_cat_ayuda
    BoardCategory.DANGER -> Res.string.tb_cat_peligro
    BoardCategory.WANTED -> Res.string.tb_cat_buscado
    BoardCategory.OFFER -> Res.string.tb_cat_oferta
    BoardCategory.PEOPLE -> Res.string.tb_cat_personas
    BoardCategory.SHELTER -> Res.string.tb_cat_refugio
}

private fun hex(c: String): Color = Color(("FF" + c.removePrefix("#")).toLong(16))

/** A shared point (message or notice) into "mis puntos". */
internal suspend fun addSharedPoint(sp: SharedPoint) {
    MyMap.ensureLoaded()
    MyMap.upsertPoint(
        MyPoint(
            id = MyMap.newId(), name = sp.name, type = PointType.of(sp.type).key, lat = sp.lat, lon = sp.lon,
            note = sp.note, created = nowMillis(), confirmed = sp.confirmed, stock = Stock.of(sp.stock).key,
        ),
    )
}

/** The map, centred on a place, with the card of my point / notice [select] open. */
internal fun openMapAt(lat: Double, lon: Double, select: String? = null) {
    MyMap.pendingFocus = lat to lon
    MyMap.pendingSelect = select
    if (select?.startsWith("board:") == true) MyMap.updateShowBoard(true)
    MessagesNav.open("tool:mapa")
}

@Composable
fun BoardTool(params: Map<String, String>) {
    if (!Messages.available) { ToolColumn { OnlyAndroidCard(stringResource(Res.string.tools_web_note)) }; return }
    LaunchedEffect(Unit) { if (!Messages.loaded) Messages.load() }
    if (!Messages.loaded) {
        Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    when (params["v"]) {
        "new" -> BoardNewView(params["pt"], BoardCategory.of(params["c"]), params["t"])
        "ok" -> BoardOkView()
        else -> BoardHomeView(params["id"])
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BoardHomeView(focus: String?) {
    val scope = rememberCoroutineScope()
    var cat by remember { mutableStateOf<BoardCategory?>(null) }
    var nearest by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    val here = ToolsData.lastFix
    // Recomputed when the stored list changes (mesh commit, my posts).
    val all = remember(Messages.board.toList(), Messages.boardHidden.toList()) { Tablon.entries() }
    ToolColumn {
        Text(stringResource(Res.string.tb_title), style = MaterialTheme.typography.headlineSmall)
        Text(stringResource(Res.string.tb_intro), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (BoardNotes.justPosted) NoteCard(stringResource(Res.string.tb_published), icon = Res.drawable.ic_send) {
            TextButton(onClick = { BoardNotes.justPosted = false }) { Text(stringResource(Res.string.msg_close)) }
        }
        if (!Tablon.meshOn && org.offark.app.mesh.MeshPlatform.supported) NoteCard(stringResource(Res.string.tb_mesh_off), warning = true) {
            TextButton(onClick = { MessagesNav.open("tool:mensajes?v=mesh-intro") }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(Res.string.tb_mesh_on))
            }
        }
        val posted = Tablon.postedToday()
        val canPost = posted < Board.PER_AUTHOR_PER_DAY
        BigButton(
            stringResource(Res.string.tb_new), onClick = { MessagesNav.open("tool:tablon?v=new") }, enabled = canPost,
            icon = Res.drawable.ic_plus, modifier = Modifier.fillMaxWidth(),
        )
        // People first (owner, 21 nov 2026): "I'm OK" and "Looking for..." in public, no contacts needed.
        BoardPeopleButtons(canPost)
        OutlinedTextField(
            value = query, onValueChange = { query = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(Res.string.tb_search)) },
            leadingIcon = { Icon(painterResource(Res.drawable.ic_search), null) },
        )
        val q = query.trim()
        if (q.length >= 2 && BoardAlerts.watched.none { Tablon.fold(it) == Tablon.fold(q) }) TextButton(
            onClick = { BoardAlerts.watch(q) }, modifier = Modifier.heightIn(min = 48.dp),
        ) { Text(stringResource(Res.string.tb_watch_add, q)) }
        if (BoardAlerts.watched.isNotEmpty()) {
            Text(stringResource(Res.string.tb_watch_title), style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                BoardAlerts.watched.forEach { name ->
                    androidx.compose.material3.InputChip(
                        selected = false, onClick = { query = name }, label = { Text("🔔 $name") },
                        trailingIcon = {
                            Icon(painterResource(Res.drawable.ic_close), stringResource(Res.string.msg_close), Modifier.size(18.dp).clickable { BoardAlerts.unwatch(name) })
                        },
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                }
            }
        }
        if (posted > 0) Text(
            stringResource(Res.string.tb_mine_count, posted, Board.PER_AUTHOR_PER_DAY),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(selected = cat == null, onClick = { cat = null }, label = { Text(stringResource(Res.string.tb_filter_all)) },
                modifier = Modifier.heightIn(min = 48.dp))
            BoardCategory.entries.forEach { c ->
                FilterChip(
                    selected = cat == c, onClick = { cat = if (cat == c) null else c },
                    label = { Text(c.emoji + " " + stringResource(catRes(c))) },
                    modifier = Modifier.heightIn(min = 48.dp).nightRed(),
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(selected = !nearest, onClick = { nearest = false }, label = { Text(stringResource(Res.string.tb_sort_new)) }, modifier = Modifier.heightIn(min = 48.dp))
            FilterChip(selected = nearest, onClick = { nearest = true }, label = { Text(stringResource(Res.string.tb_sort_near)) }, modifier = Modifier.heightIn(min = 48.dp))
        }
        if (nearest && here == null) Text(stringResource(Res.string.tb_sort_near_none), style = MaterialTheme.typography.bodySmall)

        var list = Tablon.search(query, all.filter { cat == null || it.notice.category == cat })
        if (nearest && here != null) list = list.sortedBy { e ->
            val n = e.notice
            if (n.lat != null && n.lon != null) Coords.distance(here.lat, here.lon, n.lat, n.lon) else Double.MAX_VALUE
        }
        focus?.let { f -> list.firstOrNull { it.notice.idHex == f }?.let { first -> list = listOf(first) + (list - first) } }
        if (all.isEmpty()) Text(stringResource(Res.string.tb_none), color = MaterialTheme.colorScheme.onSurfaceVariant)
        else if (list.isEmpty()) Text(stringResource(Res.string.tb_none_filter), color = MaterialTheme.colorScheme.onSurfaceVariant)
        list.forEach { e -> NoticeCard(e, highlighted = e.notice.idHex == focus) }

        if (Messages.boardHidden.isNotEmpty()) {
            HorizontalDivider()
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(Res.string.tb_hidden_count, Messages.boardHidden.size), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                TextButton(onClick = { scope.launch { Tablon.unhideAll() } }, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(Res.string.tb_unhide)) }
            }
        }
        HorizontalDivider()
        Text(stringResource(Res.string.tb_notify_title), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(BoardAlerts.Mode.ALL to Res.string.tb_notify_all, BoardAlerts.Mode.URGENT to Res.string.tb_notify_urgent, BoardAlerts.Mode.NONE to Res.string.tb_notify_none)
                .forEach { (m, label) ->
                    FilterChip(selected = BoardAlerts.mode == m, onClick = { BoardAlerts.updateMode(m) }, label = { Text(stringResource(label)) },
                        modifier = Modifier.heightIn(min = 48.dp))
                }
        }
        HorizontalDivider()
        Text(stringResource(Res.string.tb_about_title), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        Text(stringResource(Res.string.tb_public_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(stringResource(Res.string.tb_about), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun CategoryBadge(c: BoardCategory, size: Int = 40) {
    Box(
        Modifier.size(size.dp).nightRed().clip(RoundedCornerShape(10.dp)).background(hex(c.color)).padding(3.dp)
            .clip(RoundedCornerShape(8.dp)).background(Color.White.copy(alpha = 0.92f)),
        contentAlignment = Alignment.Center,
    ) { Text(c.emoji, fontSize = (size * 0.45).sp) }
}

/** "Tú" / "Ana (contacto)" / "Desconocido · código 1234 5678". */
@Composable
internal fun authorLine(e: Tablon.Entry): String = when {
    e.mine -> stringResource(Res.string.tb_by_me)
    else -> Tablon.isContact(e.notice)?.let { stringResource(Res.string.tb_by_contact, it.name) }
        ?: stringResource(Res.string.tb_by_unknown, Lxmf.fingerprint(e.notice.authorKey))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NoticeCard(e: Tablon.Entry, highlighted: Boolean) {
    val scope = rememberCoroutineScope()
    val lang = AppSettings.effectiveLanguage
    val n = e.notice
    val now = nowMillis()
    var askHide by remember { mutableStateOf(false) }
    var askDelete by remember { mutableStateOf(false) }
    var addContact by remember { mutableStateOf(false) }
    var added by remember { mutableStateOf(false) }
    var renewed by remember { mutableStateOf(false) }
    val contact = Tablon.isContact(n)
    val danger = n.category == BoardCategory.DANGER
    val people = n.category == BoardCategory.PEOPLE
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth().border(
            if (highlighted || danger) 2.dp else 1.dp,
            if (highlighted) MaterialTheme.colorScheme.primary else if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outlineVariant,
            RoundedCornerShape(14.dp),
        ),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CategoryBadge(n.category)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(catRes(n.category)) + if (n.urgent) "  ·  " + stringResource(Res.string.tb_urgent_label) else "", style = MaterialTheme.typography.titleSmall)
                    Text(authorLine(e), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Text(n.text, style = if (people) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge)
            n.point?.let { p ->
                Text("📍 " + p.name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.nightRed())
            }
            Text(
                stringResource(Res.string.tb_posted, ago(now - (n.timestamp * 1000).toLong())) + " · " +
                    stringResource(Res.string.tb_expires, formatDateTime(e.expiresMillis, lang)),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (n.lat != null && n.lon != null) {
                val precision = stringResource(if (n.decimals >= 5) Res.string.tb_place_exact else Res.string.tb_place_approx)
                Text(Coords.toDecimal(n.lat, n.lon) + " · " + precision, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                ToolsData.lastFix?.let { h ->
                    Text(stringResource(Res.string.tb_distance, legText(Leg.between(h.lat, h.lon, n.lat, n.lon))),
                        style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                }
            }
            if (renewed) Text(stringResource(Res.string.tb_renewed), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            if (added) Text(stringResource(Res.string.tb_point_added), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (n.lat != null && n.lon != null) OutlinedButton(onClick = { openMapAt(n.lat, n.lon, "board:" + n.idHex) }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Icon(painterResource(Res.drawable.ic_map), null, Modifier.size(18.dp)); Text("  " + stringResource(Res.string.tb_on_map))
                }
                n.point?.let { p ->
                    OutlinedButton(onClick = { scope.launch { addSharedPoint(p); added = true } }, enabled = !added, modifier = Modifier.heightIn(min = 48.dp)) {
                        Icon(painterResource(Res.drawable.ic_pin), null, Modifier.size(18.dp)); Text("  " + stringResource(Res.string.tb_add_point))
                    }
                }
                if (!e.mine && contact != null) OutlinedButton(
                    onClick = { MessagesNav.open("tool:mensajes?v=compose&k=text&to=${contact.address}") }, modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Icon(painterResource(Res.drawable.ic_send), null, Modifier.size(18.dp)); Text("  " + stringResource(Res.string.tb_write))
                }
                if (!e.mine && contact == null) TextButton(onClick = { addContact = true }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Icon(painterResource(Res.drawable.ic_user_plus), null, Modifier.size(18.dp)); Text("  " + stringResource(Res.string.tb_add_contact))
                }
                if (!e.mine) TextButton(onClick = { askHide = true }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Icon(painterResource(Res.drawable.ic_eye), null, Modifier.size(18.dp)); Text("  " + stringResource(Res.string.tb_hide))
                }
                if (e.mine) OutlinedButton(
                    onClick = { scope.launch { renewed = Tablon.renew(n.idHex) != null } }, enabled = Tablon.canPost,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text("🔄 " + stringResource(Res.string.tb_renew)) }
                if (e.mine) TextButton(onClick = { askDelete = true }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Icon(painterResource(Res.drawable.ic_trash), null, Modifier.size(18.dp)); Text("  " + stringResource(Res.string.tb_delete))
                }
            }
        }
    }
    if (addContact) AddContactDialog(n.authorKey) { addContact = false }
    if (askHide) AlertDialog(
        onDismissRequest = { askHide = false },
        title = { Text(stringResource(Res.string.tb_hide_title)) },
        text = { Text(stringResource(Res.string.tb_hide_text)) },
        confirmButton = { Button(onClick = { askHide = false; scope.launch { Tablon.hide(n.authorHex) } }) { Text(stringResource(Res.string.tb_hide)) } },
        dismissButton = { TextButton(onClick = { askHide = false }) { Text(stringResource(Res.string.cancel)) } },
    )
    if (askDelete) AlertDialog(
        onDismissRequest = { askDelete = false },
        title = { Text(stringResource(Res.string.tb_delete_title)) },
        text = { Text(stringResource(Res.string.tb_delete_text)) },
        confirmButton = { Button(onClick = { askDelete = false; scope.launch { Tablon.delete(n.idHex) } }) { Text(stringResource(Res.string.tb_delete)) } },
        dismissButton = { TextButton(onClick = { askDelete = false }) { Text(stringResource(Res.string.cancel)) } },
    )
}

private fun categoryFor(t: PointType): BoardCategory = when (t) {
    PointType.WATER -> BoardCategory.WATER
    PointType.FOOD -> BoardCategory.FOOD
    PointType.DANGER -> BoardCategory.DANGER
    PointType.MEDS, PointType.POWER, PointType.FUEL, PointType.CACHE -> BoardCategory.OFFER
    else -> BoardCategory.NOTICE
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BoardNewView(pointId: String?, startCat: BoardCategory? = null, startText: String? = null) {
    val scope = rememberCoroutineScope()
    val lang = AppSettings.effectiveLanguage
    LaunchedEffect(Unit) { MyMap.ensureLoaded() }
    val point = pointId?.let { MyMap.point(it) }
    if (pointId != null && !MyMap.loaded) {
        Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    val fix = ToolsData.lastFix
    var cat by remember(point) { mutableStateOf(point?.let { categoryFor(it.kind) } ?: startCat ?: BoardCategory.NOTICE) }
    var text by remember(point) {
        mutableStateOf(point?.let { p -> listOf(p.name, p.note.trim()).filter { it.isNotEmpty() }.joinToString(". ").take(Board.MAX_TEXT_CHARS) }
            ?: startText?.take(Board.MAX_TEXT_CHARS) ?: "")
    }
    val hasPlace = point != null || fix != null
    var precision by remember { mutableStateOf(if (hasPlace) BoardPrecision.EXACT else BoardPrecision.NONE) }
    // Follows the category until the user picks a duration.
    var ttlPicked by remember { mutableStateOf<Int?>(null) }
    val ttl = ttlPicked ?: cat.defaultTtlDays
    var urgentPicked by remember { mutableStateOf<Boolean?>(null) }
    val urgent = urgentPicked ?: cat.defaultUrgent
    var busy by remember { mutableStateOf(false) }
    val posted = Tablon.postedToday()
    ToolColumn {
        Text(stringResource(Res.string.tb_new_title), style = MaterialTheme.typography.headlineSmall)
        if (posted >= Board.PER_AUTHOR_PER_DAY) { NoteCard(stringResource(Res.string.tb_limit, posted), warning = true); return@ToolColumn }
        if (pointId != null && point == null) NoteCard(stringResource(Res.string.pt_none), warning = true)
        Text(stringResource(Res.string.tb_public_warning), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (point != null && (point.kind == PointType.CACHE || point.kind == PointType.HOME || point.kind == PointType.MEET)) {
            NoteCard(stringResource(Res.string.tb_cache_warning), warning = true, icon = Res.drawable.ic_alert)
        }

        Text(stringResource(Res.string.tb_category), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            BoardCategory.entries.forEach { c ->
                FilterChip(selected = cat == c, onClick = { cat = c }, label = { Text(c.emoji + " " + stringResource(catRes(c))) },
                    modifier = Modifier.heightIn(min = 48.dp).nightRed())
            }
        }
        OutlinedTextField(
            value = text, onValueChange = { text = it.take(Board.MAX_TEXT_CHARS) },
            label = { Text(stringResource(Res.string.tb_text_hint)) }, minLines = 4, modifier = Modifier.fillMaxWidth(),
            supportingText = { Text(stringResource(Res.string.tb_chars, text.length, Board.MAX_TEXT_CHARS)) },
        )

        Text(stringResource(Res.string.tb_location), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(BoardPrecision.NONE to Res.string.tb_loc_none, BoardPrecision.APPROX to Res.string.tb_loc_approx, BoardPrecision.EXACT to Res.string.tb_loc_exact)
                .forEach { (p, label) ->
                    FilterChip(selected = precision == p, onClick = { precision = p }, enabled = hasPlace || p == BoardPrecision.NONE,
                        label = { Text(stringResource(label)) }, modifier = Modifier.heightIn(min = 48.dp))
                }
        }
        when {
            point != null -> Text(stringResource(Res.string.tb_loc_from_point, point.name), style = MaterialTheme.typography.bodySmall)
            fix != null -> Text(stringResource(Res.string.tb_loc_from, formatDateTime(fix.timeMillis, lang)), style = MaterialTheme.typography.bodySmall)
            else -> Text(stringResource(Res.string.tb_loc_missing), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        Text(stringResource(Res.string.tb_duration), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            (listOf(7, 30, 90, Board.MAX_TTL_DAYS) + cat.defaultTtlDays).distinct().sorted().forEach { d ->
                FilterChip(selected = ttl == d, onClick = { ttlPicked = d },
                    label = { Text(if (d == 1) stringResource(Res.string.tb_one_day) else stringResource(Res.string.tb_days, d)) },
                    modifier = Modifier.heightIn(min = 48.dp))
            }
        }
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(Res.string.tb_urgent), style = MaterialTheme.typography.titleSmall)
                Text(stringResource(Res.string.tb_urgent_sub), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            androidx.compose.material3.Switch(checked = urgent, onCheckedChange = { urgentPicked = it })
        }
        BigButton(
            stringResource(if (busy) Res.string.tb_publishing else Res.string.tb_publish),
            onClick = {
                busy = true
                scope.launch {
                    val lat = point?.lat ?: fix?.lat
                    val lon = point?.lon ?: fix?.lon
                    val shared = point?.let { SharedPoint(it.name, it.kind.key, it.lat, it.lon, it.stock, it.confirmed, it.note) }
                    val ok = runCatching { Tablon.post(cat, text, ttl, lat, lon, precision, shared, urgent) }.getOrNull()
                    busy = false
                    if (ok != null) { BoardNotes.justPosted = true; MessagesNav.back(); if (pointId != null) MessagesNav.open("tool:tablon?id=${ok.notice.idHex}") }
                }
            },
            enabled = text.isNotBlank() && !busy, icon = Res.drawable.ic_send, modifier = Modifier.fillMaxWidth(),
        )
        if (!Tablon.meshOn && org.offark.app.mesh.MeshPlatform.supported) Text(
            stringResource(Res.string.tb_mesh_off), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** A query parameter value (tool: links are parsed with the usual percent-decoding). */
private fun encodeParam(s: String): String = buildString {
    for (b in s.encodeToByteArray()) {
        val c = b.toInt() and 0xff
        if (c in 'a'.code..'z'.code || c in 'A'.code..'Z'.code || c in '0'.code..'9'.code || c == '-'.code || c == '_'.code || c == '.'.code) append(c.toChar())
        else append('%').append("0123456789ABCDEF"[c shr 4]).append("0123456789ABCDEF"[c and 15])
    }
}

/** "Estoy bien" and "Busco a…" in public: on the board and at the top of Messages. */
@Composable
internal fun BoardPeopleButtons(canPost: Boolean = Tablon.canPost) {
    val lookingFor = stringResource(Res.string.tb_looking_for_text)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        OutlinedButton(onClick = { MessagesNav.open("tool:tablon?v=ok") }, enabled = canPost, modifier = Modifier.weight(1f).heightIn(min = 52.dp)) {
            Text("✅ " + stringResource(Res.string.tb_ok_public), maxLines = 1)
        }
        OutlinedButton(
            onClick = { MessagesNav.open("tool:tablon?v=new&c=personas&t=" + encodeParam(lookingFor)) }, enabled = canPost,
            modifier = Modifier.weight(1f).heightIn(min = 52.dp),
        ) { Text("🔎 " + stringResource(Res.string.tb_looking_for_button), maxLines = 1) }
    }
}

private const val KEY_MY_NAME = "board.myName"

/**
 * "Estoy bien" in public (owner, 21 nov 2026): a PEOPLE notice with my name, so family can find it by
 * searching the name on any phone, without being my contact (like Red Cross "Safe and Well").
 * Exact position by default; the name is remembered for next time.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BoardOkView() {
    val scope = rememberCoroutineScope()
    val fix = ToolsData.lastFix
    var name by remember { mutableStateOf(org.offark.app.platform.KeyValueStore.get(KEY_MY_NAME) ?: "") }
    var note by remember { mutableStateOf("") }
    var precision by remember { mutableStateOf(if (fix != null) BoardPrecision.EXACT else BoardPrecision.NONE) }
    var busy by remember { mutableStateOf(false) }
    val okWord = stringResource(Res.string.tb_ok_word)
    ToolColumn {
        Text("✅ " + stringResource(Res.string.tb_ok_title), style = MaterialTheme.typography.headlineSmall)
        Text(stringResource(Res.string.tb_ok_intro), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (!Tablon.canPost) { NoteCard(stringResource(Res.string.tb_limit, Tablon.postedToday()), warning = true); return@ToolColumn }
        OutlinedTextField(
            value = name, onValueChange = { name = it.take(80) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(Res.string.tb_ok_name)) },
        )
        OutlinedTextField(
            value = note, onValueChange = { note = it.take(160) }, minLines = 2, modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(Res.string.tb_ok_note)) },
        )
        Text(stringResource(Res.string.tb_location), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(BoardPrecision.EXACT to Res.string.tb_loc_exact, BoardPrecision.APPROX to Res.string.tb_loc_approx, BoardPrecision.NONE to Res.string.tb_loc_none)
                .forEach { (p, label) ->
                    FilterChip(selected = precision == p, onClick = { precision = p }, enabled = fix != null || p == BoardPrecision.NONE,
                        label = { Text(stringResource(label)) }, modifier = Modifier.heightIn(min = 48.dp))
                }
        }
        if (fix == null) Text(stringResource(Res.string.tb_loc_missing), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        BigButton(
            stringResource(if (busy) Res.string.tb_publishing else Res.string.tb_publish),
            onClick = {
                busy = true
                org.offark.app.platform.KeyValueStore.put(KEY_MY_NAME, name.trim())
                val text = ("✅ " + okWord + ": " + name.trim() + (if (note.isNotBlank()) ". " + note.trim() else "")).take(Board.MAX_TEXT_CHARS)
                scope.launch {
                    val ok = runCatching {
                        Tablon.post(BoardCategory.PEOPLE, text, BoardCategory.PEOPLE.defaultTtlDays, fix?.lat, fix?.lon, precision)
                    }.getOrNull()
                    busy = false
                    if (ok != null) { BoardNotes.justPosted = true; MessagesNav.back() }
                }
            },
            enabled = name.isNotBlank() && !busy, icon = Res.drawable.ic_send, modifier = Modifier.fillMaxWidth(),
        )
        if (!Tablon.meshOn && org.offark.app.mesh.MeshPlatform.supported) Text(
            stringResource(Res.string.tb_mesh_off), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

package org.offark.app.games.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.jetbrains.compose.resources.stringResource
import org.offark.app.games.Board
import org.offark.app.games.GameDef
import org.offark.app.games.Games
import org.offark.app.games.HostSession
import org.offark.app.games.Seat
import org.offark.app.games.SeatKind
import org.offark.app.games.Session
import org.offark.app.games.net.GameLink
import org.offark.app.games.net.GameNet
import org.offark.app.games.net.GuestSession
import org.offark.app.games.net.HostedRoom
import org.offark.app.generated.resources.*
import org.offark.app.platform.KeyValueStore
import org.offark.app.platform.PlatformBackHandler
import org.offark.app.tools.ui.BigButton
import org.offark.app.tools.ui.NoteCard
import org.offark.app.ui.Centered

/** Where the Games tool is. Kept while the app runs, so a game survives leaving the tool for a moment. */
object GamesNav {
    sealed interface Screen
    data object Hub : Screen
    data class Setup(val def: GameDef<*, *>) : Screen
    data object HostLobby : Screen
    data object GuestLobby : Screen
    data class Play(val session: Session<*, *>) : Screen

    var screen by mutableStateOf<Screen>(Hub)
    /** Long-lived: the machine keeps playing while the screen is rebuilt. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    fun back() {
        when (val s = screen) {
            is Play -> { if (s.session is GuestSession<*, *>) GameNet.leaveGuest() else if (GameNet.hosted?.session === s.session) GameNet.closeHosted(); s.session.close(); screen = Hub }
            HostLobby -> { GameNet.closeHosted(); screen = Hub }
            GuestLobby -> { GameNet.leaveGuest(); screen = Hub }
            is Setup -> screen = Hub
            Hub -> {}
        }
    }

    /** One step back inside the tool (the top bar's arrow); false on the list of games, where the tool closes. */
    fun goBack(): Boolean {
        if (screen == Hub) return false
        back()
        return true
    }
}

@Composable
fun GamesTool(params: Map<String, String> = emptyMap()) {
    LaunchedEffect(params["juego"] ?: params["game"]) {
        (params["juego"] ?: params["game"])?.let { id -> Games.byId(id)?.let { GamesNav.screen = GamesNav.Setup(it) } }
    }
    DisposableEffect(Unit) {
        if (GameLink.supported) GameNet.start()
        onDispose {
            GameNet.stopIfIdle()
            // A game not started yet is not kept: coming back opens the list of games (tester, 30 nov 2026).
            if (GamesNav.screen is GamesNav.Setup) GamesNav.screen = GamesNav.Hub
        }
    }
    PlatformBackHandler(enabled = GamesNav.screen != GamesNav.Hub) { GamesNav.back() }
    when (val s = GamesNav.screen) {
        GamesNav.Hub -> Hub()
        is GamesNav.Setup -> Setup(s.def)
        GamesNav.HostLobby -> GameNet.hosted?.let { HostLobby(it) } ?: run { GamesNav.screen = GamesNav.Hub }
        GamesNav.GuestLobby -> GameNet.guest?.let { GuestLobby(it) } ?: run { GamesNav.screen = GamesNav.Hub }
        is GamesNav.Play -> PlayScreen(s.session)
    }
}

@Composable
private fun Page(content: @Composable () -> Unit) {
    Centered {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) { content() }
    }
}

// ------------------------------------------------------------------ hub
@Composable
private fun Hub() = Page {
    Text(stringResource(Res.string.games_intro), style = MaterialTheme.typography.bodyLarge)
    Nearby()
    for ((section, games) in Games.bySection()) {
        Text(stringResource(section.title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 8.dp))
        GameGrid(games)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GameGrid(games: List<GameDef<*, *>>) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp), maxItemsInEachRow = 2) {
        for (g in games) {
            Card(
                onClick = { GamesNav.screen = GamesNav.Setup(g) },
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                modifier = Modifier.weight(1f).heightIn(min = 112.dp),
            ) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(g.emoji, fontSize = 30.sp)
                    Text(stringResource(g.title), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(g.subtitle), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(playersText(g), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
        if (games.size % 2 == 1) Spacer(Modifier.weight(1f))
    }
}

@Composable
private fun playersText(g: GameDef<*, *>): String = when {
    g.solo -> stringResource(Res.string.games_players_one)
    g.players.first == g.players.last -> stringResource(Res.string.games_players_n, g.players.first)
    else -> stringResource(Res.string.games_players, g.players.first, g.players.last)
}

@Composable
private fun Nearby() {
    if (!GameLink.supported) return
    val rooms = GameNet.rooms
    if (GameNet.wifiOk == false) { NoteCard(stringResource(Res.string.games_no_wifi)); return }
    Text(stringResource(Res.string.games_nearby), style = MaterialTheme.typography.titleLarge)
    // Always shown (owner, 26 nov 2026): with nothing heard, say where rooms come from instead of hiding it.
    if (rooms.isEmpty()) { NoteCard(stringResource(Res.string.games_nearby_empty)); return }
    for (r in rooms) {
        val def = Games.byId(r.info.game) ?: continue
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(def.emoji, fontSize = 28.sp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(def.title), style = MaterialTheme.typography.titleMedium)
                    Text("${r.info.host} · ${r.info.taken}/${r.info.max}", style = MaterialTheme.typography.bodyMedium)
                }
                FilledTonalButton(
                    onClick = { GameNet.join<Any?, Any?>(r)?.let { GamesNav.screen = GamesNav.GuestLobby } },
                    enabled = !r.info.started && r.info.taken < r.info.max,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text(stringResource(Res.string.games_nearby_join)) }
            }
        }
    }
}

// ------------------------------------------------------------------ setup
@Composable
private fun Setup(def: GameDef<*, *>) = Page {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(def.emoji, fontSize = 40.sp)
        Spacer(Modifier.width(12.dp))
        Column {
            Text(stringResource(def.title), style = MaterialTheme.typography.headlineSmall)
            Text(stringResource(def.subtitle), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    def.help?.let { h ->
        var open by remember { mutableStateOf(false) }
        TextButton(onClick = { open = !open }, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(Res.string.games_how)) }
        if (open) NoteCard(stringResource(h))
    }
    val me = GameNet.myName()
    if (def.solo) {
        BigButton(stringResource(Res.string.games_play), onClick = { startLocal(def, listOf(Seat(me, SeatKind.LOCAL))) }, modifier = Modifier.fillMaxWidth())
        return@Page
    }
    var count by remember(def) { mutableStateOf(def.players.first) }
    if (def.players.first != def.players.last) {
        Text(stringResource(Res.string.games_players_count), style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (n in def.players) {
                val sel = n == count
                if (sel) FilledTonalButton(onClick = {}, modifier = Modifier.heightIn(min = 48.dp)) { Text("$n") }
                else OutlinedButton(onClick = { count = n }, modifier = Modifier.heightIn(min = 48.dp)) { Text("$n") }
            }
        }
    }
    val machineName = stringResource(Res.string.games_machine)
    if (def.machine) ModeCard("🤖", stringResource(Res.string.games_mode_ai), null) {
        // Against the machine there is always at least one machine seat (games for 1..n start at 1).
        val n = count.coerceAtLeast(2)
        startLocal(def, listOf(Seat(me, SeatKind.LOCAL)) + (2..n).map { Seat(if (n > 2) "$machineName $it" else machineName, SeatKind.AI) })
    }
    var names by remember(def, count) { mutableStateOf<List<String>?>(null) }
    val playerN = (1..count).map { stringResource(Res.string.games_player_n, it) }
    ModeCard("📱", stringResource(Res.string.games_mode_pass), stringResource(Res.string.games_mode_pass_sub)) {
        names = (0 until count).map { i -> if (i == 0) me else KeyValueStore.get("games.p$i") ?: playerN[i] }
    }
    names?.let { list ->
        NamesDialog(list, onDismiss = { names = null }) { chosen ->
            chosen.forEachIndexed { i, n -> if (i > 0) KeyValueStore.put("games.p$i", n) }
            names = null
            startLocal(def, chosen.map { Seat(it, SeatKind.LOCAL) })
        }
    }
    if (def.network && GameLink.supported) ModeCard("📶", stringResource(Res.string.games_mode_net), stringResource(Res.string.games_mode_net_sub)) {
        @Suppress("UNCHECKED_CAST")
        GameNet.host(def as GameDef<Any?, Any?>)
        GamesNav.screen = GamesNav.HostLobby
    }
    if (def.network && !GameLink.supported) NoteCard(stringResource(Res.string.games_web))
}

@Composable
private fun ModeCard(emoji: String, title: String, sub: String?, onClick: () -> Unit) {
    Card(onClick = onClick, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(14.dp).heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(emoji, fontSize = 28.sp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                if (sub != null) Text(sub, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun NamesDialog(initial: List<String>, onDismiss: () -> Unit, onStart: (List<String>) -> Unit) {
    var names by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.games_players_count)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                names.forEachIndexed { i, n ->
                    OutlinedTextField(n, { v -> names = names.toMutableList().also { it[i] = v.take(20) } }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            }
        },
        confirmButton = { TextButton(onClick = { onStart(names.mapIndexed { i, n -> n.ifBlank { initial[i] } }) }) { Text(stringResource(Res.string.games_start)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.games_cancel)) } },
    )
}

private fun startLocal(def: GameDef<*, *>, seats: List<Seat>) {
    @Suppress("UNCHECKED_CAST")
    val s = HostSession(def as GameDef<Any?, Any?>, seats, GamesNav.scope)
    GamesNav.screen = GamesNav.Play(s)
}

// ------------------------------------------------------------------ lobbies
@Composable
private fun HostLobby(room: HostedRoom<*, *>) = Page {
    Text(stringResource(Res.string.games_lobby_title, GameNet.myName()), style = MaterialTheme.typography.headlineSmall)
    Text("${room.def.emoji} ${stringResource(room.def.title)}", style = MaterialTheme.typography.titleMedium)
    if (GameNet.wifiOk == false) NoteCard(stringResource(Res.string.games_no_wifi), warning = true)
    NoteCard(stringResource(Res.string.games_lobby_wait))
    for (n in room.names()) Text("• $n", style = MaterialTheme.typography.titleMedium)
    val total = 1 + room.guests.size
    var fill by remember { mutableStateOf(false) }
    if (room.def.machine && total < room.def.players.last) {
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { fill = !fill }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = fill, onCheckedChange = null)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(Res.string.games_lobby_fill))
        }
    }
    val canStart = total >= room.def.players.first || (fill && room.def.machine)
    BigButton(stringResource(Res.string.games_start), enabled = canStart, modifier = Modifier.fillMaxWidth(), onClick = {
        val extra = if (fill) (room.def.players.first - total).coerceAtLeast(if (total < 2) 1 else 0) else 0
        room.begin(extra, GamesNav.scope)
        room.session?.let { GamesNav.screen = GamesNav.Play(it) }
    })
    OutlinedButton(onClick = { GamesNav.back() }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(Res.string.games_cancel)) }
}

@Composable
private fun GuestLobby(g: GuestSession<*, *>) = Page {
    LaunchedEffect(g.started) { if (g.started) GamesNav.screen = GamesNav.Play(g) }
    Text("${g.def.emoji} ${stringResource(g.def.title)}", style = MaterialTheme.typography.headlineSmall)
    when {
        g.refused -> NoteCard(stringResource(Res.string.games_lobby_full), warning = true)
        g.closedByHost -> NoteCard(stringResource(Res.string.games_host_closed, g.lobbyPlayers.firstOrNull() ?: ""), warning = true)
        else -> {
            NoteCard(stringResource(Res.string.games_lobby_guest_wait, g.lobbyPlayers.firstOrNull() ?: "…"))
            for (n in g.lobbyPlayers) Text("• $n", style = MaterialTheme.typography.titleMedium)
        }
    }
    OutlinedButton(onClick = { GamesNav.back() }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(Res.string.games_leave)) }
}

// ------------------------------------------------------------------ playing
@Composable
private fun PlayScreen(session: Session<*, *>) {
    @Suppress("UNCHECKED_CAST")
    Play(session as Session<Any?, Any?>)
}

@Composable
private fun <S, M> Play(s: Session<S, M>) = Page {
    val def = s.def
    val view = s.view
    val me = s.perspective
    val winners = s.winners
    val locals = s.seats.indices.filter { s.seats[it].kind == SeatKind.LOCAL }
    // Header: players, scores and whose turn it is
    SeatsHeader(s)
    val guest = s as? GuestSession<*, *>
    if (guest?.lost == true) NoteCard(stringResource(Res.string.games_conn_lost), warning = true)
    if (guest?.closedByHost == true) NoteCard(stringResource(Res.string.games_host_closed, s.seats.firstOrNull()?.name ?: ""), warning = true)
    val room = GameNet.hosted?.takeIf { it.session === s }
    room?.gone?.forEach { seat ->
        NoteCard(stringResource(Res.string.games_gone, s.seats.getOrNull(seat)?.name ?: "")) {
            TextButton(onClick = { room.session?.replaceWithMachine(seat) }, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(Res.string.games_gone_ai)) }
        }
    }
    // Passing one phone with hidden cards: cover the screen until the next player is ready.
    var shownFor by remember { mutableStateOf(-1) }
    val cover = def.hidden && locals.size > 1 && winners == null && me != shownFor
    if (view == null) { Text("…"); return@Page }
    if (cover) {
        Column(Modifier.fillMaxWidth().padding(vertical = 40.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("🙈", fontSize = 64.sp)
            Text(stringResource(Res.string.games_pass_to, s.seats.getOrNull(me)?.name ?: ""), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
            BigButton(stringResource(Res.string.games_pass_ready, s.seats.getOrNull(me)?.name ?: ""), onClick = { shownFor = me })
        }
    } else {
        val myTurn = me in s.localTurn
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            def.board(Board(view, me, myTurn, s.seats) { m -> s.play(me, m) })
        }
    }
    if (winners != null) {
        val text = when {
            // Solo games, and one player alone against the phone's dealer (twenty-one): won or lost, never a draw.
            def.solo || s.seats.size == 1 -> stringResource(if (winners.isNotEmpty()) Res.string.games_win_you else Res.string.games_lost)
            winners.isEmpty() -> stringResource(Res.string.games_draw)
            winners.size == 1 && s.seats.getOrNull(winners[0])?.kind == SeatKind.LOCAL && locals.size == 1 -> stringResource(Res.string.games_win_you)
            else -> stringResource(Res.string.games_win, winners.joinToString(", ") { s.seats.getOrNull(it)?.name ?: "?" })
        }
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(text, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                if (s.canRestart) BigButton(stringResource(Res.string.games_again), onClick = { shownFor = -1; s.again() })
            }
        }
    }
    OutlinedButton(onClick = { GamesNav.back() }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(Res.string.games_leave)) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <S, M> SeatsHeader(s: Session<S, M>) {
    if (s.def.solo) { s.score(0)?.let { Text(it, style = MaterialTheme.typography.titleMedium) }; return }
    val turn = s.turn
    val you = stringResource(Res.string.games_you)
    val singleLocal = s.seats.count { it.kind == SeatKind.LOCAL } == 1
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        s.seats.forEachIndexed { i, seat ->
            val on = i in turn && s.winners == null
            val name = (if (seat.kind == SeatKind.AI) "🤖 " else "") + if (singleLocal && seat.kind == SeatKind.LOCAL) you else seat.name
            Card(colors = CardDefaults.cardColors(containerColor = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh)) {
                Text(
                    name + (s.score(i)?.let { " · $it" } ?: ""),
                    color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                )
            }
        }
    }
    if (s.winners == null) {
        val mine = s.localTurn.isNotEmpty()
        val txt = when {
            mine && singleLocal -> stringResource(Res.string.games_your_turn)
            mine -> stringResource(Res.string.games_turn_of, s.seats.getOrNull(s.perspective)?.name ?: "")
            turn.size == 1 -> stringResource(Res.string.games_turn_of, s.seats.getOrNull(turn.first())?.name ?: "")
            else -> stringResource(Res.string.games_waiting_others)
        }
        Text(txt, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
    }
}

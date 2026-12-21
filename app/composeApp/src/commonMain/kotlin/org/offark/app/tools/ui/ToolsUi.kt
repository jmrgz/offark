package org.offark.app.tools.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.offark.app.generated.resources.*
import org.offark.app.platform.nowMillis
import org.offark.app.tools.Device
import org.offark.app.tools.MaxBrightness
import org.offark.app.ui.AppTheme
import org.offark.app.ui.Centered
import org.offark.app.ui.LocalAppTheme
import org.offark.app.ui.LocalBrand

/**
 * Tools of the "Herramientas" tab. [slug] is the id used in guide deep links (`tool:<slug>`);
 * [aliases] are accepted too (English names, synonyms).
 */
enum class ToolId(
    val slug: String,
    val aliases: Set<String>,
    val title: StringResource,
    val subtitle: StringResource,
    val icon: DrawableResource,
) {
    CPR("metronomo", setOf("rcp", "cpr", "metronome"), Res.string.tool_cpr, Res.string.tool_cpr_sub, Res.drawable.tool_cpr),
    SIGNALS("sos", setOf("morse", "senales", "signals", "estroboscopio", "strobe", "cartel-wifi", "wifi-sign", "baliza", "beacon", "balise", "bluetooth-sos"), Res.string.tool_sos, Res.string.tool_sos_sub, Res.drawable.tool_sos),
    FLASHLIGHT("linterna", setOf("flashlight", "torch", "pantalla", "luz"), Res.string.tool_flashlight, Res.string.tool_flashlight_sub, Res.drawable.tool_flashlight),
    WHISTLE("silbato", setOf("whistle", "alarma", "alarm", "sirena", "siren"), Res.string.tool_whistle, Res.string.tool_whistle_sub, Res.drawable.tool_whistle),
    COMPASS("brujula", setOf("compass", "declinacion", "declination"), Res.string.tool_compass, Res.string.tool_compass_sub, Res.drawable.tool_compass),
    GPS("gps", setOf("coordenadas", "coordinates", "posicion", "position"), Res.string.tool_gps, Res.string.tool_gps_sub, Res.drawable.tool_gps),
    MAP("mapa", setOf("map", "mapas", "maps", "zonas"), Res.string.tool_map, Res.string.tool_map_sub, Res.drawable.ic_map),
    TIMERS("temporizador", setOf("timer", "timers", "temporizadores", "hervir", "lejia"), Res.string.tool_timers, Res.string.tool_timers_sub, Res.drawable.tool_timer),
    SHIFTS("turnos", setOf("turnos-de-guardia", "guardias", "shifts", "watch-shifts", "rota", "cuadrante", "relevo", "gardes", "turnos-de-guarda"), Res.string.tool_shifts, Res.string.tool_shifts_sub, Res.drawable.tool_shifts),
    QUAKE("sismografo", setOf("temblores", "terremoto", "seismograph", "earthquake", "sismographe", "seismografo", "golpe-de-presion", "onda-expansiva", "blast"), Res.string.tool_quake, Res.string.tool_quake_sub, Res.drawable.tool_quake),
    FALL("caidas", setOf("detector-de-caidas", "caida", "fall", "falls", "chute", "chutes", "queda", "quedas", "inmovilidad", "mayores", "persona-sola"), Res.string.tool_fall, Res.string.tool_fall_sub, Res.drawable.tool_fall),
    CHECK_IN("si-no-vuelvo", setOf("aviso-si-no-vuelvo", "hombre-muerto", "dead-man", "check-in", "checkin", "salida", "volver", "estar-bien"), Res.string.tool_checkin, Res.string.tool_checkin_sub, Res.drawable.tool_checkin),
    TOURNIQUET("torniquete", setOf("tourniquet"), Res.string.tool_tourniquet, Res.string.tool_tourniquet_sub, Res.drawable.tool_tourniquet),
    MEDS("medicacion", setOf("medication", "medicamentos", "meds"), Res.string.tool_meds, Res.string.tool_meds_sub, Res.drawable.tool_meds),
    PHRASES("frases", setOf("phrases", "idiomas", "languages"), Res.string.tool_phrases, Res.string.tool_phrases_sub, Res.drawable.tool_phrases),
    TRANSLATE("traducir", setOf("translate", "traductor", "translator", "traduccion", "translation"), Res.string.tool_translate, Res.string.tool_translate_sub, Res.drawable.tool_translate),
    PICTOS("pictogramas", setOf("pictos", "pictograms", "simbolos", "symbols", "saac", "aac"), Res.string.tool_pictos, Res.string.tool_pictos_sub, Res.drawable.tool_pictos),
    WHITEBOARD("pizarra", setOf("whiteboard", "dibujo", "draw", "croquis", "sketch", "cartel", "sign"), Res.string.tool_pizarra, Res.string.tool_pizarra_sub, Res.drawable.tool_pizarra),
    MESSAGES("mensajes", setOf("messages", "mensaje", "message", "qr", "lxmf"), Res.string.tool_messages, Res.string.tool_messages_sub, Res.drawable.tool_messages),
    RADIO("radio", setOf("radio-emergencia", "emergency-radio", "emisora", "emisoras", "frecuencias", "frequencies", "fm", "am", "rtty", "psk31", "onda-corta", "shortwave"), Res.string.tool_radio, Res.string.tool_radio_sub, Res.drawable.tool_radio),
    SOUND_MSG("mensajes-sonido", setOf("sound-messages", "sonido", "sound", "walkie", "modem", "tonos", "tones", "sstv", "robot36", "fotos-sonido", "photos-sound", "dtmf", "tonos-teclado", "keypad-tones"), Res.string.tool_sound, Res.string.tool_sound_sub, Res.drawable.tool_sound),
    QR_FILES("archivos-qr", setOf("qr-files", "qr-animado", "animated-qr", "fichiers-qr", "arquivos-qr", "pasar-archivo"), Res.string.tool_qrfiles, Res.string.tool_qrfiles_sub, Res.drawable.ic_qr),
    BOARDS("tableros", setOf("boards", "kanban", "comunidad", "community", "organizar", "grupo", "huerto", "proyecto", "necesidades", "ofertas", "tableaux", "quadros"), Res.string.tool_boards, Res.string.tool_boards_sub, Res.drawable.ic_users),
    BOARD("tablon", setOf("board", "noticeboard", "avisos", "tablón", "anuncios", "avisos-cercanos", "nearby-notices", "annonces-proches", "avisos-proximos"), Res.string.tool_tablon, Res.string.tool_tablon_sub, Res.drawable.tool_tablon),
    // Tools pack (F30-F34)
    BAROMETER("barometro", setOf("barometer", "altimetro", "altimeter", "presion", "pressure", "tiempo", "weather"), Res.string.tool_baro, Res.string.tool_baro_sub, Res.drawable.tool_barometer),
    SUN_MOON("sol-luna", setOf("sol", "luna", "sun", "moon", "sun-moon", "amanecer", "atardecer", "sunrise", "sunset", "dar-la-vuelta", "hora-de-volver", "turn-back", "demi-tour", "meia-volta"), Res.string.tool_sunmoon, Res.string.tool_sunmoon_sub, Res.drawable.tool_sunmoon),
    STARS("estrellas", setOf("stars", "star", "estrella", "polar", "polaris", "cruz-del-sur", "southern-cross", "constelaciones", "constellations", "cielo", "sky", "mapa-estelar", "star-map"), Res.string.tool_stars, Res.string.tool_stars_sub, Res.drawable.tool_stars),
    RULER("regla", setOf("ruler", "regle", "regua", "medir", "measure", "centimetros", "cm", "mm", "pulgadas", "inches"), Res.string.tool_ruler, Res.string.tool_ruler_sub, Res.drawable.tool_ruler),
    LEVEL("nivel", setOf("level", "inclinometro", "inclinometer", "pendiente", "slope", "altura", "height"), Res.string.tool_level, Res.string.tool_level_sub, Res.drawable.tool_level),
    PEDOMETER("podometro", setOf("pedometer", "pasos", "steps", "distancia"), Res.string.tool_steps, Res.string.tool_steps_sub, Res.drawable.tool_steps),
    SENTINEL("centinela", setOf("sentinel", "sentinelle", "sentinela", "vigilancia", "guardia", "guard", "alarma-puerta", "intruso"), Res.string.tool_sentinel, Res.string.tool_sentinel_sub, Res.drawable.tool_sentinel),
    LIGHT_ALARM("luz-alarma", setOf("luxometro", "lux", "light-meter", "alarma-fuerte", "loud-alarm"), Res.string.tool_lightalarm, Res.string.tool_lightalarm_sub, Res.drawable.tool_lightalarm),
    RADAR("radar-bluetooth", setOf("radar", "bluetooth-radar", "sensores", "sensors", "capteurs", "co2", "dioxido-de-carbono", "aire", "air", "ventilar", "termometro", "thermometer", "higrometro", "presencia", "presence", "presenca", "aparatos-cerca", "intrusos"), Res.string.tool_radar, Res.string.tool_radar_sub, Res.drawable.tool_radar),
    RESECTION("sin-gps", setOf("donde-estoy", "triangular", "triangulate", "resection", "rumbos", "sans-gps", "sem-gps", "without-gps", "where-am-i"), Res.string.tool_resection, Res.string.tool_resection_sub, Res.drawable.tool_resection),
    SOLAR("panel-solar", setOf("solar", "placa-solar", "panneau-solaire", "painel-solar", "solar-panel", "cargador-solar", "solar-charger"), Res.string.tool_solar, Res.string.tool_solar_sub, Res.drawable.tool_solar),
    LIGHTNING("rayos", setOf("rayo", "lightning", "trueno", "thunder", "tormenta-electrica", "foudre", "eclair", "orage", "raio", "trovao", "30-30"), Res.string.tool_lightning, Res.string.tool_lightning_sub, Res.drawable.tool_lightning),
    METAL("detector-metales", setOf("metal", "metales", "metal-detector", "metaux", "metais", "iman", "magnet", "magnetometro", "magnetometer", "buscar-llaves"), Res.string.tool_metal, Res.string.tool_metal_sub, Res.drawable.tool_metal),
    CALCULATORS("calculadoras", setOf("calculadora", "calculators", "calculator", "calc", "unidades", "units", "raciones", "rations", "bateria", "battery"), Res.string.tool_calcs, Res.string.tool_calcs_sub, Res.drawable.ic_calculator),
    PANTRY("despensa", setOf("pantry", "inventario", "inventory", "caducidades", "expiry"), Res.string.tool_pantry, Res.string.tool_pantry_sub, Res.drawable.tool_pantry),
    DIARY("diario", setOf("diary", "journal", "log", "incidencias", "sintomas", "symptoms"), Res.string.tool_diary, Res.string.tool_diary_sub, Res.drawable.tool_diary),
    DOCS("documentos", setOf("documents", "docs", "papeles", "papers", "dni", "pasaporte", "passport", "seguros", "insurance", "recetas"), Res.string.tool_docs, Res.string.tool_docs_sub, Res.drawable.tool_docs),
    GAMES("juegos", setOf("games", "game", "juego", "jeux", "jogos", "ocio", "leisure"), Res.string.tool_games, Res.string.tool_games_sub, Res.drawable.tool_games),
    ;

    companion object {
        fun of(slug: String): ToolId? {
            val s = slug.trim().lowercase()
            return entries.firstOrNull { it.slug == s || s in it.aliases }
        }
    }
}

/**
 * Guide deep links: `tool:<slug>[?key=value&...]`, e.g. `tool:temporizador?min=30`,
 * `tool:sos?text=AYUDA`. Unknown tools are ignored by the caller.
 */
object ToolLink {
    fun isTool(href: String) = href.trim().startsWith("tool:", ignoreCase = true)

    fun parse(href: String): Pair<ToolId, Map<String, String>>? {
        if (!isTool(href)) return null
        val rest = href.trim().substring(5).removePrefix("//")
        val id = ToolId.of(rest.substringBefore('?').substringBefore('#')) ?: return null
        val params = rest.substringAfter('?', "").split('&').filter { '=' in it }.associate {
            it.substringBefore('=').lowercase() to decode(it.substringAfter('='))
        }
        return id to params
    }

    private fun decode(s: String): String {
        val out = StringBuilder()
        val bytes = mutableListOf<Byte>()
        var i = 0
        fun flush() { if (bytes.isNotEmpty()) { out.append(bytes.toByteArray().decodeToString()); bytes.clear() } }
        while (i < s.length) {
            val c = s[i]
            if (c == '%' && i + 2 <= s.lastIndex) {
                val v = s.substring(i + 1, i + 3).toIntOrNull(16)
                if (v != null) { bytes += v.toByte(); i += 3; continue }
            }
            flush()
            out.append(if (c == '+') ' ' else c)
            i++
        }
        flush()
        return out.toString()
    }
}

/** Sections of the Tools tab, in order. Every [ToolId] is in exactly one (checked by ToolGroupsTest). */
enum class ToolGroup(val title: StringResource, val tools: List<ToolId>) {
    EMERGENCY(Res.string.tools_group_emergency, listOf(ToolId.CPR, ToolId.SIGNALS, ToolId.FLASHLIGHT, ToolId.WHISTLE, ToolId.TOURNIQUET, ToolId.CHECK_IN, ToolId.FALL)),
    ORIENTATION(Res.string.tools_group_orient, listOf(ToolId.COMPASS, ToolId.GPS, ToolId.RESECTION, ToolId.MAP, ToolId.BAROMETER, ToolId.LIGHTNING, ToolId.SUN_MOON, ToolId.SOLAR, ToolId.STARS)),
    MEASURE(Res.string.tools_group_measure, listOf(ToolId.LEVEL, ToolId.RULER, ToolId.PEDOMETER, ToolId.LIGHT_ALARM, ToolId.QUAKE, ToolId.RADAR, ToolId.METAL, ToolId.CALCULATORS)),
    ORGANISE(Res.string.tools_group_org, listOf(ToolId.BOARDS, ToolId.SHIFTS, ToolId.TIMERS, ToolId.MEDS, ToolId.PANTRY, ToolId.DIARY, ToolId.DOCS)),
    COMMUNICATE(Res.string.tools_group_comm, listOf(ToolId.MESSAGES, ToolId.SOUND_MSG, ToolId.QR_FILES, ToolId.BOARD, ToolId.RADIO, ToolId.PHRASES, ToolId.TRANSLATE, ToolId.PICTOS, ToolId.WHITEBOARD)),
    LEISURE(Res.string.tools_group_leisure, listOf(ToolId.GAMES)),
}

/** Tools shown as a card of their own (Home and the top of Tools), in no group: the sentinel (owner, 17 dec 2026). */
val FeaturedTools = listOf(ToolId.SENTINEL)

// ---------------------------------------------------------------------------
// Tab root: grid of tools, in sections
// ---------------------------------------------------------------------------
@Composable
fun ToolsScreen(onAsk: () -> Unit = {}, onTool: (ToolId) -> Unit) {
    LaunchedEffect(Unit) { org.offark.app.tools.Pantry.list.ensureLoaded() }
    val rotate = org.offark.app.tools.Pantry.rotateSoon(org.offark.app.tools.Pantry.list.items, org.offark.app.platform.todayEpochDay()).size
    Centered {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 150.dp),
            contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(Res.string.tab_tools), style = MaterialTheme.typography.headlineSmall)
                    Text(
                        stringResource(Res.string.tools_intro),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) { AskToolCard(onAsk) }
            // The sentinel is a feature of its own, not one more emergency tool (owner, 17 dec 2026)
            if (Device.isAndroid) item(span = { GridItemSpan(maxLineSpan) }) {
                org.offark.app.sentinel.ui.SentinelFeatureCard(onClick = { onTool(ToolId.SENTINEL) })
            }
            if (!Device.isAndroid) item(span = { GridItemSpan(maxLineSpan) }) { OnlyAndroidCard(stringResource(Res.string.tools_web_note)) }
            ToolGroup.entries.forEach { g ->
                item(span = { GridItemSpan(maxLineSpan) }, key = "group-" + g.name) {
                    Text(
                        stringResource(g.title), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                items(g.tools, key = { it.slug }) { t ->
                    ToolTile(t, badge = if (t == ToolId.PANTRY && rotate > 0) stringResource(Res.string.pantry_badge, rotate) else null) { onTool(t) }
                }
            }
        }
    }
}

/** "Pregunta a OffArk" (F18): not a ToolId (it needs the guides), a wide card above the tools. */
@Composable
private fun AskToolCard(onClick: () -> Unit) {
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp),
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(Res.drawable.ic_tip), null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(34.dp))
            Spacer(Modifier.width(12.dp))
            Column {
                Text(stringResource(Res.string.ia_tool_title), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                Text(stringResource(Res.string.ia_tool_sub), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
            }
        }
    }
}

@Composable
private fun ToolTile(t: ToolId, badge: String? = null, onClick: () -> Unit) {
    val emergency = t == ToolId.CPR || t == ToolId.SIGNALS
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp)),
    ) {
        Column(Modifier.padding(14.dp)) {
            Icon(
                painterResource(t.icon), null,
                tint = if (emergency && LocalAppTheme.current != AppTheme.NIGHT) LocalBrand.current.emergency else MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(34.dp),
            )
            Spacer(Modifier.height(6.dp))
            Text(stringResource(t.title), style = MaterialTheme.typography.titleMedium, lineHeight = 22.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(2.dp))
            Text(stringResource(t.subtitle), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (badge != null) {
                Spacer(Modifier.height(6.dp))
                Text(
                    badge, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.tertiaryContainer).padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
        }
    }
}

/** Opens one tool. [params] come from deep links (`tool:temporizador?min=30`). */
@Composable
fun ToolScreen(id: ToolId, params: Map<String, String>, onLink: (String) -> Unit = {}, onTool: (ToolId) -> Unit) {
    when (id) {
        ToolId.COMPASS -> CompassTool(onOpenGps = { onTool(ToolId.GPS) })
        ToolId.GPS -> GpsTool()
        ToolId.MAP -> org.offark.app.maps.ui.MapTool(params)
        ToolId.FLASHLIGHT -> FlashlightTool()
        ToolId.SIGNALS -> SignalsTool(params["text"])
        ToolId.WHISTLE -> WhistleTool()
        ToolId.CPR -> CprTool(params["mode"] == "30:2" || params["ciclo"] == "30:2" || params["cycle"] == "30", onLink)
        ToolId.TIMERS -> TimersTool(org.offark.app.tools.algo.TimerInput.prefill(params), params["label"] ?: params["etiqueta"])
        ToolId.TOURNIQUET -> TourniquetTool(onDiary = { onLink("tool:diario?cat=incidencia") })
        ToolId.MEDS -> MedsTool(onDiary = { onLink("tool:diario?cat=medicacion") })
        ToolId.PHRASES -> PhrasesTool(onOpenPictograms = { onTool(ToolId.PICTOS) }, onOpenTranslate = { onTool(ToolId.TRANSLATE) })
        ToolId.TRANSLATE -> TranslateTool(params, onOpenPhrases = { onTool(ToolId.PHRASES) }, onLink = onLink)
        ToolId.PICTOS -> PictogramsTool(onOpenPhrases = { onTool(ToolId.PHRASES) })
        ToolId.WHITEBOARD -> WhiteboardTool(params["cartel"] ?: params["texto"] ?: params["text"], params["abrir"] ?: params["open"], onSendQr = { onTool(ToolId.QR_FILES) })
        ToolId.MESSAGES -> org.offark.app.messages.ui.MessagesTool(params)
        ToolId.BOARD -> org.offark.app.messages.ui.BoardTool(params)
        ToolId.BOARDS -> org.offark.app.community.ui.BoardsTool()
        ToolId.SHIFTS -> org.offark.app.shifts.ui.ShiftsTool()
        ToolId.QUAKE -> org.offark.app.quake.ui.QuakeTool()
        ToolId.RADAR -> RadarTool()
        ToolId.LIGHTNING -> LightningTool()
        ToolId.SOLAR -> SolarTool(onTool)
        ToolId.RESECTION -> ResectionTool()
        ToolId.METAL -> MetalTool()
        ToolId.FALL -> org.offark.app.fall.ui.FallTool(onOpenMessages = { onTool(ToolId.MESSAGES) })
        ToolId.CHECK_IN -> org.offark.app.checkin.ui.CheckInTool(onOpenMessages = { onTool(ToolId.MESSAGES) })
        ToolId.RADIO -> RadioTool(onLink)
        ToolId.BAROMETER -> BarometerTool()
        ToolId.SUN_MOON -> SunMoonTool(onTool)
        ToolId.STARS -> StarsTool(onTool)
        ToolId.LEVEL -> LevelTool(params["v"], onTool)
        ToolId.RULER -> RulerTool()
        ToolId.PEDOMETER -> PedometerTool()
        ToolId.SENTINEL -> org.offark.app.sentinel.ui.SentinelTool()
        ToolId.LIGHT_ALARM -> LightAlarmTool()
        ToolId.CALCULATORS -> CalculatorsTool(params["v"], onLink)
        ToolId.PANTRY -> PantryTool()
        ToolId.DIARY -> DiaryTool(params["cat"], params["texto"] ?: params["text"])
        ToolId.DOCS -> DocumentsTool()
        ToolId.SOUND_MSG -> SoundMessagesTool()
        ToolId.QR_FILES -> org.offark.app.qrfile.ui.QrFileTool(onOpenWhiteboard = { onTool(ToolId.WHITEBOARD) })
        // The quiz links each answer to its guide.
        ToolId.GAMES -> androidx.compose.runtime.CompositionLocalProvider(org.offark.app.games.LocalGameLink provides onLink) {
            org.offark.app.games.ui.GamesTool(params)
        }
    }
}

// ---------------------------------------------------------------------------
// Shared pieces
// ---------------------------------------------------------------------------

/** Scrollable, centred column with the standard padding. */
@Composable
fun ToolColumn(content: @Composable ColumnScope.() -> Unit) {
    Centered {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) { content() }
    }
}

/** "Only on Android" card for the browser preview. */
@Composable
fun OnlyAndroidCard(text: String) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.tertiaryContainer).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(Res.drawable.ic_alert), null, tint = MaterialTheme.colorScheme.onTertiaryContainer, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(10.dp))
        Column {
            Text(stringResource(Res.string.tools_android_only), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onTertiaryContainer)
            Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onTertiaryContainer)
        }
    }
}

/** Neutral or warning information card. */
@Composable
fun NoteCard(text: String, warning: Boolean = false, title: String? = null, icon: DrawableResource? = null, content: @Composable () -> Unit = {}) {
    val bg = if (warning) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.surfaceContainer
    val fg = if (warning) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onSurface
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(bg)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp)).padding(14.dp),
        verticalAlignment = Alignment.Top,
    ) {
        val ic = icon ?: if (warning) Res.drawable.ic_alert else null
        if (ic != null) {
            Icon(painterResource(ic), null, tint = fg, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(10.dp))
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (title != null) Text(title, style = MaterialTheme.typography.titleSmall, color = fg)
            Text(text, style = MaterialTheme.typography.bodyMedium, color = fg)
            // Text buttons take the accent colour: light teal on the yellow warning card was hard to read.
            if (warning) MaterialTheme(colorScheme = MaterialTheme.colorScheme.copy(primary = fg), typography = MaterialTheme.typography, shapes = MaterialTheme.shapes) { content() }
            else content()
        }
    }
}

/**
 * One-tap plain-language explanation: a "?" row that opens a short card underneath.
 * For terms a non-technical user would not know (owner feedback, 18 Nov 2026).
 */
@Composable
fun HelpExpander(title: String, modifier: Modifier = Modifier, startOpen: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    var open by remember { mutableStateOf(startOpen) }
    val primary = MaterialTheme.colorScheme.primary
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
            .background(if (open) MaterialTheme.colorScheme.surfaceContainer else Color.Transparent)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp)),
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { open = !open }.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(28.dp).clip(RoundedCornerShape(14.dp)).background(primary), contentAlignment = Alignment.Center) {
                Text("?", color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            }
            Spacer(Modifier.width(10.dp))
            Text(title, style = MaterialTheme.typography.titleSmall, color = primary, modifier = Modifier.weight(1f))
            Text(if (open) "−" else "+", style = MaterialTheme.typography.titleLarge, color = primary)
        }
        if (open) Column(
            Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) { content() }
    }
}

/** Body text for [HelpExpander] cards. */
@Composable
fun HelpText(text: String, strong: Boolean = false) {
    Text(text, style = MaterialTheme.typography.bodyLarge, fontWeight = if (strong) FontWeight.SemiBold else FontWeight.Normal)
}

/** Large primary action (min 64 dp tall), optionally in emergency red. */
@Composable
fun BigButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, emergency: Boolean = false, icon: DrawableResource? = null, enabled: Boolean = true) {
    val brand = LocalBrand.current
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(16.dp),
        colors = if (emergency) ButtonDefaults.buttonColors(containerColor = brand.emergency, contentColor = brand.onEmergency) else ButtonDefaults.buttonColors(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
        modifier = modifier.heightIn(min = 64.dp),
    ) {
        if (icon != null) {
            Icon(painterResource(icon), null, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(10.dp))
        }
        Text(text, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
    }
}

/** Ticks every [periodMs] and returns the current wall-clock time (for elapsed/remaining labels). */
@Composable
fun rememberNow(periodMs: Long = 1000): Long {
    var now by remember { mutableLongStateOf(nowMillis()) }
    LaunchedEffect(periodMs) {
        while (true) { now = nowMillis(); delay(periodMs) }
    }
    return now
}

/** "4:05" / "1:02:03" */
fun clock(ms: Long): String {
    val s = (if (ms < 0) 0 else ms) / 1000
    val h = s / 3600; val m = (s % 3600) / 60; val sec = s % 60
    return if (h > 0) "$h:${m.toString().padStart(2, '0')}:${sec.toString().padStart(2, '0')}" else "$m:${sec.toString().padStart(2, '0')}"
}

/** "47 min" / "2 h 05 min" / "3 d 4 h" */
fun ago(ms: Long): String {
    val min = (if (ms < 0) 0 else ms) / 60_000
    return when {
        min < 60 -> "$min min"
        min < 48 * 60 -> "${min / 60} h ${(min % 60).toString().padStart(2, '0')} min"
        else -> "${min / 1440} d ${(min % 1440) / 60} h"
    }
}

// ---------------------------------------------------------------------------
// Full-screen light (screen torch, SOS/Morse on the screen)
// ---------------------------------------------------------------------------

/**
 * Global full-screen light drawn by AppRoot above everything (so it covers the bars too).
 * [lit] toggles between the light colour and black; tapping anywhere calls [onClose].
 */
object LightOverlay {
    var visible by mutableStateOf(false)
        private set
    var lit by mutableStateOf(true)
    var red by mutableStateOf(false)
        private set
    private var onClose: (() -> Unit)? = null

    fun show(red: Boolean, onClose: () -> Unit) {
        this.red = red; this.onClose = onClose; lit = true; visible = true
    }

    fun hide() { visible = false; onClose = null }

    fun close() { val c = onClose; hide(); c?.invoke() }
}

@Composable
fun LightOverlayView() {
    if (!LightOverlay.visible) return
    MaxBrightness()
    org.offark.app.tools.KeepScreenOn()
    val light = if (LightOverlay.red) Color(0xFFFF0000) else Color.White
    Box(
        Modifier.fillMaxSize().background(if (LightOverlay.lit) light else Color.Black)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { LightOverlay.close() },
        contentAlignment = Alignment.BottomCenter,
    ) {
        Text(
            stringResource(Res.string.tools_tap_to_close),
            color = if (LightOverlay.lit) Color(0x99000000) else Color(0x99FFFFFF),
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(bottom = 48.dp),
        )
    }
}

/** Asks once per app session before any flashing output (WCAG 2.3.1; flashes are kept <= 3/s). */
object Photosensitivity {
    var acknowledged by mutableStateOf(false)
}

@Composable
fun PhotosensitivityDialog(onAccept: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(painterResource(Res.drawable.ic_alert), null, modifier = Modifier.size(28.dp)) },
        title = { Text(stringResource(Res.string.photo_title)) },
        text = { Text(stringResource(Res.string.photo_text), style = MaterialTheme.typography.bodyLarge) },
        confirmButton = {
            Button(onClick = { Photosensitivity.acknowledged = true; onAccept() }) { Text(stringResource(Res.string.photo_ok)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } },
    )
}

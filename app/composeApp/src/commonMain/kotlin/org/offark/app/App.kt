package org.offark.app

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.offark.app.data.AppSettings
import org.offark.app.data.ContentRepository
import org.offark.app.data.Library
import org.offark.app.data.ThemePref
import org.offark.app.generated.resources.*
import org.offark.app.platform.LocalAppLocale
import org.offark.app.platform.PlatformBackHandler
import org.offark.app.platform.SystemBarsAppearance
import org.offark.app.ui.CategoryScreen
import org.offark.app.ui.GuideScreen
import org.offark.app.ui.HomeScreen
import org.offark.app.ui.BlockScreen
import org.offark.app.ui.blockName
import org.offark.app.maps.ui.MapTool
import org.offark.app.ui.OffArkTheme
import org.offark.app.ui.AppTheme
import org.jetbrains.compose.resources.painterResource
import androidx.compose.foundation.layout.size
import androidx.compose.ui.unit.dp
import org.offark.app.ui.SearchScreen
import org.offark.app.ui.SettingsScreen
import org.offark.app.ui.UsbScreen
import org.offark.app.ui.AppNav
import org.offark.app.ui.TipsScreen
import org.offark.app.ui.EmergencyNumbersScreen
import org.offark.app.ui.PlanSummaryScreen
import org.offark.app.ui.MedicalCardScreen
import org.offark.app.ui.emergencyServicesNote
import org.offark.app.data.EmergencyNumbers
import androidx.compose.runtime.LaunchedEffect
import org.jetbrains.compose.resources.DrawableResource
import org.offark.app.tools.ui.LightOverlay
import org.offark.app.ui.AskLink
import org.offark.app.tools.ui.LightOverlayView
import org.offark.app.tools.ui.ToolId
import org.offark.app.tools.ui.ToolLink
import org.offark.app.tools.ui.ToolScreen
import org.offark.app.tools.ui.ToolsScreen
import org.offark.app.messages.IncomingLinks
import org.offark.app.messages.ui.MessagesNav

/**
 * Bottom-navigation tabs, in display order (Home v2: Inicio · Mapa · Herramientas · Mi kit; Search
 * is the field at the top of Home and Settings the gear of its header, both pushed as [Screen]s).
 * To add a tab: add an entry here (label + Material [icon] or a composeResources [drawable]) and a
 * branch in AppRoot's `when (nav.tab)`.
 */
enum class Tab(val label: StringResource, val icon: ImageVector?, val drawable: DrawableResource? = null) {
    HOME(Res.string.tab_home, Icons.Default.Home),
    MAP(Res.string.tab_map, null, Res.drawable.ic_map),
    TOOLS(Res.string.tab_tools, null, Res.drawable.ic_tools),
    USB(Res.string.tab_usb, null, Res.drawable.cat_preparacion), // "Mi kit" (id kept: was "Pendrive")
}

sealed interface Screen {
    data object Root : Screen
    data class Category(val id: String) : Screen
    data class Guide(val id: String) : Screen
    data class Tips(val category: String?) : Screen
    data object EmergencyNumbers : Screen
    data class PlanSummary(val guideId: String) : Screen
    data class Tool(val id: ToolId, val params: Map<String, String> = emptyMap()) : Screen
    data object MedicalCard : Screen
    data object Search : Screen
    /** "Pregunta a OffArk" (F18): answers from the guides; shares the query with Search. */
    data object Ask : Screen
    /** "Charlar con la IA" (30 nov 2026): a chat with the phone's model, on its own screen. */
    data object AiChat : Screen
    data object Settings : Screen
    data class Block(val id: String) : Screen
    data object KitPrep : Screen
    data object ShareApp : Screen
    data object Protect : Screen
    /** "En tus bibliotecas" (F44): an article of a ZIM library, in the in-app viewer. */
    data class ZimArticle(val bookId: String, val path: String) : Screen
}

/** Simple navigation state: one tab + a back stack of pushed screens. */
class Nav : AppNav {
    var tab by mutableStateOf(Tab.HOME)
    val stack = mutableStateListOf<Screen>()
    val current: Screen get() = stack.lastOrNull() ?: Screen.Root
    fun push(s: Screen) { stack += s }
    fun select(t: Tab) { tab = t; stack.clear() }
    fun canGoBack() = stack.isNotEmpty() || tab != Tab.HOME
    fun back() { if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex) else tab = Tab.HOME }

    override fun openCategory(id: String) = push(Screen.Category(id))
    override fun openGuide(id: String) = push(Screen.Guide(id))
    override fun openTips(category: String?) = push(Screen.Tips(category))
    override fun openEmergencyNumbers() = push(Screen.EmergencyNumbers)
    override fun openPlanSummary(guideId: String) = push(Screen.PlanSummary(guideId))
    override fun openTool(href: String) {
        // A2: tool:kit / tool:kit?v=preparar / tool:kit?v=compartir open Mi kit, its wizard or "Compartir OffArk".
        when (org.offark.app.ui.KitLink.parse(href)) {
            org.offark.app.ui.KitLink.Target.KIT -> return openUsb()
            org.offark.app.ui.KitLink.Target.PREPARE -> return openKitPrep()
            org.offark.app.ui.KitLink.Target.SHARE -> return openShareApp()
            null -> {}
        }
        if (AskLink.matches(href)) return openAsk()
        // "guide:<id>" from a tool screen (e.g. the CPR metronome -> the CPR guide).
        if (href.startsWith("guide:")) return openGuide(href.removePrefix("guide:"))
        ToolLink.parse(href)?.let { (id, params) -> push(Screen.Tool(id, params)) }
    }
    fun openTool(id: ToolId) = push(Screen.Tool(id))
    override fun openUsb() = select(Tab.USB)
    override fun openMedicalCard() = push(Screen.MedicalCard)
    // Search and Ask share one slot of the back stack: switching between them replaces it.
    override fun openSearch() {
        when (current) {
            Screen.Search -> {}
            Screen.Ask -> stack[stack.lastIndex] = Screen.Search
            else -> push(Screen.Search)
        }
    }
    override fun openAsk() {
        when (current) {
            Screen.Ask -> {}
            Screen.Search -> stack[stack.lastIndex] = Screen.Ask
            else -> push(Screen.Ask)
        }
    }
    override fun openAiChat() { if (current != Screen.AiChat) push(Screen.AiChat) }
    override fun openSettings() { if (current != Screen.Settings) push(Screen.Settings) }
    override fun openBlock(id: String) = push(Screen.Block(id))
    override fun openKitPrep() { if (current != Screen.KitPrep) push(Screen.KitPrep) }
    override fun openMap() = select(Tab.MAP)
    override fun openShareApp() { if (current != Screen.ShareApp) push(Screen.ShareApp) }
    override fun openProtect() { if (current != Screen.Protect) push(Screen.Protect) }
    fun openZimArticle(bookId: String, path: String) = push(Screen.ZimArticle(bookId, path))
    /** The library's home: back to it if it is already in the stack, so "back" never goes round in circles. */
    fun openZimHome(bookId: String) {
        val home = Screen.ZimArticle(bookId, "")
        val at = stack.lastIndexOf(home)
        if (at < 0) push(home) else while (stack.lastIndex > at) stack.removeAt(stack.lastIndex)
    }
}

/**
 * F38: screens with personal data, behind the PIN when "Proteger mis datos" is on: Mi plan forms
 * (template guides) and their summaries, the in-app medical card, my points and routes, messages and
 * the lock settings themselves. The launcher/lock-screen ICE card (MedicalCardActivity) is never locked.
 */
private fun Screen.isPersonal(lib: Library): Boolean = when (this) {
    is Screen.Guide -> lib.guide(id)?.type == "template"
    is Screen.PlanSummary, Screen.MedicalCard, Screen.Protect -> true
    is Screen.Tool -> id == ToolId.MESSAGES || (id == ToolId.MAP && params["v"] in setOf("mios", "punto"))
    else -> false
}

@Composable
fun App() {
    val lang = AppSettings.effectiveLanguage
    CompositionLocalProvider(LocalAppLocale provides lang) {
        key(lang) {
            val systemDark = isSystemInDarkTheme()
            val theme = when (AppSettings.theme) {
                ThemePref.SYSTEM -> if (systemDark) AppTheme.DARK else AppTheme.LIGHT
                ThemePref.LIGHT -> AppTheme.LIGHT
                ThemePref.DARK -> AppTheme.DARK
                ThemePref.NIGHT -> AppTheme.NIGHT
            }
            // Home v3: the teal (or night) header sits behind the status bar, so its icons are always light there.
            val onHome = appNav.tab == Tab.HOME && appNav.stack.isEmpty()
            SystemBarsAppearance(darkBackground = theme != AppTheme.LIGHT, darkStatusBar = theme != AppTheme.LIGHT || onHome)
            OffArkTheme(theme) { AppRoot(lang) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppRoot(lang: String) {
    val nav = remember { appNav }
    var query by rememberSaveable { mutableStateOf("") }
    var showDisclaimer by remember { mutableStateOf(!AppSettings.disclaimerAccepted) }
    val library by produceState<Library?>(null, lang) { value = ContentRepository.library(lang) }
    LaunchedEffect(Unit) { EmergencyNumbers.load() }
    // Alarms, check-in, shifts and the fall detector come back even if the phone did not let the app start by itself
    LaunchedEffect(Unit) { org.offark.app.reminders.Watchers.restore() }
    // Last GPS fix and map camera (encrypted; also moves the old plain copies once, maps M2b).
    LaunchedEffect(Unit) { org.offark.app.tools.SecureLocation.ensureLoaded() }
    // Mi kit status for Home and the tab badge (reads only the catalogue of the chosen folder).
    LaunchedEffect(Unit) { org.offark.app.data.DriveState.ensureLoaded() }
    // "Preparar Mi kit": auto-start after a retry, and refresh the kit status once a kit is written.
    LaunchedEffect(Unit) { org.offark.app.kit.KitEngine.state.collect { org.offark.app.ui.KitWizard.onState(it) } }
    // Messages (F6-F7): its views live on this back stack; lxm:// links that opened the app go there.
    remember { MessagesNav.open = { nav.openTool(it) }; MessagesNav.back = { nav.back() } }
    remember {
        org.offark.app.maps.ui.MapNav.open = { nav.openTool(it) }; org.offark.app.maps.ui.MapNav.back = { nav.back() }
        org.offark.app.maps.ui.MapNav.openKitPrep = { nav.openKitPrep() }
        org.offark.app.zim.ui.ZimNav.open = { b, p -> nav.openZimArticle(b, p) }
        org.offark.app.zim.ui.ZimNav.home = { b -> nav.openZimHome(b) }
        org.offark.app.zim.ui.ZimNav.kit = { nav.openUsb() }
    }
    val incoming = IncomingLinks.pending
    LaunchedEffect(incoming) {
        val cur = nav.current as? Screen.Tool
        val reading = cur?.id == ToolId.MESSAGES && (cur.params["v"] ?: "home") in setOf("home", "contacts")
        if (incoming != null && !reading) nav.openTool("tool:mensajes")
    }

    // A mesh notification asked for a screen (MainActivity.EXTRA_ROUTE).
    val route = org.offark.app.mesh.PendingRoute.route
    LaunchedEffect(route) { if (route != null) { org.offark.app.mesh.PendingRoute.route = null; nav.openTool(route) } }

    PlatformBackHandler(enabled = nav.canGoBack() || LightOverlay.visible) {
        if (LightOverlay.visible) LightOverlay.close() else nav.back()
    }

    val screen = nav.current
    val lib = library
    val title: String? = when (screen) {
        is Screen.Category -> lib?.category(screen.id)?.name
        is Screen.Guide -> lib?.guide(screen.id)?.let { g -> lib.category(g.category)?.name }
        is Screen.Tips -> stringResource(Res.string.tips)
        Screen.EmergencyNumbers -> stringResource(Res.string.emergency_numbers)
        is Screen.PlanSummary -> stringResource(Res.string.form_summary)
        is Screen.Tool -> stringResource(screen.id.title)
        Screen.MedicalCard -> stringResource(Res.string.ficha_title)
        Screen.Search -> stringResource(Res.string.tab_search)
        Screen.Ask -> stringResource(Res.string.ia_title)
        Screen.AiChat -> stringResource(Res.string.llm_chat_title)
        Screen.Settings -> stringResource(Res.string.tab_settings)
        is Screen.Block -> stringResource(blockName(screen.id))
        Screen.KitPrep -> stringResource(Res.string.kitui_title)
        Screen.ShareApp -> stringResource(Res.string.share_title)
        Screen.Protect -> stringResource(Res.string.lock_title)
        is Screen.ZimArticle -> org.offark.app.zim.ui.zimBookTitle(screen.bookId) ?: stringResource(Res.string.zim_section)
        Screen.Root -> null
    }

    Box(Modifier.fillMaxSize()) {
    Scaffold(
        topBar = {
            if (screen != Screen.Root) TopAppBar(
                title = { Text(title ?: "", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = {
                        when {
                            screen is Screen.ZimArticle && org.offark.app.zim.ui.ZimViewerBack.goBack() -> {}
                            // Games: the arrow goes back to the list of games first, like the phone's back button
                            // (tester feedback, 30 nov 2026: leaving a game and coming back opened that game again).
                            screen is Screen.Tool && screen.id == ToolId.GAMES && org.offark.app.games.ui.GamesNav.goBack() -> {}
                            else -> nav.back()
                        }
                    }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(Res.string.back))
                    }
                },
                actions = {
                    // Search stays one tap away while reading (it is no longer a bottom tab).
                    if (screen is Screen.Guide || screen is Screen.Category || screen is Screen.Block || screen is Screen.Tips) {
                        IconButton(onClick = { nav.openSearch() }) {
                            Icon(painterResource(Res.drawable.ic_search), contentDescription = stringResource(Res.string.tab_search), modifier = Modifier.size(24.dp))
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            )
        },
        bottomBar = {
            NavigationBar {
                Tab.entries.forEach { t ->
                    NavigationBarItem(
                        selected = nav.tab == t,
                        onClick = { nav.select(t) },
                        icon = {
                            val badge = t == Tab.USB && org.offark.app.data.Kit.state == org.offark.app.data.KitState.NOT_READY
                            val kitBadge = stringResource(Res.string.kit_badge)
                            BadgedBox(badge = {
                                if (badge) Badge(
                                    containerColor = MaterialTheme.colorScheme.tertiary,
                                    modifier = Modifier.semantics { contentDescription = kitBadge },
                                )
                            }) {
                                if (t.drawable != null) Icon(painterResource(t.drawable), contentDescription = null, modifier = Modifier.size(24.dp))
                                else Icon(t.icon!!, contentDescription = null)
                            }
                        },
                        label = { Text(stringResource(t.label), maxLines = 1, softWrap = false, overflow = TextOverflow.Visible) },
                        colors = NavigationBarItemDefaults.colors(
                            indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            selectedTextColor = MaterialTheme.colorScheme.primary,
                        ),
                    )
                }
            }
        },
    ) { padding ->
        // Home v3 draws its own header behind the status bar (edge to edge), so it skips the top inset.
        val homeRoot = screen == Screen.Root && nav.tab == Tab.HOME
        val dir = LocalLayoutDirection.current
        val contentPadding = if (homeRoot) PaddingValues(
            start = padding.calculateStartPadding(dir), end = padding.calculateEndPadding(dir),
            bottom = padding.calculateBottomPadding(),
        ) else padding
        // Consumed: a screen that pads by the keyboard (Charlar con la IA) does not add the tab bar twice.
        Box(Modifier.fillMaxSize().padding(contentPadding).consumeWindowInsets(contentPadding)) {
            if (lib == null) {
                CircularProgressIndicator(Modifier.align(Alignment.Center))
            } else org.offark.app.lock.LockGate(screen.isPersonal(lib)) { when (screen) {
                is Screen.Category -> CategoryScreen(lib, screen.id, nav)
                is Screen.Guide -> key(screen.id) { GuideScreen(lib, screen.id, nav) }
                is Screen.Tips -> TipsScreen(lib, screen.category)
                Screen.EmergencyNumbers -> EmergencyNumbersScreen(lang)
                is Screen.PlanSummary -> key(screen.guideId) { PlanSummaryScreen(lib, screen.guideId) }
                is Screen.Tool -> key(screen) { ToolScreen(screen.id, screen.params, onLink = { nav.openTool(it) }) { nav.openTool(it) } }
                Screen.MedicalCard -> MedicalCardScreen(lang, onOpenGuide = { nav.openGuide(it) })
                Screen.Search -> SearchScreen(
                    lib, query, { query = it }, onAsk = { nav.openAsk() },
                    onLibraryArticle = { b, p -> nav.openZimArticle(b, p) },
                ) { nav.openGuide(it) }
                Screen.Ask -> org.offark.app.ui.AskScreen(
                    lib, query, { query = it }, onSearchMode = { nav.openSearch() },
                    onGuide = { nav.openGuide(it) }, onTool = { nav.openTool(it) }, onAiChat = { nav.openAiChat() },
                    onLibraryArticle = { b, p -> nav.openZimArticle(b, p) },
                )
                Screen.AiChat -> org.offark.app.ui.AiChatScreen(lang, onKit = { nav.openUsb() }, onGuides = { nav.openAsk() })
                Screen.Settings -> SettingsScreen(onShowDisclaimer = { showDisclaimer = true }, nav = nav)
                is Screen.Block -> key(screen.id) { BlockScreen(lib, screen.id, nav) }
                Screen.KitPrep -> org.offark.app.ui.KitPrepScreen(onOpenKit = { nav.select(Tab.USB) })
                Screen.ShareApp -> org.offark.app.share.ShareAppScreen()
                Screen.Protect -> org.offark.app.lock.ProtectScreen()
                is Screen.ZimArticle -> key(screen) { org.offark.app.zim.ui.ZimArticleScreen(screen.bookId, screen.path) }
                Screen.Root -> when (nav.tab) {
                    Tab.HOME -> HomeScreen(lib, nav, onOpenTools = { nav.select(Tab.TOOLS) })
                    Tab.MAP -> MapTool(emptyMap())
                    Tab.TOOLS -> ToolsScreen(onAsk = { nav.openAsk() }) { nav.openTool(it) }
                    Tab.USB -> UsbScreen(onPrepare = { nav.openKitPrep() }, onShare = { nav.openShareApp() })
                }
            } }
        }
    }

    LightOverlayView()
    }

    if (showDisclaimer) {
        AlertDialog(
            onDismissRequest = { if (AppSettings.disclaimerAccepted) showDisclaimer = false },
            icon = { Icon(painterResource(Res.drawable.ic_alert), contentDescription = null, modifier = Modifier.size(32.dp)) },
            title = { Text(stringResource(Res.string.disclaimer_title)) },
            text = {
                Text(
                    stringResource(Res.string.disclaimer_text) + "\n\n" + emergencyServicesNote(),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                )
            },
            confirmButton = {
                Button(onClick = { AppSettings.acceptDisclaimer(); showDisclaimer = false }) {
                    Text(stringResource(Res.string.disclaimer_accept))
                }
            },
        )
    }
}

/** Survives language changes (which re-key the composition). */
private val appNav = Nav()

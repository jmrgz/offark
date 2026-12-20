package org.offark.app.share

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * "Compartir OffArk" (F36): give the app to someone with no internet.
 *  - the installed APK through the system share sheet (Quick Share / Nearby Share, Bluetooth… whatever
 *    the phone offers; no Play Services in our code),
 *  - a copy of the APK saved where the user picks (Mi kit on the USB drive / microSD),
 *  - a tiny local web page on Wi-Fi ([LocalShare]): the other phone joins this phone's Wi-Fi and
 *    downloads the APK in its browser. Only local network; see org.offark.app.kit.share.
 */
enum class ApkStatus { READY, SPLIT, UNAVAILABLE }

data class ApkInfo(val status: ApkStatus, val fileName: String = "", val sizeBytes: Long = 0, val version: String = "")

const val APK_MIME = "application/vnd.android.package-archive"

expect object AppShare {
    /** False in the browser preview. */
    val supported: Boolean

    /** The installed APK: a single file can be shared; split APKs (Play / bundle installs) cannot. */
    suspend fun apkInfo(): ApkInfo

    /** Copies the APK to the cache as `offark-<version>.apk` and opens the share sheet. */
    suspend fun shareApk(chooserTitle: String): Boolean

    /** "Save as" (system picker) for the APK, e.g. into Mi kit; null where unsupported. Result: true ok, false error, null cancelled. */
    @Composable
    fun rememberApkSaver(onResult: (Boolean?) -> Unit): ((fileName: String) -> Unit)?
}

/** File name of the shared APK: `offark-<version>.apk` (version sanitised for file systems). */
fun apkFileName(version: String): String =
    "offark-" + version.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "app" } + ".apk"

// ---------------------------------------------------------------------------
// Local Wi-Fi page
// ---------------------------------------------------------------------------
enum class ShareProblem { NO_APK, SPLIT_APK, PORT, NO_NETWORK, HOTSPOT_UNSUPPORTED, HOTSPOT_INCOMPATIBLE, HOTSPOT_FAILED, PERMISSION }

data class HotspotInfo(val ssid: String, val passphrase: String?)

data class LocalShareStatus(
    val serving: Boolean = false,
    val urls: List<String> = emptyList(),
    val hotspotStarting: Boolean = false,
    val hotspot: HotspotInfo? = null,
    val problem: ShareProblem? = null,
    val downloads: Int = 0,
    /** The app itself as an offered item (null when it cannot be shared: split install). */
    val app: ShareItem? = null,
    /** Offer the app on the page (on by default). */
    val appOn: Boolean = true,
    /** Content this phone could offer: its map zones and the files of its Mi kit folder. Nothing is chosen by default. */
    val content: List<ShareItem> = emptyList(),
    val chosen: Set<String> = emptySet(),
    /** Ids of [content] whose catalogue licence does not allow copying them (license_check): offered with a note. */
    val restricted: Set<String> = emptySet(),
    val contentLoaded: Boolean = false,
    /** Name of the Mi kit folder, if one is chosen and readable. */
    val kitName: String? = null,
    /** "Mis cosas": what is ticked (routes, points), forgotten when leaving the screen. */
    val mineSel: MineSelection = MineSelection(),
    /** "Mis cosas" GPX items served now (built from [mineSel]). */
    val mine: List<ShareItem> = emptyList(),
    /** Files picked from the phone for this session (no lasting permission), removable. */
    val files: List<ShareItem> = emptyList(),
    /** Picked files refused (inside OffArk's private storage, unreadable or size unknown). */
    val filesRefused: Int = 0,
    /** Libraries of this phone that a browser could read (F62); off by default. */
    val libraryCount: Int = 0,
    val librariesOn: Boolean = false,
    /** F80: the community board and boards under "/c/", read and written by any browser on the Wi-Fi; off by default. */
    val communityOn: Boolean = false,
    /** Six digits to administer it, shown only on this phone. */
    val communityKey: String = "",
    val communityChannels: Int = 0,
    val communityBoards: Int = 0,
)

/** Observable state of the local page, written by the platform side. */
object LocalShareModel {
    var status by mutableStateOf(LocalShareStatus())
}

expect object LocalShare {
    val supported: Boolean

    /** Starts the page on this phone's local networks (its own hotspot or a shared Wi-Fi). */
    fun startServer()

    /** Creates a local-only Wi-Fi network (Android "local only hotspot") and serves the page on it. Needs [rememberHotspotPermission] first. */
    fun startHotspot()

    /** Re-reads the local addresses (after the user turns on the hotspot in system settings). */
    fun refresh()

    /** Stops the page and the hotspot. Called when leaving the screen. */
    fun stop()

    /** F80: (a card or drive is chosen in Packs and writable, time of the last automatic copy on it, 0 = none). */
    suspend fun boardsSdInfo(): Pair<Boolean, Long>

    /** F80: replaces the boards with the automatic copy on the card; false if there is none. */
    suspend fun restoreBoardsFromSd(): Boolean

    /** Leaving «Compartir OffArk»: stops sharing, but leaves the server up if the boards (F80) are open. */
    fun leaveShare()

    /** Lists what this phone could offer (map zones, Mi kit folder) into [LocalShareModel]; nothing gets chosen. */
    fun loadContent()

    /** What the page offers from now on: the app ([appOn]) and the content items [chosen] (ids). */
    fun choose(appOn: Boolean, chosen: Set<String>)

    /** "Mis cosas": the GPX of my routes and points to offer now (built by [MyThings.build] from the ticks). */
    fun setMine(items: List<MineGpx>)

    /** Stops offering a picked file. */
    fun removeFile(id: String)

    /** F62: lets any browser on the Wi-Fi read this phone's libraries under "/l/" ([labels] in the sender's language), or stops it (null). */
    fun shareLibraries(labels: org.offark.app.zim.ZimWebLabels?)

    /** F80: offers the community board under "/c/" ([hostLang]: the language of a browser that asks for none of ours), or stops it. */
    fun shareCommunity(on: Boolean, hostLang: String)

    /** F80: a new admin key (the old one stops working). */
    fun newCommunityKey()

    /** F80: saves the community to a file the user picks (to move the host to another phone, or as a backup). */
    @Composable
    fun rememberCommunityExport(onDone: (Boolean) -> Unit): () -> Unit

    /** F80: replaces the community with a saved copy the user picks; false if the file is not one. */
    @Composable
    fun rememberCommunityImport(onDone: (Boolean) -> Unit): () -> Unit

    /**
     * System file picker (several files, any type, also from SD / USB): the files are added to
     * [LocalShareStatus.files] for this session only. Files inside OffArk's own storage are refused.
     * Null where unsupported.
     */
    @Composable
    fun rememberFilePicker(): (() -> Unit)?

    /** Asks for the one runtime permission a local hotspot needs (Nearby Wi-Fi devices on 13+, location before). */
    @Composable
    fun rememberHotspotPermission(onResult: (Boolean) -> Unit): () -> Unit
}

/** QR text that joins a Wi-Fi network from the camera app (ZXing "WIFI:" format, special characters escaped). */
fun wifiQr(ssid: String, passphrase: String?): String {
    fun esc(s: String) = buildString { s.forEach { c -> if (c in "\\;,:\"") append('\\'); append(c) } }
    return if (passphrase.isNullOrEmpty()) "WIFI:T:nopass;S:${esc(ssid)};;" else "WIFI:T:WPA;S:${esc(ssid)};P:${esc(passphrase)};;"
}

/** Plain-text instructions for the person receiving the app (shown as a QR code and in the page). */
fun receiverInstructions(lang: String, fileName: String): String = if (lang == "es")
    "Instalar OffArk sin internet:\n1. Recibe el archivo $fileName (Quick Share, Bluetooth o pendrive).\n" +
        "2. Ábrelo desde Archivos o Descargas.\n3. Si Android lo pide, permite «Instalar apps desconocidas» para esa app.\n" +
        "4. Toca Instalar. OffArk funciona sin conexión."
else
    "Install OffArk without internet:\n1. Receive the file $fileName (Quick Share, Bluetooth or USB drive).\n" +
        "2. Open it from Files or Downloads.\n3. If Android asks, allow \"Install unknown apps\" for that app.\n" +
        "4. Tap Install. OffArk works offline."

/**
 * The page served on the local network: bilingual (the receiver may not read the sender's language),
 * no scripts, no external resources. Links to the app and to the content the sender chose, with sizes
 * and what to open each kind of file with; a browser without OffArk can download everything.
 */
object SharePage {
    /** The app only (no content chosen). */
    fun html(fileName: String, sizeBytes: Long, version: String): String =
        html(ShareItem(SharePolicy.APP_ID, SharePolicy.KIND_APP, "apk", "OffArk", fileName, sizeBytes), version, emptyList())

    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    private fun mb(bytes: Long) = ((bytes + 50_000) / 100_000) / 10.0

    private fun size(bytes: Long): String = if (bytes >= 1_000_000_000) "${((bytes + 50_000_000) / 100_000_000) / 10.0} GB" else "${mb(bytes)} MB"

    private data class Group(val es: String, val en: String, val howEs: String, val howEn: String)

    private fun group(it: ShareItem): Group = when {
        it.type == "pmtiles" -> Group(
            "Mapas", "Maps",
            "Para OffArk: en OffArk, <b>Packs → Compartir OffArk → Recibir de otro móvil</b> los instala solos. Si los descargas aquí, ábrelos en OffArk con Mapa → Zonas → Importar archivo .pmtiles.",
            "For OffArk: in OffArk, <b>Packs → Share OffArk → Receive from another phone</b> installs them. If you download them here, open them in OffArk with Map → Zones → Import .pmtiles file.",
        )
        it.type == "zim" -> Group(
            "Bibliotecas", "Libraries",
            "Se leen dentro de OffArk, sin internet: en OffArk, <b>Packs → Compartir OffArk → Recibir de otro móvil</b> las coloca en Packs.",
            "They are read inside OffArk, offline: in OffArk, <b>Packs → Share OffArk → Receive from another phone</b> puts them in Packs.",
        )
        it.type == "apk" -> Group("Apps", "Apps", "Se instalan igual que OffArk (pasos de arriba).", "Install them like OffArk (steps above).")
        it.type == "obf" -> Group("Mapas para OsmAnd", "Maps for OsmAnd", "Se abren con la app <b>OsmAnd</b>.", "Open them with the <b>OsmAnd</b> app.")
        else -> Group(
            "Modelos de IA", "AI models",
            "Los usa OffArk en <b>Preguntar</b>, sin internet: en OffArk, <b>Packs → Compartir OffArk → Recibir de otro móvil</b> los coloca en Packs.",
            "OffArk uses them in <b>Ask</b>, offline: in OffArk, <b>Packs → Share OffArk → Receive from another phone</b> puts them in Packs.",
        )
    }

    fun html(app: ShareItem?, version: String, content: List<ShareItem>, libraries: Int = 0, community: Boolean = false): String {
        val version = esc(version)
        val communityBlock = if (!community) "" else
            "<a class=\"b\" href=\"/c/\">🗂️ Tableros: avisos y kanban<br><small lang=\"en\">Boards: notices and kanban</small></a>\n" +
                "<p><small>Lee y escribe avisos, necesidades y tareas del grupo. / Read and write the group's notices, needs and tasks.</small></p>\n"
        val libraryBlock = if (libraries <= 0) "" else
            "<a class=\"b\" href=\"/l/\">📚 Leer las bibliotecas ($libraries)<br><small lang=\"en\">Read the libraries</small></a>\n" +
                "<p><small>Se leen aquí, en el navegador, sin descargar ni instalar nada. / Read them here, in the browser, nothing to download or install.</small></p>\n"
        val appBlock = if (app == null) "" else {
            val href = esc(app.href)
            val file = esc(app.file)
            """<a class="b" href="$href" download="$file">Descargar OffArk (${mb(app.size)} MB)</a>
<ol>
<li>Toca <b>Descargar</b> y espera a que termine.</li>
<li>Abre el archivo <b>$file</b> (aviso de descarga, o la app Archivos → Descargas).</li>
<li>Si Android lo pide, permite <b>Instalar apps desconocidas</b> para el navegador o la app Archivos.</li>
<li>Toca <b>Instalar</b>. Después puedes quitar ese permiso.</li>
</ol>
<p lang="en"><a class="b" href="$href" download="$file">Download OffArk (${mb(app.size)} MB)</a></p>
<ol lang="en">
<li>Tap <b>Download</b> and wait until it finishes.</li>
<li>Open <b>$file</b> (download notification, or Files → Downloads).</li>
<li>If Android asks, allow <b>Install unknown apps</b> for the browser or Files app.</li>
<li>Tap <b>Install</b>. You can turn that permission off afterwards.</li>
</ol>
"""
        }
        val items = content.filter { it.kind != SharePolicy.KIND_APP && !SharePolicy.isPersonal(it) }
        val contentBlock = if (items.isEmpty()) "" else buildString {
            append("<hr><h2>Más contenido · More content</h2>\n")
            append("<p>Toca para descargar. Los archivos grandes tardan: deja las dos pantallas encendidas. / Tap to download. Big files take a while: keep both screens on.</p>\n")
            for ((g, list) in items.groupBy { group(it) }) {
                append("<h3>${g.es} · <span lang=\"en\">${g.en}</span></h3>\n<p><small>${g.howEs}<br><span lang=\"en\">${g.howEn}</span></small></p>\n<ul>\n")
                for (it in list) {
                    append("<li><a href=\"${esc(it.href)}\" download=\"${esc(it.file)}\">${esc(it.title.ifBlank { it.file })}</a> · ${size(it.size)}")
                    if (it.date.isNotBlank()) append(" · ${esc(it.date)}")
                    append("<br><small>${esc(it.file)}</small></li>\n")
                }
                append("</ul>\n")
            }
            append("<p><small>¿Ya tienes OffArk? Ábrela → <b>Packs → Compartir OffArk → Recibir de otro móvil</b> y escribe la dirección de esta página: lo coloca todo en su sitio y comprueba que llega entero. / Already have OffArk? Open it → <b>Packs → Share OffArk → Receive from another phone</b> and type this page's address: it puts everything in place and checks it arrived whole.</small></p>\n")
        }
        val mine = content.filter { SharePolicy.isPersonal(it) }
        val mineBlock = if (mine.isEmpty()) "" else buildString {
            append("<hr><h2>Compartido por esta persona · <span lang=\"en\">Shared by this person</span></h2>\n")
            append("<p><small>Cosas suyas que ha elegido compartir. Las rutas y puntos (.gpx) se abren en el Mapa de OffArk. / Their own things they chose to share. Routes and points (.gpx) open in OffArk's Map.</small></p>\n<ul>\n")
            for (it in mine) {
                val what = when (it.kind) {
                    SharePolicy.KIND_ROUTE -> "Ruta · <span lang=\"en\">Route</span>"
                    SharePolicy.KIND_POINTS -> "Puntos · <span lang=\"en\">Points</span>"
                    else -> "Archivo · <span lang=\"en\">File</span>"
                }
                append("<li><a href=\"${esc(it.href)}\" download=\"${esc(it.file)}\">${esc(it.title.ifBlank { it.file })}</a> · $what · ${size(it.size)}")
                append("<br><small>${esc(it.file)}</small></li>\n")
            }
            append("</ul>\n")
        }
        return """<!doctype html>
<html lang="es"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>OffArk</title>
<style>
body{font-family:sans-serif;margin:0;padding:16px;background:#f6f3ec;color:#1c1b19;line-height:1.45}
@media (prefers-color-scheme:dark){body{background:#151816;color:#e8e4dc}a.b{background:#3aa3b0;color:#0b1a1c}a{color:#7cc8d2}}
main{max-width:560px;margin:0 auto}h1,h2{color:#0E5A66;margin:.2em 0}h2{font-size:1.2em}h3{margin:1em 0 .2em}
a.b{display:block;text-align:center;background:#0E5A66;color:#fff;padding:18px;border-radius:14px;font-size:1.25em;text-decoration:none;margin:16px 0}
ol,ul{padding-left:1.3em}li{margin:.45em 0;overflow-wrap:anywhere}small{opacity:.75}hr{border:0;border-top:1px solid #8884;margin:20px 0}
</style></head><body><main>
<h1>OffArk</h1>
<p><b>Tu kit de supervivencia offline</b> · Guías, herramientas y mapas que funcionan sin internet.<br><span lang="en"><b>Your offline survival kit</b> · Guides, tools and maps that work without internet.</span></p>
$communityBlock$libraryBlock$appBlock$contentBlock$mineBlock<p><small>OffArk $version · Android 8+. Esta página la sirve otro móvil en tu red local; nada sale a internet. / This page is served by another phone on your local network; nothing goes to the internet.</small></p>
</main></body></html>
"""
    }
}

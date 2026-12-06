package org.offark.app.share

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.offark.app.data.DriveManifests
import org.offark.app.kit.KitManifest

/**
 * Sharing CONTENT phone to phone over the local Wi-Fi page (F36): besides the app, the sender may offer
 * map zones installed on the phone and the libraries, maps and apps of its Mi kit folder. The page lists
 * them for any browser, and `/offark-share.json` ([ShareManifest]) lets a receiving OffArk import them.
 *
 * Privacy first: content is only these file types ([SharePolicy.typeOf]); the server serves items by id
 * from a list built from the map zone index and the Mi kit folder, never paths. Personal things ("Mis
 * cosas": my routes and points as GPX, files picked from the phone) are offered ONLY when the user ticks
 * them one by one ([MyThings]); PIN, keys, messages, settings and backups never ([ShareForbidden]).
 */
@Serializable
data class ShareItem(
    /** Opaque id, the only thing a request names: `/d/<id>`. */
    val id: String,
    /**
     * [SharePolicy.KIND_APP], [SharePolicy.KIND_MAP] (zone installed on the phone), [SharePolicy.KIND_KIT]
     * (file of Mi kit), or "Mis cosas": [SharePolicy.KIND_ROUTE], [SharePolicy.KIND_POINTS] (GPX) and
     * [SharePolicy.KIND_FILE] (a file picked from the phone).
     */
    val kind: String,
    /** apk, pmtiles, zim, obf, gguf; gpx for routes and points; file for picked files. */
    val type: String,
    val title: String,
    /** File name (no folders). */
    val file: String,
    val size: Long,
    val sha256: String? = null,
    /** Mi kit items: path inside OffArk/ ("zim/x.zim"), so the receiver puts it in the same place. */
    val path: String = "",
    /** Maps: date of the OpenStreetMap data; libraries: version. */
    val date: String = "",
    val bbox: List<Double> = emptyList(),
    val minzoom: Int = 0,
    val maxzoom: Int = 0,
    /** Picked files: their MIME type ("video/mp4"), so the receiver saves them as such. */
    val mime: String = "",
) {
    val href: String get() = "/d/$id"
}

@Serializable
data class ShareManifest(
    val format: Int = ShareManifests.FORMAT,
    val app: String = "offark",
    /** Version of the sending app. */
    val version: String = "",
    /** Name of the sending phone, only when it offers "Mis cosas" (received routes and points say "Recibidos de …"). */
    val from: String = "",
    val items: List<ShareItem> = emptyList(),
)

object ShareManifests {
    const val FORMAT = 1
    const val PATH = "/offark-share.json"
    const val MAX_BYTES = 2 * 1024 * 1024

    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true; encodeDefaults = true }

    fun encode(m: ShareManifest): String = json.encodeToString(ShareManifest.serializer(), m)

    sealed interface Parsed {
        data class Ok(val manifest: ShareManifest) : Parsed
        data object NotOffArk : Parsed
        data object TooNew : Parsed
    }

    /** Reads a manifest from another phone; items that are not valid ([SharePolicy.isValid]) are dropped. */
    fun parse(text: String): Parsed {
        val m = runCatching { json.decodeFromString(ShareManifest.serializer(), text) }.getOrNull() ?: return Parsed.NotOffArk
        if (m.app != "offark" || m.format < 1) return Parsed.NotOffArk
        if (m.format > FORMAT) return Parsed.TooNew
        return Parsed.Ok(m.copy(items = m.items.filter { SharePolicy.isValid(it) }.distinctBy { it.id }))
    }
}

/** What may be shared, and where received things go. Pure rules, unit-tested. */
object SharePolicy {
    const val KIND_APP = "app"
    const val KIND_MAP = "map"
    const val KIND_KIT = "kit"
    /** "Mis cosas": one of my routes as GPX. */
    const val KIND_ROUTE = "route-gpx"
    /** "Mis cosas": my points (or one sensitive point) as GPX waypoints. */
    const val KIND_POINTS = "points-gpx"
    /** "Mis cosas": a file picked from the phone (video, photo, PDF…). */
    const val KIND_FILE = "file"
    const val TYPE_GPX = "gpx"
    const val TYPE_FILE = "file"
    const val APP_ID = "app"
    /** A received GPX is read into memory: bigger ones are refused. */
    const val MAX_GPX_BYTES = 20L * 1024 * 1024
    val PERSONAL_KINDS = setOf(KIND_ROUTE, KIND_POINTS, KIND_FILE)
    private val KINDS = setOf(KIND_APP, KIND_MAP, KIND_KIT) + PERSONAL_KINDS
    private val mimeRe = Regex("[a-z0-9][a-z0-9.+-]{0,40}/[a-z0-9][a-z0-9.+-]{0,60}")

    fun isPersonal(item: ShareItem): Boolean = item.kind in PERSONAL_KINDS

    /** The only file types that can be offered: apps, maps, offline libraries and AI models. */
    val TYPES = setOf("apk", "pmtiles", "zim", "obf", "gguf")

    private val idRe = Regex("[a-z0-9][a-z0-9._-]{0,79}")
    private val hexRe = Regex("[0-9a-f]{64}")

    /** Shareable type of a file name, or null (anything else is never offered). */
    fun typeOf(fileName: String): String? {
        val f = fileName.lowercase()
        return when {
            f.endsWith(".apk") -> "apk"
            f.endsWith(".pmtiles") -> "pmtiles"
            f.endsWith(".zim") || Regex("\\.zim[a-z]{2}$").containsMatchIn(f) -> "zim"
            f.endsWith(".obf") || f.endsWith(".obf.zip") -> "obf"
            f.endsWith(".gguf") -> "gguf"
            else -> null
        }
    }

    fun isSafeId(id: String): Boolean = idRe.matches(id) && ".." !in id

    /** A plain file name: no folders, not hidden, no control characters. */
    fun isSafeFileName(name: String): Boolean =
        name.isNotBlank() && name.length <= 200 && !name.startsWith(".") && name.none { it == '/' || it == '\\' || it == ':' || it < ' ' || it == '"' } &&
            name != "." && name != ".."

    /** A file of the Mi kit folder that may be offered: safe relative path, not hidden or partial, shareable type. */
    fun isShareableKitPath(path: String): Boolean =
        DriveManifests.isSafePath(path) && KitManifest.included(path) && !path.startsWith("lang/") &&
            isSafeFileName(path.substringAfterLast('/')) && typeOf(path.substringAfterLast('/')) != null

    fun isValid(item: ShareItem): Boolean {
        val base = isSafeId(item.id) && item.kind in KINDS && isSafeFileName(item.file) && item.size >= 0 &&
            (item.sha256 == null || hexRe.matches(item.sha256)) && item.title.length <= 300 &&
            (item.mime.isEmpty() || mimeRe.matches(item.mime))
        if (!base) return false
        return when (item.kind) {
            KIND_ROUTE, KIND_POINTS -> item.type == TYPE_GPX && item.file.lowercase().endsWith(".gpx") && item.path.isEmpty() && item.size <= MAX_GPX_BYTES
            KIND_FILE -> item.type == TYPE_FILE && item.path.isEmpty()
            else -> typeOf(item.file) == item.type &&
                (item.path.isEmpty() || (isShareableKitPath(item.path) && item.path.substringAfterLast('/') == item.file))
        }
    }

    /** A picked file's display name as a safe plain file name ("../a:b.mp4" -> "a_b.mp4"). */
    fun safeFileName(raw: String, fallback: String = "archivo"): String {
        val s = raw.substringAfterLast('/').substringAfterLast('\\')
            .map { c -> if (c == ':' || c == '"' || c < ' ' || c == '/' || c == '\\') '_' else c }.joinToString("")
            .trim().trimStart('.').take(150)
        return s.takeIf { isSafeFileName(it) } ?: fallback
    }

    /** Id from free text: lower case, [a-z0-9._-], at most 80 characters. */
    fun slug(prefix: String, raw: String): String {
        val s = buildString {
            for (c in raw.lowercase()) append(if (c in 'a'..'z' || c in '0'..'9' || c == '.' || c == '_') c else '-')
        }.replace(Regex("-+"), "-").replace(Regex("\\.+"), ".").trim('-', '.')
        return ("$prefix-" + s.ifEmpty { "x" }).take(80).trimEnd('-', '.')
    }

    /** Folder of Mi kit for a type (same layout as "Preparar Mi kit"). */
    fun kitFolder(type: String): String = when (type) {
        "zim" -> "zim"
        "apk" -> "apk"
        "gguf" -> "ai"
        else -> "maps"
    }

    /** Where a received item goes inside Mi kit: the sender's path if it is a normal one, else the type's folder. */
    fun kitPathFor(item: ShareItem): String =
        item.path.takeIf { it.isNotEmpty() && isShareableKitPath(it) && it.substringBefore('/') == kitFolder(item.type) && '/' in it }
            ?: "${kitFolder(item.type)}/${item.file}"

    /**
     * What the page and the manifest offer: the app (if chosen and available), the chosen content, and
     * the "Mis cosas" items ([mine]: built only from what the user ticked or picked), in that order.
     * Content lists can never smuggle in personal kinds, nor "Mis cosas" content kinds.
     */
    fun offered(app: ShareItem?, appOn: Boolean, content: List<ShareItem>, chosen: Set<String>, mine: List<ShareItem> = emptyList()): List<ShareItem> =
        listOfNotNull(app?.takeIf { appOn }) +
            content.filter { it.id in chosen && it.kind != KIND_APP && !isPersonal(it) } +
            mine.filter { isPersonal(it) }
}

// ---------------------------------------------------------------------------
// Receiving ("Recibir de otro móvil")
// ---------------------------------------------------------------------------
enum class ReceivePhase { IDLE, CONNECTING, LISTED, FAILED }

enum class ReceiveError { ADDRESS, UNREACHABLE, NOT_OFFARK, TOO_NEW, CUT, HASH, NO_SPACE, NOT_MAP, NOT_GPX, WRITE, GONE }

enum class ReceiveItemStatus { WAITING, DOWNLOADING, VERIFYING, DONE, PAUSED, FAILED }

/** Where a received file went. */
enum class ReceivePlace { MAPS, MAPS_CARD, KIT, DOWNLOADS, MY_MAP }

data class ReceiveItemState(
    val status: ReceiveItemStatus = ReceiveItemStatus.WAITING,
    val doneBytes: Long = 0,
    val place: ReceivePlace? = null,
    val error: ReceiveError? = null,
    /** GPX imported into the map: routes and points added (marked as received). */
    val routes: Int = 0,
    val points: Int = 0,
)

data class ReceiveStatus(
    val phase: ReceivePhase = ReceivePhase.IDLE,
    val address: String = "",
    val error: ReceiveError? = null,
    val senderVersion: String = "",
    /** Sender's name for received routes and points ("Recibidos de …"): its manifest name, else its address. */
    val senderName: String = "",
    val offer: List<ShareItem> = emptyList(),
    val items: Map<String, ReceiveItemState> = emptyMap(),
    val running: Boolean = false,
    /** Ids asked in the current (or last) round of downloads, in order; [ReceiveProgress]. */
    val batch: List<String> = emptyList(),
    /** Grows with every round, so a late "finished" of an older round never touches a newer one. */
    val batchId: Int = 0,
    /** Mi kit folder ready to write into (libraries and apps go there), else Downloads. */
    val kitName: String? = null,
    /** Maps go to the memory card ("Descargar mapa" storage choice). */
    val mapsOnCard: Boolean = false,
)

object ReceiveModel {
    var status by mutableStateOf(ReceiveStatus())
}

/** Receiving content from another phone's Wi-Fi page. Android: org.offark.app.kit.receive (private LAN addresses only). */
expect object LocalReceive {
    val supported: Boolean

    /** Reads what the phone at [address] ("192.168.43.1:8080", or the QR link) offers. */
    fun connect(address: String)

    /**
     * Downloads the items [ids] one after another (resuming partial files), into maps / Mi kit / Downloads.
     * Keeps going with the screen off or in another app (Android: a foreground service with a notification).
     */
    fun download(ids: Set<String>)

    /** Stops the downloads; partial files are kept to resume later. */
    fun pause()

    /** Back to the address field. */
    fun reset()
}

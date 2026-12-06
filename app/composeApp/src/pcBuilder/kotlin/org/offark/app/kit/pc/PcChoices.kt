package org.offark.app.kit.pc

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.offark.app.data.DriveManifests
import org.offark.app.data.ManifestParse
import org.offark.app.kit.KitCatalog
import org.offark.app.kit.KitManifest
import org.offark.app.kit.KitRequest
import org.offark.app.kit.KitStorage
import org.offark.app.kit.KitZone
import org.offark.app.maps.Place
import org.offark.app.maps.PlaceKind
import org.offark.app.maps.PlaceList
import org.offark.app.maps.ui.estimateZoneBytes
import org.offark.app.maps.ui.placeSize
import org.offark.app.maps.ui.toZone
import java.io.File

/** Catalogue and world list: a given file, else the copy inside the jar, else the repository's. */
object PcData {
    private fun resource(name: String): String? =
        PcData::class.java.getResourceAsStream("/offark-pc/$name")?.use { String(it.readBytes(), Charsets.UTF_8) }

    private fun repoFile(rel: String): File? = System.getProperty("offark.repo")?.let { File(it, rel) }?.takeIf { it.isFile }

    fun catalog(path: String?): KitCatalog {
        val text = path?.let { File(it).readText() } ?: resource("catalog.json")
            ?: repoFile("app/composeApp/src/commonMain/composeResources/files/kit/catalog.json")?.readText()
            ?: error("catalog.json not found (run: cd app && ./gradlew :composeApp:buildCatalog)")
        return KitCatalog.parse(text)
    }

    fun places(path: String?): PlaceList? {
        val text = path?.let { File(it).readText() } ?: resource("places.json")
            ?: repoFile("app/composeApp/src/commonMain/composeResources/files/maps/places.json")?.readText()
        return text?.let { runCatching { PlaceList.parse(it) }.getOrNull() }
    }
}

/**
 * The choices of a kit, kept in OffArk/.offark-kitpc.json (hidden: no manifest lists it) so that
 * "Actualizar kit" (--actualizar) asks nothing and fetches only what changed.
 */
@Serializable
data class PcSaved(val request: KitRequest, val index: Boolean = true, val offarkApk: String? = null) {
    companion object {
        const val FILE = ".offark-kitpc.json"
        private val json = Json { ignoreUnknownKeys = true; prettyPrint = true; encodeDefaults = true }
        fun read(storage: KitStorage): PcSaved? = runCatching { storage.readText(FILE)?.let { json.decodeFromString(serializer(), it) } }.getOrNull()
            ?.let { it.copy(request = it.request.normalized()) }
        fun write(storage: KitStorage, s: PcSaved) = storage.writeText(FILE, json.encodeToString(serializer(), s) + "\n")
    }
}

/** Zones and requests: the same rules as the phone's "Preparar Mi kit" (KitWizard, PlacePickerUi). */
object PcChoices {
    class BadZone(message: String) : Exception(message)

    private fun fold(s: String) = org.offark.app.maps.search.SearchText.key(s)

    /**
     * One --zona value: "name=W,S,E,N[:z]" (custom), a catalogue region ("madrid-ciudad"), a place id of the
     * world list ("france", "todo-el-mundo") or its name in Spanish or English ("Francia", "Île-de-France").
     */
    fun zone(spec: String, catalog: KitCatalog, places: PlaceList?, es: Boolean): KitZone {
        val lang = if (es) "es" else "en"
        if ('=' in spec) {
            val name = spec.substringBefore('=').trim()
            val rest = spec.substringAfter('=')
            val z = rest.substringAfter(':', "15").trim().toIntOrNull()
            val bbox = rest.substringBefore(':').split(',').mapNotNull { it.trim().toDoubleOrNull() }
            val zone = z?.let { KitZone.custom(name, bbox, it, name) }
                ?: throw BadZone(if (es) "zona no válida: $spec (nombre=O,S,E,N[:zoom], nombre en minúsculas sin espacios, zoom 0-15)"
                    else "invalid zone: $spec (name=W,S,E,N[:zoom], lowercase name without spaces, zoom 0-15)")
            return zone.copy(sizeHint = estimateZoneBytes(places, catalog, bbox).takeIf { zone.maxzoom == 15 })
        }
        val key = spec.trim().lowercase()
        catalog.region(key)?.takeIf { it.maxzoom > 6 }?.let { r -> return KitZone(r.name, catalog.regionTitle(r.name, lang) ?: r.title, r.bbox, r.maxzoom) }
        val list = places ?: throw BadZone(if (es) "no está la lista de lugares (places.json)" else "the place list (places.json) is missing")
        val p = list.byId(key) ?: run {
            val f = fold(spec)
            val exact = list.all.filter { fold(it.nameEs) == f || fold(it.nameEn.ifEmpty { it.nameEs }) == f }
            exact.minByOrNull { kindOrder(it.kind) } ?: run {
                val found = list.search(spec, 6)
                val hint = found.joinToString(", ") { "${it.id} (${it.name(lang)})" }
                throw BadZone(if (es) "no encuentro el lugar \"$spec\"" + (if (hint.isNotEmpty()) ". Quizá: $hint" else "")
                    else "place not found: \"$spec\"" + (if (hint.isNotEmpty()) ". Maybe: $hint" else ""))
            }
        }
        return placeZone(p, catalog, es)
    }

    fun placeZone(p: Place, catalog: KitCatalog, es: Boolean): KitZone = p.toZone(if (es) "es" else "en", placeSize(p, catalog))

    private fun kindOrder(k: PlaceKind) = when (k) {
        PlaceKind.COUNTRY -> 0; PlaceKind.CONTINENT -> 1; PlaceKind.WORLD -> 2; PlaceKind.REGION -> 3; PlaceKind.CITY -> 4
    }

    /** --alrededor "lat,lon[,km]": like "Mi zona actual" (a square of km around the point, z15). */
    fun around(spec: String, catalog: KitCatalog, places: PlaceList?, es: Boolean, index: Int = 0): KitZone {
        val n = spec.split(',').map { it.trim() }
        val lat = n.getOrNull(0)?.toDoubleOrNull()
        val lon = n.getOrNull(1)?.toDoubleOrNull()
        val km = n.getOrNull(2)?.toIntOrNull() ?: 50
        val name = if (index == 0) "mi-zona" else "mi-zona-${index + 1}"
        val z = if (lat == null || lon == null || lat !in -85.0..85.0 || lon !in -180.0..180.0 || km !in 1..500) null
            else KitZone.around(lat, lon, km, if (es) "Mi zona ($km km)" else "My area ($km km)", name)
        z ?: throw BadZone(if (es) "--alrededor no válido: $spec (lat,lon[,km], p. ej. 40.42,-3.70,50)" else "invalid --around: $spec (lat,lon[,km], e.g. 40.42,-3.70,50)")
        return z.copy(sizeHint = estimateZoneBytes(places, catalog, z.bbox))
    }

    /**
     * The request of a kit that has no saved choices (started on the phone, or by an older builder):
     * its manifest's pack, the catalogue items it has on top, the languages of its libraries, and its
     * map zones (name, box and zoom read from each PMTiles header). Missing items of the pack are
     * fetched: "start on one, finish on the other".
     */
    fun fromKit(storage: KitStorage, catalog: KitCatalog): KitRequest? {
        val m = (storage.readText(KitManifest.FILE_NAME)?.let { DriveManifests.parse(it) } as? ManifestParse.Ok)?.manifest ?: return null
        val profile = m.profile.takeIf { it in catalog.profiles } ?: "none"
        val ids = m.items.map { it.id }.filter { id -> catalog.item(id) != null }.toSet()
        val include = ids.filter { id -> catalog.item(id)?.let { profile !in it.profiles && !it.perRegion } == true }.toSet()
        val langs = m.items.mapNotNull { i -> catalog.item(i.id)?.lang?.lowercase() }.filter { it != "mul" }.toSet().ifEmpty { setOf("es", "en") }
        val worldInKit = m.items.any { it.type == "pmtiles" && KitManifest.mapName(it.path) == "mundo-basico" }
        val zones = m.items.filter { it.type == "pmtiles" && it.path.startsWith("maps/") && KitManifest.mapName(it.path) != "mundo-basico" }
            .mapNotNull { i ->
                val header = runCatching { storage.openRead(i.path).use { KitManifest.PmtilesFacts.parse(it.readNBytes(127)) } }.getOrNull() ?: return@mapNotNull null
                val name = KitManifest.mapName(i.path)
                catalog.region(name)?.takeIf { it.maxzoom > 6 }?.let { r -> KitZone(r.name, r.title, r.bbox, r.maxzoom) }
                    ?: KitZone.custom(name, header.bbox, header.maxzoom, i.title.ifBlank { name })
            }.distinctBy { it.name }
        return KitRequest.of(catalog, profile, langs, zones, worldInKit, emptySet(), include)
    }

    /** What the user may add on top of [profile] ("Avanzado" on the phone): catalogue items not in it. */
    fun extras(catalog: KitCatalog, profile: String): List<org.offark.app.kit.CatalogItem> =
        catalog.items.filter { !it.planned && !it.perRegion && profile !in it.profiles && it.id != KitRequest.WORLD_MAP }

    /** Name of an AI tier as typed for --ia (Spanish) or --ai (English). */
    fun aiTierName(tier: String, es: Boolean): String = when (tier) {
        "basica" -> if (es) "basica" else "basic"
        "media" -> if (es) "media" else "medium"
        "avanzada" -> if (es) "avanzada" else "advanced"
        else -> tier
    }

    /** "3", "8", "3.5": RAM in GB. */
    fun gb(g: Double): String = if (g % 1.0 == 0.0) g.toLong().toString() else g.toString()

    fun languages(catalog: KitCatalog): List<String> =
        catalog.items.filter { !it.planned }.mapNotNull { it.lang?.lowercase() }.filter { it != "mul" }.distinct().sorted()
}

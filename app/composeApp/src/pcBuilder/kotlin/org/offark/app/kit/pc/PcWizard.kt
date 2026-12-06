package org.offark.app.kit.pc

import org.offark.app.data.DriveManifests
import org.offark.app.data.ManifestParse
import org.offark.app.kit.KitCatalog
import org.offark.app.kit.KitManifest
import org.offark.app.kit.KitPlanner
import org.offark.app.kit.KitRequest
import org.offark.app.kit.KitSizes
import org.offark.app.kit.KitZone
import org.offark.app.maps.PlaceKind
import org.offark.app.maps.PlaceList
import java.io.File
import java.nio.file.Files

/** A drive the user may pick. */
data class PcDrive(val path: File, val label: String, val free: Long, val total: Long, val fileSystem: String?, val removable: Boolean)

object PcDrives {
    /** Drives and mount points that may be a USB drive, removable ones first. */
    fun list(): List<PcDrive> {
        val os = System.getProperty("os.name").lowercase()
        val roots: List<File> = when {
            os.contains("win") -> File.listRoots().toList()
            os.contains("mac") -> File("/Volumes").listFiles()?.toList().orEmpty()
            else -> {
                val user = System.getProperty("user.name")
                listOf(File("/media/$user"), File("/run/media/$user"), File("/media"), File("/mnt"))
                    .flatMap { d -> d.listFiles()?.filter { it.isDirectory && it.name != user }.orEmpty() }.distinct()
            }
        }
        return roots.mapNotNull { r ->
            runCatching {
                val total = r.totalSpace
                if (total <= 0) return@runCatching null
                val store = Files.getFileStore(r.toPath())
                val removable = runCatching { store.getAttribute("volume:isRemovable") as Boolean }.getOrDefault(!os.contains("win"))
                PcDrive(r, store.name().orEmpty(), r.usableSpace, total, store.type(), removable)
            }.getOrNull()
        }.sortedBy { if (it.removable) 0 else 1 }
    }
}

/**
 * The questions of "Preparar Mi kit", like the phone's wizard (Dónde -> Qué -> Mapas -> Resumen), in
 * plain Spanish or English. Returns null when the user gives up.
 */
class PcWizard(
    private val c: PcConsole,
    private val catalog: KitCatalog,
    private val places: PlaceList?,
    private val o: PcOptions,
) {
    private val lang get() = if (c.es) "es" else "en"

    fun run(): PcJobSpec? {
        c.line(c.t("=== OffArk: preparar Mi kit desde el PC ===", "=== OffArk: prepare My kit on a PC ==="))
        c.line(c.t("Responde a cada pregunta y pulsa Enter (Enter solo = lo que va entre corchetes).",
            "Answer each question and press Enter (Enter alone = what is in brackets)."))
        c.line()
        val kitDir = o.target?.let { PcKitJob.kitDirOf(it) } ?: chooseTarget() ?: return null
        val storage = PcKitStorage(kitDir)
        val saved = PcSaved.read(storage)
        val existing = (storage.readText(KitManifest.FILE_NAME)?.let { DriveManifests.parse(it) } as? ManifestParse.Ok)?.manifest
        val apk = o.offarkApk?.let { File(it) } ?: saved?.offarkApk?.let { File(it) }?.takeIf { it.isFile } ?: findOffarkApk(kitDir)
        if (saved != null || existing != null) {
            c.line(c.t("Este destino ya tiene un kit", "This target already has a kit") +
                (existing?.let { m -> c.t(" (${m.items.size} archivos, ${c.bytes(m.totalBytes)}, pack '${m.profile}', ${m.generated.take(10)})",
                    " (${m.items.size} files, ${c.bytes(m.totalBytes)}, pack '${m.profile}', ${m.generated.take(10)})") }.orEmpty()) + ".")
            c.line(c.t("  1) Actualizar: bajar solo lo que cambió o falta, con lo elegido la última vez (recomendado)",
                "  1) Update: fetch only what changed or is missing, with the last choices (recommended)"))
            c.line(c.t("  2) Elegir de nuevo qué lleva", "  2) Choose again what it holds"))
            if (pick(2, 1) == 1) {
                val req = saved?.request ?: PcChoices.fromKit(storage, catalog)
                if (req != null) return PcJobSpec(kitDir, req, saved?.index ?: o.index, apk, o.dryRun, false, o.label)
            }
        }
        val profile = chooseProfile()
        val langs = chooseLanguages()
        val (world, zones) = chooseMaps()
        val extras = chooseExtras(profile, langs) + chooseLeisure(langs) + chooseAi()
        val offarkApk = apk ?: if ("offark_apk" in catalog.items.filter { profile in it.profiles || it.id in extras }.map { it.id }) askApk() else null
        val index = c.yesNo(c.t("¿Preparar ya la búsqueda dentro del texto de las bibliotecas? (unos minutos por GB en el PC; así los móviles no tienen que hacerlo)",
            "Prepare the search inside the libraries' text now? (a few minutes per GB on the PC, so phones do not have to)"), true)
        val request = KitRequest.of(catalog, profile, langs, zones, world, emptySet(), extras)
        return PcJobSpec(kitDir, request, index, offarkApk, o.dryRun, false, o.label)
    }

    /** A number from 1 to [n]; Enter = [default]. */
    private fun pick(n: Int, default: Int): Int {
        while (true) {
            val a = c.ask("  [$default]") ?: return default
            if (a.isEmpty()) return default
            a.toIntOrNull()?.takeIf { it in 1..n }?.let { return it }
            c.line(c.t("  Escribe un número del 1 al $n.", "  Type a number from 1 to $n."))
        }
    }

    private fun chooseTarget(): File? {
        val drives = PcDrives.list()
        c.line(c.t("1. ¿Dónde preparo el kit? Conecta el pendrive (mejor formateado en exFAT).", "1. Where should the kit go? Plug in the USB drive (exFAT is best)."))
        drives.forEachIndexed { i, d ->
            val kit = if (File(d.path, "OffArk").isDirectory) c.t(" · ya tiene OffArk", " · has OffArk") else ""
            c.line("  ${i + 1}) ${d.path.path}  ${d.label}  " + c.t("libre ${c.bytes(d.free)} de ${c.bytes(d.total)}", "${c.bytes(d.free)} free of ${c.bytes(d.total)}") +
                (d.fileSystem?.let { " · $it" }.orEmpty()) + (if (d.removable) c.t(" · extraíble", " · removable") else "") + kit)
        }
        while (true) {
            val a = c.ask(c.t("  Número, o escribe una carpeta:", "  Number, or type a folder:")) ?: return null
            if (a.isEmpty()) continue
            val n = a.toIntOrNull()
            val path = if (n != null && n in 1..drives.size) drives[n - 1].path else File(a.trim('"'))
            val drive = drives.firstOrNull { it.path == path }
            if (drive != null && !drive.removable) {
                if (!c.yesNo(c.t("  ${path.path} no parece un pendrive (es un disco del PC). ¿Seguro?", "  ${path.path} does not look like a USB drive (it is a PC disk). Sure?"), false)) continue
            }
            val dir = PcKitJob.kitDirOf(path.path)
            c.line(c.t("  Kit en: ${dir.absolutePath}", "  Kit in: ${dir.absolutePath}"))
            return dir
        }
    }

    private fun chooseProfile(): String {
        val profiles = listOf("esencial", "completo", "none")
        val langs = setOf("es", "en")
        c.line()
        c.line(c.t("2. ¿Qué pack de bibliotecas y apps? (tamaños con español e inglés y el mapa del mundo)", "2. Which pack of libraries and apps? (sizes with Spanish and English and the world map)"))
        profiles.forEachIndexed { i, p ->
            val bytes = KitPlanner.plan(catalog, KitRequest.of(catalog, p, langs, emptyList(), true)).estimatedBytes
            val name = when (p) {
                "esencial" -> c.t("Esencial: medicina, traductor y OffArk para otros móviles", "Essential: medicine, translator and OffArk for other phones")
                "completo" -> c.t("Completo: + Wikipedia, reparaciones, cultivar, niños y todos los traductores", "Complete: + Wikipedia, repairs, farming, children and every translator")
                else -> c.t("Ninguno: solo mapas", "None: maps only")
            }
            val drive = KitSizes.recommendedDriveGb(bytes)?.let { c.t(" · pendrive de $it GB", " · $it GB drive") }.orEmpty()
            c.line("  ${i + 1}) $name  (" + c.t("aprox. ", "about ") + c.bytes(bytes) + drive + ")")
        }
        return profiles[pick(profiles.size, 1) - 1]
    }

    private fun chooseLanguages(): Set<String> {
        val all = PcChoices.languages(catalog)
        c.line()
        val a = c.ask(c.t("3. Idiomas de las bibliotecas (${all.joinToString(", ")}) [es,en]:", "3. Library languages (${all.joinToString(", ")}) [es,en]:")) ?: ""
        val set = a.split(',', ' ', ';').map { it.trim().lowercase() }.filter { it in all }.toSet()
        return set.ifEmpty { setOf("es", "en") }
    }

    private fun chooseMaps(): Pair<Boolean, List<KitZone>> {
        c.line()
        val worldMb = catalog.region("mundo-basico")?.sizeMb?.let { c.bytes((it * 1e6).toLong()) } ?: "45 MB"
        val world = c.yesNo(c.t("4. ¿Mapa básico del mundo ($worldMb, países y ciudades)?", "4. Basic world map ($worldMb, countries and cities)?"), true)
        val zones = mutableListOf<KitZone>()
        c.line(c.t("   Mapas con calles y lugares útiles (farmacias, agua...): escribe un lugar (país, región, ciudad, continente)",
            "   Maps with streets and useful places (pharmacies, water...): type a place (country, region, city, continent)"))
        c.line(c.t("   o unas coordenadas \"lat,lon,km\". Enter solo para seguir.", "   or coordinates \"lat,lon,km\". Enter alone to go on."))
        while (true) {
            val q = c.ask(c.t("   Lugar:", "   Place:")) ?: break
            if (q.isEmpty()) break
            if (Regex("""^-?\d+(\.\d+)?\s*,\s*-?\d+(\.\d+)?(\s*,\s*\d+)?$""").matches(q)) {
                runCatching { PcChoices.around(q, catalog, places, c.es, zones.count { it.name.startsWith("mi-zona") }) }
                    .onSuccess { z -> zones += z; c.line(c.t("   + ${z.title}, aprox. ${c.bytes(z.sizeHint ?: 0)}", "   + ${z.title}, about ${c.bytes(z.sizeHint ?: 0)}")) }
                    .onFailure { c.line("   ${it.message}") }
                continue
            }
            val found = places?.search(q, 8).orEmpty()
            if (found.isEmpty()) { c.line(c.t("   No encuentro \"$q\". Prueba con otro nombre (en español o inglés).", "   \"$q\" not found. Try another name (Spanish or English).")); continue }
            found.forEachIndexed { i, p ->
                val z = PcChoices.placeZone(p, catalog, c.es)
                val kind = when (p.kind) {
                    PlaceKind.WORLD -> c.t("mundo", "world"); PlaceKind.CONTINENT -> c.t("continente", "continent")
                    PlaceKind.COUNTRY -> c.t("país", "country"); PlaceKind.REGION -> c.t("región", "region"); PlaceKind.CITY -> c.t("ciudad", "city")
                }
                val parent = places?.parentOf(p)?.name(lang)?.let { ", $it" }.orEmpty()
                val less = if (z.maxzoom < 15) c.t(" · menos detalle (zoom ${z.maxzoom})", " · less detail (zoom ${z.maxzoom})") else ""
                c.line("     ${i + 1}) ${p.name(lang)} ($kind$parent) " + c.t("aprox. ", "about ") + c.bytes(z.sizeHint ?: 0) + less)
            }
            val a = c.ask(c.t("   Número (Enter = ninguno):", "   Number (Enter = none):")) ?: break
            val n = a.toIntOrNull() ?: continue
            val p = found.getOrNull(n - 1) ?: continue
            val z = PcChoices.placeZone(p, catalog, c.es)
            if (zones.none { it.name == z.name }) zones += z
            c.line(c.t("   + ${z.title}. Mapas elegidos: ", "   + ${z.title}. Maps chosen: ") + zones.joinToString(", ") { it.title })
        }
        return world to zones
    }

    /** The separate Leisure pack, like the phone's switch. */
    private fun chooseLeisure(langs: Set<String>): Set<String> {
        val items = KitRequest.leisureItems(catalog).filter { KitRequest.inLanguages(it, langs) }
        if (items.isEmpty()) return emptySet()
        c.line()
        val size = c.bytes(items.sumOf { it.estimatedBytes ?: 0L })
        val yes = c.yesNo(c.t("¿Añadir el pack de Ocio? Libros y novelas libres para los ratos muertos ($size)",
            "Add the Leisure pack? Free books and novels for idle hours ($size)"), false)
        return if (yes) items.map { it.id }.toSet() else emptySet()
    }

    /**
     * The separate local AI pack, like the phone's card: none, one tier or the three (a drive goes to phones of
     * every size: each one uses the biggest it can run).
     */
    private fun chooseAi(): Set<String> {
        val tiers = KitRequest.aiItems(catalog)
        if (tiers.isEmpty()) return emptySet()
        c.line()
        c.line(c.t("¿Añadir la IA local? Sin internet: responde con las guías, resume y ayuda a escribir. Es opcional.",
            "Add the local AI? Offline: answers from the guides, summarises and helps you write. It is optional."))
        c.line(c.t("  1) Ninguna", "  1) None"))
        tiers.forEachIndexed { i, it ->
            val name = when (it.tier) {
                "basica" -> c.t("Básica", "Basic"); "media" -> c.t("Media", "Medium"); else -> c.t("Avanzada", "Advanced")
            }
            val ram = it.ramGb?.let { g -> PcChoices.gb(g) } ?: "?"
            c.line("  ${i + 2}) $name: ${catalog.title(it, lang)} (" + c.bytes(it.bytes ?: it.estimatedBytes ?: 0) +
                c.t(") · móviles con $ram GB de RAM o más", ") · phones with $ram GB of RAM or more"))
        }
        val all = tiers.sumOf { it.bytes ?: it.estimatedBytes ?: 0 }
        c.line("  ${tiers.size + 2}) " + c.t("Las tres (${c.bytes(all)}): cada móvil usa la mayor que pueda", "All three (${c.bytes(all)}): each phone uses the biggest it can run"))
        val n = pick(tiers.size + 2, 1)
        return when (n) {
            1 -> emptySet()
            tiers.size + 2 -> KitRequest.aiIds(catalog, KitRequest.AI_ALL)
            else -> setOf(tiers[n - 2].id)
        }
    }

    private fun chooseExtras(profile: String, langs: Set<String>): Set<String> {
        // Translators in any language (they are for talking to people who speak it); the Leisure and AI packs
        // have their own questions.
        val extras = PcChoices.extras(catalog, profile)
            .filter { (it.type == "mt" || KitRequest.inLanguages(it, langs)) && KitRequest.LEISURE !in it.profiles && KitRequest.AI !in it.profiles }
        if (extras.isEmpty()) return emptySet()
        c.line()
        c.line(c.t("5. ¿Algo más? (opcional)", "5. Anything else? (optional)"))
        extras.forEachIndexed { i, it ->
            val text = catalog.text(it.id, lang)?.let { t -> " - $t" }.orEmpty()
            val note = listOfNotNull(
                if (it.thirdParty) c.t("de terceros, solo para uso propio", "third party, own use only") else null,
                if (it.licenseCheck) c.t("licencia por revisar", "licence not reviewed") else null,
                catalog.licenseText(it, lang),
            ).joinToString("; ").let { n -> if (n.isEmpty()) "" else " [$n]" }
            c.line("  ${i + 1}) ${catalog.title(it, lang)} (" + c.bytes(it.bytes ?: it.estimatedBytes ?: 0) + ")$text$note")
        }
        val a = c.ask(c.t("  Números separados por comas (Enter = nada):", "  Numbers separated by commas (Enter = nothing):")) ?: return emptySet()
        return a.split(',', ' ').mapNotNull { it.trim().toIntOrNull() }.mapNotNull { extras.getOrNull(it - 1)?.id }.toSet()
    }

    private fun askApk(): File? {
        c.line()
        c.line(c.t("El kit lleva OffArk para instalarlo en otros móviles. ¿Dónde está su instalador (archivo .apk)? (Enter = sin él por ahora)",
            "The kit carries OffArk to install it on other phones. Where is its installer (.apk file)? (Enter = without it for now)"))
        while (true) {
            val a = c.ask(c.t("  Instalador (.apk):", "  Installer (.apk):")) ?: return null
            if (a.isEmpty()) return null
            val f = File(a.trim('"'))
            if (f.isFile && f.name.endsWith(".apk", true)) return f
            c.line(c.t("  No encuentro ese archivo .apk.", "  That .apk file is not there."))
        }
    }

    companion object {
        /** An OffArk APK already in the kit (keeps it), or next to the program (builder/ folder). */
        fun findOffarkApk(kitDir: File): File? {
            val inKit = File(kitDir, "apk").listFiles()?.filter { it.isFile && it.name.lowercase().let { n -> n.startsWith("offark") && n.endsWith(".apk") } }
            inKit?.maxByOrNull { it.lastModified() }?.let { return it }
            val home = System.getProperty("offark.home")?.let { File(it) } ?: return null
            return home.listFiles()?.filter { it.isFile && it.name.lowercase().let { n -> n.startsWith("offark") && n.endsWith(".apk") } }?.maxByOrNull { it.lastModified() }
        }
    }
}

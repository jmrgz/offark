package org.offark.app.kit.pc

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.offark.app.data.DriveManifests
import org.offark.app.data.ManifestParse
import org.offark.app.kit.KitCatalog
import org.offark.app.kit.KitManifest
import org.offark.app.kit.KitPlanner
import org.offark.app.kit.KitRequest
import org.offark.app.kit.KitRunner
import org.offark.app.maps.PlaceList
import java.io.BufferedReader
import java.io.File
import java.io.FileDescriptor
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.io.PrintStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

/**
 * "Preparar el pendrive desde el PC" (docs/BACKLOG.md F4/F37, builder/README.md): the console program behind
 * builder/preparar-kit.cmd|sh. With no arguments it asks the questions; with flags it runs unattended.
 * Everything that touches the network or the kit is the phone's own code (org.offark.app.kit).
 */
object PcKitCli {
    @JvmStatic
    fun main(args: Array<String>) {
        val utf8 = System.getProperty("offark.console.utf8") == "true"
        val out = if (utf8) PrintStream(FileOutputStream(FileDescriptor.out), true, "UTF-8") else System.out
        val input = BufferedReader(InputStreamReader(System.`in`, if (utf8) Charsets.UTF_8 else java.nio.charset.Charset.defaultCharset()))
        val code = run(args.toList(), out, input)
        out.flush()
        exitProcess(code)
    }

    /** The whole program; returns the exit code. Tests call it with their own streams and [env]. */
    fun run(args: List<String>, out: PrintStream, input: BufferedReader?, env: PcEnv = PcEnv(), installHook: Boolean = true): Int {
        val o = try { PcOptions.parse(args) } catch (e: PcOptions.Companion.BadArgs) {
            out.println(e.message); return PcKitJob.EXIT_USAGE
        }
        val c = PcConsole(out, o.es, input)
        if (o.help) { out.println(PcOptions.usage(o.es)); return PcKitJob.EXIT_OK }
        val catalog = try { PcData.catalog(o.catalog) } catch (e: Exception) {
            c.problem(c.t("No se puede leer el catálogo.", "Cannot read the catalogue."), e.message); return PcKitJob.EXIT_ERROR
        }
        val places = PcData.places(o.places)
        if (o.list) { list(c, catalog); return PcKitJob.EXIT_OK }
        o.findZone?.let { findZone(c, catalog, places, it); return PcKitJob.EXIT_OK }

        val spec = try {
            if (o.interactive) PcWizard(c, catalog, places, o).run() ?: return PcKitJob.EXIT_OK
            else specOf(o, c, catalog, places) ?: return PcKitJob.EXIT_USAGE
        } catch (e: PcChoices.BadZone) {
            c.line(e.message ?: ""); return PcKitJob.EXIT_USAGE
        }
        val unknown = (spec.request.include + spec.request.exclude).filter { catalog.item(it) == null }
        if (unknown.isNotEmpty()) {
            c.line(c.t("No están en el catálogo: ${unknown.joinToString()} (mira --lista)", "Not in the catalogue: ${unknown.joinToString()} (see --list)"))
            return PcKitJob.EXIT_USAGE
        }
        if (spec.offarkApk != null && !spec.offarkApk.isFile) {
            c.line(c.t("No existe el instalador de OffArk (.apk): ${spec.offarkApk}", "The OffArk installer (.apk) does not exist: ${spec.offarkApk}")); return PcKitJob.EXIT_USAGE
        }

        val job = PcKitJob(c, catalog, env)
        if (o.interactive && !spec.yes) job.confirm = { q -> c.yesNo(q, true) }
        else if (!spec.yes) job.confirm = { q -> input != null && c.yesNo(q, true) }

        return runBlocking {
            val done = CountDownLatch(1)
            val work = async(Dispatchers.IO) {
                if (o.indexOnly) indexOnly(c, catalog, spec) else job.run(spec)
            }
            // Ctrl+C: stop at the next read; partial files stay for the next run.
            val hook = Thread {
                work.cancel()
                done.await(10, TimeUnit.SECONDS)
            }
            if (installHook) Runtime.getRuntime().addShutdownHook(hook)
            try {
                work.await()
            } catch (e: CancellationException) {
                c.clearStatus()
                c.line(c.t("Parado. Lo descargado se conserva: vuelve a ejecutarlo para continuar.", "Stopped. What was downloaded is kept: run it again to continue."))
                PcKitJob.EXIT_INTERRUPTED
            } catch (e: Exception) {
                c.clearStatus()
                c.problem(c.t("No se pudo terminar el kit.", "The kit could not be finished."), e.message ?: e.javaClass.simpleName)
                PcKitJob.EXIT_ERROR
            } finally {
                done.countDown()
                if (installHook) runCatching { Runtime.getRuntime().removeShutdownHook(hook) }
            }
        }
    }

    /** The run described by flags (no questions). */
    internal fun specOf(o: PcOptions, c: PcConsole, catalog: KitCatalog, places: PlaceList?): PcJobSpec? {
        val target = o.target ?: run { c.line(c.t("Falta el destino (la unidad o su carpeta OffArk). Mira --ayuda.", "Missing target (the drive or its OffArk folder). See --help.")); return null }
        val kitDir = PcKitJob.kitDirOf(target)
        val storage = PcKitStorage(kitDir)
        val saved = PcSaved.read(storage)
        val apk = o.offarkApk?.let { File(it) } ?: saved?.offarkApk?.let { File(it) }?.takeIf { it.isFile } ?: PcWizard.findOffarkApk(kitDir)
        val nothingChosen = o.profile == null && o.zones.isEmpty() && o.around.isEmpty() && o.add.isEmpty() && !o.leisure && o.ai == null
        if (o.update || o.indexOnly || nothingChosen) {
            val req = saved?.request ?: PcChoices.fromKit(storage, catalog)
            if (req != null) {
                c.line(c.t("Actualizar kit: lo elegido la última vez", "Update kit: the last choices") +
                    " (${req.profile}, ${req.languages.sorted().joinToString(",")}" + (if (req.zones.isNotEmpty()) ", " + req.zones.joinToString(",") { it.name } else "") + ")")
                return PcJobSpec(kitDir, req, if (o.index) saved?.index ?: true else false, apk, o.dryRun, o.yes, o.label)
            }
            if (o.update || o.indexOnly) {
                if (o.indexOnly) return PcJobSpec(kitDir, KitRequest("none", emptySet()), true, apk, o.dryRun, o.yes, o.label)
                c.line(c.t("No hay un kit que actualizar en $kitDir: elige qué lleva (--perfil, --zona...).", "There is no kit to update in $kitDir: choose what it holds (--profile, --zone...)."))
                return null
            }
        }
        val profile = o.profile ?: "none"
        val zones = o.zones.map { PcChoices.zone(it, catalog, places, o.es) } +
            o.around.mapIndexed { i, a -> PcChoices.around(a, catalog, places, o.es, i) }
        val langs = o.languages ?: setOf("es", "en")
        val world = o.world ?: (profile != "none" || zones.isEmpty() || catalog.item(KitRequest.WORLD_MAP)?.profiles?.contains(profile) == true)
        val leisure = if (o.leisure) KitRequest.leisureItems(catalog).map { it.id }.toSet() else emptySet()
        val ai = KitRequest.aiIds(catalog, o.ai ?: KitRequest.AI_NONE)
        val request = KitRequest.of(catalog, profile, langs, zones.distinctBy { it.name }, world, o.remove, o.add + leisure + ai)
        return PcJobSpec(kitDir, request, o.index, apk, o.dryRun, o.yes, o.label)
    }

    /** --solo-indices: the text search of the ZIMs already there, and the manifest. No network. */
    private suspend fun indexOnly(c: PcConsole, catalog: KitCatalog, spec: PcJobSpec): Int {
        val storage = PcKitStorage(spec.kitDir)
        if (!spec.kitDir.isDirectory) { c.line(c.t("No existe ${spec.kitDir}", "${spec.kitDir} does not exist")); return PcKitJob.EXIT_USAGE }
        val idx = PcIndexes(spec.kitDir, c)
        idx.deleteOrphans()
        val libs = idx.scan()
        val todo = libs.filter { it.state == PcIndexes.State.MISSING || it.state == PcIndexes.State.STALE }
        c.line(c.t("Bibliotecas: ${libs.size}; búsqueda por preparar: ${todo.size} (tiempo aprox.: ${c.duration(idx.estimateSeconds(libs))}).",
            "Libraries: ${libs.size}; search to prepare: ${todo.size} (approx. time: ${c.duration(idx.estimateSeconds(libs))})."))
        if (spec.dryRun) return PcKitJob.EXIT_OK
        idx.build(todo)
        c.clearStatus()
        val previous = (storage.readText(KitManifest.FILE_NAME)?.let { DriveManifests.parse(it) } as? ManifestParse.Ok)?.manifest?.profile
        val r = KitRunner(org.offark.app.kit.KitHttp(), storage, catalog, PcKitPlatform(spec.offarkApk))
        val result = r.writeManifest(previous?.takeIf { it in catalog.profiles || it == "custom" } ?: spec.request.manifestProfile(catalog.profiles.keys), spec.label)
        c.line(c.t("Manifiesto escrito: ${result.itemCount} archivos, ${c.bytes(result.totalBytes)}.", "Manifest written: ${result.itemCount} files, ${c.bytes(result.totalBytes)}."))
        return PcKitJob.EXIT_OK
    }

    private fun list(c: PcConsole, catalog: KitCatalog) {
        val lang = if (c.es) "es" else "en"
        c.line(c.t("Packs (--perfil), tamaño aproximado con español e inglés:", "Packs (--profile), approximate size with Spanish and English:"))
        for (p in catalog.profiles.keys + "none") {
            val plan = KitPlanner.plan(catalog, KitRequest.of(catalog, p, setOf("es", "en"), emptyList(), true))
            c.line("  %-9s %9s  %d %s".format(if (p == "none") c.t("ninguno", "none") else p, c.bytes(plan.estimatedBytes), plan.tasks.size, c.t("archivos", "files")))
        }
        val leisure = KitRequest.leisureItems(catalog).filter { KitRequest.inLanguages(it, setOf("es", "en")) }
        c.line(c.t("Pack aparte de Ocio (--ocio), libros y novelas libres: ", "Separate Leisure pack (--leisure), free books and novels: ") +
            c.bytes(leisure.sumOf { it.estimatedBytes ?: 0L }))
        c.line(c.t("Pack aparte de IA local (--ia), sin internet: responde con las guías, resume y ayuda a escribir:",
            "Separate local AI pack (--ai), offline: answers from the guides, summarises and helps you write:"))
        for (it in KitRequest.aiItems(catalog)) c.line("  %-9s %9s  %s".format(PcChoices.aiTierName(it.tier ?: "", c.es), c.bytes(it.bytes ?: it.estimatedBytes ?: 0),
            catalog.title(it, lang) + c.t(" · móviles con ${it.ramGb?.let { g -> PcChoices.gb(g) }} GB de RAM o más", " · phones with ${it.ramGb?.let { g -> PcChoices.gb(g) }} GB of RAM or more")))
        c.line(c.t("Idiomas (--idiomas): ", "Languages (--languages): ") + PcChoices.languages(catalog).joinToString(", "))
        c.line(c.t("Elementos del catálogo (--anadir / --quitar ID):", "Catalogue items (--add / --remove ID):"))
        for (it in catalog.items.filter { !it.planned && !it.perRegion }) {
            val packs = it.profiles.joinToString(",").ifEmpty { c.t("opcional", "optional") }
            c.line("  %-20s %-4s %-4s %9s  %-24s %s".format(it.id, it.type, it.lang ?: "", c.bytes(it.bytes ?: it.estimatedBytes ?: 0), packs,
                catalog.title(it, lang) + (catalog.text(it.id, lang)?.let { t -> " - $t" } ?: "")))
        }
        c.line(c.t("Regiones del catálogo (--zona): ", "Catalogue regions (--zone): ") + catalog.mapRegions.filter { it.maxzoom > 6 }.joinToString(", ") { it.name })
        c.line(c.t("Cualquier otro lugar: --buscar-zona TEXTO", "Any other place: --find-zone TEXT"))
    }

    private fun findZone(c: PcConsole, catalog: KitCatalog, places: PlaceList?, q: String) {
        val lang = if (c.es) "es" else "en"
        val found = places?.search(q, 15).orEmpty()
        if (found.isEmpty()) { c.line(c.t("Nada para \"$q\".", "Nothing for \"$q\".")); return }
        for (p in found) {
            val z = PcChoices.placeZone(p, catalog, c.es)
            val parent = places?.parentOf(p)?.name(lang)?.let { " ($it)" }.orEmpty()
            c.line("  --zona %-28s %-30s %9s%s".format(p.id, p.name(lang) + parent, c.bytes(z.sizeHint ?: 0),
                if (z.maxzoom < 15) c.t("  zoom ${z.maxzoom}", "  zoom ${z.maxzoom}") else ""))
        }
    }

}

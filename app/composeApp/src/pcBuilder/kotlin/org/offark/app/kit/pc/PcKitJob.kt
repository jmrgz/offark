package org.offark.app.kit.pc

import org.offark.app.kit.KitCatalog
import org.offark.app.kit.KitEndpoints
import org.offark.app.kit.KitFileState
import org.offark.app.kit.KitFileStatus
import org.offark.app.kit.KitHttp
import org.offark.app.kit.KitNoNetworkException
import org.offark.app.kit.KitPlanner
import org.offark.app.kit.KitRequest
import org.offark.app.kit.KitRunner
import org.offark.app.kit.KitSizes
import org.offark.app.kit.KitStorageException
import org.offark.app.kit.KitUnsupported
import org.offark.app.zim.ZimTextFormat
import java.io.File

/** Network side of a run: the defaults, or a local test server in the tests. */
data class PcEnv(
    val http: KitHttp = KitHttp(userAgent = "OffArk-kit-pc/$PC_BUILDER_VERSION (+https://github.com/jmrgz/offark)"),
    val endpoints: KitEndpoints = KitEndpoints(),
    val online: () -> Boolean = PcKitPlatform::anyNetworkUp,
)

/** What one run does, decided by flags or by the questions ([PcWizard]). */
data class PcJobSpec(
    val kitDir: File,
    val request: KitRequest,
    val index: Boolean = true,
    val offarkApk: File? = null,
    val dryRun: Boolean = false,
    val yes: Boolean = false,
    val label: String = "OFFARK",
)

/**
 * One "Preparar Mi kit" on the PC: the phone's KitRunner (plan -> resolve -> fit in free space ->
 * download with mirrors, alternative sources, Range resume, SHA-256 and APK signer checks -> manifest,
 * hash cache and provenance), then the full-text index of every ZIM, then the manifest again with them.
 * Exit codes: [EXIT_OK], [EXIT_PARTIAL] (something failed or did not fit), [EXIT_NO_NETWORK], [EXIT_ERROR].
 */
class PcKitJob(
    private val c: PcConsole,
    private val catalog: KitCatalog,
    private val env: PcEnv = PcEnv(),
) {
    /** The runner of the last run (tests read its files and warnings). */
    var runner: KitRunner? = null; private set
    private var seen = HashMap<String, KitFileStatus>()

    /** Asked after the summary: start downloading? Scripted runs (--si) and dry runs never ask. */
    var confirm: (String) -> Boolean = { q -> c.yesNo(q, true) }

    suspend fun run(spec: PcJobSpec): Int {
        val storage = PcKitStorage(spec.kitDir)
        val platform = PcKitPlatform(spec.offarkApk, env.online)
        val plan = KitPlanner.plan(catalog, spec.request)
        val r = KitRunner(env.http, storage, catalog, platform, env.endpoints) { progress(it) }
        runner = r
        c.line(c.t("Kit: ${spec.kitDir.absolutePath}", "Kit: ${spec.kitDir.absolutePath}"))
        for (u in plan.unsupported) c.line(c.t("  (no se descarga: ${u.title}: ", "  (not downloaded: ${catalog.taskTitle(u.catalogId, u.title, "en")}: ") + unsupportedText(u.reason) + ")")
        c.line(c.t("Buscando las versiones más nuevas y sus tamaños (necesita internet)...", "Looking up the newest versions and their sizes (needs internet)..."))
        try {
            r.resolve(plan)
        } catch (e: KitNoNetworkException) {
            c.line(c.t("Sin conexión a internet. Conéctate y vuelve a ejecutarlo.", "No internet connection. Connect and run it again."))
            return EXIT_NO_NETWORK
        }
        c.clearStatus()
        if (storage.isFat32) markFat32(r)
        summary(r, storage)

        val todo = r.files.count { it.status == KitFileStatus.PENDING || it.status == KitFileStatus.FAILED }
        val indexes = if (spec.index) PcIndexes(spec.kitDir, c) else null
        val libs = indexes?.scan().orEmpty()
        val newZims = r.files.filter { it.type == "zim" && (it.status == KitFileStatus.PENDING) }
        if (indexes != null) {
            val pending = libs.count { it.state == PcIndexes.State.MISSING || it.state == PcIndexes.State.STALE } + newZims.size
            if (pending > 0) {
                val secs = indexes.estimateSeconds(libs) + newZims.sumOf { (maxOf(it.size, 0) / 1e6 * PcIndexes.SECONDS_PER_MB).toLong() }
                c.line(c.t("Después: preparar la búsqueda dentro del texto de $pending biblioteca(s), tiempo aprox.: ${c.duration(secs)}.",
                    "Then: prepare the search inside the text of $pending library(ies), approx. time: ${c.duration(secs)}."))
            }
        }
        if (spec.dryRun) {
            c.line(c.t("Simulación: no se ha descargado ni escrito nada.", "Dry run: nothing was downloaded or written."))
            return EXIT_OK
        }
        if (todo > 0 && !spec.yes && !confirm(c.t("¿Empezar?", "Start?"))) {
            c.line(c.t("No se ha descargado nada.", "Nothing was downloaded."))
            return EXIT_OK
        }
        spec.kitDir.mkdirs()
        runCatching { PcSaved.write(storage, PcSaved(spec.request, spec.index, spec.offarkApk?.absolutePath)) }

        seen = HashMap(r.files.associate { it.key to it.status })
        if (todo > 0) {
            c.line(c.t("Descargando. Puedes parar con Ctrl+C: al volver a ejecutarlo sigue donde iba.",
                "Downloading. You can stop with Ctrl+C: run it again and it continues where it was."))
            try {
                r.download()
            } catch (e: KitNoNetworkException) {
                c.line(c.t("Se ha ido la conexión. Lo descargado se conserva: vuelve a ejecutarlo para seguir.",
                    "The connection is gone. What was downloaded is kept: run it again to continue."))
                writeManifest(r, spec)
                return EXIT_NO_NETWORK
            } catch (e: KitStorageException) {
                c.problem(c.t("No se puede escribir en el kit.", "Cannot write to the kit."), e.message)
                return EXIT_ERROR
            }
            c.clearStatus()
            reportChanges(r)
        }

        if (indexes != null) {
            val orphans = indexes.deleteOrphans()
            if (orphans > 0) c.line(c.t("  Borrados los datos de búsqueda de $orphans biblioteca(s) que ya no están.", "  Deleted the search data of $orphans library(ies) that are gone."))
            val now = indexes.scan()
            val pending = now.filter { it.state == PcIndexes.State.MISSING || it.state == PcIndexes.State.STALE }
            if (pending.isNotEmpty()) {
                c.line(c.t("Preparando la búsqueda dentro del texto (${pending.size} biblioteca(s)); así los móviles no tienen que hacerlo.",
                    "Preparing the search inside the text (${pending.size} library(ies)), so phones do not have to."))
                indexes.build(pending)
                c.clearStatus()
            }
        }

        val result = writeManifest(r, spec)
        val failed = r.files.filter { it.status == KitFileStatus.FAILED || it.status == KitFileStatus.UNRESOLVED }
        val noSpace = r.files.filter { it.status == KitFileStatus.NO_SPACE }
        c.line()
        c.line(c.t("Kit listo: ${result.itemCount} archivos, ${c.bytes(result.totalBytes)} (offark-manifest.json escrito).",
            "Kit ready: ${result.itemCount} files, ${c.bytes(result.totalBytes)} (offark-manifest.json written)."))
        for (w in r.warnings.filterNot { quietWarning(it) }) c.line("  ! $w")
        if (failed.isNotEmpty() || noSpace.isNotEmpty()) {
            c.line(c.t("Falta: ${failed.size + noSpace.size} archivo(s). Vuelve a ejecutarlo más tarde (o con más espacio) para completarlo.",
                "Missing: ${failed.size + noSpace.size} file(s). Run it again later (or with more space) to complete it."))
            return EXIT_PARTIAL
        }
        return EXIT_OK
    }

    private suspend fun writeManifest(r: KitRunner, spec: PcJobSpec) =
        r.writeManifest(spec.request.manifestProfile(catalog.profiles.keys), spec.label)

    /** The full-text indexes are not catalogue items: no "not in catalog" warning for each of them. */
    private fun quietWarning(w: String) = w.contains(".zim" + ZimTextFormat.SUFFIX + ":")

    /** FAT32 cannot hold a file of 4 GB or more: left out before downloading, with the reason. */
    private fun markFat32(r: KitRunner) {
        for (i in r.files.indices) {
            val f = r.files[i]
            if (f.status == KitFileStatus.PENDING && f.size > FAT32_MAX)
                r.files[i] = f.copy(status = KitFileStatus.NO_SPACE, message = c.t("más de 4 GB: el pendrive es FAT32, hace falta exFAT", "over 4 GB: the drive is FAT32, it needs exFAT"))
        }
    }

    private fun statusText(f: KitFileState): String = when (f.status) {
        KitFileStatus.PRESENT -> c.t("ya está", "present")
        KitFileStatus.PENDING, KitFileStatus.FAILED -> if (f.update) c.t("actualizar", "update") else if (f.done > 0) c.t("a medias", "partial") else c.t("nuevo", "new")
        KitFileStatus.NO_SPACE -> c.t("no cabe", "no space")
        KitFileStatus.UNRESOLVED -> c.t("sin fuente", "no source")
        else -> f.status.name.lowercase()
    }

    private fun summary(r: KitRunner, storage: PcKitStorage) {
        c.line()
        c.line(c.t("  Estado       Tamaño     Qué", "  Status       Size       What"))
        for (f in r.files) {
            val extra = buildList {
                if (f.path.isNotEmpty()) add(f.path)
                if (f.source.isNotEmpty()) add(c.t("desde ${f.source}", "from ${f.source}"))
                if (f.license == null) add(c.t("licencia por revisar", "licence not reviewed"))
                if (f.status == KitFileStatus.UNRESOLVED && f.catalogId == "offark_apk")
                    add(c.t("falta el instalador de OffArk: --apk-offark RUTA; se mantiene el que ya haya", "OffArk installer not given: --offark-apk PATH; any already there is kept"))
                else if (f.status == KitFileStatus.UNRESOLVED || f.status == KitFileStatus.NO_SPACE) add(f.message)
            }.joinToString(" · ")
            c.line("  %-12s %-10s %s".format(statusText(f), c.bytes(f.size), name(f) + if (extra.isNotEmpty()) "  ($extra)" else ""))
        }
        val todo = r.files.filter { it.status == KitFileStatus.PENDING || it.status == KitFileStatus.FAILED }
        val bytes = todo.sumOf { (maxOf(it.size, 0) - it.done).coerceAtLeast(0) }
        val kitBytes = r.files.filter { it.status != KitFileStatus.NO_SPACE && it.status != KitFileStatus.UNRESOLVED }.sumOf { maxOf(it.size, 0) }
        c.line()
        val fs = storage.fileSystem?.let { " ($it)" }.orEmpty()
        c.line(c.t("Por descargar: ${c.bytes(bytes)} en ${todo.size} archivo(s) · libre en el destino: ${c.bytes(r.freeBytes)}$fs",
            "To download: ${c.bytes(bytes)} in ${todo.size} file(s) · free on the target: ${c.bytes(r.freeBytes)}$fs"))
        KitSizes.recommendedDriveGb(kitBytes)?.let { gb ->
            c.line(c.t("Kit completo: ${c.bytes(kitBytes)} (cabe en un pendrive de $gb GB).", "Whole kit: ${c.bytes(kitBytes)} (fits a $gb GB drive)."))
        }
        val updates = todo.count { it.update }
        if (updates > 0) c.line(c.t("Actualizaciones: $updates (la versión vieja se borra solo cuando la nueva está completa y verificada).",
            "Updates: $updates (the old version is deleted only once the new one is complete and verified)."))
        if (storage.isFat32) c.line(c.t("Aviso: el pendrive es FAT32; los archivos de más de 4 GB no caben (formatéalo en exFAT).",
            "Note: the drive is FAT32; files over 4 GB do not fit (format it as exFAT)."))
    }

    private fun progress(r: KitRunner) {
        if (seen.isEmpty()) {
            val n = r.resolved.size + r.files.count { it.status == KitFileStatus.UNRESOLVED }
            c.status(c.t("  comprobando $n de ${r.files.size}...", "  checking $n of ${r.files.size}..."))
            return
        }
        reportChanges(r)
        val active = r.files.indexOfFirst { it.status == KitFileStatus.DOWNLOADING || it.status == KitFileStatus.VERIFYING }
        if (active < 0) return
        val f = r.files[active]
        val n = r.files.count { it.status in KitRunner.ACTIVE }
        val pos = r.files.filter { it.status in KitRunner.ACTIVE }.indexOfFirst { it.key == f.key } + 1
        val pct = if (f.size > 0) " %3d %%".format(f.done * 100 / f.size) else ""
        val what = if (f.status == KitFileStatus.VERIFYING) c.t("comprobando lo ya bajado", "checking what was downloaded") else
            "${c.bytes(f.done)} / ${c.bytes(f.size)}"
        val speed = r.bytesPerSecond.takeIf { it > 0 }?.let { " · ${c.bytes(it)}/s" }.orEmpty()
        val eta = r.etaSeconds?.let { c.t(" · quedan ${c.duration(it)}", " · ${c.duration(it)} left") }.orEmpty()
        val total = c.t(" · total ${c.bytes(r.doneBytes)} de ${c.bytes(r.totalBytes)}", " · total ${c.bytes(r.doneBytes)} of ${c.bytes(r.totalBytes)}")
        val via = if (f.source.isNotEmpty()) c.t(" (desde ${f.source})", " (from ${f.source})") else ""
        c.status("  [$pos/$n] ${name(f).take(34)}$pct $what$speed$total$eta$via")
    }

    /** A file's title in the message language (catalogue item_title; the relief tag of a zone). */
    private fun name(f: org.offark.app.kit.KitFileState): String {
        if (!c.es && f.title.endsWith(KitPlanner.RELIEF_TAG)) return f.title.removeSuffix(KitPlanner.RELIEF_TAG) + " (relief)"
        return catalog.taskTitle(f.catalogId, f.title, if (c.es) "es" else "en")
    }

    /** Plain text of a [KitUnsupported] reason code. */
    private fun unsupportedText(reason: String): String = when (reason) {
        KitUnsupported.NOT_YET -> c.t("aún no disponible en esta versión", "not available in this version yet")
        KitUnsupported.OBF -> c.t("este tipo de mapa no se prepara aquí", "this kind of map is not prepared here")
        else -> c.t("todavía no hay de dónde descargarlo", "there is nowhere to download it from yet")
    }

    /** One line per file that finished, failed or was left out since the last call. */
    @Synchronized private fun reportChanges(r: KitRunner) {
        for (f in r.files) {
            val before = seen[f.key]
            if (before == f.status) continue
            seen[f.key] = f.status
            when (f.status) {
                KitFileStatus.DONE -> c.line(c.t("  Hecho: ", "  Done: ") + name(f) + " (${c.bytes(f.size)}" +
                    (if (f.verified) c.t(", comprobado", ", checked") else "") +
                    (if (f.signerVerified) c.t(", firma comprobada", ", signature checked") else "") +
                    (if (f.source.isNotEmpty()) c.t(", desde ${f.source}", ", from ${f.source}") else "") + ")")
                KitFileStatus.FAILED -> c.problem(
                    c.t("Falló: ", "Failed: ") + name(f) + "." +
                        if (f.rejected > 0) c.t(" ${f.rejected} copia(s) llegaron dañadas o alteradas y se descartaron.", " ${f.rejected} copy(ies) arrived damaged or altered and were thrown away.") else "",
                    f.message, indent = "  ",
                    plain = when {
                        f.message.startsWith("signature") -> c.t("Su firma no es la oficial: no se ha guardado.", "Its signature is not the official one: it was not kept.")
                        f.message.startsWith("SHA-256") -> c.t("Todas las copias llegaron dañadas o alteradas: no se ha guardado nada incorrecto.", "Every copy arrived damaged or altered: nothing wrong was kept.")
                        else -> null
                    },
                )
                KitFileStatus.NO_SPACE -> if (before != null) c.problem(c.t("No cabe: ", "No space: ") + name(f) + ".", f.message, indent = "  ")
                else -> {}
            }
        }
    }

    companion object {
        const val EXIT_OK = 0
        const val EXIT_ERROR = 1
        const val EXIT_USAGE = 2
        const val EXIT_PARTIAL = 3
        const val EXIT_NO_NETWORK = 4
        const val EXIT_INTERRUPTED = 130
        private const val FAT32_MAX = 4L * 1024 * 1024 * 1024 - 1

        /** The OffArk folder for what the user typed: the folder itself, or OffArk/ inside a drive or folder. */
        fun kitDirOf(target: String): File {
            var t = target.trim().trim('"')
            // Git Bash on Windows hands paths as /c/Users/…: C:/Users/…
            if (File.separatorChar == '\\') Regex("^/([a-zA-Z])(/.*)?$").matchEntire(t)?.let { m -> t = m.groupValues[1].uppercase() + ":" + m.groupValues[2].ifEmpty { "/" } }
            val f = File(t).absoluteFile
            return if (f.name.equals("OffArk", true)) f
            else File(f, "OffArk").let { sub -> f.listFiles()?.firstOrNull { it.isDirectory && it.name.equals("OffArk", true) } ?: sub }
        }
    }
}

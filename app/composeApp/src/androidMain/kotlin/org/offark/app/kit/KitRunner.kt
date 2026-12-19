package org.offark.app.kit

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.OutputStream
import java.security.MessageDigest
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.concurrent.CancellationException

/** What the runner needs from the device (Android: KitEngine; tests: fakes). */
interface KitPlatform {
    val appVersionName: String
    /** `builder` of the manifest: the app, or the PC builder running this same engine. */
    val builderName: String get() = "offark-app $appVersionName"
    /** This app's installed APK (source of the `self` item), or null. */
    fun selfApk(): File? = null
    /** Package, version and signer of an APK in the kit ([sha256] identifies the content), or null if it cannot be read. */
    fun apkFacts(storage: KitStorage, path: String, sha256: String): KitManifest.ApkFacts? = null
    /** False when there is no network at all: the run pauses instead of failing every file. */
    fun online(): Boolean = true
}

class KitNoNetworkException : IOException("no network")
/** A copy that is not the file the plan expects (other size): the next source is tried, without retrying this one. */
class KitSourceMismatchException(message: String) : IOException(message)
/** A downloaded APK is not signed by the certificate pinned in the catalogue: it is deleted, never kept. */
class KitSignerException(message: String) : IOException("signature: $message")
/** Writing to the kit folder failed (unplugged, full, read-only): stops the run. */
class KitStorageException(val path: String, cause: IOException) : IOException("cannot write $path: ${cause.message}", cause) {
    val noSpace: Boolean get() = cause?.message?.let { "ENOSPC" in it || "No space" in it || "not enough space" in it } == true
    val tooBig: Boolean get() = cause?.message?.let { "EFBIG" in it || "too large" in it } == true
}

/**
 * Where the main sources live. Tests point them to a local server; the app uses the defaults.
 * Official mirrors come from the catalogue (`mirrors`, by URL prefix) and from Kiwix .meta4 files.
 */
data class KitEndpoints(
    val kiwix: String = KitSourceParsers.KIWIX_BASE,
    val githubApi: String = "https://api.github.com/",
    val protomapsBuilds: String = KitSourceParsers.PROTOMAPS_BUILDS,
    val protomapsBase: String = KitSourceParsers.PROTOMAPS_BASE,
    /** Relief (F5): Mapterhorn's planet.pmtiles (its official mirror comes from the catalogue `mirrors`). */
    val relief: String = org.offark.app.maps.relief.ReliefData.URL,
)

/**
 * The kit engine without Android: resolve -> fit in free space -> download/extract (resumable,
 * verified) -> manifest. Runs on any JVM with a [KitStorage] (tests use a temp folder and a local
 * HTTP server; the integration run downloads real files to a PC folder).
 */
class KitRunner(
    private val http: KitHttp,
    private val storage: KitStorage,
    private val catalog: KitCatalog,
    private val platform: KitPlatform,
    private val endpoints: KitEndpoints = KitEndpoints(),
    private val onUpdate: (KitRunner) -> Unit = {},
) {
    /** A resolved file: where it comes from and where it goes. */
    class Resolved(
        val task: KitTask,
        val url: String?,
        val path: String,
        val size: Long,
        val sha256: String?,
        val version: String,
        /** Older copies of the same item, deleted once the new one is complete. */
        val replaces: List<String>,
        var extract: PmtilesExtractPlan? = null,
        /** The same file elsewhere (official mirrors), tried in order after [url]; resumed with Range on each. */
        val mirrors: List<String> = emptyList(),
        /** Signing certificates the APK must carry (this source's pins). */
        val signers: List<String> = task.signers,
        /** Sources not tried yet, resolved only if every copy here fails. */
        val alternates: List<KitAlternate> = emptyList(),
        /** The source this was resolved from ([task]'s main source, or an alternative). */
        val source: KitSource = task.source,
        /** Host of an alternative source (shown by the UI); empty for the main source. */
        val via: String = "",
    )

    /** What vouches for a file of the kit (OffArk/.offark-sources.json): copies can be checked offline later. */
    @kotlinx.serialization.Serializable
    data class Provenance(
        val sha256: String,
        val size: Long,
        /** URL it was downloaded from (or "self" for this app's own APK). */
        val from: String,
        /** sha256 = matched the hash the source publishes; signer = pinned APK signer; tls = only HTTPS. */
        val check: String,
        /** When it was verified (ISO 8601, UTC). */
        val at: String,
    )

    val files = mutableListOf<KitFileState>()
    val resolved = mutableMapOf<String, Resolved>()
    var freeBytes = -1L; private set
    var warnings: List<String> = emptyList(); private set
    private val shaOf = mutableMapOf<String, String>()
    private val provenance = mutableMapOf<String, Provenance>()
    /** Keys of APKs whose signer matched the catalogue's pinned certificate in this run. */
    private val signerOk = mutableSetOf<String>()
    private val rate = RateMeter()
    private var lastUpdate = 0L
    private var protomapsKey: String? = null

    val totalBytes: Long get() = files.filter { it.status in ACTIVE }.sumOf { maxOf(it.size, 0) }
    val doneBytes: Long get() = files.filter { it.status in ACTIVE }.sumOf { it.done }
    val bytesPerSecond: Long get() = rate.perSecond()
    val etaSeconds: Long? get() = bytesPerSecond.takeIf { it > 0 }?.let { (totalBytes - doneBytes).coerceAtLeast(0) / it }

    private fun set(key: String, f: (KitFileState) -> KitFileState) {
        val i = files.indexOfFirst { it.key == key }
        if (i >= 0) files[i] = f(files[i])
    }

    private fun notify(force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (force || now - lastUpdate >= 250) { lastUpdate = now; onUpdate(this) }
    }

    // ---------------------------------------------------------------------------------------- resolve
    /** Resolves every task (network), marks what is present, and fits the rest in the free space. */
    suspend fun resolve(plan: KitPlan, marginBytes: Long = 64L * 1024 * 1024) {
        files.clear(); resolved.clear()
        for (t in plan.tasks) files += KitFileState(t.key, t.catalogId, t.type, t.title, size = t.estimatedBytes ?: -1, license = t.license)
        notify(true)
        val existing = storage.list()
        for (t in plan.tasks) {
            currentCoroutineContext().ensureActive()
            set(t.key) { it.copy(checking = true) }
            notify(true)
            val started = System.currentTimeMillis()
            val r = try {
                resolveTask(t, existing)
            } catch (e: CancellationException) { set(t.key) { it.copy(checking = false) }; throw e } catch (e: KitNoNetworkException) { set(t.key) { it.copy(checking = false) }; throw e } catch (e: Exception) {
                set(t.key) { it.copy(status = KitFileStatus.UNRESOLVED, message = e.message ?: e.javaClass.simpleName, checking = false) }
                notify(); continue
            } finally {
                runCatching { android.util.Log.i("OffArkKit", "resolve ${t.key} ${System.currentTimeMillis() - started} ms") }
            }
            resolved[t.key] = r
            val present = isPresent(r, existing)
            set(t.key) {
                it.copy(path = r.path, size = r.size, version = r.version, verified = r.sha256 != null,
                    status = if (present) KitFileStatus.PRESENT else KitFileStatus.PENDING, checking = false,
                    update = !present && r.replaces.isNotEmpty(), source = r.via,
                    done = if (present) maxOf(r.size, 0) else storage.size(r.path + ".part").coerceAtLeast(0).coerceAtMost(maxOf(r.size, 0)))
            }
            notify()
        }
        fitInFreeSpace(plan.tasks.associate { it.key to it.estimatedBytes }, marginBytes)
    }

    /**
     * Free space: in plan order (essentials first) every PENDING file that still fits keeps its place;
     * the rest are marked NO_SPACE and left out. Partial downloads only need what is missing.
     */
    internal fun fitInFreeSpace(estimates: Map<String, Long?> = emptyMap(), marginBytes: Long = 64L * 1024 * 1024) {
        freeBytes = storage.freeBytes()
        var free = if (freeBytes < 0) Long.MAX_VALUE else freeBytes - marginBytes
        for (i in files.indices) {
            val f = files[i]
            if (f.status != KitFileStatus.PENDING) continue
            val need = (if (f.size >= 0) f.size else estimates[f.key] ?: 0) - f.done
            if (need <= free) free -= need
            else files[i] = f.copy(status = KitFileStatus.NO_SPACE, message = "needs $need bytes, ${maxOf(free, 0)} free")
        }
        notify(true)
    }

    private fun isPresent(r: Resolved, existing: List<KitStorage.Entry>): Boolean {
        val e = existing.firstOrNull { it.path == r.path }
        if (e == null) {
            // A model is "present" if any file of that catalogue item is there (other quantisation from a PC).
            if (r.task.type == "gguf") return sameItem(r.task, existing).isNotEmpty()
            return false
        }
        if (r.size >= 0 && e.size != r.size) return false
        if (r.sha256 != null) {
            val cached = hashCache()[r.path]
            if (cached != null && cached.key == KitManifest.cacheKey(e.size, e.mtimeMs) && cached.sha256 != r.sha256) return false
        }
        return true
    }

    private fun sameItem(t: KitTask, existing: List<KitStorage.Entry>): List<String> {
        val m = t.match?.let { Regex(it, RegexOption.IGNORE_CASE) } ?: return emptyList()
        return existing.map { it.path }.filter { KitManifest.included(it) && KitManifest.typeOf(it) == t.type && m.containsMatchIn(it.substringAfterLast('/').lowercase()) }
    }

    private val textMemo = HashMap<String, String>()
    private fun text(url: String): String = textMemo.getOrPut(url) { http.text(url) }

    /** [url], or the same path on the official mirrors when it fails (listings, indexes). */
    private fun textAny(url: String): String {
        var last: IOException? = null
        for (u in listOf(url) + catalog.mirrorsOf(url)) {
            try { return text(u) } catch (e: IOException) {
                last = e
                if (!platform.online()) throw KitNoNetworkException()
            }
        }
        throw last ?: FileNotFoundException(url)
    }

    /** Size from the first copy that answers. */
    private fun sizeAny(urls: List<String>): Long {
        var last: IOException? = null
        for (u in urls) {
            try { return http.size(u) } catch (e: IOException) { last = e; if (!platform.online()) throw KitNoNetworkException() }
        }
        throw last ?: FileNotFoundException(urls.firstOrNull() ?: "")
    }

    /** The main source, then the alternatives in catalogue order (F37). */
    private suspend fun resolveTask(t: KitTask, existing: List<KitStorage.Entry>): Resolved {
        val main = try {
            return retrying { resolveSource(t, t.source, t.signers, t.alternates, existing) }
        } catch (e: CancellationException) { throw e } catch (e: KitNoNetworkException) { throw e } catch (e: Exception) { e }
        return resolveAlternate(t, t.alternates, existing) ?: throw main
    }

    /** First alternative source that resolves, keeping the ones after it for later; null if none does. */
    private suspend fun resolveAlternate(t: KitTask, alternates: List<KitAlternate>, existing: List<KitStorage.Entry>): Resolved? {
        for ((i, a) in alternates.withIndex()) {
            try {
                val r = retrying(3) { resolveSource(t, a.source, a.signers, alternates.drop(i + 1), existing) }
                return Resolved(r.task, r.url, r.path, r.size, r.sha256, r.version, r.replaces, r.extract, r.mirrors, r.signers,
                    r.alternates, r.source, via = r.url?.let { hostOf(it) } ?: "")
            } catch (e: CancellationException) { throw e } catch (e: KitNoNetworkException) { throw e } catch (_: Exception) {
            }
        }
        return null
    }

    private fun resolveSource(t: KitTask, source: KitSource, signers: List<String>, alternates: List<KitAlternate>, existing: List<KitStorage.Entry>): Resolved {
        fun others(dest: String, matches: (String) -> Boolean) =
            existing.map { it.path }.filter { it != dest && KitManifest.included(it) && matches(it.substringAfterLast('/')) }
        fun res(url: String?, dest: String, size: Long, sha: String?, version: String, replaces: List<String>,
                mirrors: List<String> = url?.let { catalog.mirrorsOf(it) }.orEmpty()) =
            Resolved(t, url, dest, size, sha, version, replaces, null, mirrors, signers, alternates, source)
        return when (val s = source) {
            is KitSource.Kiwix -> {
                val dir = endpoints.kiwix + s.dir.trim('/') + "/"
                val pattern = KitSourceParsers.kiwixPattern(s.name)
                val (file, date) = KitSourceParsers.newest(KitSourceParsers.listingNames(textAny(dir)), pattern)
                    ?: throw FileNotFoundException("${s.name}: not in $dir")
                val url = dir + file
                // The checksum only comes from Kiwix itself (MirrorBrain): the mirrors have no .sha256 or .meta4.
                val meta = runCatching { KitSourceParsers.parseMeta4(http.text("$url.meta4")) }.getOrNull()
                val sha = meta?.sha256 ?: runCatching { KitSourceParsers.parseSha256File(http.text("$url.sha256"), file) }.getOrNull()
                val mirrors = (meta?.urls.orEmpty() + catalog.mirrorsOf(url)).filter { it != url }.distinct()
                val size = meta?.size ?: sizeAny(listOf(url) + mirrors)
                val dest = "zim/$file"
                res(url, dest, size, sha, date, others(dest) { pattern.matches(it) }, mirrors)
            }
            is KitSource.Github -> {
                val json = http.text(endpoints.githubApi + "repos/${s.repo}/releases?per_page=20")
                val a = KitSourceParsers.parseGithubReleases(json, Regex(s.asset, RegexOption.IGNORE_CASE))
                    ?: throw FileNotFoundException("${s.repo}: no release asset matching ${s.asset}")
                val dest = "apk/" + apkName(t, a.name, a.tag.removePrefix("v"))
                res(a.url, dest, a.size, a.sha256, a.tag.removePrefix("v"), others(dest) { isSameApk(t, it) })
            }
            is KitSource.Fdroid -> {
                val repo = s.repo.trimEnd('/')
                val a = KitSourceParsers.parseFdroidIndexV2(textAny("$repo/index-v2.json"), s.packageName, repo)
                    ?: throw FileNotFoundException("${s.packageName}: not in $repo")
                val dest = "apk/" + apkName(t, a.fileName, a.versionName ?: a.versionCode.toString())
                res(a.url, dest, a.size, a.sha256, a.versionName ?: a.versionCode.toString(), others(dest) { isSameApk(t, it) })
            }
            is KitSource.FdroidApi -> {
                if (signers.isEmpty()) throw FileNotFoundException("${s.packageName}: the F-Droid API gives no hash and no signer is pinned")
                val repo = s.repo.trimEnd('/')
                val a = KitSourceParsers.parseFdroidApi(text("$repo/api/v1/packages/${s.packageName}"), s.packageName, repo)
                    ?: throw FileNotFoundException("${s.packageName}: not in $repo")
                val mirrors = catalog.mirrorsOf(a.url)
                val version = a.versionName ?: a.versionCode.toString()
                val dest = "apk/" + apkName(t, a.fileName, version)
                res(a.url, dest, sizeAny(listOf(a.url) + mirrors), null, version, others(dest) { isSameApk(t, it) }, mirrors)
            }
            is KitSource.Listing -> {
                val base = if (s.url.endsWith("/")) s.url else s.url + "/"
                val (file, version) = KitSourceParsers.newest(KitSourceParsers.listingNames(textAny(base)), Regex(s.pattern, RegexOption.IGNORE_CASE))
                    ?: throw FileNotFoundException("no file matching ${s.pattern} in $base")
                val url = base + file
                val mirrors = catalog.mirrorsOf(url)
                val dest = (if (t.type == "apk") "apk/" else "docs/") + apkName(t, file, version)
                res(url, dest, sizeAny(listOf(url) + mirrors), null, version, others(dest) { isSameApk(t, it) }, mirrors)
            }
            is KitSource.HuggingFace -> {
                val name = s.file.substringAfterLast('/')
                res(KitSourceParsers.huggingFaceUrl(s.repo, s.revision, s.file), "ai/$name", s.bytes ?: -1, s.sha256, s.revision.take(7), emptyList())
            }
            is KitSource.Pinned -> {
                // A library of ours replaces its older editions ("campo_es_2026-12.zim" -> "campo_es_2027-03.zim").
                val stem = if (s.path.startsWith("zim/")) ZIM_DATE.replace(s.path.substringAfterLast('/'), "") else null
                res(s.url, s.path, s.bytes, s.sha256, s.version,
                    if (stem.isNullOrEmpty()) emptyList() else others(s.path) { ZIM_DATE.replace(it, "") == stem })
            }
            is KitSource.Self -> {
                val apk = platform.selfApk() ?: throw FileNotFoundException("installed APK not readable")
                val dest = "apk/offark-${platform.appVersionName}.apk"
                res(null, dest, apk.length(), null, platform.appVersionName, others(dest) { isSameApk(t, it) })
            }
            is KitSource.Protomaps -> {
                val keys = protomapsKey?.let { listOf(it) }
                    ?: KitSourceParsers.protomapsBuilds(text(endpoints.protomapsBuilds)).take(PROTOMAPS_FALLBACK_BUILDS)
                if (keys.isEmpty()) throw FileNotFoundException("no Protomaps build")
                val z = s.zone
                val sameZone = Regex("^" + KitSourceParsers.escapeRegex(z.name) + "_(\\d{4}-\\d{2}-\\d{2})\\.pmtiles$", RegexOption.IGNORE_CASE)
                var last: Exception? = null
                // The newest daily build first; if it is broken or gone, the one before (a map changes little in a day).
                for (key in keys) {
                    val date = KitSourceParsers.buildDate(key) ?: continue
                    val url = endpoints.protomapsBase + key
                    // A zone already in the kit and not older than MAP_REFRESH_DAYS is kept: maps are not fetched every day.
                    val current = existing.mapNotNull { e -> sameZone.matchEntire(e.path.substringAfterLast('/'))?.let { m -> e to m.groupValues[1] } }
                        .filter { (e, d) -> e.path.startsWith("maps/") && daysBetween(d, date) in 0..MAP_REFRESH_DAYS }
                        .maxByOrNull { it.second }
                    if (current != null) {
                        val (e, d) = current
                        protomapsKey = key
                        return Resolved(t, url, e.path, e.size, null, d, others(e.path) { sameZone.matches(it) }, null, emptyList(), signers, alternates, source)
                    }
                    val dest = "maps/${z.name}_$date.pmtiles"
                    try {
                        val plan = PmtilesExtractPlan.plan(HttpRangeSource(http, url), if (z.isWorld) null else z.bbox, 0, z.maxzoom)
                        protomapsKey = key
                        return Resolved(t, url, dest, plan.totalSize, null, date, others(dest) { sameZone.matches(it) }, plan, emptyList(), signers, alternates, source)
                    } catch (e: PmtilesTooLargeException) { throw e } catch (e: IOException) {
                        if (!platform.online()) throw KitNoNetworkException()
                        last = e
                    }
                }
                throw last ?: FileNotFoundException("no Protomaps build")
            }
            is KitSource.Mapterhorn -> {
                val z = s.zone
                val sameZone = Regex("^" + KitSourceParsers.escapeRegex(z.name) + "_(\\d{4}-\\d{2}-\\d{2})\\.pmtiles$", RegexOption.IGNORE_CASE)
                // Elevation hardly changes: a relief already in the kit is kept, whatever its date.
                val current = existing.mapNotNull { e -> sameZone.matchEntire(e.path.substringAfterLast('/'))?.let { m -> e to m.groupValues[1] } }
                    .filter { (e, _) -> e.path.startsWith("maps/") }.maxByOrNull { it.second }
                if (current != null) {
                    val (e, d) = current
                    return Resolved(t, endpoints.relief, e.path, e.size, null, d, others(e.path) { sameZone.matches(it) }, null, emptyList(), signers, alternates, source)
                }
                val date = java.time.LocalDate.now(java.time.ZoneOffset.UTC).toString()
                val dest = "maps/${z.name}_$date.pmtiles"
                var last: Exception? = null
                // The main server, then its official mirror (same file): the plan and the data come from the same copy.
                for (url in listOf(endpoints.relief) + catalog.mirrorsOf(endpoints.relief)) {
                    try {
                        val plan = PmtilesExtractPlan.plan(HttpRangeSource(http, url), z.bbox, 0, z.maxzoom)
                        return Resolved(t, url, dest, plan.totalSize, null, date, others(dest) { sameZone.matches(it) }, plan, emptyList(), signers, alternates, source)
                    } catch (e: PmtilesTooLargeException) { throw e } catch (e: IOException) {
                        if (!platform.online()) throw KitNoNetworkException()
                        last = e
                    }
                }
                throw last ?: FileNotFoundException("no relief source")
            }
        }
    }

    private fun daysBetween(from: String, to: String): Long = runCatching {
        ChronoUnit.DAYS.between(java.time.LocalDate.parse(from), java.time.LocalDate.parse(to))
    }.getOrDefault(Long.MAX_VALUE)

    private fun isSameApk(t: KitTask, fileName: String): Boolean =
        fileName.endsWith(".apk", true) && t.match?.let { Regex(it, RegexOption.IGNORE_CASE).containsMatchIn(fileName.lowercase()) } == true

    /** Keeps the source file name when the PC builder would recognise it (catalogue `match`), else "<id>-<version>.apk". */
    private fun apkName(t: KitTask, sourceName: String, version: String): String {
        val clean = sourceName.substringAfterLast('/').replace(Regex("[^A-Za-z0-9._-]"), "_")
        val m = t.match?.let { Regex(it, RegexOption.IGNORE_CASE) }
        if (m == null || m.containsMatchIn(clean.lowercase())) return clean
        val ext = clean.substringAfterLast('.', "apk")
        return t.catalogId.removeSuffix("_apk") + "-" + version.replace(Regex("[^A-Za-z0-9._-]"), "_") + "." + ext
    }

    /** Uses already resolved files (tests; a future "custom URL" item). Sizes must be known for the space check. */
    internal fun useResolved(list: List<Resolved>) {
        files.clear(); resolved.clear()
        for (r in list) {
            resolved[r.task.key] = r
            files += KitFileState(r.task.key, r.task.catalogId, r.task.type, r.task.title, r.path, r.size,
                storage.size(r.path + ".part").coerceAtLeast(0), KitFileStatus.PENDING, r.version, r.task.license, r.sha256 != null)
        }
    }

    // --------------------------------------------------------------------------------------- download
    /** Downloads every PENDING file in order. Stops (throws) on no network, storage errors or cancellation. */
    suspend fun download() {
        for (f in files.toList()) {
            if (f.status != KitFileStatus.PENDING && f.status != KitFileStatus.FAILED && f.status != KitFileStatus.DOWNLOADING && f.status != KitFileStatus.VERIFYING) continue
            if (f.status == KitFileStatus.FAILED && (f.message.startsWith("SHA-256") || f.message.startsWith("signature"))) continue
            val r = resolved[f.key] ?: continue
            currentCoroutineContext().ensureActive()
            try {
                val got = fetch(r)
                // Only now, with the new file complete, verified and renamed, the older version goes, and with it
                // the full-text index built for it (F44: tied to that exact ZIM, useless for the new one).
                for (old in got.replaces) {
                    runCatching { storage.delete(old) }
                    if (KitManifest.typeOf(old) == "zim") runCatching { storage.delete(old + org.offark.app.zim.ZimTextFormat.SUFFIX) }
                }
                set(f.key) { it.copy(status = KitFileStatus.DONE, done = maxOf(it.size, it.done), message = "", signerVerified = f.key in signerOk) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: KitNoNetworkException) {
                throw e
            } catch (e: KitStorageException) {
                if (e.noSpace) { set(f.key) { it.copy(status = KitFileStatus.NO_SPACE, message = e.message ?: "") }; continue }
                if (e.tooBig) { set(f.key) { it.copy(status = KitFileStatus.FAILED, message = "file over 4 GB: the kit needs exFAT, not FAT32") }; continue }
                throw e
            } catch (e: Exception) {
                set(f.key) { it.copy(status = KitFileStatus.FAILED, message = e.message ?: e.javaClass.simpleName) }
            }
            notify(true)
        }
        notify(true)
    }

    /**
     * Gets one file: every copy of its source in order (main URL, then official mirrors), then the
     * alternative sources (F37). Returns what was actually used (its `replaces` are deleted by the caller).
     */
    private suspend fun fetch(start: Resolved): Resolved {
        var r = start
        while (true) {
            try {
                when (r.source) {
                    is KitSource.Self, is KitSource.Protomaps, is KitSource.Mapterhorn -> fetchLocal(r)
                    else -> fetchUrls(r)
                }
                return r
            } catch (e: CancellationException) {
                throw e
            } catch (e: KitNoNetworkException) {
                throw e
            } catch (e: KitStorageException) {
                throw e
            } catch (e: Exception) {
                if (r.alternates.isEmpty()) throw e
                val next = resolveAlternate(r.task, r.alternates, storage.list()) ?: throw e
                // Another source = another file: what was half downloaded from this one is of no use.
                runCatching { storage.delete(r.path + ".part") }
                resolved[r.task.key] = next
                set(r.task.key) {
                    it.copy(path = next.path, size = next.size, version = next.version, verified = next.sha256 != null, done = 0,
                        source = next.via, update = next.replaces.isNotEmpty())
                }
                notify(true)
                r = next
            }
        }
    }

    /**
     * Downloads [r] from its URL and then from each mirror, resuming the .part with Range on each one
     * when the result is checked by SHA-256 (without a hash, bytes from two copies are never mixed).
     * A copy whose hash or APK signer does not match is deleted and the next one is tried.
     */
    private suspend fun fetchUrls(r: Resolved) {
        val part = r.path + ".part"
        val key = r.task.key
        val urls = (listOfNotNull(r.url) + r.mirrors).distinct()
        var i = 0
        var freshRetry = false
        var last: Exception? = null
        while (i < urls.size) {
            val url = urls[i]
            val lastUrl = i == urls.lastIndex
            var pos = storage.size(part).coerceAtLeast(0)
            if (r.size >= 0 && pos > r.size) { storage.delete(part); pos = 0 }
            if (i > 0 && r.sha256 == null && pos > 0) { storage.delete(part); pos = 0 }
            val md = MessageDigest.getInstance("SHA-256")
            if (pos > 0) {
                set(key) { it.copy(status = KitFileStatus.VERIFYING, done = pos) }
                notify(true)
                if (!rehash(part, pos, md, null)) { storage.delete(part); pos = 0; md.reset() }
            }
            set(key) { it.copy(status = KitFileStatus.DOWNLOADING, done = pos, source = if (i == 0) r.via else hostOf(url)) }
            notify(true)
            try {
                retrying(if (lastUrl) 7 else 3) { transfer(r, url, part, md) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: KitNoNetworkException) {
                throw e
            } catch (e: KitStorageException) {
                throw e
            } catch (e: Exception) {
                last = e; i++; continue
            }
            val got = storage.size(part)
            if (r.size >= 0 && got != r.size) { storage.delete(part); last = IOException("incomplete: $got of ${r.size} bytes"); i++; continue }
            val sha = md.digest().toHex()
            if (r.sha256 != null && sha != r.sha256) {
                // Damaged or altered on the way: never kept. The last copy gets one more try from scratch.
                storage.delete(part)
                set(key) { it.copy(rejected = it.rejected + 1) }
                last = IOException("SHA-256 mismatch (expected ${r.sha256}, got $sha)")
                if (lastUrl && !freshRetry) { freshRetry = true; continue }
                i++; continue
            }
            if (r.signers.isNotEmpty()) {
                try { checkSigner(r, part, sha) } catch (e: KitSignerException) {
                    set(key) { it.copy(rejected = it.rejected + 1) }
                    last = e; i++; continue
                }
            }
            finish(r, part, sha, url, when { r.sha256 != null -> "sha256"; r.signers.isNotEmpty() -> "signer"; else -> "tls" })
            return
        }
        throw last ?: FileNotFoundException("no source for ${r.path}")
    }

    /** Verified: remember its hash and where it came from, and give it its final name. */
    private fun finish(r: Resolved, part: String, sha: String, from: String, check: String) {
        shaOf[r.path] = sha
        provenance[r.path] = Provenance(sha, storage.size(part), from, check, Instant.now().truncatedTo(ChronoUnit.SECONDS).toString())
        try { storage.rename(part, r.path) } catch (e: IOException) { throw KitStorageException(r.path, e) }
    }

    /** This app's own APK, or a map cut from the Protomaps planet (no published hash: TLS and PMTiles checks). */
    private suspend fun fetchLocal(r: Resolved) {
        val part = r.path + ".part"
        val key = r.task.key
        val src = r.source
        val zone = when (src) { is KitSource.Protomaps -> src.zone; is KitSource.Mapterhorn -> src.zone; else -> null }
        if (zone != null && r.extract == null) {
            // Plan first: a resumed map is checked against the plan's header and directories.
            r.extract = retrying { PmtilesExtractPlan.plan(HttpRangeSource(http, r.url!!), if (zone.isWorld) null else zone.bbox, 0, zone.maxzoom) }
        }
        var pos = storage.size(part).coerceAtLeast(0)
        if (r.size >= 0 && pos > r.size) { storage.delete(part); pos = 0 }
        val md = MessageDigest.getInstance("SHA-256")
        if (pos > 0) {
            set(key) { it.copy(status = KitFileStatus.VERIFYING, done = pos) }
            notify(true)
            if (!rehash(part, pos, md, r.extract?.prefix)) { storage.delete(part); pos = 0; md.reset() }
        }
        set(key) { it.copy(status = KitFileStatus.DOWNLOADING, done = pos) }
        notify(true)
        if (zone != null) extract(r, zone, part, pos, md) else copySelf(r, part, pos, md)
        val got = storage.size(part)
        if (r.size >= 0 && got != r.size) throw IOException("incomplete: $got of ${r.size} bytes")
        val sha = md.digest().toHex()
        if (r.signers.isNotEmpty()) checkSigner(r, part, sha)
        finish(r, part, sha, if (src is KitSource.Self) "self" else r.url ?: "", if (src is KitSource.Self) "self" else "tls")
    }

    /**
     * APK with a pinned signer (catalogue `signer_sha256`, e.g. OsmAnd, whose site publishes no hash):
     * the downloaded file must be signed with that certificate, or it is deleted and the item fails.
     */
    private fun checkSigner(r: Resolved, part: String, sha: String) {
        val facts = runCatching { platform.apkFacts(storage, part, sha) }.getOrNull()
        val signers = facts?.signerSha256.orEmpty().map { it.lowercase() }
        if (signers.isEmpty() || signers.any { it !in r.signers }) {
            storage.delete(part)
            throw KitSignerException(if (signers.isEmpty()) "cannot read the APK signature" else "APK signer ${signers.joinToString()} is not the expected one")
        }
        signerOk += r.task.key
    }

    /** Hashes the first [len] bytes already downloaded; false if they cannot be trusted (map prefix changed). */
    private suspend fun rehash(part: String, len: Long, md: MessageDigest, prefix: ByteArray?): Boolean {
        storage.openRead(part).use { input ->
            val buf = ByteArray(1024 * 1024)
            var done = 0L
            while (done < len) {
                currentCoroutineContext().ensureActive()
                val n = input.read(buf, 0, minOf(buf.size.toLong(), len - done).toInt())
                if (n < 0) return false
                if (prefix != null && done < prefix.size) {
                    val k = minOf(n.toLong(), prefix.size - done).toInt()
                    for (i in 0 until k) if (buf[i] != prefix[(done + i).toInt()]) return false
                }
                md.update(buf, 0, n)
                done += n
            }
        }
        return true
    }

    private fun out(path: String, offset: Long): OutputStream {
        val o = try { storage.openWrite(path, offset) } catch (e: IOException) { throw KitStorageException(path, e) }
        return object : OutputStream() {
            override fun write(b: Int) = guard { o.write(b) }
            override fun write(b: ByteArray, off: Int, len: Int) = guard { o.write(b, off, len) }
            override fun flush() = guard { o.flush() }
            override fun close() = guard { o.close() }
            private inline fun guard(f: () -> Unit) = try { f() } catch (e: IOException) { throw KitStorageException(path, e) }
        }
    }

    /** One HTTP attempt from the current .part length (Range); a 200 answer restarts from 0. */
    private suspend fun transfer(r: Resolved, url: String, part: String, md: MessageDigest) {
        var pos = storage.size(part).coerceAtLeast(0)
        val resp = http.open(url, from = pos, allowHttp = r.sha256 != null)
        resp.use {
            if (pos > 0 && resp.code == 200) { pos = 0; md.reset() }
            else if (resp.code == 206 && resp.rangeStart != pos) throw IOException("bad Content-Range")
            // A copy of another size is another file (stale mirror, changed release): next source, no retries.
            if (resp.code == 200 && r.size >= 0 && resp.length >= 0 && resp.length != r.size) throw KitSourceMismatchException("size changed: ${resp.length} != ${r.size}")
            if (resp.code == 206 && r.size >= 0 && resp.totalSize != null && resp.totalSize != r.size) throw KitSourceMismatchException("size changed: ${resp.totalSize} != ${r.size}")
            out(part, pos).use { o ->
                val buf = ByteArray(256 * 1024)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val n = resp.body.read(buf)
                    if (n < 0) break
                    o.write(buf, 0, n)
                    md.update(buf, 0, n)
                    pos += n
                    rate.add(n.toLong())
                    set(r.task.key) { it.copy(done = pos) }
                    notify()
                }
            }
        }
        if (r.size >= 0 && pos < r.size) throw IOException("connection closed at $pos of ${r.size}")
    }

    private suspend fun copySelf(r: Resolved, part: String, from: Long, md: MessageDigest) {
        val apk = platform.selfApk() ?: throw FileNotFoundException("installed APK not readable")
        var pos = from
        apk.inputStream().use { input ->
            KitHttp.skipFully(input, from)
            out(part, from).use { o ->
                val buf = ByteArray(256 * 1024)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val n = input.read(buf)
                    if (n < 0) break
                    o.write(buf, 0, n); md.update(buf, 0, n); pos += n
                    set(r.task.key) { it.copy(done = pos) }
                    notify()
                }
            }
        }
    }

    private suspend fun extract(r: Resolved, zone: KitZone, part: String, from: Long, md: MessageDigest) {
        val src = HttpRangeSource(http, r.url!!)
        val plan = r.extract ?: retrying {
            PmtilesExtractPlan.plan(src, if (zone.isWorld) null else zone.bbox, 0, zone.maxzoom)
        }.also { r.extract = it }
        if (r.size >= 0 && plan.totalSize != r.size) throw IOException("map plan changed size")
        var pos = from
        val ctx = currentCoroutineContext()
        retrying {
            pos = storage.size(part).coerceAtLeast(0)
            out(part, pos).use { o ->
                val hashing = object : OutputStream() {
                    override fun write(b: Int) { o.write(b); md.update(b.toByte()) }
                    override fun write(b: ByteArray, off: Int, len: Int) { o.write(b, off, len); md.update(b, off, len); rate.add(len.toLong()) }
                    override fun flush() = o.flush()
                }
                plan.write(src, hashing, pos, cancelled = { !ctx.isActiveSafe() }) { p ->
                    pos = p
                    set(r.task.key) { it.copy(done = p) }
                    notify()
                }
            }
        }
    }

    private fun kotlin.coroutines.CoroutineContext.isActiveSafe(): Boolean = this[kotlinx.coroutines.Job]?.isActive ?: true

    /** Retries transient network errors with backoff (1, 2, 4… 30 s); pauses the run when offline. */
    private suspend fun <T> retrying(maxAttempts: Int = 7, block: suspend () -> T): T {
        var attempt = 0
        while (true) {
            try {
                return block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: KitStorageException) {
                throw e
            } catch (e: KitHttpException) {
                if (!e.transient || ++attempt >= maxAttempts) throw e
            } catch (e: FileNotFoundException) {
                throw e
            } catch (e: PmtilesTooLargeException) {
                throw e
            } catch (e: KitSourceMismatchException) {
                throw e
            } catch (e: IOException) {
                if (!platform.online()) throw KitNoNetworkException()
                if (++attempt >= maxAttempts) throw e
            }
            delay(minOf(30_000L, 1000L shl (attempt - 1)))
            if (!platform.online()) throw KitNoNetworkException()
        }
    }

    // --------------------------------------------------------------------------------------- manifest
    private var cacheMemo: Map<String, KitManifest.CacheEntry>? = null
    private fun hashCache(): Map<String, KitManifest.CacheEntry> =
        cacheMemo ?: KitManifest.parseHashCache(runCatching { storage.readText(KitManifest.HASH_CACHE) }.getOrNull()).also { cacheMemo = it }

    /**
     * Writes OffArk/offark-manifest.json for everything in the folder (also files copied from a PC),
     * like builder/make-manifest.mjs, plus the shared hash cache. SHA-256: from this run, the hash
     * cache (same path+size+mtime), the previous manifest (same path+size), or computed.
     */
    suspend fun writeManifest(profile: String, label: String = "OFFARK"): KitManifest.Result {
        cacheMemo = null
        val cache = hashCache()
        val previous = runCatching { storage.readText(KitManifest.FILE_NAME) }.getOrNull()?.let { text ->
            (org.offark.app.data.DriveManifests.parse(text) as? org.offark.app.data.ManifestParse.Ok)?.manifest?.items
                ?.mapNotNull { i -> i.sha256?.let { i.path to (i.size to it) } }?.toMap()
        } ?: emptyMap()
        val sources = parseProvenance(runCatching { storage.readText(SOURCES_FILE) }.getOrNull())
        val newCache = LinkedHashMap<String, KitManifest.CacheEntry>()
        val newSources = LinkedHashMap<String, Provenance>()
        val facts = mutableListOf<KitManifest.FileFacts>()
        for (e in storage.list().filter { KitManifest.included(it.path) }.sortedBy { it.path }) {
            currentCoroutineContext().ensureActive()
            val key = KitManifest.cacheKey(e.size, e.mtimeMs)
            val sha = shaOf[e.path]
                ?: cache[e.path]?.takeIf { it.key == key }?.sha256
                // The hash its source vouched for when it was downloaded: a later copy is checked against that.
                ?: sources[e.path]?.takeIf { it.size == e.size }?.sha256
                ?: previous[e.path]?.takeIf { it.first == e.size }?.second
                ?: sha256Of(e.path)
            newCache[e.path] = KitManifest.CacheEntry(key, sha)
            (provenance[e.path] ?: sources[e.path])?.takeIf { it.size == e.size && it.sha256 == sha }?.let { newSources[e.path] = it }
            val type = if (e.path.startsWith("lang/")) "lang" else KitManifest.typeOf(e.path)
            val pm = if (type == "pmtiles") runCatching {
                storage.openRead(e.path).use { KitManifest.PmtilesFacts.parse(it.readNBytesCompat(127)) }
            }.getOrNull() else null
            val apk = if (type == "apk") runCatching { platform.apkFacts(storage, e.path, sha) }.getOrNull() else null
            facts += KitManifest.FileFacts(e.path, e.size, sha, pm, apk)
        }
        val generated = Instant.now().truncatedTo(ChronoUnit.SECONDS).toString()
        val result = KitManifest.build(facts, catalog, profile, platform.builderName, generated, label)
        try {
            storage.writeText(KitManifest.FILE_NAME, result.json)
            storage.writeText(KitManifest.HASH_CACHE, KitManifest.hashCacheJson(newCache))
            storage.writeText(SOURCES_FILE, provenanceJson(newSources))
        } catch (e: IOException) { throw KitStorageException(KitManifest.FILE_NAME, e) }
        warnings = result.warnings
        return result
    }

    private suspend fun sha256Of(path: String): String {
        val md = MessageDigest.getInstance("SHA-256")
        storage.openRead(path).use { input ->
            val buf = ByteArray(1024 * 1024)
            while (true) {
                currentCoroutineContext().ensureActive()
                val n = input.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().toHex()
    }

    /** SHA-256 of a file finished in this run (or seeded), so it is not hashed again. */
    fun knownSha(path: String): String? = shaOf[path]

    /** Tells the manifest writer the SHA-256 of a file copied into the kit from elsewhere (direct map download). */
    fun seedSha(path: String, sha256: String) { shaOf[path] = sha256 }

    /** Deletes the partial files of this plan (cancel). */
    fun deleteParts() {
        for (r in resolved.values) runCatching { storage.delete(r.path + ".part") }
    }

    companion object {
        /**
         * Where each downloaded file came from and what vouched for it (F37). Hidden, so neither manifest
         * writer lists it; the SHA-256 also goes into offark-manifest.json, which is what copies check.
         */
        const val SOURCES_FILE = ".offark-sources.json"
        /** A map zone already in the kit is kept until it is this many days older than the newest build. */
        const val MAP_REFRESH_DAYS = 30L
        /** Daily Protomaps builds tried, newest first, when the newest one fails. */
        const val PROTOMAPS_FALLBACK_BUILDS = 3

        private val provenanceJsonFmt = kotlinx.serialization.json.Json { ignoreUnknownKeys = true; prettyPrint = true }
        private val provenanceSer = kotlinx.serialization.builtins.MapSerializer(kotlinx.serialization.serializer<String>(), Provenance.serializer())

        fun parseProvenance(text: String?): Map<String, Provenance> =
            text?.let { runCatching { provenanceJsonFmt.decodeFromString(provenanceSer, it) }.getOrNull() } ?: emptyMap()

        fun provenanceJson(m: Map<String, Provenance>): String = provenanceJsonFmt.encodeToString(provenanceSer, m) + "\n"

        fun hostOf(url: String): String = url.substringAfter("://").substringBefore('/').substringBefore(':')

        val ACTIVE = setOf(KitFileStatus.PENDING, KitFileStatus.DOWNLOADING, KitFileStatus.VERIFYING, KitFileStatus.DONE, KitFileStatus.FAILED)
    }
}

internal fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

internal fun java.io.InputStream.readNBytesCompat(n: Int): ByteArray {
    val out = ByteArray(n)
    var k = 0
    while (k < n) { val r = read(out, k, n - k); if (r < 0) break; k += r }
    return if (k == n) out else out.copyOf(k)
}

/** Download rate over the last few seconds. */
class RateMeter(private val windowMs: Long = 5000) {
    private val times = ArrayDeque<Long>()
    private val bytes = ArrayDeque<Long>()
    @Synchronized fun add(n: Long) {
        val now = System.currentTimeMillis()
        times.addLast(now); bytes.addLast(n)
        while (times.isNotEmpty() && now - times.first() > windowMs) { times.removeFirst(); bytes.removeFirst() }
    }
    @Synchronized fun perSecond(): Long {
        val now = System.currentTimeMillis()
        while (times.isNotEmpty() && now - times.first() > windowMs) { times.removeFirst(); bytes.removeFirst() }
        if (times.isEmpty()) return 0
        val span = maxOf(1000L, now - times.first())
        return bytes.sum() * 1000 / span
    }
}

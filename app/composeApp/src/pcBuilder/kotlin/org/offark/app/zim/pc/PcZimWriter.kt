package org.offark.app.zim.pc

import com.github.luben.zstd.Zstd
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest
import kotlin.system.exitProcess

/**
 * ZIM writer for our own libraries (Biblioteca del campo), written from the public openZIM specification
 * (https://wiki.openzim.org/wiki/ZIM_file_format) like the reader: no libzim or other GPL code.
 *
 * Writes major 6, minor 1 (namespaces C content, M metadata, W well-known, X indexes): header, MIME list,
 * path pointer list, title pointer list, directory entries sorted by namespace and path, cluster pointer list,
 * clusters (text and scripts compressed with zstd in ~2 MB clusters; PDFs and pictures stored as they are,
 * since they are compressed already) and the MD5 of everything before it. Also X/listing/titleOrdered/v0 (every
 * entry by title) and v1 (front articles), and W/mainPage. Files are streamed: memory stays small whatever
 * the size of the documents.
 */
class PcZimWriter {
    class Entry(
        val path: String,
        val title: String,
        val mime: String,
        /** Bytes, or null when [file] holds them. */
        val bytes: ByteArray? = null,
        val file: File? = null,
        /** Listed in X/listing/titleOrdered/v1 (Kiwix's article list and random page). */
        val front: Boolean = false,
    ) {
        val size: Long get() = bytes?.size?.toLong() ?: file!!.length()
        fun read(): ByteArray = bytes ?: file!!.readBytes()
    }

    private class Item(
        val ns: Char, val path: String, val title: String,
        val mime: String? = null, val entry: Entry? = null, val data: ByteArray? = null,
        val redirect: Pair<Char, String>? = null, val front: Boolean = false,
    ) {
        var cluster = -1
        var blob = -1
        val sortTitle: String get() = title.ifEmpty { path }
    }

    private val entries = ArrayList<Entry>()
    private val metadata = LinkedHashMap<String, ByteArray>()
    var mainPath: String? = null

    fun add(e: Entry) { entries += e }
    fun meta(name: String, value: String) { metadata[name] = value.encodeToByteArray() }
    fun meta(name: String, value: ByteArray) { metadata[name] = value }

    /** Writes [out]; returns its MD5 (hex). [uuid] is 16 bytes. */
    fun write(out: File, uuid: ByteArray): String {
        require(uuid.size == 16)
        val items = ArrayList<Item>()
        val seen = HashSet<String>()
        for (e in entries) {
            require(seen.add(e.path)) { "repeated path: ${e.path}" }
            items += Item('C', e.path, e.title, e.mime, entry = e, front = e.front)
        }
        for ((k, v) in metadata) items += Item('M', k, "", if (k.startsWith("Illustration_")) "image/png" else "text/plain", data = v)
        val main = mainPath
        if (main != null) {
            require(main in seen) { "main page $main is not in the collection" }
            items += Item('W', "mainPage", "", redirect = 'C' to main)
        }
        val listingV0 = Item('X', "listing/titleOrdered/v0", "", "application/octet-stream+zimlisting", data = ByteArray(0))
        val listingV1 = Item('X', "listing/titleOrdered/v1", "", "application/octet-stream+zimlisting", data = ByteArray(0))
        items += listingV0; items += listingV1

        items.sortWith { a, b -> if (a.ns != b.ns) a.ns.code - b.ns.code else compare(a.path, b.path) }
        val indexOf = items.withIndex().associate { (i, it) -> (it.ns to it.path) to i }
        val byTitle = items.indices.sortedWith { x, y ->
            val a = items[x]; val b = items[y]
            if (a.ns != b.ns) a.ns.code - b.ns.code else compare(a.sortTitle, b.sortTitle).let { if (it != 0) it else x - y }
        }
        val front = byTitle.filter { items[it].ns == 'C' && items[it].front }
        val v0 = u32List(byTitle)
        val v1 = u32List(front)
        val withListings = items.map {
            when {
                it === listingV0 -> Item(it.ns, it.path, it.title, it.mime, data = v0)
                it === listingV1 -> Item(it.ns, it.path, it.title, it.mime, data = v1)
                else -> it
            }
        }

        // Clusters: compressible blobs together up to ~2 MB; stored ones together up to ~8 MB.
        class Plan(val compressed: Boolean) { val members = ArrayList<Int>(); var bytes = 0L }
        val plans = ArrayList<Plan>()
        var openZ: Plan? = null
        var openS: Plan? = null
        withListings.forEachIndexed { i, it ->
            if (it.redirect != null) return@forEachIndexed
            val size = it.entry?.size ?: it.data!!.size.toLong()
            val z = compressible(it.mime!!)
            var p = if (z) openZ else openS
            val limit = if (z) 2L shl 20 else 8L shl 20
            if (p == null || (p.members.isNotEmpty() && p.bytes + size > limit)) {
                p = Plan(z).also { n -> plans += n }
                if (z) openZ = p else openS = p
            }
            it.cluster = plans.indexOf(p)
            it.blob = p.members.size
            p.members += i
            p.bytes += size
        }
        // Keep cluster numbers in order of first use (clusters follow the entries).
        val mimes = withListings.mapNotNull { it.mime }.distinct()

        if (out.exists()) out.delete()
        RandomAccessFile(out, "rw").use { f ->
            fun u8(v: Int) = f.write(v and 0xFF)
            fun u16(v: Int) { u8(v); u8(v shr 8) }
            fun u32(v: Long) { for (k in 0 until 4) u8((v shr (8 * k)).toInt()) }
            fun u64(v: Long) { for (k in 0 until 8) u8((v shr (8 * k)).toInt()) }
            fun cstr(s: String) { f.write(s.encodeToByteArray()); u8(0) }

            f.write(ByteArray(80))
            val mimePos = f.filePointer
            mimes.forEach { cstr(it) }
            cstr("")
            val pathPtrPos = f.filePointer
            f.write(ByteArray(8 * withListings.size))
            val titlePtrPos = f.filePointer
            for (i in byTitle) u32(i.toLong())
            val direntPos = LongArray(withListings.size)
            withListings.forEachIndexed { i, it ->
                direntPos[i] = f.filePointer
                if (it.redirect != null) {
                    u16(0xFFFF); u8(0); u8(it.ns.code); u32(0)
                    u32(indexOf.getValue(it.redirect).toLong())
                } else {
                    u16(mimes.indexOf(it.mime!!)); u8(0); u8(it.ns.code); u32(0)
                    u32(it.cluster.toLong()); u32(it.blob.toLong())
                }
                cstr(it.path); cstr(it.title)
            }
            val clusterPtrPos = f.filePointer
            f.write(ByteArray(8 * plans.size))
            val clusterPos = LongArray(plans.size)
            plans.forEachIndexed { c, p ->
                clusterPos[c] = f.filePointer
                val datas = p.members.map { withListings[it] }
                val sizes = datas.map { it.entry?.size ?: it.data!!.size.toLong() }
                val total = 4L * (sizes.size + 1) + sizes.sum()
                require(total < 0xFFFFFFFFL) { "cluster too large" }
                if (p.compressed) {
                    val plain = java.io.ByteArrayOutputStream(total.toInt())
                    var off = 4L * (sizes.size + 1)
                    fun put32(v: Long) { for (k in 0 until 4) plain.write((v shr (8 * k)).toInt() and 0xFF) }
                    for (k in 0..sizes.size) { put32(off); if (k < sizes.size) off += sizes[k] }
                    datas.forEach { plain.write(it.entry?.read() ?: it.data!!) }
                    u8(5) // zstd
                    f.write(Zstd.compress(plain.toByteArray(), 19))
                } else {
                    u8(1) // no compression
                    var off = 4L * (sizes.size + 1)
                    for (k in 0..sizes.size) { u32(off); if (k < sizes.size) off += sizes[k] }
                    for (d in datas) {
                        val src = d.entry?.file
                        if (src != null) src.inputStream().use { s -> s.copyTo(object : java.io.OutputStream() {
                            override fun write(b: Int) = f.write(b)
                            override fun write(b: ByteArray, o: Int, l: Int) = f.write(b, o, l)
                        }, 1 shl 20) }
                        else f.write(d.entry?.bytes ?: d.data!!)
                    }
                }
            }
            val checksumPos = f.filePointer
            // Pointers and header.
            f.seek(pathPtrPos); direntPos.forEach { u64(it) }
            f.seek(clusterPtrPos); clusterPos.forEach { u64(it) }
            f.seek(0)
            u32(0x044D495AL); u16(6); u16(1)
            f.write(uuid)
            u32(withListings.size.toLong()); u32(plans.size.toLong())
            u64(pathPtrPos); u64(titlePtrPos); u64(clusterPtrPos); u64(mimePos)
            u32(main?.let { indexOf.getValue('C' to it).toLong() } ?: 0xFFFFFFFFL)
            u32(0xFFFFFFFFL) // layout page (unused)
            u64(checksumPos)
            // MD5 of everything before the checksum.
            val md5 = MessageDigest.getInstance("MD5")
            f.seek(0)
            val buf = ByteArray(1 shl 20)
            var left = checksumPos
            while (left > 0) {
                val n = f.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
                require(n > 0)
                md5.update(buf, 0, n); left -= n
            }
            val sum = md5.digest()
            f.seek(checksumPos); f.write(sum)
            f.setLength(checksumPos + 16)
            return sum.joinToString("") { "%02x".format(it) }
        }
    }

    companion object {
        /** Byte order of UTF-8, as libzim sorts paths and titles. */
        fun compare(a: String, b: String): Int {
            val x = a.encodeToByteArray(); val y = b.encodeToByteArray()
            for (i in 0 until minOf(x.size, y.size)) {
                val d = (x[i].toInt() and 0xFF) - (y[i].toInt() and 0xFF)
                if (d != 0) return d
            }
            return x.size - y.size
        }

        fun compressible(mime: String): Boolean = mime.startsWith("text/") || mime.contains("javascript") ||
            mime.contains("json") || mime.contains("xml") || mime.startsWith("application/octet-stream+zim")

        private fun u32List(ids: List<Int>): ByteArray {
            val b = ByteArray(4 * ids.size)
            ids.forEachIndexed { k, v -> for (j in 0 until 4) b[4 * k + j] = (v shr (8 * j)).toByte() }
            return b
        }
    }
}

/** Description of a collection to write (JSON, made by tools/campo). */
@Serializable
class ZimSpec(
    val out: String,
    /** 32 hex digits. */
    val uuid: String,
    val main: String,
    val metadata: Map<String, String>,
    /** Metadata read from files (Illustration_48x48@1 -> png). */
    val metadataFiles: Map<String, String> = emptyMap(),
    val entries: List<SpecEntry>,
)

@Serializable
class SpecEntry(val path: String, val title: String = "", val mime: String, val file: String, val front: Boolean = false)

/** ./gradlew :composeApp:zimWrite --args="spec.json" */
object PcZimWriterCli {
    @JvmStatic
    fun main(args: Array<String>) {
        if (args.size != 1) { System.err.println("uso: zimWrite <spec.json>"); exitProcess(2) }
        val specFile = File(args[0])
        val spec = Json { ignoreUnknownKeys = true }.decodeFromString(ZimSpec.serializer(), specFile.readText())
        val base = specFile.absoluteFile.parentFile
        fun resolve(p: String) = File(p).let { if (it.isAbsolute) it else File(base, p) }
        val w = PcZimWriter()
        spec.metadata.forEach { (k, v) -> w.meta(k, v) }
        spec.metadataFiles.forEach { (k, v) -> w.meta(k, resolve(v).readBytes()) }
        spec.entries.forEach { w.add(PcZimWriter.Entry(it.path, it.title, it.mime, file = resolve(it.file), front = it.front)) }
        w.mainPath = spec.main
        val uuid = ByteArray(16) { spec.uuid.substring(2 * it, 2 * it + 2).toInt(16).toByte() }
        val out = resolve(spec.out)
        val md5 = w.write(out, uuid)
        println("${out.path}  ${out.length()} bytes  md5 $md5  ${spec.entries.size} entries")
    }
}

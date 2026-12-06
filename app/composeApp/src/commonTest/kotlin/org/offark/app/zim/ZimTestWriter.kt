package org.offark.app.zim

/**
 * Minimal ZIM writer for the tests, written from the public openZIM specification
 * (https://wiki.openzim.org/wiki/ZIM_file_format). Produces small but valid files: header, MIME list,
 * path pointer list, optional legacy title pointer list, directory entries, cluster pointer list,
 * clusters (plain or "compressed" through [compress], 4- or 8-byte offsets), X/listing/titleOrdered/v1
 * and a (zeroed) checksum.
 */
class ZimTestWriter(private val major: Int = 6, private val minor: Int = 3) {
    private class Item(
        val ns: Char, val path: String, val title: String,
        val mime: String? = null, val data: ByteArray? = null, val cluster: Int = 0,
        val redirect: Pair<Char, String>? = null,
    )

    class Cluster(val compression: Int, val extended: Boolean = false)

    private val items = ArrayList<Item>()
    private val clusters = ArrayList<Cluster>()
    var main: Pair<Char, String>? = null
    var withListing = true
    var withLegacyTitles = false
    /** Web pages left out of the title listing (not "front articles"). */
    val notFront = HashSet<String>()

    fun cluster(compression: Int, extended: Boolean = false): Int { clusters += Cluster(compression, extended); return clusters.lastIndex }

    fun content(ns: Char, path: String, title: String, mime: String, data: ByteArray, cluster: Int = 0) {
        items += Item(ns, path, title, mime, data, cluster)
    }

    fun html(path: String, title: String, body: String, cluster: Int = 0) =
        content('C', path, title, "text/html", "<html><head><title>$title</title></head><body>$body</body></html>".encodeToByteArray(), cluster)

    fun meta(name: String, value: String) = content('M', name, "", "text/plain", value.encodeToByteArray(), 0)

    fun redirect(ns: Char, path: String, title: String, target: Pair<Char, String>) { items += Item(ns, path, title, redirect = target) }

    /** [compress] turns plain cluster data into the stored bytes for a compression id. */
    fun build(compress: (Int, ByteArray) -> ByteArray = { _, b -> b }): ByteArray {
        if (clusters.isEmpty()) cluster(ZimCompression.NONE)
        val listingCluster = if (withListing) cluster(ZimCompression.NONE) else -1
        val all = ArrayList(items)
        if (withListing) all += Item('X', "listing/titleOrdered/v1", "", "application/octet-stream+zimlisting", ByteArray(0), listingCluster)
        all.sortWith { a, b -> if (a.ns != b.ns) a.ns.code - b.ns.code else compareBytes(a.path.encodeToByteArray(), b.path.encodeToByteArray()) }
        val indexOf = all.withIndex().associate { (i, it) -> (it.ns to it.path) to i }
        val front = all.withIndex().filter { (_, it) -> it.ns == 'C' && (it.redirect != null || it.mime == "text/html") && it.path !in notFront }
            .sortedWith { a, b -> compareBytes(a.value.title.ifEmpty { a.value.path }.encodeToByteArray(), b.value.title.ifEmpty { b.value.path }.encodeToByteArray()) }
            .map { it.index }
        val listingData = ByteBuf().apply { front.forEach { u32(it.toLong()) } }.bytes()
        val finalItems = all.map { if (it.ns == 'X' && it.path == "listing/titleOrdered/v1") Item(it.ns, it.path, it.title, it.mime, listingData, it.cluster) else it }

        val mimes = finalItems.mapNotNull { it.mime }.distinct()
        // Blobs per cluster.
        val blobs = clusters.indices.associateWith { ArrayList<ByteArray>() }
        val blobIndex = HashMap<Int, Int>()
        finalItems.forEachIndexed { i, it -> if (it.data != null) { val l = blobs.getValue(it.cluster); blobIndex[i] = l.size; l += it.data } }

        val out = ByteBuf()
        out.zeros(80)
        val mimePos = out.size
        mimes.forEach { out.cstr(it) }
        out.cstr("")
        val pathPtrPos = out.size
        out.zeros(8 * finalItems.size)
        val titlePtrPos = if (withLegacyTitles) out.size.also { out.zeros(4 * finalItems.size) } else -1
        val direntPos = LongArray(finalItems.size)
        finalItems.forEachIndexed { i, it ->
            direntPos[i] = out.size.toLong()
            if (it.redirect != null) {
                out.u16(0xFFFF); out.u8(0); out.u8(it.ns.code); out.u32(0)
                out.u32(indexOf.getValue(it.redirect).toLong())
            } else {
                out.u16(mimes.indexOf(it.mime!!)); out.u8(0); out.u8(it.ns.code); out.u32(0)
                out.u32(it.cluster.toLong()); out.u32(blobIndex.getValue(i).toLong())
            }
            out.cstr(it.path); out.cstr(it.title)
        }
        direntPos.forEachIndexed { i, p -> out.putU64(pathPtrPos + 8 * i, p) }
        if (withLegacyTitles) {
            val order = finalItems.indices.sortedWith { a, b ->
                val x = finalItems[a]; val y = finalItems[b]
                if (x.ns != y.ns) x.ns.code - y.ns.code
                else compareBytes(x.title.ifEmpty { x.path }.encodeToByteArray(), y.title.ifEmpty { y.path }.encodeToByteArray())
            }
            order.forEachIndexed { k, idx -> out.putU32(titlePtrPos + 4 * k, idx.toLong()) }
        }
        val clusterPtrPos = out.size
        out.zeros(8 * clusters.size)
        clusters.forEachIndexed { c, cl ->
            out.putU64(clusterPtrPos + 8 * c, out.size.toLong())
            val list = blobs.getValue(c)
            val w = if (cl.extended) 8 else 4
            val plain = ByteBuf()
            var off = (w * (list.size + 1)).toLong()
            for (k in 0..list.size) {
                if (w == 8) plain.u64(off) else plain.u32(off)
                if (k < list.size) off += list[k].size
            }
            list.forEach { plain.raw(it) }
            out.u8(cl.compression or (if (cl.extended) 0x10 else 0))
            val p = plain.bytes()
            out.raw(if (cl.compression == ZimCompression.NONE || cl.compression == ZimCompression.DEFAULT) p else compress(cl.compression, p))
        }
        val checksumPos = out.size
        out.zeros(16)
        // Header
        out.putU32(0, ZimFile.MAGIC)
        out.putU16(4, major); out.putU16(6, minor)
        for (k in 0 until 16) out.putU8(8 + k, 0x10 + k)
        out.putU32(24, finalItems.size.toLong()); out.putU32(28, clusters.size.toLong())
        out.putU64(32, pathPtrPos.toLong()); out.putU64(40, titlePtrPos.toLong())
        out.putU64(48, clusterPtrPos.toLong()); out.putU64(56, mimePos.toLong())
        out.putU32(64, main?.let { indexOf.getValue(it).toLong() } ?: 0xFFFFFFFFL)
        out.putU32(68, 0xFFFFFFFFL)
        out.putU64(72, checksumPos.toLong())
        return out.bytes()
    }
}

/** Little-endian byte buffer. */
class ByteBuf {
    private var b = ByteArray(256)
    var size = 0; private set
    private fun ensure(n: Int) { if (size + n > b.size) b = b.copyOf(maxOf(b.size * 2, size + n)) }
    fun u8(v: Int) { ensure(1); b[size++] = v.toByte() }
    fun u16(v: Int) { u8(v); u8(v shr 8) }
    fun u32(v: Long) { for (k in 0 until 4) u8((v shr (8 * k)).toInt()) }
    fun u64(v: Long) { for (k in 0 until 8) u8((v shr (8 * k)).toInt()) }
    fun raw(x: ByteArray) { ensure(x.size); x.copyInto(b, size); size += x.size }
    fun zeros(n: Int) { ensure(n); size += n }
    fun cstr(s: String) { raw(s.encodeToByteArray()); u8(0) }
    fun putU8(at: Int, v: Int) { b[at] = v.toByte() }
    fun putU16(at: Int, v: Int) { putU8(at, v); putU8(at + 1, v shr 8) }
    fun putU32(at: Int, v: Long) { for (k in 0 until 4) putU8(at + k, (v shr (8 * k)).toInt()) }
    fun putU64(at: Int, v: Long) { for (k in 0 until 8) putU8(at + k, (v shr (8 * k)).toInt()) }
    fun bytes(): ByteArray = b.copyOf(size)
}

/** In-memory source. */
class BytesZimSource(private val data: ByteArray) : ZimSource {
    override val size: Long get() = data.size.toLong()
    override fun readAt(pos: Long, buf: ByteArray, off: Int, len: Int): Int {
        if (pos >= data.size) return -1
        val n = minOf(len.toLong(), data.size - pos).toInt()
        data.copyInto(buf, off, pos.toInt(), pos.toInt() + n)
        return n
    }
}

/** "Compression" 5 stored as is: exercises the decoded-cluster path without a real zstd decoder. */
val IdentityCodecs = ZimCodecs { c, input -> if (c == ZimCompression.ZSTD) input else null }

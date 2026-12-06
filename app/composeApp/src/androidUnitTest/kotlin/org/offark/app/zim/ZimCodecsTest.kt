package org.offark.app.zim

import com.github.luben.zstd.Zstd
import org.tukaani.xz.LZMA2Options
import org.tukaani.xz.XZOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.zip.DeflaterOutputStream
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** The Android decoders (zstd-jni, xz-java, zlib) and the FileChannel source, on files written from the spec. */
class ZimCodecsTest {
    private fun compress(c: Int, b: ByteArray): ByteArray = when (c) {
        ZimCompression.ZSTD -> Zstd.compress(b, 19)
        ZimCompression.XZ -> ByteArrayOutputStream().also { o -> XZOutputStream(o, LZMA2Options()).use { it.write(b) } }.toByteArray()
        ZimCompression.ZLIB -> ByteArrayOutputStream().also { o -> DeflaterOutputStream(o).use { it.write(b) } }.toByteArray()
        else -> b
    }

    @Test
    fun zstdXzAndZlibClustersFromAFile() {
        val w = ZimTestWriter()
        val text = (1..2000).joinToString(" ") { "palabra$it" }.encodeToByteArray()
        val big = ByteArray(3_000_000) { (it % 251).toByte() }
        val zstd = w.cluster(ZimCompression.ZSTD)
        val zstdWide = w.cluster(ZimCompression.ZSTD, extended = true)
        val xz = w.cluster(ZimCompression.XZ)
        val zlib = w.cluster(ZimCompression.ZLIB)
        w.content('C', "a", "A", "text/plain", text, zstd)
        w.content('C', "b", "B", "text/plain", "bee".encodeToByteArray(), zstd)
        w.content('C', "big", "Big", "application/octet-stream", big, zstdWide)
        w.content('C', "c", "C", "text/plain", "ce".encodeToByteArray(), xz)
        w.content('C', "d", "D", "text/plain", text, xz)
        w.content('C', "e", "E", "text/plain", text, zlib)
        val bytes = w.build(::compress)
        val f = File(Files.createTempDirectory("zim").toFile(), "t.zim")
        f.writeBytes(bytes)
        val z = ZimFile.open(ChannelZimSource.of(f), AndroidZimCodecs)
        try {
            assertContentEquals(text, z.content(z.find('C', "a")!!))
            assertEquals("bee", z.content(z.find('C', "b")!!).decodeToString())
            assertContentEquals(big, z.content(z.find('C', "big")!!))
            assertEquals("ce", z.content(z.find('C', "c")!!).decodeToString())
            assertContentEquals(text, z.content(z.find('C', "d")!!))
            assertContentEquals(text, z.content(z.find('C', "e")!!))
        } finally {
            z.close()
            f.parentFile.deleteRecursively()
        }
    }

    @Test
    fun damagedZstdClusterFailsCleanly() {
        val w = ZimTestWriter()
        val c = w.cluster(ZimCompression.ZSTD)
        w.content('C', "a", "A", "text/plain", ByteArray(50_000) { 1 }, c)
        val bytes = w.build(::compress)
        // Damage the compressed bytes (after the cluster information byte).
        val z0 = ZimFile.open(BytesZimSource(bytes), AndroidZimCodecs)
        val clusterPos = run { val p = z0.header.clusterPtrPos.toInt(); (0 until 8).sumOf { (bytes[p + it].toLong() and 0xFF) shl (8 * it) }.toInt() }
        for (k in 8 until 20) bytes[clusterPos + k] = 0x55
        val z = ZimFile.open(BytesZimSource(bytes), AndroidZimCodecs)
        assertFailsWith<Exception> { z.content(z.find('C', "a")!!) }
    }
}

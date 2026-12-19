package org.offark.app.qrfile

import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import org.offark.app.messages.QrCode
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * F73 end to end without a phone: our codes, drawn as a 1280x720 camera would see a screen (small, a little
 * turned, blurred, with noise and uneven light), read by ZXing the way QrCamera does, gathered by the Collector.
 */
class QrFileCameraTest {
    private val reader = QRCodeReader()
    private val hints = mapOf(DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE))

    private fun camera(text: String, codePx: Int, angle: Double, seed: Int): ByteArray {
        val qr = QrCode.encode(text, QrCode.Ecc.L, maxVersion = 20)!!
        val w = 1280; val h = 720
        val quiet = 3
        val n = qr.size + 2 * quiet
        val r = Random(seed)
        val cx = w / 2.0; val cy = h / 2.0
        val ca = cos(angle); val sa = sin(angle)
        val raw = DoubleArray(w * h) { i ->
            val x = i % w - cx; val y = i / w - cy
            // back into the code's square
            val u = (x * ca + y * sa) / codePx * n + n / 2.0
            val v = (-x * sa + y * ca) / codePx * n + n / 2.0
            val mx = u.toInt() - quiet; val my = v.toInt() - quiet
            val inside = u >= 0 && v >= 0 && u < n && v < n
            val dark = inside && mx in 0 until qr.size && my in 0 until qr.size && qr[mx, my]
            val light = 200.0 - 70.0 * (i % w) / w // a lamp on one side
            if (!inside) 60.0 else if (dark) 35.0 else light
        }
        // blur (a 3x3 box: focus not perfect) and noise
        return ByteArray(w * h) { i ->
            val x = i % w; val y = i / w
            var s = 0.0; var c = 0
            for (dy in -1..1) for (dx in -1..1) {
                val xx = x + dx; val yy = y + dy
                if (xx in 0 until w && yy in 0 until h) { s += raw[yy * w + xx]; c++ }
            }
            (s / c + r.nextDouble(-12.0, 12.0)).toInt().coerceIn(0, 255).toByte()
        }
    }

    private fun read(luma: ByteArray): String? = try {
        reader.decode(BinaryBitmap(HybridBinarizer(PlanarYUVLuminanceSource(luma, 1280, 720, 0, 0, 1280, 720, false))), hints).text
    } catch (_: ReaderException) { null } finally { reader.reset() }

    @Test fun aSmallFileGoesAcross() {
        val file = Random(11).nextBytes(3_000)
        val frames = QrFile.frames("contacto.vcf", file)
        val c = QrFile.Collector()
        var got: QrFile.Received? = null
        var misses = 0
        // two turns of the loop, the code 420-520 px tall in the picture, turned up to ±8°
        for (turn in 0 until 2) for ((i, f) in frames.withIndex()) {
            val px = 420 + (i * 37 + turn * 13) % 100
            val angle = ((i * 7 + turn * 3) % 17 - 8) * Math.PI / 180
            val text = read(camera(f, px, angle, i + turn * 100))
            if (text == null) misses++ else got = c.add(text) ?: got
            if (got != null) break
        }
        assertNotNull(got, "read ${c.got} of ${frames.size}, $misses missed")
        assertEquals("contacto.vcf", got.name)
        assertContentEquals(file, got.bytes)
        assertTrue(misses <= frames.size / 3, "too many missed: $misses")
    }
}

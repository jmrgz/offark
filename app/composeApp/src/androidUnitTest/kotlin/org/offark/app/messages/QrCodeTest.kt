package org.offark.app.messages

import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.BitMatrix
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.google.zxing.qrcode.decoder.Decoder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** Our QR encoder, decoded by ZXing (independent implementation with its own tables). */
class QrCodeTest {
    private fun matrix(q: QrCode) = BitMatrix(q.size).apply {
        for (y in 0 until q.size) for (x in 0 until q.size) if (q[x, y]) set(x, y)
    }

    @Test
    fun everyVersionAndLevelDecodes() {
        for (ecc in QrCode.Ecc.entries) for (v in 1..40) {
            val cap = QrCode.byteCapacity(v, ecc)
            // fill to capacity so this exact version is used
            val text = buildString { var i = 0; while (length < cap) append("lxm://ABCxyz-_09"[i++ % 16]) }
            val q = QrCode.encode(text, ecc)
            assertNotNull(q)
            assertEquals(v, q.version, "version for $ecc $cap")
            val decoded = Decoder().decode(matrix(q)).text
            assertEquals(text, decoded, "v$v $ecc")
        }
    }

    @Test
    fun capacityMatchesStandard() {
        assertEquals(2953, QrCode.byteCapacity(40, QrCode.Ecc.L))
        assertEquals(2331, QrCode.byteCapacity(40, QrCode.Ecc.M))
        assertEquals(17, QrCode.byteCapacity(1, QrCode.Ecc.L))
        assertNull(QrCode.encode(ByteArray(2954), QrCode.Ecc.L))
    }

    @Test
    fun utf8AndFullImagePipeline() {
        val text = "lxma://7198ed0442b9e1749d23e2eaeec7e2b8:ñ✓"
        val q = QrCode.encode(text, QrCode.Ecc.M)!!
        val scale = 6
        val quiet = 4
        val w = (q.size + 2 * quiet) * scale
        val px = IntArray(w * w) { i ->
            val x = i % w / scale - quiet
            val y = i / w / scale - quiet
            if (x in 0 until q.size && y in 0 until q.size && q[x, y]) 0xFF000000.toInt() else -1
        }
        val result = QRCodeReader().decode(
            BinaryBitmap(HybridBinarizer(RGBLuminanceSource(w, w, px))),
            mapOf(DecodeHintType.CHARACTER_SET to "UTF-8"),
        )
        assertEquals(text, result.text)
    }
}

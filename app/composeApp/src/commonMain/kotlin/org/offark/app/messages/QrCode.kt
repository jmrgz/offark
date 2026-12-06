package org.offark.app.messages

/**
 * QR Code generator (ISO/IEC 18004), byte mode only, versions 1-40, automatic mask. Written for
 * OffArk so the same code renders QR codes on Android and in the browser preview; decoding (photos)
 * uses ZXing on Android. Checked against the ZXing decoder for every version (QrCodeTest).
 */
class QrCode private constructor(val version: Int, val ecc: Ecc, private val modules: Array<BooleanArray>) {
    val size: Int get() = modules.size
    operator fun get(x: Int, y: Int): Boolean = modules[y][x]

    enum class Ecc(val formatBits: Int, val ordinalIndex: Int) { L(1, 0), M(0, 1), Q(3, 2), H(2, 3) }

    companion object {
        /** Smallest version that fits [data] at [ecc] (up to [maxVersion]), or null if it does not fit. */
        fun encode(data: ByteArray, ecc: Ecc = Ecc.M, maxVersion: Int = 40): QrCode? {
            for (v in 1..maxVersion) {
                if (data.size <= byteCapacity(v, ecc)) return build(v, ecc, data)
            }
            return null
        }

        fun encode(text: String, ecc: Ecc = Ecc.M, maxVersion: Int = 40) = encode(text.encodeToByteArray(), ecc, maxVersion)

        /** Bytes that fit in byte mode. */
        fun byteCapacity(version: Int, ecc: Ecc): Int {
            val countBits = if (version < 10) 8 else 16
            return (dataCodewords(version, ecc) * 8 - 4 - countBits) / 8
        }

        // Error-correction codewords per block and number of blocks, by ECC level (L, M, Q, H) and version.
        private val EC_PER_BLOCK = arrayOf(
            intArrayOf(-1, 7, 10, 15, 20, 26, 18, 20, 24, 30, 18, 20, 24, 26, 30, 22, 24, 28, 30, 28, 28, 28, 28, 30, 30, 26, 28, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30),
            intArrayOf(-1, 10, 16, 26, 18, 24, 16, 18, 22, 22, 26, 30, 22, 22, 24, 24, 28, 28, 26, 26, 26, 26, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28),
            intArrayOf(-1, 13, 22, 18, 26, 18, 24, 18, 22, 20, 24, 28, 26, 24, 20, 30, 24, 28, 28, 26, 30, 28, 30, 30, 30, 30, 28, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30),
            intArrayOf(-1, 17, 28, 22, 16, 22, 28, 26, 26, 24, 28, 24, 28, 22, 24, 24, 30, 28, 28, 26, 28, 30, 24, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30),
        )
        private val NUM_BLOCKS = arrayOf(
            intArrayOf(-1, 1, 1, 1, 1, 1, 2, 2, 2, 2, 4, 4, 4, 4, 4, 6, 6, 6, 6, 7, 8, 8, 9, 9, 10, 12, 12, 12, 13, 14, 15, 16, 17, 18, 19, 19, 20, 21, 22, 24, 25),
            intArrayOf(-1, 1, 1, 1, 2, 2, 4, 4, 4, 5, 5, 5, 8, 9, 9, 10, 10, 11, 13, 14, 16, 17, 17, 18, 20, 21, 23, 25, 26, 28, 29, 31, 33, 35, 37, 38, 40, 43, 45, 47, 49),
            intArrayOf(-1, 1, 1, 2, 2, 4, 4, 6, 6, 8, 8, 8, 10, 12, 16, 12, 17, 16, 18, 21, 20, 23, 23, 25, 27, 29, 34, 34, 35, 38, 40, 43, 45, 48, 51, 53, 56, 59, 62, 65, 68),
            intArrayOf(-1, 1, 1, 2, 4, 4, 4, 5, 6, 8, 8, 11, 11, 16, 16, 18, 16, 19, 21, 25, 25, 25, 34, 30, 32, 35, 37, 40, 42, 45, 48, 51, 54, 57, 60, 63, 66, 70, 74, 77, 81),
        )

        private fun rawDataModules(ver: Int): Int {
            var r = (16 * ver + 128) * ver + 64
            if (ver >= 2) {
                val numAlign = ver / 7 + 2
                r -= (25 * numAlign - 10) * numAlign - 55
                if (ver >= 7) r -= 36
            }
            return r
        }

        private fun dataCodewords(ver: Int, ecc: Ecc): Int =
            rawDataModules(ver) / 8 - EC_PER_BLOCK[ecc.ordinalIndex][ver] * NUM_BLOCKS[ecc.ordinalIndex][ver]

        private fun build(ver: Int, ecc: Ecc, data: ByteArray): QrCode {
            // Bit stream: mode 0100 (byte), count, data, terminator, padding.
            val capacityBits = dataCodewords(ver, ecc) * 8
            val bits = BitBuffer()
            bits.append(4, 4)
            bits.append(data.size, if (ver < 10) 8 else 16)
            for (b in data) bits.append(b.toInt() and 0xff, 8)
            bits.append(0, minOf(4, capacityBits - bits.length))
            bits.append(0, (8 - bits.length % 8) % 8)
            var pad = 0xEC
            while (bits.length < capacityBits) { bits.append(pad, 8); pad = pad xor (0xEC xor 0x11) }
            val codewords = bits.toBytes()

            val q = Builder(ver)
            q.drawFunctionPatterns()
            q.drawCodewords(addEcAndInterleave(codewords, ver, ecc))
            var best = 0
            var bestPenalty = Int.MAX_VALUE
            for (mask in 0 until 8) {
                q.applyMask(mask)
                q.drawFormatBits(ecc, mask)
                val p = q.penalty()
                if (p < bestPenalty) { best = mask; bestPenalty = p }
                q.applyMask(mask) // undo (XOR)
            }
            q.applyMask(best)
            q.drawFormatBits(ecc, best)
            return QrCode(ver, ecc, q.modules)
        }

        private fun addEcAndInterleave(data: ByteArray, ver: Int, ecc: Ecc): ByteArray {
            val numBlocks = NUM_BLOCKS[ecc.ordinalIndex][ver]
            val ecLen = EC_PER_BLOCK[ecc.ordinalIndex][ver]
            val rawCodewords = rawDataModules(ver) / 8
            val numShort = numBlocks - rawCodewords % numBlocks
            val shortLen = rawCodewords / numBlocks
            val divisor = rsDivisor(ecLen)
            val blocks = ArrayList<ByteArray>()
            var k = 0
            for (i in 0 until numBlocks) {
                val dataLen = shortLen - ecLen + (if (i < numShort) 0 else 1)
                val dat = data.copyOfRange(k, k + dataLen)
                k += dataLen
                val ec = rsRemainder(dat, divisor)
                // Short blocks get a placeholder byte so all blocks have equal length while interleaving.
                val block = ByteArray(shortLen + 1)
                if (i < numShort) {
                    dat.copyInto(block, 0); ec.copyInto(block, dataLen + 1)
                } else {
                    dat.copyInto(block, 0); ec.copyInto(block, dataLen)
                }
                blocks += block
            }
            val out = ByteArray(rawCodewords)
            var n = 0
            for (i in 0..shortLen) {
                for ((j, b) in blocks.withIndex()) {
                    if (i != shortLen - ecLen || j >= numShort) out[n++] = b[i]
                }
            }
            check(n == rawCodewords)
            return out
        }

        private fun gfMul(x: Int, y: Int): Int {
            var z = 0
            for (i in 7 downTo 0) {
                z = (z shl 1) xor ((z ushr 7) * 0x11D)
                z = z xor (((y ushr i) and 1) * x)
            }
            return z and 0xff
        }

        private fun rsDivisor(degree: Int): IntArray {
            val result = IntArray(degree)
            result[degree - 1] = 1
            var root = 1
            for (i in 0 until degree) {
                for (j in 0 until degree) {
                    result[j] = gfMul(result[j], root)
                    if (j + 1 < degree) result[j] = result[j] xor result[j + 1]
                }
                root = gfMul(root, 0x02)
            }
            return result
        }

        private fun rsRemainder(data: ByteArray, divisor: IntArray): ByteArray {
            val result = IntArray(divisor.size)
            for (b in data) {
                val factor = (b.toInt() and 0xff) xor result[0]
                for (i in 0 until result.size - 1) result[i] = result[i + 1]
                result[result.size - 1] = 0
                for (i in result.indices) result[i] = result[i] xor gfMul(divisor[i], factor)
            }
            return ByteArray(result.size) { result[it].toByte() }
        }
    }

    private class BitBuffer {
        private val bits = ArrayList<Boolean>()
        val length get() = bits.size
        fun append(value: Int, count: Int) { for (i in count - 1 downTo 0) bits += ((value ushr i) and 1) != 0 }
        fun toBytes(): ByteArray {
            val out = ByteArray(bits.size / 8)
            for (i in bits.indices) if (bits[i]) out[i / 8] = (out[i / 8].toInt() or (0x80 ushr (i % 8))).toByte()
            return out
        }
    }

    private class Builder(val ver: Int) {
        val size = ver * 4 + 17
        val modules = Array(size) { BooleanArray(size) }
        val isFunction = Array(size) { BooleanArray(size) }

        fun set(x: Int, y: Int, dark: Boolean) { modules[y][x] = dark; isFunction[y][x] = true }

        fun drawFunctionPatterns() {
            for (i in 0 until size) { set(6, i, i % 2 == 0); set(i, 6, i % 2 == 0) }
            finder(3, 3); finder(size - 4, 3); finder(3, size - 4)
            val pos = alignmentPositions()
            val n = pos.size
            for (i in 0 until n) for (j in 0 until n) {
                if ((i == 0 && j == 0) || (i == 0 && j == n - 1) || (i == n - 1 && j == 0)) continue
                for (dy in -2..2) for (dx in -2..2) set(pos[i] + dx, pos[j] + dy, maxOf(kotlin.math.abs(dx), kotlin.math.abs(dy)) != 1)
            }
            drawFormatBits(Ecc.L, 0) // reserve; redrawn with the real values
            if (ver >= 7) {
                var rem = ver
                repeat(12) { rem = (rem shl 1) xor ((rem ushr 11) * 0x1F25) }
                val bits = (ver shl 12) or rem
                for (i in 0 until 18) {
                    val bit = ((bits ushr i) and 1) != 0
                    val a = size - 11 + i % 3
                    val b = i / 3
                    set(a, b, bit); set(b, a, bit)
                }
            }
        }

        private fun finder(cx: Int, cy: Int) {
            for (dy in -4..4) for (dx in -4..4) {
                val d = maxOf(kotlin.math.abs(dx), kotlin.math.abs(dy))
                val x = cx + dx; val y = cy + dy
                if (x in 0 until size && y in 0 until size) set(x, y, d != 2 && d != 4)
            }
        }

        private fun alignmentPositions(): IntArray {
            if (ver == 1) return IntArray(0)
            val numAlign = ver / 7 + 2
            val step = if (ver == 32) 26 else (ver * 4 + numAlign * 2 + 1) / (numAlign * 2 - 2) * 2
            val result = IntArray(numAlign)
            result[0] = 6
            var pos = size - 7
            for (i in numAlign - 1 downTo 1) { result[i] = pos; pos -= step }
            return result
        }

        fun drawFormatBits(ecc: Ecc, mask: Int) {
            val data = (ecc.formatBits shl 3) or mask
            var rem = data
            repeat(10) { rem = (rem shl 1) xor ((rem ushr 9) * 0x537) }
            val bits = ((data shl 10) or rem) xor 0x5412
            fun bit(i: Int) = ((bits ushr i) and 1) != 0
            for (i in 0..5) set(8, i, bit(i))
            set(8, 7, bit(6)); set(8, 8, bit(7)); set(7, 8, bit(8))
            for (i in 9 until 15) set(14 - i, 8, bit(i))
            for (i in 0 until 8) set(size - 1 - i, 8, bit(i))
            for (i in 8 until 15) set(8, size - 15 + i, bit(i))
            set(8, size - 8, true)
        }

        fun drawCodewords(data: ByteArray) {
            var i = 0
            var right = size - 1
            while (right >= 1) {
                if (right == 6) right = 5
                for (vert in 0 until size) {
                    for (j in 0..1) {
                        val x = right - j
                        val upward = ((right + 1) and 2) == 0
                        val y = if (upward) size - 1 - vert else vert
                        if (!isFunction[y][x] && i < data.size * 8) {
                            modules[y][x] = ((data[i ushr 3].toInt() ushr (7 - (i and 7))) and 1) != 0
                            i++
                        }
                    }
                }
                right -= 2
            }
        }

        fun applyMask(mask: Int) {
            for (y in 0 until size) for (x in 0 until size) {
                if (isFunction[y][x]) continue
                val invert = when (mask) {
                    0 -> (x + y) % 2 == 0
                    1 -> y % 2 == 0
                    2 -> x % 3 == 0
                    3 -> (x + y) % 3 == 0
                    4 -> (x / 3 + y / 2) % 2 == 0
                    5 -> x * y % 2 + x * y % 3 == 0
                    6 -> (x * y % 2 + x * y % 3) % 2 == 0
                    else -> ((x + y) % 2 + x * y % 3) % 2 == 0
                }
                if (invert) modules[y][x] = !modules[y][x]
            }
        }

        /** Penalty rules N1-N4 of the standard (used only to choose the mask). */
        fun penalty(): Int {
            var p = 0
            fun line(get: (Int) -> Boolean) {
                var run = 1
                for (i in 1 until size) {
                    if (get(i) == get(i - 1)) { run++; if (run == 5) p += 3 else if (run > 5) p++ }
                    else run = 1
                }
                // 1:1:3:1:1 finder-like pattern with 4 light modules on one side
                for (i in 0..size - 7) {
                    if (get(i) && !get(i + 1) && get(i + 2) && get(i + 3) && get(i + 4) && !get(i + 5) && get(i + 6)) {
                        val before = (1..4).all { i - it < 0 || !get(i - it) }
                        val after = (1..4).all { i + 6 + it >= size || !get(i + 6 + it) }
                        if (before || after) p += 40
                    }
                }
            }
            for (y in 0 until size) line { modules[y][it] }
            for (x in 0 until size) line { modules[it][x] }
            var dark = 0
            for (y in 0 until size) for (x in 0 until size) {
                if (modules[y][x]) dark++
                if (x < size - 1 && y < size - 1) {
                    val c = modules[y][x]
                    if (c == modules[y][x + 1] && c == modules[y + 1][x] && c == modules[y + 1][x + 1]) p += 3
                }
            }
            val total = size * size
            val k = (kotlin.math.abs(dark * 20 - total * 10) + total - 1) / total - 1
            p += maxOf(0, k) * 10
            return p
        }
    }
}

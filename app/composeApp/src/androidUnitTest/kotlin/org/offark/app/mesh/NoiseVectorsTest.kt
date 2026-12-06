package org.offark.app.mesh

import org.offark.app.messages.hexToBytes
import org.offark.app.messages.toHex
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * Noise_NN_25519_ChaChaPoly_SHA256 against the public test vectors:
 *  - cacophony (Haskell, vectors/cacophony.txt), which also gives the handshake hash;
 *  - snow (Rust, tests/vectors/snow.txt).
 * Messages 0-1 are the handshake; after that they alternate initiator -> responder -> initiator...
 */
class NoiseVectorsTest {
    private fun h(s: String) = hexToBytes(s)!!

    private class Msg(val payload: String, val ciphertext: String)
    private class Vector(val prologue: String, val initEph: String, val respEph: String, val handshakeHash: String?, val messages: List<Msg>)

    private val cacophony = Vector(
        prologue = "4a6f686e2047616c74",
        initEph = "893e28b9dc6ca8d611ab664754b8ceb7bac5117349a4439a6b0569da977c464a",
        respEph = "bbdb4cdbd309f1a1f2e1456967fe288cadd6f712d65dc7b7793d5e63da6b375b",
        handshakeHash = "9223fec1b892ec9d0dc2fb3bbeb261f170d1ea679f9c44ccf34aa131b4f5d97e",
        messages = listOf(
            Msg("4c756477696720766f6e204d69736573", "ca35def5ae56cec33dc2036731ab14896bc4c75dbb07a61f879f8e3afa4c79444c756477696720766f6e204d69736573"),
            Msg("4d757272617920526f746862617264", "95ebc60d2b1fa672c1f46a8aa265ef51bfe38e7ccb39ec5be34069f144808843a0ff96bdf86b579ef7dbf94e812a7470b903c20a85a87e3a1fe863264ae547"),
            Msg("462e20412e20486179656b", "eb1a3e3d80c1792b1bb9cb0e1382f8d8322bfb1ca7c4c8517bb686"),
            Msg("4361726c204d656e676572", "c781b198d2a974eb1da2c7d518c000cf6396de87ca540963c03713"),
            Msg("4a65616e2d426170746973746520536179", "c77048eb6919fdfe8fe45842bfc5b8d1ff50d1e20c717453ccdfe6176d805b996d"),
            Msg("457567656e2042f6686d20766f6e2042617765726b", "61834d7069dcfb7a1adf8d5ac910f83fa04c73a67789895c6f5f995c5db2ce88e49b124178"),
        ),
    )

    private val snow = Vector(
        prologue = "5468657265206973206e6f20726967687420616e642077726f6e672e2054686572652773206f6e6c792066756e20616e6420626f72696e672e",
        initEph = "ba743ce40b65ad7ec0700dc2e57de4791022a8f42cd46517c6689c5c812b3b36",
        respEph = "d5cb9c3d9df2b6263f292f59099680ab2b523cf02b43a4c534b1fa94f9a80ed8",
        handshakeHash = null,
        messages = listOf(
            Msg("d369dc8436b80ad2936b4179ef262a0d174c06e3d452de5f22a7ca0326baaac7",
                "479a148ee78e18278f7716338574086a12bf8d90cc54c6c88ae6a4275dbd1478d369dc8436b80ad2936b4179ef262a0d174c06e3d452de5f22a7ca0326baaac7"),
            Msg("87f4ce9acdcfe73e88f0d2b7e8b6009f07c5a42b3412909c1b7ce407a763ebd1",
                "5f1bc611a449717c2fc7c33a0f3976beae914c336d2a761c2f6e1ee2ab721f7c166608582f25b34bf5ebe478049971b64e5982d8b546b1cfa58fae828b7c8137562fdec5808f41fadeeee43013019277"),
            Msg("bdc326451b8af9b6b82a2054643878d9eeaea4845c6b1e9ba616b2723c2ef272",
                "15f337bd32ddb96a17765a9499a4eb24b757d59c78d5366fdd56a2eab7eed11a0b6d4ed2947c0bf83d9d625ab90ee60b"),
            Msg("a783aa12cefa403d1dff9d6ac924f860a15d1ba21c2c4976f8fa88d76e590fef",
                "6b676682c308c230a602d1997ff9e94b815dbc497346a4144fc4290021a2dbfcbee618798a8eb5042562a637927d4e98"),
        ),
    )

    private fun run(v: Vector) {
        val i = NoiseNN(initiator = true, prologue = h(v.prologue), ephemeralPrivate = h(v.initEph))
        val r = NoiseNN(initiator = false, prologue = h(v.prologue), ephemeralPrivate = h(v.respEph))
        val m0 = i.writeMessage(h(v.messages[0].payload))
        assertEquals(v.messages[0].ciphertext, m0.toHex())
        assertContentEquals(h(v.messages[0].payload), r.readMessage(m0))
        val m1 = r.writeMessage(h(v.messages[1].payload))
        assertEquals(v.messages[1].ciphertext, m1.toHex())
        assertContentEquals(h(v.messages[1].payload), i.readMessage(m1))
        assertTrue(i.isComplete && r.isComplete)
        assertContentEquals(i.handshakeHash, r.handshakeHash)
        v.handshakeHash?.let { assertEquals(it, i.handshakeHash.toHex()) }
        val (iSend, iRecv) = i.split()
        val (rSend, rRecv) = r.split()
        for (k in 2 until v.messages.size) {
            val m = v.messages[k]
            val fromInitiator = k % 2 == 0
            val ct = (if (fromInitiator) iSend else rSend).encryptWithAd(ByteArray(0), h(m.payload))
            assertEquals(m.ciphertext, ct.toHex(), "transport message $k")
            assertContentEquals(h(m.payload), (if (fromInitiator) rRecv else iRecv).decryptWithAd(ByteArray(0), ct))
        }
    }

    @Test fun cacophonyVectors() = run(cacophony)

    @Test fun snowVectors() = run(snow)

    @Test
    fun tamperingAndOrderAreRejected() {
        val i = NoiseNN(true)
        val r = NoiseNN(false)
        r.readMessage(i.writeMessage(ByteArray(0)))
        val m1 = r.writeMessage("hola".encodeToByteArray())
        val bad = m1.copyOf().also { it[it.size - 1] = (it[it.size - 1].toInt() xor 1).toByte() }
        assertFailsWith<NoiseException> { i.readMessage(bad) }
        // out of turn
        assertFailsWith<NoiseException> { NoiseNN(true).readMessage(ByteArray(48)) }
        assertFailsWith<NoiseException> { NoiseNN(false).writeMessage(ByteArray(0)) }
        // too short
        assertFailsWith<NoiseException> { NoiseNN(false).readMessage(ByteArray(10)) }
    }

    @Test
    fun transportReplayFails() {
        val i = NoiseNN(true)
        val r = NoiseNN(false)
        r.readMessage(i.writeMessage(ByteArray(0)))
        i.readMessage(r.writeMessage(ByteArray(0)))
        val (send, _) = i.split()
        val (_, recv) = r.split()
        val c = send.encryptWithAd(ByteArray(0), "uno".encodeToByteArray())
        assertEquals("uno", recv.decryptWithAd(ByteArray(0), c).decodeToString())
        assertFailsWith<NoiseException> { recv.decryptWithAd(ByteArray(0), c) } // nonce moved on
    }
}

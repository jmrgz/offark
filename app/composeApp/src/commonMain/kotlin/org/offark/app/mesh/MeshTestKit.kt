package org.offark.app.mesh

import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import org.offark.app.messages.LxCrypto
import org.offark.app.messages.LxIdentity
import org.offark.app.messages.LxReadResult
import org.offark.app.messages.Lxmf
import org.offark.app.messages.hexToBytes
import org.offark.app.messages.toHex
import org.offark.app.platform.KeyValueStore

/*
 * Test messages for "Probar la mesh" (docs/PRUEBA_MESH.md, versión fácil). They are ordinary mesh
 * envelopes (real LXMF, encrypted) addressed to a fixed, publicly known TEST identity, so:
 *  - every phone carries them like any other message (they exercise the real mule path);
 *  - a phone in test mode can open them with the test key and log who sent them and how long they took;
 *  - they never reach anyone's inbox and live 1 day (TTL), without receipts or counter.
 * The test key is public (derived from a constant): test messages are NOT private. Never real text.
 */
object MeshTestKit {
    const val PREFIX = "OAMTEST"
    const val TTL_DAYS = 1
    const val BATCH = 50
    private const val OUTBOX_KEY = "mesh.testOutbox"
    private const val TAG_KEY = "mesh.testTag"
    private val json = Json

    val identity: LxIdentity by lazy {
        LxIdentity(LxCrypto.sha256("OffArk-OAM-test-identity-1/enc".encodeToByteArray()) +
            LxCrypto.sha256("OffArk-OAM-test-identity-1/sig".encodeToByteArray()))
    }

    /** Random 4-character tag of this phone in test reports ("A3F2"): not linked to the identity. */
    val phoneTag: String by lazy {
        runCatching { KeyValueStore.get(TAG_KEY) ?: LxCrypto.randomBytes(2).toHex().uppercase().also { KeyValueStore.put(TAG_KEY, it) } }
            .getOrElse { "TEST" } // no storage (unit tests)
    }

    fun isTest(env: Envelope): Boolean =
        env.type == Envelope.TYPE_MESSAGE && runCatching { env.destination.contentEquals(identity.address) }.getOrDefault(false)

    class TestMsg(val from: String, val seq: Int, val batch: Int, val sentAt: Long)

    /** A test message from [me]; [batch] 0 = the "hello" of the automatic test, n = n-th batch of 50. */
    fun compose(me: LxIdentity, seq: Int, batch: Int, now: Long, phoneSecret: ByteArray): Envelope {
        // ~150 bytes of filler so the size is close to a real short message.
        val body = "$PREFIX $phoneTag $seq $batch $now " + "·".repeat(60)
        val out = MeshCompose.compose(me, identity.publicKey, body, now, TTL_DAYS, MeshSettings(receipts = false, counter = false), phoneSecret)
        return out.envelope
    }

    fun parse(env: Envelope): TestMsg? {
        if (!isTest(env)) return null
        val r = Lxmf.read(env.body, identity) { null } as? LxReadResult.Mine ?: return null
        val p = r.message.content.split(' ')
        if (p.size < 5 || p[0] != PREFIX) return null
        return TestMsg(p[1], p[2].toIntOrNull() ?: return null, p[3].toIntOrNull() ?: return null, p[4].toLongOrNull() ?: return null)
    }

    // ------------------------------------------------------------------ my test messages (kept outside Messages)

    private fun outbox(): List<String> =
        KeyValueStore.get(OUTBOX_KEY)?.let { runCatching { json.decodeFromString(ListSerializer(String.serializer()), it) }.getOrNull() } ?: emptyList()

    fun addToOutbox(envs: List<Envelope>) {
        val all = (outbox() + envs.map { it.encode().toHex() }).takeLast(500)
        KeyValueStore.put(OUTBOX_KEY, json.encodeToString(ListSerializer(String.serializer()), all))
    }

    fun clearOutbox() = KeyValueStore.put(OUTBOX_KEY, null)

    val outboxSize: Int get() = outbox().size

    /** Puts my unexpired test messages back into a freshly opened box (they are "own": no quota). */
    fun restore(box: MuleBox, now: Long) {
        val today = MeshDay.of(now)
        val keep = ArrayList<String>()
        for (hex in outbox()) {
            val env = runCatching { Envelope.decode(hexToBytes(hex)!!) }.getOrNull() ?: continue
            if (env.isExpired(today)) continue
            keep += hex
            if (box.message(env.id) == null && !box.hasTombstone(env.id)) box.addOwn(env, null, now)
        }
        if (keep.size != outbox().size) KeyValueStore.put(OUTBOX_KEY, json.encodeToString(ListSerializer(String.serializer()), keep))
    }
}

/**
 * Wraps the phone's [SyncPeer] during the automatic test: every test message accepted from a peer
 * is opened with the test key and reported to [onTest]. Everything else is passed through untouched.
 */
class TestAwarePeer(private val inner: SyncPeer, private val onTest: (MeshTestKit.TestMsg) -> Unit) : SyncPeer by inner {
    var testIn = 0
        private set

    override fun offer(env: Envelope, now: Long): Offer {
        val r = inner.offer(env, now)
        if ((r == Offer.Accepted || r == Offer.Duplicate) && MeshTestKit.isTest(env)) {
            MeshTestKit.parse(env)?.let { if (r == Offer.Accepted) testIn++; onTest(it) }
        }
        return r
    }
}

/** "Probar la mesh" controls, called by the screens (main thread). */
object MeshTestControl {
    private const val BATCH_KEY = "mesh.testBatch"

    /** Starts the automatic test: fast profile, a first "hello" test message, a battery sample. */
    fun start(now: Long) {
        MeshState.testing = true
        MeshDiag.startTest(now)
        MeshDiag.battery(now, MeshPlatform.batteryPercent(), MeshPlatform.charging())
        addMessages(batch = 0, n = 1, now = now)
        MeshPlatform.start()
    }

    fun stop(now: Long) {
        MeshState.testing = false
        MeshDiag.event(now, "test-stop")
        MeshDiag.battery(now, MeshPlatform.batteryPercent(), MeshPlatform.charging())
        MeshDiag.persist()
        MeshPlatform.start()
    }

    /** "Enviar 50 de prueba" (T5): a new batch of 50 test messages. */
    fun send50(now: Long) {
        val batch = (org.offark.app.platform.KeyValueStore.get(BATCH_KEY)?.toIntOrNull() ?: 0) + 1
        org.offark.app.platform.KeyValueStore.put(BATCH_KEY, batch.toString())
        addMessages(batch, MeshTestKit.BATCH, now)
    }

    private fun addMessages(batch: Int, n: Int, now: Long) {
        val me = org.offark.app.messages.Messages.identity ?: return
        val secret = org.offark.app.messages.Messages.meshSecret.takeIf { it.size == 32 } ?: return
        val envs = (1..n).map { MeshTestKit.compose(me, it, batch, now, secret) }
        MeshTestKit.addToOutbox(envs)
        MeshDiag.event(now, "test-sent", "batch=$batch n=$n")
        MeshState.engine?.reload()
    }

    /** Removes my test messages and the ones carried for the test identity. */
    suspend fun clear() {
        MeshTestKit.clearOutbox()
        val dest = MeshTestKit.identity.address.toHex()
        org.offark.app.messages.Messages.carried.filter { it.dest == dest }.forEach { org.offark.app.messages.Messages.deleteCarried(it.tid) }
        MeshState.engine?.reload()
    }
}

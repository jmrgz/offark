package org.offark.app.mesh

import org.offark.app.messages.LxIdentity
import org.offark.app.messages.LxOpened
import org.offark.app.messages.LxCrypto
import org.offark.app.messages.toHex
import kotlin.random.Random

/**
 * In-memory mesh: N virtual phones, each with an LXMF identity, a [MuleBox] and a [MeshNode],
 * connected through fake pipes (frame queues) during simulated encounters. Deterministic for a seed.
 */
class MeshSim(
    n: Int,
    seed: Int = 1,
    val quotaBytes: Int = 5_000_000,
    settings: MeshSettings = MeshSettings(),
    var frameSize: Int = 182,
    startMillis: Long = START,
) {
    val rnd = Random(seed)
    var now: Long = startMillis

    inner class Phone(val name: String, settings: MeshSettings) {
        val identity = LxIdentity.generate()
        val box = MuleBox(LxCrypto.randomBytes(32), MuleConfig(quotaBytes = quotaBytes, counter = settings.counter))
        val inbox = ArrayList<LxOpened>()
        val node = MeshNode(identity, box, settings, knownKey = { src -> phones.firstOrNull { it.identity.address.contentEquals(src) }?.identity?.publicKey },
            onMessage = { m, _ -> if (inbox.none { it.messageId.contentEquals(m.messageId) }) { inbox += m; true } else false })
        /** Every message this phone received, including duplicates (should never happen). */
        val sentTids = ArrayList<String>()

        fun send(to: Phone, text: String, ttlDays: Int = 14): MeshCompose.Out {
            val out = MeshCompose.compose(identity, to.identity.publicKey, text, now, ttlDays, node.settings, box.phoneSecret)
            box.addOwn(out.envelope, out.ackSecret, now)
            sentTids += out.envelope.id.toHex()
            return out
        }

        fun delivered(tid: String) = box.events.any { it is MuleEvent.Delivered && it.tid == tid }
        override fun toString() = name
    }

    val phones: List<Phone> = List(n) { Phone("P$it", settings) }

    class Result(val a: OamSession, val b: OamSession, val frames: Int)

    /**
     * One encounter: [a] connects (central), [b] answers. Frames are delivered in order, interleaving
     * both directions randomly; [cutAfter] drops the link after that many frames.
     */
    fun encounter(a: Phone, b: Phone, config: SessionConfig = SessionConfig(frameSize = frameSize), cutAfter: Int? = null,
                  tamper: ((ByteArray) -> ByteArray)? = null): Result {
        val sa = a.node.session(true, config)
        val sb = b.node.session(false, config)
        val toB = ArrayDeque<ByteArray>()
        val toA = ArrayDeque<ByteArray>()
        toB.addAll(sa.start(now))
        toA.addAll(sb.start(now))
        var frames = 0
        while (!(sa.isDone && sb.isDone)) {
            if (cutAfter != null && frames >= cutAfter) { sa.linkLost(); sb.linkLost(); break }
            val pickB = when {
                toB.isEmpty() && toA.isEmpty() -> null
                toB.isEmpty() -> false
                toA.isEmpty() -> true
                else -> rnd.nextBoolean()
            }
            if (pickB == null) {
                // Nothing in flight: let the clocks run out.
                now += 31_000
                toB.addAll(sa.onTick(now)); toA.addAll(sb.onTick(now))
                if (toB.isEmpty() && toA.isEmpty()) { sa.linkLost(); sb.linkLost(); break }
                continue
            }
            now += 2
            frames++
            check(frames < 2_000_000) { "runaway session" }
            if (pickB) {
                val f = toB.removeFirst().let { tamper?.invoke(it) ?: it }
                check(f.size <= config.frameSize)
                toA.addAll(sb.onFrame(f, now))
            } else {
                val f = toA.removeFirst()
                check(f.size <= config.frameSize)
                toB.addAll(sa.onFrame(f, now))
            }
        }
        return Result(sa, sb, frames)
    }

    fun advanceDays(d: Int) { now += d * 24L * 3600 * 1000 }

    fun copies(tid: String) = phones.count { p -> p.box.heldMessages.any { it.id.toHex() == tid } }

    companion object {
        /** 2026-11-17 12:00 UTC. */
        const val START = 1_794_916_800_000L
    }
}

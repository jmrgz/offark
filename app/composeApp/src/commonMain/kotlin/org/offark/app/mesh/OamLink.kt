package org.offark.app.mesh

/**
 * A reliable, ordered frame pipe (a GATT connection, an L2CAP channel, or a fake in tests).
 * [frameSize] = largest frame the link carries (ATT MTU - 3).
 */
interface MeshPipe {
    val frameSize: Int
    suspend fun send(frame: ByteArray)
    /** The next frame, or null if none arrived within [timeoutMs] or the link is closed. */
    suspend fun receive(timeoutMs: Long): ByteArray?
    val isClosed: Boolean
}

/** Runs one [OamSession] over a [MeshPipe] until it completes, fails or the link drops. */
object OamLink {
    suspend fun run(session: OamSession, pipe: MeshPipe, clock: () -> Long, pollMs: Long = 1_000): OamSession {
        for (f in session.start(clock())) pipe.send(f)
        while (!session.isDone) {
            val frame = pipe.receive(pollMs)
            // The time limits are checked after every frame too: a peer sending a byte now and then (never a second of
            // silence) used to keep its session, and with it the mesh's other work, open for hours.
            val out = if (frame != null) session.onFrame(frame, clock()) + session.onTick(clock()) else session.onTick(clock())
            for (f in out) pipe.send(f)
            if (frame == null && pipe.isClosed && !session.isDone) session.linkLost()
        }
        return session
    }
}

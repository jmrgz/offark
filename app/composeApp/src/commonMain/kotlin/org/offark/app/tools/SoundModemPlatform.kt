package org.offark.app.tools

import kotlinx.coroutines.flow.Flow

/**
 * F65: the speaker and microphone for messages by sound ([org.offark.app.tools.algo.SoundModem]). Android only.
 * What the microphone hears is only searched for messages and dropped: nothing is recorded or sent.
 */
expect object ModemAudio {
    val supported: Boolean
    fun micPermission(): Boolean
    /** Plays [samples] (mono, 16 kHz) and returns when they have been heard. */
    suspend fun play(samples: ShortArray)
    /** Microphone samples (mono, 16 kHz) in pieces of a quarter of a second while collected. */
    fun listen(): Flow<ShortArray>
}

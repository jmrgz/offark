package org.offark.app.tools

import kotlinx.coroutines.flow.Flow

/**
 * F65: the speaker and microphone for messages by sound ([org.offark.app.tools.algo.SoundModem]). Android only.
 * What the microphone hears is only searched for messages and dropped: nothing is recorded or sent.
 */
expect object ModemAudio {
    val supported: Boolean
    fun micPermission(): Boolean
    /** Plays [samples] (mono, at [rate] Hz) and returns when they have been heard. */
    suspend fun play(samples: ShortArray, rate: Int = org.offark.app.tools.algo.SoundModem.RATE)
    /**
     * Microphone samples (mono, at [rate] Hz) in pieces of a quarter of a second while collected. Above 16 kHz (F74,
     * ultrasound) the unprocessed microphone is used where the phone has it: the usual path cuts the high tones.
     */
    fun listen(rate: Int = org.offark.app.tools.algo.SoundModem.RATE): Flow<ShortArray>
}

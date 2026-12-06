package org.offark.app.maps.relief

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.offark.app.platform.KeyValueStore

/**
 * Relief layers switched on or off in the map's layers panel (F5). Plain preferences (not personal).
 * Both on by default: whoever installs a relief zone wants to see it. Without a relief zone they do nothing.
 */
object MapRelief {
    private const val KEY_CONTOURS = "map.relief.contours"
    private const val KEY_SHADE = "map.relief.shade"

    var contours by mutableStateOf(KeyValueStore.get(KEY_CONTOURS) != "0"); private set
    var shade by mutableStateOf(KeyValueStore.get(KEY_SHADE) != "0"); private set

    fun updateContours(on: Boolean) { contours = on; KeyValueStore.put(KEY_CONTOURS, if (on) null else "0") }
    fun updateShade(on: Boolean) { shade = on; KeyValueStore.put(KEY_SHADE, if (on) null else "0") }
}

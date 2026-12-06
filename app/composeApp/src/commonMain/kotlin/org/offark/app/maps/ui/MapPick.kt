package org.offark.app.maps.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.offark.app.maps.mine.CoordParse
import org.offark.app.tools.algo.Coords

/**
 * Mi plan ↔ map (maps M2a). A location field of a Mi plan form asks the map for a place ("Elegir en el
 * mapa"): the map opens in pick mode (a crosshair in the centre), and the chosen coordinates come back
 * through [result]. The form screen may have been rebuilt meanwhile (it leaves the back stack while the
 * map is shown), so the field picks its result up by [Target] when it is composed again.
 */
object MapPick {
    /** Which field asked: plan id, field key and, in a repeatable section, the item index (-1 otherwise). */
    data class Target(val owner: String, val field: String, val index: Int = -1)
    data class Result(val target: Target, val lat: Double, val lon: Double)

    private var waiting: Target? = null
    var result by mutableStateOf<Result?>(null); private set

    /** Opens the map in pick mode, centred on [current] (the field's coordinates) when there are any. */
    fun start(target: Target, current: String?) {
        waiting = target
        result = null
        val at = current?.let(CoordParse::parse)
        MapNav.open("tool:mapa?v=elegir" + if (at != null) "&lat=${Coords.fixed(at.first, 6)}&lon=${Coords.fixed(at.second, 6)}" else "")
    }

    /** Called by the map: the user chose this place. */
    fun deliver(lat: Double, lon: Double) {
        waiting?.let { result = Result(it, lat, lon) }
        waiting = null
    }

    fun cancel() { waiting = null }

    /** The result for [target], once (null if there is none). */
    fun take(target: Target): Result? = result?.takeIf { it.target == target }?.also { result = null }

    /** "Ver en el mapa": the map opens on that place with its coordinates card. */
    fun show(text: String): Boolean {
        val at = CoordParse.parse(text) ?: return false
        MapNav.open("tool:mapa?v=ver&lat=${Coords.fixed(at.first, 6)}&lon=${Coords.fixed(at.second, 6)}")
        return true
    }

    /** What is written into the field. */
    fun format(lat: Double, lon: Double): String = Coords.toDecimal(lat, lon, 6)
}

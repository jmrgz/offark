package org.offark.app.kit

import kotlinx.coroutines.flow.StateFlow

/**
 * "Descargar mi zona" (owner feedback, 18 nov 2026): one map zone from the internet straight into the
 * phone's own map storage, without a kit folder. Same engine as "Preparar Mi kit" (Protomaps extract by
 * HTTP ranges, resumable, foreground service, free-space check) but its storage is a private staging
 * folder of the app; when the zone is complete it is installed like a zone copied from the drive
 * (MapStore.installLocal) and, if asked and a kit folder is ready, also copied into Mi kit (maps/ +
 * manifest). Lives in org.offark.app.kit: it is network code (KitNetworkIsolationTest).
 *
 * Only one of KitEngine and MapDownload runs at a time.
 */
expect object MapDownload {
    val supported: Boolean
    /** Same phases as the kit (RESOLVING -> READY with the exact size -> RUNNING/PAUSED -> FINISHED). */
    val state: StateFlow<KitState>

    /**
     * Plans and resolves [zone] (network: newest build, exact size of the extract). [volume] is where the
     * zone goes (org.offark.app.maps.INTERNAL_VOLUME or a memory card, MapStore.volumes()); the download
     * is staged on that same volume, so its free space is the one checked. [map]: the map itself;
     * [relief]: also (or only, with map = false) the zone's relief (F5, elevation for hillshade and contours).
     */
    suspend fun prepare(zone: KitZone, alsoToKit: Boolean, volume: String = "internal", map: Boolean = true, relief: Boolean = false)
    fun start()
    fun pause()
    /** Stops and deletes the partial file. */
    fun cancel()
    /** Back to IDLE after READY/FINISHED/FAILED. */
    fun reset()
}

/** KitState.message while the finished zone is being copied into Mi kit. */
const val MAP_DOWNLOAD_COPYING = "copying-to-kit"

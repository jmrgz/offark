package org.offark.app.maps.search

/**
 * Tiles of one map (an installed zone or the bundled world map), read in archive order for the index.
 * Android: the PMTiles file, directory by directory (never the whole directory in memory).
 */
interface ZoneScan {
    /** Zoom whose tiles are read: the archive's highest one (it holds every name: checked on Madrid z15). */
    val maxZoom: Int
    /**
     * Calls [block] with each distinct tile of zoom [z] (decompressed MVT) and the share of the work done
     * (0..1). Repeated tiles (oceans) are given once at most.
     */
    fun forEachTile(z: Int, block: (x: Int, y: Int, mvt: ByteArray, done: Float) -> Unit)
    fun close() {}
}

data class IndexStats(val tiles: Long, val records: Long, val tokens: Long, val bytes: Long, val millis: Long)

object SearchIndexBuilder {
    /**
     * Builds the index of [scan] into [out]. [progress] gets 0..1; [checkCancel] throws to stop (the caller
     * then deletes the partial file). [meta] is stored in the file (what it was built from).
     */
    fun build(
        scan: ZoneScan, out: ByteSink, meta: String, nowMs: () -> Long,
        progress: (Float) -> Unit = {}, checkCancel: () -> Unit = {}, segmentRecords: Int = SearchIndex.SEGMENT_RECORDS,
    ): IndexStats {
        val t0 = nowMs()
        val w = SearchIndexWriter(out, segmentRecords)
        var tiles = 0L
        var lastP = -1f
        scan.forEachTile(scan.maxZoom) { x, y, mvt, done ->
            checkCancel()
            tiles++
            SearchMvt.named(mvt, scan.maxZoom, x, y) { w.add(it) }
            if (done - lastP >= 0.005f) { lastP = done; progress(done) }
        }
        w.finish(meta)
        progress(1f)
        return IndexStats(tiles, w.records, w.tokens, w.bytesWritten, nowMs() - t0)
    }
}

package org.offark.app.maps.ui

import org.offark.app.kit.KitCatalog
import org.offark.app.kit.KitSizes
import org.offark.app.kit.KitZone
import org.offark.app.maps.MapSizes
import org.offark.app.maps.Place
import org.offark.app.maps.PlaceList
import org.offark.app.maps.PlaceSize

/*
 * Place -> map zone, without any UI: shared by the phone screens (PlacePickerUi, MapDownloadUi,
 * KitPrepScreen) and the PC kit builder (src/pcBuilder), so both cut the same zone for the same place.
 */

/** Catalogue (dry-run) size when the place is a catalogue region, else the measured world list size; less detail for huge areas. */
internal fun placeSize(p: Place, catalog: KitCatalog?): PlaceSize =
    MapSizes.placeSize(p, catalog?.region(p.id)?.takeIf { it.bbox == p.bbox }?.sizeMb)

/** The kit/download zone of a place (its id is file-name safe; catalogue ids keep their measured size). */
internal fun Place.toZone(lang: String, size: PlaceSize): KitZone = KitZone(id, name(lang), bbox, size.maxZoom, size.bytes)

/** Estimated size of a zone around the user: from the measured world list, else from the catalogue regions. */
internal fun estimateZoneBytes(places: PlaceList?, catalog: KitCatalog, bbox: List<Double>): Long =
    places?.let { MapSizes.estimateZone(it, bbox) } ?: KitSizes.estimateZoneBytes(catalog, bbox)

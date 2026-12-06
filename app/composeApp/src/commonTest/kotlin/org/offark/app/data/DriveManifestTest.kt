package org.offark.app.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DriveManifestTest {
    private val sample = """
        {
          "format": 1, "generated": "2026-11-17T10:00:00Z", "builder": "offark-builder 0.1.0",
          "profile": "esencial", "min_app_version": 1, "volume_label": "OFFARK",
          "future_field": {"ignored": true},
          "items": [
            { "id": "wikipedia_es_med", "type": "zim", "name": "wikipedia_es_medicine_maxi", "lang": "es",
              "category": "primeros_auxilios", "path": "zim/wikipedia_es_medicine_maxi_2026-10.zim",
              "size": 504365056, "sha256": "e80c056116865e9aab9a98bfb57d836e6de28c4a925b3995ff2549922c13df95",
              "license": "CC-BY-SA-4.0", "open_with": ["org.kiwix.kiwixmobile.standalone", "org.kiwix.kiwixmobile"] },
            { "id": "file:zim/ready.gov_es_all_2026-10.zim", "type": "zim", "path": "zim/ready.gov_es_all_2026-10.zim", "size": 2070000000 },
            { "id": "maps_es", "type": "obf", "path": "maps/osmand/Spain_europe_2.obf", "size": 10, "needs_copy": true,
              "open_with": ["net.osmand.plus", "net.osmand"] },
            { "id": "route", "type": "gpx", "path": "maps/gpx/r.gpx", "size": 283, "critical": true },
            { "id": "kiwix_apk", "type": "apk", "path": "apk/kiwix.apk", "size": 15, "package": "org.kiwix.kiwixmobile.standalone",
              "version_code": 3140000, "signer_sha256": ["7be8451e07331ccf6213cc0182b5dba5562c2518d28688bdc8d544f538b68ba6"] },
            { "id": "qwen", "type": "gguf", "path": "ai/qwen.gguf", "size": 990000000, "open_with": ["com.pocketpalai"] },
            { "id": "weird", "type": "hologram", "path": "x/y.holo", "size": 1 },
            { "id": "evil", "type": "zim", "path": "../outside.zim", "size": 1 },
            { "id": "evil2", "type": "zim", "path": "/abs.zim", "size": 1 },
            { "id": "evil3", "type": "zim", "path": "zim\\win.zim", "size": 1 }
          ]
        }
    """.trimIndent()

    private fun ok(text: String) = assertIs<ManifestParse.Ok>(DriveManifests.parse(text)).manifest

    @Test
    fun parsesFieldsAndIgnoresUnknownOnes() {
        val m = ok(sample)
        assertEquals(1, m.format)
        assertEquals("esencial", m.profile)
        val zim = m.items.first()
        assertEquals("wikipedia_es_medicine_maxi", zim.name)
        assertEquals(504365056L, zim.size)
        assertEquals(listOf("org.kiwix.kiwixmobile.standalone", "org.kiwix.kiwixmobile"), zim.openWith)
        val apk = m.items.first { it.type == "apk" }
        assertEquals("org.kiwix.kiwixmobile.standalone", apk.packageName)
        assertEquals(3140000L, apk.versionCode)
        assertEquals(1, apk.signerSha256.size)
        assertTrue(m.items.first { it.id == "maps_es" }.needsCopy)
        assertTrue(m.items.first { it.id == "route" }.critical)
    }

    @Test
    fun dropsPathsThatEscapeTheFolder() {
        val ids = ok(sample).items.map { it.id }
        assertTrue("evil" !in ids && "evil2" !in ids && "evil3" !in ids, ids.toString())
        assertTrue(DriveManifests.isSafePath("zim/a.zim"))
        assertTrue(!DriveManifests.isSafePath("zim//a.zim"))
        assertTrue(!DriveManifests.isSafePath("zim/./a.zim"))
    }

    @Test
    fun groupsIntoSections() {
        val m = ok(sample)
        val sections = m.sections.map { it.first }
        assertEquals(listOf(DriveSection.LIBRARIES, DriveSection.MAPS, DriveSection.AI, DriveSection.APPS, DriveSection.OTHER), sections)
        assertEquals(2, m.sections.first { it.first == DriveSection.MAPS }.second.size)
    }

    @Test
    fun resolvesGuideUsbLinks() {
        val m = ok(sample)
        assertEquals("wikipedia_es_med", m.find("zim", "wikipedia_es_medicine_maxi")?.id)
        // No catalogue name: matched by file name prefix (date suffix stripped)
        assertEquals("file:zim/ready.gov_es_all_2026-10.zim", m.find("zim", "ready.gov_es_all")?.id)
        assertNull(m.find("zim", "ready.gov_es"))  // prefix must end at "_<date>"
        assertNull(m.find("zim", "wikipedia_es_all_nopic"))
        assertNull(m.find("obf", "wikipedia_es_medicine_maxi"))
        assertEquals("kiwix_apk", m.apkFor(m.items.first())?.id)
        assertNull(m.apkFor(m.items.first { it.id == "qwen" }))
    }

    @Test
    fun versionsAndErrors() {
        assertIs<ManifestParse.TooNew>(DriveManifests.parse("""{"format": 2, "items": []}"""))
        assertIs<ManifestParse.TooNew>(DriveManifests.parse("""{"format": 1, "min_app_version": 99, "items": []}"""))
        assertIs<ManifestParse.Invalid>(DriveManifests.parse("""{"items": []}"""))
        assertIs<ManifestParse.Invalid>(DriveManifests.parse("not json"))
        assertIs<ManifestParse.Invalid>(DriveManifests.parse("""{"format": 1, "items": [{"size": "big"}]}"""))
        // BOM and missing optional fields are fine
        val m = ok("﻿{\"format\": 1, \"items\": [{\"id\": \"a\", \"type\": \"pdf\", \"path\": \"docs/a.pdf\"}]}")
        assertEquals(0L, m.items.single().size)
        assertEquals("application/pdf", m.items.single().mime)
        assertEquals("a", m.items.single().displayTitle)
    }

    @Test
    fun formatsSizes() {
        assertEquals("470 MB", formatBytes(492_830_720, "en"))
        assertEquals("1.9 GB", formatBytes(2_070_000_000, "en"))
        assertEquals("1,9 GB", formatBytes(2_070_000_000, "es"))
        assertEquals("12 B", formatBytes(12, "en"))
    }
}

package org.offark.app.tools

import org.offark.app.maps.PlaceList
import org.offark.app.tools.ui.host
import org.offark.app.tools.ui.radioDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class EmergencyRadioTest {
    private val json = """
        {"version":1,"generated":"2026-11-17","note_es":"Nota","note_en":"Note","countries":[
          {"iso2":"ES","name_es":"España","name_en":"Spain","broadcaster":"RNE","emergency_role":"Public broadcaster",
           "emergency_role_es":"Emisora pública","fm":"FM, frecuencia según zona","fm_en":"FM, depends on the area",
           "mw_khz":null,"lw_khz":null,"sw_khz":null,"other":"DAB+","notes":"MW closed","notes_es":"OM cerrada",
           "uncertain":false,"source":"https://www.rtve.es/x","checked":"2026-11-17","unknown_field":1},
          {"iso2":"PL","name_es":"Polonia","name_en":"Poland","broadcaster":"Polskie Radio","fm":"FM",
           "mw_khz":null,"lw_khz":[225],"sw_khz":null,"uncertain":true,"source":"https://example.org"},
          {"iso2":"PH","name_es":"Filipinas","name_en":"Philippines","fm":null,"mw_khz":[738,1278.5],
           "uncertain":true,"unverified":["mw"]},
          {"iso2":"PT","name_es":"Portugal","name_en":"Portugal","fm":"FM"}
        ]}
    """.trimIndent()

    private val data = RadioRules.parse(json)

    @Test
    fun parsesRowsAndLanguageFallbacks() {
        assertEquals(4, data.countries.size)
        val es = data.country("es")!!
        assertEquals("España", es.name("es"))
        assertEquals("Spain", es.name("en"))
        assertEquals("Emisora pública", es.role("es"))
        assertEquals("Public broadcaster", es.role("en"))
        assertEquals("FM, frecuencia según zona", es.fm("es"))
        assertEquals("FM, depends on the area", es.fm("en"))
        assertEquals("DAB+", es.other("es")) // no Spanish twin: English
        assertEquals("OM cerrada", es.notes("es"))
        assertEquals("RNE", es.broadcaster("es"))
        assertEquals("Nota", data.note("es"))
        assertEquals(listOf(225.0), data.country("PL")!!.lwKhz)
    }

    @Test
    fun badJsonGivesEmptyData() {
        assertTrue(RadioRules.parse("{not json").countries.isEmpty())
    }

    @Test
    fun unverifiedItems() {
        val pl = data.country("PL")!!
        assertTrue(pl.isUnverified("lw")) // uncertain without a list: frequencies are flagged
        assertTrue(pl.isUnverified("fm"))
        assertFalse(pl.isUnverified("broadcaster"))
        val ph = data.country("PH")!!
        assertTrue(ph.isUnverified("mw"))
        assertFalse(ph.isUnverified("fm"))
        assertFalse(data.country("ES")!!.isUnverified("fm"))
        assertTrue(ph.hasAnyBand)
    }

    @Test
    fun formatsKhzAndDatesAndHosts() {
        assertEquals("225 kHz", RadioCountry.khz(225.0))
        assertEquals("1278.5 kHz", RadioCountry.khz(1278.5))
        assertEquals("17/11/2026", radioDate("2026-11-17", "es"))
        assertEquals("17 Nov 2026", radioDate("2026-11-17", "en"))
        assertEquals("soon", radioDate("soon", "en"))
        assertEquals("weather.gov", host("https://www.weather.gov/nwr/"))
    }

    @Test
    fun defaultCountryOrder() {
        val av = setOf("ES", "PL", "PT")
        assertEquals("PL" to RadioFrom.CHOSEN, RadioRules.pick("PL", "ES", "PT", "ES", av))
        assertEquals("ES" to RadioFrom.GPS, RadioRules.pick(null, "ES", "PT", "PL", av))
        assertEquals("PT" to RadioFrom.SETTINGS, RadioRules.pick(null, null, "pt", "PL", av))
        // A guess outside the table is skipped
        assertEquals("PL" to RadioFrom.MAP, RadioRules.pick("XX", "AD", "US", "PL", av))
        assertEquals(null to RadioFrom.NONE, RadioRules.pick(null, null, null, null, av))
    }

    @Test
    fun countryAtPointOffline() {
        val places = PlaceList.parse(
            """
            {"v":1,"p":[
            [0,"todo-el-mundo","Todo el mundo","Whole world",-180,-85,180,85,-1,120000],
            [2,"espana","España","Spain",-18.4,27.5,4.41,43.9,-1,3952],
            [2,"portugal","Portugal","",-31.3,30.0,-6.2,42.2,-1,900],
            [2,"andorra","Andorra","Andorra",1.4,42.4,1.8,42.7,-1,5]
            ]}
            """.trimIndent(),
        )
        val c = data.countries
        assertEquals("ES", RadioRules.countryAt(40.42, -3.70, places, c)) // Madrid
        assertEquals("PT", RadioRules.countryAt(38.72, -9.14, places, c)) // Lisbon: smaller box wins
        assertNull(RadioRules.countryAt(42.5, 1.5, places, c)) // Andorra: not in the table
        // No place list (or at sea): nearest country centre, only if close
        assertEquals("PL", RadioRules.countryAt(52.2, 21.0, null, c)) // Warsaw
        assertNull(RadioRules.countryAt(0.0, -30.0, null, c)) // mid Atlantic
    }
}

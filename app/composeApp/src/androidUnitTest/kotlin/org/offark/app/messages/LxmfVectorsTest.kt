package org.offark.app.messages

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * Test vectors generated with the reference implementation (Python lxmf 1.3.0 / rns 1.6.0): fixed
 * identities, a fixed ephemeral X25519 key and IV, LXMessage(desired_method=PAPER).pack() and
 * as_uri(). Byte-for-byte equality here means OffArk writes exactly what LXMF writes, and reads it.
 */
class LxmfVectorsTest {
    private fun h(s: String) = hexToBytes(s)!!

    private val aPrv = h("0102030405060708090a0b0c0d0e0f101112131415161718191a1b1c1d1e1f202122232425262728292a2b2c2d2e2f303132333435363738393a3b3c3d3e3f40")
    private val bPrv = h("65666768696a6b6c6d6e6f707172737475767778797a7b7c7d7e7f808182838485868788898a8b8c8d8e8f909192939495969798999a9b9c9d9e9fa0a1a2a3a4")
    private val eph = h("4242424242424242424242424242424242424242424242424242424242424242")
    private val iv = h("24242424242424242424242424242424")
    private val ts = 1763380800.25

    private class V(val hash: String, val packed: String, val paper: String, val uri: String)

    private val m1 = V(
        hash = "2770454bcfca3ff6d67d03d6cf4ad09b0af2d548556b75378730f25226d95f45",
        packed = "7198ed0442b9e1749d23e2eaeec7e2b84ca1677223757e1036d8f87cf18d9ad978fb0245d808b8e2ce42c82198b80cb1974c" +
            "a886781ec33bc22e659fe1afb9f3d7901ff3ea97c32ee15938d8e381dd6c58ac332e8f7d8b521e4fe80d67d6bd0b94cb41da" +
            "46c390100000c400c416486f6c61206465736465204c584d4620e29c9320c3b180",
        paper = "7198ed0442b9e1749d23e2eaeec7e2b8132c442be010fbd57e72603328aa76e71fccc1503aae219327d14d9c9993f4722424" +
            "2424242424242424242424242424666624f1f92d111b560efe7f16afca6181abe7a660ecdef5ea781c6d4182988cb0ed1842" +
            "271e8b754bf7f7e15ff0b361e27e1c793f1d54f9c6ef516da6e232b4914436e6606e10c2b00421eef6df15d23d88185c8868" +
            "88b24ede6b75a55bb6c1bd41840926fce6543bb80650af433ef87b14d01b3bd88bb59e576966a779a8b55e1798e3088226c9" +
            "4e3a37372911583f83bbf794177f47e062648bbae8111cee",
        uri = "lxm://cZjtBEK54XSdI-Lq7sfiuBMsRCvgEPvVfnJgMyiqducfzMFQOq4hkyfRTZyZk_RyJCQkJCQkJCQkJCQkJCQkJGZmJPH5LR" +
            "EbVg7-fxavymGBq-emYOze9ep4HG1BgpiMsO0YQicei3VL9_fhX_CzYeJ-HHk_HVT5xu9RbabiMrSRRDbmYG4QwrAEIe723xXSPY" +
            "gYXIhoiLJO3mt1pVu2wb1BhAkm_OZUO7gGUK9DPvh7FNAbO9iLtZ5XaWaneai1XheY4wiCJslOOjc3KRFYP4O795QXf0fgYmSLuu" +
            "gRHO4",
    )

    private val m2 = V(
        hash = "a4d7e99b3d74d6a6dc435bc3650f0ee036bef8686b6c8fadf335b530287d4b44",
        packed = "7198ed0442b9e1749d23e2eaeec7e2b84ca1677223757e1036d8f87cf18d9ad90d71f9f84fd62f653f83626855a13a2ab150" +
            "db409884f8c0a8c63bb426fb2490df2849b0dccbac9aeba4732dc649232e2e42966031d0093041dd037049daf40494cb41da" +
            "46c390100000c400c40a4573746f79206269656e82ccfbad6f72672e6f666661726b2e6f6bccfd81a765787069726573ce69" +
            "2d8340",
        paper = "7198ed0442b9e1749d23e2eaeec7e2b8132c442be010fbd57e72603328aa76e71fccc1503aae219327d14d9c9993f4722424" +
            "2424242424242424242424242424666624f1f92d111b560efe7f16afca611f5ec738a5244c7a831280c157189bdc6d78b2f2" +
            "bcb3410684a501a363677c43124ef6f517f2dc620bfebfe0d680e09911bf87ea7667a80d9380bf709ff8570207dba4d82079" +
            "9de19f9d152b8842ebd042fbb03e4154ac03de942d1647da73759dde370b056596f9ad6f48284991599dc71547299043e33f" +
            "36560e828ff969a78e4d209f52afca170fee218f80741d047d40e066140272db50f038b5d23c6d92",
        uri = "lxm://cZjtBEK54XSdI-Lq7sfiuBMsRCvgEPvVfnJgMyiqducfzMFQOq4hkyfRTZyZk_RyJCQkJCQkJCQkJCQkJCQkJGZmJPH5LR" +
            "EbVg7-fxavymEfXsc4pSRMeoMSgMFXGJvcbXiy8ryzQQaEpQGjY2d8QxJO9vUX8txiC_6_4NaA4JkRv4fqdmeoDZOAv3Cf-FcCB9" +
            "uk2CB5neGfnRUriELr0EL7sD5BVKwD3pQtFkfac3Wd3jcLBWWW-a1vSChJkVmdxxVHKZBD4z82Vg6Cj_lpp45NIJ9Sr8oXD-4hj4" +
            "B0HQR9QOBmFAJy21DwOLXSPG2S",
    )

    private val m3 = V(
        hash = "50215b36f2fa4850d012635c5a0f2acf26d56af1dbf75151fa415911865f56d8",
        packed = "7198ed0442b9e1749d23e2eaeec7e2b84ca1677223757e1036d8f87cf18d9ad979bf38290fec72b4553ce8c81c6941495455" +
            "2b4cb931a9de12f97df0124862a676aa5aa54bf2cf46399fb91fbe8d7d9f4df9e7ae2f3815903d8cd8a4dcf3dd0094cb41da" +
            "46c390100000c40754c3ad74756c6fc5012c7878787878787878787878787878787878787878787878787878787878787878" +
            "7878787878787878787878787878787878787878787878787878787878787878787878787878787878787878787878787878" +
            "7878787878787878787878787878787878787878787878787878787878787878787878787878787878787878787878787878" +
            "7878787878787878787878787878787878787878787878787878787878787878787878787878787878787878787878787878" +
            "7878787878787878787878787878787878787878787878787878787878787878787878787878787878787878787878787878" +
            "7878787878787878787878787878787878787878787878787878787878787878787878787878787878787878787878787878" +
            "78787878787878787878787878787878787880",
        paper = "7198ed0442b9e1749d23e2eaeec7e2b8132c442be010fbd57e72603328aa76e71fccc1503aae219327d14d9c9993f4722424" +
            "2424242424242424242424242424666624f1f92d111b560efe7f16afca61b145f171e510bcfd2d558dc13fcd1b462b04345a" +
            "135465ece6beefc35c1bb9895345c26e537b42daa4dd474870109ac8fd334269c6d937e71c93b0940c533f7a85022cb5e77a" +
            "6be68bfbfca1da10162fc920472e7b98ddb7a019c7eca4ee62bd43d7155d1a13f97147fe376816b9f36a57aab73d0ff95eba" +
            "05ac5bffcf1bcdee8119975d9aac3e343fb4b7f792a75c6867d6eae930f731817ac1b1d545ebcde303fb18fed8386e1edba5" +
            "cd1f9df6092e63017c45268178001e164c5036a759276054985a45967789d6d28085c8fc4a7fe4cc3f42901fb9288f634476" +
            "4ce69e784e1749399a52e3c47bcbe548f2250e2621ef36f41860c02e3718292b364e7d0d1515c7b77d3d911b5db4fb458eed" +
            "84cec6d35fb330c2b0f3ab352a56c564581dd30041bbaecdc9032e5ea6d31be6195c888a5b22206e9ffae8f1e1f74b97c6e9" +
            "ccedf50b3fdcd7c8476e1e23968e5b006139e0f9d7eb6590be9cd68e1a8950caffa6ca386358630e9d867c5e9e09c7cc1cda" +
            "9875d8351924213c5e7be5923fdeed929e6dcb03707c6072824159958f3374c41871f1a4ef81e20c18b14e46ab25645d9bec" +
            "9eaa4b823c59e20b965a1845",
        uri = "lxm://cZjtBEK54XSdI-Lq7sfiuBMsRCvgEPvVfnJgMyiqducfzMFQOq4hkyfRTZyZk_RyJCQkJCQkJCQkJCQkJCQkJGZmJPH5LR" +
            "EbVg7-fxavymGxRfFx5RC8_S1VjcE_zRtGKwQ0WhNUZezmvu_DXBu5iVNFwm5Te0LapN1HSHAQmsj9M0Jpxtk35xyTsJQMUz96hQ" +
            "Isted6a-aL-_yh2hAWL8kgRy57mN23oBnH7KTuYr1D1xVdGhP5cUf-N2gWufNqV6q3PQ_5XroFrFv_zxvN7oEZl12arD40P7S395" +
            "KnXGhn1urpMPcxgXrBsdVF683jA_sY_tg4bh7bpc0fnfYJLmMBfEUmgXgAHhZMUDanWSdgVJhaRZZ3idbSgIXI_Ep_5Mw_QpAfuS" +
            "iPY0R2TOaeeE4XSTmaUuPEe8vlSPIlDiYh7zb0GGDALjcYKSs2Tn0NFRXHt309kRtdtPtFju2EzsbTX7MwwrDzqzUqVsVkWB3TAE" +
            "G7rs3JAy5eptMb5hlciIpbIiBun_ro8eH3S5fG6czt9Qs_3NfIR24eI5aOWwBhOeD51-tlkL6c1o4aiVDK_6bKOGNYYw6dhnxeng" +
            "nHzBzamHXYNRkkITxee-WSP97tkp5tywNwfGBygkFZlY8zdMQYcfGk74HiDBixTkarJWRdm-yeqkuCPFniC5ZaGEU",
    )

    @Test
    fun identitiesAndAddresses() {
        val a = LxIdentity(aPrv)
        val b = LxIdentity(bPrv)
        assertEquals("07a37cbc142093c8b755dc1b10e86cb426374ad16aa853ed0bdfc0b2b86d1c7ce7f162a10bec559afea195e4dce84b69568d5d2cb0963eb446c0685e2b17f2f0", a.publicKey.toHex())
        assertEquals("0a20f6120d3b7d2a66326f7528199599", a.identityHash.toHex())
        assertEquals("4ca1677223757e1036d8f87cf18d9ad9", a.address.toHex())
        assertEquals("5714769d116bf76436ae74bc793d2c30ad1903c59ac5273805c7e2698b410c361a366fd50be5607fde86c593ee01ad870b2167d07d8917d7f497e6ea3f05febf", b.publicKey.toHex())
        assertEquals("59a2e463564d53c9e94166452f5f4aa0", b.identityHash.toHex())
        assertEquals("7198ed0442b9e1749d23e2eaeec7e2b8", b.address.toHex())
    }

    @Test
    fun m1MatchesReference() = check(m1, Lxmf.pack(LxIdentity(aPrv), LxIdentity(bPrv).address, ts, content = "Hola desde LXMF ✓ ñ", fields = emptyMap()))

    @Test
    fun m2MatchesReference() = check(m2, Lxmf.pack(LxIdentity(aPrv), LxIdentity(bPrv).address, ts, content = "Estoy bien", fields = linkedMapOf<Any, Any?>(0xFB to "org.offark.ok", 0xFD to linkedMapOf<Any, Any?>("expires" to 1764590400L))))

    @Test
    fun m3MatchesReference() = check(m3, Lxmf.pack(LxIdentity(aPrv), LxIdentity(bPrv).address, ts, content = "x".repeat(300), title = "Título", fields = emptyMap()))

    private fun check(v: V, packed: Lxmf.Packed) {
        val a = LxIdentity(aPrv)
        val b = LxIdentity(bPrv)
        assertEquals(v.hash, packed.messageId.toHex())
        assertEquals(v.packed, packed.packed.toHex())
        val paper = Lxmf.paper(packed, b.publicKey, eph, iv)
        assertEquals(v.paper, paper.toHex())
        assertEquals(v.uri, Lxmf.toUri(paper))
        // and read it back as the recipient, with the sender known
        val r = Lxmf.read(Lxmf.parseUri(v.uri)!!, b) { src -> if (src.contentEquals(a.address)) a.publicKey else null }
        assertIs<LxReadResult.Mine>(r)
        assertEquals(v.hash, r.message.messageId.toHex())
        assertEquals(true, r.message.signatureValid)
        assertEquals(ts, r.message.timestamp)
    }

    @Test
    fun readsReferenceFields() {
        val b = LxIdentity(bPrv)
        val r = Lxmf.read(Lxmf.parseUri(m2.uri)!!, b) { null }
        assertIs<LxReadResult.Mine>(r)
        assertEquals(null, r.message.signatureValid) // sender unknown
        assertEquals("Estoy bien", r.message.content)
        assertEquals("org.offark.ok", r.message.fields[0xFBL])
        assertEquals(1764590400L, (r.message.fields[0xFDL] as Map<*, *>)["expires"])
    }

    @Test
    fun otherRecipientAndTampering() {
        val a = LxIdentity(aPrv)
        val paper = Lxmf.parseUri(m1.uri)!!
        val r = Lxmf.read(paper, a) { null }
        assertIs<LxReadResult.NotMine>(r)
        assertEquals("7198ed0442b9e1749d23e2eaeec7e2b8", r.destination.toHex())
        val bad = paper.copyOf().also { it[60] = (it[60].toInt() xor 1).toByte() }
        assertIs<LxReadResult.Corrupt>(Lxmf.read(bad, LxIdentity(bPrv)) { null })
        // a wrong key for the sender: signature reported invalid
        val wrong = Lxmf.read(paper, LxIdentity(bPrv)) { LxIdentity(bPrv).publicKey }
        assertIs<LxReadResult.Mine>(wrong)
        assertEquals(false, wrong.message.signatureValid)
    }

    @Test
    fun uriParsingIsTolerant() {
        val p = Lxmf.parseUri(m1.uri)!!
        assertContentEquals(p, Lxmf.parseUri("  LXM://" + m1.uri.removePrefix("lxm://") + "/\n")!!)
        assertEquals(null, Lxmf.parseUri("https://example.org"))
    }

    @Test
    fun contactLinks() {
        val b = LxIdentity(bPrv)
        val link = Lxmf.contactUri(b.publicKey)
        assertEquals("lxma://7198ed0442b9e1749d23e2eaeec7e2b8:5714769d116bf76436ae74bc793d2c30ad1903c59ac5273805c7e2698b410c361a366fd50be5607fde86c593ee01ad870b2167d07d8917d7f497e6ea3f05febf", link)
        assertContentEquals(b.publicKey, Lxmf.parseContact(link.uppercase().replace("LXMA", "lxma")))
        // address that does not match the key is rejected
        assertEquals(null, Lxmf.parseContact("lxma://4ca1677223757e1036d8f87cf18d9ad9:5714769d116bf76436ae74bc793d2c30ad1903c59ac5273805c7e2698b410c361a366fd50be5607fde86c593ee01ad870b2167d07d8917d7f497e6ea3f05febf"))
        assertTrue(Lxmf.fingerprint(b.publicKey).matches(Regex("\\d{4} \\d{4}")))
    }

    @Test
    fun randomRoundTripAndTelemetry() {
        val a = LxIdentity.generate()
        val b = LxIdentity.generate()
        val tel = Lxmf.telemetryLocation(40.4168, -3.7038, 650.0, 12.5, 1763380800)
        val packed = Lxmf.pack(a, b.address, 1.5, "SOS", fields = linkedMapOf(LxField.TELEMETRY to tel))
        val uri = Lxmf.toUri(Lxmf.paper(packed, b.publicKey))
        val r = Lxmf.read(Lxmf.parseUri(uri)!!, b) { if (it.contentEquals(a.address)) a.publicKey else null }
        assertIs<LxReadResult.Mine>(r)
        assertEquals(true, r.message.signatureValid)
        val loc = Lxmf.readTelemetryLocation(r.message.fields[LxField.TELEMETRY.toLong()])!!
        assertEquals(40.4168, loc.first, 1e-6)
        assertEquals(-3.7038, loc.second, 1e-6)
        assertEquals(12.5, loc.third!!, 1e-6)
    }
}

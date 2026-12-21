package org.offark.app.community

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CommunityOpsTest {
    private val now = 1_000L

    private fun withBoard(): CommunityData = CommunityOps.addBoard(CommunityData(), "Huerto", listOf("Por hacer", "Hecho"))!!

    @Test fun aBoardHasItsOwnColumns() {
        val d = withBoard()
        val b = d.boards.single()
        assertEquals("Huerto", b.title)
        assertEquals(listOf("Por hacer", "Hecho"), b.columns.map { it.title })
        assertEquals(3, b.columns.map { it.id }.plus(b.id).toSet().size, "ids never repeat")
    }

    @Test fun columnsAreConfigurable() {
        var d = withBoard()
        val b = d.boards.single().id
        d = CommunityOps.addColumn(d, b, "Regar")!!
        val regar = d.boards.single().columns.last().id
        d = CommunityOps.renameColumn(d, b, regar, "Riego")!!
        d = CommunityOps.moveColumn(d, b, regar, left = true)!!
        assertEquals(listOf("Por hacer", "Riego", "Hecho"), d.boards.single().columns.map { it.title })
        assertNull(CommunityOps.moveColumn(d, b, d.boards.single().columns.first().id, left = true), "nothing to the left of the first")
    }

    @Test fun deletingAColumnKeepsItsCards() {
        var d = withBoard()
        val b = d.boards.single()
        val hecho = b.columns[1].id
        d = CommunityOps.addCard(d, b.id, hecho, "Tomates", "", "", "", "", "Ana", now)!!
        d = CommunityOps.deleteColumn(d, b.id, hecho)!!
        val nb = d.boards.single()
        assertEquals(1, nb.columns.size)
        assertEquals(nb.columns.single().id, nb.cards.single().column)
        assertNull(CommunityOps.deleteColumn(d, b.id, nb.columns.single().id), "the last column stays")
    }

    @Test fun cardsAreAddedEditedAndMoved() {
        var d = withBoard()
        val b = d.boards.single()
        d = CommunityOps.addCard(d, b.id, b.columns[0].id, "  Sembrar  ", "Lechugas\ncol", "Luis", "riego, urgente, riego", "2026-12-24", "Ana", now)!!
        val c = d.boards.single().cards.single()
        assertEquals("Sembrar", c.title)
        assertEquals("Lechugas\ncol", c.text)
        assertEquals(listOf("riego", "urgente"), c.labels)
        assertEquals("2026-12-24", c.due)
        d = CommunityOps.moveCard(d, b.id, c.id, b.columns[1].id, now + 1)!!
        assertEquals(b.columns[1].id, d.boards.single().cards.single().column)
        d = CommunityOps.editCard(d, b.id, c.id, "Sembrado", "", "", "", "mañana", null, now + 2)!!
        assertEquals("", d.boards.single().cards.single().due, "not a date: dropped")
        assertNull(CommunityOps.addCard(d, b.id, "nope", "x", "", "", "", "", "", now), "unknown column")
        assertNull(CommunityOps.addCard(d, b.id, b.columns[0].id, "   ", "", "", "", "", "", now), "empty title")
    }

    @Test fun noticeboardPostsRepliesAndPins() {
        var d = CommunityOps.addChannel(CommunityData(), "Avisos")!!
        val ch = d.channels.single().id
        d = CommunityOps.addPost(d, ch, "Agua en la plaza a las 18:00", "Ana", now)!!
        val p = d.channels.single().posts.single().id
        d = CommunityOps.reply(d, ch, p, "Gracias", "Luis", now + 1)!!
        d = CommunityOps.pin(d, ch, p)!!
        assertTrue(d.channels.single().posts.single().pinned)
        val r = d.channels.single().posts.single().replies.single().id
        d = CommunityOps.deletePost(d, ch, p, r)!!
        assertTrue(d.channels.single().posts.single().replies.isEmpty())
    }

    @Test fun controlCharactersAreDropped() {
        assertEquals("ab", CommunityOps.clean("a\u0000b", 10))
        assertEquals("a\nb", CommunityOps.clean("a\r\nb", 10, multiline = true))
        assertEquals("a b".take(2), CommunityOps.clean("a b", 2))
    }

    @Test fun survivesASaveAndLoad() {
        var d = withBoard()
        d = CommunityOps.addChannel(d, "Avisos")!!
        assertEquals(d, CommunityOps.decode(CommunityOps.encode(d)))
        assertEquals(CommunityData(), CommunityOps.decode("not json"))
    }
}

class CommunityWebTest {
    private class Repo(var d: CommunityData = CommunityData()) : CommunityRepo {
        var writes = 0
        override val data get() = d
        override fun update(change: (CommunityData) -> CommunityData?): CommunityUpdate {
            val n = change(d) ?: return CommunityUpdate.NO_CHANGE
            d = n; return CommunityUpdate.DONE
        }
        override fun allowWrite(remote: String, now: Long) = ++writes <= 30
    }

    private val key = "123456"
    private val token = "tok"

    private fun req(method: String, path: String, form: Map<String, String> = emptyMap(), admin: Boolean = false, name: String? = null) =
        CommunityRequest(method, path, emptyMap(), form, buildMap {
            if (admin) put("ofk_admin", CommunityWeb.adminCookie(key))
            if (name != null) put("ofk_name", CommunityWeb.encode(name))
        }, "es-ES,es;q=0.9", "192.168.1.5")

    private fun go(repo: Repo, r: CommunityRequest) = CommunityWeb.handle(r, repo, key, token, "es", 1_000L)!!

    @Test fun notOurs() {
        assertNull(CommunityWeb.handle(req("GET", "/l/"), Repo(), key, token, "es", 0))
        assertEquals("/c/", go(Repo(), req("GET", "/c")).location)
    }

    @Test fun onlyTheAdminCreates() {
        val repo = Repo()
        go(repo, req("POST", "/c/new", mapOf("t" to token, "a" to "board", "title" to "Huerto", "tpl" to "garden")))
        assertTrue(repo.d.boards.isEmpty())
        go(repo, req("POST", "/c/new", mapOf("t" to token, "a" to "board", "title" to "Huerto", "tpl" to "garden"), admin = true))
        assertEquals(listOf("Por hacer", "Sembrado", "Creciendo", "Cosechado"), repo.d.boards.single().columns.map { it.title })
    }

    @Test fun aFormWithoutTheTokenDoesNothing() {
        val repo = Repo()
        val r = go(repo, req("POST", "/c/new", mapOf("a" to "channel", "title" to "Avisos"), admin = true))
        assertEquals(303, r.code)
        assertTrue(r.location!!.contains("e=expired"))
        assertTrue(repo.d.channels.isEmpty())
    }

    @Test fun whatVisitorsWriteIsNeverHtml() {
        val repo = Repo(CommunityOps.addChannel(CommunityData(), "Avisos")!!)
        val ch = repo.d.channels.single().id
        go(repo, req("POST", "/c/t/$ch", mapOf("t" to token, "a" to "post", "text" to "<script>alert(1)</script>"), name = "<b>Ana</b>"))
        val html = go(repo, req("GET", "/c/t/$ch")).html
        assertFalse("<script>alert" in html)
        assertTrue("&lt;script&gt;" in html)
        assertTrue("&lt;b&gt;Ana&lt;/b&gt;" in html)
    }

    @Test fun anyoneAddsAndMovesCards() {
        val repo = Repo(CommunityOps.addBoard(CommunityData(), "Necesidades", listOf("Se necesita", "Hecho"))!!)
        val b = repo.d.boards.single()
        go(repo, req("POST", "/c/b/${b.id}", mapOf("t" to token, "a" to "card", "col" to b.columns[0].id, "title" to "Generador"), name = "Ana"))
        val card = repo.d.boards.single().cards.single()
        assertEquals("Ana", card.author)
        go(repo, req("POST", "/c/b/${b.id}", mapOf("t" to token, "a" to "move", "card" to card.id, "col" to b.columns[1].id)))
        assertEquals(b.columns[1].id, repo.d.boards.single().cards.single().column)
        // Deleting needs the admin key.
        go(repo, req("POST", "/c/b/${b.id}", mapOf("t" to token, "a" to "del_card", "card" to card.id)))
        assertEquals(1, repo.d.boards.single().cards.size)
    }

    @Test fun deletingABoardAsksForTheWord() {
        val repo = Repo(CommunityOps.addBoard(CommunityData(), "X", listOf("A"))!!)
        val b = repo.d.boards.single().id
        go(repo, req("POST", "/c/b/$b", mapOf("t" to token, "a" to "delete", "confirm" to "no"), admin = true))
        assertEquals(1, repo.d.boards.size)
        go(repo, req("POST", "/c/b/$b", mapOf("t" to token, "a" to "delete", "confirm" to "borrar"), admin = true))
        assertTrue(repo.d.boards.isEmpty())
    }

    @Test fun theAdminKeyGoesInACookieOnlyWhenRight() {
        val repo = Repo()
        assertTrue(go(repo, req("POST", "/c/admin", mapOf("t" to token, "key" to "000000"))).location!!.contains("admin_bad"))
        val ok = go(repo, req("POST", "/c/admin", mapOf("t" to token, "key" to key)))
        assertTrue(ok.cookies.single().startsWith("ofk_admin=${CommunityWeb.adminCookie(key)};"))
        // the key itself as the cookie is no longer an admin
        assertFalse(CommunityWeb.adminCookie(key) == key)
        assertTrue("HttpOnly" in ok.cookies.single() && "SameSite=Strict" in ok.cookies.single())
    }

    @Test fun theNameCookieOnlyReturnsToOurPages() {
        val r = go(Repo(), req("POST", "/c/name", mapOf("t" to token, "name" to "Ana", "back" to "//evil.example/")))
        assertEquals("/c/", r.location)
    }

    @Test fun aWriteLimitPerClient() {
        val repo = Repo(CommunityOps.addChannel(CommunityData(), "Avisos")!!)
        val ch = repo.d.channels.single().id
        repeat(30) { go(repo, req("POST", "/c/t/$ch", mapOf("t" to token, "a" to "post", "text" to "m$it"))) }
        val r = go(repo, req("POST", "/c/t/$ch", mapOf("t" to token, "a" to "post", "text" to "una más")))
        assertTrue(r.location!!.contains("too_fast"))
        assertEquals(30, repo.d.channels.single().posts.size)
    }

    @Test fun formsAndLanguages() {
        assertEquals(mapOf("a" to "b c", "ñ" to "é&"), CommunityWeb.parseForm("a=b+c&%C3%B1=%C3%A9%26"))
        assertEquals("100%", CommunityWeb.decode("100%"))
        assertEquals("pt", CommunityText.pick("pt-BR,pt;q=0.9,en;q=0.8", "es"))
        assertEquals("es", CommunityText.pick("ja", "es"))
        assertNotNull(CommunityText.t("fr", "boards"))
    }
}

class CommunityCopyTest {
    @Test fun onlyACommunityFileIsRestored() {
        val d = CommunityOps.addChannel(CommunityData(), "Avisos")!!
        assertEquals(d, CommunityOps.decodeCopy(CommunityOps.encode(d)))
        assertNull(CommunityOps.decodeCopy("{\"format\":1,\"items\":[]}"), "another JSON (a pack index) is not a copy")
        assertNull(CommunityOps.decodeCopy("hola"))
        assertNull(CommunityOps.decodeCopy(""))
    }
}

package org.offark.app.community

import org.offark.app.messages.toHex

/*
 * The community pages (F80) for any browser on the sharing phone's Wi-Fi, under "/c/". Plain HTML forms, no
 * script: they work in any browser, old ones too. Every POST answers with a redirect (303) so reloading never
 * repeats it. Nothing a visitor writes is ever sent as HTML: everything goes through [esc].
 *
 * Who may do what: anyone reads, writes messages and replies, adds, edits and moves cards; creating, setting up,
 * pinning and deleting need the admin key shown on the sharing phone (kept in a cookie once typed). Every form
 * carries the server run's token (a page from another site, or from before a restart, cannot post), and each
 * client has a write limit per minute ([CommunityRepo.allowWrite]).
 */

/** What the pages need from the phone: the data, saving, and the write limit. Thread-safe on the platform side. */
enum class CommunityUpdate { DONE, NO_CHANGE, FULL }

interface CommunityRepo {
    val data: CommunityData
    /** Applies [change] atomically and saves it. */
    fun update(change: (CommunityData) -> CommunityData?): CommunityUpdate
    /** At most a few writes a minute per client address. */
    fun allowWrite(remote: String, now: Long): Boolean
}

class CommunityRequest(
    val method: String,
    /** Path under the server, percent-encoded, without the query. */
    val path: String,
    val query: Map<String, String>,
    val form: Map<String, String>,
    val cookies: Map<String, String>,
    val acceptLanguage: String?,
    val remote: String,
)

class CommunityReply(val code: Int, val html: String, val location: String? = null, val cookies: List<String> = emptyList())

object CommunityWeb {
    const val PREFIX = "/c/"
    private const val COOKIE_NAME = "ofk_name"
    private const val COOKIE_ADMIN = "ofk_admin"

    /**
     * The admin cookie is not the key itself (6 digits, which every GET would let anyone on the Wi-Fi try without a
     * limit) but a value derived from it with a secret of this run, given only after a right POST /admin, which is
     * rate-limited. A new key, or a new run, makes old cookies worthless.
     */
    private val session: ByteArray by lazy {
        runCatching { org.offark.app.messages.LxCrypto.randomBytes(32) }.getOrNull() ?: kotlin.random.Random.nextBytes(32)
    }

    internal fun adminCookie(adminKey: String): String {
        val mac = runCatching { org.offark.app.messages.LxCrypto.hmacSha256(session, adminKey.encodeToByteArray()) }.getOrNull()
            ?: (session + adminKey.encodeToByteArray()).contentHashCode().toString().encodeToByteArray()
        return mac.toHex()
    }

    private fun sameText(a: String?, b: String): Boolean {
        if (a == null || a.length != b.length) return false
        var d = 0
        for (i in b.indices) d = d or (a[i].code xor b[i].code)
        return d == 0
    }

    /** "/c…" or null when the address is not a community page. */
    fun handle(r: CommunityRequest, repo: CommunityRepo, adminKey: String, token: String, hostLang: String, now: Long): CommunityReply? {
        if (r.path == "/c") return CommunityReply(303, "", PREFIX)
        if (!r.path.startsWith(PREFIX)) return null
        val lang = CommunityText.pick(r.acceptLanguage, hostLang)
        val ctx = Ctx(lang, repo, r, adminKey, token, now)
        val parts = r.path.removePrefix(PREFIX).trimEnd('/').split('/').filter { it.isNotEmpty() }.map { decode(it) }
        return if (r.method == "POST") post(ctx, parts) else get(ctx, parts)
    }

    private class Ctx(val lang: String, val repo: CommunityRepo, val r: CommunityRequest, val adminKey: String, val token: String, val now: Long) {
        fun t(k: String) = CommunityText.t(lang, k)
        val name: String = CommunityOps.clean(r.cookies[COOKIE_NAME]?.let { decode(it) }, CommunityLimits.NAME)
        val admin: Boolean = adminKey.isNotEmpty() && sameText(r.cookies[COOKIE_ADMIN], adminCookie(adminKey))
        val author: String get() = name.ifEmpty { t("anon") }
        fun f(k: String) = r.form[k]
    }

    // ------------------------------------------------------------------ GET
    private fun get(c: Ctx, p: List<String>): CommunityReply {
        val d = c.repo.data
        return when {
            p.isEmpty() -> ok(c, c.t("title"), home(c, d, c.r.query["e"]))
            p.size == 2 && p[0] == "b" -> d.boards.firstOrNull { it.id == p[1] }?.let { ok(c, it.title, board(c, it, c.r.query["e"])) } ?: missing(c)
            p.size == 3 && p[0] == "b" && p[2] == "config" && c.admin -> d.boards.firstOrNull { it.id == p[1] }?.let { ok(c, it.title, boardConfig(c, it)) } ?: missing(c)
            p.size == 4 && p[0] == "b" && p[2] == "card" -> d.boards.firstOrNull { it.id == p[1] }?.let { b ->
                b.cards.firstOrNull { it.id == p[3] }?.let { ok(c, it.title, cardEdit(c, b, it)) }
            } ?: missing(c)
            p.size == 2 && p[0] == "t" -> d.channels.firstOrNull { it.id == p[1] }?.let { ok(c, it.title, channel(c, it, c.r.query["e"])) } ?: missing(c)
            p.size == 3 && p[0] == "t" && p[2] == "config" && c.admin -> d.channels.firstOrNull { it.id == p[1] }?.let { ok(c, it.title, channelConfig(c, it)) } ?: missing(c)
            else -> missing(c)
        }
    }

    // ------------------------------------------------------------------ POST
    private fun post(c: Ctx, p: List<String>): CommunityReply {
        val back = backOf(p)
        if (c.f("t") != c.token) return see(back, "expired")
        when {
            p == listOf("name") -> {
                val n = CommunityOps.clean(c.f("name"), CommunityLimits.NAME)
                return CommunityReply(303, "", safeBack(c.f("back")), listOf(cookie(COOKIE_NAME, encode(n), n.isEmpty())))
            }
            p == listOf("admin") -> {
                val k = c.f("key")?.trim().orEmpty()
                if (k.isEmpty()) return CommunityReply(303, "", PREFIX, listOf(cookie(COOKIE_ADMIN, "", true)))
                if (!c.repo.allowWrite(c.r.remote, c.now)) return see(PREFIX, "too_fast")
                return if (k == c.adminKey) CommunityReply(303, "", PREFIX, listOf(cookie(COOKIE_ADMIN, adminCookie(k), false))) else see(PREFIX, "admin_bad")
            }
        }
        if (!c.repo.allowWrite(c.r.remote, c.now)) return see(back, "too_fast")
        val a = c.f("a")
        val change: ((CommunityData) -> CommunityData?)? = when {
            p == listOf("new") && c.admin -> when (a) {
                "board" -> { d -> CommunityOps.addBoard(d, c.f("title").orEmpty(), CTemplate.of(c.f("tpl")).columns.map { c.t(it) }) }
                "channel" -> { d -> CommunityOps.addChannel(d, c.f("title").orEmpty()) }
                else -> null
            }
            p.size == 2 && p[0] == "b" -> {
                val b = p[1]
                when (a) {
                    "card" -> { d -> CommunityOps.addCard(d, b, c.f("col").orEmpty(), c.f("title").orEmpty(), c.f("text").orEmpty(), c.f("who").orEmpty(), c.f("labels").orEmpty(), c.f("due").orEmpty(), c.author, c.now) }
                    "move" -> { d -> CommunityOps.moveCard(d, b, c.f("card").orEmpty(), c.f("col").orEmpty(), c.now) }
                    "edit" -> { d -> CommunityOps.editCard(d, b, c.f("card").orEmpty(), c.f("title").orEmpty(), c.f("text").orEmpty(), c.f("who").orEmpty(), c.f("labels").orEmpty(), c.f("due").orEmpty(), c.f("col"), c.now) }
                    "del_card" -> if (c.admin) { d -> CommunityOps.deleteCard(d, b, c.f("card").orEmpty()) } else null
                    "rename" -> if (c.admin) { d -> CommunityOps.renameBoard(d, b, c.f("title").orEmpty()) } else null
                    "board_up", "board_down" -> if (c.admin) { d -> CommunityOps.moveBoard(d, b, a == "board_up") } else null
                    "col_add" -> if (c.admin) { d -> CommunityOps.addColumn(d, b, c.f("title").orEmpty()) } else null
                    "col_rename" -> if (c.admin) { d -> CommunityOps.renameColumn(d, b, c.f("col").orEmpty(), c.f("title").orEmpty()) } else null
                    "col_left", "col_right" -> if (c.admin) { d -> CommunityOps.moveColumn(d, b, c.f("col").orEmpty(), a == "col_left") } else null
                    "col_del" -> if (c.admin) { d -> CommunityOps.deleteColumn(d, b, c.f("col").orEmpty()) } else null
                    "delete" -> if (c.admin && confirmed(c)) { d -> CommunityOps.deleteBoard(d, b) } else null
                    else -> null
                }
            }
            p.size == 2 && p[0] == "t" -> {
                val ch = p[1]
                when (a) {
                    "post" -> { d -> CommunityOps.addPost(d, ch, c.f("text").orEmpty(), c.author, c.now) }
                    "reply" -> { d -> CommunityOps.reply(d, ch, c.f("post").orEmpty(), c.f("text").orEmpty(), c.author, c.now) }
                    "pin" -> if (c.admin) { d -> CommunityOps.pin(d, ch, c.f("post").orEmpty()) } else null
                    "del" -> if (c.admin) { d -> CommunityOps.deletePost(d, ch, c.f("post").orEmpty(), c.f("reply")?.takeIf { it.isNotEmpty() }) } else null
                    "rename" -> if (c.admin) { d -> CommunityOps.renameChannel(d, ch, c.f("title").orEmpty()) } else null
                    "chan_up", "chan_down" -> if (c.admin) { d -> CommunityOps.moveChannel(d, ch, a == "chan_up") } else null
                    "delete" -> if (c.admin && confirmed(c)) { d -> CommunityOps.deleteChannel(d, ch) } else null
                    else -> null
                }
            }
            else -> null
        }
        if (change == null) return see(back, null)
        val result = c.repo.update(change)
        val config = a != null && (a.startsWith("col_") || a.startsWith("board_") || a.startsWith("chan_") || a == "rename")
        val target = when {
            a == "delete" && result == CommunityUpdate.DONE -> PREFIX
            p == listOf("new") -> PREFIX
            config && p.size == 2 -> "$PREFIX${p[0]}/${encode(p[1])}/config"
            else -> back
        }
        return see(target, if (result == CommunityUpdate.FULL) "full" else null)
    }

    private fun confirmed(c: Ctx) = c.f("confirm")?.trim()?.uppercase() == c.t("confirm_word")

    private fun backOf(p: List<String>): String = if (p.size >= 2 && (p[0] == "b" || p[0] == "t")) "$PREFIX${p[0]}/${encode(p[1])}" else PREFIX

    /** Only our own pages, never another site. */
    private fun safeBack(b: String?): String = b?.takeIf { it.startsWith(PREFIX) && "//" !in it && it.all { ch -> ch > ' ' } } ?: PREFIX

    private fun see(to: String, error: String?) = CommunityReply(303, "", if (error == null) to else "$to?e=$error")

    private fun cookie(name: String, value: String, clear: Boolean) =
        "$name=$value; Path=/c/; SameSite=Strict; HttpOnly" + if (clear) "; Max-Age=0" else "; Max-Age=31536000"

    // ------------------------------------------------------------------ pages
    private fun home(c: Ctx, d: CommunityData, e: String?) = buildString {
        append("<h1>").append(esc(c.t("title"))).append("</h1>")
        error(c, e)
        append("<p class=s>").append(esc(c.t("intro"))).append("</p>")
        append("<form method=post action=\"${PREFIX}name\" class=row>").append(tok(c))
        append("<input type=hidden name=back value=\"$PREFIX\">")
        append("<label>").append(esc(c.t("your_name"))).append(" <input name=name maxlength=${CommunityLimits.NAME} value=\"").append(esc(c.name)).append("\"></label>")
        append("<button>").append(esc(c.t("save"))).append("</button></form>")
        append("<p class=s>").append(esc(c.t("name_hint"))).append("</p>")

        append("<h2>📌 ").append(esc(c.t("channels"))).append("</h2>")
        if (d.channels.isEmpty()) append("<p class=s>").append(esc(c.t("none_yet"))).append("</p>")
        append("<ul class=list>")
        for (ch in d.channels) {
            append("<li><a href=\"${PREFIX}t/${encode(ch.id)}\">").append(esc(ch.title)).append("</a> <span class=s>")
                .append(esc((if (ch.posts.size == 1) c.t("posts_1") else c.t("posts_n").replace("%d", ch.posts.size.toString())))).append("</span></li>")
        }
        append("</ul>")
        if (c.admin) {
            append("<form method=post action=\"${PREFIX}new\" class=box>").append(tok(c)).append("<input type=hidden name=a value=channel>")
            append("<b>").append(esc(c.t("new_channel"))).append("</b><br><input name=title required maxlength=${CommunityLimits.TITLE} placeholder=\"").append(esc(c.t("name_field"))).append("\"> ")
            append("<button>").append(esc(c.t("create"))).append("</button></form>")
        }

        append("<h2>🗂️ ").append(esc(c.t("boards"))).append("</h2>")
        if (d.boards.isEmpty()) append("<p class=s>").append(esc(c.t("none_yet"))).append("</p>")
        append("<ul class=list>")
        for (b in d.boards) {
            append("<li><a href=\"${PREFIX}b/${encode(b.id)}\">").append(esc(b.title)).append("</a> <span class=s>")
                .append(esc((if (b.cards.size == 1) c.t("cards_1") else c.t("cards_n").replace("%d", b.cards.size.toString())))).append("</span></li>")
        }
        append("</ul>")
        if (c.admin) {
            append("<form method=post action=\"${PREFIX}new\" class=box>").append(tok(c)).append("<input type=hidden name=a value=board>")
            append("<b>").append(esc(c.t("new_board"))).append("</b><br><input name=title required maxlength=${CommunityLimits.TITLE} placeholder=\"").append(esc(c.t("name_field"))).append("\"><br>")
            append("<label>").append(esc(c.t("template"))).append(" <select name=tpl>")
            for (tp in CTemplate.entries) {
                val cols = tp.columns.joinToString(" · ") { c.t(it) }
                append("<option value=${tp.key}>").append(esc(c.t("tpl_" + tp.key) + " (" + cols + ")")).append("</option>")
            }
            append("</select></label> <button>").append(esc(c.t("create"))).append("</button></form>")
        }

        append("<hr><details><summary>").append(esc(c.t("admin"))).append("</summary>")
        if (c.admin) {
            append("<p>").append(esc(c.t("admin_on"))).append("</p>")
            append("<form method=post action=\"${PREFIX}admin\">").append(tok(c)).append("<input type=hidden name=key value=\"\"><button>").append(esc(c.t("admin_off"))).append("</button></form>")
        } else {
            append("<p class=s>").append(esc(c.t("admin_hint"))).append("</p>")
            append("<form method=post action=\"${PREFIX}admin\" class=row>").append(tok(c))
            append("<label>").append(esc(c.t("admin_key"))).append(" <input name=key inputmode=numeric autocomplete=off maxlength=20></label> <button>").append(esc(c.t("admin"))).append("</button></form>")
        }
        append("</details>")
        append("<p class=s><a href=\"/\">").append(esc(c.t("from_phone"))).append("</a></p>")
    }

    private fun board(c: Ctx, b: CBoard, e: String?) = buildString {
        val action = "${PREFIX}b/${encode(b.id)}"
        append("<p><a href=\"$PREFIX\">").append(esc(c.t("back"))).append("</a>")
        if (c.admin) append(" · <a href=\"$action/config\">⚙️ ").append(esc(c.t("configure"))).append("</a>")
        append("</p><h1>").append(esc(b.title)).append("</h1>")
        error(c, e)
        append("<div class=cols>")
        for (col in b.columns) {
            val cards = b.cards.filter { it.column == col.id }
            append("<section class=col><h2>").append(esc(col.title)).append(" <span class=s>").append(cards.size).append("</span></h2>")
            for (card in cards) {
                append("<article class=card><a class=ct href=\"$action/card/${encode(card.id)}\">").append(esc(card.title)).append("</a>")
                if (card.labels.isNotEmpty()) {
                    append("<div>")
                    card.labels.forEach { l -> append("<span class=lb style=\"background:${labelColor(l)}\">").append(esc(l)).append("</span> ") }
                    append("</div>")
                }
                if (card.text.isNotEmpty()) append("<p>").append(esc(card.text.take(240)).replace("\n", "<br>")).append(if (card.text.length > 240) "…" else "").append("</p>")
                val meta = listOfNotNull(card.who.takeIf { it.isNotEmpty() }?.let { "👤 " + it }, card.due.takeIf { it.isNotEmpty() }?.let { "📅 " + it })
                if (meta.isNotEmpty()) append("<p class=s>").append(esc(meta.joinToString(" · "))).append("</p>")
                if (b.columns.size > 1) {
                    append("<form method=post action=\"$action\" class=mv>").append(tok(c)).append("<input type=hidden name=a value=move><input type=hidden name=card value=\"").append(esc(card.id)).append("\">")
                    append("<select name=col aria-label=\"").append(esc(c.t("column"))).append("\">")
                    for (o in b.columns) append("<option value=\"").append(esc(o.id)).append("\"").append(if (o.id == col.id) " selected" else "").append(">").append(esc(o.title)).append("</option>")
                    append("</select> <button>").append(esc(c.t("move"))).append("</button></form>")
                }
                append("</article>")
            }
            append("<details class=add><summary>＋ ").append(esc(c.t("add_card"))).append("</summary>")
            append("<form method=post action=\"$action\">").append(tok(c)).append("<input type=hidden name=a value=card><input type=hidden name=col value=\"").append(esc(col.id)).append("\">")
            cardFields(c, null)
            append("<button>").append(esc(c.t("add_card"))).append("</button></form></details>")
            append("</section>")
        }
        append("</div>")
    }

    private fun StringBuilder.cardFields(c: Ctx, card: CCard?) {
        append("<label>").append(esc(c.t("card_title"))).append("<input name=title required maxlength=${CommunityLimits.TITLE} value=\"").append(esc(card?.title ?: "")).append("\"></label>")
        append("<label>").append(esc(c.t("card_text"))).append("<textarea name=text rows=3 maxlength=${CommunityLimits.TEXT}>").append(esc(card?.text ?: "")).append("</textarea></label>")
        append("<label>").append(esc(c.t("card_who"))).append("<input name=who maxlength=${CommunityLimits.NAME} value=\"").append(esc(card?.who ?: "")).append("\"></label>")
        append("<label>").append(esc(c.t("card_labels"))).append("<input name=labels value=\"").append(esc(card?.labels?.joinToString(", ") ?: "")).append("\"></label>")
        append("<label>").append(esc(c.t("card_due"))).append("<input type=date name=due value=\"").append(esc(card?.due ?: "")).append("\"></label>")
    }

    private fun cardEdit(c: Ctx, b: CBoard, card: CCard) = buildString {
        val action = "${PREFIX}b/${encode(b.id)}"
        append("<p><a href=\"$action\">").append(esc(c.t("back"))).append("</a></p><h1>").append(esc(card.title)).append("</h1>")
        append("<p class=s>").append(esc(c.t("by") + " " + card.author.ifEmpty { c.t("anon") })).append("</p>")
        append("<form method=post action=\"$action\" class=box>").append(tok(c)).append("<input type=hidden name=a value=edit><input type=hidden name=card value=\"").append(esc(card.id)).append("\">")
        cardFields(c, card)
        append("<label>").append(esc(c.t("column"))).append("<select name=col>")
        for (o in b.columns) append("<option value=\"").append(esc(o.id)).append("\"").append(if (o.id == card.column) " selected" else "").append(">").append(esc(o.title)).append("</option>")
        append("</select></label><button>").append(esc(c.t("save"))).append("</button></form>")
        if (c.admin) {
            append("<form method=post action=\"$action\">").append(tok(c)).append("<input type=hidden name=a value=del_card><input type=hidden name=card value=\"").append(esc(card.id)).append("\">")
            append("<button class=danger>").append(esc(c.t("delete"))).append("</button></form>")
        }
    }

    private fun boardConfig(c: Ctx, b: CBoard) = buildString {
        val action = "${PREFIX}b/${encode(b.id)}"
        append("<p><a href=\"$action\">").append(esc(c.t("back"))).append("</a></p><h1>⚙️ ").append(esc(b.title)).append("</h1>")
        append(form(c, action, "rename", "<input name=title required maxlength=${CommunityLimits.TITLE} value=\"${esc(b.title)}\"> <button>${esc(c.t("rename"))}</button>"))
        append("<p>").append(form(c, action, "board_up", "<button>${c.t("up")}</button>", inline = true)).append(form(c, action, "board_down", "<button>${c.t("down")}</button>", inline = true)).append("</p>")
        append("<h2>").append(esc(c.t("column"))).append("</h2><p class=s>").append(esc(c.t("col_delete_note"))).append("</p>")
        for (col in b.columns) {
            val id = "<input type=hidden name=col value=\"${esc(col.id)}\">"
            append("<div class=cfg>")
            append(form(c, action, "col_rename", id + "<input name=title required maxlength=${CommunityLimits.TITLE} value=\"${esc(col.title)}\"> <button>${esc(c.t("rename"))}</button>", inline = true))
            append(form(c, action, "col_left", id + "<button>${c.t("left")}</button>", inline = true))
            append(form(c, action, "col_right", id + "<button>${c.t("right")}</button>", inline = true))
            if (b.columns.size > 1) append(form(c, action, "col_del", id + "<button class=danger>${esc(c.t("delete"))}</button>", inline = true))
            append("</div>")
        }
        append(form(c, action, "col_add", "<input name=title required maxlength=${CommunityLimits.TITLE} placeholder=\"${esc(c.t("name_field"))}\"> <button>${esc(c.t("add_column"))}</button>"))
        append("<hr>").append(form(c, action, "delete", "<label>${esc(c.t("confirm"))} <input name=confirm autocomplete=off></label> <button class=danger>${esc(c.t("delete_board"))}</button>"))
    }

    private fun channel(c: Ctx, ch: CChannel, e: String?) = buildString {
        val action = "${PREFIX}t/${encode(ch.id)}"
        append("<p><a href=\"$PREFIX\">").append(esc(c.t("back"))).append("</a>")
        if (c.admin) append(" · <a href=\"$action/config\">⚙️ ").append(esc(c.t("configure"))).append("</a>")
        append("</p><h1>").append(esc(ch.title)).append("</h1>")
        error(c, e)
        append("<form method=post action=\"$action\" class=box>").append(tok(c)).append("<input type=hidden name=a value=post>")
        append("<label>").append(esc(c.t("write"))).append("<textarea name=text rows=3 required maxlength=${CommunityLimits.TEXT}></textarea></label>")
        append("<button>").append(esc(c.t("publish"))).append("</button> <span class=s>").append(esc(c.author)).append("</span></form>")
        if (ch.posts.isEmpty()) append("<p class=s>").append(esc(c.t("empty_channel"))).append("</p>")
        // Pinned first, then the newest first.
        for (p in ch.posts.sortedWith(compareByDescending<CPost> { it.pinned }.thenByDescending { it.time })) {
            append("<article class=post>")
            if (p.pinned) append("<p class=pin>").append(esc(c.t("pinned"))).append("</p>")
            append("<p class=s>").append(esc(p.author.ifEmpty { c.t("anon") })).append(" · ").append(esc(time(p.time, c.lang))).append("</p>")
            append("<p>").append(esc(p.text).replace("\n", "<br>")).append("</p>")
            for (rp in p.replies) {
                append("<div class=reply><p class=s>").append(esc(rp.author.ifEmpty { c.t("anon") })).append(" · ").append(esc(time(rp.time, c.lang))).append("</p><p>")
                    .append(esc(rp.text).replace("\n", "<br>")).append("</p>")
                if (c.admin) append(form(c, action, "del", "<input type=hidden name=post value=\"${esc(p.id)}\"><input type=hidden name=reply value=\"${esc(rp.id)}\"><button class=danger>${esc(c.t("delete"))}</button>", inline = true))
                append("</div>")
            }
            append("<details><summary>").append(esc(c.t("reply"))).append("</summary>")
            append(form(c, action, "reply", "<input type=hidden name=post value=\"${esc(p.id)}\"><textarea name=text rows=2 required maxlength=${CommunityLimits.TEXT}></textarea><button>${esc(c.t("reply"))}</button>"))
            append("</details>")
            if (c.admin) {
                append("<p>")
                append(form(c, action, "pin", "<input type=hidden name=post value=\"${esc(p.id)}\"><button>${esc(c.t(if (p.pinned) "unpin" else "pin"))}</button>", inline = true))
                append(form(c, action, "del", "<input type=hidden name=post value=\"${esc(p.id)}\"><button class=danger>${esc(c.t("delete"))}</button>", inline = true))
                append("</p>")
            }
            append("</article>")
        }
    }

    private fun channelConfig(c: Ctx, ch: CChannel) = buildString {
        val action = "${PREFIX}t/${encode(ch.id)}"
        append("<p><a href=\"$action\">").append(esc(c.t("back"))).append("</a></p><h1>⚙️ ").append(esc(ch.title)).append("</h1>")
        append(form(c, action, "rename", "<input name=title required maxlength=${CommunityLimits.TITLE} value=\"${esc(ch.title)}\"> <button>${esc(c.t("rename"))}</button>"))
        append("<p>").append(form(c, action, "chan_up", "<button>${c.t("up")}</button>", inline = true)).append(form(c, action, "chan_down", "<button>${c.t("down")}</button>", inline = true)).append("</p>")
        append("<hr>").append(form(c, action, "delete", "<label>${esc(c.t("confirm"))} <input name=confirm autocomplete=off></label> <button class=danger>${esc(c.t("delete_channel"))}</button>"))
    }

    private fun form(c: Ctx, action: String, a: String, inner: String, inline: Boolean = false) =
        "<form method=post action=\"$action\"${if (inline) " class=in" else ""}>${tok(c)}<input type=hidden name=a value=$a>$inner</form>"

    private fun tok(c: Ctx) = "<input type=hidden name=t value=\"${esc(c.token)}\">"

    private fun StringBuilder.error(c: Ctx, e: String?) {
        val key = e?.takeIf { it in setOf("too_fast", "full", "expired", "admin_bad") } ?: return
        append("<p class=err>").append(esc(c.t(key))).append("</p>")
    }

    private fun missing(c: Ctx) = ok(c, c.t("title"), "<p><a href=\"$PREFIX\">${esc(c.t("back"))}</a></p><p>${esc(c.t("not_found"))}</p>", 404)

    private fun ok(c: Ctx, title: String, body: String, code: Int = 200) = CommunityReply(code, page(c.lang, title, body))

    /** Date and time on the sharing phone's clock, in the visitor's language. */
    private fun time(ms: Long, lang: String): String = org.offark.app.platform.formatDateTime(ms, lang)

    /** A soft colour for a label, always the same for the same name. */
    fun labelColor(label: String): String {
        var h = 0
        for (ch in label.lowercase()) h = (h * 31 + ch.code) and 0x7fffffff
        return "hsl(${h % 360} 70% 82%)"
    }

    fun page(lang: String, title: String, body: String) = """<!DOCTYPE html>
<html lang="$lang"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>${esc(title)} · OffArk</title><style>$CSS</style></head><body><main>$body</main></body></html>"""

    private const val CSS = """
:root{color-scheme:light dark;--bg:#f6f7f8;--fg:#14181c;--mut:#5b6670;--card:#fff;--line:#d5dbe0;--acc:#0f6e74;--err:#b3261e}
@media (prefers-color-scheme:dark){:root{--bg:#0f1417;--fg:#e8eef2;--mut:#9aa7b1;--card:#1b2328;--line:#2e3a41;--acc:#5ec4c9;--err:#ff8a80}}
*{box-sizing:border-box}body{margin:0;background:var(--bg);color:var(--fg);font:16px/1.45 system-ui,sans-serif}
main{max-width:1100px;margin:0 auto;padding:12px 14px 40px}a{color:var(--acc)}h1{font-size:1.5em;margin:.3em 0}h2{font-size:1.1em;margin:1em 0 .4em}
.s{color:var(--mut);font-size:.9em}.err{color:var(--err);font-weight:600}
input,textarea,select,button{font:inherit;padding:8px 10px;border-radius:8px;border:1px solid var(--line);background:var(--card);color:var(--fg);max-width:100%}
button{background:var(--acc);color:#fff;border:0;font-weight:600;min-height:40px;cursor:pointer}button.danger{background:var(--err)}
label{display:block;margin:.4em 0}label input,label textarea,label select{display:block;width:100%;margin-top:3px}
.row label{display:inline-block}.row label input{display:inline-block;width:auto}
.box,.card,.post{background:var(--card);border:1px solid var(--line);border-radius:12px;padding:10px 12px;margin:8px 0}
.list{padding-left:1.1em}.list li{margin:.35em 0}
.cols{display:flex;gap:12px;overflow-x:auto;scroll-snap-type:x mandatory;padding-bottom:8px}
.col{flex:0 0 min(86vw,300px);scroll-snap-align:start;background:rgba(127,127,127,.08);border-radius:12px;padding:8px}
.card p{margin:.3em 0}.ct{font-weight:600;text-decoration:none;display:block}
.lb{display:inline-block;color:#1b1b1b;border-radius:10px;padding:1px 8px;font-size:.8em;margin:2px 0}
.mv{display:flex;gap:6px;margin-top:6px}.mv select{flex:1}.in{display:inline-block;margin:0 6px 6px 0}
.cfg{border-top:1px solid var(--line);padding:6px 0}.reply{border-left:3px solid var(--line);padding-left:10px;margin:6px 0 6px 8px}
.pin{color:var(--acc);font-weight:600;margin:0}details summary{cursor:pointer;color:var(--acc);margin:.3em 0}
"""

    // ------------------------------------------------------------------ helpers
    fun esc(s: String): String = buildString(s.length) {
        for (ch in s) when (ch) {
            '<' -> append("&lt;"); '>' -> append("&gt;"); '&' -> append("&amp;"); '"' -> append("&quot;"); '\'' -> append("&#39;")
            else -> append(ch)
        }
    }

    /** Percent-encoding for a path segment or a cookie value (UTF-8). */
    fun encode(s: String): String = buildString {
        for (b in s.encodeToByteArray()) {
            val c = b.toInt() and 0xff
            if (c.toChar().isLetterOrDigit() && c < 128 || c.toChar() in "-_.~") append(c.toChar())
            else append('%').append("0123456789ABCDEF"[c shr 4]).append("0123456789ABCDEF"[c and 15])
        }
    }

    /** Percent-decoding (UTF-8), "+" as a space when [form]; a broken escape is kept as text. */
    fun decode(s: String, form: Boolean = false): String {
        val out = ArrayList<Byte>(s.length)
        var i = 0
        while (i < s.length) {
            val ch = s[i]
            if (ch == '%' && i + 3 <= s.length) {
                val v = s.substring(i + 1, i + 3).toIntOrNull(16)
                if (v != null) { out += v.toByte(); i += 3; continue }
            }
            if (ch == '+' && form) out += ' '.code.toByte() else ch.toString().encodeToByteArray().forEach { out += it }
            i++
        }
        return out.toByteArray().decodeToString()
    }

    /** "a=1&b=2" (an urlencoded form or a query) as a map; the first value of a repeated key wins. */
    fun parseForm(s: String?): Map<String, String> {
        if (s.isNullOrEmpty()) return emptyMap()
        val m = LinkedHashMap<String, String>()
        for (pair in s.split('&')) {
            if (pair.isEmpty()) continue
            val k = decode(pair.substringBefore('='), true)
            val v = decode(pair.substringAfter('=', ""), true)
            if (k !in m) m[k] = v
        }
        return m
    }

    fun parseCookies(header: String?): Map<String, String> =
        (header ?: "").split(';').mapNotNull { p -> p.indexOf('=').takeIf { it > 0 }?.let { p.substring(0, it).trim() to p.substring(it + 1).trim() } }.toMap()
}

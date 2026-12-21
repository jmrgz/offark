package org.offark.app.messages

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.offark.app.mesh.Envelope
import org.offark.app.mesh.MeshCompose
import org.offark.app.mesh.MeshDay
import org.offark.app.mesh.MeshSettings
import org.offark.app.mesh.MuleBox
import org.offark.app.mesh.Receipts
import org.offark.app.mesh.Sketch
import org.offark.app.platform.KeyValueStore
import org.offark.app.platform.SecurePlanStore
import org.offark.app.platform.nowMillis

/*
 * Messages state: identity, contacts, inbox, sent, and messages carried for others ("mule").
 * Everything is one JSON document kept in SecurePlanStore (AES-256-GCM with a Keystore key on
 * Android), so "Borrar mis datos" (Settings) wipes it together with the plans.
 */

enum class MsgKind(val code: String) {
    TEXT("text"), OK("org.offark.ok"), SOS("org.offark.sos"),
    /** A place from "mis puntos" (F5b / M2c): FIELD_CUSTOM_DATA holds a [SharedPoint]. */
    POINT("org.offark.point"),
    /** A sentinel's alarm sent by the mesh because its guard was out of reach (F45); older apps show the text. */
    SENTINEL("org.offark.sentinel");

    companion object { fun of(code: String?) = entries.firstOrNull { it.code == code } ?: TEXT }
}

@Serializable
data class Contact(val address: String, val publicKey: String, val name: String, val added: Long)

@Serializable
data class InboxItem(
    val id: String,
    val from: String,
    /** true = signature checked; false = bad signature; null = sender not in contacts. */
    val verified: Boolean?,
    val sentAt: Long,
    val receivedAt: Long,
    val kind: String,
    val text: String,
    val title: String = "",
    val lat: Double? = null,
    val lon: Double? = null,
    val accuracyM: Double? = null,
    val expires: Long? = null,
    val read: Boolean = false,
    /**
     * F6e: the sender's public key (hex) when the message carried it (CUSTOM_META "pk", OffArk) and its
     * address and signature check out with it. Lets me add an unknown sender as a contact and reply.
     */
    val senderKey: String? = null,
    /** A shared place ([MsgKind.POINT]). */
    val point: SharedPoint? = null,
)

@Serializable
data class SentItem(
    val id: String,
    val to: String,
    val kind: String,
    val text: String,
    val sentAt: Long,
    val uri: String,
    val expires: Long,
    /**
     * Times someone took this message: the sender confirmed a QR scan (v1), or a mesh encounter
     * completed after giving it to a phone (docs/DISENO_MESH.md §4).
     */
    val handed: Int = 0,
    val handedAt: Long? = null,
    // Mesh (docs/DISENO_MESH.md §3.4, §4). Absent in messages written before the mesh.
    /** LXMF transient id = SHA-256 of the paper bytes (hex). */
    val tid: String? = null,
    /** Envelope: days since 2020-01-01 and lifetime in days. */
    val createdDay: Int? = null,
    val ttlDays: Int? = null,
    /** Receipt secret hidden in the message (hex); null = no receipt asked. */
    val ackSecret: String? = null,
    /** Anonymous counter (hex, 16 bytes): "en unos N móviles" ([org.offark.app.mesh.Sketch.estimate]). */
    val sketch: String? = null,
    /** When the receipt arrived (delivered). */
    val deliveredAt: Long? = null,
)

/**
 * A message for someone else: we only hold the encrypted bytes ([uri] = `lxm://` + paper bytes).
 * The envelope fields (docs/DISENO_MESH.md §3.4) are absent in items stored before the mesh; such
 * items keep their old lifetime ([expires]).
 */
@Serializable
data class CarriedItem(
    val tid: String,
    val dest: String,
    val uri: String,
    val receivedAt: Long,
    val expires: Long,
    val createdDay: Int? = null,
    val ttlDays: Int? = null,
    val hops: Int = 0,
    val ackHash: String? = null,
    val sketch: String? = null,
    val stamp: String? = null,
    /** Size of the envelope in bytes (what the quota counts). */
    val bytes: Int? = null,
    /** Mesh encounters that took it from us. */
    val handed: Int = 0,
)

/** A notice of the Tablón (F11) held for the mesh: the encoded envelope (hex) and its id (hex). */
@Serializable
data class BoardItem(val id: String, val env: String, val receivedAt: Long, val own: Boolean = false)

/** A delivery receipt held for the mesh (the encoded envelope, hex). */
@Serializable
data class ReceiptItem(val env: String, val receivedAt: Long, val own: Boolean = false, val verified: Boolean = false)

@Serializable
private data class MsgDb(
    val identity: String? = null,
    val contacts: List<Contact> = emptyList(),
    val inbox: List<InboxItem> = emptyList(),
    val sent: List<SentItem> = emptyList(),
    val carried: List<CarriedItem> = emptyList(),
    /** Recently seen carried/inbox ids, so a message read twice is not stored twice. */
    val seen: List<String> = emptyList(),
    // Mesh state (absent before the mesh; older builds ignore it)
    val receipts: List<ReceiptItem> = emptyList(),
    /** tid -> last day (MeshDay) to remember that it was delivered. */
    val tombstones: Map<String, Int> = emptyMap(),
    /** Random per-phone secret for the anonymous counter bit (hex, 32 bytes). */
    val meshSecret: String? = null,
    // Tablón (F11; absent before it)
    val board: List<BoardItem> = emptyList(),
    /** Authors (LXMF address hex) hidden on this phone: not shown, not carried. */
    val boardHidden: List<String> = emptyList(),
    /** Long messages half-received by QR parts (F6b; absent before it). */
    val partials: List<PartialItem> = emptyList(),
)

sealed interface Ingest {
    data class NewMessage(val item: InboxItem) : Ingest
    data class Duplicate(val item: InboxItem?) : Ingest
    data class Carried(val item: CarriedItem, val fresh: Boolean) : Ingest
    data object CarriedFull : Ingest
    data object Corrupt : Ingest
    data class ContactLink(val publicKey: ByteArray) : Ingest
    data object NotRecognised : Ingest
    /** M2c: a `geo:` link (a point's QR, or any map app's): offered to «Mis puntos». */
    data class Point(val point: SharedPoint) : Ingest
    /** F6b: one QR of a long message ("2 de 4 recibidos"); see [PartsCollector.Result.Progress]. */
    data class PartProgress(val item: PartialItem, val duplicate: Boolean, val other: PartialItem?) : Ingest
    /** F6b: all the parts arrived but they do not add up; they were dropped. */
    data object PartsMismatch : Ingest
    /** F6b: a part that does not match the others of its message (or is damaged). */
    data object PartDamaged : Ingest
    /** F6b: a part made by a newer OffArk. */
    data object PartNewer : Ingest
}

object Messages {
    const val DAY = 24L * 3600 * 1000
    // Owner decision (18 nov 2026): messages live as long as possible while there is space → 90 days
    // (mules still evict the oldest when the quota fills). "SOS" is shorter: stale positions mislead.
    const val TTL_DEFAULT = 90 * DAY
    const val TTL_SOS = 3 * DAY
    /** Messages carried for others live until the space quota pushes them out, but never longer than this. */
    const val CARRY_MAX_AGE = 90 * DAY
    /** Space reserved for carried messages, in MB (Settings). */
    val CARRY_QUOTA_OPTIONS = listOf(1, 2, 5, 20)
    const val CARRY_QUOTA_DEFAULT_MB = 5
    /** Lifetime given to a message for someone else that arrived without an envelope (QR). */
    const val QR_TTL_DAYS = 90 // owner decision 18 nov 2026: keep while there is space (quota evicts the oldest)
    private const val QUOTA_KEY = "msg.carryMb"
    var carryQuotaMb by mutableStateOf(
        KeyValueStore.get(QUOTA_KEY)?.toIntOrNull()?.takeIf { it in CARRY_QUOTA_OPTIONS } ?: CARRY_QUOTA_DEFAULT_MB
    )
        private set
    val carryQuotaBytes: Int get() = carryQuotaMb * 1_000_000
    /** Bytes used by carried messages (envelope + LXMF bytes; old items: their link length). */
    val carriedBytes: Int get() = carried.sumOf { it.bytes ?: it.uri.length }

    /** Mesh switches (DM4: on by default). Receipts: ask for and reveal them; counter: mark my bit. */
    private const val RECEIPTS_KEY = "mesh.receipts"
    private const val COUNTER_KEY = "mesh.counter"
    var meshReceipts by mutableStateOf(KeyValueStore.get(RECEIPTS_KEY) != "0")
        private set
    var meshCounter by mutableStateOf(KeyValueStore.get(COUNTER_KEY) != "0")
        private set

    fun updateMeshReceipts(on: Boolean) { meshReceipts = on; KeyValueStore.put(RECEIPTS_KEY, if (on) "1" else "0") }
    fun updateMeshCounter(on: Boolean) { meshCounter = on; KeyValueStore.put(COUNTER_KEY, if (on) "1" else "0") }

    /**
     * F6e: put my public key (my contact card, the same as my `lxma://` QR) inside the messages I write,
     * so an OffArk recipient who does not have me yet can check it is me and add me. It travels encrypted:
     * only the recipient sees it. On by default; Settings → Red mesh.
     */
    private const val SHARE_KEY_KEY = "msg.shareKey"
    var shareMyKey by mutableStateOf(KeyValueStore.get(SHARE_KEY_KEY) != "0")
        private set
    fun updateShareMyKey(on: Boolean) { shareMyKey = on; KeyValueStore.put(SHARE_KEY_KEY, if (on) "1" else "0") }
    val meshSettings: MeshSettings get() = MeshSettings(receipts = meshReceipts, counter = meshCounter)

    /** Receipts held for the mesh, delivered tids, and this phone's counter secret. */
    internal val receipts = mutableListOf<ReceiptItem>()
    internal val tombstones = LinkedHashMap<String, Int>()
    internal var meshSecret: ByteArray = ByteArray(0)
        private set
    private const val STORE_ID = "messages-lxmf"
    private const val KEY_HAD_IDENTITY = "messages.hadIdentity"
    /** Messages kept from unknown senders whose signature could not be checked. */
    const val MAX_STRANGERS = 200
    private const val KEY_READ_FAILED = "messages.readFailedAt"

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }
    private val mutex = Mutex()

    /** Bumped on every save: the mesh service re-reads the store when it changes (mesh/MeshEngine.kt). */
    var version: Long = 0L
        private set

    var loaded by mutableStateOf(false)
        private set
    var identity: LxIdentity? by mutableStateOf(null)
        private set
    val contacts = mutableStateListOf<Contact>()
    val inbox = mutableStateListOf<InboxItem>()
    val sent = mutableStateListOf<SentItem>()
    val carried = mutableStateListOf<CarriedItem>()
    /** Notices of the Tablón held (mine and others'); read them through [Tablon]. */
    val board = mutableStateListOf<BoardItem>()
    val boardHidden = mutableStateListOf<String>()
    /** F6b: long messages half-received by QR parts. */
    val partials = mutableStateListOf<PartialItem>()
    private val seen = ArrayDeque<String>()

    val available: Boolean get() = LxCrypto.available
    val encrypted: Boolean get() = SecurePlanStore.encrypted

    /** Loads (again) from storage; creates the identity on first use. */
    suspend fun load() = mutex.withLock {
        val db = SecurePlanStore.read(STORE_ID)?.let { runCatching { json.decodeFromString(MsgDb.serializer(), it) }.getOrNull() } ?: MsgDb()
        // There was an identity, but it could not be read now (keystore not ready, a damaged read): do not create a
        // new one and save it over the old store, which would lose every contact. Not loaded: callers try again later.
        // After a day of failing it is taken as lost for good (the key gone): then a new identity, as before.
        if (db.identity == null && KeyValueStore.get(KEY_HAD_IDENTITY) == "1") {
            val first = KeyValueStore.get(KEY_READ_FAILED)?.toLongOrNull() ?: nowMillis().also { KeyValueStore.put(KEY_READ_FAILED, it.toString()) }
            if (nowMillis() - first < 86_400_000L) { loaded = false; return@withLock }
        }
        KeyValueStore.put(KEY_READ_FAILED, null)
        val id = db.identity?.let { hexToBytes(it) }?.takeIf { it.size == 64 }?.let { LxIdentity(it) } ?: LxIdentity.generate()
        identity = id
        contacts.replaceAll(db.contacts)
        inbox.replaceAll(db.inbox)
        sent.replaceAll(db.sent)
        carried.replaceAll(db.carried)
        board.replaceAll(db.board)
        boardHidden.replaceAll(db.boardHidden)
        partials.replaceAll(db.partials)
        seen.clear(); seen.addAll(db.seen)
        receipts.replaceAll(db.receipts)
        tombstones.clear(); tombstones.putAll(db.tombstones)
        val secret = db.meshSecret?.let { hexToBytes(it) }?.takeIf { it.size == 32 }
        meshSecret = secret ?: LxCrypto.randomBytes(32)
        val purged = purgeExpired()
        if (db.identity == null || secret == null || purged) saveLocked()
        KeyValueStore.put(KEY_HAD_IDENTITY, "1")
        loaded = true
    }

    /** After "Borrar mis datos" (the store is already wiped): drop the in-memory copy too. */
    suspend fun forget() = mutex.withLock {
        identity = null
        contacts.clear(); inbox.clear(); sent.clear(); carried.clear(); seen.clear(); board.clear(); boardHidden.clear()
        partials.clear()
        receipts.clear(); tombstones.clear(); meshSecret = ByteArray(0)
        KeyValueStore.put(KEY_HAD_IDENTITY, null)
        loaded = false
    }

    private fun <T> MutableList<T>.replaceAll(items: List<T>) { clear(); addAll(items) }

    private suspend fun save() = withContext(NonCancellable) { mutex.withLock { saveLocked() } }

    /**
     * For the mesh bridge (MessagesMesh.kt) and the Tablón: runs [block] with the store locked, then saves.
     * Not cancellable once started: the in-memory change is already visible, so the save, the version
     * bump and the mesh poke must follow even if the caller's screen goes away (a deleted notice removes
     * the very card whose scope launched the deletion: it used to cancel the save half way and the mesh
     * never learnt of the deletion, DISENO_MESH §14).
     */
    internal suspend fun <T> mutateAndSave(block: () -> T): T =
        withContext(NonCancellable) { mutex.withLock { block().also { saveLocked() } } }

    private suspend fun saveLocked() {
        val db = MsgDb(
            identity?.privateKey?.toHex(), contacts.toList(), inbox.toList(), sent.toList(), carried.toList(), seen.toList(),
            receipts.toList(), LinkedHashMap(tombstones), meshSecret.takeIf { it.size == 32 }?.toHex(),
            board.toList(), boardHidden.toList(), partials.toList(),
        )
        SecurePlanStore.write(STORE_ID, json.encodeToString(MsgDb.serializer(), db))
        version++
        org.offark.app.mesh.MeshPlatform.poke()
    }

    private fun purgeExpired(): Boolean {
        val now = nowMillis()
        val before = carried.size + sent.size + receipts.size + tombstones.size + board.size + partials.size
        PartsCollector.purge(partials, now)
        // Older builds stored a 14-day expiry; items from before the mesh (no envelope) last up to
        // CARRY_MAX_AGE. Items with an envelope expire with it (created_day + ttl_days, set by the sender).
        for (i in carried.indices) carried[i].let {
            if (it.createdDay == null && it.expires < it.receivedAt + CARRY_MAX_AGE) carried[i] = it.copy(expires = it.receivedAt + CARRY_MAX_AGE)
        }
        carried.removeAll { it.expires < now }
        val today = MeshDay.of(now)
        receipts.removeAll { r -> runCatching { Envelope.decode(hexToBytes(r.env)!!).isExpired(today) }.getOrDefault(true) }
        tombstones.entries.removeAll { it.value < today }
        board.removeAll { b -> runCatching { Envelope.decode(hexToBytes(b.env)!!).isExpired(today) }.getOrDefault(true) }
        // Sent messages stay visible a month after they expire, then go.
        sent.removeAll { it.expires + 30 * DAY < now }
        return before != carried.size + sent.size + receipts.size + tombstones.size + board.size + partials.size
    }

    // -----------------------------------------------------------------------
    // Contacts
    // -----------------------------------------------------------------------

    fun contact(address: String) = contacts.firstOrNull { it.address == address }

    /**
     * The contact's name for a received message, only if its signature did not fail: anyone with my public address
     * can write "from Mum" on a message, and an SOS with a made-up position must not show as hers.
     */
    fun senderContact(m: InboxItem): Contact? = if (m.verified == false) null else contact(m.from)

    fun displayName(address: String): String? = contact(address)?.name ?: if (address == identity?.address?.toHex()) "" else null

    suspend fun addContact(publicKey: ByteArray, name: String): Contact {
        val addr = Lxmf.deliveryAddress(publicKey).toHex()
        val c = Contact(addr, publicKey.toHex(), name.trim().ifEmpty { addr.take(8) }, nowMillis())
        contacts.removeAll { it.address == addr }
        contacts.add(c)
        contacts.sortBy { it.name.lowercase() }
        // Signatures are checked on arrival only: earlier messages from them keep "not verified".
        save()
        return c
    }

    suspend fun removeContact(address: String) { contacts.removeAll { it.address == address }; save() }

    // -----------------------------------------------------------------------
    // Sending
    // -----------------------------------------------------------------------

    class Location(val lat: Double, val lon: Double, val accuracyM: Double?, val altitudeM: Double?, val timeMillis: Long)

    /**
     * Encrypts a message to [to] and returns it as `lxm://…`. A message longer than one QR code is
     * shown as several (F6b, [QrParts]) and does not travel by the mesh (its envelope holds one QR's
     * worth). Throws IllegalArgumentException if it does not fit [QrParts.MAX_PARTS] QR codes.
     */
    suspend fun compose(to: Contact, kind: MsgKind, text: String, location: Location? = null, point: SharedPoint? = null): SentItem {
        val me = identity ?: error("no identity")
        val now = nowMillis()
        val expires = now + if (kind == MsgKind.SOS) TTL_SOS else TTL_DEFAULT
        val fields = LinkedHashMap<Any, Any?>()
        if (kind != MsgKind.TEXT) fields[LxField.CUSTOM_TYPE] = kind.code
        val meta = linkedMapOf<Any, Any?>("expires" to expires / 1000)
        if (shareMyKey) meta[SenderKey.META] = me.publicKey
        fields[LxField.CUSTOM_META] = meta
        if (point != null) fields[LxField.CUSTOM_DATA] = point.toField()
        if (location != null) {
            fields[LxField.TELEMETRY] = Lxmf.telemetryLocation(location.lat, location.lon, location.altitudeM, location.accuracyM, location.timeMillis / 1000)
        }
        val pub = hexToBytes(to.publicKey)!!
        // Mesh (docs/DISENO_MESH.md §4): the receipt secret travels inside the encrypted message.
        val ackSecret = if (meshReceipts) Receipts.newSecret() else null
        val allFields = if (ackSecret != null) MeshCompose.withAckSecret(fields, ackSecret) else fields
        val packed = Lxmf.pack(me, hexToBytes(to.address)!!, now / 1000.0, text, fields = allFields)
        val paper = Lxmf.paper(packed, pub)
        require(QrParts.fits(paper.size)) { "too big" }
        val ttlDays = ((expires - now) / DAY).toInt()
        val item = if (paper.size <= Lxmf.PAPER_MAX) {
            val env = MeshCompose.wrap(paper, now, ttlDays, ackSecret, meshCounter, meshSecret)
            SentItem(
                packed.messageId.toHex(), to.address, kind.code, text, now, Lxmf.toUri(paper), expires,
                tid = env.id.toHex(), createdDay = env.createdDay, ttlDays = env.ttlDays,
                ackSecret = ackSecret?.toHex(), sketch = env.sketch?.toHex(),
            )
        } else {
            // F6b: QR parts only (no envelope, so the mesh leaves it alone). The receipt secret stays
            // inside: if the recipient reads it, the receipt still travels back by the mesh.
            SentItem(
                packed.messageId.toHex(), to.address, kind.code, text, now, Lxmf.toUri(paper), expires,
                tid = LxCrypto.sha256(paper).toHex(), createdDay = MeshDay.of(now), ttlDays = ttlDays.coerceIn(1, Envelope.MAX_TTL_DAYS),
                ackSecret = ackSecret?.toHex(),
            )
        }
        sent.add(0, item)
        while (sent.size > 100) sent.removeAt(sent.lastIndex)
        save()
        return item
    }

    /** Rough size of the paper message for [text] (for the counter in the editor). */
    fun estimateBytes(text: String, withLocation: Boolean): Int {
        val plain = 16 + 64 + 9 + 2 + 3 + text.encodeToByteArray().size + 3 + 2 + 15 + 12 + (if (withLocation) 40 else 0) +
            (if (meshReceipts) 22 else 0) + (if (shareMyKey) 70 else 0)
        return 16 + 32 + 16 + (plain / 16 + 1) * 16 + 32
    }

    /** "Ya lo ha escaneado": one more person carries this message. */
    suspend fun markHanded(id: String) {
        val i = sent.indexOfFirst { it.id == id }
        if (i < 0) return
        sent[i] = sent[i].let { it.copy(handed = it.handed + 1, handedAt = nowMillis()) }
        save()
    }

    suspend fun deleteSent(id: String) { sent.removeAll { it.id == id }; save() }

    // -----------------------------------------------------------------------
    // Receiving
    // -----------------------------------------------------------------------

    /** Reads an `lxm://` message, an `lxmpart://` part of one (F6b) or an `lxma://` contact from scanned/pasted text. */
    suspend fun ingest(text: String): Ingest {
        Lxmf.parseContact(text)?.let { return Ingest.ContactLink(it) }
        QrParts.parse(text)?.let { return ingestPart(it) }
        org.offark.app.maps.mine.PointShare.parseGeo(text)?.let { return Ingest.Point(it) }
        val paper = Lxmf.parseUri(text) ?: return Ingest.NotRecognised
        return ingestPaper(paper)
    }

    /** F6b: stores one part; when the last one arrives, reads the whole message as if it were one QR. */
    private suspend fun ingestPart(parsed: QrParts.Parsed): Ingest {
        val part = when (parsed) {
            is QrParts.Parsed.Ok -> parsed.part
            QrParts.Parsed.NewerVersion -> return Ingest.PartNewer
            QrParts.Parsed.Damaged -> return Ingest.PartDamaged
        }
        if (identity == null) return Ingest.NotRecognised
        val r = mutateAndSave { PartsCollector.add(partials, part, nowMillis()) }
        return when (r) {
            is PartsCollector.Result.Progress -> Ingest.PartProgress(r.item, r.duplicate, r.other)
            is PartsCollector.Result.Complete -> ingestPaper(r.paper)
            PartsCollector.Result.Mismatch -> Ingest.PartsMismatch
            PartsCollector.Result.Inconsistent -> Ingest.PartDamaged
        }
    }

    suspend fun deletePartial(id: String) { partials.removeAll { it.id == id }; save() }

    /** A message that arrived by Reticulum over Wi-Fi (org.offark.app.rns): read exactly like a scanned QR. */
    suspend fun ingestNetworkPaper(paper: ByteArray): Ingest = ingestPaper(paper)

    /** A message that arrived decrypted over a Reticulum link (LXMF packed form: dest + source + signature + payload). */
    suspend fun ingestNetworkPacked(packed: ByteArray): Ingest {
        val me = identity ?: return Ingest.NotRecognised
        if (!packed.copyOf(Lxmf.DEST_LEN).contentEquals(me.address)) return Ingest.NotRecognised
        val m = runCatching { Lxmf.unpack(packed) { src -> contact(src.toHex())?.let { hexToBytes(it.publicKey) } } }.getOrNull() ?: return Ingest.Corrupt
        return receive(m, null)
    }

    /** The recipient's app proved it received [id] (Reticulum proof): ✅ entregado. */
    suspend fun markDelivered(id: String) {
        mutateAndSave {
            val i = sent.indexOfFirst { it.id == id }
            if (i >= 0 && sent[i].deliveredAt == null) sent[i] = sent[i].copy(deliveredAt = nowMillis())
        }
    }

    private suspend fun ingestPaper(paper: ByteArray): Ingest {
        val me = identity ?: return Ingest.NotRecognised
        return when (val r = Lxmf.read(paper, me) { src -> contact(src.toHex())?.let { hexToBytes(it.publicKey) } }) {
            is LxReadResult.Mine -> receive(r.message, LxCrypto.sha256(paper))
            is LxReadResult.NotMine -> carry(r, Lxmf.toUri(paper), paper.size)
            LxReadResult.Corrupt -> Ingest.Corrupt
        }
    }

    private suspend fun receive(m: LxOpened, paperTid: ByteArray?): Ingest {
        val id = m.messageId.toHex()
        inbox.firstOrNull { it.id == id }?.let { return Ingest.Duplicate(it) }
        if (id in seen) return Ingest.Duplicate(null)
        val item = inboxItem(m)
        val expires = item.expires
        inbox.add(0, item)
        inbox.sortByDescending { it.sentAt }
        remember(id)
        if (paperTid != null) receiptForQr(m, paperTid, expires)
        save()
        return Ingest.NewMessage(item)
    }

    /**
     * A message for me arrived by QR/link (no envelope): remember its tid and, if the sender asked
     * for a receipt, emit it so the mesh carries it back. Its lifetime: the sender's "expires", or
     * the default.
     */
    private fun receiptForQr(m: LxOpened, tid: ByteArray, expiresMillis: Long?) {
        val now = nowMillis()
        val today = MeshDay.of(now)
        val ttl = expiresMillis?.let { ((it - now) / DAY + 1).toInt() }?.coerceIn(1, Envelope.MAX_TTL_DAYS) ?: QR_TTL_DAYS
        tombstones[tid.toHex()] = maxOf(today + ttl, tombstones[tid.toHex()] ?: 0)
        val secret = MeshCompose.ackSecretOf(m) ?: return
        if (!meshReceipts) return
        val hex = Envelope.receipt(tid, secret, today, ttl).encode().toHex()
        if (receipts.none { it.env == hex }) receipts.add(ReceiptItem(hex, now, own = true, verified = true))
    }

    /** A message for me that arrived by the mesh (already opened): adds it to the inbox. False if known. */
    internal fun receiveFromMesh(m: LxOpened): Boolean {
        val id = m.messageId.toHex()
        if (inbox.any { it.id == id } || id in seen) return false
        val item = inboxItem(m)
        inbox.add(0, item)
        inbox.sortByDescending { it.sentAt }
        remember(id)
        // Anyone with my address can write to me: strangers whose signature does not check out get a bounded share
        // of the inbox (the oldest go first), so a flood cannot bury my contacts' messages or swell the store.
        if (item.verified != true && contact(item.from) == null) {
            val strangers = inbox.filter { it.verified != true && contact(it.from) == null }
            if (strangers.size > MAX_STRANGERS) strangers.sortedBy { it.receivedAt }.take(strangers.size - MAX_STRANGERS).forEach { inbox.remove(it) }
        }
        return true
    }

    private fun inboxItem(m: LxOpened): InboxItem {
        val kind = MsgKind.of(m.fields[LxField.CUSTOM_TYPE.toLong()] as? String)
        val point = if (kind == MsgKind.POINT) SharedPoint.fromField(m.fields[LxField.CUSTOM_DATA.toLong()]) else null
        val loc = Lxmf.readTelemetryLocation(m.fields[LxField.TELEMETRY.toLong()])
        val expires = ((m.fields[LxField.CUSTOM_META.toLong()] as? Map<*, *>)?.get("expires") as? Number)?.toLong()?.times(1000)
        return InboxItem(
            id = m.messageId.toHex(), from = m.source.toHex(), verified = m.signatureValid,
            sentAt = (m.timestamp * 1000).toLong(), receivedAt = nowMillis(),
            kind = kind.code, text = m.content, title = m.title,
            lat = loc?.first, lon = loc?.second, accuracyM = loc?.third, expires = expires,
            senderKey = SenderKey.of(m)?.toHex(), point = point,
        )
    }

    private suspend fun carry(r: LxReadResult.NotMine, uri: String, size: Int): Ingest {
        val tid = r.transientId.toHex()
        carried.firstOrNull { it.tid == tid }?.let { return Ingest.Carried(it, fresh = false) }
        // Already delivered (its receipt went through here): nothing to carry.
        if (tid in tombstones) return Ingest.Duplicate(null)
        val now = nowMillis()
        if (size > Lxmf.PAPER_MAX) {
            // F6b: a long message (QR parts) for someone else: carried and shown again as QR parts only.
            if (!QrParts.fits(size) || (size - (16 + 32 + 16 + 32)) % 16 != 0) return Ingest.Corrupt
            val item = CarriedItem(
                tid = tid, dest = r.destination.toHex(), uri = uri, receivedAt = now,
                expires = now + QR_TTL_DAYS * DAY, createdDay = MeshDay.of(now), ttlDays = QR_TTL_DAYS, bytes = size,
            )
            carried.add(0, item)
            if (!trimToQuota()) { carried.remove(item); save(); return Ingest.CarriedFull }
            save()
            return Ingest.Carried(item, fresh = true)
        }
        if (!Envelope.validMessageBody(size)) return Ingest.Corrupt
        // Arrived without an envelope (QR): created today, default lifetime (docs/DISENO_MESH.md §3.4).
        val env = Envelope.message(Lxmf.parseUri(uri)!!, MeshDay.of(now), QR_TTL_DAYS)
        val item = MessagesMesh.carriedItem(env, now, uri)
        carried.add(0, item)
        if (!trimToQuota()) { carried.clear(); save(); return Ingest.CarriedFull }
        save()
        return Ingest.Carried(item, fresh = true)
    }

    /**
     * Drops carried messages in the mesh eviction order (most spread, then oldest; docs/DISENO_MESH.md
     * §3.5) until they fit the quota. False if not even one fits.
     */
    private fun trimToQuota(): Boolean {
        if (carriedBytes <= carryQuotaBytes) return true
        if (carried.size <= 1) return false
        var bytes = carriedBytes
        val order = MuleBox.evictionOrder(carried.toList(),
            popCount = { c -> c.sketch?.let { hexToBytes(it) }?.takeIf { it.size == Sketch.BYTES }?.let(Sketch::popCount) ?: 0 },
            createdDay = { c -> c.createdDay ?: MeshDay.of(c.receivedAt) },
            stamped = { c -> c.stamp != null },
            receivedAt = { c -> c.receivedAt })
        for (c in order) {
            if (bytes <= carryQuotaBytes || carried.size <= 1) break
            carried.remove(c)
            bytes -= c.bytes ?: c.uri.length
        }
        return carriedBytes <= carryQuotaBytes
    }

    suspend fun updateCarryQuota(mb: Int) {
        if (mb !in CARRY_QUOTA_OPTIONS) return
        carryQuotaMb = mb
        KeyValueStore.put(QUOTA_KEY, mb.toString())
        // Only touch the store once it is loaded, or an empty in-memory copy would overwrite it.
        if (loaded && carriedBytes > carryQuotaBytes) { trimToQuota(); save() }
    }

    private fun remember(id: String) {
        seen.addLast(id)
        while (seen.size > 500) seen.removeFirst()
    }

    suspend fun markRead(id: String) {
        val i = inbox.indexOfFirst { it.id == id }
        if (i >= 0 && !inbox[i].read) { inbox[i] = inbox[i].copy(read = true); save() }
    }

    suspend fun deleteInbox(id: String) { inbox.removeAll { it.id == id }; save() }

    suspend fun deleteCarried(tid: String) { carried.removeAll { it.tid == tid }; save() }

    val unread: Int get() = inbox.count { !it.read }
}

/**
 * `lxm://` / `lxma://` links that opened the app (Android intent filter; e.g. the system camera's
 * QR reader). The app opens Messages and the screen ingests it.
 */
object IncomingLinks {
    var pending by mutableStateOf<String?>(null)
}

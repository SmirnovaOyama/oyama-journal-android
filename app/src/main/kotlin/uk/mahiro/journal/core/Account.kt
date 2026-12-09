package uk.mahiro.journal.core

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import uk.mahiro.journal.BuildConfig
import uk.mahiro.journal.gen.Tok
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/* An account, which is optional (lib/account.ts): a username and a password,
   and with them the journal, the saved list, the body weight and the
   medicines, limits and products kept the same on every device signed in,
   the site's included.

   The account holds one copy, encrypted here first (core/Keys.kt), with a
   version number. To sync, the app fetches the copy if it has changed since
   it last looked, merges it with its own, and if that adds anything, writes
   it back as made from that version. Another device writing first turns
   the write away, and it goes round again. It syncs on its own: a moment
   after a change, when the app comes back into view, and every two minutes
   while it's open. The journal key is kept in the Android Keystore's care,
   wrapped by a key that never leaves it. */

/* ── two copies as one (lib/journal.ts syncMerge, lib/hrtData.ts mergeHrt) ── */

private inline fun <T> byLater(local: List<T>, remote: List<T>, id: (T) -> String, at: (T) -> Double?): Map<String, T> {
    val out = LinkedHashMap<String, T>()
    for (r in remote) out[id(r)] = r
    for (l in local) {
        val r = out[id(l)]
        if (r == null || (at(l) ?: 0.0) > (at(r) ?: 0.0)) out[id(l)] = l
    }
    return out
}

private fun JsonElement?.list(): List<JsonObject> = (this as? JsonArray)?.mapNotNull { it as? JsonObject } ?: emptyList()
private fun JsonObject.str(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull ?: ""
private fun JsonObject.num(k: String) = (this[k] as? JsonPrimitive)?.doubleOrNull

fun mergeHrt(local: JsonElement?, remote: JsonElement?, gone: Map<String, Double>): JsonElement? {
    val l = local as? JsonObject
    val r = remote as? JsonObject
    if (l == null && r == null) return null
    fun merged(k: String, sort: Boolean) = byLater(l?.get(k).list(), r?.get(k).list(), { it.str("id") }, { it.num("at") })
        .values.filter { it.str("id") !in gone }
        .let { if (sort) it.sortedWith(compareBy<JsonObject>({ it.num("timeH") ?: 0.0 }, { it.str("id") })) else it }
    val ls = l?.get("settings") as? JsonObject
    val rs = r?.get("settings") as? JsonObject
    val settings = if (ls == null) rs else if (rs == null) ls else if ((ls.num("at") ?: 0.0) > (rs.num("at") ?: 0.0)) ls else rs
    return buildJsonObject {
        put("doses", JsonArray(merged("doses", true)))
        put("labs", JsonArray(merged("labs", true)))
        put("plan", JsonArray(merged("plan", false)))
        put("supplies", JsonArray(merged("supplies", false)))
        if (settings != null) put("settings", settings)
    }
}

fun syncMerge(local: JournalData, remote: JournalData): JournalData {
    val gone = remote.gone.toMutableMap()
    for ((id, t) in local.gone) gone[id] = maxOf(gone[id] ?: 0.0, t)
    val ingestions = byLater(local.ingestions, remote.ingestions, { it.id }, { it.at }).values
        .filter { it.id !in gone }.sortedWith(compareBy({ it.time }, { it.id }))
    val weights = byLater(local.weights, remote.weights, { it.id }, { it.at }).values.filter { it.id !in gone }.sortedBy { it.time }
    val meta = remote.meta.toMutableMap()
    for ((k, m) in local.meta) {
        val r = meta[k]
        if (r == null || (m.at ?: 0.0) > (r.at ?: 0.0)) meta[k] = m
    }
    val feels = byLater(local.feels, remote.feels, { it.id }, { it.at }).values.filter { it.id !in gone }.sortedBy { it.time }
    val colors = LinkedHashMap(remote.colors)
    val taken = colors.values.toMutableSet()
    fun nextColour() = Tok.curveNames.firstOrNull { it !in taken } ?: Tok.curveNames[colors.size % Tok.curveNames.size]
    for ((sub, colour) in local.colors) {
        if (colors.containsKey(sub)) continue
        val c = if (colour !in taken) colour else nextColour()
        colors[sub] = c
        taken += c
    }
    for (i in ingestions) if (!colors.containsKey(i.substance)) nextColour().also { colors[i.substance] = it; taken += it }
    return JournalData(1, ingestions, colors, meta, gone, weights, mergeHrt(local.hrt, remote.hrt, gone), feels)
}

fun mergeSaved(local: Map<String, SavedMark>, remote: Map<String, SavedMark>): Map<String, SavedMark> {
    val out = remote.toMutableMap()
    for ((id, e) in local) if (out[id] == null || e.at > out[id]!!.at) out[id] = e
    return out
}

/** The body weight as the site keeps it: kg (or none), the unit shown, and when it was set. */
@Serializable
data class BodyWeight(val kg: Double? = null, val unit: String = "kg", val at: Double = 0.0)

fun mergeWeight(local: BodyWeight?, remote: BodyWeight?): BodyWeight? = when {
    local == null -> remote
    remote == null -> local
    local.at > remote.at -> local
    else -> remote
}

@Serializable
data class VaultPrefs(val weight: BodyWeight? = null, val person: PersonData? = null)

/** What the account holds, sealed. */
@Serializable
data class VaultData(val v: Int = 1, val journal: JournalData = JournalData(), val saved: Map<String, SavedMark> = emptyMap(), val prefs: VaultPrefs? = null)

private fun personIsEmpty(p: PersonData) = p.medicines.isEmpty() && p.limits.isEmpty() && p.products.isEmpty()

private fun prefsWith(weight: BodyWeight?, person: PersonData?): VaultPrefs? {
    val p = person?.takeIf { !personIsEmpty(it) }
    return if (weight != null || p != null) VaultPrefs(weight, p) else null
}

/** JSON with every object's keys in order, to tell whether two copies are alike. */
fun canonical(e: JsonElement): String = when (e) {
    is JsonObject -> e.entries.filter { it.value !is JsonNull }.sortedBy { it.key }.joinToString(",", "{", "}") { "${JsonPrimitive(it.key)}:${canonical(it.value)}" }
    is JsonArray -> e.joinToString(",", "[", "]") { canonical(it) }
    else -> e.toString()
}

/* ── the account ── */

@Serializable
data class User(val id: String, val username: String, val created: Double = 0.0, val admin: Boolean? = null)

@Serializable
private data class Stored(val token: String, val user: User, val base: Double = 0.0, val dirty: Boolean = true, val synced: Double? = null)

class ApiError(val code: String, message: String, val status: Int = 0) : Exception(message)

enum class SyncStatus { Off, Locked, Waiting, Syncing, Synced, Offline, Error }

object Account {
    /** The site the account lives on. A debug build can point elsewhere (-Papi=…). */
    private val HOST = BuildConfig.API
    private const val MAX_SEALED = 1_500_000
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false; encodeDefaults = true; coerceInputValues = true }

    private lateinit var prefs: SharedPreferences
    private var stored: Stored? = null

    var user by mutableStateOf<User?>(null)
        private set
    var status by mutableStateOf(SyncStatus.Off)
        private set
    /** Why, when it's Error or Offline; or, signed out by the server, a note saying so. */
    var error by mutableStateOf<String?>(null)
        private set
    var synced by mutableStateOf<Long?>(null)
        private set

    fun open(context: Context) {
        prefs = context.getSharedPreferences("account", Context.MODE_PRIVATE)
        stored = runCatching { json.decodeFromString<Stored>(prefs.getString("stored", null)!!) }.getOrNull()
        user = stored?.user
        synced = stored?.synced?.toLong()
        status = if (stored != null) SyncStatus.Waiting else SyncStatus.Off
        error = if (stored == null) prefs.getString("note", null) else null
    }

    private fun keep(s: Stored?) {
        stored = s
        user = s?.user
        synced = s?.synced?.toLong()
        prefs.edit().putString("stored", s?.let { json.encodeToString(Stored.serializer(), it) }).apply()
    }

    private fun note(n: String?) = prefs.edit().putString("note", n).apply()

    fun dismissNote() {
        note(null)
        if (stored == null) error = null
    }

    /* ── the journal key, in the Keystore's care ── */

    private const val ALIAS = "oyama-journal-account"

    private fun box(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build())
        return gen.generateKey()
    }

    private fun keepKey(userId: String, key: ByteArray) {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, box())
        val sealed = Keys.b64url(c.iv) + "." + Keys.b64url(c.doFinal(key))
        prefs.edit().putString("key", "$userId.$sealed").apply()
    }

    private fun keptKey(userId: String): ByteArray? = runCatching {
        val parts = prefs.getString("key", null)!!.split('.')
        require(parts.size == 3 && parts[0] == userId)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, box(), GCMParameterSpec(128, Keys.unb64url(parts[1])))
        c.doFinal(Keys.unb64url(parts[2]))
    }.getOrNull()

    private fun forgetKeys() = prefs.edit().remove("key").apply()

    /* ── the server ── */

    private suspend fun api(path: String, method: String = "GET", body: JsonElement? = null, signedIn: Boolean = true): JsonObject = withContext(Dispatchers.IO) {
        val token = stored?.token
        val c = (URL(HOST + path).openConnection() as HttpURLConnection)
        try {
            c.requestMethod = method
            c.connectTimeout = 15_000
            c.readTimeout = 30_000
            c.useCaches = false
            if (signedIn && token != null) c.setRequestProperty("authorization", "Bearer $token")
            if (body != null) {
                c.doOutput = true
                c.setRequestProperty("content-type", "application/json")
                c.outputStream.use { it.write(body.toString().toByteArray()) }
            }
            val code = c.responseCode
            if (code == 204) return@withContext JsonObject(emptyMap())
            if (c.contentType?.contains("application/json") != true) throw ApiError("UNAVAILABLE", tr("Accounts aren’t available here."), code)
            val text = (if (code < 400) c.inputStream else c.errorStream)?.use { String(it.readBytes()) }.orEmpty()
            val o = runCatching { json.parseToJsonElement(text).jsonObject }.getOrDefault(JsonObject(emptyMap()))
            if (code >= 400) {
                val err = ApiError(o.str("error").ifEmpty { "HTTP_$code" }, serverSays(o.str("message").ifEmpty { tr("An error occurred. Please try again.") }), code)
                if (err.code == "SIGNED_OUT" && signedIn && token != null && token == stored?.token) lostSession()
                throw err
            }
            o
        } catch (e: IOException) {
            throw ApiError("OFFLINE", tr("Couldn’t connect to the server."))
        } finally {
            c.disconnect()
        }
    }

    /** What the server said, in the reader's language. */
    private fun serverSays(message: String): String {
        val locked = Regex("^Too many wrong tries for this account\\. Try again in (\\d+) min\\.$").find(message)
        return if (locked != null) tr("Too many incorrect attempts. Please try again in {0} min.", locked.groupValues[1]) else tr(message)
    }

    /** The server no longer knows this device. The journal stays; it just stops syncing. */
    private fun lostSession() {
        val n = tr("This device was signed out of your account. Your journal is still here: sign in again to keep it in sync.")
        forgetKeys()
        keep(null)
        note(n)
        status = SyncStatus.Off
        error = n
    }

    /* ── signing up, in and out ── */

    /** The keys a password makes take a second to make; kept for a second ask (the code), in memory only. */
    private var made: kotlin.Pair<String, Keys.Pair>? = null

    private fun keysFor(username: String, password: String): Keys.Pair {
        val who = Keys.nameKey(username) + "\n" + password
        made?.let { if (it.first == who) return it.second }
        return Keys.passwordKeys(username, password).also { made = who to it }
    }

    private fun begin(token: String, user: User, key: ByteArray) {
        forgetKeys()
        keepKey(user.id, key)
        keep(Stored(token, user))
        note(null)
        status = SyncStatus.Waiting
        error = null
        syncSoon(0)
    }

    private fun wrapped(w: Keys.Wrapped) = json.encodeToJsonElement(Keys.Wrapped.serializer(), w)
    private fun wrappedOf(e: JsonElement?) = json.decodeFromJsonElement(Keys.Wrapped.serializer(), e!!)

    /** Makes an account and signs in to it. Returns its recovery key, shown once and kept nowhere. */
    suspend fun signUp(username: String, password: String): String {
        val (pk, journalKey, code, rk) = withContext(Dispatchers.Default) {
            val code = Keys.newRecoveryCode()
            listOf(Keys.passwordKeys(username, password), Keys.newJournalKey(), code, Keys.recoveryKeys(code)!!)
        }
        pk as Keys.Pair; journalKey as ByteArray; rk as Keys.Pair
        val res = api("/api/signup", "POST", buildJsonObject {
            put("username", username.trim())
            put("auth", pk.auth)
            put("key", wrapped(Keys.wrap(journalKey, pk.kek)))
            put("recovery", buildJsonObject { put("auth", rk.auth); put("key", wrapped(Keys.wrap(journalKey, rk.kek))) })
        }, signedIn = false)
        begin(res.str("token"), json.decodeFromJsonElement(User.serializer(), res.getValue("user")), journalKey)
        return code as String
    }

    /** Signs in. With two-step sign-in on, the first try (no code) is turned away with CODE_REQUIRED. */
    suspend fun signIn(username: String, password: String, code: String? = null) {
        val pk = withContext(Dispatchers.Default) { keysFor(username, password) }
        val res = api("/api/login", "POST", buildJsonObject {
            put("username", username.trim())
            put("auth", pk.auth)
            if (!code.isNullOrBlank()) put("code", code.trim())
        }, signedIn = false)
        made = null
        val key = runCatching { Keys.unwrap(wrappedOf(res["key"]), pk.kek) }.getOrElse { throw ApiError("KEY", tr("Signed in, but couldn’t unlock your journal. Please try again.")) }
        begin(res.str("token"), json.decodeFromJsonElement(User.serializer(), res.getValue("user")), key)
    }

    /** Brings back a journal key this device lost. */
    suspend fun unlock(password: String) {
        val s = stored ?: throw ApiError("SIGNED_OUT", tr("Please sign in first."))
        val pk = withContext(Dispatchers.Default) { Keys.passwordKeys(s.user.username, password) }
        val info = api("/api/account")
        val key = runCatching { Keys.unwrap(wrappedOf(info["key"]), pk.kek) }.getOrElse { throw ApiError("WRONG_PASSWORD", tr("Incorrect password."), 403) }
        keepKey(s.user.id, key)
        status = SyncStatus.Waiting
        error = null
        syncSoon(0)
    }

    /** Signs this device out. The account keeps its copy either way; `keepHere` says whether this device keeps its own. */
    suspend fun signOut(keepHere: Boolean) {
        runCatching { api("/api/logout", "POST", JsonObject(emptyMap())) }
        forgetKeys()
        made = null
        keep(null)
        status = SyncStatus.Off
        error = null
        if (!keepHere) {
            Journal.applyMerged(JournalData())
            Store.applySaved(emptyMap())
            Store.applyWeight(null)
        }
    }

    /* ── syncing ── */

    private val lock = Mutex()
    private var scope: CoroutineScope? = null
    private var timer: Job? = null
    private var failures = 0
    /** The local copy as last merged: a change is anything that differs from it. */
    private var seen: String? = null

    private fun localVault() = VaultData(1, Journal.data, Store.saved, prefsWith(Store.bodyWeight(), Person.data))
    private fun canon(v: VaultData) = canonical(json.encodeToJsonElement(VaultData.serializer(), v))

    /** Called whenever something that syncs may have changed. */
    fun changed() {
        val s = stored ?: return
        if (seen != null && canon(localVault()) == seen) return
        if (!s.dirty) keep(s.copy(dirty = true))
        syncSoon(1500)
    }

    /** Starts syncing on its own, once the journal is open. */
    fun start(scope: CoroutineScope) {
        if (this.scope != null) return
        this.scope = scope
        if (stored != null) syncSoon(0)
        // Every two minutes while it's open.
        scope.launch {
            while (true) {
                delay(120_000)
                if (stored != null) syncSoon(0)
            }
        }
    }

    private var lastWake = 0L

    /** The app came back into view. */
    fun woke() {
        if (stored == null || System.currentTimeMillis() - lastWake < 10_000) return
        lastWake = System.currentTimeMillis()
        syncSoon(0)
    }

    fun syncSoon(ms: Long) {
        val sc = scope ?: return
        timer?.cancel()
        timer = sc.launch {
            delay(ms)
            syncNow()
        }
    }

    suspend fun syncNow() = lock.withLock { syncOnce() }

    private fun apply(m: VaultData) {
        if (m.journal != Journal.data) Journal.applyMerged(m.journal)
        if (m.saved != Store.saved) Store.applySaved(m.saved)
        val w = mergeWeight(Store.bodyWeight(), m.prefs?.weight)
        if (w != Store.bodyWeight()) Store.applyWeight(w)
        val p = mergePerson(Person.data, m.prefs?.person ?: PersonData())
        if (p != Person.data) Person.applyMerged(p)
    }

    private suspend fun syncOnce() {
        val a = stored ?: run { status = SyncStatus.Off; return }
        val key = keptKey(a.user.id) ?: run { status = SyncStatus.Locked; error = null; return }
        // Nothing to merge while the lock keeps the journal closed.
        if (Vault.shut) return
        status = SyncStatus.Syncing
        error = null
        fun finish(version: Double) {
            val clean = canon(localVault()) == seen
            stored?.let { keep(it.copy(base = version, synced = System.currentTimeMillis().toDouble(), dirty = if (clean) false else it.dirty)) }
            failures = 0
            status = SyncStatus.Synced
            if (!clean) syncSoon(800)
        }
        try {
            repeat(4) {
                val cur = stored ?: return
                if (cur.token != a.token) return
                val got = api("/api/vault?have=${cur.base.toLong()}")
                val version = got.num("version") ?: 0.0
                val local = localVault()
                val data = got.str("data")
                val merged: VaultData
                var theirs: String? = null
                if (data.isNotEmpty()) {
                    val remote = runCatching { json.decodeFromString(VaultData.serializer(), withContext(Dispatchers.Default) { Keys.unseal(data, key, a.user.id) }) }
                        .getOrElse { throw ApiError("UNREADABLE", tr("Couldn’t open your synced journal on this device.")) }
                    merged = VaultData(
                        1,
                        syncMerge(local.journal, remote.journal),
                        mergeSaved(local.saved, remote.saved),
                        prefsWith(mergeWeight(Store.bodyWeight(), remote.prefs?.weight), mergePerson(Person.data, remote.prefs?.person ?: PersonData())),
                    )
                    theirs = canon(remote)
                } else {
                    // Nothing there yet, or nothing new since this device last merged it.
                    if ((got["same"] as? JsonPrimitive)?.content == "true" && !cur.dirty && canon(local) == seen) return finish(version)
                    merged = VaultData(1, syncMerge(local.journal, JournalData()), local.saved, local.prefs)
                }
                apply(merged)
                seen = canon(localVault())
                if (theirs != null && canon(merged) == theirs) return finish(version)
                val sealed = withContext(Dispatchers.Default) { Keys.seal(json.encodeToString(VaultData.serializer(), merged), key, a.user.id) }
                if (sealed.length > MAX_SEALED) throw ApiError("TOO_LARGE", tr("The journal is too large to keep in an account."))
                try {
                    val put = api("/api/vault", "PUT", buildJsonObject { put("base", version); put("data", sealed) })
                    return finish(put.num("version") ?: version)
                } catch (e: ApiError) {
                    // Another device wrote first: fetch theirs and merge again.
                    if (e.code != "CONFLICT") throw e
                }
            }
            throw ApiError("BUSY", tr("Another device was syncing at the same time. Retrying soon."))
        } catch (e: Exception) {
            val err = e as? ApiError ?: ApiError("ERROR", tr("Sync failed."))
            if (err.code == "SIGNED_OUT") return
            failures++
            status = if (err.code == "OFFLINE") SyncStatus.Offline else SyncStatus.Error
            error = err.message
            syncSoon(minOf(300_000L, 15_000L shl (failures - 1).coerceAtMost(5)))
        }
    }
}

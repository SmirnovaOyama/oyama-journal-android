package uk.mahiro.journal.core

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import uk.mahiro.journal.BuildConfig
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.SecureRandom
import java.util.zip.GZIPOutputStream
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/* A night shared with someone trusted (lib/watch.ts): "don't use alone", for
   someone who is alone.

   This device makes a key, encrypts what it shares with it (the night's
   doses, and if chosen the medicines taken every day and the body weight,
   and when a check-in was last answered), and keeps the sealed copy on the
   site's server for twelve hours at most. The link it hands out ends in the
   key, after a #, which a browser never sends to a server: whoever has the
   link reads the night on the website, and the server can't.

   The copy is sent again when the journal changes, when a check-in is
   answered, and every two minutes while the app is open, so the watcher
   also sees how long it has been since this phone last spoke. Nothing is
   sent from a closed app: a phone gone quiet looks exactly like that. */

@Serializable
data class Share(
    val id: String,
    /** Lets this device, and only it, replace or end the copy. */
    val token: String,
    /** The key, as it goes in the link. */
    val key: String,
    val expires: Double,
    /** Minutes between check-ins; 0 for none. */
    val every: Int,
    /** "session" (only the one going on) or "day" (every dose of the last 24 hours). */
    val scope: String = "session",
    val withWeight: Boolean = false,
    val withMedicines: Boolean = false,
    /** When a check-in was last answered (or the share was made). */
    val checked: Double,
    val sent: Double? = null,
    /** Not on the server yet: the link is handed over in the same tap it's made, and the copy follows. */
    val pending: Boolean? = null,
)

@Serializable
private data class WatchedDose(val id: String, val substance: String, val name: String, val route: String, val dose: Double?, val unit: String, val estimate: Boolean, val time: Double)

@Serializable
private data class WatchedMedicine(val id: String, val name: String)

/** What the watcher reads. */
@Serializable
private data class Watched(
    val v: Int = 1,
    val sent: Double,
    val every: Int,
    val checked: Double,
    val expires: Double,
    val doses: List<WatchedDose>,
    val medicines: List<WatchedMedicine>,
    val weightKg: Double? = null,
)

object Watch {
    private const val HOUR = 3_600_000.0
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false; encodeDefaults = true }
    private val random = SecureRandom()
    private fun bytes(n: Int) = ByteArray(n).also { random.nextBytes(it) }

    private lateinit var prefs: SharedPreferences

    var share by mutableStateOf<Share?>(null)
        private set

    fun open(context: Context) {
        prefs = context.getSharedPreferences("watch", Context.MODE_PRIVATE)
        share = runCatching { json.decodeFromString<Share>(prefs.getString("share", null)!!) }.getOrNull()?.takeIf { it.expires > now() }
    }

    private fun now() = System.currentTimeMillis().toDouble()

    private fun set(next: Share?) {
        share = next
        prefs.edit().putString("share", next?.let { json.encodeToString(Share.serializer(), it) }).apply()
    }

    /** The link to hand out. Its key is after the #. */
    fun link(s: Share) = "${BuildConfig.API}/watch/${s.id}#${s.key}"

    /** When the next check-in is due, or null when none is asked for. */
    fun dueAt(s: Share): Double? = if (s.every > 0) s.checked + s.every * 60_000.0 else null

    /** What is shared: the session a dose taken now would belong to, and with "day", the last 24 hours too. */
    private fun snapshot(s: Share): Watched {
        val t = now()
        val all = Journal.data.ingestions
        val night = LinkedHashMap<String, Ingestion>()
        val live = sessionsOf(all).firstOrNull()?.takeIf { t - it.end <= SESSION_GAP }
        live?.ingestions?.forEach { night[it.id] = it }
        if (s.scope == "day") for (i in all) if (t - i.time < 24 * HOUR && i.time <= t + HOUR) night[i.id] = i
        return Watched(
            sent = t,
            every = s.every,
            checked = s.checked,
            expires = s.expires,
            doses = night.values.sortedBy { it.time }.map { WatchedDose(it.id, it.substance, it.name.ifEmpty { nameOf(it) }, it.route, it.dose, it.unit, it.estimate, it.time) },
            medicines = if (s.withMedicines) Person.data.medicines.filter { it.value.on }.entries.sortedByDescending { it.value.at }.map { WatchedMedicine(it.key, it.value.name) } else emptyList(),
            weightKg = if (s.withWeight) Store.weightKg else null,
        )
    }

    /** Sealed as the site seals it: gzipped, AES-GCM, bound to the share's id. */
    private fun seal(w: Watched, s: Share): String {
        val z = ByteArrayOutputStream()
        GZIPOutputStream(z).use { it.write(json.encodeToString(Watched.serializer(), w).toByteArray()) }
        val iv = bytes(12)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(Keys.unb64url(s.key), "AES"), GCMParameterSpec(128, iv))
        c.updateAAD("oyama-journal/v1/watch/${s.id}".toByteArray())
        return "w1.${Keys.b64url(iv)}.${Keys.b64url(c.doFinal(byteArrayOf(1) + z.toByteArray()))}"
    }

    private class Failed(val code: String) : Exception(code)

    private suspend fun call(path: String, method: String, body: JsonElement? = null, token: String? = null): JsonObject = withContext(Dispatchers.IO) {
        val c = URL(BuildConfig.API + path).openConnection() as HttpURLConnection
        try {
            c.requestMethod = method
            c.connectTimeout = 15_000
            c.readTimeout = 30_000
            if (token != null) c.setRequestProperty("authorization", "Bearer $token")
            if (body != null) {
                c.doOutput = true
                c.setRequestProperty("content-type", "application/json")
                c.outputStream.use { it.write(body.toString().toByteArray()) }
            }
            when (val code = c.responseCode) {
                204 -> JsonObject(emptyMap())
                404 -> throw Failed("GONE")
                409 -> throw Failed("TAKEN")
                else -> {
                    if (code >= 400 || c.contentType?.contains("application/json") != true) throw Failed("UNAVAILABLE")
                    json.parseToJsonElement(c.inputStream.use { String(it.readBytes()) }).jsonObject
                }
            }
        } catch (e: IOException) {
            throw Failed("OFFLINE")
        } finally {
            c.disconnect()
        }
    }

    private var scope: CoroutineScope? = null
    private val lock = Mutex()

    /** Keeps a night that's being shared up to date while the app is open. */
    fun start(scope: CoroutineScope) {
        if (this.scope != null) return
        this.scope = scope
        scope.launch {
            while (true) {
                if (share != null) push()
                delay(120_000)
            }
        }
    }

    /** The journal or the medicines changed. */
    fun changed() {
        if (share != null) scope?.launch { push() }
    }

    /** Starts sharing tonight for twelve hours, a check-in every 30 minutes, and returns the link at once. */
    fun start(what: Share.() -> Share = { this }): String {
        val t = now()
        val s = Share(Keys.b64url(bytes(16)), Keys.b64url(bytes(32)), Keys.b64url(bytes(32)), t + 12 * HOUR, 30, checked = t, pending = true).what()
        set(s)
        scope?.launch { push() }
        return link(s)
    }

    fun choose(what: Share.() -> Share) {
        val s = share ?: return
        set(s.what())
        scope?.launch { push() }
    }

    /** How often a check-in is asked for, counted from now. */
    fun every(minutes: Int) = choose { copy(every = minutes, checked = now()) }

    /** "I'm okay": the next check-in is counted from now. */
    fun checkIn() = choose { copy(checked = now()) }

    suspend fun stop() {
        val s = share ?: return
        set(null)
        runCatching { call("/api/watch/${s.id}", "DELETE", token = s.token) }
    }

    /** Sends the copy again, as it is now. */
    suspend fun push() = lock.withLock {
        var again = true
        while (again) {
            again = false
            val s = share?.takeIf { it.expires > now() } ?: run { if (share != null) set(null); return@withLock }
            try {
                val data = withContext(Dispatchers.Default) { seal(snapshot(s), s) }
                if (s.pending == true) {
                    // Made, not yet sent: it goes up as a new copy. Already there (a reply lost on the way): it's made.
                    try {
                        val made = call("/api/watch", "POST", buildJsonObject {
                            put("id", s.id)
                            put("token", s.token)
                            put("hours", maxOf(0.1, (s.expires - now()) / HOUR))
                            put("data", data)
                        })
                        val expires = (made["expires"] as? JsonPrimitive)?.doubleOrNull ?: s.expires
                        share?.takeIf { it.id == s.id }?.let { set(it.copy(pending = null, expires = expires, sent = now())) }
                    } catch (e: Failed) {
                        if (e.code != "TAKEN") throw e
                        share?.takeIf { it.id == s.id }?.let { set(it.copy(pending = null)) }
                        again = true
                    }
                    continue
                }
                call("/api/watch/${s.id}", "PUT", buildJsonObject { put("data", data) }, s.token)
                share?.takeIf { it.id == s.id }?.let { set(it.copy(sent = now())) }
            } catch (e: Failed) {
                // Ended on the server (it ran out): nothing left to share.
                if (e.code == "GONE") set(null)
                return@withLock
            }
        }
    }
}

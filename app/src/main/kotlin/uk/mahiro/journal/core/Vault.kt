package uk.mahiro.journal.core

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.serialization.Serializable
import java.io.File
import java.security.SecureRandom
import java.text.Normalizer
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/* The lock (lib/kv.ts): with it on, the journal and everything said of the
   person (saved list, medicines, limits, products) are encrypted on this
   device with AES-GCM under a random key, and that key is kept wrapped by
   the one a code makes (PBKDF2-SHA256, 600,000 rounds). Nothing is
   readable until the code is typed. The code can't be reset: forgotten,
   the data on this device is lost. */

@Serializable
private data class Wrapped(val salt: String, val iv: String, val key: String)

object Vault {
    private const val ROUNDS = 600_000
    private const val PREFIX = "sealed:"
    private lateinit var prefs: SharedPreferences
    private lateinit var dir: File
    private val random = SecureRandom()

    /** The data key, while the journal is open; null while it's locked. */
    private var key: SecretKey? = null

    /** Whether a lock is set at all. */
    var on by mutableStateOf(false)
        private set

    /** Whether the code is wanted before anything can be read. */
    var shut by mutableStateOf(false)
        private set

    /** Minutes out of sight after which the code is asked again; 0, only when the app is opened. */
    var after by mutableStateOf(0)
        private set

    fun open(context: Context) {
        prefs = context.getSharedPreferences("oyama", Context.MODE_PRIVATE)
        dir = context.filesDir
        on = prefs.contains("lock")
        shut = on
        after = prefs.getInt("lockAfter", 0)
    }

    private fun b64(b: ByteArray) = Base64.encodeToString(b, Base64.NO_WRAP)
    private fun unb64(s: String) = Base64.decode(s, Base64.NO_WRAP)

    private fun keyOf(code: String, salt: ByteArray): SecretKey {
        val spec = PBEKeySpec(Normalizer.normalize(code, Normalizer.Form.NFC).toCharArray(), salt, ROUNDS, 256)
        val raw = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        return SecretKeySpec(raw, "AES")
    }

    private fun encrypt(k: SecretKey, plain: ByteArray): Pair<ByteArray, ByteArray> {
        val iv = ByteArray(12).also(random::nextBytes)
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, k, GCMParameterSpec(128, iv)) }
        return iv to c.doFinal(plain)
    }

    private fun decrypt(k: SecretKey, iv: ByteArray, ct: ByteArray): ByteArray =
        Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, k, GCMParameterSpec(128, iv)) }.doFinal(ct)

    private fun wrap(data: SecretKey, code: String): String {
        val salt = ByteArray(16).also(random::nextBytes)
        val (iv, ct) = encrypt(keyOf(code, salt), data.encoded)
        return JournalJson.encodeToString(Wrapped.serializer(), Wrapped(b64(salt), b64(iv), b64(ct)))
    }

    /** What's kept, sealed while the lock is on. */
    fun seal(text: String): String {
        val k = key ?: return text
        val (iv, ct) = encrypt(k, text.toByteArray())
        return PREFIX + b64(iv) + "." + b64(ct)
    }

    /** What was kept, opened; null if it can't be (still locked, or not this key's). */
    fun unseal(text: String?): String? {
        if (text == null || !text.startsWith(PREFIX)) return text
        val k = key ?: return null
        val (iv, ct) = text.removePrefix(PREFIX).split('.').let { it[0] to it[1] }
        return runCatching { String(decrypt(k, unb64(iv), unb64(ct))) }.getOrNull()
    }

    /** Opens with the code; false if it isn't the code. Slow on purpose: off the main thread. */
    fun tryCode(code: String): Boolean {
        val w = runCatching { JournalJson.decodeFromString(Wrapped.serializer(), prefs.getString("lock", null)!!) }.getOrNull() ?: return false
        val raw = runCatching { decrypt(keyOf(code, unb64(w.salt)), unb64(w.iv), unb64(w.key)) }.getOrNull() ?: return false
        key = SecretKeySpec(raw, "AES")
        return true
    }

    /** After the code: the journal can be read. */
    fun opened() {
        shut = false
    }

    /** Turns the lock on with this code, and seals what's kept. Slow: off the main thread. */
    fun lockOn(code: String) {
        val data = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        val wrapped = wrap(data, code)
        key = data
        prefs.edit().putString("lock", wrapped).commit()
        on = true
        resave()
    }

    /** Turns the lock off: everything is kept in the open again. */
    fun lockOff() {
        key = null
        prefs.edit().remove("lock").remove("lockAfter").commit()
        on = false
        after = 0
        resave()
    }

    fun chooseAfter(minutes: Int) {
        after = minutes
        prefs.edit().putInt("lockAfter", minutes).apply()
    }

    /** Locks now: the key and everything read with it are let go of. */
    fun lockNow() {
        if (!on) return
        key = null
        Journal.close()
        Person.close()
        Store.closeSealed()
        shut = true
    }

    private var hiddenAt = 0L

    fun hidden() {
        hiddenAt = System.currentTimeMillis()
    }

    fun shown() {
        if (on && !shut && after > 0 && hiddenAt > 0 && System.currentTimeMillis() - hiddenAt > after * 60_000L) lockNow()
    }

    /** Writes everything again, sealed or not as the lock now says. */
    private fun resave() {
        Journal.resave()
        Person.resave()
        Store.resaveSealed()
    }

    /** Erases everything this app keeps on the device: journal, person, lock and settings.
        The lock screen, if it's up, stays until the app starts over. */
    fun wipe(context: Context) {
        key = null
        Journal.close()
        Person.close()
        Store.closeSealed()
        dir.listFiles()?.forEach { it.deleteRecursively() }
        prefs.edit().clear().commit()
        context.getSharedPreferences("oyama", Context.MODE_PRIVATE).edit().clear().commit()
        on = false
        after = 0
    }
}

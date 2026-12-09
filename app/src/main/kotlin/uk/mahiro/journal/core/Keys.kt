package uk.mahiro.journal.core

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.SecureRandom
import java.text.Normalizer
import java.util.Base64
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/* The keys behind an account, as the site's lib/keys.ts makes them, so a
   journal sealed here opens there and the other way round.

   A password is stretched (PBKDF2-SHA256, 600,000 rounds, salted with the
   lowercased username) and split with HKDF into two keys that can't be
   worked back to each other: a sign-in key, the only thing the server is
   sent, and a key that wraps the journal key. The journal key is random,
   made when the account is, and encrypts the journal (AES-GCM) before it
   leaves. It's stored on the server wrapped twice: by the password's key
   and by a recovery key, 160 random bits shown once as 32 letters and
   digits. */

object Keys {
    private val random = SecureRandom()
    private fun bytes(n: Int) = ByteArray(n).also { random.nextBytes(it) }

    fun b64url(b: ByteArray): String = Base64.getUrlEncoder().withoutPadding().encodeToString(b)
    fun unb64url(s: String): ByteArray = Base64.getUrlDecoder().decode(s.trimEnd('='))

    private const val ROUNDS = 600_000

    /** One account per name, whatever its case. */
    fun nameKey(username: String) = username.trim().lowercase()

    /** `auth` is sent to the server to sign in and opens nothing; `kek` wraps the journal key and never leaves. */
    class Pair(val auth: String, val kek: ByteArray)

    private fun hmac(key: ByteArray, vararg parts: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        for (p in parts) mac.update(p)
        return mac.doFinal()
    }

    /** HKDF-SHA256 with an empty salt, 32 bytes. HMAC pads its key with zeros, so an empty salt is 32 zeros. */
    private fun hkdf(material: ByteArray, info: String): ByteArray {
        val prk = hmac(ByteArray(32), material)
        return hmac(prk, info.toByteArray(), byteArrayOf(1))
    }

    private fun split(material: ByteArray, label: String) = Pair(b64url(hkdf(material, "$label/auth")), hkdf(material, "$label/key"))

    /** PBKDF2-HMAC-SHA256 for one 32-byte block, over the password's UTF-8 bytes as Web Crypto reads them. */
    private fun pbkdf2(password: ByteArray, salt: ByteArray, rounds: Int): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        // An empty key can't be made, but HMAC pads a key with zeros, so one zero byte is the same.
        mac.init(SecretKeySpec(password.takeIf { it.isNotEmpty() } ?: ByteArray(1), "HmacSHA256"))
        mac.update(salt)
        mac.update(byteArrayOf(0, 0, 0, 1))
        var u = mac.doFinal()
        val out = u.copyOf()
        for (i in 1 until rounds) {
            u = mac.doFinal(u)
            for (k in out.indices) out[k] = (out[k].toInt() xor u[k].toInt()).toByte()
        }
        return out
    }

    /** The keys a username and password make. Takes a moment: that's the point. Off the main thread. */
    fun passwordKeys(username: String, password: String): Pair {
        val bits = pbkdf2(Normalizer.normalize(password, Normalizer.Form.NFC).toByteArray(), "oyama-journal/v1/${nameKey(username)}".toByteArray(), ROUNDS)
        return split(bits, "oyama-journal/v1/password")
    }

    /* A recovery key: 20 random bytes in Crockford's base 32, no I, L, O or U, grouped in fours. */

    private const val B32 = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"

    fun newRecoveryCode(): String {
        var bits = 0
        var value = 0
        val out = StringBuilder()
        for (b in bytes(20)) {
            value = (value shl 8) or (b.toInt() and 255)
            bits += 8
            while (bits >= 5) {
                out.append(B32[(value ushr (bits - 5)) and 31])
                bits -= 5
            }
            value = value and ((1 shl bits) - 1)
        }
        return out.chunked(4).joinToString("-")
    }

    /** The 20 bytes a recovery key stands for, however it was typed, or null if it isn't one. */
    fun parseRecoveryCode(text: String): ByteArray? {
        val clean = text.uppercase().replace(Regex("[\\s-]+"), "").replace(Regex("[IL]"), "1").replace("O", "0")
        if (clean.length != 32 || clean.any { it !in B32 }) return null
        val out = ByteArray(20)
        var bits = 0
        var value = 0
        var i = 0
        for (c in clean) {
            value = (value shl 5) or B32.indexOf(c)
            bits += 5
            if (bits >= 8) {
                out[i++] = ((value ushr (bits - 8)) and 255).toByte()
                bits -= 8
                value = value and ((1 shl bits) - 1)
            }
        }
        return out
    }

    fun recoveryKeys(code: String): Pair? = parseRecoveryCode(code)?.let { split(it, "oyama-journal/v1/recovery") }

    /* ── the journal key ── */

    @kotlinx.serialization.Serializable
    data class Wrapped(val iv: String, val data: String)

    fun newJournalKey(): ByteArray = bytes(32)

    private fun gcm(mode: Int, key: ByteArray, iv: ByteArray, input: ByteArray, aad: ByteArray? = null): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        if (aad != null) c.updateAAD(aad)
        return c.doFinal(input)
    }

    fun wrap(key: ByteArray, kek: ByteArray): Wrapped {
        val iv = bytes(12)
        return Wrapped(b64url(iv), b64url(gcm(Cipher.ENCRYPT_MODE, kek, iv, key)))
    }

    /** The journal key inside `w`; throws if `kek` isn't the one that wrapped it. */
    fun unwrap(w: Wrapped, kek: ByteArray): ByteArray = gcm(Cipher.DECRYPT_MODE, kek, unb64url(w.iv), unb64url(w.data)).also { require(it.size == 32) }

    /* ── the journal, sealed ── */

    /** Compressed (a first byte of 1). */
    private fun pack(text: String): ByteArray {
        val z = ByteArrayOutputStream()
        GZIPOutputStream(z).use { it.write(text.toByteArray()) }
        return byteArrayOf(1) + z.toByteArray()
    }

    private fun unpack(b: ByteArray): String {
        val body = b.copyOfRange(1, b.size)
        return if (b[0].toInt() == 0) String(body) else GZIPInputStream(ByteArrayInputStream(body)).use { String(it.readBytes()) }
    }

    /** Bound to the account, so a copy can't be passed off as another's. */
    private fun aad(userId: String) = "oyama-journal/v1/vault/$userId".toByteArray()

    fun seal(text: String, key: ByteArray, userId: String): String {
        val iv = bytes(12)
        return "v1.${b64url(iv)}.${b64url(gcm(Cipher.ENCRYPT_MODE, key, iv, pack(text), aad(userId)))}"
    }

    fun unseal(sealed: String, key: ByteArray, userId: String): String {
        val parts = sealed.split('.')
        require(parts.size == 3 && parts[0] == "v1") { "Not a sealed journal" }
        return unpack(gcm(Cipher.DECRYPT_MODE, key, unb64url(parts[1]), unb64url(parts[2]), aad(userId)))
    }
}

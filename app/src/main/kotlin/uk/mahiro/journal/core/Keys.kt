package uk.mahiro.journal.core

import java.util.Base64

/** The spelling the site gives its keys and sealed text: base64 for a web address, unpadded. */
object Keys {
    fun b64url(b: ByteArray): String = Base64.getUrlEncoder().withoutPadding().encodeToString(b)
    fun unb64url(s: String): ByteArray = Base64.getUrlDecoder().decode(s.trimEnd('='))
}

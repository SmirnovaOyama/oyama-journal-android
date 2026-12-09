package uk.mahiro.journal

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import uk.mahiro.journal.core.Keys
import java.io.File

/* An account's keys against the site's own lib/keys.ts (tools/expected.mjs):
   the same password and recovery key make the same sign-in keys, and what
   the site wrapped and sealed opens here. */
class KeysTest {
    private val v: JsonObject? = System.getProperty("expected").orEmpty().takeIf { it.isNotEmpty() && File(it).exists() }
        ?.let { Json.parseToJsonElement(File(it).readText()).jsonObject["keys"]?.jsonObject }

    private fun s(k: String) = v!!.getValue(k).jsonPrimitive.content
    private fun w(k: String) = v!!.getValue(k).jsonObject.let { Keys.Wrapped(it.getValue("iv").jsonPrimitive.content, it.getValue("data").jsonPrimitive.content) }

    @Test
    fun aPasswordMakesTheSitesKeys() {
        assumeTrue(v != null)
        val pk = Keys.passwordKeys(s("username"), s("password"))
        assertEquals(s("auth"), pk.auth)
        assertArrayEquals(Keys.unb64url(s("key")), Keys.unwrap(w("wrapped"), pk.kek))
    }

    @Test
    fun aRecoveryKeyMakesTheSitesKeys() {
        assumeTrue(v != null)
        val rk = Keys.recoveryKeys(s("code").lowercase().replace("-", " "))!!
        assertEquals(s("recoveryAuth"), rk.auth)
        assertArrayEquals(Keys.unb64url(s("key")), Keys.unwrap(w("recoveryWrapped"), rk.kek))
    }

    @Test
    fun theSitesSealedJournalOpensHere() {
        assumeTrue(v != null)
        val key = Keys.unb64url(s("key"))
        assertEquals(s("text"), Keys.unseal(s("sealed"), key, s("user")))
        assertEquals(s("text"), Keys.unseal(Keys.seal(s("text"), key, s("user")), key, s("user")))
    }

    @Test
    fun recoveryCodesReadBack() {
        repeat(50) {
            val code = Keys.newRecoveryCode()
            assertEquals(39, code.length)
            val bytes = Keys.parseRecoveryCode(code)!!
            assertEquals(20, bytes.size)
        }
    }
}

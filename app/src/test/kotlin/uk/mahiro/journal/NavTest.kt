package uk.mahiro.journal

import androidx.compose.runtime.saveable.SaverScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import uk.mahiro.journal.ui.Nav
import uk.mahiro.journal.ui.Screen
import uk.mahiro.journal.ui.Tab

/* Where the reader is, kept while the activity is made again: the phone turned, the app cleared away behind others (ui/Nav.kt). */
class NavTest {
    private fun madeAgain(nav: Nav): Nav {
        val kept = with(Nav.Saver) { SaverScope { true }.save(nav) }
        return Nav.Saver.restore(kept!!)!!
    }

    /** One of every kind of page, with everything it can be opened with. */
    private val pages = listOf(
        Screen.Journal,
        Screen.Search,
        Screen.Mix(listOf("mdma", "caffeine")),
        Screen.Saved,
        Screen.Settings,
        Screen.Substance("lsd"),
        Screen.Kind("tryptamine"),
        Screen.Session("a1"),
        Screen.History("caffeine"),
        Screen.Product("known:coffee", join = true),
        Screen.Log(substance = "mdma", edit = "a2", route = "Oral", dose = 62.5, unit = "mg", join = true),
        Screen.Emergency,
        Screen.Structure("lsd"),
        Screen.SettingsPage("lock"),
        Screen.OwnUnit(id = "u1", substance = "caffeine", name = "半杯 “espresso”", route = "Oral"),
        Screen.OwnSubstance(null),
        Screen.Guide("testing"),
    )

    @Test
    fun everyPageComesBackAsItWas() {
        val nav = Nav(Tab.Journal)
        pages.forEach(nav::push)
        val back = madeAgain(nav)
        assertEquals(nav.stack.toList(), back.stack.toList())
        // Navigation 3 files what's typed on a page under these words for it.
        assertEquals(nav.stack.map { it.toString() }, back.stack.map { it.toString() })
        assertEquals(Tab.Journal, back.start)
    }

    @Test
    fun noKindOfPageIsLeftOut() {
        val kinds = Screen::class.java.declaredClasses.filter { Screen::class.java.isAssignableFrom(it) }
        assertEquals(kinds.map { it.simpleName }.sorted(), pages.map { it.javaClass.simpleName }.sorted())
    }

    @Test
    fun aPageOpenedAfterwardsIsANewOne() {
        val nav = Nav(Tab.Search)
        nav.push(Screen.Substance("lsd"))
        nav.push(Screen.Substance("mdma"))
        nav.pop()
        val back = madeAgain(nav)
        // The page gone back from had a number of its own: the next one doesn't get it, nor what was typed under it.
        back.push(Screen.Substance("mdma"))
        assertEquals(listOf(0, 1, 3), back.stack.map { it.n })
    }

    @Test
    fun whatCantBeReadBackIsLetGo() {
        assertNull(Nav.Saver.restore("not a stack"))
        assertNull(Nav.Saver.restore("""{"start":"Journal","next":2,"stack":[]}"""))
        assertNull(Nav.Saver.restore("""{"start":"Journal","next":2,"stack":[{"n":0,"screen":{"type":"a page since done away with"}}]}"""))
    }
}

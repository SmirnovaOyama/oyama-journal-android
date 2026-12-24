package uk.mahiro.journal

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Test
import uk.mahiro.journal.core.Lang
import uk.mahiro.journal.core.Words
import java.io.File

/* Whether the app's lines have their Chinese. A line is looked up by its English, word for word, in the
   site's lists and then in the app's own (core/Words.kt), and is shown in English where neither has it. So
   a line the site has since reworded turns English without a sound, as the intro's did. This reads the
   lines out of the app's sources, both what is written into tr() and what a page keeps in a list for it,
   and looks each up as the app does, in 正體 and in 简体. A single word in a list is read in the intro's
   files alone: elsewhere nothing tells a label such as “Oral” from a name the code goes by. */
class WordsTest {
    private val web = File(System.getProperty("web") ?: "build/web")
    private val sources = File("src/main/kotlin/uk/mahiro/journal")

    /* In the intro's files whatever opens with a capital is said to the reader, a single word too; what
       doesn't is the name of a drawing or a substance's id. */
    private val intro = listOf("ui/screens/Onboarding.kt", "ui/screens/OnboardingStages.kt").map { File(sources, it) }

    private data class Line(val text: String, val sense: String?, val where: String)

    @Test
    fun everyLineHasItsChinese() {
        val files = sources.walk().filter { it.extension == "kt" }.sortedBy { it.name }.toList()
        val pages = files.filter { it.name != "Words.kt" }
        val lines = (files.flatMap(::said) + pages.flatMap(::kept) + intro.flatMap(::listed)).distinct()
        assertTrue("only ${lines.size} lines read in ${sources.absolutePath}", lines.size > 1300)

        val lacking = LinkedHashMap<Line, MutableList<String>>()
        for (lang in listOf(Lang.Hant, Lang.Hans)) {
            Words.speak(lang) { File(web, "assets/$it").readText() }
            for (l in lines) if (Words.translated(l.text, l.sense) == null) lacking.getOrPut(l) { mutableListOf() } += lang.label
        }
        val list = lacking.entries.joinToString("\n") { (l, langs) -> "${l.where} (${langs.joinToString()}): ${l.text}" }
        assertTrue(
            "Lines with no Chinese: ${lacking.size}. Say each as the site says it now, or give it its Chinese in Words.kt. " +
                "What isn't said to the reader is named in ASIDE or NAMES here:\n$list",
            lacking.isEmpty(),
        )
    }

    @After
    fun backToEnglish() = Words.speak(Lang.En) { "" }

    /** What a file writes into tr(), trNamed() and trSense(): a line, or each line an if or a when there can come to. */
    private fun said(file: File): List<Line> {
        val code = code(file)
        return CALL.findAll(code).flatMap { call ->
            val (text, after) = firstArgument(code, call.range.last + 1)
            val sense = if (call.groupValues[1] == "Sense") SENSE.matchAt(code, after)?.let { plain(it.groupValues[1]) } else null
            OUTCOME.findAll(text).filter { it.groupValues[1].isNotEmpty() }.map { Line(plain(it.groupValues[1]), sense, "${file.name}:${lineAt(code, call.range.first)}") }
        }.toList()
    }

    /** What a file keeps outside tr() that reads as English, in two words or more. */
    private fun kept(file: File): List<Line> {
        val code = code(file)
        val inside = ArrayList<String>()
        val lines = ArrayList<Line>()
        for (m in TOKEN.findAll(code)) {
            val call = m.groups[2]?.value
            val text = m.groupValues[1]
            if (call != null) inside += call
            else if (m.value in ")]}") inside.removeLastOrNull() ?: error("${file.name}:${lineAt(code, m.range.first)}: a bracket closed that wasn't open")
            else if (ENGLISH.matches(text) && inside.none(ASIDE::matches) && !NAMES.matches(text)) lines += Line(plain(text), null, "${file.name}:${lineAt(code, m.range.first)}")
        }
        check(inside.isEmpty()) { "${file.name}: brackets left open, $inside" }
        return lines
    }

    /** Every string in a file that opens with a capital. */
    private fun listed(file: File): List<Line> {
        val code = code(file)
        return PIECE.findAll(code).filter { it.groupValues[1].firstOrNull()?.isUpperCase() == true }
            .map { Line(plain(it.groupValues[1]), null, "${file.name}:${lineAt(code, it.range.first)}") }.toList()
    }

    /** A file with its comments taken out, and its lines left where they were. */
    private fun code(file: File) = PIECE.replace(file.readText()) { if (it.value[0] == '/') "\n".repeat(it.value.count { c -> c == '\n' }) else it.value }

    private fun lineAt(code: String, at: Int) = code.substring(0, at).count { it == '\n' } + 1

    /** From just inside a call's bracket, its first argument and where that ends. */
    private fun firstArgument(code: String, at: Int): Pair<String, Int> {
        var depth = 0
        for (m in MARK.findAll(code, at)) {
            val c = m.value
            if (depth == 0 && c in ",)") return code.substring(at, m.range.first) to m.range.first
            if (c in "([{") depth++ else if (c in ")]}") depth--
        }
        error("a call with no end")
    }

    /** A string as it reads, from how it's written. */
    private fun plain(written: String) = Json.parseToJsonElement("\"" + written.replace("\\$", "$").replace("\\'", "'") + "\"").jsonPrimitive.content

    private companion object {
        const val STRING = "\"((?:[^\"\\\\]|\\\\.)*)\""

        /** A comment, a string or a character, whole: a quote or a slash inside one opens nothing. */
        val PIECE = Regex("//.*|/\\*[\\s\\S]*?\\*/|\"{3}[\\s\\S]*?\"{3,}|$STRING|'(?:[^'\\\\]|\\\\u.{4}|\\\\.)'")
        val MARK = Regex("$STRING|[(){}\\[\\],]")
        val CALL = Regex("\\btr(Named|Sense)?\\(")
        val SENSE = Regex(",\\s*$STRING")

        /** A string an argument comes to: the whole of it, or what follows an if's condition, an else, an arrow or a ?:. */
        val OUTCOME = Regex("(?:^|\\)|\\belse|->|\\?:)\\s*$STRING(?!\\s*->)")

        /** A string, a character or a bracket, and the name before an opening one. */
        val TOKEN = Regex("\"{3}[\\s\\S]*?\"{3,}|$STRING|'(?:[^'\\\\]|\\\\u.{4}|\\\\.)'|([\\w.]*)[(\\[{]|[)\\]}]")

        /** Two words or more, with nothing put in by a $ and nothing in Chinese or Japanese. */
        val ENGLISH = Regex("(?=.*[A-Za-z]\\S*\\s.*[a-z]{2})[\\w“{][^$\\u3000-\\uffff]*")

        /* Calls whose strings aren't left for tr(): it has them already; or they say whose page something is
           on, by its own title; or have their Chinese beside them; or are matched, stored or logged. */
        val ASIDE = Regex(
            "tr(Named|Sense)?|Source|CheckingService|Cite|Names|drug|KnownProduct|KindOf|LockWords|" +
                "Family|Regex|setOf|(.*\\.)?(contains|stage|put)|error|Log\\.\\w|Deprecated",
        )

        /* And the names that stand outside any such call. */
        val NAMES = Regex("very full|a (couple of|few)|Limited data|PMDA, package insert|PsychonautWiki, Volumetric liquid dosing|Hiemke C, et al\\. .*|Smirnova Anya|(Amsterdam|New_York) .*")
    }
}

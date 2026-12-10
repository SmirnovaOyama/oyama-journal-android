package uk.mahiro.journal.core

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.Locale

/* The site's lib/i18n.ts, as it is there: every line is written in English
   in the code, and 正體中文 and 简体中文 come from the site's own word lists
   (assets/words, made from src/lib/zh-*.ts by tools/sync.mjs), keyed by the
   English. A line with no translation stays in English. */

enum class Lang(val tag: String, val label: String) {
    En("en", "English"),
    Hant("zh-Hant", "正體中文"),
    Hans("zh-Hans", "简体中文");

    companion object {
        fun of(tag: String?) = entries.firstOrNull { it.tag == tag }

        /** The device's language, where it's one of these. */
        fun device(): Lang {
            val l = Locale.getDefault()
            if (l.language != "zh") return En
            val hans = l.script == "Hans" || (l.script.isEmpty() && l.country in setOf("CN", "SG", "MY"))
            return if (hans) Hans else Hant
        }
    }
}

object Words {
    var lang by mutableStateOf(Lang.En)
        private set
    private var dict: Map<String, String>? = null
    private var data: Map<String, String>? = null
    private var vocabulary: List<Pair<String, String>>? = null
    private var termsOf: List<Pair<String, String>>? = null
    private var termsMade: List<Pair<Regex, String>>? = null

    /** The vocabulary as patterns, longest first, made the first time it's needed. */
    private fun terms(): List<Pair<Regex, String>>? {
        val v = vocabulary ?: return null
        if (termsOf !== v) {
            termsOf = v
            termsMade = v.sortedByDescending { it.first.length }.mapNotNull { (en, zh) ->
                runCatching {
                    Regex("(^|[^A-Za-z])${en.replace(Regex("[-\\s]"), "[-\\\\s]")}(s|es)?(?![A-Za-z])", RegexOption.IGNORE_CASE) to zh
                }.getOrNull()
            }
        }
        return termsMade
    }

    val isZh get() = lang != Lang.En
    val hans get() = lang == Lang.Hans
    val locale: Locale get() = when (lang) {
        Lang.Hant -> Locale.forLanguageTag("zh-TW")
        Lang.Hans -> Locale.forLanguageTag("zh-CN")
        Lang.En -> Locale.UK
    }

    /** Switch language. `read` opens an asset by path. */
    fun speak(next: Lang, read: (String) -> String) {
        if (next == Lang.En) {
            dict = null
            data = null
            vocabulary = null
        } else {
            val root = Json.parseToJsonElement(read("words/${next.tag}.json")).jsonObject
            val ui = root["ui"]!!.jsonObject.mapValues { it.value.jsonPrimitive.content }
            val own = EXTRA.mapValues { if (next == Lang.Hans) it.value.second else it.value.first }
            dict = own + ui
            data = root["data"]!!.jsonObject.entries.associate { loose(it.key) to it.value.jsonPrimitive.content }
            vocabulary = root["terms"]!!.jsonArray.map { it.jsonArray[0].jsonPrimitive.content to it.jsonArray[1].jsonPrimitive.content }
        }
        lang = next
    }

    private val NOTE = Regex("^\\s*note:\\s*", RegexOption.IGNORE_CASE)
    private val HYPHENS = Regex("[-‐–]")
    private val SPACES = Regex("\\s+")
    private val STOP = Regex("[.。]$")
    internal fun loose(s: String) =
        s.replace(NOTE, "").replace(HYPHENS, " ").replace(SPACES, " ").trim().replace(STOP, "").lowercase(Locale.ROOT)

    fun word(text: String, sense: String? = null): String {
        val d = dict
        if (lang == Lang.En || d == null) return text
        return (sense?.let { d["$text|$it"] } ?: d[text]) ?: text
    }

    /** A catalogue line in the reader's language, or as it is. */
    fun dataText(raw: String): String {
        val d = data
        if (lang == Lang.En || raw.isEmpty() || d == null) return raw
        d[loose(raw)]?.let { return it }
        if (raw.contains(',') || raw.contains(';')) {
            val parts = raw.split(Regex("\\s*[,;]\\s*")).filter { it.isNotEmpty() }.map { d[loose(it)] }
            if (parts.isNotEmpty() && parts.all { it != null }) return parts.joinToString("、")
        }
        return if (raw.any { it.isDigit() }) spanText(raw) else raw
    }

    fun dataWhole(raw: String): String {
        val d = data
        if (lang == Lang.En || raw.isEmpty() || d == null) return ""
        return d[loose(raw)] ?: ""
    }

    private val HAN_GAP = Regex("([\\u3400-\\u9fff])\\s+(?=[\\u3400-\\u9fff])")

    /** A line of pharmacology's small vocabulary, term by term. */
    fun termText(raw: String): String {
        val t = terms()
        if (lang == Lang.En || raw.isEmpty() || t == null) return raw
        data?.get(loose(raw))?.let { return it }
        var out = raw
        var hit = false
        for ((re, zh) in t) {
            out = re.replace(out) { m ->
                hit = true
                m.groupValues[1] + zh
            }
        }
        val timed = spanText(out)
        if (timed != out) {
            out = timed
            hit = true
        }
        if (!hit) return raw
        val named = out.contains(':')
        return spaced(
            (if (named) out else out.replace(HAN_GAP, "$1"))
                .replace(Regex(";\\s*"), "；")
                .replace(Regex(":\\s*"), "：")
                .replace(Regex(",\\s*(?=[\\u3400-\\u9fff])"), "、")
                .replace(Regex("\\s{2,}"), " ")
                .trim(),
        )
    }

    private val HAN_LATIN = Regex("([\\u3400-\\u9fff])([A-Za-z0-9(])")
    private val LATIN_HAN = Regex("([A-Za-z0-9)%])([\\u3400-\\u9fff])")

    /** A thin space between Han and Latin, as Chinese typesetting has it. */
    fun spaced(text: String): String =
        if (lang == Lang.En) text else text.replace(HAN_LATIN, "$1 $2").replace(LATIN_HAN, "$1 $2")

    private val ROA_TAIL = Regex("(\\S)\\((\\w+)\\)$")
    fun roaName(raw: String): String {
        val roa = raw
            .replace(Regex("_(?:ER|XR)$"), " (extended release)")
            .replace(Regex("_IR$"), " (immediate release)")
            .replace(ROA_TAIL) { m -> "${m.groupValues[1]} (${if (m.groupValues[2] == "Pure") "pure" else m.groupValues[2]})" }
        val d = dict
        if (lang == Lang.En || roa.isEmpty() || d == null) return roa
        d[roa]?.let { return it }
        return splitKeeping(roa, Regex("\\s*/\\s*|\\s*\\(|\\)|,\\s*")).joinToString("") { d[it.trim()] ?: it }
            .replace(Regex("\\s*\\(([^)]*)\\)"), "（$1）")
    }

    private fun splitKeeping(s: String, re: Regex): List<String> {
        val out = mutableListOf<String>()
        var at = 0
        for (m in re.findAll(s)) {
            out += s.substring(at, m.range.first)
            out += m.value
            at = m.range.last + 1
        }
        out += s.substring(at)
        return out
    }

    private val UNITS = mapOf(
        "s" to ("秒" to "秒"), "mi" to ("分鐘" to "分钟"), "h" to ("小時" to "小时"), "d" to ("天" to "天"),
        "w" to ("週" to "周"), "mo" to ("個月" to "个月"), "y" to ("年" to "年"),
    )
    private val SPAN = Regex("(\\d\\+?)\\s*(seconds?|sec|s|minutes?|min|hours?|h|days?|d|weeks?|months?|years?)\\b", RegexOption.IGNORE_CASE)

    fun spanText(raw: String): String {
        if (lang == Lang.En || raw.isEmpty()) return raw
        return SPAN.replace(raw) { m ->
            val w = m.groupValues[2].lowercase(Locale.ROOT)
            val key = when {
                w.startsWith("s") -> "s"
                w.startsWith("mi") -> "mi"
                w.startsWith("h") -> "h"
                w.startsWith("d") -> "d"
                w.startsWith("w") -> "w"
                w.startsWith("mo") -> "mo"
                else -> "y"
            }
            val u = UNITS.getValue(key)
            "${m.groupValues[1]} ${if (hans) u.second else u.first}"
        }
    }
}

private val VAR = Regex("\\{(\\w+)\\}")
private fun show(v: Any?): String = when (v) {
    is Double -> if (v % 1.0 == 0.0 && kotlin.math.abs(v) < 1e15) v.toLong().toString() else v.toString()
    is Float -> show(v.toDouble())
    else -> v.toString()
}

/** A line in the reader's language. `{0}`, `{1}` take `args` in order. */
fun tr(text: String, vararg args: Any?): String {
    val s = Words.word(text)
    if (args.isEmpty()) return s
    return VAR.replace(s) { m -> m.groupValues[1].toIntOrNull()?.let { args.getOrNull(it) }?.let(::show) ?: m.value }
}

/** The same, for a line whose blanks are named: `{time}`, `{day}`. */
fun trNamed(text: String, vararg vars: Pair<String, Any?>): String {
    val by = vars.toMap()
    return VAR.replace(Words.word(text)) { m -> by[m.groupValues[1]]?.let(::show) ?: m.value }
}

/** A word with more than one meaning, said in one of them ("g" as a unit). */
fun trSense(text: String, sense: String) = Words.word(text, sense)

fun dataText(raw: String) = Words.dataText(raw)
fun roaName(raw: String) = Words.roaName(raw)
fun unitText(u: String) = trSense(u, "unit")

fun phraseList(xs: List<String>, last: String = "and"): String {
    if (xs.size < 2) return xs.joinToString("")
    val word = tr(if (last == "and") " and " else " or ")
    return xs.dropLast(1).joinToString(tr(", ")) + word + xs.last()
}

/** Lines only this app has, which the site's lists don't carry: 正體, then 简体. */
private val EXTRA: Map<String, Pair<String, String>> = mapOf(
    "Anyone with this link can see this session’s doses until then, so it’s meant only for the person watching. They’ll see updates while this app is open on your phone." to
        ("在那之前，任何拿到連結的人都能看到此次日誌的用藥，所以它只適合給看顧您的人。本應用在您的手機上開著時，對方才會看到更新。" to "在那之前，任何拿到链接的人都能看到此次日志的用药，所以它只适合给看顾您的人。本应用在您的手机上开着时，对方才会看到更新。"),
    "{0} d" to ("{0} 天" to "{0} 天"),
    "1 y" to ("1 年" to "1 年"),
    "This file isn’t a journal exported from here or from PsychonautWiki Journal." to ("此檔案不是從這裡或 PsychonautWiki Journal 匯出的日誌。" to "此文件不是从这里或 PsychonautWiki Journal 导出的日志。"),
    // The lock, said of an app rather than a site with an account.
    "With the lock on, your journal, saved list, medicines, limits and products are encrypted on this device and can’t be read until the code is entered." to
        ("開啟鎖定後，日誌、收藏、藥物、上限和產品都會在此裝置上加密，輸入解鎖碼之前都無法讀取。" to "开启锁定后，日志、收藏、药物、上限和产品都会在此装置上加密，输入解锁码之前都无法读取。"),
    "On: you’ll be asked for the code when you open the app." to ("已開啟：開啟 App 時會要求輸入解鎖碼。" to "已开启：开启 App 时会要求输入解锁码。"),
    "Only when the app is opened" to ("只在開啟 App 時" to "只在开启 App 时"),
    "The code can’t be reset. If you forget it, the data on this device is lost." to ("解鎖碼無法重設。忘記的話，此裝置上的資料就找不回來。" to "解锁码无法重设。忘记的话，此装置上的资料就找不回来。"),
    "A short code stops someone who picks up your phone, not someone with time and tools; a longer one is harder to guess." to
        ("短的解鎖碼能擋住隨手拿起手機的人，擋不住有時間和工具的人；越長越難猜。" to "短的解锁码能挡住随手拿起手机的人，挡不住有时间和工具的人；越长越难猜。"),
    "Clears your journal, saved list, medicines, limits, products and lock at once." to ("一次清除日誌、收藏、藥物、上限、產品和鎖定。" to "一次清除日志、收藏、药物、上限、产品和锁定。"),
    "Stored only on this device. Export it to keep a copy." to ("只存在這部裝置上。匯出可留一份副本。" to "只存在这部设备上。导出可留一份副本。"),
    "Everything stays on this device and is never sent anywhere." to ("一切都留在這部裝置上，不會傳到任何地方。" to "一切都留在这部设备上，不会传到任何地方。"),
    "Journal exported." to ("日誌已匯出。" to "日志已导出。"),
    "The whole catalogue is on this device: search, the mix checker, the journal and this page work without a connection." to
        ("整個目錄都在這部裝置上：搜尋、混用檢查、日誌和這一頁都不需要連線。" to "整个目录都在这部设备上：搜索、混用检查、日志和这一页都不需要联网。"),
    "Website" to ("網站" to "网站"),
    "Log what you take and when. You’ll be warned if you redose too soon or take things that don’t mix." to
        ("記錄您用了什麼、什麼時候用。追加太快或混用有風險時會提醒您。" to "记录您用了什么、什么时候用。追加太快或混用有风险时会提醒您。"),
    "Log what you take. You’ll be warned before redosing or a risky mix." to ("記錄您用了什麼。追加或危險混用前會提醒您。" to "记录您用了什么。追加或危险混用前会提醒您。"),
    "Your journal is your own record. It stays on this device, and what you log is your own responsibility." to
        ("日誌是您自己的紀錄，只保存在這台裝置上；記錄的內容由您自行負責。" to "日志是您自己的记录，只保存在这台设备上；记录的内容由您自行负责。"),
    "This file isn’t a journal exported from Oyama Journal." to ("此檔案不是從 Oyama Journal 匯出的日誌。" to "此文件不是从 Oyama Journal 导出的日志。"),
    "kg" to ("公斤" to "公斤"),
    // Moving here from the website, now that there is no account in the app.
    "Migrate from Oyama Journal Web" to ("從 Oyama Journal 網頁版遷移" to "从 Oyama Journal 网页版迁移"),
    "On https://journal.mahiro.uk in the browser that holds your journal, Settings has “Export the journal”." to
        ("在保存著日誌的瀏覽器裡，https://journal.mahiro.uk 的「設定」中有「匯出日誌」。" to "在保存着日志的浏览器里，https://journal.mahiro.uk 的“设置”中有“导出日志”。"),
    "It saves one file, oyama-journal.json, with your doses, weighings, HRT records, medicines, limits and products." to
        ("它會存下一個檔案 oyama-journal.json，裡面有用藥紀錄、體重、HRT 紀錄、藥物、上限和產品。" to "它会保存一个文件 oyama-journal.json，里面有用药记录、体重、HRT 记录、药物、上限和产品。"),
    "Chosen here, the file is added to what this app already has. Nothing is replaced, and a dose already here isn’t added twice." to
        ("在這裡選取後，檔案的內容會加進此 App 已有的紀錄。不會取代任何東西，已有的用藥也不會重複加入。" to "在这里选择后，文件的内容会加进此 App 已有的记录。不会替换任何东西，已有的用药也不会重复加入。"),
    "Choose the file" to ("選取檔案" to "选择文件"),
    "Saved substances and settings aren’t in the file; they stay on the web." to ("收藏和設定不在檔案裡，仍留在網頁版。" to "收藏和设置不在文件里，仍留在网页版。"),
    "Export it any time" to ("隨時可以匯出" to "随时可以导出"),
    // A journal taken from the clipboard, beside the one chosen as a file.
    "Paste a journal" to ("貼上日誌" to "粘贴日志"),
    "Paste the file’s text" to ("貼上檔案內容" to "粘贴文件内容"),
    "The clipboard is empty." to ("剪貼簿是空的。" to "剪贴板是空的。"),
    "What’s on the clipboard isn’t a journal exported from here or from PsychonautWiki Journal." to
        ("剪貼簿裡的內容不是從這裡或 PsychonautWiki Journal 匯出的日誌。" to "剪贴板里的内容不是从这里或 PsychonautWiki Journal 导出的日志。"),
    "What’s on the clipboard isn’t a journal exported from Oyama Journal." to ("剪貼簿裡的內容不是從 Oyama Journal 匯出的日誌。" to "剪贴板里的内容不是从 Oyama Journal 导出的日志。"),
)

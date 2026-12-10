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
    // What PsychonautWiki Journal has and this one now does too: units and substances of the reader’s own,
    // doses for someone else, taken over a while, on a full stomach; and the safer-use guides.
    "Taken before" to ("之前用過的量" to "之前用过的量"),
    "A unit of your own" to ("自訂單位" to "自定义单位"),
    "It isn’t pure" to ("不是純品" to "不是纯品"),
    "How pure it is" to ("純度" to "纯度"),
    "Purity" to ("純度" to "纯度"),
    "To take {0} {2}, weigh out {1} {2} of it." to ("要用 {0} {2}，請秤出 {1} {2}。" to "要用 {0} {2}，请称出 {1} {2}。"),
    "Give or take" to ("上下誤差" to "上下误差"),
    "Give or take (optional)" to ("上下誤差（選填）" to "上下误差（选填）"),
    "Taken over a while" to ("用了一段時間" to "用了一段时间"),
    "A drink sipped, a joint passed round" to ("慢慢喝的一杯、輪著抽的一支" to "慢慢喝的一杯、轮着抽的一支"),
    "{0} to {1}, {2}" to ("{0} 到 {1}，{2}" to "{0} 到 {1}，{2}"),
    "How long it took" to ("用了多久" to "用了多久"),
    "Until {0}" to ("到 {0}" to "到 {0}"),
    "Finished at" to ("結束時間" to "结束时间"),
    "Stomach" to ("胃裡" to "胃里"),
    "Stomach: {0}" to ("胃裡：{0}" to "胃里：{0}"),
    "Empty" to ("空腹" to "空腹"),
    "A quarter full" to ("四分飽" to "四分饱"),
    "Food delays what’s swallowed. Say how full your stomach is, and the curve waits with it." to
        ("食物會延後口服的起效。選擇胃裡有多滿，曲線會跟著往後。" to "食物会延后口服的起效。选择胃里有多满，曲线会跟着往后。"),
    "On an empty stomach it’s felt soonest: around {0}." to ("空腹時起效最快：大約 {0}。" to "空腹时起效最快：大约 {0}。"),
    "On an empty stomach it’s felt soonest." to ("空腹時起效最快。" to "空腹时起效最快。"),
    "{0}: first felt around {1}, about {2} later than on an empty stomach. Waiting is safer than taking more." to
        ("{0}：大約 {1} 開始有感覺，比空腹晚約 {2}。等一等比追加安全。" to "{0}：大约 {1} 开始有感觉，比空腹晚约 {2}。等一等比追加安全。"),
    "Half full" to ("半飽" to "半饱"),
    "Full" to ("飽" to "饱"),
    "Very full" to ("很飽" to "很饱"),
    "After a meal, something swallowed can take about {0} longer to be felt. Waiting is safer than taking more." to
        ("飯後口服，可能要多等約 {0} 才有感覺。等一等比追加安全。" to "饭后口服，可能要多等约 {0} 才有感觉。等一等比追加安全。"),
    "Taken by" to ("誰用的" to "谁用的"),
    "Me" to ("我" to "我"),
    "Someone else" to ("其他人" to "其他人"),
    "Their name" to ("對方的名字" to "对方的名字"),
    "A name or a nickname" to ("名字或暱稱" to "名字或昵称"),
    "{0}’s doses are kept apart from yours. They don’t count toward your tolerance, limits or totals, and the warnings here are about what {0} took." to
        ("{0} 的用藥會和您的分開保存，不計入您的耐受性、上限或總量；這裡的提醒針對的是 {0} 用過的東西。" to "{0} 的用药会和您的分开保存，不计入您的耐受性、上限或总量；这里的提醒针对的是 {0} 用过的东西。"),
    "Described by you" to ("您自己描述的" to "您自己描述的"),
    "Describe it" to ("描述它" to "描述它"),
    "Edit its description" to ("編輯描述" to "编辑描述"),
    "{0} {1} in all, {2} in each" to ("共 {0} {1}，每個 {2}" to "共 {0} {1}，每个 {2}"),
    "{0} {1} in each" to ("每個 {0} {1}" to "每个 {0} {1}"),
    "How much is in one isn’t known, so the amount is left unknown." to
        ("不知道每個含多少，所以用量記為未知。" to "不知道每个含多少，所以用量记为未知。"),
    "With this dose, {1} would have {0} of paracetamol in 24 hours, more than the 4 g limit for adults. Too much can damage the liver. Get medical advice now." to
        ("加上這次，{1} 在 24 小時內會用到 {0} 的對乙醯胺基酚，超過成人 4 g 的上限。過量會傷肝，請立即就醫諮詢。" to "加上这次，{1} 在 24 小时内会用到 {0} 的对乙酰氨基酚，超过成人 4 g 的上限。过量会伤肝，请立即就医咨询。"),
    "{4} took {0}{1} {2} ago. It can last {3}, so another dose adds to what’s still active." to
        ("{4} 在 {2}前用了{0}{1}。它可持續 {3}，再用一次會疊加在仍在作用的量上。" to "{4} 在 {2}前用了{0}{1}。它可持续 {3}，再用一次会叠加在仍在作用的量上。"),
    "{3} took {0}{1} {2} ago." to ("{3} 在 {2}前用了{0}{1}。" to "{3} 在 {2}前用了{0}{1}。"),
    "{0}’s doses" to ("{0} 的用藥" to "{0} 的用药"),
    "Other people’s doses are kept apart from yours: they don’t count toward your tolerance, limits or totals." to
        ("其他人的用藥和您的分開保存，不計入您的耐受性、上限或總量。" to "其他人的用药和您的分开保存，不计入您的耐受性、上限或总量。"),
    "Place" to ("地點" to "地点"),
    "Where you were" to ("當時在哪裡" to "当时在哪里"),
    "Clock" to ("時刻" to "时刻"),
    "Ago" to ("多久前" to "多久前"),
    "From start" to ("距開始" to "距开始"),
    "Apart" to ("間隔" to "间隔"),
    "Your units" to ("您的單位" to "您的单位"),
    "Your unit" to ("您的單位" to "您的单位"),
    "New unit" to ("新增單位" to "新增单位"),
    "No units yet" to ("還沒有單位" to "还没有单位"),
    "Describe a pill, a capsule or a line once: what it holds, and what you call it. After that you log how many you took, and the amount is worked out for you." to
        ("把一種藥丸、膠囊或一條粉描述一次：裡面有多少、您怎麼叫它。之後只要記下用了幾個，用量會替您算好。" to "把一种药丸、胶囊或一条粉描述一次：里面有多少、您怎么叫它。之后只要记下用了几个，用量会替您算好。"),
    "In use" to ("使用中" to "使用中"),
    "Used up" to ("已用完" to "已用完"),
    "Kept for the doses counted in it, but no longer offered in the dose form." to
        ("會為用它計數的紀錄保留，但記錄用藥時不再提供。" to "会为用它计数的记录保留，但记录用药时不再提供。"),
    "Delete this unit" to ("刪除此單位" to "删除此单位"),
    "Use “{0}” as written" to ("照原樣使用「{0}」" to "照原样使用“{0}”"),
    "One of it is called" to ("一個叫做" to "一个叫做"),
    "More than one" to ("複數寫法" to "复数写法"),
    "pill, capsule, line…" to ("藥丸、膠囊、一條…" to "药丸、胶囊、一条…"),
    "Which one" to ("哪一種" to "哪一种"),
    "Blue ones, from March…" to ("藍色的、三月那批…" to "蓝色的、三月那批…"),
    "A name to tell it from your other units." to ("取個名字，和其他單位區分。" to "取个名字，和其他单位区分。"),
    "In each" to ("每個含量" to "每个含量"),
    "Leave empty if you don’t know" to ("不知道就留空" to "不知道就留空"),
    "A pill’s weight isn’t its dose, and two pills that look alike can hold different amounts. Where you can, have one tested." to
        ("藥丸的重量不等於劑量，外觀相同的兩顆含量也可能不同。可以的話，送一顆去檢測。" to "药丸的重量不等于剂量，外观相同的两颗含量也可能不同。可以的话，送一颗去检测。"),
    "Where it’s from, what a test showed…" to ("來源、檢測結果…" to "来源、检测结果…"),
    "Amount in each not known" to ("每個含量未知" to "每个含量未知"),
    "{0} each" to ("每個 {0}" to "每个 {0}"),
    "pill" to ("藥丸" to "药丸"),
    "capsule" to ("膠囊" to "胶囊"),
    "tablet" to ("藥片" to "药片"),
    "line" to ("條" to "条"),
    "spray" to ("噴" to "喷"),
    "drop" to ("滴" to "滴"),
    "puff" to ("口" to "口"),
    "scoop" to ("勺" to "勺"),
    "drink" to ("杯" to "杯"),
    "Your substances" to ("您的物質" to "您的物质"),
    "Your substance" to ("您的物質" to "您的物质"),
    "A substance of your own" to ("自訂物質" to "自定义物质"),
    "New substance" to ("新增物質" to "新增物质"),
    "Nothing of your own yet" to ("還沒有自訂物質" to "还没有自定义物质"),
    "For something the catalogue doesn’t have. Give it a name, a unit and a few words, and it’s offered whenever you log a dose." to
        ("用來記目錄裡沒有的東西。給它名字、單位和幾句說明，之後記錄用藥時就會出現。" to "用来记目录里没有的东西。给它名字、单位和几句说明，之后记录用药时就会出现。"),
    "Name" to ("名稱" to "名称"),
    "What you call it" to ("您怎麼叫它" to "您怎么叫它"),
    "The catalogue already has something by this name. Logged from the catalogue, it comes with doses, timings and mix warnings; one of your own doesn’t." to
        ("目錄裡已有同名的物質。從目錄記錄會附帶劑量、時程和混用提醒；自訂的沒有。" to "目录里已有同名的物质。从目录记录会附带剂量、时程和混用提醒；自定义的没有。"),
    "Measured in" to ("計量單位" to "计量单位"),
    "About it" to ("說明" to "说明"),
    "What it is, where it’s from, what to watch for…" to ("它是什麼、來源、要注意什麼…" to "它是什么、来源、要注意什么…"),
    "The journal knows nothing about a substance of your own: no dose scale, no timing, no mix warnings. It’s logged as you write it." to
        ("日誌對自訂物質一無所知：沒有劑量刻度、時程或混用提醒，只會照您寫的記下。" to "日志对自定义物质一无所知：没有剂量刻度、时程或混用提醒，只会照您写的记下。"),
    "Delete this description" to ("刪除此描述" to "删除此描述"),
    "Curve colours" to ("曲線顏色" to "曲线颜色"),
    "Colour {0}" to ("顏色 {0}" to "颜色 {0}"),
    "A substance gets a colour the first time you log it." to ("第一次記錄某種物質時，它會得到一個顏色。" to "第一次记录某种物质时，它会得到一个颜色。"),
    "Each substance keeps one colour on every chart. They’re handed out in order; change any of them here." to
        ("每種物質在所有圖表上都用同一個顏色。顏色依序分配，可以在這裡更改。" to "每种物质在所有图表上都用同一个颜色。颜色按顺序分配，可以在这里更改。"),
    "Safer use" to ("更安全地使用" to "更安全地使用"),
    "Safer-use guides" to ("安全使用指南" to "安全使用指南"),
    "All safer-use guides" to ("全部安全使用指南" to "全部安全使用指南"),
    "Safer use: {0}" to ("更安全地使用：{0}" to "更安全地使用：{0}"),
    "Short summaries of public harm-reduction advice. They’re information, not medical advice, and no guide makes a drug safe." to
        ("這些是公開減害建議的簡短摘要，僅供參考，不是醫療建議；沒有任何指南能讓藥物變得安全。" to "这些是公开减害建议的简短摘要，仅供参考，不是医疗建议；没有任何指南能让药物变得安全。"),
    "If something goes wrong: what to do until help arrives" to ("出狀況時：救援到達前該做什麼" to "出状况时：救援到达前该做什么"),
    "Services open, close and change their rules. Check each one’s own site before sending anything." to
        ("這些服務會開辦、停辦或更改規定。寄送任何東西之前，請先看各自的網站。" to "这些服务会开办、停办或更改规定。寄送任何东西之前，请先看各自的网站。"),
    "A substance’s own page works the liquid out for you, under Volumetric dosing." to
        ("物質頁面的「溶液定量」會替您算好溶液。" to "物质页面的“溶液定量”会替您算好溶液。"),
    "Testing what you have" to ("檢測手上的東西" to "检测手上的东西"),
    "Reagents, strips and checking services" to ("試劑、試紙與藥物檢測服務" to "试剂、试纸与药物检测服务"),
    "What’s sold as one thing is often another, or is cut with something stronger. A test can’t prove a drug is safe. It can tell you when it isn’t what you were told." to
        ("買到的東西常常不是說好的那種，或摻了更強的東西。檢測無法證明藥物安全，但能告訴您它不是對方說的那樣。" to "买到的东西常常不是说好的那种，或掺了更强的东西。检测无法证明药物安全，但能告诉您它不是对方说的那样。"),
    "Reagent kits" to ("試劑組" to "试剂盒"),
    "A reagent is a liquid that changes colour when it meets certain substances. A crumb the size of a pinhead is enough." to
        ("試劑是一種遇到特定物質會變色的液體。針頭大小的一小粒就夠了。" to "试剂是一种遇到特定物质会变色的液体。针头大小的一小粒就够了。"),
    "Use more than one. Each rules out different things: Marquis, Mecke and Mandelin are a common set, and Ehrlich shows whether something is an indole, such as LSD." to
        ("不要只用一種，每種能排除的東西不同：Marquis、Mecke 和 Mandelin 是常見組合，Ehrlich 則能看出是不是吲哚類，例如 LSD。" to "不要只用一种，每种能排除的东西不同：Marquis、Mecke 和 Mandelin 是常见组合，Ehrlich 则能看出是不是吲哚类，例如 LSD。"),
    "Read the colour in good light, within the time the kit gives, against the chart that comes with it." to
        ("在光線充足處、於試劑組指定的時間內，對照所附色卡判讀顏色。" to "在光线充足处、于试剂盒指定的时间内，对照所附色卡判读颜色。"),
    "A reagent shows what is there, not how much, and not everything that’s there. The right colour doesn’t rule out a second substance." to
        ("試劑能顯示有什麼，但看不出有多少，也無法顯示全部成分。顏色正確，不代表沒有第二種物質。" to "试剂能显示有什么，但看不出有多少，也无法显示全部成分。颜色正确，不代表没有第二种物质。"),
    "Reagents are strong acids. Keep them off your skin and out of your eyes, and throw the tested crumb away." to
        ("試劑是強酸。別讓它碰到皮膚或眼睛，測過的樣品要丟掉。" to "试剂是强酸。别让它碰到皮肤或眼睛，测过的样品要丢掉。"),
    "Fentanyl test strips" to ("芬太尼試紙" to "芬太尼试纸"),
    "A strip dipped in a sample dissolved in water shows fentanyl and many drugs like it." to
        ("把試紙浸入溶於水的樣品，可以驗出芬太尼和許多類似的藥物。" to "把试纸浸入溶于水的样品，可以验出芬太尼和许多类似的药物。"),
    "Fentanyl isn’t spread evenly through a powder or a pill. A clear result on one part says nothing about the rest: dissolve all of what you’ll take, or accept that the test can miss it." to
        ("芬太尼在粉末或藥丸裡分布並不均勻。一部分驗出陰性，不代表其餘沒有：把要用的全部溶解再驗，否則就要接受可能漏驗。" to "芬太尼在粉末或药丸里分布并不均匀。一部分验出阴性，不代表其余没有：把要用的全部溶解再验，否则就要接受可能漏验。"),
    "Drug-checking services" to ("藥物檢測服務" to "药物检测服务"),
    "A laboratory can say what is in a sample, and often how much. Some take samples in person and some by post. Results take from minutes to weeks." to
        ("實驗室能告訴您樣品裡有什麼，通常還有含量。有些現場收樣，有些接受郵寄。結果從幾分鐘到幾週不等。" to "实验室能告诉您样品里有什么，通常还有含量。有些现场收样，有些接受邮寄。结果从几分钟到几周不等。"),
    "United States, by post" to ("美國，郵寄" to "美国，邮寄"),
    "Spain, by post" to ("西班牙，郵寄" to "西班牙，邮寄"),
    "Wales, by post within the UK" to ("威爾斯，英國境內郵寄" to "威尔士，英国境内邮寄"),
    "United Kingdom, in person" to ("英國，現場" to "英国，现场"),
    "Zürich, in person" to ("蘇黎世，現場" to "苏黎世，现场"),
    "Vienna, in person" to ("維也納，現場" to "维也纳，现场"),
    "The Netherlands, in person" to ("荷蘭，現場" to "荷兰，现场"),
    "Vancouver, in person and by post within Canada" to ("溫哥華，現場及加拿大境內郵寄" to "温哥华，现场及加拿大境内邮寄"),
    "What the dose words mean" to ("劑量用語的意思" to "剂量用语的意思"),
    "Threshold, light, common, strong and heavy" to ("閾值、輕度、中度、強烈、重度" to "阈值、轻度、中度、强烈、重度"),
    "The least that can be felt at all." to ("剛好能感覺到的最小量。" to "刚好能感觉到的最小量。"),
    "The effects are there but easy to ignore." to ("有效果，但很容易忽略。" to "有效果，但很容易忽略。"),
    "What most people take for the full effect." to ("多數人為了完整效果所用的量。" to "多数人为了完整效果所用的量。"),
    "More than most people take. The effects can be hard to handle." to
        ("比多數人用的多。效果可能難以應付。" to "比多数人用的多。效果可能难以应付。"),
    "The top of what the sources describe. Side effects and risks climb steeply." to
        ("資料來源所描述的上緣。副作用和風險急遽上升。" to "资料来源所描述的上限。副作用和风险急剧上升。"),
    "Added by this journal at twice where Heavy begins: past what the sources describe at all." to
        ("由本日誌加上，定在重度起點的兩倍：已超出資料來源描述的範圍。" to "由本日志加上，定在重度起点的两倍：已超出资料来源描述的范围。"),
    "What moves them" to ("什麼會改變它們" to "什么会改变它们"),
    "The ranges are for an adult with no tolerance, taking the pure substance by one route." to
        ("這些範圍針對的是沒有耐受性的成人，以單一途徑使用純品。" to "这些范围针对的是没有耐受性的成人，以单一途径使用纯品。"),
    "Your body weight, your medicines, your tolerance and whatever else you took all shift them. With anything new, start at the low end of Light." to
        ("體重、正在用的藥物、耐受性和同時用的其他東西都會讓範圍移動。任何沒用過的東西，都從輕度的下緣開始。" to "体重、正在用的药物、耐受性和同时用的其他东西都会让范围移动。任何没用过的东西，都从轻度的下限开始。"),
    "The same amount is a different dose by a different route. Read the scale for the route you’re using." to
        ("同樣的量，途徑不同就是不同的劑量。請看您所用途徑的刻度。" to "同样的量，途径不同就是不同的剂量。请看您所用途径的刻度。"),
    "Measuring" to ("量測" to "称量"),
    "An amount in milligrams can’t be judged by eye. It takes a scale that reads to 0.001 g." to
        ("毫克級的量無法用眼睛判斷，需要精度到 0.001 g 的秤。" to "毫克级的量无法用眼睛判断，需要精度到 0.001 g 的秤。"),
    "Below about 20 mg even that scale is too coarse. Dissolve a weighed amount in a measured volume and take it by the millilitre instead." to
        ("低於約 20 mg 時，連這種秤也不夠精細。把秤好的量溶在量好的液體裡，改以毫升取用。" to "低于约 20 mg 时，连这种秤也不够精细。把称好的量溶在量好的液体里，改以毫升取用。"),
    "Routes" to ("給藥途徑" to "给药途径"),
    "How the way it’s taken changes the dose" to ("使用方式如何改變劑量" to "使用方式如何改变剂量"),
    "Swallowed. The slowest to start and the longest to last, and food delays it further. Taking more because nothing has happened yet is the usual mistake." to
        ("吞服。起效最慢、持續最久，進食會再延後。因為還沒感覺就追加，是最常見的錯誤。" to "吞服。起效最慢、持续最久，进食会再延后。因为还没感觉就追加，是最常见的错误。"),
    "Sublingual and buccal" to ("舌下與頰內" to "舌下与颊内"),
    "Held under the tongue or against the cheek, and absorbed through the lining of the mouth without passing the stomach." to
        ("含在舌下或貼著臉頰內側，經口腔黏膜吸收，不經過胃。" to "含在舌下或贴着脸颊内侧，经口腔黏膜吸收，不经过胃。"),
    "Sniffed. It starts within minutes, ends sooner, and is hard on the nose." to
        ("從鼻子吸入。幾分鐘內起效，結束得較快，對鼻子傷害大。" to "从鼻子吸入。几分钟内起效，结束得较快，对鼻子伤害大。"),
    "Smoked and vaporized" to ("抽吸與霧化" to "抽吸与雾化"),
    "It reaches the brain in seconds and fades fast, which invites taking more." to
        ("幾秒內到達大腦，消退也快，容易讓人一再追加。" to "几秒内到达大脑，消退也快，容易让人一再追加。"),
    "Fast and strong: often stronger than swallowing the same amount." to
        ("又快又強：往往比吞服同樣的量更強。" to "又快又强：往往比吞服同样的量更强。"),
    "Injected" to ("注射" to "注射"),
    "Into a vein, a muscle or under the skin. The fastest and the least forgiving, because the whole dose arrives at once. New sterile equipment every time, never shared." to
        ("注入靜脈、肌肉或皮下。最快，也最沒有犯錯的餘地，因為整個劑量一次到位。每次都用全新的無菌器具，絕不共用。" to "注入静脉、肌肉或皮下。最快，也最没有犯错的余地，因为整个剂量一次到位。每次都用全新的无菌器具，绝不共用。"),
    "Through the skin, slowly, over hours." to ("經皮膚緩慢吸收，持續數小時。" to "经皮肤缓慢吸收，持续数小时。"),
    "Mind, place, and when it turns hard" to ("心境、環境，以及難熬時怎麼辦" to "心境、环境，以及难熬时怎么办"),
    "Before" to ("之前" to "之前"),
    "During" to ("期間" to "期间"),
    "How you feel going in and where you are shape the whole experience. A calm mind and a place you know matter more than the dose." to
        ("開始時的心情和所在的地方，會決定整段體驗。平靜的心和熟悉的環境，比劑量更重要。" to "开始时的心情和所在的地方，会决定整段体验。平静的心和熟悉的环境，比剂量更重要。"),
    "Have someone sober with you whom you trust, above all the first time or at a higher dose." to
        ("請一位您信任、保持清醒的人陪著，第一次或劑量較高時尤其如此。" to "请一位您信任、保持清醒的人陪着，第一次或剂量较高时尤其如此。"),
    "Clear the day, and the next one. Many last eight hours or more, and sleep comes late." to
        ("把當天和隔天都空出來。許多迷幻劑會持續八小時以上，而且很晚才睡得著。" to "把当天和第二天都空出来。许多迷幻剂会持续八小时以上，而且很晚才睡得着。"),
    "A psychedelic can set off psychosis or mania in someone prone to them. A family history of either is a reason not to." to
        ("迷幻劑可能在有相關傾向的人身上誘發精神病或躁症。家族中有這類病史，就是不用的理由。" to "迷幻剂可能在有相关倾向的人身上诱发精神病或躁狂。家族中有这类病史，就是不用的理由。"),
    "Lithium with a psychedelic has caused seizures. Check everything you take in the mix checker first." to
        ("鋰鹽與迷幻劑併用曾引起癲癇發作。請先用混用檢查查過您在用的所有東西。" to "锂盐与迷幻剂合用曾引起癫痫发作。请先用混用检查查过您在用的所有东西。"),
    "Don’t take more because it hasn’t started. Some take two hours to come up." to
        ("不要因為還沒起效就追加。有些要兩小時才會上來。" to "不要因为还没起效就追加。有些要两小时才会上来。"),
    "If it turns frightening, change something small: the room, the music, the light. Breathe slowly. It ends when the drug does." to
        ("如果變得可怕，就改變一件小事：換個房間、換音樂、調燈光。慢慢呼吸。藥效過了，它就會結束。" to "如果变得可怕，就改变一件小事：换个房间、换音乐、调灯光。慢慢呼吸。药效过了，它就会结束。"),
    "Don’t drive, swim or climb, and stay away from roads, water and heights." to
        ("不要開車、游泳或攀爬，遠離馬路、水邊和高處。" to "不要开车、游泳或攀爬，远离马路、水边和高处。"),
    "Heat, water, the heart and the days after" to ("體溫、水分、心臟與之後幾天" to "体温、水分、心脏与之后几天"),
    "Overheating is what kills. Take breaks from dancing, find cooler air, and loosen what you’re wearing." to
        ("致命的是體溫過高。跳舞要休息，找涼快的地方，把衣服鬆開。" to "致命的是体温过高。跳舞要休息，找凉快的地方，把衣服松开。"),
    "Sip water: about half a litre an hour while dancing, less while resting. Too much water is dangerous as well." to
        ("小口喝水：跳舞時每小時約半公升，休息時少一些。喝太多水同樣危險。" to "小口喝水：跳舞时每小时约半升，休息时少一些。喝太多水同样危险。"),
    "Each further dose adds more strain than effect. Decide how much before you start, and leave the rest at home." to
        ("每多用一次，增加的負擔都比效果多。開始前先決定用多少，其餘的留在家裡。" to "每多用一次，增加的负担都比效果多。开始前先决定用多少，其余的留在家里。"),
    "Two stimulants together push heart rate and blood pressure up further than either alone. Chest pain, a pounding headache or a racing heart at rest means stop, and get help." to
        ("兩種興奮劑併用，心跳和血壓會比單用任何一種升得更高。胸痛、劇烈頭痛或靜止時心跳飛快，就該停下並求助。" to "两种兴奋剂合用，心率和血压会比单用任何一种升得更高。胸痛、剧烈头痛或静止时心跳飞快，就该停下并求助。"),
    "Eat and sleep beforehand, since you won’t want to during. The low that follows is the drug leaving, and taking more only postpones it." to
        ("事前先吃飽睡好，因為過程中您不會想吃想睡。之後的低落是藥效退去，再用只是把它往後延。" to "事前先吃饱睡好，因为过程中您不会想吃想睡。之后的低落是药效退去，再用只是把它往后推。"),
    "Leave days between sessions. Used daily, stimulants bring sleeplessness, anxiety and paranoia quickly." to
        ("每次之間要隔幾天。天天使用，興奮劑很快會帶來失眠、焦慮和妄想。" to "每次之间要隔几天。天天使用，兴奋剂很快会带来失眠、焦虑和妄想。"),
    "Sniffing" to ("鼻吸" to "鼻吸"),
    "Kinder to your nose, and nothing shared" to ("對鼻子好一點，什麼都不共用" to "对鼻子好一点，什么都不共用"),
    "Chop it as fine as you can. Crystals cut the lining of the nose." to
        ("盡量切細。結晶會割傷鼻黏膜。" to "尽量切细。结晶会割伤鼻黏膜。"),
    "Use your own straw and never share it: traces of blood pass hepatitis C from one nose to the next. A rolled banknote has been through many hands." to
        ("用自己的吸管，絕不共用：微量的血就能把 C 型肝炎從一個鼻子傳到另一個。捲起來的鈔票經過太多人的手。" to "用自己的吸管，绝不共用：微量的血就能把丙型肝炎从一个鼻子传到另一个。卷起来的钞票经过太多人的手。"),
    "Start with a small line and wait. By this route it comes on in minutes, and a second line can’t be taken back." to
        ("先用一小條，然後等。這個途徑幾分鐘內就起效，而第二條吸了就收不回來。" to "先用一小条，然后等。这个途径几分钟内就起效，而第二条吸了就收不回来。"),
    "Alternate nostrils, and rinse with salt water afterwards." to ("兩邊鼻孔輪流用，之後用鹽水沖洗。" to "两边鼻孔轮流用，之后用盐水冲洗。"),
    "Give your nose days off. Nosebleeds, sores or a blocked nose that doesn’t clear are signs to stop." to
        ("讓鼻子休息幾天。流鼻血、潰瘍或一直不通的鼻塞，都是該停的訊號。" to "让鼻子休息几天。流鼻血、溃疡或一直不通的鼻塞，都是该停的信号。"),
    // What's taken without being logged, and warned about all the same.
    "Combination alerts" to ("混用提醒" to "混用提醒"),
    "What you take without logging it, such as a drink, coffee or a kind of medicine, is checked against every dose all the same." to
        ("您不記錄就會用的東西，例如酒、咖啡或某一類藥物，仍會和每次用藥一起檢查。" to "您不记录就会用的东西，例如酒、咖啡或某一类药物，仍会和每次用药一起检查。"),
    "Turn on what you take without logging it: a drink, coffee, the pill. The dose form, substance pages and the mix checker then warn about it as if it were logged." to
        ("把您不記錄就會用的東西打開：酒、咖啡、避孕藥。之後記錄用藥、物質頁面和混用檢查都會把它當作已記錄來提醒。" to "把您不记录就会用的东西打开：酒、咖啡、避孕药。之后记录用药、物质页面和混用检查都会把它当作已记录来提醒。"),
    "Everyday things" to ("日常會用的" to "日常会用的"),
    "Medicines, by kind" to ("藥物，依類別" to "药物，按类别"),
    "Already one of your daily medicines" to ("已在您的每日用藥裡" to "已在您的每日用药里"),
    "A kind is checked by what the sources say of the whole kind. A medicine you can name is checked more exactly under Daily medicines." to
        ("類別是依資料來源對整類藥物的說法來檢查。叫得出名字的藥，放在「每日用藥」裡會檢查得更準確。" to "类别是按资料来源对整类药物的说法来检查。叫得出名字的药，放在“每日用药”里会检查得更准确。"),
    "{0} with {1}, which you take without logging. {2}" to ("與您不記錄也會用的 {1} 併用：{0}。{2}" to "与您不记录也会用的 {1} 并用：{0}。{2}"),
    "Taken without logging" to ("不記錄也會用" to "不记录也会用"),
    "Taken every day, or without logging" to ("每天用，或不記錄也會用" to "每天用，或不记录也会用"),
)

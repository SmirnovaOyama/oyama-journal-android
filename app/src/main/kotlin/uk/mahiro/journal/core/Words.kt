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

    fun word(text: String, sense: String? = null): String = translated(text, sense) ?: text

    /** A line's Chinese, or null where there is none and it stays in English. */
    internal fun translated(text: String, sense: String? = null): String? {
        val d = dict
        if (lang == Lang.En || d == null) return null
        return sense?.let { d["$text|$it"] } ?: d[text]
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
    // Outside the app: the session in a notification, and the home screen's widgets.
    "Session in a notification" to ("在通知中顯示場次" to "在通知中显示场次"),
    "While a session is going on, a notification shows where each substance is and counts down to when it ends, with a way to log a dose and what to do in an emergency. On Android 16 it stays at the top of the status bar. With the lock on, it doesn’t say what was taken." to
        ("場次進行中時，通知會顯示每種物質所處的階段，並倒數到結束，還可以直接記錄用藥或查看緊急情況的處理方式。在 Android 16 上，它會固定在狀態列頂端。開啟鎖定後，通知不會顯示用了什麼。" to
            "场次进行中时，通知会显示每种物质所处的阶段，并倒数到结束，还可以直接记录用药或查看紧急情况的处理方式。在 Android 16 上，它会固定在状态栏顶端。开启锁定后，通知不会显示用了什么。"),
    "Emergency" to ("緊急情況" to "紧急情况"),
    "ends {0}" to ("{0} 結束" to "{0} 结束"),
    "{0} {1}, ends {2}" to ("{0} {1}，{2} 結束" to "{0} {1}，{2} 结束"),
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
    // The intro's disclaimer, said of an app rather than a site.
    "This app is harm-reduction and educational information only, not medical advice and not legal advice" to
        ("本應用程式僅提供減害與教育資訊，不構成醫療建議，也不構成法律意見" to "本应用仅提供减害与教育信息，不构成医疗建议，也不构成法律意见"),
    "Nothing in this app encourages, promotes or helps anyone to get or use an illegal drug, and it is not a reason to take anything" to
        ("本應用程式的內容不鼓勵、不宣揚也不協助任何人取得或使用非法藥物，也不是使用任何物質的理由" to "本应用的内容不鼓励、不宣扬也不协助任何人获取或使用非法药物，也不是使用任何物质的理由"),
    "Many of the substances in this app are controlled by law, including in mainland China, Hong Kong and Taiwan, and you are responsible for following the law where you are" to
        ("本應用程式提及的許多物質受法律管制，包括在中國大陸、香港及台灣地區，遵守所在地的法律是您自己的責任" to "本应用提及的许多物质受法律管制，包括在中国大陆、香港及台湾地区，遵守所在地的法律是您自己的责任"),
    "Your journal is your own record: it stays on this device, and what you log is your own responsibility" to
        ("日誌是您自己的紀錄，只保存在這台裝置上；記錄的內容由您自行負責" to "日志是您自己的记录，只保存在这台设备上；记录的内容由您自行负责"),
    // And the one in Settings.
    "This app collects public harm-reduction information about psychoactive substances: doses, durations and risky combinations. It’s information, not medical advice, and not a reason to take anything." to
        ("本應用程式彙整精神活性物質的公開減害資訊：劑量、持續時間和有風險的組合。這些是資訊，不是醫療建議，也不是使用任何東西的理由。" to "本应用汇整精神活性物质的公开减害资讯：剂量、持续时间和有风险的组合。这些是资讯，不是医疗建议，也不是使用任何东西的理由。"),
    "Most of the substances in this app are controlled by law in mainland China, Hong Kong and Taiwan, including many that are legal or sold openly elsewhere. Under the Narcotics Control Law of the People’s Republic of China, Hong Kong’s Dangerous Drugs Ordinance (Cap. 134) and Taiwan’s Narcotics Hazard Prevention Act, making, selling, carrying or using them can lead to detention, compulsory drug treatment, prison or heavier penalties." to
        ("本應用程式提及的物質大多在中國大陸、香港、台灣地區受法律管制，其中包括許多在其他地方合法或公開販售的物質。依據《中華人民共和國禁毒法》、香港《危險藥物條例》（第 134 章）及台灣《毒品危害防制條例》，製造、販賣、持有或施用這些物質，可能被處以拘留、強制戒毒、徒刑或更重的刑罰。" to
            "本应用提及的物质大多在中国大陆、香港、台湾地区受法律管制，其中包括许多在其他地方合法或公开贩售的物质。依据《中华人民共和国禁毒法》、香港《危险药物条例》（第 134 章）及台湾《毒品危害防制条例》，制造、贩卖、持有或施用这些物质，可能被处以拘留、强制戒毒、徒刑或更重的刑罚。"),
    "This app is for harm reduction only. Nothing in it encourages, teaches or helps anyone to get or use a controlled substance, and it is not legal advice. Follow the law where you are." to
        ("本應用程式僅供減害用途，不鼓勵、不教導也不協助任何人取得或使用受管制物質，亦不構成法律意見。請遵守您所在地的法律。" to "本应用仅供减害用途，不鼓励、不教导也不协助任何人取得或使用受管制物质，亦不构成法律意见。请遵守您所在地的法律。"),
    "This file isn’t a journal exported from Oyama Journal." to ("此檔案不是從 Oyama Journal 匯出的日誌。" to "此文件不是从 Oyama Journal 导出的日志。"),
    "kg" to ("公斤" to "公斤"),
    "lb" to ("磅" to "磅"),
    // Moving here from the website, now that there is no account in the app.
    "Migrate from Oyama Journal Web" to ("從 Oyama Journal 網頁版遷移" to "从 Oyama Journal 网页版迁移"),
    "On https://journal.mahiro.uk in the browser that holds your journal, Settings has “Export the journal”." to
        ("在保存著日誌的瀏覽器裡，https://journal.mahiro.uk 的「設定」中有「匯出日誌」。" to "在保存着日志的浏览器里，https://journal.mahiro.uk 的“设置”中有“导出日志”。"),
    "It saves one file, oyama-journal.json, with your doses, weighings, blood levels, medicines, limits and products." to
        ("它會存下一個檔案 oyama-journal.json，裡面有用藥紀錄、體重、血藥濃度、藥物、上限和產品。" to "它会保存一个文件 oyama-journal.json，里面有用药记录、体重、血药浓度、药物、上限和产品。"),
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
    "A unit of your own" to ("自訂單位" to "自定义单位"),
    "It isn’t pure" to ("不是純品" to "不是纯品"),
    "Purity" to ("純度" to "纯度"),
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
    "Under the curves" to ("曲線下方" to "曲线下方"),
    "Four seasons" to ("四季" to "四季"),
    "Plain shading" to ("平塗" to "平涂"),
    "Colourful" to ("彩色" to "彩色"),
    "Each season in its own colour: spring green, blossom pink, summer gold, autumn red." to
        ("每個季節用自己的顏色：春綠、櫻粉、夏金、秋紅。" to "每个季节用自己的颜色：春绿、樱粉、夏金、秋红。"),
    "Four seasons: A Borrowed Spring has a session as a small year, the wind rising, the blossom opening, the cicadas singing, the leaves coming down. Under each curve, each stage is drawn in lines of its own." to
        ("四季：〈借一陣春風〉把一次用藥比作一個小小的年：風起、花開、蟬鳴、葉落。曲線下方的每個階段，各用自己的線條畫出。" to "四季：《借一阵春风》把一次用药比作一个小小的年：风起、花开、蝉鸣、叶落。曲线下方的每个阶段，各用自己的线条画出。"),
    "Colour {0}" to ("顏色 {0}" to "颜色 {0}"),
    "A substance gets a colour the first time you log it." to ("第一次記錄某種物質時，它會得到一個顏色。" to "第一次记录某种物质时，它会得到一个颜色。"),
    "Each substance keeps one colour on every chart. They’re handed out in order; change any of them here." to
        ("每種物質在所有圖表上都用同一個顏色。顏色依序分配，可以在這裡更改。" to "每种物质在所有图表上都用同一个颜色。颜色按顺序分配，可以在这里更改。"),
    "Safer use" to ("更安全地使用" to "更安全地使用"),
    "Drug-checking services" to ("藥物檢測服務" to "药物检测服务"),
    "Routes" to ("給藥途徑" to "给药途径"),
    "Tell them what to do if things go wrong, and show them where this app’s emergency page is" to
        ("事先告知對方緊急情況的處理方法，以及本應用程式緊急情況頁面的位置" to "事先告知对方紧急情况的处理方法，以及本应用紧急情况页面的位置"),
    "This device didn’t say where it is. You can allow location for this app in the system settings." to
        ("這部裝置沒有回報所在位置。您可以在系統設定中允許此應用程式取得位置。" to "这台设备没有报告所在位置。您可以在系统设置中允许此应用获取位置。"),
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

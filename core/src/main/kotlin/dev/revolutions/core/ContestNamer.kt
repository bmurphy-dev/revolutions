package dev.revolutions.core

import java.text.Normalizer

/**
 * Reads a contest freestyle's title: which contest and year, which division and round, the
 * place and the player (#68). Contest videos come from any channel, so it goes by the title
 * alone. Titles come in a few shapes:
 *
 *   "Ben Boulos - 1A Final - 32nd Place - VA States 2019 - YoYo Contest Central"
 *   "#WYYC2026 1A Final 22nd Place  - Yunfan YANG - World YoYo Contest 2026"
 *   "Spirit Yo-yo Contest 2025 - Pro Division 10th - Dale Tubat"
 *   "2014JN Final 5A 02 Takeshi Matsuura" (yoyovideoarchive: 02 is the running order)
 *   "YYMCR15 Prelim 1A ELITE Tony Sec 15th"
 *
 * Each title is split at its dashes and bars, then read word by word: the contest is the code
 * glued to a year ("2014JN", "WYYC2026") or the words beside a year ("VA States 2019"), places
 * end in st/nd/rd/th, divisions and rounds are known words, and the player is the run of
 * capitalised words left over. A title only counts if it names a contest and also a division,
 * round or place, so a vlog that mentions Nationals isn't a freestyle.
 */
object ContestNamer {
    data class ContestEntry(
        /** Normalised: "World YoYo Contest", "US Nationals"; unknown codes as written ("VA States"). */
        val contest: String,
        val year: Int?,
        /** Play style first, then the rest: "1A", "1A Sport Ages 10-12", "Over40 Open", "Amateur". */
        val division: String?,
        /** "Final", "Semifinal", "Prelim" or "Wildcard". */
        val round: String?,
        /** Only when the title says it is a place ("13th"); the archive's running order isn't. */
        val place: Int?,
        /** As written, with SHOUTED surnames in title case: "Yunfan YANG" -> "Yunfan Yang". */
        val player: String?,
    ) {
        /** The division's play style, for grouping: "1A".."5A", "0A" or "X". */
        val style: String? get() = division?.substringBefore(' ')?.takeIf { styleToken.matches(it) || it == "X" }

        /** One contest in one year, for grouping. */
        val key: String get() = "${contest.lowercase()}|${year ?: ""}"
    }

    /** Bump whenever the rules change, so the server reads stored titles again. */
    const val VERSION = 1

    /** The same player however a title spelled them: case, accents and spacing ignored. */
    fun playerKey(name: String): String =
        Normalizer.normalize(name, Normalizer.Form.NFD).replace(marks, "").lowercase()
            .replace(Regex("""[^\p{L}\p{N}]+"""), " ").trim()

    fun parse(title: String): ContestEntry? {
        // Composed accents, so "Tomáš" is one word of letters; plain spaces ("8th\u00a0Place").
        var t = Normalizer.normalize(title, Normalizer.Form.NFC).replace(emoji, " ").replace(unicodeSpace, " ")
        for ((re, to) in rewrites) t = t.replace(re, to)
        if (excluded.containsMatchIn(t)) return null

        val segments = t.split(separators).map { it.trim() }.filter { it.isNotEmpty() }
        val contests = mutableListOf<Contest>()
        val divisions = mutableListOf<String>()
        var round: String? = null
        var place: Int? = null
        var numbered = false
        var looseYear: Int? = null
        val nameRuns = mutableListOf<NameRun>()

        for (segment in segments) {
            val tokens = segment.split(spaces).map { it.trim(',', '(', ')', '[', ']', ':') }.filter { it.isNotEmpty() }
            val types = tokens.map(::typeOf).toMutableList()
            // "13th Place": the place's word.
            for (i in 1 until tokens.size) if (types[i - 1] == T.PLACE && tokens[i].equals("place", true)) types[i] = T.NOISE
            // "Group C", "BLOCK 7", "Day2": which group, not the division or player.
            for (i in 0 until tokens.size - 1) if (types[i] == T.NOISE && groupWord.matches(tokens[i])) types[i + 1] = T.NOISE

            val used = BooleanArray(tokens.size)
            // The contest: a code glued to a year, or the words beside a year.
            for (i in tokens.indices) {
                if (used[i]) continue
                when (types[i]) {
                    T.YEARCODE -> {
                        val (year, code) = splitYearCode(tokens[i])!!
                        used[i] = true
                        val words = mutableListOf<String>()
                        // "2025EZONE12": the twelfth EZONE; the year already says which.
                        if (code.isNotEmpty()) words += code.replace(numberedCode, "$1")
                        // "2024GOAT Niigata Final 01 Kentaro Muto": words up to the first marker
                        // name the contest, when a player follows later.
                        var j = i + 1
                        while (j < tokens.size && (types[j] == T.NAME || types[j] == T.OTHER) &&
                            (code.isEmpty() && words.isEmpty() || laterNameAfterMarker(types, j))
                        ) { words += tokens[j]; used[j] = true; j++ }
                        if (words.isNotEmpty()) contests += Contest(words.joinToString(" "), year, spelled = false)
                    }
                    T.YEAR -> {
                        val year = tokens[i].toInt()
                        var a = i
                        while (a > 0 && !used[a - 1] && types[a - 1] in wordish) a--
                        // "Youngest 2a player world yoyo contest 2025": a contest's name starts with a capital.
                        while (a < i && tokens[a].first().isLowerCase()) a++
                        var words = if (a < i) (a until i).toList() else {
                            var b = i + 1
                            while (b < tokens.size && types[b] in wordish) b++
                            (i + 1 until b).toList()
                        }
                        // "10 Adam Lord WORLD YOYO CONTEST 2019": a known contest's name ends the run.
                        words.indices.firstOrNull { k -> words.size - k >= 2 && isKnown(words.drop(k).joinToString(" ") { tokens[it] }) }?.let { words = words.drop(it) }
                        if (words.isEmpty() || words.any { month.matches(tokens[it]) && tokens[it].any(Char::isLowerCase) }) {
                            if (words.isEmpty()) looseYear = looseYear ?: year
                            continue
                        }
                        words.forEach { used[it] = true }; used[i] = true
                        contests += Contest(words.joinToString(" ") { tokens[it] }, year, spelled = true)
                    }
                    else -> {}
                }
            }
            // A segment that is only a contest's name: "Czech Yoyo Cup KRALUPY", "5th Czech Yoyo Nationals".
            val rest = tokens.indices.filter { !used[it] && types[it] in wordish }
            if (rest.isNotEmpty() && rest.any { contestWord.matches(tokens[it]) }) {
                val run = rest.dropWhile { !contestRunStart(tokens, types, it) }
                if (run.isNotEmpty() && run.zipWithNext().all { (x, y) -> y == x + 1 }) {
                    run.forEach { used[it] = true }
                    contests += Contest(run.joinToString(" ") { tokens[it] }, null, spelled = true)
                }
            }

            var run = mutableListOf<String>()
            fun endRun() {
                if (run.isNotEmpty()) nameRuns += NameRun(run.joinToString(" "), whole = run.size == tokens.size)
                run = mutableListOf()
            }
            for (i in tokens.indices) {
                if (used[i]) { endRun(); continue }
                val tok = tokens[i]
                when (types[i]) {
                    T.NAME -> { run += tok; continue }
                    T.PARTICLE -> if (run.isNotEmpty()) { run += tok; continue }
                    T.PLACE -> place = place ?: placeNumber.find(tok)!!.groupValues[1].toInt()
                    T.ROUND -> round = round ?: tok
                    T.STYLE -> divisions += tok.uppercase()
                    T.DIV -> divisions += divisionWord(tok)
                    T.NUM -> numbered = true
                    // EZONE's "SS", "CW": a short code just before the running order.
                    T.CODE -> if (types.getOrNull(i + 1) == T.NUM) divisions += tok else { run += tok; continue }
                    else -> {}
                }
                endRun()
            }
            endRun()
        }

        val contest = contests.maxByOrNull { (if (it.spelled) 2 else 0) + (if (it.year != null) 1 else 0) } ?: return null
        val year = contest.year ?: contests.firstNotNullOfOrNull { it.year } ?: looseYear
        // "X 4A Sport Ages 10-12": X division, play style, then the rest, ages last.
        val division = divisions.distinct().sortedBy { if (it == "X") 0 else if (styleToken.matches(it)) 1 else if (it.startsWith("Ages")) 3 else 2 }
            .joinToString(" ").replace('\u00a0', ' ').ifEmpty { null }
        // A place, a round or a play style; a lone "Elite" or "Open" might be a yo-yo or a sale.
        if (place == null && round == null && divisions.none { styleToken.matches(it) || it in clearDivisions || it.startsWith("Ages") } &&
            !(numbered && !contest.spelled)
        ) return null
        // A segment that is only a name wins (most titles give the player their own part);
        // otherwise the last run of names, as in "2014JN Final 5A 02 Takeshi Matsuura".
        val player = (nameRuns.firstOrNull { it.whole } ?: nameRuns.lastOrNull())?.text?.let(::cleanName)
            ?.takeIf { it.any(Char::isLetter) && !(it.length <= 2 && it.all(Char::isUpperCase)) }
        if (player == null && (division == null || round == null)) return null
        return ContestEntry(normalizeContest(contest.name), year, division, round, place, player)
    }

    private data class Contest(val name: String, val year: Int?, val spelled: Boolean)
    private data class NameRun(val text: String, val whole: Boolean)

    private enum class T { YEARCODE, YEAR, PLACE, ROUND, STYLE, DIV, NUM, NOISE, CODE, NAME, PARTICLE, OTHER }

    private val wordish = setOf(T.NAME, T.OTHER, T.CODE, T.PARTICLE)

    /** Is there a marker, then a name, after position [from]? Then the words at [from] belong to the contest. */
    private fun laterNameAfterMarker(types: List<T>, from: Int): Boolean {
        var k = from
        while (k < types.size && types[k] in wordish) k++
        return k < types.size && (k until types.size).any { types[it] == T.NAME }
    }

    private fun contestRunStart(tokens: List<String>, types: List<T>, i: Int) =
        types[i] in wordish && (types[i] != T.NAME || contestWord.matches(tokens[i]) || tokens.drop(i).any { contestWord.matches(it) })

    private fun typeOf(tok: String): T = when {
        splitYearCode(tok) != null -> T.YEARCODE
        year.matches(tok) -> T.YEAR
        placeNumber.matches(tok) -> T.PLACE
        tok in rounds -> T.ROUND
        styleToken.matches(tok) || tok == "X" -> T.STYLE
        tok.lowercase().trimEnd('.').removeSuffix("'s").removeSuffix("’s") in divisionWords || tok.startsWith("Ages\u00a0") -> T.DIV
        runningOrder.matches(tok) -> T.NUM
        tok.lowercase().trimEnd('.') in noiseWords || groupWord.matches(tok) || singleLetter.matches(tok) -> T.NOISE
        shortCode.matches(tok) -> T.CODE
        nameWord.matches(tok) -> T.NAME
        tok.lowercase() in particles -> T.PARTICLE
        else -> T.OTHER
    }

    /** "2014JN" -> (2014, "JN"); "202306" -> (2023, ""); "WYYC2026", "YYMCR15" -> (year, code). */
    private fun splitYearCode(tok: String): Pair<Int, String>? {
        yearFirst.matchEntire(tok)?.let { m ->
            val y = m.groupValues[1].toInt()
            if (y in 1980..2039 && (m.groupValues[2] + m.groupValues[3]).isNotEmpty()) return y to m.groupValues[3]
        }
        codeFirst.matchEntire(tok)?.let { m ->
            val code = m.groupValues[1]
            if (code.lowercase() in divisionWords || code.lowercase() in noiseWords || code.lowercase() == "over") return null
            val digits = m.groupValues[2]
            // "#top10" is a tag; "YYMCR15", "ZYPO19" are contests.
            if (digits.length == 2 && code.any(Char::isLowerCase)) return null
            val y = if (digits.length == 4) digits.toInt() else 2000 + digits.toInt()
            if (y in 1980..2039) return y to code
        }
        return null
    }

    private fun divisionWord(tok: String): String {
        val w = tok.lowercase().trimEnd('.').removeSuffix("'s").removeSuffix("’s")
        return divisionNames[w] ?: if (tok.startsWith("Ages\u00a0")) tok else w.replaceFirstChar(Char::uppercaseChar)
    }

    private fun cleanName(name: String): String {
        val words = name.split(' ')
        val shouting = words.all { it.none(Char::isLowerCase) }
        return words.joinToString(" ") { w ->
            if (w.length >= 3 && w.none(Char::isLowerCase) || shouting && w.length >= 2) titleCase(w) else w
        }
    }

    private fun titleCase(w: String) =
        w.lowercase().split('-').joinToString("-") { it.replaceFirstChar(Char::uppercaseChar) }

    private fun normalizeContest(name: String): String {
        var n = name.replace('\u00a0', ' ').trim().trim('-', '–', '—', ':').trim()
        aliases[aliasKey(n)]?.let { return it }
        // "2023 PNWR YoYo Contest" -> "PNWR", "Minnesota State Yo Yo Contest" -> "Minnesota State";
        // but "Spirit Yo-yo Contest" is that contest's name.
        val stripped = n.replace(Regex("""(?i)\s+yo[- ]?yo (contest|championships?|competition)$"""), "")
        if (stripped != n && (acronym.matches(stripped) || Regex("""(?i)\b(states?|regionals?|nationals?)$""").containsMatchIn(stripped))) n = stripped
        // "ONLINE WORLD YOYO CONTEST": shouted, not an acronym.
        if (n.contains(' ') && n.none(Char::isLowerCase) && n.count(Char::isLetter) > 8) n = n.split(' ').joinToString(" ", transform = ::titleCase)
        return n
    }

    private fun aliasKey(s: String) = s.lowercase().replace(Regex("""yo[- ]yo"""), "yoyo").replace(Regex("""\s+"""), " ").trim()
        .replace(Regex("""\b(regional|national|championship|state)s\b"""), "$1")
        .replace(Regex("""(.)\s+yoyo (contest|championship|competition)$"""), "$1")

    private fun isKnown(name: String) = aliasKey(name) in aliases

    /**
     * Abbreviations as each channel spells them out in its own titles; others stay as written.
     */
    private val aliases = mapOf(
        "wyyc" to "World YoYo Contest", "world" to "World YoYo Contest", "world yoyo contest" to "World YoYo Contest",
        "owyyc" to "Online World YoYo Contest", "online world yoyo contest" to "Online World YoYo Contest",
        "nationals" to "US Nationals", "us nationals" to "US Nationals", "national yoyo contest" to "US Nationals",
        "us national yoyo contest" to "US Nationals",
        "pnwr" to "Pacific Northwest Regional", "pacific northwest regional" to "Pacific Northwest Regional",
        "pacific northwest regionals" to "Pacific Northwest Regional",
        "mwr" to "Midwest Regional", "midwest regional" to "Midwest Regional", "midwest regionals" to "Midwest Regional",
        "ner" to "Northeast Regional", "northeast regional" to "Northeast Regional", "northeast regionals" to "Northeast Regional",
        "uyyc" to "United YoYo Contest", "united yoyo contest" to "United YoYo Contest",
        // From the National Yo-Yo League's own descriptions of each event.
        "mer" to "Mideast Regional", "mideast regional" to "Mideast Regional",
        "mar" to "Mid-Atlantic Regional", "mid-atlantic regional" to "Mid-Atlantic Regional",
        "rmr" to "Rocky Mountain Regional", "rocky mountain regional" to "Rocky Mountain Regional",
        "sec" to "Southeast Classic", "southeast classic" to "Southeast Classic",
        "ecm" to "East Coast Masters", "east coast masters" to "East Coast Masters",
        "bac" to "Bay Area Classic", "bay area classic" to "Bay Area Classic",
        "us nats" to "US Nationals", "il state" to "IL States",
        // yoyovideoarchive's codes, where other channels spell the same events out.
        "jn" to "Japan Nationals", "japan national" to "Japan Nationals",
        "ej" to "East Japan", "east japan" to "East Japan", "cj" to "Central Japan", "central japan" to "Central Japan",
        "ap" to "Asia Pacific", "asia pacific" to "Asia Pacific",
    ).mapKeys { aliasKey(it.key) }

    private val spaces = Regex("""\s+""")
    private val unicodeSpace = Regex("""\p{Zs}""")
    private val marks = Regex("""\p{Mn}+""")
    private val emoji = Regex("""[\x{1F000}-\x{1FFFF}\x{2600}-\x{27BF}\x{FE0F}\x{200D}]""")

    /** Not freestyles: ceremonies, compulsory tricks, broadcasts, highlight reels, battles. */
    private val excluded = Regex(
        """\b(awards?|ceremony|commendation|compulsory|highlights?|recap|vlogs?|judg(e|es|ing)|interviews?|""" +
            """broadcast|live ?streams?|streams?|opening|closing|sponsor|demo|results?|trailer|teaser|promo|""" +
            """announcements?|tutorials?|how to|battles?|vs\.?|review|unboxing|exhibition|x-ibition|showcase|""" +
            """stage event|saturday|sunday|friday|day \d|updates?|podcast|dogcast|ep(isode)?\.? ?\d+|reactions?|ranking|""" +
            """records?|customs?|draft|shipment|workshop|recording|giveaway|commentary|lineup|farewell|timelapse)\b""",
        RegexOption.IGNORE_CASE,
    )

    private val nbsp = "\u00a0"

    /** Spellings brought to one form before the title is read. */
    private val rewrites = listOf(
        Regex("""(?i)#yoyovideoarchiveshorts|#(?![A-Za-z]+\d{2,4}\b)[\p{L}_][\p{L}\p{N}_]*""") to " ",
        Regex("""\[([A-Za-z]+\d{2,4})]""") to "$1 - ",
        Regex("""(?i)\b(presented\s+)?(by\s+)?yo-?yo contest central\b""") to " ",
        Regex("""(?i)\bpresented( by)? cloud native( inc\.?)?""") to " ",
        // "Ryota Ogi C3yoyodesign Presents": the sponsor, after the player.
        Regex("""(?i)\s+(japan technology|yo-?yo store rewind|[\p{L}\p{N}-]+) presents\b""") to " ",
        Regex("""(?i)\bpresented( by)?\b[^-–—|]*""") to " ",
        Regex("""(?i)\b(spirit|trick) award winner\b|\balternative angle\b""") to " ",
        Regex("""(?i)\bsemi(?:[- ]?finals?)?\b""") to " Semifinal ",
        // "2019 Junior Nationals", "Slusny Junior Cup": an event of its own, not a division.
        Regex("""(?i)\b(junior)\s+(nationals?|cup)\b""") to "$1$nbsp$2",
        Regex("""(?i)\bquarter[- ]?finals?\b""") to " Quarterfinal ",
        Regex("""(?i)\bwild[- ]?card\b""") to " Wildcard ",
        Regex("""(?i)\b(prelim(inary|inaries|s)?|kvalifikace|qualif(ication|ier|iers|ying)s?)\b""") to " Prelim ",
        Regex("""(?i)\bfinals?\b""") to " Final ",
        Regex("""(?i)\bo(r)?ver[- ]?40\b""") to " Over40 ",
        Regex("""(?i)\bx[- ]division\b""") to " X ",
        Regex("""(?i)\b(?:ages?\s+)?(\d{1,2})\s*(?:-|to)\s*(\d{1,2})\b""") to " Ages$nbsp$1-$2 ",
        Regex("""(?i)\b(?:ages?\s+)?(\d{1,2})\s*&\s*(up|over|older)\b""") to " Ages$nbsp$1+ ",
        Regex("""(?i)\b(?:ages?\s+)?(\d{1,2})\s*&\s*(under|younger)\b""") to " Ages$nbsp$1${nbsp}&${nbsp}Under ",
        Regex("""\b(\d{1,3})\s+(st|nd|rd|th)\b""") to "$1$2",
    )

    private val separators = Regex("""\s+[-–—|]+\s*|\s*[-–—|]+\s+|\s*[|–—]\s*""")
    private val year = Regex("""(19[89]\d|20[0-3]\d)""")
    private val yearFirst = Regex("""(19[89]\d|20[0-3]\d)(0[1-9]|1[0-2])?(?:[0-3]\d)?([A-Za-z][A-Za-z0-9-]*)?""")
    private val codeFirst = Regex("""#?([A-Za-z][A-Za-z-]*[A-Za-z])(\d{4}|\d{2})""")
    private val placeNumber = Regex("""(\d{1,3})(?:st|nd|rd|th)\.?""", RegexOption.IGNORE_CASE)
    private val styleToken = Regex("""[0-5][Aa]""")
    private val runningOrder = Regex("""#?[A-Z]?\d{1,3}|XX""")
    private val groupWord = Regex("""(?i)group|block\d*|section\d*|round\d*|day\d*|heat""")
    private val numberedCode = Regex("""^(\p{Lu}{4,})\d+$""")
    private val singleLetter = Regex("""[A-HJ-WYZ]""")
    private val shortCode = Regex("""\p{Lu}{2,3}""")
    private val nameWord = Regex("""\p{Lu}[\p{L}\p{M}'’.\u00a0-]*""")
    private val acronym = Regex("""\p{Lu}{2,6}""")
    private val contestWord = Regex("""(?i)contest|cup|nationals?|regionals?|states|championships?|classic|open|jam|games""")
    private val month = Regex("""(?i)(jan|feb|mar|apr|may|jun|jul|aug|sep|sept|oct|nov|dec)[a-z]*\.?""")
    private val particles = setOf("de", "da", "del", "van", "von", "der", "le", "la", "di", "dos", "bin", "san")
    private val rounds = setOf("Final", "Semifinal", "Quarterfinal", "Prelim", "Wildcard")
    private val noiseWords = setOf("division", "div", "divize", "place", "freestyle", "dsq", "group", "block", "section", "and", "the", "of")

    /** Words that name a division, and how they're written once read. */
    private val divisionNames = mapOf(
        "sports" to "Sport", "ap" to "AP", "over40" to "Over40", "women" to "Women", "ladies" to "Women",
        "doublehanded" to "Doublehanded", "pokro" to "Advanced", "pokrocili" to "Advanced", "pokročilí" to "Advanced",
        "stredne" to "Intermediate", "středně" to "Intermediate", "zacatecnici" to "Beginner", "začátečníci" to "Beginner",
    )
    /** Division words that don't also name yo-yos or sales ("Elite", "Open", "Pro"). */
    private val clearDivisions = setOf("Women", "Over40", "Junior", "Novice", "Amateur", "Sport", "Futures", "Youth", "Duos")
    private val divisionWords = divisionNames.keys + setOf(
        "sport", "open", "novice", "amateur", "pro", "elite", "junior", "juniors", "youth", "advanced", "beginner",
        "beginners", "intermediate", "expert", "master", "masters", "futures", "international", "adult", "adults",
        "diabolo", "duos", "ap", "royal", "ladder", "kids", "senior", "seniors", "trick", "artistic",
    )
}

package dev.revolutions.data

import dev.revolutions.core.ContestNamer
import dev.revolutions.core.ContestNamer.ContestEntry
import java.util.concurrent.ConcurrentHashMap

/** One contest freestyle (#68): a library video and what its title says about the contest. */
data class Freestyle(val vc: VideoWithChannel, val entry: ContestEntry) {
    val video get() = vc.video
    /** The row's title: the player, or the video's title for a group entry with no player. */
    val title get() = entry.player ?: vc.video.title
}

/** One round of one division at one contest, its freestyles in place order. */
data class ContestRound(val round: String?, val freestyles: List<Freestyle>) {
    val label get() = round ?: "Other"
}

/** One division at one contest (contest page row; the contest-division page). */
data class ContestDivision(
    val contest: ContestGroup,
    val key: String,
    val label: String,
    val rounds: List<ContestRound>,
) {
    val freestyles get() = rounds.flatMap { it.freestyles }
    val size get() = rounds.sumOf { it.freestyles.size }
    /** "Final, Prelim": the rounds it has, unknown ones left out. */
    val roundNames get() = rounds.mapNotNull { it.round }.joinToString(", ")
}

/** One contest in one year: "World YoYo Contest 2025". */
class ContestGroup(
    val key: String,
    val contest: String,
    val year: Int?,
    val freestyles: List<Freestyle>,
) {
    val name = if (year == null) contest else "$contest $year"
    val yearLabel get() = year?.toString() ?: ContestIndex.YEAR_UNKNOWN

    /** Its divisions in style order, each with its rounds in round order. */
    val divisions: List<ContestDivision> by lazy {
        freestyles.groupBy { ContestIndex.divisionKey(it.entry.division) }.map { (k, fs) ->
            val rounds = fs.groupBy { it.entry.round }
                .map { (r, list) -> ContestRound(r, list.sortedWith(ContestIndex.byPlace)) }
                .sortedBy { ContestIndex.roundOrder(it.round) }
            ContestDivision(this, k, ContestIndex.divisionLabel(fs.map { it.entry.division }), rounds)
        }.sortedWith(ContestIndex.divisionOrder<ContestDivision> { it.key to it.label })
    }

    fun division(key: String) = divisions.firstOrNull { it.key == key }

    val thumbnailUrl get() = freestyles.minWithOrNull(
        compareBy<Freestyle> { ContestIndex.roundOrder(it.entry.round) }.thenBy { it.entry.place ?: Int.MAX_VALUE },
    )?.video?.thumbnailUrl

    val videoCount get() = freestyles.size
}

/** One division across contests (Divisions view): "1A Sport Ages 10-12". */
class DivisionGroup(val key: String, val label: String, val group: String, val contests: List<ContestDivision>) {
    val videoCount = contests.sumOf { it.size }
    val thumbnailUrl get() = contests.firstOrNull()?.freestyles?.firstOrNull()?.video?.thumbnailUrl
}

/** One player across contests and spellings (Players view). */
class PlayerGroup(val key: String, val name: String, val freestyles: List<Freestyle>) {
    val years = freestyles.mapNotNull { it.entry.year }
    /** "2015–2025", "2019", or null. */
    val yearRange get() = if (years.isEmpty()) null else years.min().let { lo -> years.max().let { hi -> if (lo == hi) "$lo" else "$lo–$hi" } }
    /** Section letter: "A".."Z", or "#" for anything else. */
    val letter get() = key.firstOrNull()?.uppercaseChar()?.takeIf { it in 'A'..'Z' }?.toString() ?: "#"
    val thumbnailUrl get() = freestyles.firstOrNull()?.video?.thumbnailUrl
}

/**
 * Contest freestyles grouped three ways, all from titles ([ContestNamer]), like [TrickIndex]:
 * by contest and year (newest first), by division (in style order) and by player (A–Z).
 */
class ContestIndex(val contests: List<ContestGroup>) {
    private val contestByKey = contests.associateBy { it.key }

    val divisions: List<DivisionGroup> by lazy {
        contests.flatMap { it.divisions }.groupBy { it.key }.map { (k, list) ->
            DivisionGroup(k, divisionLabel(list.map { it.label.takeUnless { _ -> k == NO_DIVISION } }), styleGroup(k), list)
        }.sortedWith(divisionOrder<DivisionGroup> { it.key to it.label })
    }
    private val divisionByKey by lazy { divisions.associateBy { it.key } }

    /** Players A–Z by name. Group entries with no player aren't anyone's. */
    val players: List<PlayerGroup> by lazy {
        contests.flatMap { it.freestyles }.filter { it.entry.player != null }
            .groupBy { ContestNamer.playerKey(it.entry.player!!) }
            .filterKeys { it.isNotEmpty() }
            .map { (k, fs) ->
                // The spelling used most, the newest on a tie (videos come newest first).
                val name = fs.groupingBy { it.entry.player!! }.eachCount().let { counts ->
                    val top = counts.values.max()
                    fs.first { counts[it.entry.player!!] == top }.entry.player!!
                }
                PlayerGroup(k, name, fs.sortedWith(byYearThenContest))
            }.sortedWith(compareBy<PlayerGroup> { it.letter == "#" }.thenBy { it.key })
    }
    private val playerByKey by lazy { players.associateBy { it.key } }

    fun contest(key: String) = contestByKey[key]
    fun division(key: String) = divisionByKey[key]
    fun player(key: String) = playerByKey[key]

    /** Contest+year list for a search: name matches first, then contests where a player matches. */
    fun filterContests(query: String, onlyFav: Boolean): List<ContestGroup> {
        val search = Search(query)
        val shown = contests.filter { c -> !onlyFav || c.freestyles.any { it.video.favorite } }
        if (search.isEmpty) return shown
        val players = playerSearch(query)
        return shown.mapNotNull { c ->
            val rank = when {
                search.matches(c.name) -> search.rank(c.name)
                c.freestyles.any { f -> f.entry.player?.let { players.matches(ContestNamer.playerKey(it)) } == true } -> 3
                else -> null
            }
            rank?.let { c to it }
        }.sortedBy { it.second }.map { it.first }
    }

    fun filterDivisions(query: String, onlyFav: Boolean): List<DivisionGroup> {
        val shown = divisions.filter { d -> !onlyFav || d.contests.any { c -> c.freestyles.any { it.video.favorite } } }
        return Search(query).filter(shown) { it.label }
    }

    fun filterPlayers(query: String, onlyFav: Boolean): List<PlayerGroup> {
        val shown = players.filter { p -> !onlyFav || p.freestyles.any { it.video.favorite } }
        val search = playerSearch(query)
        return if (search.isEmpty) shown else shown.filter { search.matches(it.key) }
    }

    companion object {
        const val YEAR_UNKNOWN = "Year unknown"
        const val OTHER = "Other"
        const val NO_DIVISION = "_none"
        const val NO_DIVISION_LABEL = "No division"
        /** Style groups in order; divisions without a style go under Other, then No division. */
        val styles = listOf("1A", "2A", "3A", "4A", "5A", "0A", "X")
        val rounds = listOf("Final", "Semifinal", "Quarterfinal", "Wildcard", "Prelim")

        fun roundOrder(round: String?) = rounds.indexOf(round).let { if (it < 0) rounds.size else it }

        fun divisionKey(division: String?) = division?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: NO_DIVISION

        /** The spelling used most for a division; "No division" for none. */
        fun divisionLabel(spellings: List<String?>): String =
            spellings.filterNotNull().groupingBy { it }.eachCount().maxByOrNull { it.value }?.key ?: NO_DIVISION_LABEL

        /** "1A".."X", "Other" or "No division" (the section a division is listed under). */
        fun styleGroup(key: String): String {
            if (key == NO_DIVISION) return NO_DIVISION_LABEL
            val first = key.substringBefore(' ').uppercase()
            return styles.firstOrNull { it == first } ?: OTHER
        }

        private fun groupOrder(group: String) = when (group) {
            OTHER -> styles.size
            NO_DIVISION_LABEL -> styles.size + 1
            else -> styles.indexOf(group)
        }

        /** Style order, the bare style first within it ("1A" before "1A Advanced"), then A–Z. */
        fun <T> divisionOrder(keyAndLabel: (T) -> Pair<String, String>): Comparator<T> =
            compareBy<T> { groupOrder(styleGroup(keyAndLabel(it).first)) }
                .thenBy { keyAndLabel(it).first.uppercase() != styleGroup(keyAndLabel(it).first) }
                .thenBy { keyAndLabel(it).second.lowercase() }

        /** Place first (1st, 2nd...), then those without one by title, numbers in number order. */
        val byPlace: Comparator<Freestyle> = compareBy<Freestyle> { it.entry.place ?: Int.MAX_VALUE }
            .thenBy(NaturalOrder) { it.video.title }

        private val contestOrder: Comparator<ContestGroup> =
            compareBy<ContestGroup> { it.year == null }.thenByDescending { it.year }.thenBy { it.contest.lowercase() }

        /** A player's page: newest year first, then contest A–Z, division, round, place. */
        private val byYearThenContest: Comparator<Freestyle> =
            compareBy<Freestyle> { it.entry.year == null }.thenByDescending { it.entry.year }
                .thenBy { it.entry.contest.lowercase() }
                .then(divisionOrder<Freestyle> { f -> divisionKey(f.entry.division) to (f.entry.division ?: "") })
                .thenBy { roundOrder(it.entry.round) }
                .then(byPlace)

        private fun playerSearch(query: String) = Search(ContestNamer.playerKey(query))

        // Titles parsed once each: the index is rebuilt whenever any video changes (a favorite,
        // a resume point), and there are tens of thousands of contest videos.
        private val parsed = ConcurrentHashMap<String, Any>()
        private val NONE = Any()

        fun parse(title: String): ContestEntry? =
            parsed.getOrPut(title) { ContestNamer.parse(title) ?: NONE } as? ContestEntry

        /** Groups every video whose title is a contest freestyle. [videos] newest first. */
        fun build(videos: List<VideoWithChannel>): ContestIndex =
            group(videos.mapNotNull { vc -> parse(vc.video.title)?.let { Freestyle(vc, it) } })

        /** Groups already-read freestyles, newest video first. */
        fun group(freestyles: List<Freestyle>): ContestIndex {
            val contests = freestyles.groupBy { it.entry.key }.map { (k, fs) ->
                // The contest's name as most titles have it.
                val name = fs.groupingBy { it.entry.contest }.eachCount().maxBy { it.value }.key
                ContestGroup(k, name, fs.first().entry.year, fs)
            }.sortedWith(contestOrder)
            return ContestIndex(contests)
        }

        /** "1st", "2nd", "3rd", "11th", "22nd". */
        fun ordinal(n: Int): String {
            val suffix = if (n % 100 in 11..13) "th" else when (n % 10) { 1 -> "st"; 2 -> "nd"; 3 -> "rd"; else -> "th" }
            return "$n$suffix"
        }
    }
}

/** Compares text with runs of digits as numbers: "2 Kai" before "10 Ben". */
object NaturalOrder : Comparator<String> {
    private val chunk = Regex("""\d+|\D+""")
    override fun compare(a: String, b: String): Int {
        val x = chunk.findAll(a.lowercase()).map { it.value }.toList()
        val y = chunk.findAll(b.lowercase()).map { it.value }.toList()
        for (i in 0 until minOf(x.size, y.size)) {
            val p = x[i]; val q = y[i]
            val c = if (p[0].isDigit() && q[0].isDigit()) {
                p.trimStart('0').length.compareTo(q.trimStart('0').length).takeIf { it != 0 } ?: p.trimStart('0').compareTo(q.trimStart('0'))
            } else p.compareTo(q)
            if (c != 0) return c
        }
        return x.size.compareTo(y.size)
    }
}

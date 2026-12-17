package dev.revolutions.data

import dev.revolutions.core.ContestNamer.ContestEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ContestIndexTest {
    private var n = 0
    private fun fs(
        contest: String = "World YoYo Contest", year: Int? = 2025, division: String? = "1A", round: String? = "Final",
        place: Int? = null, player: String? = "Ann", title: String = "video ${n}", favorite: Boolean = false,
    ): Freestyle {
        val id = "v${n++}"
        return Freestyle(
            VideoWithChannel(VideoEntity(id = id, channelId = "c", title = title, publishedAt = "", thumbnailUrl = id, favorite = favorite), "Channel"),
            ContestEntry(contest, year, division, round, place, player),
        )
    }

    @Test fun contestsAreNewestYearFirstThenAToZWithUnknownYearLast() {
        val i = ContestIndex.group(listOf(
            fs(contest = "US Nationals", year = 2024), fs(contest = "Old Contest", year = null),
            fs(contest = "World YoYo Contest", year = 2025), fs(contest = "Asia Pacific", year = 2025),
        ))
        assertEquals(listOf("Asia Pacific 2025", "World YoYo Contest 2025", "US Nationals 2024", "Old Contest"), i.contests.map { it.name })
        assertEquals("Year unknown", i.contests.last().yearLabel)
    }

    @Test fun divisionsGoInStyleOrderBareStyleFirstThenOtherThenNone() {
        val c = ContestIndex.group(listOf(
            fs(division = null), fs(division = "Women"), fs(division = "2A"), fs(division = "1A Sport"),
            fs(division = "1A"), fs(division = "1a"), fs(division = "X"), fs(division = "1A Advanced"),
        )).contests.single()
        assertEquals(listOf("1A", "1A Advanced", "1A Sport", "2A", "X", "Women", "No division"), c.divisions.map { it.label })
        assertEquals(2, c.division("1a")!!.size)
        assertEquals(listOf("1A", "1A", "1A", "2A", "X", "Other", "No division"), c.divisions.map { ContestIndex.styleGroup(it.key) })
    }

    @Test fun roundsInRoundOrderAndFreestylesInPlaceOrder() {
        val d = ContestIndex.group(listOf(
            fs(round = "Prelim", place = 3), fs(round = null), fs(round = "Final", place = 2), fs(round = "Final", place = 1),
            fs(round = "Final", title = "10 Ben"), fs(round = "Final", title = "2 Kai"), fs(round = "Semifinal"), fs(round = "Wildcard"),
        )).contests.single().divisions.single()
        assertEquals(listOf("Final", "Semifinal", "Wildcard", "Prelim", "Other"), d.rounds.map { it.label })
        assertEquals(listOf(1, 2, null, null), d.rounds.first().freestyles.map { it.entry.place })
        assertEquals(listOf("2 Kai", "10 Ben"), d.rounds.first().freestyles.drop(2).map { it.video.title })
        assertEquals("Final, Semifinal, Wildcard, Prelim", d.roundNames)
    }

    @Test fun aDivisionListsItsContestsNewestFirst() {
        val i = ContestIndex.group(listOf(fs(year = 2023), fs(year = 2025), fs(year = 2024), fs(year = 2025, division = "2A")))
        val d = i.division("1a")!!
        assertEquals(listOf(2025, 2024, 2023), d.contests.map { it.contest.year })
        assertEquals(3, d.videoCount)
        assertEquals(listOf("1A", "2A"), i.divisions.map { it.label })
    }

    @Test fun playersMergeSpellingsAndUseTheMostFrequentOne() {
        val i = ContestIndex.group(listOf(
            fs(player = "Tomáš Kuba", year = 2025), fs(player = "Tomas KUBA", year = 2015), fs(player = "Tomas Kuba", year = 2019),
            fs(player = "Tomas Kuba", year = 2020), fs(player = null), fs(player = "9 Lives"), fs(player = "anna"),
        ))
        assertEquals(listOf("anna", "Tomas Kuba", "9 Lives"), i.players.map { it.name })
        val p = i.player("tomas kuba")!!
        assertEquals(4, p.freestyles.size)
        assertEquals("2015–2025", p.yearRange)
        assertEquals(listOf(2025, 2020, 2019, 2015), p.freestyles.map { it.entry.year })
        assertEquals("#", i.player("9 lives")!!.letter)
        assertNull(ContestIndex.group(listOf(fs(year = null))).players.single().yearRange)
    }

    @Test fun searchAndFavorites() {
        val i = ContestIndex.group(listOf(
            fs(contest = "World YoYo Contest", year = 2025, player = "Ann"),
            fs(contest = "US Nationals", year = 2025, player = "Bob World", favorite = true),
        ))
        // Name matches first, then a contest found through a player's name.
        assertEquals(listOf("World YoYo Contest 2025", "US Nationals 2025"), i.filterContests("world", false).map { it.name })
        assertEquals(listOf("World YoYo Contest 2025"), i.filterContests("2025 world yoyo", false).map { it.name }.take(1))
        assertEquals(listOf("US Nationals 2025"), i.filterContests("", true).map { it.name })
        assertEquals(listOf("Bob World"), i.filterPlayers("BOB", false).map { it.name })
        assertEquals(listOf("1A"), i.filterDivisions("1a", false).map { it.label })
        assertEquals(emptyList<String>(), i.filterPlayers("ann", true).map { it.name })
    }

    @Test fun ordinals() {
        assertEquals(listOf("1st", "2nd", "3rd", "4th", "11th", "12th", "13th", "21st", "22nd", "101st"),
            listOf(1, 2, 3, 4, 11, 12, 13, 21, 22, 101).map(ContestIndex::ordinal))
    }
}

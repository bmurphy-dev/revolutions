package dev.revolutions.data

import dev.revolutions.core.TrickStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProgressTest {
    private fun video(id: String, title: String) =
        VideoWithChannel(VideoEntity(id = id, channelId = "c", title = title, publishedAt = "", thumbnailUrl = null), "Channel")

    private fun event(status: String?, at: Long, key: String = "1A|kwyjibo") = TrickStatusEvent(key = key, status = status, at = at)

    @Test fun `levels start at 0, 5, 15, 30 points`() {
        assertEquals(listOf(1, 1, 2, 2, 3, 3, 4), listOf(0, 4, 5, 14, 15, 29, 30).map { Progress.level(it) })
        val s = ProgressSummary(emptyMap(), points = 7)
        assertEquals(2, s.level)
        assertEquals(8, s.toNext)
        assertEquals(0.2f, s.fraction, 0.001f)
    }

    @Test fun `points count tricks by how far along they are`() {
        val idx = TrickIndex.build(
            listOf(video("a", "Spirit Bomb Tutorial"), video("b", "Kwyjibo Tutorial"), video("c", "Seasick Tutorial"), video("d", "Zipper Tutorial")),
            emptyList(),
            mapOf("1A|spirit bomb" to "mastered", "1A|kwyjibo" to "landed", "1A|seasick" to "learning"),
        )
        val s = Progress.summary(idx)
        assertEquals(4, s.points)
        assertEquals(1, s.count(TrickStatus.Mastered))
        assertEquals(2, s.count(TrickStatus.Landed, TrickStatus.Mastered))
    }

    @Test fun `landing is a milestone only the first time`() {
        assertEquals(TrickStatus.Landed, Progress.milestone("k", TrickStatus.Landed, listOf(event("learning", 1)), 2)?.status)
        assertNull(Progress.milestone("k", TrickStatus.Landed, listOf(event("landed", 1), event("learning", 2)), 3))
        // Back to Landed from further along isn't a first.
        assertNull(Progress.milestone("k", TrickStatus.Landed, listOf(event("mastered", 1)), 2))
    }

    @Test fun `consistent and mastered are milestones every time, other statuses never`() {
        val earlier = listOf(event("mastered", 1), event("review", 2))
        assertEquals(TrickStatus.Review, Progress.milestone("k", TrickStatus.Mastered, earlier, 3)?.previous)
        assertEquals(TrickStatus.Consistent, Progress.milestone("k", TrickStatus.Consistent, earlier, 3)?.status)
        assertNull(Progress.milestone("k", TrickStatus.Learning, emptyList(), 1))
        assertNull(Progress.milestone("k", null, earlier, 3))
    }

    @Test fun `the log replays into its milestones, newest first`() {
        val log = listOf(
            event("want", 1), event("learning", 2), event("landed", 3), event("learning", 4), event("landed", 5), event("mastered", 6),
            event("landed", 4, key = "1A|seasick"),
        )
        assertEquals(
            listOf("1A|kwyjibo" to TrickStatus.Mastered, "1A|seasick" to TrickStatus.Landed, "1A|kwyjibo" to TrickStatus.Landed),
            Progress.milestones(log).map { it.key to it.status },
        )
    }

    private val videos = listOf(
        video("a", "Spirit Bomb Tutorial"), video("b", "Kwyjibo Tutorial"), video("c", "Seasick Tutorial"),
        video("d", "Zipper Tutorial"), video("e", "Cold Fusion Tutorial"), video("f", "Candy Rain Tutorial"),
    )
    private fun mentions(vararg of: Pair<String, String>) =
        ElementIndex(of.map { (video, element) -> VideoElement(videoId = video, element = element) }.groupBy { it.videoId })

    @Test fun `suggestions share elements with the trick just reached, and leave out tricks already under way`() {
        val idx = TrickIndex.build(videos, emptyList(), mapOf("1A|spirit bomb" to "mastered", "1A|kwyjibo" to "learning", "1A|candy rain" to "skipped"))
        val els = mentions("a" to "slack", "a" to "trapeze", "b" to "slack", "c" to "slack", "d" to "whip", "f" to "slack")
        val next = Progress.suggest(idx, els, emptySet(), after = idx.group("1A|spirit bomb"))
        // Seasick shares Slack; Kwyjibo (learning), Candy Rain (skipped) and Spirit Bomb itself are out.
        assertEquals(listOf("Seasick", "Cold Fusion", "Zipper"), next.map { it.trick.name })
        assertEquals("Also uses Slack", next.first().reason)
    }

    @Test fun `of two tricks sharing an element, the one on the Want to learn list comes first`() {
        val idx = TrickIndex.build(videos, emptyList(), mapOf("1A|spirit bomb" to "landed", "1A|zipper" to "want", "1A|candy rain" to "want"))
        val els = mentions("a" to "slack", "c" to "slack", "d" to "slack", "e" to "whip")
        val next = Progress.suggest(idx, els, hidden = setOf("whip"), after = idx.group("1A|spirit bomb"))
        // Zipper and Seasick share Slack; Candy Rain is wanted but unrelated; Cold Fusion is hidden.
        assertEquals(listOf("Zipper", "Seasick", "Candy Rain"), next.map { it.trick.name })
        assertEquals("On your Want to learn list, and also uses Slack", next.first().reason)
        assertEquals("On your Want to learn list", next.last().reason)
    }

    @Test fun `with no trick to follow from, the Want to learn list leads`() {
        val idx = TrickIndex.build(videos, emptyList(), mapOf("1A|zipper" to "want"))
        assertEquals("Zipper", Progress.suggest(idx, null, emptySet()).first().trick.name)
    }
}

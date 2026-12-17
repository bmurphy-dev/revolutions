package dev.revolutions.data

import dev.revolutions.core.TrickStatus
import dev.revolutions.ui.filter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TrickStatusTest {
    private fun video(id: String, title: String, favorite: Boolean = false) =
        VideoWithChannel(VideoEntity(id = id, channelId = "c", title = title, publishedAt = "", thumbnailUrl = null, favorite = favorite), "Channel")

    private val videos = listOf(
        video("a", "Spirit Bomb Tutorial", favorite = true),
        video("b", "Kwyjibo Tutorial"),
        video("c", "Boingy Boing Tutorial"),
        video("d", "Ladder Escape Tutorial"),
    )

    private fun index(vararg statuses: Pair<String, String>) = TrickIndex.build(videos, emptyList(), statuses.toMap())
    private fun TrickIndex.names(vararg statuses: String, onlyFav: Boolean = false, query: String = "") =
        filter(query, onlyFav, statuses.toList()).map { it.name }

    @Test fun `a status lands on the trick with its key`() {
        val idx = index("1A|kwyjibo" to "landed")
        assertEquals(TrickStatus.Landed, idx.group("1A|kwyjibo")?.status)
        assertNull(idx.group("1A|spirit bomb")?.status)
    }

    @Test fun `a status this version doesn't know reads as not started`() {
        assertNull(index("1A|kwyjibo" to "juggling").group("1A|kwyjibo")?.status)
    }

    @Test fun `no filter shows everything but skipped tricks`() {
        val idx = index("1A|kwyjibo" to "mastered", "1A|boingy boing" to "skipped")
        assertEquals(listOf("Kwyjibo", "Ladder Escape", "Spirit Bomb"), idx.names())
    }

    @Test fun `a filter shows exactly the statuses picked`() {
        val idx = index("1A|kwyjibo" to "mastered", "1A|boingy boing" to "skipped", "1A|spirit bomb" to "want")
        assertEquals(listOf("Kwyjibo"), idx.names("mastered"))
        assertEquals(listOf("Kwyjibo", "Spirit Bomb"), idx.names("want", "mastered"))
        assertEquals(listOf("Boingy Boing"), idx.names("skipped"))
        assertEquals(listOf("Ladder Escape"), idx.names(STATUS_NONE))
    }

    @Test fun `the filter works with favorites and search`() {
        val idx = index("1A|kwyjibo" to "want", "1A|spirit bomb" to "want")
        assertEquals(listOf("Spirit Bomb"), idx.names("want", onlyFav = true))
        assertEquals(listOf("Kwyjibo"), idx.names("want", query = "kwy"))
        assertEquals(emptyList<String>(), idx.names("mastered", query = "kwy"))
    }

    @Test fun `a renamed trick takes its status to the new key`() {
        val moved = TrickStatusEntity("1A|old", "landed", 10)
        assertEquals(TrickStatusEntity("1A|new", "landed", 10), mergedStatus(moved, null, "1A|new"))
    }

    @Test fun `merging two tricks keeps the status changed last`() {
        val moved = TrickStatusEntity("1A|old", "landed", 10)
        val older = TrickStatusEntity("1A|new", "want", 5)
        val newer = TrickStatusEntity("1A|new", "mastered", 20)
        assertEquals(TrickStatusEntity("1A|new", "landed", 10), mergedStatus(moved, older, "1A|new"))
        assertEquals(newer, mergedStatus(moved, newer, "1A|new"))
        assertEquals(newer, mergedStatus(null, newer, "1A|new"))
    }
}

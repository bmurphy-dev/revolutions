package dev.revolutions.core

import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull

class TrickStatusTest {
    @Test fun `keys are unique and round-trip`() {
        assertEquals(TrickStatus.entries.size, TrickStatus.entries.map { it.key }.distinct().size)
        TrickStatus.entries.forEach { assertEquals(it, TrickStatus.fromKey(it.key)) }
    }

    @Test fun `an unknown or missing key is no status`() {
        assertNull(TrickStatus.fromKey("juggling"))
        assertNull(TrickStatus.fromKey(null))
    }

    @Test fun `four statuses are optional and the core ones run in order of progress`() {
        assertEquals(
            listOf(TrickStatus.Consistent, TrickStatus.Review, TrickStatus.OnHold, TrickStatus.Skipped),
            TrickStatus.entries.filter { it.optional },
        )
        assertEquals(
            listOf(TrickStatus.Want, TrickStatus.Learning, TrickStatus.Landed, TrickStatus.Mastered),
            TrickStatus.entries.filter { !it.optional },
        )
    }
}

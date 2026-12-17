package dev.revolutions.core

import org.junit.Assume.assumeTrue
import java.io.File
import kotlin.test.Test

/**
 * Coverage over a dump of real titles, for working on the rules: skipped unless
 * CONTEST_CORPUS names a tab-separated file of channel title, video title. It prints how many
 * titles each channel parsed and writes what parsed and what didn't next to the file.
 */
class ContestCorpusTest {
    @Test fun corpus() {
        val path = System.getenv("CONTEST_CORPUS")
        assumeTrue(!path.isNullOrEmpty())
        val rows = File(path!!).readLines().mapNotNull { line -> line.split('\t').takeIf { it.size >= 2 } }
        val parsed = File("$path.parsed").printWriter()
        val missed = File("$path.missed").printWriter()
        rows.groupBy { it[0] }.toSortedMap().forEach { (channel, videos) ->
            var n = 0
            for (v in videos) {
                val e = ContestNamer.parse(v[1])
                if (e != null) {
                    n++
                    parsed.println(listOf(channel, v[1], e.contest, e.year, e.division, e.round, e.place, e.player).joinToString("\t"))
                } else missed.println("$channel\t${v[1]}")
            }
            println("%-40s %6d / %6d".format(channel, n, videos.size))
        }
        parsed.close(); missed.close()
    }
}

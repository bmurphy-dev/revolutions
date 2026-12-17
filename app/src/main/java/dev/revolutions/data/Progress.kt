package dev.revolutions.data

import dev.revolutions.core.Elements
import dev.revolutions.core.TrickStatus

/**
 * A step worth marking: a trick landed for the first time, or marked Consistent or Mastered.
 * [previous] is the status it had just before.
 */
data class Milestone(val key: String, val status: TrickStatus, val previous: TrickStatus?, val at: Long)

/** A trick to try next, and why it was picked. */
data class Suggestion(val trick: TrickGroup, val reason: String)

/** Where the user stands: the tricks in each status, and the level their points add up to. */
data class ProgressSummary(val counts: Map<TrickStatus, Int>, val points: Int) {
    val level = Progress.level(points)
    /** Points still needed for the next level. */
    val toNext = Progress.pointsFor(level + 1) - points
    /** How far through the current level, 0 to 1. */
    val fraction = (points - Progress.pointsFor(level)).toFloat() / (Progress.pointsFor(level + 1) - Progress.pointsFor(level))
    fun count(vararg statuses: TrickStatus) = statuses.sumOf { counts[it] ?: 0 }
}

/**
 * Levelling up: the points tricks are worth, the level they add up to, which status changes
 * are milestones, and what to try next. All worked out from the statuses and their log; nothing
 * here is stored.
 */
object Progress {
    /** Statuses that mean the trick has been landed at least once. */
    private val landed = setOf(TrickStatus.Landed, TrickStatus.Consistent, TrickStatus.Mastered, TrickStatus.Review)
    private val landedKeys = landed.map { it.key }.toSet()

    /** A trick's worth: the further along, the more. One that needs review was landed once. */
    fun points(status: TrickStatus?) = when (status) {
        TrickStatus.Mastered -> 3
        TrickStatus.Consistent -> 2
        TrickStatus.Landed, TrickStatus.Review -> 1
        else -> 0
    }

    /** The points a level starts at: 0, 5, 15, 30, 50… Each level takes five more than the last. */
    fun pointsFor(level: Int) = 5 * level * (level - 1) / 2

    fun level(points: Int): Int = generateSequence(1) { it + 1 }.first { pointsFor(it + 1) > points }

    fun summary(index: TrickIndex) = ProgressSummary(
        counts = index.groups.mapNotNull { it.status }.groupingBy { it }.eachCount(),
        points = index.groups.sumOf { points(it.status) },
    )

    /**
     * Whether setting [key] to [status] is a milestone, given its [earlier] changes (oldest
     * first). Consistent and Mastered always are; Landed only the first time the trick gets
     * that far.
     */
    fun milestone(key: String, status: TrickStatus?, earlier: List<TrickStatusEvent>, at: Long): Milestone? {
        val previous = TrickStatus.fromKey(earlier.lastOrNull()?.status)
        return when (status) {
            TrickStatus.Consistent, TrickStatus.Mastered -> Milestone(key, status, previous, at)
            TrickStatus.Landed -> if (earlier.none { it.status in landedKeys }) Milestone(key, status, previous, at) else null
            else -> null
        }
    }

    /** Every milestone in the [log], newest first. */
    fun milestones(log: List<TrickStatusEvent>): List<Milestone> {
        val seen = mutableMapOf<String, MutableList<TrickStatusEvent>>()
        return log.sortedBy { it.at }.mapNotNull { e ->
            val earlier = seen.getOrPut(e.key) { mutableListOf() }
            milestone(e.key, TrickStatus.fromKey(e.status), earlier, e.at).also { earlier += e }
        }.reversed()
    }

    /**
     * Tricks to try next, best first: ones not started or on the Want to learn list, in the
     * same play style as [after] (the trick just landed or mastered, if any). Sharing elements
     * with [after] counts most, so the suggestion follows from the milestone; then being on the
     * list, then being made of elements the user has already landed. A trick with several
     * elements new to them is held back.
     */
    fun suggest(index: TrickIndex, elements: ElementIndex?, hidden: Set<String>, after: TrickGroup? = null, limit: Int = 3): List<Suggestion> {
        fun els(g: TrickGroup) = elements?.of(g)?.map { it.first }.orEmpty().toSet()
        val known = index.groups.filter { it.status in landed }.flatMap { els(it) }.toSet()
        val from = after?.let { els(it) }.orEmpty()
        return index.groups
            .filter { g -> g.key != after?.key && (g.status == null || g.status == TrickStatus.Want) }
            .filter { g -> after == null || g.style == after.style }
            .filterNot { g -> elements?.hides(g, hidden) == true }
            .map { g ->
                val own = els(g)
                val shared = own intersect from
                val fresh = own - known
                val wanted = g.status == TrickStatus.Want
                val score = 3 * shared.size + (if (wanted) 2 else 0) + (own intersect known).size - 2 * maxOf(0, fresh.size - 1)
                val names = shared.mapNotNull { Elements.get(it)?.name }
                val reason = when {
                    wanted && names.isNotEmpty() -> "On your Want to learn list, and also uses ${names.joined()}"
                    wanted -> "On your Want to learn list"
                    names.isNotEmpty() -> "Also uses ${names.joined()}"
                    own.isNotEmpty() && fresh.isEmpty() -> "Made of elements you've already landed"
                    g.videos.size > 1 -> "${g.videos.size} tutorials to learn from"
                    else -> "Something new"
                }
                Triple(g, score, reason)
            }
            .sortedWith(compareByDescending<Triple<TrickGroup, Int, String>> { it.second }.thenByDescending { it.first.videos.size }.thenBy { it.first.name })
            .take(limit)
            .map { Suggestion(it.first, it.third) }
    }

    private fun List<String>.joined() = when (size) {
        1 -> first()
        2 -> "${this[0]} and ${this[1]}"
        else -> "${this[0]}, ${this[1]} and more"
    }
}

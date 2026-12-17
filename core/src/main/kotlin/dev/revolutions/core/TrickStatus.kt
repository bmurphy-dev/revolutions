package dev.revolutions.core

/**
 * How far along the user is with a trick. "Not started" is no status at all (null). [key] is
 * what's stored and synced; the order here is the order of progress. The [optional] ones are
 * off until switched on in Settings.
 */
enum class TrickStatus(val key: String, val label: String, val optional: Boolean = false) {
    Want("want", "Want to learn"),
    Learning("learning", "Learning"),
    Landed("landed", "Landed"),
    Consistent("consistent", "Consistent", optional = true),
    Mastered("mastered", "Mastered"),
    Review("review", "Needs review", optional = true),
    OnHold("hold", "On hold", optional = true),
    Skipped("skipped", "Skipped", optional = true);

    companion object {
        /** The label for no status, wherever one is offered beside the others. */
        const val NOT_STARTED = "Not started"

        fun fromKey(key: String?) = entries.firstOrNull { it.key == key }
    }
}

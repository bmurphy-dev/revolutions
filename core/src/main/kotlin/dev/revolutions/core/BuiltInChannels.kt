package dev.revolutions.core

/**
 * A channel offered on the Sources screen. Nothing is imported until the user ticks it, except
 * on the server, where [forNewAccounts] channels are already in every new account's library.
 */
data class BuiltInChannel(val handle: String, val name: String, val forNewAccounts: Boolean = false)

/**
 * Built-in channels, by @handle, shared by the app (its Sources screen) and the server (which
 * keeps them imported, so they're ready for every new user, #24).
 */
val BUILT_IN_CHANNELS = listOf(
    BuiltInChannel("@yoyostorerewind", "Yo-Yo Store REWIND", forNewAccounts = true),
    BuiltInChannel("@g2jake", "Jacob Gross", forNewAccounts = true),
    BuiltInChannel("@yotricks", "YoTricks", forNewAccounts = true),
    BuiltInChannel("@mrmatio", "mrmatio"),
    BuiltInChannel("@offsetyoyo", "OFFSET yoyo"),
    BuiltInChannel("@noel_vermillion", "Noel Vermillion"),
    BuiltInChannel("@Junyilin", "Junyi Lin"),
    BuiltInChannel("@docpop", "Doc Pop"),
    BuiltInChannel("@slusnynet", "SLUSNY yoyoshop"),
    BuiltInChannel("@yoyorecreation", "Yoyorecreation", forNewAccounts = true),
    // Contests: competition freestyles, mostly not tutorials.
    BuiltInChannel("@yoyocontestcentral", "YoYo Contest Central", forNewAccounts = true),
    BuiltInChannel("@internationalyoyofederation", "International YoYo Federation", forNewAccounts = true),
    BuiltInChannel("@nationalyoyoleague", "National Yo-Yo League", forNewAccounts = true),
    BuiltInChannel("@spirityoyocontest", "Spirit Yo-yo Contest", forNewAccounts = true),
    BuiltInChannel("@yoyovideoarchive", "yoyovideoarchive", forNewAccounts = true),
)

/** The channel the first-run tutorial adds: the smallest built-in (about 100 videos), mostly tutorials. */
val STARTER_CHANNEL = BUILT_IN_CHANNELS.first { it.handle == "@Junyilin" }

/**
 * Which version of the processing rules a stored video was processed with. The server re-runs
 * core over its stored titles and descriptions when this changes (#24).
 */
object Processing {
    val VERSION = "classifier-${Classifier.VERSION}.elements-${Elements.VERSION}.tricks-${TrickNamer.VERSION}.chapters-${ChapterParser.VERSION}.contests-${ContestNamer.VERSION}"
}

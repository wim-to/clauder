package to.wim.clauder.tasks

/** What a screen that lists what claude.ai reports shows while it has no rows. */
enum class ReadState {
    /** The first read still runs: placeholders. */
    Loading,

    /** The read finished without an answer: "Couldn't reach claude.ai" with Retry. */
    Failed,

    /** claude.ai answered and there is nothing to list. */
    Empty;

    companion object {
        /**
         * [hasSnapshot]: claude.ai answered at least once (now or before the app last stopped).
         * [firstReadDone]: the read started when the app opened has finished. [refreshing]: a read
         * the user asked for runs.
         */
        fun of(hasSnapshot: Boolean, firstReadDone: Boolean, refreshing: Boolean): ReadState = when {
            hasSnapshot -> Empty
            !firstReadDone || refreshing -> Loading
            else -> Failed
        }

        /**
         * Whether the refresh sign shows over the list: for a pull that still runs ([pulled]) and for the
         * read when the app opens or comes back ([opening]). Not while placeholders show ([hasContent] false),
         * and not at opening with a sign-in that ended ([needsSignIn]), as nothing is read then.
         */
        fun showsSign(pulled: Boolean, opening: Boolean, needsSignIn: Boolean, hasContent: Boolean): Boolean =
            hasContent && (pulled || (opening && !needsSignIn))
    }
}

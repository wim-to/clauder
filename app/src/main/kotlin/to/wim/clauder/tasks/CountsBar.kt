package to.wim.clauder.tasks

import kotlin.math.ceil

/**
 * What the slim status widget shows at a given width: which counts, most urgent first, and which
 * of them have room for their words. A home screen widget can't measure its text, so the widths
 * are estimates from the number of digits and letters; they err on the wide side, because a count
 * that is cut off is worse than a word that is left out.
 */
object CountsBar {
    enum class Kind { Waiting, Working, Review }

    /** One count on the bar; [label] says whether its words are shown next to the number. */
    data class Pill(val kind: Kind, val count: Int, val label: Boolean)

    /** The widget's side padding. */
    const val CHROME_DP = 16

    /** A pill without its number: its padding, the ring and the space after it. */
    const val PILL_DP = 52

    /** One digit of the count (22sp bold serif). */
    const val DIGIT_DP = 14

    /** The space between a count and its words, and one letter of them (13sp). */
    const val LABEL_SPACE_DP = 6
    const val LETTER_DP = 7

    /** The gap between two pills. */
    const val GAP_DP = 2

    /**
     * The pills for a widget [widthDp] wide. [counts] and [labelLengths] are by [Kind]; a count of
     * zero is left out. The most urgent count always shows, even when the estimate says it is too
     * wide. Words go to the most urgent pill first and stop at the first pill they don't fit, so a
     * pill never has words while a more urgent one has none.
     */
    fun plan(widthDp: Int, counts: Map<Kind, Int>, labelLengths: Map<Kind, Int> = emptyMap(), fontScale: Float = 1f): List<Pill> {
        val all = Kind.entries.mapNotNull { kind -> counts[kind]?.takeIf { it > 0 }?.let { Pill(kind, it, label = false) } }
        if (all.isEmpty()) return all
        val room = widthDp - CHROME_DP
        var shown = all
        while (shown.size > 1 && width(shown, labelLengths, fontScale) > room) shown = shown.dropLast(1)
        for (i in shown.indices) {
            if ((labelLengths[shown[i].kind] ?: 0) <= 0) break
            val labelled = shown.toMutableList().also { it[i] = it[i].copy(label = true) }
            if (width(labelled, labelLengths, fontScale) > room) break
            shown = labelled
        }
        return shown
    }

    /**
     * Which of [pills] take the room that is left. Without words all of them, evenly. With words only
     * the first: an even share would cut the longest words off, although all of them fit together.
     */
    fun stretched(pills: List<Pill>): List<Boolean> {
        val words = pills.any { it.label }
        return pills.indices.map { !words || it == 0 }
    }

    /** The estimated width of [pills] next to each other, with text at the phone's [fontScale]. */
    fun width(pills: List<Pill>, labelLengths: Map<Kind, Int>, fontScale: Float = 1f): Int =
        pills.sumOf { pill ->
            val words = if (pill.label) LABEL_SPACE_DP + ceil(LETTER_DP * fontScale * (labelLengths[pill.kind] ?: 0)).toInt() else 0
            PILL_DP + ceil(DIGIT_DP * fontScale * pill.count.toString().length).toInt() + words
        } + GAP_DP * (pills.size - 1).coerceAtLeast(0)
}

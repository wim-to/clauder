package to.wim.clauder.tasks

/**
 * The colour role of a part of a [StatusRing]. A home screen widget draws one picture per tone and
 * lets the launcher colour it, so the ring follows light and dark and the wallpaper's colours
 * without being drawn again.
 */
enum class RingTone { Track, Primary, Idle, Error }

/** The tone of segment [index]: done, the one Claude is on, or still to go. */
fun StatusRing.segmentTone(index: Int): RingTone = when {
    index < done -> when (kind) {
        StatusRing.Kind.Error -> RingTone.Error
        StatusRing.Kind.Idle -> RingTone.Idle
        else -> RingTone.Primary
    }
    index == active -> RingTone.Primary
    else -> RingTone.Track
}

/** The tone of the mark in the middle (a check or a dot), or null when the ring has none. */
fun StatusRing.glyphTone(): RingTone? = when (kind) {
    StatusRing.Kind.Done, StatusRing.Kind.YourTurn -> RingTone.Primary
    StatusRing.Kind.Error -> RingTone.Error
    StatusRing.Kind.Working, StatusRing.Kind.Idle -> null
}

/** The tones this ring uses, track first, so pictures stacked in this order look like the ring. */
fun StatusRing.tones(): List<RingTone> {
    val used = (0 until segments).mapTo(mutableSetOf()) { segmentTone(it) }
    glyphTone()?.let { used += it }
    return RingTone.entries.filter { it in used }
}

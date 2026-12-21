package to.wim.clauder.tasks

/** The first [max] characters at most, without cutting an emoji (two characters) in half. */
fun String.clip(max: Int): String = when {
    length <= max -> this
    max > 0 && this[max - 1].isHighSurrogate() -> substring(0, max - 1)
    else -> substring(0, max)
}

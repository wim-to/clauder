package to.wim.clauder.tasks

/**
 * A row or column of a home screen widget shows at most [MAX] children and silently drops the
 * rest. A longer list is split into at most [MAX] groups that each become a column of their own
 * (and are split again when still too long), so every row is shown.
 */
object ChildLimit {
    const val MAX = 10

    /** [items] in order, in at most [max] groups; one group when they already fit. */
    fun <T> groups(items: List<T>, max: Int = MAX): List<List<T>> {
        require(max >= 2) { "max must be at least 2" }
        if (items.size <= max) return listOf(items)
        // Full groups first: eleven rows are ten and one, not six pairs.
        var size = max
        while (items.size > size.toLong() * max) size *= max
        return items.chunked(size)
    }
}

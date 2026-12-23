package to.wim.clauder.claudeai

import java.io.Reader

/** Reads what claude.ai sends without holding more of it in memory than a set number of characters. */
object BoundedText {
    /** All of [reader], or null when it holds more than [maxChars]. */
    fun read(reader: Reader, maxChars: Int): String? {
        val text = StringBuilder()
        val buffer = CharArray(8192)
        while (true) {
            val count = reader.read(buffer)
            if (count < 0) return text.toString()
            if (text.length + count > maxChars) return null
            text.append(buffer, 0, count)
        }
    }

    /** The next line of [reader] without its line end, cut to its first [maxChars] (the rest is
     * read and dropped); null at the end. */
    fun line(reader: Reader, maxChars: Int): String? {
        val text = StringBuilder()
        var any = false
        while (true) {
            val c = reader.read()
            if (c < 0) return if (any) text.toString() else null
            any = true
            if (c == '\n'.code) return text.toString().trimEnd('\r')
            if (text.length < maxChars) text.append(c.toChar())
        }
    }
}

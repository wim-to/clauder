package to.wim.clauder.tasks

/**
 * A project's icon and colour, as the person picked them in claude.ai (the project's `icon` and
 * `color`), turned into one of the shapes and tints Clauder can draw. claude.ai names icons in its
 * own icon set ("conciergeBell", "chartLine", "graduation-cap"): the words of the name pick the
 * shape, and a name Clauder doesn't know gets a folder. A colour is a name ("green") or a hex code;
 * an unknown one gets the app's own tint.
 */
data class ProjectLook(val glyph: Glyph, val tint: Tint) {
    enum class Glyph {
        Folder, Code, Terminal, Calendar, Bookmark, Note, Book, Chart, Home, Mail, School, Bell, Sun,
        Person, Star, Heart, Science, Pen, Lightbulb, Music, Chat, Globe, Rocket,
    }

    enum class Tint { Default, Green, Teal, Blue, Purple, Pink, Red, Orange, Yellow, Gray }

    companion object {
        fun of(icon: String?, color: String?): ProjectLook = ProjectLook(glyph(icon), tint(color))

        /** Checked in order, so "musicNote" is music and "bookmark" is no book. */
        private val glyphWords: List<Pair<Glyph, Set<String>>> = listOf(
            Glyph.Bookmark to setOf("bookmark", "bookmarks"),
            Glyph.Music to setOf("music", "musical", "headphones", "song"),
            Glyph.Note to setOf("note", "notes", "sticky", "notepad", "memo"),
            Glyph.Book to setOf("book", "books", "notebook", "library", "journal"),
            Glyph.Terminal to setOf("terminal", "command", "console", "shell", "commandline"),
            Glyph.Code to setOf("code", "brackets", "curly", "developer", "git"),
            Glyph.Calendar to setOf("calendar", "date", "schedule", "planner"),
            Glyph.Chart to setOf("chart", "graph", "trend", "analytics", "finance", "stocks", "bar", "pie"),
            Glyph.Home to setOf("home", "house", "building"),
            Glyph.Mail to setOf("mail", "email", "envelope", "inbox"),
            Glyph.School to setOf("school", "graduation", "academic", "education", "mortarboard", "university"),
            Glyph.Bell to setOf("bell", "concierge", "notification", "alarm"),
            Glyph.Sun to setOf("sun", "sunny", "weather"),
            Glyph.Person to setOf("person", "user", "profile", "contact", "id", "badge", "account"),
            Glyph.Star to setOf("star", "sparkle", "sparkles"),
            Glyph.Heart to setOf("heart", "health", "love"),
            Glyph.Science to setOf("beaker", "flask", "science", "atom", "lab", "experiment"),
            Glyph.Pen to setOf("pen", "pencil", "feather", "quill", "write", "writing", "edit", "brush"),
            Glyph.Lightbulb to setOf("lightbulb", "bulb", "idea", "lamp"),
            Glyph.Chat to setOf("chat", "chats", "message", "messages", "bubble", "speech"),
            Glyph.Globe to setOf("globe", "world", "earth", "planet", "language", "map"),
            Glyph.Rocket to setOf("rocket", "launch"),
            Glyph.Folder to setOf("folder", "project", "box", "archive"),
        )

        fun glyph(icon: String?): Glyph {
            val words = words(icon ?: return Glyph.Folder)
            return glyphWords.firstOrNull { (_, names) -> words.any { it in names } }?.first ?: Glyph.Folder
        }

        private val tintWords: List<Pair<Tint, Set<String>>> = listOf(
            Tint.Green to setOf("green", "emerald", "lime", "forest", "olive", "mint", "sage"),
            Tint.Teal to setOf("teal", "cyan", "aqua", "turquoise"),
            Tint.Blue to setOf("blue", "sky", "navy", "indigo", "cobalt", "azure"),
            Tint.Purple to setOf("purple", "violet", "lavender", "plum", "grape", "lilac"),
            Tint.Pink to setOf("pink", "rose", "magenta", "fuchsia"),
            Tint.Red to setOf("red", "crimson", "ruby", "cherry"),
            Tint.Orange to setOf("orange", "amber", "clay", "terracotta", "peach", "coral", "brown", "bronze"),
            Tint.Yellow to setOf("yellow", "gold", "mustard", "lemon"),
            Tint.Gray to setOf("gray", "grey", "slate", "stone", "neutral", "silver", "black", "white", "charcoal"),
        )

        fun tint(color: String?): Tint {
            val text = color?.trim() ?: return Tint.Default
            hex(text)?.let { return it }
            val words = words(text)
            return tintWords.firstOrNull { (_, names) -> words.any { it in names } }?.first ?: Tint.Default
        }

        /** The tint nearest to a hex colour ("#2E9E6B" or "2e9e6b"), by its hue; grey when it has
         * hardly any colour. Null when [text] is no hex colour. */
        private fun hex(text: String): Tint? {
            val digits = text.removePrefix("#")
            if (digits.length != 6 || digits.any { it.lowercaseChar() !in "0123456789abcdef" }) return null
            val value = digits.toInt(16)
            val r = (value shr 16 and 0xFF) / 255f
            val g = (value shr 8 and 0xFF) / 255f
            val b = (value and 0xFF) / 255f
            val max = maxOf(r, g, b)
            val min = minOf(r, g, b)
            val delta = max - min
            if (max == 0f || delta / max < 0.15f) return Tint.Gray
            val hue = when (max) {
                r -> 60 * (((g - b) / delta) % 6)
                g -> 60 * (((b - r) / delta) + 2)
                else -> 60 * (((r - g) / delta) + 4)
            }.let { if (it < 0) it + 360 else it }
            return when {
                hue < 10 || hue >= 345 -> Tint.Red
                hue < 40 -> Tint.Orange
                hue < 65 -> Tint.Yellow
                hue < 160 -> Tint.Green
                hue < 195 -> Tint.Teal
                hue < 255 -> Tint.Blue
                hue < 300 -> Tint.Purple
                else -> Tint.Pink
            }
        }

        /** The words of a name: split at anything but letters and digits, and at camelCase humps. */
        private fun words(name: String): List<String> = name
            .replace(Regex("([a-z0-9])([A-Z])"), "$1 $2")
            .lowercase()
            .split(Regex("[^a-z0-9]+"))
            .filter { it.isNotEmpty() }
    }
}

# Clauder's shared status, for Assistant's widget

Clauder (`to.wim.clauder`) reads claude.ai on the phone. Assistant (`to.wim.assistant`) does not
talk to claude.ai itself: it reads what Clauder already knows from a content provider and draws it.
This page is the contract between the two apps. Clauder's side lives in `share/` and is covered by
`SharedStatusTest` and `SharedProjectTest`.

# Access

- Authority: `to.wim.clauder.status`. Clauder's debug build is `to.wim.clauder.debug`, so its
  authority is `to.wim.clauder.debug.status` and its permission
  `to.wim.clauder.debug.permission.READ_STATUS`.
- Permission: `to.wim.clauder.permission.READ_STATUS`, a signature permission. Assistant must declare
  `<uses-permission android:name="to.wim.clauder.permission.READ_STATUS" />` and be signed with the
  same key as Clauder (release with release, debug with debug). Without it, `query` throws
  `SecurityException`: show nothing, not an error.
- Package visibility: Assistant must declare `<queries><package android:name="to.wim.clauder" /></queries>`
  (Android 11+), or it can't see the provider.
- If Clauder is not installed or not signed in, the provider is missing or returns empty data.
  Treat both as "nothing to show".

# Counts: `content://to.wim.clauder.status/status`

One row.

| Column | Type | Meaning |
|---|---|---|
| `waiting` | int | Sessions waiting on you |
| `working` | int | Sessions working |
| `review` | int | Sessions ready for review |

The same numbers as Clauder's status widget and Quick Settings tile (muted sessions left out).

# Projects: `content://to.wim.clauder.status/projects`

One row per project, in the order Clauder's Projects screen uses: projects with a thread waiting on
you first, then ones with work running, then by latest activity. Only projects active on claude.ai
in the last 7 days.

| Column | Type | Meaning |
|---|---|---|
| `id` | string | claude.ai project id (`chan_…`) |
| `name` | string | Project name |
| `mark` | string | `waiting`, `working`, `unread` or `none`: what to draw (below) |
| `waiting` | int | Threads waiting on you |
| `working` | int | Threads working |
| `unread` | int | 1 when the project or one of its threads has something unread, else 0 |
| `icon` | string | Clauder's icon name, lower case: `folder`, `code`, `terminal`, `calendar`, `bookmark`, `note`, `book`, `chart`, `home`, `mail`, `school`, `bell`, `sun`, `person`, `star`, `heart`, `science`, `pen`, `lightbulb`, `music`, `chat`, `globe`, `rocket` |
| `color` | string | Clauder's colour name, lower case: `default`, `green`, `teal`, `blue`, `purple`, `pink`, `red`, `orange`, `yellow`, `gray` |
| `last_activity` | long | Last activity, epoch milliseconds, 0 when unknown |
| `url` | string | `https://claude.ai/code/project/<id>`, to open on tap |

Read columns by name (`getColumnIndexOrThrow`), not position: new columns may be added at the end.
Treat an unknown `mark`, `icon` or `color` value as `none`, `folder` and `default`.

## The mark

claude.ai's projects page shows at most one mark at the end of each row. Clauder decides which, so
Assistant only draws `mark`:

| `mark` | Draw | claude.ai's equivalent |
|---|---|---|
| `waiting` | A count badge with `waiting` in it | Count of threads that need you |
| `working` | A small indeterminate spinner (or a static "working" glyph if the widget can't animate) | Spinner while a session runs |
| `unread` | A small blue dot | Blue unread dot |
| `none` | Nothing | Nothing |

Precedence is fixed: a waiting count beats the spinner, the spinner beats the dot.

# Staying up to date

When the counts or any project row change, Clauder:

1. calls `notifyChange` on both URIs (a `ContentObserver` works while Assistant runs), and
2. sends the broadcast `to.wim.clauder.action.STATUS_CHANGED` (the same action in debug and
   release), explicitly to package `to.wim.assistant`, with no extras.

Assistant should register a manifest receiver for that action, and on receipt query both URIs and
update its widget. Also query on the widget's own `onUpdate`, so it is right after a reboot.

# Reading it (Kotlin)

```kotlin
data class ClauderProject(val id: String, val name: String, val mark: String, val waiting: Int, val url: String)

fun readProjects(context: Context): List<ClauderProject> = try {
    context.contentResolver.query(
        Uri.parse("content://to.wim.clauder.status/projects"), null, null, null, null,
    )?.use { c ->
        val id = c.getColumnIndexOrThrow("id")
        val name = c.getColumnIndexOrThrow("name")
        val mark = c.getColumnIndexOrThrow("mark")
        val waiting = c.getColumnIndexOrThrow("waiting")
        val url = c.getColumnIndexOrThrow("url")
        buildList {
            while (c.moveToNext()) add(ClauderProject(c.getString(id), c.getString(name), c.getString(mark), c.getInt(waiting), c.getString(url)))
        }
    }.orEmpty()
} catch (e: SecurityException) {
    emptyList()
}
```

Keep this parsing in a plain Kotlin class that takes the rows, so it can be unit tested without a
device.

# Design of Clauder

This app's own design choices. They apply to this app only (see CLAUDE.md, "Decisions stay in this repository"). Everything not covered here follows Material 3 (the material-design-3-ui skill).

- **Icon:** a progress ring of six segments, four done and two still to go, around a check:
  the live notification's "4/6 tasks" as a shape. Gradient `#FAA75E` → `#DA6440` → `#A52E52`
  (amber, terracotta, rose); the segments still to go are a pale tint (`#F0C9BC`). It sits on the
  plain white background. The check keeps the gradient (a white check would vanish on white).
  The themed icon draws the two open segments half transparent. The shape is not scaled (scale
  1.0).
  The status bar icon and the Quick Settings tile use the themed icon, cropped to the ring
  (`ic_stat_clauder`).
- **Colour:** a full Material 3 scheme around the terracotta `#B0502C` (dark: `#F0A487`), the icon gradient's middle stop `#DA6440` in a
  lighter or darker shade so text on it meets WCAG AA, on cream
  `#FAF9F5` (dark: warm charcoal `#1F1E1D`), in the spirit of Claude's own colours
  (`ui/theme/Color.kt`). Every text and container pair meets WCAG AA.
- **Type:** the system serif for display, headline, Title Large and thread titles in rows (empty-state
  titles, app bar titles), Material's sans serif for everything else (`ui/theme/Type.kt`). Screen
  titles (Title Large: top bars, empty states) are semi-bold.
- **Grouped look:** rows that belong together sit on tiles in `surfaceContainer` on the lighter
  page (`surface`). A group has 20dp outer corners, 4dp corners between its tiles, 2dp gaps that
  show the page and 16dp side margins; there are no divider lines. Row titles are Title Medium;
  section labels are Label Large in the primary colour, starting where the text inside the tiles
  starts. The parts are in `ui/theme/Tiles.kt`, `SettingsKit.kt` and `TopBars.kt`.
- **Settings:** one page, because there are only three short sections (claude.ai, Notifications,
  Appearance). It has a large semi-bold serif title that shrinks into the bar on scroll, and its Back
  arrow sits in a round container (`surfaceContainerHigh`); the other top-bar buttons in the app
  keep their own style. Switches show a check in the thumb when on. The theme is a row of three
  connected buttons (System, Light, Dark). A row that opens a system page ends in the "opens
  elsewhere" icon. A missing permission is a tile with what is off, what that means and one
  button. Subtext under a row shows its value or state, or a short consequence; longer
  explanations are footer text below the group (`SettingsHelp`), with the info icon above it (2026-12-05). An outlined button on a tile has its label in `onSurface`: terracotta is just short of
  WCAG AA there (4.49:1). The page ends with the app name and version, centred.
- **Signature element:** the app icon's segmented ring as the status glyph of working threads, the widgets and the notifications: filled
  segments are steps done, the current one pulses, a centre dot means it waits for you and a check
  that it is done. It always sits beside the state in words. It matches the segmented Live Update
  notification.
- **One screen** (2026-12-28): everything still open in one list, most urgent first, so there is no
  navigation bar, only a small floating toolbar (below). The large serif title is the count itself and goes down while you check off ("7
  open", "Nothing open"). Projects are filter chips under it with their claude.ai icon, colour and
  count; a chosen project gets tonal buttons (Project, Issue). Pull requests and Library take the
  threads' place in the same screen, never a page of their own. Settings and sign-in are child pages. The look follows the Claude app: round icon buttons on
  `surfaceContainer`, the content on a `surface` sheet with 28dp top corners.
- **Floating toolbar** (2026-12-28): Threads, PRs and Library in a pill at the bottom, on
  `surfaceContainerHighest` with a shadow so it stands apart from the tiles under it. The chosen one is
  filled like the chosen project chip. Icon and name side by side; where large text leaves no room only
  the chosen one keeps its name. It stays while scrolling, snackbars come above it and it steps aside for a
  selection. In PRs and Library the title names them and the chips carry no counts, as those count open threads.
- **Labels on a row:** the project, the pull request and the pages a thread delivered are small
  filled labels under its text, 32dp to see and 48dp to tap. The project has its own claude.ai colour
  and icon (`ui/theme/ProjectColors.kt`); a repository is grey, and a project without a colour gets the
  app's secondary pair. A pull request's colour follows its checks, which are always in words too. These
  are the only place where more than the app's own colours show, so a project is recognised at a glance.
  A label under PRs that is no button has no icon.
- **Rows:** besides the labels, three places to tap, each at least 48dp: the ring at the start checks off, the row opens
  the thread in the Claude app, the arrow at the end unfolds the details in place. The open ring
  only marks "to do"; the state is always in words next to it. Idle and Checked off are quieter
  than what waits for you, Working rows keep their slow glow, and Checked off is folded at the end.
  Checking off always has Undo, and a checked-off thread can be put back. A decision card in the
  details lists every option and marks the recommended one.
- **Widgets:** they follow the app's
  grouped look: Waiting on you, Working and Ready for review, each a label over a group of tiles
  (20dp outer corners, 4dp between tiles, 2dp gaps, 8dp from the widget's edge, which has the
  system's widget corners), with the ring, a bold serif title (a widget has no semi-bold) and the
  lines under it on every tile; a bold serif header with a round refresh button; and a
  slim 4×1 status widget: one group of tiles side by side with ring and count for Waiting on you
  (on the accent's container, it needs you), Working and Ready for review. When there are words, the
  first tile gets the room that is left, so "Waiting on you" is not cut off. Everything that can be tapped is at least 48dp. Unlike the app, the widgets take their
  colours from the wallpaper, like the owner's other widgets: background `system_accent2_50`
  (dark `system_accent2_800`), tiles `system_accent2_100` (dark `_700`), text `system_neutral1_900`
  (dark `_100`), secondary text `system_neutral2_700` (dark `_200`), accent for the Waiting on you
  label and the rings `system_accent1_600` (dark `_100`). A long press on the app icon offers the whole list
  and the three latest projects.
- **New issue:** a chosen project whose threads opened a pull request has an Issue button for the
  repository of the newest one (the GitHub app when installed), unless it is turned off under
  Settings > Appearance. The Issues tab was removed on 5 Dec 2026, Notes on 4 Dec 2026.
- Where connected buttons get less than 112dp each (scaled with the text size: a three-way choice with large text), they use 8dp side padding and the chosen one shows only its fill, without the check, so a word never breaks in the middle ("Syst-em" before 2026-12-05). Between 112dp and 132dp each (three choices on most phones) they keep the check and use 12dp side padding, so "Systeem" stays whole (2026-12-23).

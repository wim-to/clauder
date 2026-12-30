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
- **Settings:** one page, because there are only four short sections (claude.ai, Background service, Notifications,
  Appearance). It has a large semi-bold serif title that shrinks into the bar on scroll, and its Back
  arrow sits in a round container (`surfaceContainerHigh`); the other top-bar buttons in the app
  keep their own style. Switches show a check in the thumb when on. The theme is a row of three
  connected buttons (System, Light, Dark). A row that opens a system page ends in the "opens
  elsewhere" icon. A missing permission is a tile with what is off, what that means and one
  button. Subtext under a row shows its value or state, or a short consequence; longer
  explanations are footer text below the group (`SettingsHelp`), with the info icon above it (2026-12-05). An outlined button on a tile has its label in `onSurface`: terracotta is just short of
  WCAG AA there (4.49:1). The page ends with the app name and version, centred.
- **On/off switch:** a standard switch in the title bar, before Settings, with the check in its thumb as in Settings. No text goes with it there; Settings >
  Background service has the same switch with the explanation (2026-12-30).
- **Signature element:** the app icon's segmented ring as the status glyph of working threads, the widgets and the notifications: filled
  segments are steps done, the current one pulses, a centre dot means it waits for you and a check
  that it is done. It always sits beside the state in words. It matches the segmented Live Update
  notification.
- **One screen** (2026-12-28): everything still open in one list, most urgent first, so there is no
  navigation bar. The bar is one line with the app's name; the list starts right under the filters. A
  number shows in one place only: what is open is counted on the filter chips ("All · 7", "Garden · 2"),
  never in the title too. Projects are filter chips with their claude.ai icon, colour and
  count; a chosen project gets tonal buttons at their own width (Open project, New issue). There is no view of pull requests or of what threads
  delivered: the GitHub and Claude apps have those. Settings and sign-in are child pages. The look follows the Claude app: round icon buttons on
  `surfaceContainer`, the content on a `surface` sheet with 28dp top corners.
- **Labels on a row:** the project and the pull request are small
  filled labels under its text, 32dp to see and 48dp to tap. The project has its own claude.ai colour
  and icon (`ui/theme/ProjectColors.kt`); a repository is grey, and a project without a colour gets the
  app's secondary pair. On a coloured row (waiting, selected) a label has a thin outline in its text colour,
  as its own colour can be close to the row's. A pull request's colour follows its checks, which are always in words too. These
  are the only place where more than the app's own colours show, so a project is recognised at a glance.
- **Rows:** besides the labels, three places to tap, each at least 48dp: the ring at the start checks off, the row opens
  the thread in the Claude app, the arrow at the end unfolds the details in place. The open ring
  only marks "to do", so a working thread never shows a whole ring: it has its steps, or a turning ring
  when they aren't known. The arrow lies over the corner, so the text and labels under the title have the
  full width. The state is always in words next to it. Idle, Landing and Checked off are quieter
  than what waits for you, Working rows keep their slow glow, and Checked off is folded at the end.
  Checking off always has Undo, and a checked-off thread can be put back. The details end with the
  same actions for every open thread: Open (or Answer), Check off, Mute. A decision card in the
  details lists every option and marks the recommended one.
- **Widgets:** they follow the app's
  grouped look: Waiting on you, Working and Ready for review, each a label over a group of tiles
  (20dp outer corners, 4dp between tiles, 2dp gaps, 8dp from the widget's edge, which has the
  system's widget corners), with the ring, a bold serif title (a widget has no semi-bold) and the
  lines under it on every tile; a bold serif header with a round refresh button and no counts, as every
  section has its own; and a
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
- **Motion** (2026-12-29): movement uses the theme's expressive motion scheme and shows what changed. An
  expand arrow swings round and the details grow out of their row, with the rows below following their
  edge; a checked-off row leaves and the rest moves up. A short wait shows Material 3 Expressive's morphing
  shape, 40dp when the list is pulled down (24dp inside a button with a label). A thread's ring and the slow
  glow are the only things that move by themselves. With animations off, everything is simply there. The helpers are in
  `ui/theme/Motion.kt`.
- **Shadows:** none on the page. Tiles and the sheet stand apart by tone; only what floats over the page (the
  Undo message, dialogs, the pull-to-refresh shape) has Material's own shadow.

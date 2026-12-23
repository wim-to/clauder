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
- **Signature element:** the app icon's segmented ring as every thread's status glyph: filled
  segments are steps done, the current one pulses, a centre dot means it waits for you and a check
  that it is done. It always sits beside the state in words. It matches the segmented Live Update
  notification.
- **Navigation:** a bottom navigation bar with Projects and Sessions; the app opens on the
  one picked under Settings > Appearance > Start screen (Projects at first). Sessions carries a
  Material badge with the number of threads waiting on you (muted ones left out, "99+" above 99);
  with none it has no badge. Settings, sign-in, a
  thread's details and a project's page are child pages. Sessions, Projects and a project's page
  follow the Claude app: a large serif title with round icon buttons on `surfaceContainer`, the
  content on a `surface` sheet with 28dp top corners. Sessions are list rows (ring, serif title with
  its short time at the end, a preview line, tags for the pull request and outputs, buttons at the
  end) in sections named as in the Claude app, with sans headers "Label · count" and a chevron that
  folds the section: Waiting on you (in the primary colour, rows on `primaryContainer`), Working
  (one group of `surfaceContainer` cards, 20dp outer corners and 2dp gaps, each card with its own slow glow), Ready for review, Failed (in
  the error colour), Idle and Resolved (newest five, then "Show N more"). A tap opens the details
  page, where what the thread delivered (pull request, workflow run, pages) is one group of tiles. Projects show the icon and colour picked in claude.ai in a rounded
  square; a project's page has Threads, Library and PRs tabs. A decision card on the
  details page lists every option and marks the recommended one. The widgets follow the app's
  grouped look: Waiting on you, Working and Ready for review, each a label over a group of tiles
  (20dp outer corners, 4dp between tiles, 2dp gaps, 8dp from the widget's edge, which has the
  system's widget corners), with the ring, a bold serif title (a widget has no semi-bold) and the
  lines under it on every tile; a bold serif header with a round refresh button; and a
  slim 4×1 status widget: one group of tiles side by side with ring and count for Waiting on you
  (on the accent's container, it needs you), Working and Ready for review. Everything that can be tapped is at least 48dp. Unlike the app, the widgets take their
  colours from the wallpaper, like the owner's other widgets: background `system_accent2_50`
  (dark `system_accent2_800`), tiles `system_accent2_100` (dark `_700`), text `system_neutral1_900`
  (dark `_100`), secondary text `system_neutral2_700` (dark `_200`), accent for the Waiting on you
  label and the rings `system_accent1_600` (dark `_100`). A long press on the app icon offers Sessions
  and the three latest projects.
- **New issue:** every row on Projects ends in the open-in-Claude button and, for a project whose
  threads opened a pull request, a New issue button for the repository of the newest one (the
  GitHub app when installed). Without that button, or with it turned off under Settings >
  Appearance, the open-in-Claude button sits at the row's end. The Issues tab was removed on
  5 Dec 2026, Notes on 4 Dec 2026.
- Where connected buttons get less than 112dp each (scaled with the text size: a three-way choice with large text), they use 8dp side padding and the chosen one shows only its fill, without the check, so a word never breaks in the middle ("Syst-em" before 2026-12-05). Between 112dp and 132dp each (three choices on most phones) they keep the check and use 12dp side padding, so "Systeem" stays whole (2026-12-23).

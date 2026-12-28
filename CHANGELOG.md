# Changelog

All notable changes to NextPad are documented here.
This project adheres to [Semantic Versioning](https://semver.org/).

## [0.13.0] - 2026-12-28

### Added
- **Changed lines are marked beside the line numbers**, like Notepad++: orange for lines changed since the last save,
  green for lines changed and saved since the file was opened. Undo back to the saved text and the orange mark goes
  away. Tabs brought back with unsaved changes after a restart show them too. *View > Show Changed Lines*, the new
  toolbar button or *Settings* turn it off.
- **Toolbar**: Undo and Redo (greyed out when there is nothing to undo or redo), Cut, Copy, Paste, Find, Replace,
  Zoom in and out, Close tab, Show changed lines and Format JSON.

### Changed
- **The toolbar is grouped like Notepad++'s**: files, clipboard, undo/redo, search, zoom, view options, document tools,
  drawing.

### Fixed
- **Undo right after opening a file emptied the tab**: opening a file was recorded as an edit. It no longer is.

## [0.12.1] - 2026-12-22

### Changed
- A little breathing room between the line numbers and the text, and a softer divider.

## [0.12.0] - 2026-12-22

### Added
- **JSON highlighting**: keys, strings, numbers, true/false/null and punctuation in colour, in .json files and in
  untitled or .txt tabs whose text starts like JSON (so a note like "[todo] buy milk" stays plain).
- **Tools > Format JSON** (Ctrl+Shift+B) and **Minify JSON**: the selection or the whole tab, one undo step. Key
  order, duplicate keys and numbers are kept as written (1.10 stays 1.10). In a log file, it formats the JSON on the
  cursor's line and keeps the timestamp in front.
- **JSON errors are marked in the text**, not in a popup: a red wavy line and the exact character highlighted, checked
  as you type; hover it to see why.
- **File > Import Notepad++ Session**: Notepad++'s tabs, including unsaved ones, grouped by year, so you can take a
  whole year or pick tabs one by one. Notepad++'s own files are not changed.
- **Open several files at once** from File > Open.
- **Editor font** setting (*Settings*), listing the fixed-width fonts installed on your computer (Windows, macOS, Linux).

### Changed
- **Sharper, calmer text**: the bundled JetBrains Mono font (SIL Open Font License), LCD smoothing, a little more
  line spacing and a softer text colour. Line numbers are sharper too, and the current line's number stands out.

## [0.11.0] - 2026-12-20

### Added
- **Recovery key** for secure notes (*Settings > Recovery key > Create*): 25 letters and digits, shown once with Copy
  and Save buttons. NextPad doesn't keep it.
  - **Forgot your NextPad password?** The lock screen's "Use your recovery key", or *Settings > Forgot your
    password?*, opens your key chain with it, and you choose a new password. Notes saved under every earlier
    password keep opening.
  - **On another computer**, the recovery key opens a note even when that computer has a different NextPad password;
    NextPad then offers to switch the note to that computer's password.
  - Open notes get the recovery key right away, the others the next time they are saved. *Create new* replaces it
    (notes drop the old one when they are next saved); *Remove* turns it off.
  - Typing it is forgiving: case, spaces and dashes don't matter, and O/0 and I/L/1 are read alike.
- After protecting your first note, NextPad suggests creating a recovery key.

## [0.10.0] - 2026-12-20

### Changed
- **Changing your NextPad password no longer strands older notes.** NextPad keeps a key chain (`keychain.json` in
  its settings folder) holding the keys of your earlier passwords, locked with the current one, so your current
  password opens notes saved under any earlier password on this computer: notes that weren't open during the
  change, copies restored from a backup, git or the Recycle Bin. Such a note switches to the current password the
  next time you save it; just viewing it never rewrites the file. No password is ever stored, not even encrypted.
- *Settings > Key chain* can move the key chain to another folder, e.g. a synced one shared by several computers.
  The file is copied and checked before the old one is removed; a missing folder (unplugged drive, sync app not
  running) is reported and never replaced by a new key chain.
- Notes are opened through the key chain without re-deriving the password, so unlocking several notes is faster.
- Notes from NextPad 0.7 to 0.9 keep opening with their password and move to the key chain when they are next saved.
  The 0.9 password check becomes a key chain the first time you enter your password.

### Fixed
- After a password change, an open unsaved secure note's backup was still encrypted with the old password until you
  typed in it again; it is now rewritten right away.

## [0.9.0] - 2026-12-18

### Changed
- In drawings, the shape you just drew stays selected while its tool stays active, so the toolbar can restyle
  it (colour, fill, line style, font size) before you draw the next one; it gets an outline, without resize
  handles. Drawing the next shape, Esc or picking another drawing tool deselects it, and the Select tool keeps
  it selected. Pen strokes are the exception: with the pen, a new colour applies to the next stroke only.

## [0.8.0] - 2026-12-18

### Added
- **Line styles** in drawings: solid, dashed or dotted lines, arrows, rectangles, ellipses and pen strokes.
- **No fill**: the fill colour menu starts with a "No fill" swatch, so boxes, ellipses and components can be
  transparent. Picking a fill again brings the shape's earlier colour back.
- Colour menus with a palette, a hex field (`#1971c2` or a colour name) and a custom colour picker.

### Changed
- The drawing toolbar is regrouped: tools, then style (line colour, width and style; fill; font size), then
  arrange, undo/redo and export. Controls that don't apply to the selection or the current tool are greyed out.

### Fixed
- Large files open quickly again: a 100,000-line (3.7 MB) file now opens in about a second, where files of a
  few MB used to keep NextPad busy for minutes.
- Less CPU while typing in large files: the cursor position no longer scans the text on every caret move, and
  the file size and checklist count in the status bar update when you pause typing instead of on every key.

## [0.7.0] - 2026-12-17

### Added
- **Secure notes**: password-protected text notes for passwords, keys and tokens. *File > New Secure Note*, or
  *File > Protect with Password* (`Ctrl+Shift+P`, also on the tab's right-click menu) for any text tab.
  - **One NextPad password per computer**, chosen the first time you protect a note. Unlocking one note opens
    every note with the same password. *Tools > Settings > Change NextPad password* switches the notes open in
    NextPad; others switch when you next open them.
  - A locked note shows an unlock screen right in its tab. Notes have a gold padlock on the tab and an
    *Encrypted* badge in the status bar.
  - **Visible only while you use them**: a note locks after 30 seconds without typing or clicking (15 seconds
    to 10 minutes, or never, in *Settings*), the badge counts down the last 10 seconds, and notes also lock when
    NextPad is minimised or with `Ctrl+Shift+L`. They blur while NextPad isn't the active window.
  - Text copied from a secure note is cleared from the clipboard after 30 seconds.
  - Files (`.npsecret`, or any name) are encrypted with AES-256-GCM and a PBKDF2-SHA256 key from your password,
    using only Java's built-in cryptography. The file and the password are enough to open a note on any computer.
    Unsaved changes are backed up encrypted, never as plain text, and previews are off for secure notes.
  - A forgotten password can't be recovered.
- When you paste or type something that looks like a password, API key, token or private key into a plain note,
  NextPad offers once to protect it.
- *Tools > Insert Strong Password* (`Ctrl+Shift+K`): 20 random characters at the cursor.

## [0.6.1] - 2026-12-16

### Fixed
- Word wrap now shows as soon as you switch it on or off; before, the text only re-wrapped after a click in it.
- Line numbers no longer mix with the text when it is scrolled sideways (a long line with word wrap off).

## [0.6.0] - 2026-12-16

### Added
- **Word wrap** (*View > Word Wrap*, `Alt+Z`, or the new toolbar button): lines longer than the window continue
  on the next row instead of scrolling sideways, like Notepad++. A wrapped line keeps one line number and the
  file itself is not changed. The choice applies to all tabs and is remembered.

### Fixed
- With *Show All Characters* on, the line-end badges of a wrapped line sit at its real end, on its last row.

## [0.5.0] - 2026-12-15

### Added
- **Connected diagrams in drawing tabs**: an arrow drawn from or to a shape attaches to it and follows it when
  the shape moves. Drag an arrow end onto another shape to reconnect it, or into empty space to detach it.
- **Toolbox with system components**, docked on the right of the canvas (the toolbox button opens and closes it):
  - *Clients*: user, UI (browser window), mobile
  - *Edge*: gateway, load balancer, cloud
  - *Compute*: service, backend (server)
  - *Data*: database, cache, queue, storage (bucket)

  Drag one onto the canvas, or pick it (keys `U` `W` `M` `G` `S` `B` `D` `Q` `C`) and click to place it or drag to
  size it, then type its name. The « button in the toolbox shrinks it to icons only, for more drawing room.
- **Labels**: double-click a shape or arrow (or press `F2`) to name it; the font size control applies to labels.

### Changed
- Drawings with shape types from a newer NextPad now open, without those shapes, instead of failing.
  (NextPad 0.4.0 cannot open drawings that use the new components; update to 0.5.0.)

This completes the drawing features planned for NextPad. Larger diagramming features will go into a separate tool.

## [0.4.0] - 2026-12-14

### Added
- **Never lose unsaved work**: unsaved changes and untitled tabs are backed up every few seconds and come back
  when NextPad starts again, so closing NextPad no longer asks to save (like Notepad++). Files on disk are only
  written when you save.
- **Everything as you left it**: each tab reopens with its cursor, scroll position, zoom and preview, plus the
  window size and position.
- **Pinned tabs** (right-click a tab > *Pin Tab*): pinned tabs move to the front, have no close button and are
  left open by *Close Others/All* and by auto-close.
- **Reopen Closed Tab** (*File* menu, `Ctrl+Shift+T`).
- **Auto-close unused tabs** (*Tools > Settings*, off by default, 90 days once enabled): closes saved tabs you
  haven't opened for that long. Unsaved, untitled and pinned tabs stay; an *Undo* button brings them back.
- **Settings in a real folder**: `settings.json` (your choices, safe to edit) and `session.json` in
  `%APPDATA%\NextPad` (Windows), `~/Library/Application Support/NextPad` (macOS) or `~/.config/nextpad` (Linux).
  The portable zip keeps them in a `settings` folder next to `NextPad.exe`. Earlier settings are moved over.

## [0.3.0] - 2026-12-14

### Added
- **Control characters are visible**: NUL, SOH, ESC, DEL and the other invisible control characters are shown as dark
  badges with their name, like Notepad++. The file is not changed.
- **Indent / unindent selections**: `Tab` indents every selected line, `Shift+Tab` unindents (the current line too
  when nothing is selected). Each is one undo step and the selection follows the text.
- **Show All Characters** (toolbar `¶` button or *View > Show All Characters*, remembered): spaces as dots, tabs as
  lines, and line endings as `CR` `LF` (or `LF`) badges like Notepad++.
- **Markdown files open with their preview**: opening a `.md` file shows the live preview next to it, and the two
  scroll together: scrolling the editor scrolls the preview to the same place, and the other way around.
- **Reopens your files**: the files that were open when you closed NextPad open again next time (the selected tab too).
- **File > Recent Files**: the last 10 files, with *Clear Recent Files*. A file that no longer exists is removed.
- **Open and Save As start in the right folder**: the current file's folder, otherwise the last folder you used.
- Files passed on the command line (e.g. *Open with > NextPad*) are opened.

### Fixed
- Windows files (CRLF) were saved back with Unix line endings (LF) after editing; they now keep CRLF, and the status
  bar shows the file's real line ending.

## [0.2.1] - 2026-12-14

### Added
- **Zoom in drawings**: `Ctrl`+scroll zooms around the mouse pointer (25%-400%), and *View > Zoom In/Out/Reset*
  now work in drawing tabs too. Lines stay sharp when zoomed in; the status bar shows the zoom level.
- **Draw on Screen** (*Tools > Draw on Screen*, `Ctrl+Shift+H`, or the toolbar): draw over the whole screen to point at
  code or text, with pen, highlighter, arrow and rectangle in five colours. A small toolbox has Undo, Clear and Done;
  `Esc` brings the normal screen back. Nothing is saved.
- **Checklists in the Tools menu**: *New Checklist* opens a tab ready for the first task, and *Toggle Checklist Item*
  (`Ctrl+Enter`) makes the feature discoverable.

### Fixed
- Turning a line into a task with `Ctrl+Enter` now puts the cursor at the end of the line, ready to type.

## [0.2.0] - 2026-12-14

### Added
- **Markdown Preview** (*Tools > Markdown Preview*, `Ctrl+Shift+V`, or the toolbar): a live, GitHub-style preview next to
  the text, with tables, task lists, strikethrough, local images and ```` ```mermaid ```` diagrams. Web links open in
  your browser; links to local files open in a tab. Scripts in the Markdown never run.

### Changed
- **Compact toolbar**: 16 px icons in a slimmer bar, like Notepad++, with a clearer hover highlight.

## [0.1.2] - 2026-12-14

First release with installers.

### Added
- **Installers with a bundled Java runtime**: Windows (`.msi`), macOS (Apple Silicon and Intel `.dmg`) and Linux
  (`.deb`, `.rpm`), plus a Windows portable `.zip` that runs without installing (e.g. on locked-down VDIs).
- **Update check**: once a day and via *Help > Check for Updates*; offers the installer for your system.
- **About** shows the version, the bundled Java runtime and links to maislog.dev, GitHub and the release notes.

### Fixed
- **Linux taskbar icon**: the desktop entry sets `StartupWMClass`, so the running window groups under the NextPad icon.

### Security
- Release builds refuse a bundled Java runtime older than 21.0.13.1 (Java4Shell, CVE-2026-114938, an OpenJDK
  Base64 decoder flaw; NextPad decodes Base64 in the JWT tool and in drawings).

## [0.1.0] - 2026-12-14

First open-source release (Apache License 2.0).

### Added
- Notepad++-style column selection, find & replace, Markdown checklists, reorderable tabs.
- Developer tools: JWT decoder, cron explainer, Mermaid preview.
- Experimental drawing tabs.

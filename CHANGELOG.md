# Changelog

All notable changes to NextPad are documented here.
This project adheres to [Semantic Versioning](https://semver.org/).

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

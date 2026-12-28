<div align="center">

<img src="packaging/icons/nextpad.png" alt="NextPad" width="96" height="96" />

# NextPad

**A Notepad++-style editor for developers, with the tools you keep opening a browser for.**
Column editing, find & replace, checklists, a JWT decoder, a cron explainer and live Mermaid diagrams, in one lightweight, cross-platform app.

[![Release](https://img.shields.io/github/v/release/ysrgozudeli/nextpad?sort=semver)](https://github.com/ysrgozudeli/nextpad/releases/latest)
[![Downloads](https://img.shields.io/github/downloads/ysrgozudeli/nextpad/total)](https://github.com/ysrgozudeli/nextpad/releases)
[![License: Apache 2.0](https://img.shields.io/github/license/ysrgozudeli/nextpad)](LICENSE)
[![CI](https://github.com/ysrgozudeli/nextpad/actions/workflows/ci.yml/badge.svg)](https://github.com/ysrgozudeli/nextpad/actions/workflows/ci.yml)
![Platforms](https://img.shields.io/badge/platform-Windows%20%7C%20macOS%20%7C%20Linux-informational)
![Java](https://img.shields.io/badge/Java-21-orange)

### [⬇️ Download for Windows · macOS · Linux](https://github.com/ysrgozudeli/nextpad/releases/latest)

*A [maislog.dev](https://maislog.dev) developer tool, like [KubeDesk](https://github.com/ysrgozudeli/kubedesk) and [LumaDesk](https://github.com/ysrgozudeli/lumadesk).*

</div>

---

> **Status:** early release. Things will change; feedback and contributions are welcome.

## Features

### Editing
- Multiple tabs: drag to reorder, right-click for *Close / Close Others / Close Tabs to the Right / Close All*, middle-click to close
- Line numbers, monospace editor, Ctrl+scroll to zoom
- `Tab` / `Shift+Tab` indent and unindent every selected line (4 spaces)
- Control characters (NUL, ESC, DEL, ...) shown as dark badges like Notepad++, so you can spot them
- **Show All Characters** (toolbar `¶` or *View*): spaces as dots, tabs as lines, line endings as `CR` `LF` badges
- **Changed lines** marked beside the line numbers like Notepad++: orange until saved, green once saved this session
- Windows (CRLF) files keep their line endings when saved; the status bar shows CRLF or LF
- Markdown files (`.md`) open with the live preview next to them; editor and preview scroll together
- Reopens your tabs exactly as you left them (cursor, scroll, preview), unsaved work included: closing never asks to save
- Pinned tabs, *Reopen Closed Tab* (`Ctrl+Shift+T`), *File > Recent Files*; Open/Save As start in the current file's folder
- Optional auto-close of tabs you haven't opened for a while (*Tools > Settings*, 90 days by default)
- Settings live in `settings.json` (`%APPDATA%\NextPad`, `~/Library/Application Support/NextPad`, `~/.config/nextpad`); the portable zip keeps them next to `NextPad.exe`
- **Column (rectangular) selection like Notepad++**: `Alt+drag`, `Alt+Shift+click/drag`, `Alt+Shift+arrows`; type, delete or paste on every line at once; works past the end of short lines
- **Find & Replace** (`Ctrl+F`, `Ctrl+H`, `F3` / `Shift+F3`) with match case, whole word, regular expressions and a match counter; Replace All is a single undo step
- **Checklists**: write Markdown tasks (`- [ ] task`); click the box or press `Ctrl+Enter` to tick it (or turn a plain line into a task), `Enter` continues the list, the status bar shows progress.
  *Tools > New Checklist* starts one. Files stay plain text.
- Asks before closing tabs or the app with unsaved changes; unsaved tabs are shown in bold
- **Secure notes** for passwords and keys: *File > New Secure Note* or *Protect with Password* (`Ctrl+Shift+P`).
  One NextPad password per computer; notes lock after 30 s idle (configurable), blur when NextPad isn't active, and
  copied text leaves the clipboard after 30 s. Encrypted with AES-256-GCM; the file and password open it anywhere.
  A forgotten password can't be recovered.

### Developer tools (Tools menu)
- **Decode JWT** (`Ctrl+Shift+J`): header and payload as JSON, readable `exp`/`iat`/`nbf` times and expiry status (the signature is not verified)
- **Explain Cron** (`Ctrl+Shift+E`): plain-English description and the next 10 run times; supports 5-field crontab lines, Spring/Quartz 6-field expressions and `@daily`-style macros
- **Draw on Screen** (`Ctrl+Shift+H`, or the highlighter on the toolbar): pen, highlighter, arrow and rectangle on a
  transparent layer over the whole screen, to point at code while presenting. `Esc` brings the normal screen back.
- **Mermaid Preview** (`Ctrl+Shift+M`): live diagram preview next to the text, works offline
- **Markdown Preview** (`Ctrl+Shift+V`): live GitHub-style preview with tables, task lists, local images and
  ```` ```mermaid ```` diagrams; links open in your browser, links to local files open in a tab

### Drawing (experimental)
- Drawing tabs (`Ctrl+Shift+N`, `.npdraw` files): pen, line, arrow, rectangle, ellipse, text and eraser tools
- Toolbox of system components (user, UI, mobile, gateway, load balancer, cloud, service, backend, database, cache,
  queue, storage) with labels; arrows attach to shapes and follow them
- Outline/fill colours, line width, font size; insert, paste or drop images
- Select, resize, group, reorder, copy/paste, undo/redo, export to PNG

## Install

Download the installer for your system from the [Releases page](https://github.com/ysrgozudeli/nextpad/releases):

| System | File |
|---|---|
| Windows 10/11 | `NextPad-<version>-windows-x64.msi` |
| macOS (Apple Silicon) | `NextPad-<version>-macos-arm64.dmg` |
| macOS (Intel) | `NextPad-<version>-macos-x64.dmg` |
| Linux (Debian/Ubuntu) | `NextPad-<version>-linux-amd64.deb` |
| Linux (Fedora/RHEL/openSUSE) | `NextPad-<version>-linux-x86_64.rpm` |
| Windows, no install (e.g. locked-down VDI) | `NextPad-<version>-windows-x64-portable.zip`: unzip and run `NextPad.exe` |

The installers include their own Java runtime; nothing else is needed.

> The installers are not code-signed yet. Windows SmartScreen may show "Windows protected your PC" (choose *More info > Run anyway*), and macOS may say the app "cannot be opened" (right-click the app > *Open*, or allow it in *System Settings > Privacy & Security*).

### Updates

NextPad checks GitHub for a newer release once a day (and on *Help > Check for Updates*). When one is available it offers to download the installer for your system; run it to upgrade in place. You can skip a version or be reminded later. Only the public GitHub releases API is contacted.

## Requirements (to build from source)

- Java 21 or newer
- Maven 3.6+

## Build and run

```bash
# from the project root
mvn clean install

cd nextpad-launcher
mvn javafx:run
```

Run the tests with `mvn test`.

To build an installer for your own system (after `mvn install`):

```bash
bash packaging/package.sh 0.1.0 msi windows-x64     # or: portable windows-x64 / dmg macos-arm64 / dmg macos-x64 / deb linux-amd64 / rpm linux-x86_64
```

Requirements: a JDK 21.0.13.1 or newer (the script refuses older JDKs because the installers bundle it; see [CHANGELOG](CHANGELOG.md)), [WiX Toolset 3](https://wixtoolset.org/) on the PATH for `.msi`, and `rpm` for `.rpm`.

## Releasing

Versions follow [semantic versioning](https://semver.org/) and are set by git tags (`v1.2.3`).

1. On GitHub, open **Actions > Release > Run workflow** and enter the new version (e.g. `0.2.0`), or push a tag: `git tag -a v0.2.0 -m "NextPad 0.2.0" && git push origin v0.2.0`.
2. The workflow builds and tests on Windows, macOS (Apple Silicon and Intel) and Linux, creates the installers and publishes them as a GitHub Release. The release notes come from the version's section in [CHANGELOG.md](CHANGELOG.md) (add it before releasing), or are generated if there is none.
3. Running copies of NextPad will offer the update within a day.

Versions with a suffix (e.g. `1.0.0-beta.1`) are published as pre-releases.

## Keyboard shortcuts

| Action | Shortcut |
|---|---|
| New file / new drawing | `Ctrl+N` / `Ctrl+Shift+N` |
| Open / Save / Save As | `Ctrl+O` / `Ctrl+S` / `Ctrl+Shift+S` |
| Close tab | `Ctrl+W` |
| Find / Replace | `Ctrl+F` / `Ctrl+H` |
| Next / previous match | `F3` / `Shift+F3` |
| Column selection | `Alt+drag`, `Alt+Shift+drag`, `Alt+Shift+arrows` |
| Toggle checklist item | `Ctrl+Enter` |
| Protect with password / lock secure notes / insert strong password | `Ctrl+Shift+P` / `Ctrl+Shift+L` / `Ctrl+Shift+K` |
| Decode JWT / Explain Cron / Mermaid Preview / Markdown Preview | `Ctrl+Shift+J` / `Ctrl+Shift+E` / `Ctrl+Shift+M` / `Ctrl+Shift+V` |
| Draw on Screen (then `P`/`H`/`A`/`R` tools, `1`-`5` colours, `Ctrl+Z` undo, `C` clear, `Esc` done) | `Ctrl+Shift+H` |
| Zoom | `Ctrl+scroll`, `Ctrl+Plus`, `Ctrl+Minus`, `Ctrl+0` |

## Project structure

```
nextpad/
├── nextpad-core/       # Document model, tab manager, tools (JWT, cron), drawing model
├── nextpad-plugins/    # Plugin API and loader
├── nextpad-ui/         # JavaFX UI: editor, tabs, find bar, dialogs, drawing, Mermaid and Markdown preview
└── nextpad-launcher/   # Application entry point
```

## Technologies

- Java 21, JavaFX 21 (including WebView for the Mermaid and Markdown previews)
- RichTextFX 0.11.2 for the editor
- Jackson for JSON
- mermaid 12.4.1 (bundled, MIT) for diagrams
- commonmark-java 0.33.0 (BSD-2-Clause) for Markdown
- JUnit 5 for tests, Maven for the build

## Roadmap

- Syntax highlighting and themes (light / dark)
- Settings dialog and plugin system
- Drawing in NextPad stays basic (shapes, components, connected arrows); larger diagramming features go into a separate tool

## License

NextPad is open source under the [Apache License 2.0](LICENSE). See [NOTICE](NOTICE) for bundled third-party software.

# NextPad

A lightweight, cross-platform text editor for developers, in the spirit of Notepad++, built with Java 21 and JavaFX 21.

> **Status:** early release (v0.1.0). Things will change; feedback and contributions are welcome.

## Features

### Editing
- Multiple tabs: drag to reorder, right-click for *Close / Close Others / Close Tabs to the Right / Close All*, middle-click to close
- Line numbers, monospace editor, Tab inserts 4 spaces, Ctrl+scroll to zoom
- **Column (rectangular) selection like Notepad++**: `Alt+drag`, `Alt+Shift+click/drag`, `Alt+Shift+arrows`; type, delete or paste on every line at once; works past the end of short lines
- **Find & Replace** (`Ctrl+F`, `Ctrl+H`, `F3` / `Shift+F3`) with match case, whole word, regular expressions and a match counter; Replace All is a single undo step
- **Checklists**: write Markdown tasks (`- [ ] task`); click the box or press `Ctrl+Enter` to tick it, `Enter` continues the list, the status bar shows progress. Files stay plain text.
- Asks before closing tabs or the app with unsaved changes; unsaved tabs are shown in bold

### Developer tools (Tools menu)
- **Decode JWT** (`Ctrl+Shift+J`): header and payload as JSON, readable `exp`/`iat`/`nbf` times and expiry status (the signature is not verified)
- **Explain Cron** (`Ctrl+Shift+E`): plain-English description and the next 10 run times; supports 5-field crontab lines, Spring/Quartz 6-field expressions and `@daily`-style macros
- **Mermaid Preview** (`Ctrl+Shift+M`): live diagram preview next to the text, works offline

### Drawing (experimental)
- Drawing tabs (`Ctrl+Shift+N`, `.npdraw` files): pen, line, arrow, rectangle, ellipse, text and eraser tools
- Outline/fill colours, line width, font size; insert, paste or drop images
- Select, resize, group, reorder, copy/paste, undo/redo, export to PNG

## Requirements

- Java 21 or newer
- Maven 3.6+ (to build)

## Build and run

```bash
# from the project root
mvn clean install

cd nextpad-launcher
mvn javafx:run
```

Run the tests with `mvn test`.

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
| Decode JWT / Explain Cron / Mermaid Preview | `Ctrl+Shift+J` / `Ctrl+Shift+E` / `Ctrl+Shift+M` |
| Zoom | `Ctrl+scroll`, `Ctrl+Plus`, `Ctrl+Minus`, `Ctrl+0` |

## Project structure

```
nextpad/
├── nextpad-core/       # Document model, tab manager, tools (JWT, cron), drawing model
├── nextpad-plugins/    # Plugin API and loader
├── nextpad-ui/         # JavaFX UI: editor, tabs, find bar, dialogs, drawing, Mermaid preview
└── nextpad-launcher/   # Application entry point
```

## Technologies

- Java 21, JavaFX 21 (including WebView for the Mermaid preview)
- RichTextFX 0.11.2 for the editor
- Jackson for JSON
- mermaid 12.4.1 (bundled, MIT) for diagrams
- JUnit 5 for tests, Maven for the build

## Roadmap

- Syntax highlighting and themes (light / dark)
- Settings dialog and plugin system
- The drawing features are planned to move into a separate diagramming tool

## License

NextPad is open source under the [Apache License 2.0](LICENSE). See [NOTICE](NOTICE) for bundled third-party software.

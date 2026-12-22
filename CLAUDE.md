# NextPad

Notepad++-style desktop text editor for developers (Java 21, JavaFX 21, RichTextFX). A maislog.dev tool,
like KubeDesk and LumaDesk. Repo: https://github.com/ysrgozudeli/nextpad (Apache 2.0).

## Modules

```
nextpad-core/      # no UI: Document, TabManager, tools (JwtDecoder, CronExplainer), drawing model
                   # (DrawingData, DrawingOps, Connectors: arrows attached to nodes), update check (Version, UpdateChecker),
                   # secure notes (security/SecureNote: AES-256-GCM + PBKDF2 .npsecret JSON; KeyChain/KeyChainFile:
                   # password generations so the current password opens notes of earlier ones; RecoveryKey: a second slot
                   # per note, also unlocks the key chain; PasswordTools). Unit-tested.
nextpad-plugins/   # plugin API + loader (early)
nextpad-ui/        # JavaFX UI
  editor/          # CodeEditor (CodeArea rebuilt on GenericStyledArea), ColumnSelection (Alt+drag, overlay-drawn),
                   # TaskList (checklists + per-line restyle), SpecialChars (NUL/ESC badges via the node factory,
                   # whitespace marks), LineEndMarks (CR/LF badges on an overlay, drawn post-layout)
  tabs/            # EditorTabPane: text/drawing tabs, close guard, reorder, Mermaid split preview
  search/          # FindBar (find/replace)
  dialog/          # AppDialog (all popups) and Toast (non-blocking confirmations)
  secure/          # LockView (in-tab unlock screen, padlock icons), PasswordPrompts (choose/ask password)
  drawing/         # DrawingPane (canvas, tools, components, connectors, labels, selection, groups, images), DrawingIcons
  preview/         # MermaidPreview (WebView + bundled mermaid in resources/mermaid), MarkdownPreview (scroll sync via
                   # data-line attributes from MarkdownRenderer.toHtmlWithSourceLines)
  toolbar/, menu/, statusbar/
nextpad-launcher/  # NextPadApplication (wires everything), SessionManager (session/backups/auto-close),
                   # SecureNotes (lock/unlock, one password per session, auto-lock, blur, clipboard clearing),
                   # Launcher (main class for packaged apps)
packaging/         # package.sh (jpackage), icons, linux-resources (.desktop with StartupWMClass)
```

## Build, run, test

```bash
mvn install                     # build + unit tests (core)
cd nextpad-launcher && mvn javafx:run
bash packaging/package.sh <version> <msi|dmg|deb|rpm|portable|app-image> <label>
```

UI behaviour has no automated tests in the repo; verify UI changes by driving the real JavaFX app
(fire events on the focused node, snapshot the scene) and look at the result.

## Conventions

- **Popups**: always `AppDialog` (info/warning/error/confirmSave/custom choices) with a real title; confirmations
  that should not interrupt use `Toast`. Never `javafx.scene.control.Alert`.
- **Undo**: every user edit should be one undo step. Multi-line edits go through a single `replaceText`.
- **Keyboard focus**: shortcuts must work from the real focus owner (e.g. drawing keys are handled on DrawingPane,
  the canvas consumes mouse presses so the ScrollPane cannot steal focus).
- **Closing tabs**: always through `EditorTabPane.closeTab` (close guard asks to save). Tab cleanup runs deferred,
  because dragging a tab to reorder removes and re-adds it.
- **Files stay plain text** where possible (checklists are Markdown; drawings are `.npdraw` JSON).

## Releases

- Version comes from the git tag `vX.Y.Z`; CI runs `versions:set` so app, installers and update check agree.
  The app reads it from the filtered `nextpad-core/.../nextpad-version.properties`.
- Release: add the version's section to `CHANGELOG.md` (used as release notes), then Actions > Release >
  Run workflow (or push the tag).
- Asset names are a contract with `UpdateChecker`: `NextPad-<ver>-windows-x64.msi`, `-windows-x64-portable.zip`,
  `-macos-arm64.dmg`, `-macos-x64.dmg`, `-linux-amd64.deb`, `-linux-x86_64.rpm`.
- Installers bundle the building JDK: it must be >= 21.0.13.1 (Java4Shell, CVE-2026-114938); package.sh enforces it.
- macOS rejects app versions starting with 0, so 0.x builds get a "1." prefix inside the .dmg only.
- Commits use the GitHub noreply address (repo-local git config); never commit with a personal email.

## Pitfalls

- Settings/session live in `AppPaths.configDir()` (settings.json, session.json, backup/), not java.util.prefs.
  Run test instances with `-Dnextpad.configDir=<scratch dir>` so they never touch the user's real session.

- Use `CodeEditor.visibleLineRange()` + `getParagraphBoundsOnScreen(line)` for overlays: `getVisibleParagraphs()`
  goes stale after the editor is re-parented (e.g. into the preview split).
- Editor font: bundled JetBrains Mono (`resources/fonts`, OFL) or `Settings.editorFont`. Measure text with
  `CodeEditor.editorFont()`, never a hard-coded family (column selection, gutter and badges must match).
- The editor holds text with LF line ends only; `Document.fromFileText` remembers CRLF and `getContentForSave()` restores it.
  Always save via `getContentForSave()`.
- Write files with `Document.getFileContent()` (via `writeDocument`): it encrypts secure notes. A secure note's
  text must never reach disk, a backup or a WebView preview; a locked note's `getContent()` is empty.
- Line styles are set in one place (`TaskList.restyle`, which overlays `SpecialChars`); another `setStyleSpans`
  elsewhere would wipe the control-character badges and whitespace marks.

- JavaFX `ComboBox`/`ColorPicker.setValue` does not fire `onAction`; listen to `valueProperty` instead.
- JavaFX WebView lays out `width="100%"` SVGs badly; mermaid SVGs get explicit sizes (see preview.html).
- `Dialog.showAndWait` is not allowed inside animation callbacks.
- On Windows, keep shell scripts LF (`.gitattributes`), or bash on CI fails.

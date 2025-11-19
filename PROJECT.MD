NextPad – Specification Document (Java 21 + JavaFX)

Version: 1.0
Author: Y.G.
Target Platform: macOS, Windows, Linux
Technology: Java 21, JavaFX 21
Goal: Notepad++ tarzında hafif, hızlı, basit ama genişletilebilir bir masaüstü metin editörü.

1. Overview

NextPad is a lightweight, cross-platform desktop text editor built with Java 21 and JavaFX.
The goal is to provide a fast, minimal, and plugin-extensible alternative to Notepad++ for macOS users while remaining fully portable across Windows and Linux.

The app focuses on simplicity, performance, and extensibility.

Core pillars:

Fast startup (<300ms).

Lightweight memory usage (<150MB baseline).

Tabbed document editing.

Syntax highlighting for major languages.

Plugin system (Java-based).

Portable configuration files.

Simple and clean UI.

2. Non-Goals

Full IDE capabilities (no debugging, refactoring, LSP for now).

Heavy tooling like VSCode or IntelliJ-level complexity.

Cloud sync (may be added later).

Custom UI framework; only JavaFX.

3. Core Requirements
3.1 Functional Requirements
3.1.1 Text Editing

Create new file

Open file

Save

Save As

Auto-detect file encoding

Change encoding (UTF-8, ISO-8859-9, Windows-1254, UTF-16 etc.)

Undo/Redo

Cut/Copy/Paste

Line numbers

Auto-indent

Trim trailing spaces

Convert tabs to spaces / spaces to tabs

3.1.2 Tabs

Multiple open documents

Close tab

Close all / close others

Dirty indicator (●)

Drag & drop tab reordering

3.1.3 Syntax Highlighting

Use a JavaFX code editor component such as RichTextFX or custom implementation.

Supported languages (v1):

JSON

XML

YAML

Java

JavaScript

HTML/CSS

SQL

Python

Plain text

Features:

Language auto-detection by file extension

Manual override through menu

Basic code folding (optional)

3.1.4 Search & Replace

Find (CTRL+F / CMD+F)

Replace (CTRL+H)

Regex support

Match case / whole word

Highlight all matches

3.1.5 Settings

Font family

Font size

Theme (Light, Dark, Midnight)

Tab size

Soft wrap toggle

Indentation rules

Auto-save toggle (off by default)

Settings stored in:

~/.nextpad/config.json

3.1.6 Status Bar

Cursor position (line:column)

Encoding

File type

Line endings (LF/CRLF)

Document size

3.1.7 Line Ending Support

Unix (LF)

Windows (CRLF)

Convert between them

3.1.8 Plugin System

Plugins written in Java and loaded at runtime from:

~/.nextpad/plugins


Plugin capabilities:

Add menu items

Add sidebar panels

Access editor content

Register syntax highlighters

Run transformations on text

Plugin descriptor example (plugin.json):

{
  "id": "com.example.jsonformatter",
  "name": "JSON Formatter",
  "version": "1.0",
  "entrypoint": "com.example.JsonFormatterPlugin"
}

3.1.9 File History

Recent files list (max 20)

Persistent session restore

3.1.10 Cross-Platform Packaging

macOS → .dmg + .pkg

Windows → .exe or .msi

Linux → .deb + .AppImage

Using Java jpackage.

4. Non-Functional Requirements
Performance

Startup < 300ms

Open a 2MB file < 150ms

Editor typing latency < 5ms

Low CPU usage on idle

Memory

Idle baseline < 150MB

Load 10 tabs < 350MB

Reliability

Auto-recovery crash session

Corruption-safe writes (atomic write temp file method)

Usability

Minimal UI, intuitive menus

macOS-native shortcuts (CMD)

Windows/Linux standard shortcuts (CTRL)

5. System Architecture
5.1 Layered Architecture
+---------------------------+
|         UI Layer          |
| (JavaFX, RichTextFX etc.) |
+---------------------------+
|      Application Core     |
|  Tab Manager, Editor API  |
+---------------------------+
|     Plugin Framework      |
+---------------------------+
|  File I/O, Encoding, CFG  |
+---------------------------+

5.2 Modules
1. nextpad-core

Tab manager

Document model

Syntax management

Search engine

Preferences

2. nextpad-ui

JavaFX screens

Menus

Dialogs

Editor controls

3. nextpad-plugins

Plugin API

Plugin loader

Reflection-based injection

4. nextpad-launcher

Main class

jpackage config

6. User Interface Specification
6.1 Window Layout
-------------------------------------------------
 MenuBar (File / Edit / Search / View / Tools / Help)
-------------------------------------------------
 TabBar: [File1.txt] [File2.json] [+]
-------------------------------------------------
 Editor Area (RichTextFX)
    - Line numbers
    - Syntax highlighting
-------------------------------------------------
 Status Bar
   Line:Col | UTF-8 | LF | JSON | 12KB
-------------------------------------------------

6.2 Themes
Light Theme

White background

Gray gutter

Blue accents

Dark Theme

#1E1E1E background

#252526 gutter

High-contrast syntax

Midnight

Almost-black background

Neon syntax colors

7. Plugin API Specification
7.1 Plugin Entry Interface
public interface NextPadPlugin {
    void onLoad(EditorContext ctx);
    void onUnload();
}

7.2 EditorContext Capabilities
public interface EditorContext {
    String getText();
    void setText(String text);
    void addMenuItem(String path, Runnable action);
    void addSidebar(Node node);
}

7.3 Example Plugin: JSON Formatter

Adds Tools → “Format JSON”

Parses editor content

Pretty-prints JSON

8. Packaging, Distribution & Update System

Use jpackage to generate native installers

Auto-update planned for v1.2 via simple JSON release manifest

Versioning: Semantic Versioning (SemVer)

9. Roadmap
v1.0 (MVP)

Core text editor

Tabs

Syntax highlighting

Search/replace

Settings

Dark theme

v1.1

Plugin system

JSON Format plugin

YAML/SQL/HTML/CSS improvements

v1.2

Auto-update

Code folding

Git integration (optional)

10. Risks & Mitigations
Risk	Mitigation
JavaFX RichTextFX performance on huge files	Lazy rendering, virtualized scroll
Plugin system security	Sandboxing (ClassLoader isolation)
macOS signing issues	Hardened runtime + Developer ID
Large memory usage	Offload unused documents to disk
11. Success Criteria

Runs on macOS without Rosetta

Opens 10+ tabs smoothly

No lag on editing

Usability on par with Notepad++ for core tasks

Starts faster than VS Code

12. Appendix
12.1 File Extensions

.txt, .json, .xml, .sql, .yml, .html, .css, .js, .java, .py

12.2 Encoding Map

UTF-8 (default)

ISO-8859-1

Windows-1254

UTF-16 LE/BE
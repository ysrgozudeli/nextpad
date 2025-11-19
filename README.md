# NextPad

A lightweight, cross-platform text editor like Notepad++, built with Java 21 and JavaFX 21.

## Features

### MVP (v1.0) - Current
- **File Management**
  - Create new files
  - Open existing files (with file type filters)
  - Save and Save As functionality
  - Multiple file tabs
  - Auto-detect file encoding and language

- **Code Editor**
  - **Line numbers displayed on the left**
  - Syntax-aware language detection (Java, JavaScript, Python, JSON, XML, YAML, HTML, CSS, SQL)
  - Tab indentation (4 spaces)
  - Monospace font (Consolas, Courier New, Monaco)
  - Clean, readable interface

- **Status Bar**
  - Real-time cursor position (line:column)
  - File encoding display (UTF-8, etc.)
  - Line ending type (LF/CRLF)
  - Current language
  - File size

- **User Interface**
  - Menu bar (File, Edit, Search, View, Tools, Help)
  - Tab bar for multiple documents
  - Close tabs individually
  - Modified indicator (● bullet) on unsaved files

## Requirements

- Java 21 or higher
- Maven 3.6+ (for building)

## How to Run

### Option 1: Using Maven (Development)
```bash
# From the project root directory
cd nextpad-launcher
mvn javafx:run
```

### Option 2: Build and Run JAR
```bash
# Build the project
mvn clean install

# Run the application
cd nextpad-launcher
mvn javafx:run
```

## Project Structure

```
nextpad/
├── nextpad-core/          # Core functionality
│   ├── document/          # Document model, Language enum
│   ├── tab/               # Tab manager
│   └── config/            # Preferences and settings
├── nextpad-plugins/       # Plugin system
│   ├── api/               # Plugin API interfaces
│   └── loader/            # Plugin loader
├── nextpad-ui/            # JavaFX UI components
│   ├── editor/            # Code editor (RichTextFX)
│   ├── tabs/              # Tab pane management
│   ├── statusbar/         # Status bar component
│   └── menu/              # Application menu
└── nextpad-launcher/      # Main application entry point
```

## Usage

### File Operations
- **New File**: `Ctrl+N` or File → New
- **Open File**: `Ctrl+O` or File → Open
- **Save**: `Ctrl+S` or File → Save
- **Save As**: `Ctrl+Shift+S` or File → Save As
- **Close Tab**: `Ctrl+W` or File → Close Tab
- **Exit**: `Alt+F4` or File → Exit

### Editor Features
- **Line Numbers**: Automatically displayed on the left side
- **Tab Key**: Inserts 4 spaces
- **Cursor Position**: Shown in status bar (bottom-left)
- **Auto-detect Language**: Based on file extension

### Supported File Types
- Plain Text (`.txt`)
- Java (`.java`)
- JavaScript (`.js`)
- JSON (`.json`)
- XML (`.xml`)
- YAML (`.yml`, `.yaml`)
- HTML (`.html`, `.htm`)
- CSS (`.css`)
- SQL (`.sql`)
- Python (`.py`)

## Configuration

Configuration files are stored in:
- `~/.nextpad/config.json` (Settings)
- `~/.nextpad/plugins/` (Plugin directory)

## Roadmap

### v1.1 (Planned)
- Plugin system implementation
- Search & Replace functionality
- Settings dialog
- Theme support (Light, Dark, Midnight)

### v1.2 (Planned)
- Auto-update system
- Code folding
- Syntax highlighting
- Git integration (optional)

## Development

### Building
```bash
mvn clean install
```

### Running Tests
```bash
mvn test
```

### Module Dependencies
- **nextpad-core**: Foundation module (no dependencies)
- **nextpad-plugins**: Depends on nextpad-core
- **nextpad-ui**: Depends on nextpad-core and nextpad-plugins
- **nextpad-launcher**: Depends on all modules

## Technologies

- **Java 21**: Latest LTS version
- **JavaFX 21**: UI framework
- **RichTextFX 0.11.2**: Code editor component with line numbers
- **Jackson 2.16.1**: JSON processing
- **Maven**: Build tool

## License

See LICENSE file for details.

## Author

Y.G. - 2024

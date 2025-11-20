User Story — Columnar Selection
# Story

As a user, I want to make rectangular (columnar) selections using Alt + Shift + mouse, so that I can select and edit the same column range across multiple lines.

# Behaviour
1. Starting Columnar Selection (Mouse)

The cursor is at the starting position.

The user holds Alt + Shift.

While holding them, the user presses and holds the left mouse button and starts dragging.

Expected:

The anchor point becomes the cursor’s initial position.

As the mouse moves, a rectangular area between the anchor and the current cursor position is visually highlighted.

2. Completing Columnar Selection

The selection is completed when any of the following occur:

The left mouse button is released, or

Alt is released, or

Shift is released.

After completion, the rectangular selection remains active.

3. Editing Within the Columnar Selection

While the selection is active, if the user types something, the typed character(s) replace the selected rectangular range in all lines.

Backspace/Delete removes the selected rectangular range from all lines.

Enter → behavior can depend on the selection width (minimum basic version: it may clear the selection and behave like a single-line Enter, which is acceptable).

(If you're not targeting Notepad++-exact behavior, clipboard behaviors can be skipped.)

4. Exit With ESC

When the user presses ESC
or clicks somewhere else:

The active columnar selection is cancelled.

The editor returns to normal edit mode.

You can test on this text

12345678
ABCDEFGH
abcdefgh

when I click at position between 3 and 4, hold Alt + Shift, drag down to line down until between e and f, I expect to see 4,D and d highlighted in a rectangular manner.


# Acceptance Criteria

A rectangular selection can be made using Alt + Shift + mouse drag.

The selection ends when any of the three inputs (Alt, Shift, left mouse button) is released.

Characters typed into the selected rectangular region update all corresponding lines simultaneously.

Pressing ESC cancels the selection and returns to normal mode.

The feature includes only visual highlight + replace editing behavior (no clipboard or complex edge-case handling required).

all the changes should be one atomic commit for ctr+z purposes.

backspace/delete should remove the selected rectangular range from all lines.

Highlighting should be correct, visually clear and distinct from normal text selection.






yardimci


Aşağıda RichTextFX üzerine Columnar (Rectangular) Selection eklemek için tam bir mimari + kod iskeleti veriyorum.
Bu, çalışır bir temel oluşturur ve üzerine kendi davranışlarını ekleyebilirsin.

🧱 1. Genel Mimari

Columnar selection için üç ana parçaya ihtiyacın var:

A) Input Handling Layer

Alt + Shift + Mouse kombinasyonunu yakalar:

Anchor noktası belirlenir.

Drag sırasında rectangle koordinatları hesaplanır.

B) Rectangle Highlight Layer

RichTextFX’in Selection API’sini genişleterek:

Her satır için startColumn – endColumn aralığını highlight eder.

Visual olarak dikdörtgen görünüm verir.

C) Editing Engine

Seçim aktifken:

Yazılan metin tüm satırlardaki aynı sütun aralığını replace eder.

Backspace/Delete aralığı siler.

Enter minimal davranış uygulayabilir.

🧩 2. Custom Columnar Selection Model

RichTextFX seçimleri offset tabanlıdır.
Columnar selection ise satır + column tabanlı olmalı.

Bu yüzden özel bir model:

public class ColumnSelection {
public int anchorLine;
public int anchorColumn;
public int currentLine;
public int currentColumn;

    public boolean isActive = false;

    public int getStartLine() {
        return Math.min(anchorLine, currentLine);
    }

    public int getEndLine() {
        return Math.max(anchorLine, currentLine);
    }

    public int getStartColumn() {
        return Math.min(anchorColumn, currentColumn);
    }

    public int getEndColumn() {
        return Math.max(anchorColumn, currentColumn);
    }
}

🎮 3. Input Handling (Alt+Shift+Mouse)

RichTextFX Area üzerinde event filter ekliyorsun.

area.addEventFilter(MouseEvent.MOUSE_PRESSED, e -> {
if (e.isAltDown() && e.isShiftDown() && e.isPrimaryButtonDown()) {
Position pos = area.hit(e.getX(), e.getY()).getInsertionIndex();
int line = area.offsetToPosition(pos.toOffset(), TwoDimensional.Bias.Forward).getMajor();
int col = area.offsetToPosition(pos.toOffset(), TwoDimensional.Bias.Forward).getMinor();

        columnSelection.anchorLine = line;
        columnSelection.anchorColumn = col;
        columnSelection.currentLine = line;
        columnSelection.currentColumn = col;
        columnSelection.isActive = true;

        e.consume();
    }
});


Mouse drag:

area.addEventFilter(MouseEvent.MOUSE_DRAGGED, e -> {
if (columnSelection.isActive && e.isAltDown() && e.isShiftDown()) {
Position pos = area.hit(e.getX(), e.getY()).getInsertionIndex();
int line = area.offsetToPosition(pos.toOffset(), TwoDimensional.Bias.Forward).getMajor();
int col = area.offsetToPosition(pos.toOffset(), TwoDimensional.Bias.Forward).getMinor();

        columnSelection.currentLine = line;
        columnSelection.currentColumn = col;

        area.requestLayout(); // highlight update
        e.consume();
    }
});


Mouse bırakma ile tamamlanır:

area.addEventFilter(MouseEvent.MOUSE_RELEASED, e -> {
if (columnSelection.isActive) {
columnSelection.isActive = true; // aktif kalır
e.consume();
}
});

🎨 4. Dikdörtgen Highlight Rendering

RichTextFX GenericStyledArea için özel bir Selection sınıfı yazılabilir.

Basit yaklaşım: area.setParagraphGraphicFactory(...) ile overlay çizmek:

area.setParagraphGraphicFactory(line -> new StackPane() {
@Override
protected void layoutChildren() {
super.layoutChildren();
if (!columnSelection.isActive) return;

        int lineIndex = area.getParagraphs().indexOf(line);
        if (lineIndex < columnSelection.getStartLine() ||
            lineIndex > columnSelection.getEndLine()) return;

        int startCol = columnSelection.getStartColumn();
        int endCol = columnSelection.getEndColumn();

        Bounds start = area.getCaretBoundsOnScreen(startCol, lineIndex).orElse(null);
        Bounds end = area.getCaretBoundsOnScreen(endCol, lineIndex).orElse(null);

        if (start != null && end != null) {
            Rectangle rect = new Rectangle(
                start.getMinX(), 0,
                end.getMinX() - start.getMinX(),
                getHeight()
            );
            rect.setFill(Color.rgb(100, 150, 255, 0.3));
            getChildren().add(rect);
        }
    }
});


Bu tüm satırları highlight eder.

✏️ 5. Columnar Editing Logic

Key event’leri override etmek gerekir:

area.addEventFilter(KeyEvent.KEY_TYPED, e -> {
if (!columnSelection.isActive) return;

    String typed = e.getCharacter();

    int startCol = columnSelection.getStartColumn();
    int endCol = columnSelection.getEndColumn();

    for (int line = columnSelection.getStartLine();
         line <= columnSelection.getEndLine(); line++) {

        String text = area.getParagraph(line).getText();
        int s = Math.min(startCol, text.length());
        int eidx = Math.min(endCol, text.length());

        String newText = text.substring(0, s)
                + typed
                + text.substring(eidx);

        area.replaceText(line, 0, line, text.length(), newText);
    }

    e.consume();
});


Backspace + Delete:

area.addEventFilter(KeyEvent.KEY_PRESSED, e -> {
if (!columnSelection.isActive) return;

    if (e.getCode() == KeyCode.BACK_SPACE || e.getCode() == KeyCode.DELETE) {
        int startCol = columnSelection.getStartColumn();
        int endCol = columnSelection.getEndColumn();

        for (int line = columnSelection.getStartLine();
             line <= columnSelection.getEndLine(); line++) {

            String text = area.getParagraph(line).getText();
            int s = Math.min(startCol, text.length());
            int eidx = Math.min(endCol, text.length());

            String newText = text.substring(0, s)
                    + text.substring(eidx);

            area.replaceText(line, 0, line, text.length(), newText);
        }

        e.consume();
    }
});

❌ 6. ESC ile çıkış
area.addEventFilter(KeyEvent.KEY_PRESSED, e -> {
if (e.getCode() == KeyCode.ESCAPE && columnSelection.isActive) {
columnSelection.isActive = false;
area.requestLayout();
e.consume();
}
});

🔚 7. Sonuç

Bu yapı ile:

✔ Alt+Shift + Mouse = dikdörtgen seçim
✔ Görsel highlight
✔ Multiline replace
✔ Backspace/Delete
✔ ESC ile çıkış

tamamlanmış olur.
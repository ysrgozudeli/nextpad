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



# Acceptance Criteria

A rectangular selection can be made using Alt + Shift + mouse drag.

The selection ends when any of the three inputs (Alt, Shift, left mouse button) is released.

Characters typed into the selected rectangular region update all corresponding lines simultaneously.

Pressing ESC cancels the selection and returns to normal mode.

The feature includes only visual highlight + replace editing behavior (no clipboard or complex edge-case handling required).
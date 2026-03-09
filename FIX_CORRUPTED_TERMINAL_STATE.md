# Fix Corrupted Terminal State

## Problem

Interactive terminal programs (e.g., `htop`, `fish` shell, `vim`, TUI applications) sometimes
leave corrupted/garbled display output in Terminator. The symptom is overlapping or leftover
text from previous lines that should have been erased, resulting in unreadable output. This is
visible as fragments of old text bleeding through where the screen should have been cleared and
redrawn.

See `badterminalstate.png` for an example of the rendering corruption.

## Root Cause Analysis

The corruption was caused by missing CSI (Control Sequence Introducer) escape sequence handlers
in `CSIEscapeAction.java`. Interactive programs rely heavily on these sequences to manipulate
the terminal display, and when Terminator didn't implement them, the erase/insert operations
were silently ignored, leaving stale text on screen.

### Key files involved

- `terminator/src/terminator/terminal/escape/CSIEscapeAction.java` — Parses and dispatches CSI
  escape sequences (e.g., `ESC [ ... X`, `ESC [ ... @`).
- `terminator/src/terminator/model/TerminalModel.java` — Implements the terminal model operations
  that CSI sequences map to (cursor movement, text insertion/deletion, erasing).
- `terminator/src/terminator/model/TextLine.java` — Represents a single line of terminal text
  with associated style information. Provides low-level text mutation (write, insert, kill).
- `terminator/src/terminator/terminal/TerminalControl.java` — Ties together the PTY process
  reader/writer threads and character processing pipeline.

## Changes Made (commit 081ee06)

### 1. Added `CSI Ps X` — ECH (Erase Characters)

**What it does:** Replaces `count` characters at the cursor position with spaces, without moving
the cursor. This is distinct from Delete Characters (`CSI Ps P`), which removes characters and
shifts text left.

**Why it matters:** Programs like `htop`, `fish`, and many TUI frameworks use ECH to blank out
portions of a line before redrawing. Without it, old text remains visible underneath new content.

**Implementation:**
- `CSIEscapeAction.java`: Added case `'X'` dispatching to `eraseCharacters()`.
- `TerminalModel.java`: Added `eraseCharacters(int count)` method that overwrites characters at
  the cursor with spaces using the current style (for Background Color Erase / BCE compliance).

### 2. Added `CSI Ps @` — ICH (Insert Characters)

**What it does:** Inserts `count` blank characters at the cursor position, shifting existing text
to the right. Text pushed beyond the right margin is discarded.

**Why it matters:** Used by line editors and interactive programs when inserting text in the
middle of a line.

**Implementation:**
- `CSIEscapeAction.java`: Added case `'@'` dispatching to `insertCharacters()`.
- `TerminalModel.java`: Added `insertCharacters(int count)` method that inserts blanks and trims
  the line to screen width.

### 3. Added `CSI Ps b` — REP (Repeat Preceding Character)

**What it does:** Repeats the most recently printed graphic character `count` times.

**Why it matters:** Some terminal programs use REP for efficient drawing, avoiding sending the
same character repeatedly over the wire.

**Implementation:**
- `CSIEscapeAction.java`: Added case `'b'` dispatching to `repeatPrecedingCharacter()`.
- `TerminalModel.java`: Added `repeatPrecedingCharacter(int count)` method that reads the
  character and style just before the cursor and writes `count` copies, then advances the cursor.

### 4. Improved BCE in `killHorizontally()` for `CSI 2 K` (Erase Entire Line)

**What it does:** When erasing the entire line (`CSI 2 K`, i.e., `fromStart=true, toEnd=true`),
the previous code took the `toEnd` branch which only killed text from position 0 but didn't
fill the area before the cursor with spaces using the current style.

**Why it matters:** Programs that set a background color and then erase the entire line expect
the erased region to take on that background color (BCE). The old code path didn't handle the
combined `fromStart + toEnd` case correctly.

**Implementation:**
- `TerminalModel.java`: Split the `killHorizontally()` logic into three distinct branches:
  `!toEnd` (erase from start to cursor), `fromStart && toEnd` (erase entire line), and
  `toEnd` only (erase from cursor to end). The entire-line case now properly fills with
  spaces using `currentStyle` before killing remaining text.

## Potential Further Work

If display corruption persists after these changes, investigate:

1. **DECSTBM interaction with erase sequences** — Some programs set scrolling regions
   (`CSI Ps ; Ps r`) and then use erase sequences. Verify that erase operations respect
   scrolling region boundaries correctly.

2. **Wide character (CJK) handling** — Double-width characters may cause off-by-one issues
   in erase/insert character counts.

3. **Missing `CSI Ps S` / `CSI Ps T` edge cases** — Scroll up/down within scrolling regions
   may have edge cases with the first/last line boundaries.

4. **`CSI ? Ps J` (DECSED) and `CSI ? Ps K` (DECSEL)** — Selective erase sequences that
   only erase characters not protected by DECSCA. These are rare but some programs use them.

5. **Insert mode (`CSI 4 h`)** — Verify that insert mode interacts correctly with the new
   ICH implementation and with normal character output.

6. **`CSI Ps L` (Insert Lines) / `CSI Ps M` (Delete Lines)** — These exist but should be
   verified for correctness at scrolling region boundaries.

7. **Logging/debugging** — Enable `SHOW_ASCII_RENDITION` in `TerminalControl.java` or add
   logging to `CSIEscapeAction.processSequence()` to capture unhandled sequences from
   programs that still exhibit corruption.

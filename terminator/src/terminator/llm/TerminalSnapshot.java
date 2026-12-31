package terminator.llm;

import java.awt.image.BufferedImage;
import java.util.*;
import org.jessies.test.*;
import terminator.graphics.*;
import terminator.model.*;
import terminator.view.*;

/**
 * An immutable copy of the terminal text an LLM request needs, so the request can be
 * processed off the event dispatch thread while the terminal carries on changing.
 *
 * @param lines the context lines, oldest first, cleaned up and within the character budget: the whole terminal, or just the selection
 * @param cursorLine the full text of the line the cursor is on
 * @param cursorColumn the cursor's column on that line (may be beyond the end of the text)
 * @param alternateBuffer whether a full-screen application (vim, less, top) is using the alternate buffer
 * @param title the terminal's title, often "user@host: cwd" when set by the remote shell
 * @param width the terminal width in columns
 * @param selectionOnly whether lines are just the text the user selected, rather than the terminal's contents
 * @param workingContext what the user has said they're working on in this tab ("" if nothing)
 * @param images decoded images currently visible in the terminal
 */
public record TerminalSnapshot(List<String> lines, String cursorLine, int cursorColumn, boolean alternateBuffer, String title, int width, boolean selectionOnly, String workingContext, List<CapturedImage> images) {
    /** A decoded image from a placement currently visible in the terminal. */
    public record CapturedImage(BufferedImage image) {
        public CapturedImage {
            Objects.requireNonNull(image, "image");
        }
    }
    
    public TerminalSnapshot {
        images = List.copyOf(Objects.requireNonNullElse(images, List.of()));
    }
    /**
     * Captures a snapshot of the given model. Must be called on the event dispatch thread,
     * which is where the model is modified.
     *
     * @param selectedText the text selected in the terminal, which is used instead of its contents if it isn't blank
     */
    public static TerminalSnapshot capture(TerminalModel model, String title, String selectedText, String workingContext, int characterBudget) {
        return capture(model, null, title, selectedText, workingContext, characterBudget, false);
    }
    
    public static TerminalSnapshot capture(TerminalModel model, TerminalView view, String title, String selectedText, String workingContext, int characterBudget, boolean includeImages) {
        if (!java.awt.EventQueue.isDispatchThread()) {
            throw new IllegalStateException("TerminalSnapshot.capture must be called on the event dispatch thread");
        }
        // In the alternate buffer, the lines before the display area are the scrollback of the
        // underlying shell, which isn't what the user is looking at.
        boolean alternateBuffer = model.usingAlternateBuffer();
        int firstLine = alternateBuffer ? Math.max(0, model.getFirstDisplayLine()) : 0;
        ArrayList<String> rawLines = new ArrayList<>();
        for (int i = firstLine; i < model.getLineCount(); ++i) {
            rawLines.add(model.getTextLine(i).getString());
        }
        Location cursor = model.getCursorPosition();
        int cursorLineIndex = cursor.getLineIndex() - firstLine;
        String cursorLine = (cursorLineIndex >= 0 && cursorLineIndex < rawLines.size()) ? rawLines.get(cursorLineIndex) : "";
        TerminalSnapshot snapshot = fromLines(rawLines, cursorLine, cursor.getCharOffset(), alternateBuffer, title, model.getWidth(), characterBudget);
        if (includeImages && view != null) {
            snapshot = snapshot.withImages(captureVisibleImages(model, view));
        }
        if (!selectedText.isBlank()) {
            snapshot = snapshot.withSelection(selectedText, characterBudget);
        }
        return snapshot.withWorkingContext(workingContext);
    }
    
    /**
     * Returns decoded images whose placements currently intersect the viewport, in placement order,
     * deduplicated by image id. Must be called on the event dispatch thread.
     */
    static List<CapturedImage> captureVisibleImages(TerminalModel model, TerminalView view) {
        if (view.getViewport() == null) {
            return List.of();
        }
        int firstVisibleLine = view.getFirstVisibleLine();
        int lastVisibleLine = view.getLastVisibleLine();
        if (lastVisibleLine < firstVisibleLine) {
            int swap = firstVisibleLine;
            firstVisibleLine = lastVisibleLine;
            lastVisibleLine = swap;
        }
        ArrayList<CapturedImage> result = new ArrayList<>();
        HashSet<Long> seenImageIds = new HashSet<>();
        GraphicsStore store = model.getGraphicsStore();
        for (GraphicPlacement placement : store.getPlacements()) {
            if (placement.alternateScreen != model.usingAlternateBuffer()) {
                continue;
            }
            int lineIndex = model.getGraphicsLineIndex(placement.anchorLine);
            if (lineIndex < 0) {
                continue;
            }
            int top = lineIndex;
            int bottom = lineIndex + Math.max(1, placement.cellRows) - 1;
            if (bottom < firstVisibleLine || top > lastVisibleLine) {
                continue;
            }
            if (!seenImageIds.add(placement.imageId)) {
                continue;
            }
            GraphicImage image = store.getImage(placement.imageId);
            if (image != null && image.image != null) {
                result.add(new CapturedImage(image.image));
                if (result.size() >= 4) {
                    break;
                }
            }
        }
        return List.copyOf(result);
    }

    /**
     * Builds a snapshot from raw lines (oldest first), keeping the most recent lines that fit within
     * characterBudget (counting a newline per line). The most recent lines are the visible screen,
     * so they're always kept in preference to scrollback; if the screen alone exceeds the budget,
     * its oldest lines are dropped.
     */
    static TerminalSnapshot fromLines(List<String> rawLines, String cursorLine, int cursorColumn, boolean alternateBuffer, String title, int width, int characterBudget) {
        List<String> cleaned = collapseBlankLines(dropTrailingBlankLines(stripTrailingWhitespace(rawLines)));
        return new TerminalSnapshot(keepMostRecent(cleaned, characterBudget), cursorLine, cursorColumn, alternateBuffer, Objects.requireNonNullElse(title, ""), width, false, "", List.of());
    }

    /**
     * Returns a copy of this snapshot whose lines are just the selected text, cleaned up and within the budget in the same way.
     * The cursor line is kept, so a request typed there is still found.
     */
    public TerminalSnapshot withSelection(String selectedText, int characterBudget) {
        List<String> cleaned = collapseBlankLines(dropTrailingBlankLines(stripTrailingWhitespace(Arrays.asList(selectedText.split("\n", -1)))));
        return new TerminalSnapshot(keepMostRecent(cleaned, characterBudget), cursorLine, cursorColumn, alternateBuffer, title, width, true, workingContext, images);
    }

    public TerminalSnapshot withWorkingContext(String newWorkingContext) {
        return new TerminalSnapshot(lines, cursorLine, cursorColumn, alternateBuffer, title, width, selectionOnly, Objects.requireNonNullElse(newWorkingContext, "").strip(), images);
    }
    
    public TerminalSnapshot withImages(List<CapturedImage> newImages) {
        return new TerminalSnapshot(lines, cursorLine, cursorColumn, alternateBuffer, title, width, selectionOnly, workingContext, newImages);
    }
    
    /**
     * Returns a copy of this snapshot with its lines trimmed to a smaller budget, for when
     * something else (such as the user's context) needs part of the budget.
     */
    public TerminalSnapshot withBudget(int characterBudget) {
        return new TerminalSnapshot(keepMostRecent(lines, characterBudget), cursorLine, cursorColumn, alternateBuffer, title, width, selectionOnly, workingContext, images);
    }
    
    private static List<String> keepMostRecent(List<String> cleaned, int characterBudget) {
        ArrayDeque<String> kept = new ArrayDeque<>();
        int remaining = characterBudget;
        for (int i = cleaned.size() - 1; i >= 0 && remaining > 0; --i) {
            String line = cleaned.get(i);
            int cost = line.length() + 1;
            if (cost > remaining) {
                if (kept.isEmpty()) {
                    // A single enormous line: keep its end, which is nearest the cursor.
                    kept.addFirst(line.substring(line.length() - (remaining - 1)));
                }
                break;
            }
            kept.addFirst(line);
            remaining -= cost;
        }
        return List.copyOf(kept);
    }

    /**
     * Returns the context lines as a single string.
     */
    public String text() {
        return String.join("\n", lines);
    }

    private static List<String> stripTrailingWhitespace(List<String> lines) {
        return lines.stream().map(String::stripTrailing).toList();
    }

    private static List<String> dropTrailingBlankLines(List<String> lines) {
        int end = lines.size();
        while (end > 0 && lines.get(end - 1).isEmpty()) {
            --end;
        }
        return lines.subList(0, end);
    }

    // Full-screen redraws and "clear" leave long runs of blank lines that are just noise.
    private static List<String> collapseBlankLines(List<String> lines) {
        ArrayList<String> result = new ArrayList<>();
        int blankRun = 0;
        for (String line : lines) {
            blankRun = line.isEmpty() ? blankRun + 1 : 0;
            if (blankRun <= 2) {
                result.add(line);
            }
        }
        return result;
    }

    @Test private static void testCleanUp() {
        List<String> raw = List.of("a  ", "", "", "", "", "b\t", "", "  ");
        TerminalSnapshot snapshot = fromLines(raw, "b", 1, false, null, 80, 1000);
        Assert.equals(snapshot.lines(), List.of("a", "", "", "b"));
        Assert.equals(snapshot.text(), "a\n\n\nb");
        Assert.equals(snapshot.title(), "");
    }

    @Test private static void testBudgetKeepsMostRecentLines() {
        List<String> raw = List.of("oldest", "older", "recent", "$ # help");
        // "recent\n" (7) + "$ # help\n" (9) = 16; "older\n" would need 6 more.
        Assert.equals(fromLines(raw, "$ # help", 8, false, "", 80, 20).lines(), List.of("recent", "$ # help"));
        Assert.equals(fromLines(raw, "$ # help", 8, false, "", 80, 22).lines(), List.of("older", "recent", "$ # help"));
    }

    @Test private static void testWithBudget() {
        TerminalSnapshot snapshot = fromLines(List.of("one", "two", "three"), "three", 5, false, "t", 80, 100);
        Assert.equals(snapshot.withBudget(10).lines(), List.of("two", "three"));
        Assert.equals(snapshot.withBudget(10).title(), "t");
    }
    
    @Test private static void testSelection() {
        TerminalSnapshot snapshot = fromLines(List.of("$ make", "error: foo", "$ # why"), "$ # why", 7, false, "t", 80, 100).withWorkingContext("  Fixing the build\n");
        TerminalSnapshot selected = snapshot.withSelection("error: foo  \n\n", 100);
        Assert.equals(selected.lines(), List.of("error: foo"));
        Assert.equals(selected.selectionOnly(), true);
        Assert.equals(selected.cursorLine(), "$ # why");
        Assert.equals(selected.workingContext(), "Fixing the build");
        Assert.equals(selected.withBudget(5).selectionOnly(), true);
        Assert.equals(snapshot.selectionOnly(), false);
    }

    @Test private static void testBudgetSmallerThanOneLine() {
        TerminalSnapshot snapshot = fromLines(List.of("0123456789"), "", 0, false, "", 80, 5);
        Assert.equals(snapshot.lines(), List.of("6789"));
    }
}

package terminator.view;

import java.awt.*;
import java.util.*;
import java.util.List;
import terminator.*;
import terminator.model.*;

/**
 * The combinations of colors used by the text visible in a terminal, hardest to read first.
 */
final class ScreenColors {
    private static final int MAX_SAMPLE_LENGTH = 40;
    
    /**
     * Text drawn with the same colors: where they come from, and how they look.
     *
     * @param style the style of the first run found, which is drawn like the rest
     * @param sampleText some of that run's text
     * @param characterCount how many visible characters use these colors
     */
    record Entry(Style style, String sampleText, int characterCount) {
        double contrast() {
            return ColorContrast.ratio(style.getDrawnForeground(), style.getDrawnBackground());
        }
    }
    
    // Runs are the same colors if their colors come from the same places and they're dimmed and emboldened alike.
    private record Key(ColorSource foreground, ColorSource background, int intensity) {
    }
    
    private ScreenColors() {
    }
    
    static List<Entry> visibleIn(TerminalView view) {
        TerminalModel model = view.getModel();
        Rectangle visible = view.getVisibleRect();
        Insets insets = view.getInsets();
        int lineHeight = view.getCharUnitSize().height;
        int firstLine = Math.max(0, (visible.y - insets.top) / lineHeight);
        int lastLine = Math.min(model.getLineCount() - 1, (visible.y - insets.top + visible.height - 1) / lineHeight);
        
        LinkedHashMap<Key, Entry> entries = new LinkedHashMap<>();
        for (int lineIndex = firstLine; lineIndex <= lastLine; ++lineIndex) {
            TextLine line = model.getDisplayTextLine(lineIndex);
            for (int start = 0, done; start < line.length(); start = done) {
                done = line.getRunLimit(start, line.length());
                Style style = line.getStyleAt(start);
                String text = line.getSubstring(start, done);
                int characterCount = text.strip().length();
                if (characterCount == 0 || (style.getAttributes() & Style.HIDDEN) != 0) {
                    continue;
                }
                Key key = new Key(style.getDrawnForegroundSource(), style.getDrawnBackgroundSource(), style.getAttributes() & (Style.DIM | Style.BOLD));
                Entry existing = entries.get(key);
                if (existing == null) {
                    entries.put(key, new Entry(style, sampleOf(text), characterCount));
                } else {
                    entries.put(key, new Entry(existing.style(), existing.sampleText(), existing.characterCount() + characterCount));
                }
            }
        }
        ArrayList<Entry> result = new ArrayList<>(entries.values());
        result.sort(Comparator.comparingDouble(Entry::contrast).thenComparing(Comparator.comparingInt(Entry::characterCount).reversed()));
        return result;
    }
    
    /**
     * Returns a short piece of a run's text to show, or "Sample text" if it's all blank.
     */
    static String sampleOf(String text) {
        String stripped = text.strip();
        if (stripped.isEmpty()) {
            return "Sample text";
        }
        return (stripped.length() > MAX_SAMPLE_LENGTH) ? stripped.substring(0, MAX_SAMPLE_LENGTH - 1) + "…" : stripped;
    }
}

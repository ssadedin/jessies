package terminator.view;

import e.gui.*;
import e.util.*;
import java.awt.*;
import java.util.function.*;
import javax.swing.*;
import terminator.*;
import terminator.model.*;

/**
 * Text drawn in the terminal font and colors, for previewing colors in the color dialogs.
 * The colors are looked up whenever it's painted, so repainting it shows the latest changes.
 */
final class ColorSample extends JComponent {
    private static final int PADDING = 6;
    
    private final String text;
    private final Supplier<Color> foreground;
    private final Supplier<Color> background;
    private final int attributes;
    
    /**
     * Shows text as a run of text in the given style is drawn.
     */
    ColorSample(String text, Style style) {
        this(text, style::getDrawnForeground, style::getDrawnBackground, style.getAttributes());
    }
    
    /**
     * Shows text in the given color on the default background.
     */
    ColorSample(String text, Supplier<Color> foreground) {
        this(text, foreground, () -> Terminator.getPreferences().getColor(TerminatorPreferences.BACKGROUND_COLOR), 0);
    }
    
    private ColorSample(String text, Supplier<Color> foreground, Supplier<Color> background, int attributes) {
        this.text = text;
        this.foreground = foreground;
        this.background = background;
        this.attributes = attributes;
        setFont(terminalFont());
    }
    
    Color getSampleForeground() {
        return foreground.get();
    }
    
    Color getSampleBackground() {
        return background.get();
    }
    
    @Override public Dimension getPreferredSize() {
        FontMetrics metrics = getFontMetrics(getFont());
        return new Dimension(metrics.stringWidth(text) + 2 * PADDING, metrics.getHeight() + PADDING);
    }
    
    @Override public Dimension getMinimumSize() {
        return getPreferredSize();
    }
    
    @Override protected void paintComponent(Graphics oldGraphics) {
        Graphics2D g = (Graphics2D) oldGraphics.create();
        try {
            g.setColor(background.get());
            g.fillRect(0, 0, getWidth(), getHeight());
            g.setColor(background.get().darker());
            g.drawRect(0, 0, getWidth() - 1, getHeight() - 1);
            GuiUtilities.setTextAntiAliasing(g, Terminator.getPreferences().getBoolean(TerminatorPreferences.ANTI_ALIAS));
            Font font = getFont();
            if ((attributes & (Style.BOLD | Style.ITALIC)) != 0) {
                font = font.deriveFont(((attributes & Style.BOLD) != 0 ? Font.BOLD : 0) | ((attributes & Style.ITALIC) != 0 ? Font.ITALIC : 0));
            }
            g.setFont(font);
            FontMetrics metrics = g.getFontMetrics();
            g.setColor(foreground.get());
            g.drawString(text, PADDING, (getHeight() - metrics.getHeight()) / 2 + metrics.getAscent());
        } finally {
            g.dispose();
        }
    }
    
    private static Font terminalFont() {
        return Terminator.getPreferences().getFont(TerminatorPreferences.FONT);
    }
}

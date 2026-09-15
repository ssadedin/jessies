package terminator;

import java.awt.Color;
import java.util.*;

public class Palettes {
    /** Tango palette from gnome-terminal 2.24. */
    private static final Color[] TANGO_COLORS = new Color[] {
        new Color(0x2e3436),
        new Color(0xcc0000),
        new Color(0x4e9a06),
        new Color(0xc4a000),
        new Color(0x3465a4),
        new Color(0x75507b),
        new Color(0x06989a),
        new Color(0xd3d7cf),
        new Color(0x555753),
        new Color(0xef2929),
        new Color(0x8ae234),
        new Color(0xfce94f),
        new Color(0x729fcf),
        new Color(0xad7fa8),
        new Color(0x34e2e2),
        new Color(0xeeeeec),
    };
    
    /* Linux palette from gnome-terminal 2.24. */
    private static final Color[] LINUX_COLORS = new Color[] {
        new Color(0x000000),
        new Color(0xaa0000),
        new Color(0x00aa00),
        new Color(0xaa5500),
        new Color(0x0000aa),
        new Color(0xaa00aa),
        new Color(0x00aaaa),
        new Color(0xaaaaaa),
        new Color(0x555555),
        new Color(0xff5555),
        new Color(0x55ff55),
        new Color(0xffff55),
        new Color(0x5555ff),
        new Color(0xff55ff),
        new Color(0x55ffff),
        new Color(0xffffff),
    };
    
    /* XTerm palette from gnome-terminal 2.24. */
    private static final Color[] XTERM_COLORS = new Color[] {
        new Color(0x000000),
        new Color(0xcd0000),
        new Color(0x00cd00),
        new Color(0xcdcd00),
        new Color(0x1e90ff),
        new Color(0xcd00cd),
        new Color(0x00cdcd),
        new Color(0xe5e5e5),
        new Color(0x4c4c4c),
        new Color(0xff0000),
        new Color(0x00ff00),
        new Color(0xffff00),
        new Color(0x4682b4),
        new Color(0xff00ff),
        new Color(0x00ffff),
        new Color(0xffffff),
    };
    
    /* RXVT palette from gnome-terminal 2.24. */
    private static final Color[] RXVT_COLORS = new Color[] {
        new Color(0x000000),
        new Color(0xcd0000),
        new Color(0x00cd00),
        new Color(0xcdcd00),
        new Color(0x0000cd),
        new Color(0xcd00cd),
        new Color(0x00cdcd),
        new Color(0xfaebd7),
        new Color(0x404040),
        new Color(0xff0000),
        new Color(0x00ff00),
        new Color(0xffff00),
        new Color(0x0000ff),
        new Color(0xff00ff),
        new Color(0x00ffff),
        new Color(0xffffff),
    };
    
    /** "ANSI" palette from Terminator. Where did we get this? */
    private static final Color[] ANSI_COLORS = {
        //
        // Normal intensity colors 0-7.
        //
        
        // Color 0: black
        new Color(0x000000),
        // Color 1: red3
        new Color(0xcd0000),
        // Color 2: green3
        new Color(0x00cd00),
        // Color 3: yellow3
        new Color(0xcdcd00),
        // Color 4: blue2
        new Color(0x0000ee),
        // Color 5: magenta3
        new Color(0xcd00cd),
        // Color 6: cyan3
        new Color(0x00cdcd),
        // Color 7: grey90
        new Color(0xe5e5e5),
        
        //
        // Bold variants of colors 0-7.
        // There are xterm-16color and rxvt-16color variants, but I've not seen them used, and don't know of anything that would take advantage of the extra colors (which would require a significantly more complicated terminfo, and support for extra sequences).
        //
        
        // Color 8: gray50
        new Color(0x7f7f7f),
        // Color 9: red
        new Color(0xff0000),
        // Color 10: green
        new Color(0x00ff00),
        // Color 11: yellow
        new Color(0xffff00),
        // Color 12: rgb:5c/5c/ff
        new Color(0x5c5cff),
        // Color 13: magenta
        new Color(0xff00ff),
        // Color 14: cyan
        new Color(0x00ffff),
        // Color 15: white
        new Color(0xffffff),
    };
    
    private static final HashMap<String, Color[]> palettes = new HashMap<>();
    static {
        palettes.put("ANSI", ANSI_COLORS);
        palettes.put("Linux", LINUX_COLORS);
        palettes.put("Rxvt", RXVT_COLORS);
        palettes.put("Tango", TANGO_COLORS);
        palettes.put("XTerm", XTERM_COLORS);
    }
    
    // Above the 16 system colors (which come from one of the arrays above), there are 240 more colors.
    // The magic numbers below are to exactly match xterm's colors.
    private static final Color[] cache = new Color[240];
    static {
        // First is a 6x6x6 color cube.
        for (int r = 0; r < 6; ++r) {
            for (int g = 0; g < 6; ++g) {
                for (int b = 0; b < 6; ++b) {
                    int index = 36*r + 6*g + b;
                    cache[index] =
                        new Color(r > 0 ? (40*r + 55) : 0,
                                  g > 0 ? (40*g + 55) : 0,
                                  b > 0 ? (40*b + 55) : 0);
                }
            }
        }
        // Then a grayscale ramp intentionally leaving out black and white.
        for (int i = 0; i < 24; ++i) {
            int gray = 10*i + 8;
            cache[6*6*6 + i] = new Color(gray, gray, gray);
        }
    }
    
    public static String toString(Color[] colors) {
        for (Map.Entry<String, Color[]> palette : palettes.entrySet()) {
            if (palette.getValue() == colors) {
                return palette.getKey();
            }
        }
        throw new IllegalArgumentException("unknown palette: " + colors);
    }
    
    public static List<String> names() {
        ArrayList<String> result = new ArrayList<>(palettes.keySet());
        Collections.sort(result);
        return Collections.unmodifiableList(result);
    }
    
    public static Color[] fromString(String palette) {
        return palettes.get(palette);
    }
    
    /**
     * The chosen palette with the user's overrides applied, and the overrides themselves.
     * Rebuilt only when the preferences it depends on change, because it's needed for every run of text painted.
     */
    private record Resolved(Color[] basePalette, String paletteOverridesText, String remapsText, ColorOverrides overrides, Color[] palette) {
    }
    
    private static volatile Resolved resolved;
    
    private static Resolved resolved() {
        TerminatorPreferences preferences = Terminator.getPreferences();
        Color[] basePalette = (Color[]) preferences.get(TerminatorPreferences.PALETTE);
        String paletteOverridesText = preferences.getString(TerminatorPreferences.PALETTE_OVERRIDES);
        String remapsText = preferences.getString(TerminatorPreferences.COLOR_REMAPS);
        Resolved current = resolved;
        // The preferences hold on to the same objects until they're changed, so identity is enough (and cheap).
        if (current == null || current.basePalette() != basePalette || current.paletteOverridesText() != paletteOverridesText || current.remapsText() != remapsText) {
            ColorOverrides overrides = ColorOverrides.parse(paletteOverridesText, remapsText);
            current = new Resolved(basePalette, paletteOverridesText, remapsText, overrides, overrides.applyTo(toString(basePalette), basePalette));
            resolved = current;
        }
        return current;
    }
    
    private static Color[] currentPalette() {
        return resolved().palette();
    }
    
    /**
     * Returns the palette the user chose, without their overrides.
     */
    public static Color[] currentBasePalette() {
        return resolved().basePalette();
    }
    
    public static String currentPaletteName() {
        return toString(currentBasePalette());
    }
    
    public static ColorOverrides currentOverrides() {
        return resolved().overrides();
    }
    
    /**
     * Stores new overrides in the preferences, which repaints the terminals.
     */
    public static void setOverrides(ColorOverrides overrides) {
        TerminatorPreferences preferences = Terminator.getPreferences();
        String paletteOverridesText = overrides.encodePaletteOverrides();
        String remapsText = overrides.encodeRemaps();
        if (!paletteOverridesText.equals(preferences.getString(TerminatorPreferences.PALETTE_OVERRIDES))) {
            preferences.put(TerminatorPreferences.PALETTE_OVERRIDES, paletteOverridesText);
        }
        if (!remapsText.equals(preferences.getString(TerminatorPreferences.COLOR_REMAPS))) {
            preferences.put(TerminatorPreferences.COLOR_REMAPS, remapsText);
        }
    }
    
    /**
     * Returns an accessor for the given color. This is then used to retrieve the current color at redraw time.
     */
    public static class Ink {
        private int index;
        private Color fixedColor;
        private String colorSetting;
        
        protected Ink(int index) {
            this.index = index;
        }
        
        protected Ink(Color fixedColor) {
            this.fixedColor = fixedColor;
        }
        
        protected Ink(String colorSetting) {
            this.colorSetting = colorSetting;
        }
        
        public Color get() {
            if (fixedColor != null) return currentOverrides().remapRgb(fixedColor);
            if (colorSetting != null) return Terminator.getPreferences().getColor(colorSetting);
            return getColor(index);
        }
        
        /**
         * Returns the palette index (0-255) this ink uses, or -1 if it's a fixed color or a color setting.
         */
        public int getIndex() {
            return (fixedColor != null || colorSetting != null) ? -1 : index;
        }
        
        /**
         * Returns the 24-bit color this ink was given, before any remapping, or null if it isn't a fixed color.
         */
        public Color getFixedColor() {
            return fixedColor;
        }
        
        /**
         * Returns the preference key this ink follows, such as the default background, or null.
         */
        public String getColorSetting() {
            return colorSetting;
        }
        
        @Override public String toString() {
            return "Ink[" + get() + "]";
        }
    }
    
    public static Ink getInk(int index) {
        return new Ink(index);
    }
    
    public static Ink getFixedInk(Color fixedColor) {
        return new Ink(fixedColor);
    }
    
    public static Ink getBackgroundInk() {
        return new Ink(TerminatorPreferences.BACKGROUND_COLOR);
    }
    
    public static Ink getForegroundInk() {
        return new Ink(TerminatorPreferences.FOREGROUND_COLOR);
    }
    
    /**
     * Returns the color corresponding to 'index' (0-255).
     * 
     * These come from the current palette:
     *     0-  7 normal
     *     8- 15 bright
     * And these come from a fixed table:
     *    16-231 6x6x6 color cube
     *   232-255 grayscale ramp
     * Both include the user's overrides.
     */
    public static Color getColor(int index) {
        Resolved current = resolved();
        return (index < 16) ? current.palette()[index] : current.overrides().indexRemap(index).orElse(cache[index - 16]);
    }
    
    /**
     * Returns the color for 'index' (0-255) without the user's overrides.
     */
    public static Color getOriginalColor(int index) {
        return (index < 16) ? currentBasePalette()[index] : cache[index - 16];
    }
    
    private static final String[] COLOR_NAMES = { "Black", "Red", "Green", "Yellow", "Blue", "Magenta", "Cyan", "White" };
    
    /**
     * Returns a name for palette color 'index' (0-15), such as "Red" or "Bright red".
     */
    public static String nameOf(int index) {
        return (index < 8) ? COLOR_NAMES[index] : "Bright " + COLOR_NAMES[index - 8].toLowerCase(Locale.ROOT);
    }
    
    /**
     * Tries to get a good bold foreground color.
     * This is equivalent to "colorBD" in XTerm, but isn't under the control of the user.
     * This is mainly a historical accident.
     * (But as long as no-one cares, it's quite nice that we automatically choose a good bold color.)
     */
    public static Color getBrightColorFor(Color color) {
        // If the color is one of the "standard" colors, use the corresponding bright variant.
        // We try the user's preferred palette first in case of conflicts.
        for (Color[] palette : new Color[][] { currentPalette(), ANSI_COLORS, LINUX_COLORS, RXVT_COLORS, TANGO_COLORS, XTERM_COLORS }) {
            for (int i = 0; i < 8; ++i) {
                if (color.equals(palette[i])) {
                    return palette[i + 8];
                }
            }
        }
        
        // That didn't work, so try to invent a suitable color.
        // The typical use of boldForegroundColor is to turn off-white into pure white or off-black.
        // One approach might be to use the NTSC or HDTV luminance formula, but it's not obvious that they generalize to other colors.
        // Adjusting each component individually if it's close to full-on or full-off is simple and seems like it might generalize.
        return new Color(adjustForBD(color.getRed()), adjustForBD(color.getGreen()), adjustForBD(color.getBlue()));
    }
    
    private static int adjustForBD(int component) {
        // These limits are somewhat arbitrary "round" hex numbers.
        // 0x11 would be too close to the LCD "blacker than black".
        // The default XTerm normal-intensity and bold blacks differ by 0x30.
        if (component < 0x33) {
            return 0x00;
        } else if (component > 0xcc) {
            return 0xff;
        } else {
            return component;
        }
    }
}

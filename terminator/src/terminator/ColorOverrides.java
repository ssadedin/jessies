package terminator;

import java.awt.Color;
import java.util.*;
import org.jessies.test.*;

/**
 * The user's changes to the colors programs use, stored as two string preferences.
 * Objects of this class are immutable.
 *
 * Palette overrides replace some of the 16 colors of one palette, and are kept per palette:
 * "Tango:1=#ef2929,8=#888a85;ANSI:7=#cccccc".
 *
 * Remaps replace a color programs choose without the palette, whichever palette is in use: one of the
 * 256-color palette's colors above 15, by index, or an exact 24-bit color: "244=#505050,#999999=#666666".
 *
 * Anything that doesn't parse is ignored, so a hand-edited preferences file can't stop the terminal painting.
 */
public final class ColorOverrides {
    public static final ColorOverrides NONE = new ColorOverrides(Map.of(), Map.of(), Map.of());

    private final Map<String, Map<Integer, Color>> paletteOverrides;
    private final Map<Integer, Color> indexRemaps;
    // Keyed by the 24-bit RGB value of the original color.
    private final Map<Integer, Color> rgbRemaps;

    private ColorOverrides(Map<String, Map<Integer, Color>> paletteOverrides, Map<Integer, Color> indexRemaps, Map<Integer, Color> rgbRemaps) {
        this.paletteOverrides = paletteOverrides;
        this.indexRemaps = indexRemaps;
        this.rgbRemaps = rgbRemaps;
    }

    public static ColorOverrides parse(String paletteOverridesText, String remapsText) {
        TreeMap<String, Map<Integer, Color>> palettes = new TreeMap<>();
        for (String paletteText : split(paletteOverridesText, ';')) {
            int colon = paletteText.indexOf(':');
            if (colon <= 0) {
                continue;
            }
            TreeMap<Integer, Color> colors = new TreeMap<>();
            for (String entry : split(paletteText.substring(colon + 1), ',')) {
                String[] keyAndValue = entry.split("=", 2);
                Integer index = (keyAndValue.length == 2) ? parseIndex(keyAndValue[0], 0, 15) : null;
                Color color = (index != null) ? parseColor(keyAndValue[1]) : null;
                if (color != null) {
                    colors.put(index, color);
                }
            }
            if (!colors.isEmpty()) {
                palettes.put(paletteText.substring(0, colon).strip(), Collections.unmodifiableMap(colors));
            }
        }

        TreeMap<Integer, Color> indexRemaps = new TreeMap<>();
        TreeMap<Integer, Color> rgbRemaps = new TreeMap<>();
        for (String entry : split(remapsText, ',')) {
            String[] keyAndValue = entry.split("=", 2);
            if (keyAndValue.length != 2) {
                continue;
            }
            Color replacement = parseColor(keyAndValue[1]);
            if (replacement == null) {
                continue;
            }
            String key = keyAndValue[0].strip();
            if (key.startsWith("#")) {
                Color original = parseColor(key);
                if (original != null) {
                    rgbRemaps.put(rgb(original), replacement);
                }
            } else {
                Integer index = parseIndex(key, 16, 255);
                if (index != null) {
                    indexRemaps.put(index, replacement);
                }
            }
        }
        return new ColorOverrides(Collections.unmodifiableMap(palettes), Collections.unmodifiableMap(indexRemaps), Collections.unmodifiableMap(rgbRemaps));
    }

    public String encodePaletteOverrides() {
        StringJoiner result = new StringJoiner(";");
        paletteOverrides.forEach((palette, colors) -> {
            StringJoiner entries = new StringJoiner(",");
            colors.forEach((index, color) -> entries.add(index + "=" + toHex(color)));
            result.add(palette + ":" + entries);
        });
        return result.toString();
    }

    public String encodeRemaps() {
        StringJoiner result = new StringJoiner(",");
        indexRemaps.forEach((index, color) -> result.add(index + "=" + toHex(color)));
        rgbRemaps.forEach((original, color) -> result.add(toHex(new Color(original)) + "=" + toHex(color)));
        return result.toString();
    }

    /**
     * Returns the palette with this palette's overrides applied: the same array if there are none, otherwise a copy.
     */
    public Color[] applyTo(String paletteName, Color[] basePalette) {
        Map<Integer, Color> colors = paletteOverrides.get(paletteName);
        if (colors == null) {
            return basePalette;
        }
        Color[] result = basePalette.clone();
        colors.forEach((index, color) -> result[index] = color);
        return result;
    }

    public Optional<Color> paletteColor(String paletteName, int index) {
        return Optional.ofNullable(paletteOverrides.getOrDefault(paletteName, Map.of()).get(index));
    }

    public boolean hasPaletteOverrides(String paletteName) {
        return paletteOverrides.containsKey(paletteName);
    }

    public Optional<Color> indexRemap(int index) {
        return Optional.ofNullable(indexRemaps.get(index));
    }

    /**
     * Returns what to draw instead of the given 24-bit color, or the color itself if it isn't remapped.
     * Called for every run of text with a 24-bit color that's painted, so it avoids allocating when there are no remaps.
     */
    public Color remapRgb(Color original) {
        if (rgbRemaps.isEmpty()) {
            return original;
        }
        return rgbRemaps.getOrDefault(rgb(original), original);
    }

    public boolean isRgbRemapped(Color original) {
        return rgbRemaps.containsKey(rgb(original));
    }

    /**
     * Returns a copy with palette color 'index' (0-15) of the named palette set to 'color', or back to the palette's own color if 'color' is null.
     */
    public ColorOverrides withPaletteColor(String paletteName, int index, Color color) {
        checkIndex(index, 0, 15);
        TreeMap<String, Map<Integer, Color>> palettes = new TreeMap<>(paletteOverrides);
        TreeMap<Integer, Color> colors = new TreeMap<>(palettes.getOrDefault(paletteName, Map.of()));
        putOrRemove(colors, index, color);
        if (colors.isEmpty()) {
            palettes.remove(paletteName);
        } else {
            palettes.put(paletteName, Collections.unmodifiableMap(colors));
        }
        return new ColorOverrides(Collections.unmodifiableMap(palettes), indexRemaps, rgbRemaps);
    }

    public ColorOverrides withoutPaletteOverrides(String paletteName) {
        TreeMap<String, Map<Integer, Color>> palettes = new TreeMap<>(paletteOverrides);
        palettes.remove(paletteName);
        return new ColorOverrides(Collections.unmodifiableMap(palettes), indexRemaps, rgbRemaps);
    }

    /**
     * Returns a copy with 256-color palette color 'index' (16-255) drawn as 'color', or as normal if 'color' is null.
     */
    public ColorOverrides withIndexRemap(int index, Color color) {
        checkIndex(index, 16, 255);
        TreeMap<Integer, Color> remaps = new TreeMap<>(indexRemaps);
        putOrRemove(remaps, index, color);
        return new ColorOverrides(paletteOverrides, Collections.unmodifiableMap(remaps), rgbRemaps);
    }

    /**
     * Returns a copy with the 24-bit color 'original' drawn as 'color', or as itself if 'color' is null.
     */
    public ColorOverrides withRgbRemap(Color original, Color color) {
        TreeMap<Integer, Color> remaps = new TreeMap<>(rgbRemaps);
        putOrRemove(remaps, rgb(original), color);
        return new ColorOverrides(paletteOverrides, indexRemaps, Collections.unmodifiableMap(remaps));
    }

    public static String toHex(Color color) {
        return String.format("#%06x", rgb(color));
    }

    private static void putOrRemove(Map<Integer, Color> map, int key, Color color) {
        if (color == null) {
            map.remove(key);
        } else {
            map.put(key, new Color(rgb(color)));
        }
    }

    private static int rgb(Color color) {
        return color.getRGB() & 0xffffff;
    }

    private static void checkIndex(int index, int min, int max) {
        if (index < min || index > max) {
            throw new IllegalArgumentException("color index " + index + " isn't in the range " + min + "-" + max);
        }
    }

    private static List<String> split(String text, char separator) {
        ArrayList<String> result = new ArrayList<>();
        if (text == null) {
            return result;
        }
        for (String part : text.split(java.util.regex.Pattern.quote(String.valueOf(separator)))) {
            if (!part.isBlank()) {
                result.add(part.strip());
            }
        }
        return result;
    }

    private static Integer parseIndex(String text, int min, int max) {
        try {
            int index = Integer.parseInt(text.strip());
            return (index >= min && index <= max) ? index : null;
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static Color parseColor(String text) {
        text = text.strip();
        if (!text.matches("#[0-9a-fA-F]{6}")) {
            return null;
        }
        return new Color(Integer.parseInt(text.substring(1), 16));
    }

    @Test private static void testParseAndEncode() {
        ColorOverrides overrides = parse("Tango:8=#888A85, 1=#ef2929;ANSI:7=#cccccc", "#999999=#666666,244=#505050");
        Assert.equals(overrides.encodePaletteOverrides(), "ANSI:7=#cccccc;Tango:1=#ef2929,8=#888a85");
        Assert.equals(overrides.encodeRemaps(), "244=#505050,#999999=#666666");
        Assert.equals(overrides.paletteColor("Tango", 8), Optional.of(new Color(0x888a85)));
        Assert.equals(overrides.paletteColor("Tango", 7), Optional.empty());
        Assert.equals(overrides.paletteColor("XTerm", 1), Optional.empty());
        Assert.equals(overrides.indexRemap(244), Optional.of(new Color(0x505050)));
        Assert.equals(overrides.remapRgb(new Color(0x999999)), new Color(0x666666));
        Assert.equals(overrides.remapRgb(new Color(0x999998)), new Color(0x999998));

        Assert.equals(parse("", "").encodePaletteOverrides(), "");
        Assert.equals(parse(null, null).encodeRemaps(), "");
    }

    @Test private static void testBadEntriesAreIgnored() {
        ColorOverrides overrides = parse("Tango:16=#ffffff,1=red,2=#12345,3=#010203;:1=#ffffff;Nameless;ANSI:", "15=#ffffff,256=#ffffff,#abc=#ffffff,#aabbcc=#zzzzzz,x=#ffffff,17=#000001,=,#aabbcc");
        Assert.equals(overrides.encodePaletteOverrides(), "Tango:3=#010203");
        Assert.equals(overrides.encodeRemaps(), "17=#000001");
    }

    @Test private static void testApplyTo() {
        Color[] base = new Color[16];
        Arrays.fill(base, Color.BLACK);
        ColorOverrides overrides = parse("Tango:9=#ff0000", "");
        Assert.equals(overrides.applyTo("ANSI", base) == base, true);
        Color[] tango = overrides.applyTo("Tango", base);
        Assert.equals(tango[9], new Color(0xff0000));
        Assert.equals(tango[8], Color.BLACK);
        // The base palette isn't changed.
        Assert.equals(base[9], Color.BLACK);
    }

    @Test private static void testWith() {
        ColorOverrides overrides = NONE.withPaletteColor("Tango", 1, new Color(0x11223344, true)).withPaletteColor("Tango", 2, Color.GREEN).withIndexRemap(200, Color.BLUE).withRgbRemap(new Color(0x999999), Color.WHITE);
        // Alpha is dropped: terminal colors are opaque.
        Assert.equals(overrides.encodePaletteOverrides(), "Tango:1=#223344,2=#00ff00");
        Assert.equals(overrides.paletteColor("Tango", 1).get().getAlpha(), 255);
        Assert.equals(overrides.encodeRemaps(), "200=#0000ff,#999999=#ffffff");
        Assert.equals(overrides.hasPaletteOverrides("Tango"), true);

        ColorOverrides reset = overrides.withPaletteColor("Tango", 1, null).withPaletteColor("Tango", 2, null).withIndexRemap(200, null).withRgbRemap(new Color(0x999999), null);
        Assert.equals(reset.encodePaletteOverrides(), "");
        Assert.equals(reset.encodeRemaps(), "");
        Assert.equals(reset.hasPaletteOverrides("Tango"), false);
        Assert.equals(overrides.withoutPaletteOverrides("Tango").encodePaletteOverrides(), "");
        // The original is unchanged.
        Assert.equals(overrides.encodePaletteOverrides(), "Tango:1=#223344,2=#00ff00");

        Assert.equals(parse(overrides.encodePaletteOverrides(), overrides.encodeRemaps()).encodeRemaps(), overrides.encodeRemaps());
    }

    @Test private static void testIndexRanges() {
        for (Runnable bad : List.<Runnable>of(() -> NONE.withPaletteColor("Tango", 16, Color.RED), () -> NONE.withIndexRemap(15, Color.RED), () -> NONE.withIndexRemap(256, Color.RED))) {
            try {
                bad.run();
                Assert.failure("expected an IllegalArgumentException");
            } catch (IllegalArgumentException expected) {
            }
        }
    }
}

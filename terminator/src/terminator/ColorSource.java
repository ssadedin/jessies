package terminator;

import java.awt.Color;
import java.util.*;
import org.jessies.test.*;

/**
 * Where a color on screen comes from, and so what changing it changes: a palette color (0-15) of the current
 * palette, a color from the rest of the 256-color palette, a 24-bit color, or the default text or background color.
 * Objects of this class are immutable, and equal if they refer to the same color.
 */
public final class ColorSource {
    public enum Kind {
        /** Palette colors 0-15, overridden per palette. */
        PALETTE,
        /** 256-color palette colors 16-255, remapped whichever palette is chosen. */
        INDEXED,
        /** A 24-bit color, remapped whichever palette is chosen. */
        RGB,
        /** The default text or background color preference. */
        DEFAULT
    }

    private final Kind kind;
    private final int index;
    private final Color rgb;
    private final String setting;

    private ColorSource(Kind kind, int index, Color rgb, String setting) {
        this.kind = kind;
        this.index = index;
        this.rgb = rgb;
        this.setting = setting;
    }

    /**
     * Returns the source of the color an ink draws, or of the given color preference if the ink is null (as it is for text with the default colors).
     */
    public static ColorSource forInk(Palettes.Ink ink, String defaultSetting) {
        if (ink == null) {
            return forSetting(defaultSetting);
        }
        if (ink.getColorSetting() != null) {
            return forSetting(ink.getColorSetting());
        }
        if (ink.getFixedColor() != null) {
            return forRgb(ink.getFixedColor());
        }
        return forIndex(ink.getIndex());
    }

    static ColorSource forIndex(int index) {
        if (index < 0 || index > 255) {
            throw new IllegalArgumentException("color index " + index + " isn't in the range 0-255");
        }
        return new ColorSource(index < 16 ? Kind.PALETTE : Kind.INDEXED, index, null, null);
    }

    static ColorSource forRgb(Color color) {
        return new ColorSource(Kind.RGB, -1, new Color(color.getRGB() & 0xffffff), null);
    }

    static ColorSource forSetting(String setting) {
        return new ColorSource(Kind.DEFAULT, -1, null, Objects.requireNonNull(setting));
    }

    public Kind kind() {
        return kind;
    }

    /**
     * Describes the color for the color dialogs, such as "Bright black (palette color 8) in the Tango palette".
     */
    public String describe() {
        switch (kind) {
        case PALETTE: return Palettes.nameOf(index) + " (palette color " + index + ") in the " + Palettes.currentPaletteName() + " palette";
        case INDEXED: return "256-color palette color " + index;
        case RGB: return "24-bit color " + ColorOverrides.toHex(rgb);
        default: return TerminatorPreferences.BACKGROUND_COLOR.equals(setting) ? "The default background color" : "The default text color";
        }
    }

    /**
     * Describes what changing this color affects.
     */
    public String describeScope() {
        switch (kind) {
        case PALETTE: return "Changes this color in the " + Palettes.currentPaletteName() + " palette only.";
        case INDEXED: return "Changes this color whichever palette is chosen.";
        case RGB: return "Changes this exact color wherever programs use it, whichever palette is chosen.";
        default: return "Changes the default color in Preferences, used by all text that doesn't choose a color.";
        }
    }

    /**
     * Returns the color drawn now, including the user's changes.
     */
    public Color current() {
        switch (kind) {
        case PALETTE:
        case INDEXED: return Palettes.getColor(index);
        case RGB: return Palettes.currentOverrides().remapRgb(rgb);
        default: return Terminator.getPreferences().getColor(setting);
        }
    }

    /**
     * Returns the color without the user's changes. For a default color, that's the same as current().
     */
    public Color original() {
        switch (kind) {
        case PALETTE:
        case INDEXED: return Palettes.getOriginalColor(index);
        case RGB: return rgb;
        default: return current();
        }
    }

    /**
     * Whether the user has changed this color, so it can be reset. Default colors are just preferences, so they can't.
     */
    public boolean isCustomized() {
        ColorOverrides overrides = Palettes.currentOverrides();
        switch (kind) {
        case PALETTE: return overrides.paletteColor(Palettes.currentPaletteName(), index).isPresent();
        case INDEXED: return overrides.indexRemap(index).isPresent();
        case RGB: return overrides.isRgbRemapped(rgb);
        default: return false;
        }
    }

    /**
     * Draws this color as 'color' from now on, or as its original color if 'color' is null.
     * This changes the preferences, which repaints the terminals, but doesn't save them.
     */
    public void set(Color color) {
        ColorOverrides overrides = Palettes.currentOverrides();
        switch (kind) {
        case PALETTE:
            Palettes.setOverrides(overrides.withPaletteColor(Palettes.currentPaletteName(), index, color));
            break;
        case INDEXED:
            Palettes.setOverrides(overrides.withIndexRemap(index, color));
            break;
        case RGB:
            Palettes.setOverrides(overrides.withRgbRemap(rgb, color));
            break;
        default:
            if (color != null) {
                Terminator.getPreferences().put(setting, color);
            }
        }
    }

    public void reset() {
        set(null);
    }

    /**
     * Remembers every preference the color dialogs can change, and returns something that puts them back, for Cancel.
     */
    public static Runnable rememberColorPreferences() {
        TerminatorPreferences preferences = Terminator.getPreferences();
        LinkedHashMap<String, Object> saved = new LinkedHashMap<>();
        for (String key : List.of(TerminatorPreferences.PALETTE_OVERRIDES, TerminatorPreferences.COLOR_REMAPS, TerminatorPreferences.FOREGROUND_COLOR, TerminatorPreferences.BACKGROUND_COLOR)) {
            saved.put(key, preferences.get(key));
        }
        return () -> saved.forEach((key, value) -> {
            if (!value.equals(preferences.get(key))) {
                preferences.put(key, value);
            }
        });
    }

    @Override public boolean equals(Object other) {
        if (!(other instanceof ColorSource)) {
            return false;
        }
        ColorSource source = (ColorSource) other;
        return kind == source.kind && index == source.index && Objects.equals(rgb, source.rgb) && Objects.equals(setting, source.setting);
    }

    @Override public int hashCode() {
        return Objects.hash(kind, index, rgb, setting);
    }

    @Override public String toString() {
        return "ColorSource[" + kind + (index >= 0 ? " " + index : "") + (rgb != null ? " " + ColorOverrides.toHex(rgb) : "") + (setting != null ? " " + setting : "") + "]";
    }

    @Test private static void testKindsAndEquality() {
        Assert.equals(forIndex(15).kind(), Kind.PALETTE);
        Assert.equals(forIndex(16).kind(), Kind.INDEXED);
        Assert.equals(forIndex(3), forIndex(3));
        Assert.equals(forIndex(3).equals(forIndex(4)), false);
        // Alpha doesn't make a different color.
        Assert.equals(forRgb(new Color(0x80999999, true)), forRgb(new Color(0x999999)));
        Assert.equals(forSetting("foreground").equals(forSetting("background")), false);
        Assert.equals(new HashSet<>(List.of(forIndex(1), forIndex(1), forRgb(Color.RED))).size(), 2);
    }
}

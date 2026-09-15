package terminator;

import java.awt.Color;
import org.jessies.test.*;

/**
 * How readable text in one color is on another, as a WCAG 2 contrast ratio from 1 (none) to 21 (black on white).
 * See https://www.w3.org/TR/WCAG21/#dfn-contrast-ratio.
 */
public final class ColorContrast {
    private ColorContrast() {
    }

    public static double ratio(Color a, Color b) {
        double lighter = Math.max(relativeLuminance(a), relativeLuminance(b));
        double darker = Math.min(relativeLuminance(a), relativeLuminance(b));
        return (lighter + 0.05) / (darker + 0.05);
    }

    /**
     * Describes a ratio for people rather than accessibility auditors, such as "3.1:1, hard to read".
     */
    public static String describe(double ratio) {
        String rating;
        if (ratio < 3) {
            rating = "hard to read";
        } else if (ratio < 4.5) {
            rating = "low";
        } else if (ratio < 7) {
            rating = "good";
        } else {
            rating = "very good";
        }
        return String.format("%.1f:1, %s", ratio, rating);
    }

    private static double relativeLuminance(Color color) {
        return 0.2126 * linear(color.getRed()) + 0.7152 * linear(color.getGreen()) + 0.0722 * linear(color.getBlue());
    }

    private static double linear(int component) {
        double c = component / 255.0;
        return (c <= 0.04045) ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
    }

    @Test private static void testRatio() {
        Assert.equals(Math.round(ratio(Color.BLACK, Color.WHITE)), 21L);
        Assert.equals(ratio(Color.WHITE, Color.BLACK), ratio(Color.BLACK, Color.WHITE));
        Assert.equals(ratio(Color.RED, Color.RED), 1.0);
        // WCAG's well-known examples: #767676 is the lightest grey that passes 4.5:1 on white.
        Assert.equals(ratio(new Color(0x767676), Color.WHITE) >= 4.5, true);
        Assert.equals(ratio(new Color(0x777777), Color.WHITE) < 4.5, true);
    }

    @Test private static void testDescribe() {
        Assert.equals(describe(2.94), "2.9:1, hard to read");
        Assert.equals(describe(4.5), "4.5:1, good");
        Assert.equals(describe(21), "21.0:1, very good");
    }
}

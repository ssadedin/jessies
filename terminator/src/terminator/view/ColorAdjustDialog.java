package terminator.view;

import e.forms.*;
import e.gui.*;
import java.awt.*;
import java.util.*;
import java.util.List;
import javax.swing.*;
import terminator.*;
import terminator.model.*;

/**
 * Changes the colors of one piece of text on screen: its text color and its background, wherever they come from.
 * Changes show in the terminals as they're made; Cancel puts everything back.
 */
public final class ColorAdjustDialog {
    private ColorAdjustDialog() {
    }
    
    /**
     * @param sampleText the text to preview the colors with
     * @param saveWhenDone whether OK saves the preferences, which it shouldn't when the Preferences dialog (which has its own Save) is open
     */
    public static void show(Component owner, Style style, String sampleText, boolean saveWhenDone) {
        Runnable restore = ColorSource.rememberColorPreferences();
        ColorSample sample = new ColorSample(sampleText, style);
        JLabel contrast = new JLabel();
        ArrayList<Runnable> refreshers = new ArrayList<>();
        Runnable refresh = () -> {
            refreshers.forEach(Runnable::run);
            contrast.setText(ColorContrast.describe(ColorContrast.ratio(style.getDrawnForeground(), style.getDrawnBackground())));
            sample.repaint();
        };
        
        FormBuilder form = new FormBuilder(ColorDialogs.frameFor(owner), "Adjust Color");
        FormPanel formPanel = form.getFormPanel();
        formPanel.addRow("Preview:", sample);
        formPanel.addRow("Contrast:", contrast);
        ColorSource foreground = style.getDrawnForegroundSource();
        ColorSource background = style.getDrawnBackgroundSource();
        if (foreground.equals(background)) {
            ColorDialogs.addSourceRows(formPanel, "Text and background:", foreground, refresh, refreshers);
        } else {
            ColorDialogs.addSourceRows(formPanel, "Text:", foreground, refresh, refreshers);
            ColorDialogs.addSourceRows(formPanel, "Background:", background, refresh, refreshers);
        }
        if ((style.getAttributes() & (Style.DIM | Style.BOLD)) != 0) {
            formPanel.addRow("", ColorDialogs.makeNote("This text is " + ((style.getAttributes() & Style.DIM) != 0 ? "dim" : "bold") + ", so it's drawn " + ((style.getAttributes() & Style.DIM) != 0 ? "darker" : "lighter") + " than the color you choose. The preview allows for that."));
        }
        refresh.run();
        
        form.getFormDialog().setRememberBounds(false);
        if (form.show("OK")) {
            if (saveWhenDone) {
                ColorDialogs.save(owner);
            }
        } else {
            restore.run();
        }
    }
}

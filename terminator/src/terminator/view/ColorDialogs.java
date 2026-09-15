package terminator.view;

import e.forms.*;
import e.gui.*;
import e.util.*;
import java.awt.*;
import java.util.List;
import javax.swing.*;
import terminator.*;

/**
 * Pieces shared by the color dialogs.
 */
final class ColorDialogs {
    private ColorDialogs() {
    }
    
    static Frame frameFor(Component component) {
        return (component instanceof Frame) ? (Frame) component : (Frame) SwingUtilities.getAncestorOfClass(Frame.class, component);
    }
    
    /**
     * Adds a row for changing a color: a swatch that opens a color chooser, what the color is, a Reset button
     * if it can be reset, and a note about what changing it affects.
     */
    static void addSourceRows(FormPanel formPanel, String label, ColorSource source, Runnable refresh, List<Runnable> refreshers) {
        ColorSwatchButton swatch = new ColorSwatchButton(source.current(), source.describe(), color -> {
            source.set(color);
            refresh.run();
        });
        JButton reset = new JButton("Reset");
        reset.addActionListener(event -> {
            source.reset();
            refresh.run();
        });
        JLabel description = new JLabel();
        refreshers.add(() -> {
            swatch.setColor(source.current());
            reset.setEnabled(source.isCustomized());
            description.setText(source.describe() + (source.isCustomized() ? ", shown as " + ColorOverrides.toHex(source.current()) : ""));
        });
        
        JPanel row = new JPanel(new FlowLayout(FlowLayout.LEADING, GuiUtilities.getComponentSpacing(), 0));
        row.add(swatch);
        row.add(description);
        if (source.kind() != ColorSource.Kind.DEFAULT) {
            row.add(reset);
        }
        formPanel.addRow(label, row);
        formPanel.addRow("", makeNote(source.describeScope()));
    }
    
    static JLabel makeNote(String text) {
        JLabel note = new JLabel(text);
        note.setFont(note.getFont().deriveFont(note.getFont().getSize2D() * 0.9f));
        note.setForeground(UIManager.getColor("Label.disabledForeground"));
        return note;
    }
    
    /**
     * Saves the preferences, which the color dialogs change directly, and says so if that fails.
     */
    static void save(Component owner) {
        if (!Terminator.getPreferences().writeToDisk()) {
            SimpleDialog.showAlert(owner, "Couldn't save the colors.", "There was a problem writing preferences to disk.");
        }
    }
}

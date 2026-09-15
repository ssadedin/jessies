package e.gui;

import e.forms.*;
import java.awt.*;
import java.util.function.*;
import javax.swing.*;

/**
 * A button showing a color swatch that opens a color chooser when clicked. The listener hears about each
 * color as the user tries it, for a live preview, and about the original color again if they cancel.
 */
public class ColorSwatchButton extends JButton {
    private final ColorSwatchIcon icon;
    private Color color;
    
    public ColorSwatchButton(Color initialColor, final String dialogTitle, final Consumer<Color> listener) {
        this.icon = new ColorSwatchIcon(initialColor, new Dimension(60, 20));
        this.color = initialColor;
        setIcon(icon);
        addActionListener(event -> {
            final Color originalColor = color;
            // JColorChooser.showDialog looks terrible, and doesn't let us dynamically respond to the user's choice.
            final JColorChooser colorChooser = new JColorChooser(originalColor);
            // No platform uses anything like Swing's hideous preview panel...
            colorChooser.setPreviewPanel(new JPanel());
            // ...and we want to provide a live preview ourselves.
            colorChooser.getSelectionModel().addChangeListener(changeEvent -> {
                setColor(colorChooser.getColor());
                listener.accept(colorChooser.getColor());
            });
            // Use FormBuilder to provide a decent dialog.
            final Frame parent = (Frame) SwingUtilities.getAncestorOfClass(Frame.class, this);
            final FormBuilder form = new FormBuilder(parent, dialogTitle);
            form.getFormPanel().addWideRow(colorChooser);
            if (form.show("OK") == false) {
                // Reset the color if the user hit "Cancel".
                setColor(originalColor);
                listener.accept(originalColor);
            }
        });
        // Remove the over-wide horizontal margins most LAFs use. They're trying to give text some breathing room, but we have no text.
        Insets margin = getMargin();
        margin.left = margin.right = margin.top = margin.bottom;
        setMargin(margin);
        putClientProperty("JButton.buttonType", "gradient"); // Mac OS 10.5
    }
    
    public Color getColor() {
        return color;
    }
    
    /**
     * Changes the swatch without telling the listener.
     */
    public void setColor(Color newColor) {
        color = newColor;
        icon.setColor(newColor);
        repaint();
    }
}

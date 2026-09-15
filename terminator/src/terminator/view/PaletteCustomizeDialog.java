package terminator.view;

import e.forms.*;
import e.gui.*;
import e.util.*;
import java.awt.*;
import java.util.*;
import java.util.List;
import javax.swing.*;
import terminator.*;

/**
 * Changes the 16 colors of the current palette, and the colors of the text on screen in a terminal.
 * Changes show in the terminals as they're made; Cancel puts everything back.
 */
public final class PaletteCustomizeDialog {
    private static final int MAX_SCREEN_COLORS = 50;

    private PaletteCustomizeDialog() {
    }

    /**
     * @param terminal the terminal whose on-screen colors to list, or null to leave that section out
     * @param saveWhenDone whether OK saves the preferences, which it shouldn't when the Preferences dialog (which has its own Save) is open
     */
    public static void show(Component owner, TerminalView terminal, boolean saveWhenDone) {
        Runnable restore = ColorSource.rememberColorPreferences();
        String paletteName = Palettes.currentPaletteName();
        ArrayList<Runnable> refreshers = new ArrayList<>();
        Runnable refresh = () -> refreshers.forEach(Runnable::run);

        FormBuilder form = new FormBuilder(ColorDialogs.frameFor(owner), "Customize " + paletteName + " Palette");
        FormPanel formPanel = form.getFormPanel();
        formPanel.addWideRow(ColorDialogs.makeNote("Click a color to change it. Other palettes aren't affected. Contrast is against the default background."));
        formPanel.addWideRow(makePaletteGrid(refresh, refreshers));

        JButton resetAll = new JButton("Reset All");
        resetAll.addActionListener(event -> {
            Palettes.setOverrides(Palettes.currentOverrides().withoutPaletteOverrides(paletteName));
            refresh.run();
        });
        refreshers.add(() -> resetAll.setEnabled(Palettes.currentOverrides().hasPaletteOverrides(paletteName)));
        JPanel resetAllRow = new JPanel(new FlowLayout(FlowLayout.TRAILING, 0, 0));
        resetAllRow.add(resetAll);
        formPanel.addWideRow(resetAllRow);

        if (terminal != null) {
            List<ScreenColors.Entry> entries = ScreenColors.visibleIn(terminal);
            formPanel.addWideRow(new JLabel("Colors on screen, hardest to read first:"));
            formPanel.addWideRow(makeScreenColorList(entries, refresh, refreshers));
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

    private static JComponent makePaletteGrid(Runnable refresh, List<Runnable> refreshers) {
        JPanel grid = new JPanel(new GridBagLayout());
        GridBagConstraints c = new GridBagConstraints();
        int spacing = GuiUtilities.getComponentSpacing();
        c.insets = new Insets(spacing / 2, 0, spacing / 2, spacing * 2);
        c.anchor = GridBagConstraints.LINE_START;
        c.gridy = 0;
        c.gridx = 1;
        grid.add(new JLabel("Normal"), c);
        c.gridx = 2;
        grid.add(new JLabel("Bright"), c);
        for (int row = 0; row < 8; ++row) {
            c.gridy = row + 1;
            c.gridx = 0;
            grid.add(new JLabel(Palettes.nameOf(row)), c);
            c.gridx = 1;
            grid.add(makePaletteCell(row, refresh, refreshers), c);
            c.gridx = 2;
            grid.add(makePaletteCell(row + 8, refresh, refreshers), c);
        }
        return grid;
    }

    private static JComponent makePaletteCell(int index, Runnable refresh, List<Runnable> refreshers) {
        ColorSource source = ColorSource.forInk(Palettes.getInk(index), TerminatorPreferences.FOREGROUND_COLOR);
        ColorSwatchButton swatch = new ColorSwatchButton(source.current(), Palettes.nameOf(index) + " (Palette Color " + index + ")", color -> {
            source.set(color);
            refresh.run();
        });
        swatch.setToolTipText("Palette color " + index);
        ColorSample sample = new ColorSample("Sample", source::current);
        JLabel contrast = new JLabel();
        JButton reset = new JButton("Reset");
        reset.addActionListener(event -> {
            source.reset();
            refresh.run();
        });
        refreshers.add(() -> {
            swatch.setColor(source.current());
            sample.repaint();
            contrast.setText(String.format("%.1f:1", ColorContrast.ratio(sample.getSampleForeground(), sample.getSampleBackground())));
            reset.setEnabled(source.isCustomized());
        });

        JPanel cell = new JPanel(new FlowLayout(FlowLayout.LEADING, GuiUtilities.getComponentSpacing() / 2, 0));
        cell.add(swatch);
        cell.add(sample);
        cell.add(contrast);
        cell.add(reset);
        return cell;
    }

    private static JComponent makeScreenColorList(List<ScreenColors.Entry> entries, Runnable refresh, List<Runnable> refreshers) {
        JPanel list = new JPanel(new GridBagLayout());
        GridBagConstraints c = new GridBagConstraints();
        int spacing = GuiUtilities.getComponentSpacing();
        c.insets = new Insets(spacing / 2, 0, spacing / 2, spacing * 2);
        c.anchor = GridBagConstraints.LINE_START;
        if (entries.isEmpty()) {
            list.add(new JLabel("There's no text on screen."), c);
        }
        for (int row = 0; row < Math.min(entries.size(), MAX_SCREEN_COLORS); ++row) {
            ScreenColors.Entry entry = entries.get(row);
            c.gridy = row;
            c.gridx = 0;
            c.weightx = 0;
            ColorSample sample = new ColorSample(entry.sampleText(), entry.style());
            list.add(sample, c);
            c.gridx = 1;
            JLabel contrast = new JLabel();
            list.add(contrast, c);
            c.gridx = 2;
            c.weightx = 1;
            ColorSource background = entry.style().getDrawnBackgroundSource();
            String backgroundDescription = (background.kind() == ColorSource.Kind.DEFAULT) ? "" : ", on " + background.describe();
            JLabel description = new JLabel(entry.style().getDrawnForegroundSource().describe() + backgroundDescription);
            list.add(description, c);
            c.gridx = 3;
            c.weightx = 0;
            JButton adjust = new JButton("Adjust...");
            adjust.addActionListener(event -> {
                ColorAdjustDialog.show(adjust, entry.style(), entry.sampleText(), false);
                refresh.run();
            });
            list.add(adjust, c);
            refreshers.add(() -> {
                sample.repaint();
                contrast.setText(ColorContrast.describe(entry.contrast()));
            });
        }
        JScrollPane scrollPane = new JScrollPane(list, ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED, ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER) {
            // Worked out when the dialog is laid out, because the contrast labels are only filled in by the first refresh.
            @Override public Dimension getPreferredSize() {
                Dimension preferred = list.getPreferredSize();
                return new Dimension(preferred.width + getVerticalScrollBar().getPreferredSize().width + 4, Math.min(preferred.height + 4, 260));
            }
        };
        scrollPane.getVerticalScrollBar().setUnitIncrement(16);
        return scrollPane;
    }
}

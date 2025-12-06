package terminator;

import e.gui.*;
import e.util.*;
import java.awt.*;
import java.awt.event.*;
import java.util.*;
import javax.swing.*;
import javax.swing.event.*;
import terminator.view.*;

public class TerminatorTabbedPane extends TabbedPane {
    private static final TabDragger TAB_DRAGGER = new TabDragger();
    private final Map<Integer, TabGroup> tabGroups = new HashMap<>();
    private final Map<JTerminalPane, Integer> terminalToGroup = new HashMap<>();
    
    /**
     * Lets the user drag tabs to reorder them.
     * The tabs are reordered live, as the user drags.
     */
    private static class TabDragger extends MouseAdapter {
        @Override
        public void mouseDragged(MouseEvent e) {
            TerminatorTabbedPane tabbedPane = (TerminatorTabbedPane) e.getSource();
            tabbedPane.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            
            final int oldIndex = tabbedPane.getSelectedIndex();
            int newIndex = tabbedPane.indexAtLocation(e.getX(), e.getY());
            if (newIndex == -1) {
                return;
            }
            if (newIndex == oldIndex) {
                return;
            }
            // Hysteresis to prevent bad behavior when moving a small tab over a larger one (which would then be under the mouse, causing the opposite move).
            // This is less unpleasant than using java.awt.Robot to move the pointer to a safe spot.
            // (gnome-terminal sidesteps this problem by forcing all tabs to be the same width.)
            javax.swing.plaf.TabbedPaneUI ui = tabbedPane.getUI();
            Rectangle newRectangle = ui.getTabBounds(tabbedPane, newIndex);
            if (oldIndex < newIndex) {
                // Moving left-to-right.
                if (e.getX() < newRectangle.x + newRectangle.width/2) {
                    return;
                }
            } else {
                // Moving right-to-left.
                if (e.getX() > newRectangle.x + newRectangle.width/2) {
                    return;
                }
            }
            
            // The move's okay.
            tabbedPane.moveTab(oldIndex, newIndex);
        }
        
        @Override
        public void mouseReleased(MouseEvent e) {
            resetMouseCursor(e);
        }
        
        private void resetMouseCursor(MouseEvent e) {
            TerminatorTabbedPane tabbedPane = (TerminatorTabbedPane) e.getSource();
            tabbedPane.setCursor(Cursor.getDefaultCursor());
        }
        
        @Override
        public void mouseMoved(MouseEvent e) { }
    }
    
    static {
        // Normally we use small tabbed panes on Mac OS, but activity indicators and close buttons need more space.
        UIManager.put("TabbedPane.useSmallLayout", Boolean.FALSE);
    }

    public TerminatorTabbedPane() {
        addChangeListener(new TerminalFocuser());
        
        // Enable drag-to-order for the tab ears, but not on Mac OS where it doesn't work with the LAF.
        if (GuiUtilities.isMacOs() == false) {
            addMouseListener(TAB_DRAGGER);
            addMouseMotionListener(TAB_DRAGGER);
        }

        // Mac OS 10.5 defaults JTabbedPanes to non-opaque (though this wasn't in the release notes).
        if (GuiUtilities.isMacOs()) {
            setOpaque(true);
        }
        
        // Enable bringing up the info dialog when the user double-clicks on a tab.
        showInfoOnDoubleClick();
    }
    
    private void showInfoOnDoubleClick() {
        addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2) {
                    final int index = indexAtLocation(e.getX(), e.getY());
                    if (index != -1) {
                        Component c = getComponentAt(index);
                        if (c instanceof JTerminalPane) {
                            InfoDialog.getSharedInstance().showInfoDialogFor((JTerminalPane) c);
                        }
                        // Ignore double-click on collapsed group placeholders
                    }
                }
            }
        });
    }
    
    @Override protected void provideMenuItems(int index, Collection<Action> actions) {
        actions.add(new TerminatorMenuBar.NewShellTabAction());
        actions.add(new TerminatorMenuBar.DetachTabAction());
        actions.add(null);
        actions.add(new TerminatorMenuBar.MoveTabAction(+1));
        actions.add(new TerminatorMenuBar.MoveTabAction(-1));
        actions.add(null);

        // Tab group actions
        Component c = getComponentAt(index);
        if (c instanceof CollapsedGroupComponent) {
            // Right-clicked on a collapsed group tab
            CollapsedGroupComponent groupComponent = (CollapsedGroupComponent) c;
            int groupId = groupComponent.getGroupId();
            actions.add(new TerminatorMenuBar.RenameGroupAction(groupId));
            actions.add(new TerminatorMenuBar.ToggleGroupExpansionAction(groupId));
            actions.add(null);
        } else if (c instanceof JTerminalPane) {
            JTerminalPane terminal = (JTerminalPane) c;
            Integer currentGroupId = getTabGroup(terminal);

            if (currentGroupId != null) {
                // Tab is in a group - offer to rename or remove from group
                actions.add(new TerminatorMenuBar.RenameGroupAction());
                actions.add(new TerminatorMenuBar.RemoveFromGroupAction(index));
            } else {
                // Tab is not in a group - offer to assign to groups 1-9
                for (int i = 1; i <= 9; i++) {
                    actions.add(new TerminatorMenuBar.AssignToGroupAction(i, index));
                }
            }
            actions.add(null);
        }

        actions.add(new TerminatorMenuBar.CloseAction());
    }
    
    @Override public String getToolTipTextAt(int index) {
        // Unless you have a ridiculous number of tabs, you'll get this bit.
        String switchMessage = "";
        String key = tabIndexToKey(index);
        if (key != null) {
            String primaryModifier = KeyEvent.getModifiersExText(TerminatorMenuBar.getDefaultKeyStrokeModifiers()) + "+";
            if (GuiUtilities.isMacOs()) {
                primaryModifier = "\u2318";
            }
            switchMessage = "Use " + primaryModifier + key + " to switch to this tab.<br>";
        }
        
        // You always get this bit.
        String control = GuiUtilities.isMacOs() ? "\u2303" : "Ctrl+";
        String cycleMessage = "Use " + control + "Tab to cycle through the tabs.";
        
        return "<html><body>" + switchMessage + cycleMessage;
    }
    
    @Override public void addTab(String name, Component c) {
        super.addTab(name, c);

        int newIndex = getTabCount() - 1;
        if (c instanceof JTerminalPane) {
            Component tabEar = new TerminatorTabComponent((JTerminalPane) c);
            setTabComponentAt(newIndex, tabEar);
        }
    }
    
    @Override public void setTitleAt(int index, String title) {
        TerminatorTabComponent c = (TerminatorTabComponent) getTabComponentAt(index);
        if (c != null) {
            c.setTitle(title);
        }
        super.setTitleAt(index, title);
    }
    
    @Override protected void fireStateChanged() {
        super.fireStateChanged();
        updateSpinnerVisibilities();
    }
    
    /**
     * Hides the selected tab's spinner.
     */
    private synchronized void updateSpinnerVisibilities() {
        int index = getSelectedIndex();
        if (index != -1) {
            Component component = getTabComponentAt(index);
            if (component instanceof TerminatorTabComponent) {
                ((TerminatorTabComponent) component).stopActivityDisplay();
            }
            // CollapsedGroupTabComponent doesn't have a spinner, so we ignore it
        }
    }

    /**
     * Assigns a tab to a group. If the tab was in another group, it's removed from that group first.
     */
    public void assignTabToGroup(int tabIndex, int groupId) {
        if (tabIndex < 0 || tabIndex >= getTabCount()) {
            return;
        }

        Component c = getComponentAt(tabIndex);
        if (!(c instanceof JTerminalPane)) {
            return; // Skip placeholder tabs
        }

        JTerminalPane terminal = (JTerminalPane) c;

        // Remove from previous group if any
        Integer previousGroupId = terminalToGroup.get(terminal);
        if (previousGroupId != null) {
            TabGroup previousGroup = tabGroups.get(previousGroupId);
            if (previousGroup != null) {
                previousGroup.removeMember(terminal);
                if (previousGroup.isEmpty()) {
                    tabGroups.remove(previousGroupId);
                }
            }
        }

        // Add to new group
        TabGroup group = tabGroups.computeIfAbsent(groupId, TabGroup::new);
        group.addMember(terminal);
        terminalToGroup.put(terminal, groupId);

        // Update visual indicator
        updateTabGroupIndicator(tabIndex, groupId);

        System.err.println("Assigned tab '" + terminal.getTerminalName() + "' to group " + groupId);
    }

    /**
     * Toggles the expansion state of a tab group.
     */
    public void toggleGroupExpansion(int groupId) {
        TabGroup group = tabGroups.get(groupId);
        if (group == null || group.isEmpty()) {
            System.err.println("Group " + groupId + " does not exist or is empty");
            return;
        }

        if (group.isExpanded()) {
            collapseGroup(group);
        } else {
            expandGroup(group);
        }
    }

    /**
     * Collapses a group: removes all member tabs and replaces with a placeholder.
     */
    private void collapseGroup(TabGroup group) {
        // Find the first member's position to determine placeholder position
        JTerminalPane anchor = group.getAnchorMember();
        if (anchor == null) {
            return;
        }

        int anchorIndex = indexOfComponent(anchor);
        if (anchorIndex == -1) {
            return; // Already collapsed or not found
        }

        // Store the original anchor position
        int originalAnchorIndex = anchorIndex;

        // Remove all member tabs (in reverse order to maintain indices)
        ArrayList<JTerminalPane> members = new ArrayList<>(group.getOrderedMembers());
        for (int i = members.size() - 1; i >= 0; i--) {
            JTerminalPane terminal = members.get(i);
            int index = indexOfComponent(terminal);
            if (index != -1) {
                removeTabAt(index);
            }
        }

        // Calculate the correct insertion index after removals
        // Clamp to valid range [0, tabCount]
        int placeholderIndex = Math.min(originalAnchorIndex, getTabCount());
        group.setPlaceholderIndex(placeholderIndex);

        // Insert placeholder at the calculated position
        Component placeholder = createGroupPlaceholder(group);
        insertTab(group.getDisplayName(), null, placeholder, null, placeholderIndex);

        // Set custom tab component showing group name and indicator
        CollapsedGroupTabComponent tabComponent = new CollapsedGroupTabComponent(group);
        setTabComponentAt(placeholderIndex, tabComponent);

        group.setExpanded(false);
        System.err.println("Collapsed group " + group.getGroupId());
    }

    /**
     * Expands a group: removes placeholder and restores all member tabs.
     */
    private void expandGroup(TabGroup group) {
        int placeholderIndex = group.getPlaceholderIndex();
        if (placeholderIndex < 0 || placeholderIndex >= getTabCount()) {
            return;
        }

        // Remove the placeholder
        removeTabAt(placeholderIndex);

        // Insert all member tabs at the placeholder position
        java.util.List<JTerminalPane> members = group.getOrderedMembers();
        for (int i = 0; i < members.size(); i++) {
            JTerminalPane terminal = members.get(i);
            int insertIndex = placeholderIndex + i;
            insertTab(terminal.getTerminalName(), null, terminal, null, insertIndex);

            // Recreate the tab component
            Component tabEar = new TerminatorTabComponent(terminal);
            setTabComponentAt(insertIndex, tabEar);

            // Restore group indicator
            updateTabGroupIndicator(insertIndex, group.getGroupId());
        }

        group.setExpanded(true);
        System.err.println("Expanded group " + group.getGroupId());
    }

    /**
     * Creates a placeholder component for a collapsed group.
     */
    private Component createGroupPlaceholder(TabGroup group) {
        return new CollapsedGroupComponent(group);
    }

    /**
     * Updates the visual indicator on a tab to show its group membership.
     */
    private void updateTabGroupIndicator(int tabIndex, Integer groupId) {
        TerminatorTabComponent component = (TerminatorTabComponent) getTabComponentAt(tabIndex);
        if (component != null) {
            component.setGroupId(groupId);
        }
    }

    /**
     * Gets the group ID for a given terminal, or null if not in a group.
     */
    public Integer getTabGroup(JTerminalPane terminal) {
        return terminalToGroup.get(terminal);
    }

    /**
     * Removes a terminal from its group.
     */
    public void removeFromGroup(JTerminalPane terminal) {
        Integer groupId = terminalToGroup.get(terminal);
        if (groupId != null) {
            TabGroup group = tabGroups.get(groupId);
            if (group != null) {
                group.removeMember(terminal);
                if (group.isEmpty()) {
                    tabGroups.remove(groupId);
                }
            }
            terminalToGroup.remove(terminal);

            // Update visual indicator
            int index = indexOfComponent(terminal);
            if (index != -1) {
                updateTabGroupIndicator(index, null);
            }
        }
    }

    /**
     * Gets a TabGroup by its ID.
     */
    public TabGroup getTabGroupById(int groupId) {
        return tabGroups.get(groupId);
    }

    /**
     * Refreshes the collapsed group placeholder to reflect name changes.
     */
    public void refreshCollapsedGroupPlaceholder(int groupId) {
        TabGroup group = tabGroups.get(groupId);
        if (group == null || group.isExpanded()) {
            return;
        }

        int placeholderIndex = group.getPlaceholderIndex();
        if (placeholderIndex >= 0 && placeholderIndex < getTabCount()) {
            // Update the tab component to reflect the new name
            Component tabComponent = getTabComponentAt(placeholderIndex);
            if (tabComponent instanceof CollapsedGroupTabComponent) {
                ((CollapsedGroupTabComponent) tabComponent).updateName();
            }

            // Also update tooltip
            Component placeholder = getComponentAt(placeholderIndex);
            if (placeholder instanceof CollapsedGroupComponent) {
                ((CollapsedGroupComponent) placeholder).updateTooltip();
            }
        }
    }

    private class TerminatorTabComponent extends JPanel implements ChangeListener {
        private final JTerminalPane terminalPane;
        private final JLabel label;
        private final JAsynchronousProgressIndicator outputSpinner;
        private final GroupIndicator groupIndicator;
        private Integer groupId;

        private TerminatorTabComponent(JTerminalPane terminalPane) {
            // FIXME: would BoxLayout make more sense?
            super(new BorderLayout(4, 0));

            this.terminalPane = terminalPane;
            this.groupId = null;

            this.label = new JLabel(terminalPane.getTerminalName());
            label.setOpaque(false);
            setOpaque(false);

            this.groupIndicator = new GroupIndicator();

            this.outputSpinner = new JAsynchronousProgressIndicator();
            outputSpinner.setDisplayedWhenStopped(true);
            // The ChangeListener will start the spinner if necessary.
            // We need to default to "stopped" in case the user's set "always show tabs".
            stopActivityDisplay();
            terminalPane.getControl().addChangeListener(this);

            final JButton closeButton = makeCloseButton();

            // Create a panel for label and group indicator
            JPanel labelPanel = new JPanel(new BorderLayout(2, 0));
            labelPanel.setOpaque(false);
            labelPanel.add(label, BorderLayout.CENTER);
            labelPanel.add(groupIndicator, BorderLayout.EAST);

            if (GuiUtilities.isMacOs()) {
                // FIXME: does this look okay?
                add(closeButton, BorderLayout.WEST);
                add(labelPanel, BorderLayout.CENTER);
                add(outputSpinner, BorderLayout.EAST);
            } else {
                add(labelPanel, BorderLayout.WEST);
                add(outputSpinner, BorderLayout.CENTER);
                add(closeButton, BorderLayout.EAST);
            }
        }
        
        private JButton makeCloseButton() {
            final JButton button = GuiUtilities.isGtk() ? makeGtkCloseButton() : Buttons.makeCloseTabButton();
            button.addActionListener(new ActionListener() {
                public void actionPerformed(ActionEvent e) {
                    terminalPane.doCheckedCloseAction();
                }
            });
            return button;
        }
        
        private JButton makeGtkCloseButton() {
            final JButton button = new JButton(GnomeStockIcon.getStockIcon("gtk-close", GnomeStockIcon.Size.GTK_ICON_SIZE_MENU));
            // In Firefox and GEdit, the only Gnome applications I know with closeable tabs...
            // ...the border is pulled tight around the icon...
            button.setBorder(BorderFactory.createEmptyBorder(2, 2, 2, 2));
            // ...and is only visible on rollover.
            button.setContentAreaFilled(false);
            button.addMouseListener(new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent e) {
                    button.setContentAreaFilled(true);
                }
                
                @Override public void mouseExited(MouseEvent e) {
                    button.setContentAreaFilled(false);
                }
            });
            // We don't want a focus ring, nor do we want to accept the focus.
            button.setFocusPainted(false);
            button.setFocusable(false);
            return button;
        }
        
        public void stopActivityDisplay() {
            outputSpinner.setPainted(false);
        }

        public void stateChanged(ChangeEvent e) {
            if (!terminalPane.isShowing()) {
                outputSpinner.setPainted(true);
                outputSpinner.animateOneFrame();
            }
        }
        
        public void setTitle(String title) {
            label.setText(title);
        }

        public void setGroupId(Integer groupId) {
            this.groupId = groupId;
            if (groupId != null) {
                TabGroup group = tabGroups.get(groupId);
                if (group != null) {
                    groupIndicator.setColor(group.getColor());
                    groupIndicator.setNumber(groupId);
                    groupIndicator.setVisible(true);
                } else {
                    groupIndicator.setVisible(false);
                }
            } else {
                groupIndicator.setVisible(false);
            }
        }
    }

    /**
     * Small colored indicator showing group membership.
     */
    private static class GroupIndicator extends JComponent {
        private Color color;
        private int number;

        public GroupIndicator() {
            setPreferredSize(new Dimension(16, 16));
            setVisible(false);
        }

        public void setColor(Color color) {
            this.color = color;
            repaint();
        }

        public void setNumber(int number) {
            this.number = number;
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            if (!isVisible() || color == null) {
                return;
            }

            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

            // Draw filled circle
            int size = Math.min(getWidth(), getHeight()) - 2;
            int x = (getWidth() - size) / 2;
            int y = (getHeight() - size) / 2;

            g2.setColor(color);
            g2.fillOval(x, y, size, size);

            // Draw number
            g2.setColor(Color.BLACK);
            g2.setFont(g2.getFont().deriveFont(Font.BOLD, 9f));
            FontMetrics fm = g2.getFontMetrics();
            String text = String.valueOf(number);
            int textX = x + (size - fm.stringWidth(text)) / 2;
            int textY = y + ((size - fm.getHeight()) / 2) + fm.getAscent();
            g2.drawString(text, textX, textY);

            g2.dispose();
        }
    }

    /**
     * Tab component for a collapsed group (shown in the tab header).
     */
    private class CollapsedGroupTabComponent extends JPanel {
        private final TabGroup group;

        public CollapsedGroupTabComponent(TabGroup group) {
            super(new BorderLayout(4, 0));
            this.group = group;
            setOpaque(false);

            // Group name label
            JLabel nameLabel = new JLabel(group.getDisplayName());
            nameLabel.setOpaque(false);

            // Group indicator
            GroupIndicator indicator = new GroupIndicator();
            indicator.setColor(group.getColor());
            indicator.setNumber(group.getGroupId());
            indicator.setVisible(true);
            indicator.setPreferredSize(new Dimension(16, 16));

            add(nameLabel, BorderLayout.CENTER);
            add(indicator, BorderLayout.EAST);
        }

        public void updateName() {
            // Find and update the name label
            for (Component c : getComponents()) {
                if (c instanceof JLabel) {
                    ((JLabel) c).setText(group.getDisplayName());
                    break;
                }
            }
        }
    }

    /**
     * Placeholder component shown when a group is collapsed.
     */
    private class CollapsedGroupComponent extends JPanel {
        private final TabGroup group;

        public CollapsedGroupComponent(TabGroup group) {
            super(new BorderLayout());
            this.group = group;

            // Create a panel to hold both the large number and the small indicator
            JPanel contentPanel = new JPanel(new BorderLayout(4, 0));
            contentPanel.setOpaque(true);
            contentPanel.setBackground(group.getColor());
            contentPanel.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(group.getColor().darker(), 2),
                BorderFactory.createEmptyBorder(4, 8, 4, 8)
            ));

            // Large number label
            JLabel label = new JLabel(String.valueOf(group.getGroupId()));
            label.setFont(label.getFont().deriveFont(Font.BOLD, 20f));
            label.setForeground(Color.WHITE);
            label.setHorizontalAlignment(SwingConstants.CENTER);
            label.setOpaque(false);

            contentPanel.add(label, BorderLayout.CENTER);

            add(contentPanel, BorderLayout.CENTER);
            setOpaque(false);

            // Click to expand
            addMouseListener(new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent e) {
                    if (e.getClickCount() == 1) {
                        toggleGroupExpansion(group.getGroupId());
                    }
                }
            });

            updateTooltip();
        }

        public void updateTooltip() {
            setToolTipText(group.getDisplayName() + " (" + group.getOrderedMembers().size() + " tabs) - Click to expand");
        }

        public int getGroupId() {
            return group.getGroupId();
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(40, 30);
        }
    }

    /**
     * Ensures that when we change tab, we give focus to that terminal.
     */
    private class TerminalFocuser implements ChangeListener {
        public void stateChanged(ChangeEvent e) {
            final Component selected = getSelectedComponent();
            if (selected instanceof JTerminalPane) {
                final JTerminalPane terminalPane = (JTerminalPane) selected;
                GuiUtilities.invokeLater(() -> {
                    terminalPane.requestFocus();
                    terminalPane.getHost().updateFrameTitle();
                });
            }
            // Collapsed group placeholders don't need focus
        }
    }
}

package terminator;

import java.awt.*;
import java.util.*;
import java.util.List;
import terminator.view.JTerminalPane;

/**
 * Represents a group of terminal tabs that can be shown/hidden together.
 */
public class TabGroup {
    private final int groupId;
    private boolean expanded;
    private final List<JTerminalPane> orderedMembers;
    private int placeholderIndex;
    private String name;

    // Color scheme for groups 1-9
    private static final Color[] GROUP_COLORS = {
        new Color(100, 149, 237),  // 1: Cornflower Blue
        new Color(144, 238, 144),  // 2: Light Green
        new Color(255, 182, 193),  // 3: Light Pink
        new Color(255, 218, 185),  // 4: Peach
        new Color(221, 160, 221),  // 5: Plum
        new Color(255, 255, 153),  // 6: Light Yellow
        new Color(255, 160, 122),  // 7: Light Salmon
        new Color(176, 224, 230),  // 8: Powder Blue
        new Color(216, 191, 216)   // 9: Thistle
    };

    public TabGroup(int groupId) {
        this.groupId = groupId;
        this.expanded = true;
        this.orderedMembers = new ArrayList<>();
        this.placeholderIndex = -1;
        this.name = null; // Default to null, will show "Group N"
    }

    public int getGroupId() {
        return groupId;
    }

    public boolean isExpanded() {
        return expanded;
    }

    public void setExpanded(boolean expanded) {
        this.expanded = expanded;
    }

    public int getPlaceholderIndex() {
        return placeholderIndex;
    }

    public void setPlaceholderIndex(int index) {
        this.placeholderIndex = index;
    }

    public void addMember(JTerminalPane terminal) {
        if (!orderedMembers.contains(terminal)) {
            orderedMembers.add(terminal);
        }
    }

    public void addMemberAt(int index, JTerminalPane terminal) {
        if (!orderedMembers.contains(terminal)) {
            orderedMembers.add(index, terminal);
        }
    }

    public void removeMember(JTerminalPane terminal) {
        orderedMembers.remove(terminal);
    }

    public boolean containsMember(JTerminalPane terminal) {
        return orderedMembers.contains(terminal);
    }

    public List<JTerminalPane> getOrderedMembers() {
        return Collections.unmodifiableList(orderedMembers);
    }

    public boolean isEmpty() {
        return orderedMembers.isEmpty();
    }

    public Color getColor() {
        if (groupId >= 1 && groupId <= 9) {
            return GROUP_COLORS[groupId - 1];
        }
        return Color.GRAY;
    }

    /**
     * Get the first (anchor) member of the group.
     * This is used to determine where the collapsed placeholder should appear.
     */
    public JTerminalPane getAnchorMember() {
        return orderedMembers.isEmpty() ? null : orderedMembers.get(0);
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    /**
     * Get the display name for this group. Returns custom name if set, otherwise "Group N".
     */
    public String getDisplayName() {
        if (name != null && !name.trim().isEmpty()) {
            return name;
        }
        return "Group " + groupId;
    }
}

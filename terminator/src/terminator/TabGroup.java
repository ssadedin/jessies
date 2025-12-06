package terminator;

import java.util.*;
import terminator.view.JTerminalPane;

/**
 * Represents a group of terminal tabs that can be shown/hidden together.
 */
public class TabGroup {
    private final int groupId;
    private boolean expanded;
    private final Set<JTerminalPane> members;

    public TabGroup(int groupId) {
        this.groupId = groupId;
        this.expanded = true;
        this.members = new HashSet<>();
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

    public void addMember(JTerminalPane terminal) {
        members.add(terminal);
        System.err.println("Added terminal to group " + groupId + ": " + terminal.getTerminalName());
    }

    public void removeMember(JTerminalPane terminal) {
        members.remove(terminal);
        System.err.println("Removed terminal from group " + groupId + ": " + terminal.getTerminalName());
    }

    public boolean containsMember(JTerminalPane terminal) {
        return members.contains(terminal);
    }

    public Set<JTerminalPane> getMembers() {
        return Collections.unmodifiableSet(members);
    }

    public boolean isEmpty() {
        return members.isEmpty();
    }
}

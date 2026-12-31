package terminator.terminal.escape;

import e.util.*;
import java.awt.Color;
import java.awt.Toolkit;
import java.awt.datatransfer.Clipboard;
import java.awt.datatransfer.StringSelection;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

import terminator.*;
import terminator.model.*;
import terminator.terminal.*;

/**
 * An XTermEscapeAction performs the action associated with an XTerm OSC (Operating System Command) escape sequence.
 * XTerm escape sequences always start with a ']' character, followed by a number.
 * An optional ';' follows, marking the start of a BEL-terminated string.
 * We strip off the initial ']' and the BEL terminator, if present, in the constructor, since they contain no information.
 * FIXME: this is probably a mistake if we're planning on outputting the sequence in toString, or if we ever support other OSCs.
 */
public class XTermEscapeAction implements TerminalAction {
    private TerminalControl control;
    private String sequence;
    
    public XTermEscapeAction(TerminalControl control, String sequence) {
        this.control = control;
        
        // Trim off the initial ']', and the terminating BEL character (if present).
        // An ESC-backslash (ST) terminator never reaches us: TerminalControl consumes it.
        if (sequence.charAt(sequence.length() - 1) == '\007') {
            this.sequence = sequence.substring(1, sequence.length() - 1);
        } else {
            this.sequence = sequence.substring(1);
        }
    }

    /**
     * Handles the special escape sequence from xterm, called OSC by ECMA.
     * https://invisible-island.net/xterm/ctlseqs/ctlseqs.html#h2-Operating-System-Commands
     *
     * XTerm escape sequences: ESC ] Ps;Pt BEL
     *       0 = change icon name and window title
     *       2 = change window title
     *      10 = get/set text foreground color
     *      11 = get/set text background color
     *      52 = set clipboard
     * 
     * libvte supports arbitrary hyperlinks.
     * See https://gist.github.com/egmontkob/eb114294efbcd5adb1944c9f3cb5feda.
     */
    public void perform(TerminalModel model) {
        int index = sequence.indexOf(';');
        if (index != -1) {
            int ps;
            try {
                ps = Integer.parseInt(sequence.substring(0, index));
            } catch (NumberFormatException ex) {
                Log.warn("Unsupported XTerm escape sequence \"" + StringUtilities.escapeForJava(sequence) + "\".");
                return;
            }
            String pt = sequence.substring(index + 1);
            switch (ps) {
                case 0:
                case 2:
                    model.setWindowTitle(pt);
                    return;
                case 10:
                case 11:
                    // We currently only support getting the colors.
                    if (pt.equals("?")) {
                        String key = ps == 10 ? TerminatorPreferences.FOREGROUND_COLOR : TerminatorPreferences.BACKGROUND_COLOR;
                        Color c = Terminator.getPreferences().getColor(key);
                        String r = Integer.toHexString(c.getRed());
                        String g = Integer.toHexString(c.getGreen());
                        String b = Integer.toHexString(c.getBlue());
                        // Experimentation with xterm suggests that it just duplicates the "true" 8 bits into the top 8 bits.
                        control.sendUtf8String(Ascii.ESC + "]" + ps + ";rgb:" + r + r + "/" + g + g + "/" + b + b + Ascii.BEL);
                        return;
                    }
                    break;
                case 52:
                    setClipboard(pt);
                    return;
            }
        }
        Log.warn("Unsupported XTerm escape sequence \"" + StringUtilities.escapeForJava(sequence) + "\".");
    }
    
    /**
     * OSC 52: ESC ] 52 ; Pc ; Pd ST
     * Pc names the selection(s) to set ("c" clipboard, "p" primary, "s" select; empty means "s0"),
     * Pd is the base64-encoded data, or "?" to query (which we don't support, for security).
     */
    private void setClipboard(String pt) {
        if (!Terminator.getPreferences().getBoolean(TerminatorPreferences.ENABLE_TERMINAL_CLIPBOARD_ACCESS)) {
            return;
        }
        int semicolon = pt.indexOf(';');
        if (semicolon == -1) {
            Log.warn("Malformed OSC 52 sequence (no data parameter).");
            return;
        }
        String targets = pt.substring(0, semicolon);
        String data = pt.substring(semicolon + 1);
        if (data.equals("?")) {
            return;
        }
        String contents;
        try {
            // Be lenient about embedded whitespace and missing padding.
            contents = new String(Base64.getMimeDecoder().decode(data), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException ex) {
            Log.warn("Failed to decode OSC 52 clipboard data.", ex);
            return;
        }
        StringSelection selection = new StringSelection(contents);
        Toolkit toolkit = Toolkit.getDefaultToolkit();
        // Always set the clipboard: that's what users (and the programs sending this) expect,
        // even when only the primary selection was asked for.
        toolkit.getSystemClipboard().setContents(selection, null);
        if (targets.isEmpty() || targets.indexOf('p') != -1 || targets.indexOf('s') != -1) {
            Clipboard primary = toolkit.getSystemSelection(); // null on platforms without one, e.g. macOS.
            if (primary != null) {
                primary.setContents(selection, null);
            }
        }
    }
    
    @Override public String toString() {
        return "XTermEscapeAction[" + StringUtilities.escapeForJava(sequence) + "]";
    }
}

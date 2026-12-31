package terminator.graphics;

/**
 * Removes graphics APC payloads from the terminal activity log. The log is
 * enabled by default, and writing multi-megabyte image payloads to it would
 * waste space and leak image contents.
 */
public final class ApcLogFilter {
    private static final String PLACEHOLDER = "[graphics omitted]";
    private static final char ESC = '\u001b';
    
    private boolean inApc;
    private boolean pendingEsc;
    private boolean apcSawEsc;
    
    public void reset() {
        inApc = false;
        pendingEsc = false;
        apcSawEsc = false;
    }
    
    /**
     * Quick check to avoid allocating when a buffer contains no APC data.
     * Returns true if this buffer starts/ends an APC or we are already inside
     * one.
     */
    public boolean mightFilter(char[] input, int length) {
        if (inApc || pendingEsc) {
            return true;
        }
        for (int i = 0; i < length; ++i) {
            if (input[i] == ESC) {
                if (i + 1 < length) {
                    if (input[i + 1] == '_') {
                        return true;
                    }
                } else {
                    // The next buffer might begin with '_'.
                    return true;
                }
            }
        }
        return false;
    }
    
    public String filter(char[] input, int length) {
        StringBuilder output = new StringBuilder(length);
        for (int i = 0; i < length; ++i) {
            char ch = input[i];
            if (inApc) {
                if (apcSawEsc) {
                    if (ch == '\\') {
                        inApc = false;
                        apcSawEsc = false;
                        // The placeholder was already emitted at the APC start.
                    } else {
                        apcSawEsc = ch == ESC;
                    }
                } else if (ch == ESC) {
                    apcSawEsc = true;
                }
                continue;
            }
            if (pendingEsc) {
                pendingEsc = false;
                if (ch == '_') {
                    inApc = true;
                    apcSawEsc = false;
                    output.append(PLACEHOLDER);
                    continue;
                }
                output.append(ESC).append(ch);
                continue;
            }
            if (ch == ESC) {
                pendingEsc = true;
                continue;
            }
            output.append(ch);
        }
        return output.toString();
    }
}

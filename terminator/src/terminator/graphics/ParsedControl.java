package terminator.graphics;

/**
 * Mutable accumulator used while parsing and merging chunked Kitty graphics
 * control data. Values follow the defaults in the Kitty graphics protocol.
 */
final class ParsedControl {
    char action = 't';
    int quiet = 0;
    boolean quietPresent = false;
    int format = 32;
    char medium = 'd';
    int width = 0;
    int height = 0;
    long imageId = 0;
    long imageNumber = 0;
    long placementId = 0;
    char compression = 0;
    boolean more = false;
    int sourceX = 0;
    int sourceY = 0;
    int sourceWidth = 0;
    int sourceHeight = 0;
    int offsetX = 0;
    int offsetY = 0;
    int columns = 0;
    int rows = 0;
    int zIndex = 0;
    boolean cursorStatic = false;
    int sampling = 0;
    boolean unicodePlaceholder = false;
    boolean relativePlacement = false;
    char deleteWhat = 'a';
    char featureAction = 0;
    boolean transientHint = false;
    
    ParsedControl copy() {
        ParsedControl copy = new ParsedControl();
        copy.action = action;
        copy.quiet = quiet;
        copy.quietPresent = quietPresent;
        copy.format = format;
        copy.medium = medium;
        copy.width = width;
        copy.height = height;
        copy.imageId = imageId;
        copy.imageNumber = imageNumber;
        copy.placementId = placementId;
        copy.compression = compression;
        copy.more = more;
        copy.sourceX = sourceX;
        copy.sourceY = sourceY;
        copy.sourceWidth = sourceWidth;
        copy.sourceHeight = sourceHeight;
        copy.offsetX = offsetX;
        copy.offsetY = offsetY;
        copy.columns = columns;
        copy.rows = rows;
        copy.zIndex = zIndex;
        copy.cursorStatic = cursorStatic;
        copy.sampling = sampling;
        copy.unicodePlaceholder = unicodePlaceholder;
        copy.relativePlacement = relativePlacement;
        copy.deleteWhat = deleteWhat;
        copy.featureAction = featureAction;
        copy.transientHint = transientHint;
        return copy;
    }
    
    GraphicsCommand toCommand() {
        return new GraphicsCommand(this);
    }
    
    static ParsedControl parse(String control) throws GraphicsException {
        ParsedControl parsed = new ParsedControl();
        if (control.isEmpty()) {
            return parsed;
        }
        // Trailing or leading commas are tolerated by a number of clients.
        int start = 0;
        while (start <= control.length()) {
            int end = control.indexOf(',', start);
            if (end == -1) {
                end = control.length();
            }
            if (end > start) {
                parsePair(parsed, control.substring(start, end));
            }
            if (end == control.length()) {
                break;
            }
            start = end + 1;
        }
        return parsed;
    }
    
    private static void parsePair(ParsedControl parsed, String pair) throws GraphicsException {
        int equals = pair.indexOf('=');
        if (equals <= 0 || equals != 1 || equals == pair.length() - 1) {
            throw new GraphicsException("EINVAL: malformed graphics control data");
        }
        char key = pair.charAt(0);
        String value = pair.substring(2);
        switch (key) {
            case 'a':
                parsed.action = singleChar(key, value);
                break;
            case 'q':
                parsed.quiet = unsignedInt(key, value);
                if (parsed.quiet > 2) {
                    throw new GraphicsException("EINVAL: invalid quiet mode");
                }
                parsed.quietPresent = true;
                break;
            case 'f':
                parsed.format = unsignedInt(key, value);
                break;
            case 't':
                parsed.medium = singleChar(key, value);
                break;
            case 's':
                parsed.width = nonNegativeInt(key, value);
                break;
            case 'v':
                parsed.height = nonNegativeInt(key, value);
                break;
            case 'S':
            case 'O':
                // Only meaningful for file/shared-memory transmission, which is unsupported.
                unsignedInt(key, value);
                break;
            case 'i':
                parsed.imageId = unsigned32(key, value);
                break;
            case 'I':
                parsed.imageNumber = unsigned32(key, value);
                break;
            case 'p':
                parsed.placementId = unsigned32(key, value);
                break;
            case 'o':
                parsed.compression = singleChar(key, value);
                break;
            case 'm':
                parsed.more = unsignedInt(key, value) != 0;
                break;
            case 'N':
                int usage = unsignedInt(key, value);
                parsed.transientHint = (usage & 1) != 0;
                break;
            case 'x':
                parsed.sourceX = nonNegativeInt(key, value);
                break;
            case 'y':
                parsed.sourceY = nonNegativeInt(key, value);
                break;
            case 'w':
                parsed.sourceWidth = nonNegativeInt(key, value);
                break;
            case 'h':
                parsed.sourceHeight = nonNegativeInt(key, value);
                break;
            case 'X':
                parsed.offsetX = nonNegativeInt(key, value);
                break;
            case 'Y':
                parsed.offsetY = nonNegativeInt(key, value);
                break;
            case 'c':
                parsed.columns = nonNegativeInt(key, value);
                break;
            case 'r':
                parsed.rows = nonNegativeInt(key, value);
                break;
            case 'C':
                int cursorMovement = nonNegativeInt(key, value);
                if (cursorMovement > 1) {
                    throw new GraphicsException("EINVAL: invalid cursor movement policy");
                }
                parsed.cursorStatic = cursorMovement == 1;
                break;
            case 'U':
                parsed.unicodePlaceholder = unsignedInt(key, value) != 0;
                break;
            case 'k':
                parsed.sampling = nonNegativeInt(key, value);
                break;
            case 'z':
                parsed.zIndex = signedInt(key, value);
                break;
            case 'P':
            case 'Q':
                unsigned32(key, value);
                parsed.relativePlacement = true;
                break;
            case 'H':
            case 'V':
                signedInt(key, value);
                parsed.relativePlacement = true;
                break;
            case 'd':
                parsed.deleteWhat = singleChar(key, value);
                break;
            case 'e':
                parsed.featureAction = singleChar(key, value);
                break;
            default:
                // Unknown keys are ignored for forward compatibility, matching Kitty/Ghostty.
                break;
        }
    }
    
    private static char singleChar(char key, String value) throws GraphicsException {
        if (value.length() != 1) {
            throw new GraphicsException("EINVAL: key " + key + " expects a single character");
        }
        return value.charAt(0);
    }
    
    private static int unsignedInt(char key, String value) throws GraphicsException {
        long parsed = parseLong(key, value);
        if (parsed < 0 || parsed > Integer.MAX_VALUE) {
            throw new GraphicsException("EINVAL: invalid value for key " + key);
        }
        return (int) parsed;
    }
    
    private static int nonNegativeInt(char key, String value) throws GraphicsException {
        long parsed = parseLong(key, value);
        if (parsed < 0 || parsed > Integer.MAX_VALUE) {
            throw new GraphicsException("EINVAL: invalid value for key " + key);
        }
        return (int) parsed;
    }
    
    private static int signedInt(char key, String value) throws GraphicsException {
        long parsed = parseLong(key, value);
        if (parsed < Integer.MIN_VALUE || parsed > Integer.MAX_VALUE) {
            throw new GraphicsException("EINVAL: invalid value for key " + key);
        }
        return (int) parsed;
    }
    
    private static long unsigned32(char key, String value) throws GraphicsException {
        long parsed = parseLong(key, value);
        if (parsed < 0 || parsed > 0xFFFFFFFFL) {
            throw new GraphicsException("EINVAL: invalid value for key " + key);
        }
        return parsed;
    }
    
    private static long parseLong(char key, String value) throws GraphicsException {
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException ex) {
            throw new GraphicsException("EINVAL: invalid value for key " + key);
        }
    }
}

package terminator.graphics;

/**
 * The control data from one Kitty graphics command, after chunk assembly. The
 * payload itself is decoded and validated separately by GraphicsProtocol so a
 * command object never has to retain multi-megabyte base64 text.
 */
public final class GraphicsCommand {
    public final char action;
    public final int quiet;
    public final int format;
    public final char medium;
    public final int width;
    public final int height;
    public final long imageId;
    public final long imageNumber;
    public final long placementId;
    public final char compression;
    public final boolean more;
    public final int sourceX;
    public final int sourceY;
    public final int sourceWidth;
    public final int sourceHeight;
    public final int offsetX;
    public final int offsetY;
    public final int columns;
    public final int rows;
    public final int zIndex;
    public final boolean cursorStatic;
    public final int sampling;
    public final boolean unicodePlaceholder;
    public final boolean relativePlacement;
    public final char deleteWhat;
    public final char featureAction;
    public final boolean transientHint;
    
    GraphicsCommand(ParsedControl control) {
        this.action = control.action;
        this.quiet = control.quiet;
        this.format = control.format;
        this.medium = control.medium;
        this.width = control.width;
        this.height = control.height;
        this.imageId = control.imageId;
        this.imageNumber = control.imageNumber;
        this.placementId = control.placementId;
        this.compression = control.compression;
        this.more = control.more;
        this.sourceX = control.sourceX;
        this.sourceY = control.sourceY;
        this.sourceWidth = control.sourceWidth;
        this.sourceHeight = control.sourceHeight;
        this.offsetX = control.offsetX;
        this.offsetY = control.offsetY;
        this.columns = control.columns;
        this.rows = control.rows;
        this.zIndex = control.zIndex;
        this.cursorStatic = control.cursorStatic;
        this.sampling = control.sampling;
        this.unicodePlaceholder = control.unicodePlaceholder;
        this.relativePlacement = control.relativePlacement;
        this.deleteWhat = control.deleteWhat;
        this.featureAction = control.featureAction;
        this.transientHint = control.transientHint;
    }
    
    public boolean hasIdentifier() {
        return imageId != 0 || imageNumber != 0;
    }
}

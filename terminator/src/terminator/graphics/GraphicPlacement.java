package terminator.graphics;

import terminator.model.TextLine;

/**
 * One placement of an image. The anchor is the TextLine object itself so that
 * existing scrolling and alternate-screen machinery moves it with its text.
 */
public final class GraphicPlacement {
    public final long imageId;
    public final long placementId;
    public final TextLine anchorLine;
    public final int column;
    public final int sourceX;
    public final int sourceY;
    public final int sourceWidth;
    public final int sourceHeight;
    public final int offsetX;
    public final int offsetY;
    public final int columns;
    public final int rows;
    public final int cellColumns;
    public final int cellRows;
    public final int zIndex;
    public final int sampling;
    public final boolean cursorStatic;
    public final boolean alternateScreen;
    public final int cellWidth;
    public final int cellHeight;
    public final long creationOrder;
    
    private static final int MAX_DIMENSION = 1_000_000;
    
    private static int clampPixels(long value) {
        return (int) Math.max(1L, Math.min(MAX_DIMENSION, value));
    }
    
    /** Destination width in pixels at the supplied cell size. */
    public int getDestinationWidth(int currentCellWidth, int currentCellHeight) {
        if (columns > 0) {
            return clampPixels((long) columns * currentCellWidth);
        }
        if (rows > 0) {
            double width = rows * (double) currentCellHeight * sourceWidth / Math.max(1, sourceHeight);
            return clampPixels(Math.round(width));
        }
        double scale = Math.min(currentCellWidth / (double) Math.max(1, cellWidth), currentCellHeight / (double) Math.max(1, cellHeight));
        return clampPixels(Math.round(sourceWidth * scale));
    }
    
    /** Destination height in pixels at the supplied cell size. */
    public int getDestinationHeight(int currentCellWidth, int currentCellHeight) {
        if (rows > 0) {
            return clampPixels((long) rows * currentCellHeight);
        }
        if (columns > 0) {
            double height = columns * (double) currentCellWidth * sourceHeight / Math.max(1, sourceWidth);
            return clampPixels(Math.round(height));
        }
        double scale = Math.min(currentCellWidth / (double) Math.max(1, cellWidth), currentCellHeight / (double) Math.max(1, cellHeight));
        return clampPixels(Math.round(sourceHeight * scale));
    }
    
    public int getDestinationOffsetX(int currentCellWidth) {
        long value = Math.round(offsetX * currentCellWidth / (double) Math.max(1, cellWidth));
        return (int) Math.max(0L, Math.min(MAX_DIMENSION, value));
    }
    
    public int getDestinationOffsetY(int currentCellHeight) {
        long value = Math.round(offsetY * currentCellHeight / (double) Math.max(1, cellHeight));
        return (int) Math.max(0L, Math.min(MAX_DIMENSION, value));
    }
    
    GraphicPlacement(long imageId, long placementId, TextLine anchorLine, int column,
                     int sourceX, int sourceY, int sourceWidth, int sourceHeight,
                     int offsetX, int offsetY, int columns, int rows,
                     int cellColumns, int cellRows, int zIndex, int sampling,
                     boolean cursorStatic, boolean alternateScreen, int cellWidth, int cellHeight, long creationOrder) {
        this.imageId = imageId;
        this.placementId = placementId;
        this.anchorLine = anchorLine;
        this.column = column;
        this.sourceX = sourceX;
        this.sourceY = sourceY;
        this.sourceWidth = sourceWidth;
        this.sourceHeight = sourceHeight;
        this.offsetX = offsetX;
        this.offsetY = offsetY;
        this.columns = columns;
        this.rows = rows;
        this.cellColumns = cellColumns;
        this.cellRows = cellRows;
        this.zIndex = zIndex;
        this.sampling = sampling;
        this.cursorStatic = cursorStatic;
        this.alternateScreen = alternateScreen;
        this.cellWidth = cellWidth;
        this.cellHeight = cellHeight;
        this.creationOrder = creationOrder;
    }
}

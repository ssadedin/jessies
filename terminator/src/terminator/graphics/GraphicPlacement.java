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
    public final int cellWidth;
    public final int cellHeight;
    public final long creationOrder;
    
    GraphicPlacement(long imageId, long placementId, TextLine anchorLine, int column,
                     int sourceX, int sourceY, int sourceWidth, int sourceHeight,
                     int offsetX, int offsetY, int columns, int rows,
                     int cellColumns, int cellRows, int zIndex, int sampling,
                     boolean cursorStatic, int cellWidth, int cellHeight, long creationOrder) {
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
        this.cellWidth = cellWidth;
        this.cellHeight = cellHeight;
        this.creationOrder = creationOrder;
    }
}

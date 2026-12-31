package terminator.graphics;

import java.awt.Dimension;
import terminator.terminal.*;
import terminator.model.*;
import e.util.Ascii;

/**
 * Applies a completed graphics operation to the terminal model on the EDT and
 * sends any protocol response through the terminal's PTY writer.
 */
public final class GraphicsAction implements TerminalAction {
    private final TerminalControl control;
    private final GraphicsOperation operation;
    
    public GraphicsAction(TerminalControl control, GraphicsOperation operation) {
        this.control = control;
        this.operation = operation;
    }
    
    public void perform(final TerminalModel model) {
        Location cursor = model.getCursorPosition();
        TextLine anchorLine = model.getTextLine(cursor.getLineIndex());
        Dimension cell = model.getCellPixelSize();
        GraphicsStore.Context context = new GraphicsStore.Context() {
            public int getFirstDisplayLine() {
                return model.getFirstDisplayLine();
            }
            
            public int getLineCount() {
                return model.getLineCount();
            }
            
            public int getLineIndex(TextLine line) {
                if (line == null) {
                    return -1;
                }
                for (int i = 0; i < model.getLineCount(); ++i) {
                    if (model.getTextLine(i) == line) {
                        return i;
                    }
                }
                return -1;
            }
            
            public int getCursorLineIndex() {
                return model.getCursorPosition().getLineIndex();
            }
            
            public int getCursorColumn() {
                return model.getCursorPosition().getCharOffset();
            }
        };
        GraphicsStore.Result result = model.getGraphicsStore().execute(
                operation, context, anchorLine, cursor.getCharOffset(),
                Math.max(1, cell.width), Math.max(1, cell.height));
        if (result.message == null) {
            return;
        }
        GraphicsCommand command = operation.command;
        if (command == null || !command.hasIdentifier()) {
            return;
        }
        boolean ok = result.message.equals("OK");
        if (command.quiet == 2 || (ok && command.quiet == 1)) {
            return;
        }
        control.sendUtf8String(formatResponse(command, result));
    }
    
    static String formatResponse(GraphicsCommand command, GraphicsStore.Result result) {
        long imageId = result.responseImageId != 0 ? result.responseImageId : command.imageId;
        long imageNumber = result.responseImageNumber != 0 ? result.responseImageNumber : command.imageNumber;
        long placementId = result.responsePlacementId != 0 ? result.responsePlacementId : command.placementId;
        StringBuilder response = new StringBuilder();
        response.append(Ascii.ESC).append("_G");
        boolean hasKey = false;
        if (imageId != 0 && imageNumber != 0) {
            response.append("i=").append(imageId).append(",I=").append(imageNumber);
            hasKey = true;
        } else if (imageId != 0) {
            response.append("i=").append(imageId);
            hasKey = true;
        } else if (imageNumber != 0) {
            response.append("I=").append(imageNumber);
            hasKey = true;
        }
        if (placementId != 0 && imageId != 0) {
            if (hasKey) {
                response.append(',');
            }
            response.append("p=").append(placementId);
            hasKey = true;
        }
        if (hasKey) {
            response.append(';');
        }
        response.append(result.message).append(Ascii.ESC).append("\\");
        return response.toString();
    }
    
    @Override public String toString() {
        return "GraphicsAction[" + (operation == null ? "null" : operation.command) + "]";
    }
}

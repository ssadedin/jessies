package terminator.graphics;

/**
 * A completed graphics command ready to be applied to terminal state on the
 * Swing event dispatch thread. Image decoding has already happened on the PTY
 * reader thread.
 */
public final class GraphicsOperation {
    public final GraphicsCommand command;
    public final GraphicImage image;
    public final String error;
    
    private GraphicsOperation(GraphicsCommand command, GraphicImage image, String error) {
        this.command = command;
        this.image = image;
        this.error = error;
    }
    
    static GraphicsOperation ok(GraphicsCommand command, GraphicImage image) {
        return new GraphicsOperation(command, image, null);
    }
    
    static GraphicsOperation error(GraphicsCommand command, String error) {
        return new GraphicsOperation(command, null, error);
    }
}

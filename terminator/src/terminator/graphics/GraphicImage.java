package terminator.graphics;

import java.awt.image.BufferedImage;

/**
 * Decoded pixel data once. Placements refer to an image by id rather than
 * retaining duplicate copies of the pixels.
 */
public final class GraphicImage {
    private long id;
    public final int width;
    public final int height;
    public final BufferedImage image;
    public final long byteSize;
    public final boolean transientHint;
    long useCounter;
    
    GraphicImage(long id, int width, int height, BufferedImage image, boolean transientHint) {
        this.id = id;
        this.width = width;
        this.height = height;
        this.image = image;
        this.byteSize = (long) width * height * 4L;
        this.transientHint = transientHint;
    }
    
    public long getId() {
        return id;
    }
    
    void setId(long id) {
        this.id = id;
    }
}

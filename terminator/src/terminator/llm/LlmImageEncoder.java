package terminator.llm;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import javax.imageio.ImageIO;
import org.jessies.test.*;
import static org.jessies.test.Assert.*;

/**
 * Turns decoded terminal images into the data URLs expected by OpenAI-compatible
 * vision models. Large images are scaled down so a single terminal image does not
 * dominate the request size.
 */
public final class LlmImageEncoder {
    public static final int MAX_DIMENSION = 1536;
    private static final int MAX_IMAGES = 4;
    
    public record EncodedImage(String dataUrl, String description) {
    }
    
    private LlmImageEncoder() {
    }
    
    static List<EncodedImage> encodeAll(List<TerminalSnapshot.CapturedImage> images, List<String> warnings) {
        ArrayList<EncodedImage> encoded = new ArrayList<>();
        int index = 1;
        for (TerminalSnapshot.CapturedImage image : images) {
            if (encoded.size() >= MAX_IMAGES) {
                warnings.add("Only the first " + MAX_IMAGES + " visible terminal images were attached.");
                break;
            }
            try {
                encoded.add(encode(image.image(), index++));
            } catch (IOException | RuntimeException ex) {
                warnings.add("Couldn't attach visible terminal image: " + ex.getMessage());
            }
        }
        return List.copyOf(encoded);
    }
    
    static EncodedImage encode(BufferedImage source, int index) throws IOException {
        BufferedImage outputImage = source;
        int sourceWidth = source.getWidth();
        int sourceHeight = source.getHeight();
        if (sourceWidth > MAX_DIMENSION || sourceHeight > MAX_DIMENSION) {
            double scale = Math.min(MAX_DIMENSION / (double) sourceWidth, MAX_DIMENSION / (double) sourceHeight);
            int width = Math.max(1, (int) Math.round(sourceWidth * scale));
            int height = Math.max(1, (int) Math.round(sourceHeight * scale));
            outputImage = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = outputImage.createGraphics();
            try {
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                g.drawImage(source, 0, 0, width, height, null);
            } finally {
                g.dispose();
            }
        }
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        if (!ImageIO.write(outputImage, "png", output)) {
            throw new IOException("no PNG encoder is available");
        }
        byte[] bytes = output.toByteArray();
        String dataUrl = "data:image/png;base64," + Base64.getEncoder().encodeToString(bytes);
        StringBuilder description = new StringBuilder();
        description.append("visible image ").append(index)
                .append(" (").append(sourceWidth).append('x').append(sourceHeight);
        if (outputImage.getWidth() != sourceWidth || outputImage.getHeight() != sourceHeight) {
            description.append(" scaled to ").append(outputImage.getWidth()).append('x').append(outputImage.getHeight());
        }
        description.append(", PNG, ").append(bytes.length).append(" bytes)");
        return new EncodedImage(dataUrl, description.toString());
    }
    
    @Test private static void testScalesLargeImages() throws IOException {
        java.awt.image.BufferedImage image = new java.awt.image.BufferedImage(2000, 1000, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        EncodedImage encoded = encode(image, 1);
        Assert.contains(encoded.description(), "scaled to 1536x768");
        Assert.startsWith(encoded.dataUrl(), "data:image/png;base64,");
    }
}

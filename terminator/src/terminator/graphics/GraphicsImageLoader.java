package terminator.graphics;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;
import javax.imageio.ImageIO;

/**
 * Decodes and validates Kitty graphics payloads. All inputs are bounded before
 * any large allocation or PNG decode takes place.
 */
final class GraphicsImageLoader {
    static GraphicImage decode(GraphicsCommand command, byte[] payload) throws GraphicsException {
        if (command.medium != 'd') {
            throw new GraphicsException("EINVAL: unsupported transmission medium");
        }
        if (command.compression != 0 && command.compression != 'z') {
            throw new GraphicsException("EINVAL: unsupported compression");
        }
        byte[] data = payload;
        if (command.compression == 'z') {
            long limit = command.format == 100 ? GraphicsLimits.MAX_IMAGE_BYTES : expectedRawBytes(command);
            if (limit < 0) {
                limit = GraphicsLimits.MAX_IMAGE_BYTES;
            }
            data = decompressZlib(payload, limit);
        }
        switch (command.format) {
            case 24:
                return decodeRaw(command, data, 3);
            case 32:
                return decodeRaw(command, data, 4);
            case 100:
                return decodePng(command, data);
            default:
                throw new GraphicsException("EINVAL: unsupported format");
        }
    }
    
    private static long expectedRawBytes(GraphicsCommand command) throws GraphicsException {
        if (command.width <= 0 || command.height <= 0) {
            throw new GraphicsException("EINVAL: image dimensions required");
        }
        validateDimensions(command.width, command.height);
        int bytesPerPixel = command.format == 24 ? 3 : 4;
        long expected = (long) command.width * command.height * bytesPerPixel;
        if (expected > GraphicsLimits.MAX_IMAGE_BYTES) {
            throw new GraphicsException("ENOSPC: image is too large");
        }
        return expected;
    }
    
    private static GraphicImage decodeRaw(GraphicsCommand command, byte[] data, int bytesPerPixel) throws GraphicsException {
        long expected = expectedRawBytes(command);
        if (data.length != expected) {
            throw new GraphicsException("EINVAL: image data size does not match dimensions");
        }
        BufferedImage image = new BufferedImage(command.width, command.height, BufferedImage.TYPE_INT_ARGB);
        int[] pixels = ((DataBufferInt) image.getRaster().getDataBuffer()).getData();
        int offset = 0;
        for (int i = 0; i < pixels.length; ++i) {
            int r = data[offset++] & 0xFF;
            int g = data[offset++] & 0xFF;
            int b = data[offset++] & 0xFF;
            int a = bytesPerPixel == 4 ? (data[offset++] & 0xFF) : 0xFF;
            pixels[i] = (a << 24) | (r << 16) | (g << 8) | b;
        }
        return new GraphicImage(command.imageId, command.width, command.height, image, command.transientHint);
    }
    
    private static GraphicImage decodePng(GraphicsCommand command, byte[] data) throws GraphicsException {
        long[] dimensions = validatePngHeader(data);
        int width = (int) dimensions[0];
        int height = (int) dimensions[1];
        BufferedImage image;
        try {
            image = ImageIO.read(new ByteArrayInputStream(data));
        } catch (IOException | RuntimeException ex) {
            throw new GraphicsException("EINVAL: failed to decode PNG");
        }
        if (image == null) {
            throw new GraphicsException("EINVAL: failed to decode PNG");
        }
        if (image.getWidth() != width || image.getHeight() != height) {
            throw new GraphicsException("EINVAL: PNG dimensions do not match header");
        }
        return new GraphicImage(command.imageId, width, height, image, command.transientHint);
    }
    
    private static long[] validatePngHeader(byte[] data) throws GraphicsException {
        byte[] signature = {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A};
        if (data.length < 33) {
            throw new GraphicsException("EINVAL: invalid PNG data");
        }
        for (int i = 0; i < signature.length; ++i) {
            if (data[i] != signature[i]) {
                throw new GraphicsException("EINVAL: invalid PNG signature");
            }
        }
        // First chunk must be an IHDR of length 13.
        if (readBigEndianInt(data, 8) != 13 || data[12] != 'I' || data[13] != 'H' || data[14] != 'D' || data[15] != 'R') {
            throw new GraphicsException("EINVAL: invalid PNG header");
        }
        long width = readBigEndianInt(data, 16) & 0xFFFFFFFFL;
        long height = readBigEndianInt(data, 20) & 0xFFFFFFFFL;
        validateDimensions(width, height);
        long decodedBytes = width * height * 4L;
        if (decodedBytes > GraphicsLimits.MAX_IMAGE_BYTES) {
            throw new GraphicsException("ENOSPC: image is too large");
        }
        return new long[] {width, height};
    }
    
    private static void validateDimensions(long width, long height) throws GraphicsException {
        if (width <= 0 || height <= 0 || width > GraphicsLimits.MAX_DIMENSION || height > GraphicsLimits.MAX_DIMENSION) {
            throw new GraphicsException("EINVAL: invalid or excessive image dimensions");
        }
    }
    
    private static int readBigEndianInt(byte[] data, int offset) {
        return ((data[offset] & 0xFF) << 24)
             | ((data[offset + 1] & 0xFF) << 16)
             | ((data[offset + 2] & 0xFF) << 8)
             | (data[offset + 3] & 0xFF);
    }
    
    private static byte[] decompressZlib(byte[] input, long limit) throws GraphicsException {
        Inflater inflater = new Inflater();
        inflater.setInput(input);
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        try {
            while (!inflater.finished()) {
                int count = inflater.inflate(buffer);
                if (count == 0) {
                    if (inflater.finished()) {
                        break;
                    }
                    throw new GraphicsException("EINVAL: incomplete zlib data");
                }
                if ((long) output.size() + count > limit) {
                    throw new GraphicsException("ENOSPC: decompressed image is too large");
                }
                output.write(buffer, 0, count);
            }
            if (!inflater.finished()) {
                throw new GraphicsException("EINVAL: incomplete zlib data");
            }
        } catch (DataFormatException ex) {
            throw new GraphicsException("EINVAL: invalid zlib data");
        } finally {
            inflater.end();
        }
        return output.toByteArray();
    }
}

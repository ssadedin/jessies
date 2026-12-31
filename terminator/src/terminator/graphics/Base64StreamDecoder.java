package terminator.graphics;

import java.io.ByteArrayOutputStream;

/**
 * Incremental base64 decoder for Kitty graphics payloads.
 *
 * Kitty clients differ in how they chunk: some split one continuous base64
 * stream, while others encode each chunk independently (with padding). This
 * decoder supports both by carrying a partial quartet across chunks and
 * treating padding as the end of that stream segment.
 */
final class Base64StreamDecoder {
    private final long maxBytes;
    private final int[] quartet = new int[4];
    private int quartetLength;
    private boolean afterPadding;
    private long produced;
    
    Base64StreamDecoder(long maxBytes) {
        this.maxBytes = maxBytes;
    }
    
    void feed(char ch, ByteArrayOutputStream output) throws GraphicsException {
        if (ch == '\r' || ch == '\n' || ch == ' ' || ch == '\t') {
            return;
        }
        if (afterPadding) {
            throw new GraphicsException("EINVAL: invalid base64 padding");
        }
        int value = decodeChar(ch);
        quartet[quartetLength++] = value;
        if (quartetLength == 4) {
            decodeQuartet(output);
            quartetLength = 0;
        }
    }
    
    void endChunk(boolean finalChunk, ByteArrayOutputStream output) throws GraphicsException {
        if (quartetLength > 0) {
            if (finalChunk) {
                if (quartetLength == 1) {
                    throw new GraphicsException("EINVAL: truncated base64 data");
                }
                // Raw base64 (no '=' padding) is allowed for the final chunk.
                int missing = 4 - quartetLength;
                for (int i = 0; i < missing; ++i) {
                    quartet[quartetLength++] = -1;
                }
                decodeQuartet(output);
                quartetLength = 0;
            }
        }
        // A padded segment ends here; the next APC chunk starts a new base64 stream.
        afterPadding = false;
    }
    
    private void decodeQuartet(ByteArrayOutputStream output) throws GraphicsException {
        int a = quartet[0];
        int b = quartet[1];
        int c = quartet[2];
        int d = quartet[3];
        quartet[0] = quartet[1] = quartet[2] = quartet[3] = 0;
        if (a < 0 || b < 0) {
            throw new GraphicsException("EINVAL: invalid base64 data");
        }
        if (c < 0) {
            if (d >= 0) {
                throw new GraphicsException("EINVAL: invalid base64 padding");
            }
            write(output, (a << 2) | (b >> 4));
            afterPadding = true;
            return;
        }
        write(output, (a << 2) | (b >> 4));
        write(output, ((b & 0x0F) << 4) | (c >> 2));
        if (d < 0) {
            afterPadding = true;
            return;
        }
        write(output, ((c & 0x03) << 6) | d);
    }
    
    private void write(ByteArrayOutputStream output, int value) throws GraphicsException {
        if (produced + 1 > maxBytes) {
            throw new GraphicsException("ENOSPC: graphics payload too large");
        }
        output.write(value);
        ++produced;
    }
    
    private static int decodeChar(char ch) throws GraphicsException {
        if (ch >= 'A' && ch <= 'Z') {
            return ch - 'A';
        }
        if (ch >= 'a' && ch <= 'z') {
            return ch - 'a' + 26;
        }
        if (ch >= '0' && ch <= '9') {
            return ch - '0' + 52;
        }
        if (ch == '+') {
            return 62;
        }
        if (ch == '/') {
            return 63;
        }
        if (ch == '=') {
            return -1;
        }
        throw new GraphicsException("EINVAL: invalid base64 character");
    }
}

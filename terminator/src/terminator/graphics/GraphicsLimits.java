package terminator.graphics;

/**
 * Resource limits for terminal graphics. These are intentionally modest so that
 * untrusted output cannot exhaust the Terminator heap, especially with several
 * terminals in one process.
 */
public final class GraphicsLimits {
    public static final int MAX_DIMENSION = 10000;
    public static final long MAX_IMAGE_BYTES = 64L * 1024 * 1024;
    public static final long DEFAULT_STORAGE_QUOTA_BYTES = 64L * 1024 * 1024;
    public static final int MAX_TRANSFER_BYTES = 64 * 1024 * 1024;
    public static final int MAX_CONTROL_CHARS = 16 * 1024;
    
    private GraphicsLimits() {
    }
}

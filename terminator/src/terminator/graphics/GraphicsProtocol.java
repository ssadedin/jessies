package terminator.graphics;

import java.io.ByteArrayOutputStream;

/**
 * Stateful parser for Kitty graphics APC sequences.
 *
 * A single instance is owned by TerminalControl and used only on the PTY reader
 * thread. It parses one APC at a time, carries chunked transmission state
 * across APCs, and decodes/validates completed image commands before handing
 * them to the EDT as GraphicsOperations.
 */
public final class GraphicsProtocol {
    private static final class PendingLoad {
        ParsedControl header;
        final ByteArrayOutputStream data = new ByteArrayOutputStream();
        Base64StreamDecoder decoder;
    }
    
    private final int maxTransferBytes;
    private boolean inApc;
    private boolean startedGraphics;
    private boolean inPayload;
    private boolean invalid;
    private String error;
    private StringBuilder control;
    private ParsedControl current;
    private boolean continuation;
    private PendingLoad pending;
    private ByteArrayOutputStream currentData;
    private Base64StreamDecoder currentDecoder;
    
    public GraphicsProtocol() {
        this(GraphicsLimits.MAX_TRANSFER_BYTES);
    }
    
    GraphicsProtocol(int maxTransferBytes) {
        this.maxTransferBytes = maxTransferBytes;
    }
    
    public boolean isInApc() {
        return inApc;
    }
    
    public void startApc() {
        resetCurrent();
        inApc = true;
        control = new StringBuilder();
    }
    
    public void feed(char ch) {
        if (!inApc || invalid) {
            return;
        }
        if (!startedGraphics) {
            if (ch == 'G') {
                startedGraphics = true;
            } else {
                // Another APC type: consume without interpreting or responding.
                invalid = true;
            }
            return;
        }
        if (!inPayload) {
            if (ch == ';') {
                inPayload = true;
                ParsedControl parsed;
                try {
                    parsed = ParsedControl.parse(control.toString());
                } catch (GraphicsException ex) {
                    fail(ex.getMessage());
                    return;
                }
                beginCommand(parsed);
            } else if (control.length() >= GraphicsLimits.MAX_CONTROL_CHARS) {
                fail("EINVAL: graphics control data too long");
            } else {
                control.append(ch);
            }
            return;
        }
        feedPayload(ch);
    }
    
    private void beginCommand(ParsedControl parsed) {
        current = parsed;
        if (pending != null && parsed.medium == 'd' && (parsed.action == 't' || parsed.action == 'T')) {
            continuation = true;
            if (parsed.quietPresent && parsed.quiet >= 1) {
                pending.header.quiet = parsed.quiet;
            }
            return;
        }
        if (pending != null) {
            pending = null;
        }
        continuation = false;
        if (parsed.action == 't' || parsed.action == 'T') {
            PendingLoad load = new PendingLoad();
            load.header = parsed.copy();
            load.decoder = new Base64StreamDecoder(maxTransferBytes);
            pending = load;
        } else if (parsed.action == 'q') {
            currentData = new ByteArrayOutputStream();
            currentDecoder = new Base64StreamDecoder(maxTransferBytes);
        }
        // Place/delete/unsupported actions do not need the payload.
    }
    
    private void feedPayload(char ch) {
        ByteArrayOutputStream output;
        Base64StreamDecoder decoder;
        if (continuation) {
            output = pending.data;
            decoder = pending.decoder;
        } else if (current != null && (current.action == 't' || current.action == 'T')) {
            output = pending.data;
            decoder = pending.decoder;
        } else {
            output = currentData;
            decoder = currentDecoder;
        }
        if (decoder == null || output == null) {
            return;
        }
        try {
            decoder.feed(ch, output);
        } catch (GraphicsException ex) {
            fail(ex.getMessage());
        }
    }
    
    private void fail(String message) {
        if (!invalid) {
            invalid = true;
            error = message;
        }
    }
    
    /**
     * Finishes the current APC. Returns null for intermediate chunks and
     * non-graphics APCs, otherwise an operation to apply on the EDT.
     */
    public GraphicsOperation endApc() {
        if (!inApc) {
            return null;
        }
        inApc = false;
        if (!startedGraphics) {
            resetCurrentOnly();
            return null;
        }
        if (invalid) {
            GraphicsOperation op = errorOperation(error == null ? "EINVAL: invalid graphics command" : error);
            abortPendingIfInvolved();
            resetCurrentOnly();
            return op;
        }
        try {
            if (!inPayload) {
                ParsedControl parsed;
                try {
                    parsed = ParsedControl.parse(control == null ? "" : control.toString());
                } catch (GraphicsException ex) {
                    throw ex;
                }
                beginCommand(parsed);
            }
            
            ParsedControl commandControl;
            Base64StreamDecoder decoder;
            ByteArrayOutputStream data;
            boolean more;
            if (continuation || (current != null && (current.action == 't' || current.action == 'T'))) {
                if (pending == null) {
                    throw new GraphicsException("EINVAL: missing graphics upload state");
                }
                commandControl = pending.header;
                decoder = pending.decoder;
                data = pending.data;
                more = current != null && current.more;
            } else {
                commandControl = current;
                decoder = currentDecoder;
                data = currentData;
                more = current != null && current.more;
            }
            
            boolean finalChunk = !more;
            if (decoder != null) {
                decoder.endChunk(finalChunk, data);
            }
            if (!finalChunk) {
                if (commandControl.action != 't' && commandControl.action != 'T') {
                    throw new GraphicsException("EINVAL: chunked payload is only supported for image transmission");
                }
                resetCurrentOnly();
                return null;
            }
            
            ParsedControl finalControl = commandControl.copy();
            finalControl.more = false;
            GraphicsCommand command = finalControl.toCommand();
            byte[] payload = data == null ? new byte[0] : data.toByteArray();
            GraphicsOperation operation = buildOperation(command, payload);
            if (continuation || (current != null && (current.action == 't' || current.action == 'T'))) {
                pending = null;
            }
            resetCurrentOnly();
            return operation;
        } catch (GraphicsException ex) {
            GraphicsOperation op = errorOperation(ex.getMessage());
            if (continuation || (current != null && (current.action == 't' || current.action == 'T'))) {
                pending = null;
            }
            resetCurrentOnly();
            return op;
        }
    }
    
    private GraphicsOperation buildOperation(GraphicsCommand command, byte[] payload) throws GraphicsException {
        if (command.imageId != 0 && command.imageNumber != 0) {
            throw new GraphicsException("EINVAL: image ID and number are mutually exclusive");
        }
        switch (command.action) {
            case 't':
            case 'T':
                if (command.unicodePlaceholder || command.relativePlacement) {
                    throw new GraphicsException("EINVAL: Unicode placeholders and relative placements are not supported");
                }
                GraphicImage image = GraphicsImageLoader.decode(command, payload);
                return GraphicsOperation.ok(command, image);
            case 'q':
                if (command.featureAction != 0) {
                    throw new GraphicsException("EINVAL: feature queries are not supported");
                }
                if (!command.hasIdentifier()) {
                    throw new GraphicsException("EINVAL: image ID or number required");
                }
                // Validate and discard, exactly like a real load but without storing anything.
                GraphicsImageLoader.decode(command, payload);
                return GraphicsOperation.ok(command, null);
            case 'p':
                return GraphicsOperation.ok(command, null);
            case 'd':
                return GraphicsOperation.ok(command, null);
            case 'r':
                throw new GraphicsException("EPERM: reading image data is not supported");
            case 'f':
            case 'a':
            case 'c':
                throw new GraphicsException("EINVAL: animation is not supported");
            default:
                throw new GraphicsException("EINVAL: unsupported graphics action");
        }
    }
    
    private GraphicsOperation errorOperation(String message) {
        ParsedControl control = null;
        if (continuation && pending != null) {
            control = pending.header;
        } else if (current != null) {
            control = current;
        } else if (pending != null) {
            control = pending.header;
        }
        GraphicsCommand command = control == null ? null : control.toCommand();
        return GraphicsOperation.error(command, message);
    }
    
    private void abortPendingIfInvolved() {
        if (continuation || (pending != null && current != null && (current.action == 't' || current.action == 'T'))) {
            pending = null;
        } else if (pending != null && current == null) {
            // A malformed first chunk may have created a pending load already.
            pending = null;
        }
    }
    
    private void resetCurrentOnly() {
        inApc = false;
        startedGraphics = false;
        inPayload = false;
        invalid = false;
        error = null;
        control = null;
        current = null;
        continuation = false;
        currentData = null;
        currentDecoder = null;
    }
    
    private void resetCurrent() {
        resetCurrentOnly();
    }
    
    /** Abort both the current APC and any incomplete chunked upload. */
    public void reset() {
        resetCurrentOnly();
        pending = null;
    }
}

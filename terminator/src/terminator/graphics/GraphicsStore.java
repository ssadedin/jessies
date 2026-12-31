package terminator.graphics;

import java.util.*;
import terminator.model.TextLine;

/**
 * Per-terminal image and placement storage, implementing the state-changing
 * part of the supported Kitty graphics protocol subset.
 */
public final class GraphicsStore {
    /**
     * Read-only view of the terminal model needed for cell-based placement
     * deletion. It is supplied by GraphicsAction on the EDT.
     */
    public interface Context {
        int getFirstDisplayLine();
        int getLineCount();
        int getLineIndex(TextLine line);
        int getCursorLineIndex();
        int getCursorColumn();
        boolean isAlternateScreen();
    }
    
    public static final class Result {
        public final String message;
        public final long responseImageId;
        public final long responseImageNumber;
        public final long responsePlacementId;
        public final GraphicPlacement placement;
        
        Result(String message, long responseImageId, long responseImageNumber, long responsePlacementId, GraphicPlacement placement) {
            this.message = message;
            this.responseImageId = responseImageId;
            this.responseImageNumber = responseImageNumber;
            this.responsePlacementId = responsePlacementId;
            this.placement = placement;
        }
        
        Result(String message, long responseImageId, long responseImageNumber, long responsePlacementId) {
            this(message, responseImageId, responseImageNumber, responsePlacementId, null);
        }
    }
    
    private final long quotaBytes;
    private final LinkedHashMap<Long, GraphicImage> images = new LinkedHashMap<>();
    private final ArrayList<GraphicPlacement> placements = new ArrayList<>();
    private final HashMap<Long, Long> numberToId = new HashMap<>();
    private long usedBytes;
    private long nextAutoId = 1;
    private long nextInternalId = -1;
    private long accessCounter;
    private long placementCounter;
    
    public GraphicsStore(long quotaBytes) {
        this.quotaBytes = quotaBytes;
    }
    
    public GraphicsStore() {
        this(GraphicsLimits.DEFAULT_STORAGE_QUOTA_BYTES);
    }
    
    public synchronized Result execute(GraphicsOperation operation, Context context, TextLine anchorLine, int column, int cellWidth, int cellHeight) {
        GraphicsCommand command = operation.command;
        if (command == null) {
            return error(operation.error == null ? "EINVAL: invalid graphics command" : operation.error, 0, 0, 0);
        }
        if (operation.error != null) {
            return error(operation.error, command.imageId, command.imageNumber, command.placementId);
        }
        switch (command.action) {
            case 'q':
                return ok(command.imageId, command.imageNumber, command.placementId);
            case 't':
            case 'T':
                return transmit(command, operation.image, context, anchorLine, column, cellWidth, cellHeight);
            case 'p':
                return place(command, context, anchorLine, column, cellWidth, cellHeight);
            case 'd':
                return delete(command, context);
            case 'r':
                return error("EPERM: reading image data is not supported", command.imageId, command.imageNumber, command.placementId);
            case 'f':
            case 'a':
            case 'c':
                return error("EINVAL: animation is not supported", command.imageId, command.imageNumber, command.placementId);
            default:
                return error("EINVAL: unsupported graphics action", command.imageId, command.imageNumber, command.placementId);
        }
    }
    
    private Result transmit(GraphicsCommand command, GraphicImage image, Context context, TextLine anchorLine, int column, int cellWidth, int cellHeight) {
        if (command.imageId != 0 && command.imageNumber != 0) {
            return error("EINVAL: image ID and number are mutually exclusive", command.imageId, command.imageNumber, command.placementId);
        }
        if (command.unicodePlaceholder || command.relativePlacement) {
            return error("EINVAL: Unicode placeholders and relative placements are not supported", command.imageId, command.imageNumber, command.placementId);
        }
        if (image == null) {
            return error("EINVAL: image data is required", command.imageId, command.imageNumber, command.placementId);
        }
        if (image.byteSize > quotaBytes) {
            return error("ENOSPC: image is larger than the graphics storage quota", command.imageId, command.imageNumber, command.placementId);
        }
        
        long actualId;
        long responseId;
        long responseNumber = 0;
        if (command.imageId != 0) {
            actualId = command.imageId;
            removeImage(actualId);
            responseId = actualId;
        } else if (command.imageNumber != 0) {
            actualId = allocateAutoId();
            responseId = actualId;
            responseNumber = command.imageNumber;
        } else {
            actualId = nextInternalId--;
            responseId = 0;
        }
        
        if (usedBytes + image.byteSize > quotaBytes) {
            evictToFit(image.byteSize);
        }
        if (usedBytes + image.byteSize > quotaBytes) {
            if (responseId != 0) {
                removeNumberMapping(responseNumber, responseId);
            }
            return error("ENOSPC: graphics storage quota exceeded", command.imageId, responseNumber, command.placementId);
        }
        image.setId(actualId);
        image.useCounter = ++accessCounter;
        images.put(actualId, image);
        usedBytes += image.byteSize;
        if (responseNumber != 0) {
            numberToId.put(responseNumber, actualId);
        }
        
        long responsePlacement = 0;
        GraphicPlacement placement = null;
        if (command.action == 'T') {
            placement = addPlacement(actualId, image, command, anchorLine, column, cellWidth, cellHeight,
                    command.imageId != 0 || command.imageNumber != 0, context.isAlternateScreen());
            responsePlacement = (command.imageId != 0 || command.imageNumber != 0) ? command.placementId : 0;
        }
        return new Result("OK", responseId, responseNumber, responsePlacement, placement);
    }
    
    private Result place(GraphicsCommand command, Context context, TextLine anchorLine, int column, int cellWidth, int cellHeight) {
        if (command.imageId != 0 && command.imageNumber != 0) {
            return error("EINVAL: image ID and number are mutually exclusive", command.imageId, command.imageNumber, command.placementId);
        }
        if (command.imageId == 0 && command.imageNumber == 0) {
            return error("EINVAL: image ID or number required", 0, 0, command.placementId);
        }
        if (command.unicodePlaceholder || command.relativePlacement) {
            return error("EINVAL: Unicode placeholders and relative placements are not supported", command.imageId, command.imageNumber, command.placementId);
        }
        long resolvedId;
        if (command.imageId != 0) {
            resolvedId = command.imageId;
        } else {
            Long mapped = numberToId.get(command.imageNumber);
            if (mapped == null) {
                return error("ENOENT: image not found", 0, command.imageNumber, command.placementId);
            }
            resolvedId = mapped;
        }
        GraphicImage image = images.get(resolvedId);
        if (image == null) {
            return error("ENOENT: image not found", command.imageId, command.imageNumber, command.placementId);
        }
        image.useCounter = ++accessCounter;
        GraphicPlacement placement = addPlacement(resolvedId, image, command, anchorLine, column, cellWidth, cellHeight, true, context.isAlternateScreen());
        return new Result("OK", command.imageId != 0 ? command.imageId : resolvedId, command.imageNumber, command.placementId, placement);
    }
    
    private GraphicPlacement addPlacement(long resolvedImageId, GraphicImage image, GraphicsCommand command,
                              TextLine anchorLine, int column, int cellWidth, int cellHeight,
                              boolean placementIdValid, boolean alternateScreen) {
        long placementId = placementIdValid ? command.placementId : 0;
        if (placementId != 0) {
            for (Iterator<GraphicPlacement> it = placements.iterator(); it.hasNext(); ) {
                GraphicPlacement existing = it.next();
                if (existing.imageId == resolvedImageId && existing.placementId == placementId) {
                    it.remove();
                    break;
                }
            }
        }
        int cellW = Math.max(1, cellWidth);
        int cellH = Math.max(1, cellHeight);
        int sx = Math.min(Math.max(0, command.sourceX), image.width);
        int sy = Math.min(Math.max(0, command.sourceY), image.height);
        int requestedWidth = command.sourceWidth > 0 ? command.sourceWidth : image.width - sx;
        int requestedHeight = command.sourceHeight > 0 ? command.sourceHeight : image.height - sy;
        int sw = Math.max(0, Math.min(requestedWidth, image.width - sx));
        int sh = Math.max(0, Math.min(requestedHeight, image.height - sy));
        double destWidth;
        double destHeight;
        if (sw > 0 && sh > 0 && command.columns > 0 && command.rows > 0) {
            destWidth = (double) command.columns * cellW;
            destHeight = (double) command.rows * cellH;
        } else if (sw > 0 && sh > 0 && command.columns > 0) {
            destWidth = (double) command.columns * cellW;
            destHeight = destWidth * sh / sw;
        } else if (sw > 0 && sh > 0 && command.rows > 0) {
            destHeight = (double) command.rows * cellH;
            destWidth = destHeight * sw / sh;
        } else {
            destWidth = sw;
            destHeight = sh;
        }
        int cellColumns = command.columns > 0 ? command.columns : (int) Math.ceil((command.offsetX + destWidth) / cellW);
        int cellRows = command.rows > 0 ? command.rows : (int) Math.ceil((command.offsetY + destHeight) / cellH);
        cellColumns = Math.max(0, cellColumns);
        cellRows = Math.max(0, cellRows);
        GraphicPlacement placement = new GraphicPlacement(
                resolvedImageId, placementId, anchorLine, column,
                sx, sy, sw, sh, command.offsetX, command.offsetY,
                command.columns, command.rows, cellColumns, cellRows,
                command.zIndex, command.sampling, command.cursorStatic, alternateScreen,
                cellW, cellH, ++placementCounter);
        placements.add(placement);
        return placement;
    }
    
    private Result delete(GraphicsCommand command, Context context) {
        char selector = command.deleteWhat;
        boolean freeData = Character.isUpperCase(selector);
        char lower = Character.toLowerCase(selector);
        ArrayList<GraphicPlacement> toRemove = new ArrayList<>();
        HashSet<Long> affectedImages = new HashSet<>();
        HashSet<Long> imagesToFree = new HashSet<>();
        
        switch (lower) {
            case 'a':
                for (GraphicPlacement placement : placements) {
                    if (isVisible(placement, context)) {
                        toRemove.add(placement);
                        affectedImages.add(placement.imageId);
                    }
                }
                break;
            case 'i':
            case 'n':
                long targetId;
                if (lower == 'i') {
                    targetId = command.imageId;
                } else {
                    Long mapped = numberToId.get(command.imageNumber);
                    targetId = mapped == null ? 0 : mapped;
                }
                if (targetId != 0) {
                    for (GraphicPlacement placement : placements) {
                        if (placement.imageId == targetId && (command.placementId == 0 || placement.placementId == command.placementId)) {
                            toRemove.add(placement);
                        }
                    }
                    affectedImages.add(targetId);
                    if (freeData && command.placementId == 0) {
                        imagesToFree.add(targetId);
                    }
                }
                break;
            case 'c':
                for (GraphicPlacement placement : placements) {
                    if (intersectsCell(placement, context.getCursorLineIndex(), context.getCursorColumn(), context)) {
                        toRemove.add(placement);
                        affectedImages.add(placement.imageId);
                    }
                }
                break;
            case 'p':
            case 'q':
                int cellColumn = command.sourceX > 0 ? command.sourceX - 1 : -1;
                int cellRow = command.sourceY > 0 ? context.getFirstDisplayLine() + command.sourceY - 1 : -1;
                for (GraphicPlacement placement : placements) {
                    if (cellColumn >= 0 && cellRow >= 0
                            && intersectsCell(placement, cellRow, cellColumn, context)
                            && (lower != 'q' || placement.zIndex == command.zIndex)) {
                        toRemove.add(placement);
                        affectedImages.add(placement.imageId);
                    }
                }
                break;
            case 'r':
                long firstId = command.sourceX;
                long lastId = command.sourceY;
                for (GraphicPlacement placement : placements) {
                    if (placement.imageId >= firstId && placement.imageId <= lastId) {
                        toRemove.add(placement);
                        affectedImages.add(placement.imageId);
                    }
                }
                for (Long imageId : images.keySet()) {
                    if (imageId >= firstId && imageId <= lastId) {
                        affectedImages.add(imageId);
                        if (freeData) {
                            imagesToFree.add(imageId);
                        }
                    }
                }
                break;
            case 'x':
                int targetColumn = command.sourceX > 0 ? command.sourceX - 1 : -1;
                for (GraphicPlacement placement : placements) {
                    if (targetColumn >= 0 && intersectsColumn(placement, targetColumn)) {
                        toRemove.add(placement);
                        affectedImages.add(placement.imageId);
                    }
                }
                break;
            case 'y':
                int targetRow = command.sourceY > 0 ? context.getFirstDisplayLine() + command.sourceY - 1 : -1;
                for (GraphicPlacement placement : placements) {
                    if (targetRow >= 0 && intersectsRow(placement, targetRow, context)) {
                        toRemove.add(placement);
                        affectedImages.add(placement.imageId);
                    }
                }
                break;
            case 'z':
                for (GraphicPlacement placement : placements) {
                    if (placement.zIndex == command.zIndex) {
                        toRemove.add(placement);
                        affectedImages.add(placement.imageId);
                    }
                }
                break;
            case 'f':
                break;
            default:
                return error("EINVAL: unsupported delete selector", command.imageId, command.imageNumber, command.placementId);
        }
        
        if (!toRemove.isEmpty()) {
            placements.removeAll(toRemove);
        }
        if (freeData) {
            HashSet<Long> candidates = new HashSet<>(affectedImages);
            candidates.addAll(imagesToFree);
            if (lower == 'a') {
                candidates.addAll(images.keySet());
            }
            for (Long imageId : candidates) {
                if (imagesToFree.contains(imageId) || !hasPlacement(imageId)) {
                    removeImage(imageId);
                }
            }
        }
        // Delete commands have no response on success, matching Kitty/Ghostty.
        return new Result(null, command.imageId, command.imageNumber, command.placementId);
    }
    
    private boolean isVisible(GraphicPlacement placement, Context context) {
        int lineIndex = context.getLineIndex(placement.anchorLine);
        if (lineIndex < 0) {
            return false;
        }
        int first = context.getFirstDisplayLine();
        int last = context.getLineCount() - 1;
        int top = lineIndex;
        int bottom = lineIndex + Math.max(1, placement.cellRows) - 1;
        return bottom >= first && top <= last;
    }
    
    private boolean intersectsCell(GraphicPlacement placement, int row, int column, Context context) {
        int lineIndex = context.getLineIndex(placement.anchorLine);
        if (lineIndex < 0) {
            return false;
        }
        int top = lineIndex;
        int bottom = lineIndex + Math.max(1, placement.cellRows) - 1;
        int left = placement.column;
        int right = placement.column + Math.max(1, placement.cellColumns) - 1;
        return row >= top && row <= bottom && column >= left && column <= right;
    }
    
    private boolean intersectsColumn(GraphicPlacement placement, int column) {
        int left = placement.column;
        int right = placement.column + Math.max(1, placement.cellColumns) - 1;
        return column >= left && column <= right;
    }
    
    private boolean intersectsRow(GraphicPlacement placement, int row, Context context) {
        int lineIndex = context.getLineIndex(placement.anchorLine);
        if (lineIndex < 0) {
            return false;
        }
        int top = lineIndex;
        int bottom = lineIndex + Math.max(1, placement.cellRows) - 1;
        return row >= top && row <= bottom;
    }
    
    private boolean hasPlacement(long imageId) {
        for (GraphicPlacement placement : placements) {
            if (placement.imageId == imageId) {
                return true;
            }
        }
        return false;
    }
    
    private void removeImage(long imageId) {
        GraphicImage image = images.remove(imageId);
        if (image != null) {
            usedBytes -= image.byteSize;
        }
        for (Iterator<GraphicPlacement> it = placements.iterator(); it.hasNext(); ) {
            if (it.next().imageId == imageId) {
                it.remove();
            }
        }
        removeNumberMapping(imageId);
    }
    
    private void removeNumberMapping(long imageId) {
        for (Iterator<Map.Entry<Long, Long>> it = numberToId.entrySet().iterator(); it.hasNext(); ) {
            if (it.next().getValue() == imageId) {
                it.remove();
            }
        }
    }
    
    private void removeNumberMapping(long imageNumber, long imageId) {
        Long mapped = numberToId.get(imageNumber);
        if (mapped != null && mapped == imageId) {
            numberToId.remove(imageNumber);
        }
    }
    
    private long allocateAutoId() {
        while (true) {
            long id = nextAutoId++;
            if (nextAutoId > 0xFFFFFFFFL) {
                nextAutoId = 1;
            }
            if (id != 0 && !images.containsKey(id)) {
                return id;
            }
        }
    }
    
    private void evictToFit(long neededBytes) {
        while (usedBytes + neededBytes > quotaBytes && !images.isEmpty()) {
            Long victimId = chooseVictim();
            if (victimId == null) {
                break;
            }
            removeImage(victimId);
        }
    }
    
    private Long chooseVictim() {
        Long victimUnplaced = null;
        Long victimAny = null;
        long unplacedUse = Long.MAX_VALUE;
        long anyUse = Long.MAX_VALUE;
        for (Map.Entry<Long, GraphicImage> entry : images.entrySet()) {
            GraphicImage image = entry.getValue();
            if (image.useCounter < anyUse) {
                anyUse = image.useCounter;
                victimAny = entry.getKey();
            }
            if (!hasPlacement(entry.getKey()) && image.useCounter < unplacedUse) {
                unplacedUse = image.useCounter;
                victimUnplaced = entry.getKey();
            }
        }
        return victimUnplaced != null ? victimUnplaced : victimAny;
    }
    
    private static Result ok(long imageId, long imageNumber, long placementId) {
        return new Result("OK", imageId, imageNumber, placementId);
    }
    
    private static Result error(String message, long imageId, long imageNumber, long placementId) {
        return new Result(message, imageId, imageNumber, placementId);
    }
    
    public synchronized void clear() {
        images.clear();
        placements.clear();
        numberToId.clear();
        usedBytes = 0;
    }
    
    /** Remove all placements that belong to an alternate screen. */
    public synchronized void removePlacementsOnAlternateScreen() {
        for (Iterator<GraphicPlacement> it = placements.iterator(); it.hasNext(); ) {
            if (it.next().alternateScreen) {
                it.remove();
            }
        }
    }
    
    /** Remove placements attached to a line that is no longer part of the model. */
    public synchronized void removePlacementsForLine(TextLine line) {
        if (line == null) {
            return;
        }
        for (Iterator<GraphicPlacement> it = placements.iterator(); it.hasNext(); ) {
            if (it.next().anchorLine == line) {
                it.remove();
            }
        }
    }
    
    /** Remove placements attached to any of the given lines (for example, a cleared screen). */
    public synchronized void removePlacementsForLines(Collection<TextLine> lines) {
        if (lines.isEmpty()) {
            return;
        }
        Set<TextLine> identities = Collections.newSetFromMap(new IdentityHashMap<>());
        identities.addAll(lines);
        for (Iterator<GraphicPlacement> it = placements.iterator(); it.hasNext(); ) {
            if (identities.contains(it.next().anchorLine)) {
                it.remove();
            }
        }
    }
    
    /** Drop placements whose anchor line is no longer retained anywhere in the model. */
    public synchronized void retainPlacementsAnchoredIn(Set<TextLine> liveLines) {
        for (Iterator<GraphicPlacement> it = placements.iterator(); it.hasNext(); ) {
            GraphicPlacement placement = it.next();
            if (placement.anchorLine != null && !liveLines.contains(placement.anchorLine)) {
                it.remove();
            }
        }
    }
    
    public synchronized GraphicImage getImage(long imageId) {
        return images.get(imageId);
    }
    
    public synchronized List<GraphicPlacement> getPlacements() {
        return Collections.unmodifiableList(new ArrayList<>(placements));
    }
    
    public synchronized long getUsedBytes() {
        return usedBytes;
    }
    
    public synchronized int getImageCount() {
        return images.size();
    }
}

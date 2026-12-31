package terminator.graphics;

import java.util.*;
import org.jessies.test.*;
import terminator.Palettes;
import terminator.model.Location;
import terminator.model.TextLine;
import static org.jessies.test.Assert.*;

public final class GraphicsStoreTest {
    private static final class TestContext implements GraphicsStore.Context {
        final List<TextLine> lines = new ArrayList<>();
        int firstDisplayLine;
        int cursorLine;
        int cursorColumn;
        boolean alternateScreen;
        
        TestContext(int lineCount) {
            for (int i = 0; i < lineCount; ++i) {
                lines.add(new TextLine(Palettes.getBackgroundInk()));
            }
        }
        
        public int getFirstDisplayLine() {
            return firstDisplayLine;
        }
        
        public int getLineCount() {
            return lines.size();
        }
        
        public int getLineIndex(TextLine line) {
            for (int i = 0; i < lines.size(); ++i) {
                if (lines.get(i) == line) {
                    return i;
                }
            }
            return -1;
        }
        
        public int getCursorLineIndex() {
            return cursorLine;
        }
        
        public int getCursorColumn() {
            return cursorColumn;
        }
        
        public boolean isAlternateScreen() {
            return alternateScreen;
        }
    }
    
    private static GraphicsOperation feed(String apcContents) {
        GraphicsProtocol protocol = new GraphicsProtocol();
        protocol.startApc();
        for (int i = 0; i < apcContents.length(); ++i) {
            protocol.feed(apcContents.charAt(i));
        }
        return protocol.endApc();
    }
    
    private static GraphicsStore.Result execute(GraphicsStore store, TestContext context, GraphicsOperation op) {
        return store.execute(op, context, context.lines.get(context.cursorLine), context.cursorColumn, 10, 20);
    }
    
    private static GraphicsOperation redOnePixel(int id, String extra) {
        return feed("Ga=t,f=24,s=1,v=1,i=" + id + "," + extra + ";/wAA");
    }
    
    @Test private static void testTransmitDisplayPlaceDelete() {
        GraphicsStore store = new GraphicsStore();
        TestContext context = new TestContext(5);
        GraphicsOperation transmitAndDisplay = feed("Ga=T,f=24,s=1,v=1,i=1,c=2,r=1;/wAA");
        GraphicsStore.Result result = execute(store, context, transmitAndDisplay);
        Assert.equals(result.message, "OK");
        Assert.equals(result.responseImageId, 1L);
        Assert.equals(store.getImageCount(), 1);
        Assert.equals(store.getPlacements().size(), 1);
        Assert.equals(store.getPlacements().get(0).cellColumns, 2);
        
        GraphicsStore.Result delete = execute(store, context, feed("Ga=d,d=c"));
        Assert.equals(delete.message, null);
        Assert.equals(store.getPlacements().size(), 0);
        Assert.equals(store.getImageCount(), 1);
        
        GraphicsStore.Result place = execute(store, context, feed("Ga=p,i=1"));
        Assert.equals(place.message, "OK");
        Assert.equals(store.getPlacements().size(), 1);
        
        GraphicsStore.Result deleteData = execute(store, context, feed("Ga=d,d=C"));
        Assert.equals(deleteData.message, null);
        Assert.equals(store.getPlacements().size(), 0);
        Assert.equals(store.getImageCount(), 0);
    }
    
    @Test private static void testReplacementDeletesOldPlacements() {
        GraphicsStore store = new GraphicsStore();
        TestContext context = new TestContext(5);
        execute(store, context, feed("Ga=T,f=24,s=1,v=1,i=2;/wAA"));
        Assert.equals(store.getPlacements().size(), 1);
        execute(store, context, feed("Ga=t,f=24,s=2,v=1,i=2;" + Base64.getEncoder().encodeToString(new byte[] {
            (byte) 0xFF, 0, 0, 0, (byte) 0xFF, 0
        })));
        Assert.equals(store.getImageCount(), 1);
        Assert.equals(store.getPlacements().size(), 0);
        Assert.equals(store.getImage(2).width, 2);
    }
    
    @Test private static void testImageNumbersAndPlacementIds() {
        GraphicsStore store = new GraphicsStore();
        TestContext context = new TestContext(5);
        GraphicsStore.Result transmit = execute(store, context, feed("Ga=t,f=24,s=1,v=1,I=9;/wAA"));
        Assert.equals(transmit.message, "OK");
        Assert.equals(transmit.responseImageNumber, 9L);
        Assert.gt((int) transmit.responseImageId, 0);
        
        GraphicsStore.Result place = execute(store, context, feed("Ga=p,I=9,p=5"));
        Assert.equals(place.message, "OK");
        Assert.equals(place.responsePlacementId, 5L);
        Assert.equals(store.getPlacements().size(), 1);
        
        // A second placement id creates another placement.
        execute(store, context, feed("Ga=p,I=9,p=6"));
        Assert.equals(store.getPlacements().size(), 2);
        
        // Replacing a placement id replaces only that placement.
        execute(store, context, feed("Ga=p,I=9,p=5"));
        Assert.equals(store.getPlacements().size(), 2);
        
        execute(store, context, feed("Ga=d,d=i,i=" + transmit.responseImageId + ",p=5"));
        Assert.equals(store.getPlacements().size(), 1);
        Assert.equals(store.getImageCount(), 1);
        
        execute(store, context, feed("Ga=d,d=I,i=" + transmit.responseImageId));
        Assert.equals(store.getPlacements().size(), 0);
        Assert.equals(store.getImageCount(), 0);
    }
    
    @Test private static void testDeleteSelectors() {
        GraphicsStore store = new GraphicsStore();
        TestContext context = new TestContext(10);
        execute(store, context, feed("Ga=T,f=24,s=1,v=1,i=1,z=-1,c=2,r=2;/wAA"));
        context.cursorLine = 3;
        context.cursorColumn = 1;
        execute(store, context, feed("Ga=p,i=1,p=2,z=5"));
        Assert.equals(store.getPlacements().size(), 2);
        
        execute(store, context, feed("Ga=d,d=z,z=-1"));
        Assert.equals(store.getPlacements().size(), 1);
        
        execute(store, context, feed("Ga=d,d=x,x=2"));
        Assert.equals(store.getPlacements().size(), 0);
        
        execute(store, context, feed("Ga=d,d=A"));
        Assert.equals(store.getImageCount(), 0);
    }
    
    @Test private static void testQuotaAndEviction() {
        // 16 bytes holds one 2x2 RGBA image.
        GraphicsStore store = new GraphicsStore(16);
        TestContext context = new TestContext(5);
        byte[] onePixelRgb = new byte[] {(byte) 0xFF, 0, 0};
        byte[] twoByTwoRgba = new byte[16];
        GraphicsOperation first = feed("Ga=t,f=32,s=2,v=2,i=1;" + Base64.getEncoder().encodeToString(twoByTwoRgba));
        Assert.equals(execute(store, context, first).message, "OK");
        Assert.equals(store.getUsedBytes(), 16L);
        
        GraphicsOperation second = feed("Ga=t,f=32,s=2,v=2,i=2;" + Base64.getEncoder().encodeToString(twoByTwoRgba));
        Assert.equals(execute(store, context, second).message, "OK");
        Assert.equals(store.getImageCount(), 1);
        Assert.equals(store.getImage(1), null);
        Assert.equals(store.getImage(2) != null, true);
        
        GraphicsOperation tooBig = feed("Ga=t,f=32,s=3,v=3,i=3;" + Base64.getEncoder().encodeToString(new byte[36]));
        GraphicsStore.Result result = execute(store, context, tooBig);
        Assert.contains(result.message, "ENOSPC");
        Assert.equals(store.getImageCount(), 1);
    }
    
    @Test private static void testUnsupportedAndMissingImage() {
        GraphicsStore store = new GraphicsStore();
        TestContext context = new TestContext(2);
        GraphicsOperation missing = feed("Ga=p,i=99");
        Assert.contains(execute(store, context, missing).message, "ENOENT");
        GraphicsOperation relative = feed("Ga=p,i=1,P=2");
        Assert.contains(execute(store, context, relative).message, "EINVAL");
        GraphicsOperation feature = feed("Ga=q,i=1,e=T");
        Assert.contains(execute(store, context, feature).message, "feature queries");
    }
    
    @Test private static void testCursorMovementAndStaticPlacements() {
        GraphicsStore store = new GraphicsStore();
        TestContext context = new TestContext(5);
        GraphicsOperation placed = feed("Ga=T,f=24,s=1,v=1,i=1,c=2,r=1;/wAA");
        GraphicsStore.Result result = execute(store, context, placed);
        Assert.equals(result.placement.cellColumns, 2);
        Assert.equals(result.placement.cellRows, 1);
        Location moved = GraphicsAction.cursorAfterPlacement(new Location(0, 0), 0, 80, 24, result.placement);
        Assert.equals(moved.getLineIndex(), 1);
        Assert.equals(moved.getCharOffset(), 2);
        
        Location clamped = GraphicsAction.cursorAfterPlacement(new Location(4, 79), 0, 80, 5, result.placement);
        Assert.equals(clamped.getLineIndex(), 4);
        Assert.equals(clamped.getCharOffset(), 79);
        
        GraphicsOperation staticPlacement = feed("Ga=p,i=1,C=1");
        GraphicsStore.Result staticResult = execute(store, context, staticPlacement);
        Assert.equals(staticResult.placement.cursorStatic, true);
    }
    
    @Test private static void testPlacementGeometryAcrossCellSizes() {
        GraphicsStore store = new GraphicsStore();
        TestContext context = new TestContext(3);
        // 10x20 cell at placement creation; two columns one row.
        GraphicsStore.Result explicit = execute(store, context, feed("Ga=T,f=24,s=1,v=1,i=1,c=2,r=1;/wAA"));
        GraphicPlacement explicitPlacement = explicit.placement;
        Assert.equals(explicitPlacement.getDestinationWidth(20, 40), 40);
        Assert.equals(explicitPlacement.getDestinationHeight(20, 40), 40);
        
        // No c/r: uses source pixel size scaled by the smaller cell-size ratio.
        GraphicsOperation natural = feed("Ga=t,f=24,s=1,v=1,i=2;/wAA");
        execute(store, context, natural);
        GraphicsStore.Result naturalPlacement = execute(store, context, feed("Ga=p,i=2"));
        Assert.equals(naturalPlacement.placement.getDestinationWidth(20, 40), 2);
        Assert.equals(naturalPlacement.placement.getDestinationHeight(20, 40), 2);
    }
    
    @Test private static void testLineLifecyclePruning() {
        GraphicsStore store = new GraphicsStore();
        TestContext context = new TestContext(4);
        execute(store, context, feed("Ga=T,f=24,s=1,v=1,i=1;/wAA"));
        TextLine firstAnchor = store.getPlacements().get(0).anchorLine;
        context.cursorLine = 2;
        execute(store, context, feed("Ga=p,i=1"));
        Assert.equals(store.getPlacements().size(), 2);
        
        store.removePlacementsForLine(firstAnchor);
        Assert.equals(store.getPlacements().size(), 1);
        Assert.equals(store.getImageCount(), 1);
        
        Set<TextLine> live = Collections.newSetFromMap(new IdentityHashMap<>());
        live.add(context.lines.get(2));
        store.retainPlacementsAnchoredIn(live);
        Assert.equals(store.getPlacements().size(), 1);
        
        live.clear();
        store.retainPlacementsAnchoredIn(live);
        Assert.equals(store.getPlacements().size(), 0);
        // Pruning placements does not destroy image data until an uppercase delete or eviction.
        Assert.equals(store.getImageCount(), 1);
    }
    
    @Test private static void testAlternateScreenPlacementsCanBeDiscarded() {
        GraphicsStore store = new GraphicsStore();
        TestContext context = new TestContext(4);
        execute(store, context, feed("Ga=T,f=24,s=1,v=1,i=1;/wAA"));
        context.alternateScreen = true;
        execute(store, context, feed("Ga=p,i=1"));
        Assert.equals(store.getPlacements().size(), 2);
        Assert.equals(store.getPlacements().get(0).alternateScreen, false);
        Assert.equals(store.getPlacements().get(1).alternateScreen, true);
        store.removePlacementsOnAlternateScreen();
        Assert.equals(store.getPlacements().size(), 1);
        Assert.equals(store.getPlacements().get(0).alternateScreen, false);
    }
    
    @Test private static void testResponseFormatting() {
        GraphicsOperation query = feed("Ga=q,i=7,p=3");
        GraphicsCommand command = query.command;
        GraphicsStore.Result ok = new GraphicsStore.Result("OK", 7, 0, 3);
        Assert.equals(GraphicsAction.formatResponse(command, ok), "\u001b_Gi=7,p=3;OK\u001b\\");
        GraphicsStore.Result allocated = new GraphicsStore.Result("OK", 12, 9, 0);
        GraphicsCommand numbered = feed("Ga=q,I=9").command;
        Assert.equals(GraphicsAction.formatResponse(numbered, allocated), "\u001b_Gi=12,I=9;OK\u001b\\");
    }
}

package terminator.graphics;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.Base64;
import java.util.zip.Deflater;
import javax.imageio.ImageIO;
import org.jessies.test.*;
import static org.jessies.test.Assert.*;

public final class GraphicsProtocolTest {
    private static GraphicsOperation feed(GraphicsProtocol protocol, String apcContents) {
        protocol.startApc();
        for (int i = 0; i < apcContents.length(); ++i) {
            protocol.feed(apcContents.charAt(i));
        }
        return protocol.endApc();
    }
    
    private static String b64(byte[] data) {
        return Base64.getEncoder().encodeToString(data);
    }
    
    private static byte[] zlib(byte[] data) {
        Deflater deflater = new Deflater();
        deflater.setInput(data);
        deflater.finish();
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] buffer = new byte[1024];
        while (!deflater.finished()) {
            int count = deflater.deflate(buffer);
            output.write(buffer, 0, count);
        }
        deflater.end();
        return output.toByteArray();
    }
    
    private static byte[] png(int width, int height) throws Exception {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        image.setRGB(0, 0, 0xFFFF0000);
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ImageIO.write(image, "png", output);
        return output.toByteArray();
    }
    
    @Test private static void testRawRgbTransmit() {
        GraphicsOperation op = feed(new GraphicsProtocol(), "Ga=t,f=24,s=1,v=1,i=7;/wAA");
        Assert.equals(op.error, null);
        Assert.equals(op.command.action, 't');
        Assert.equals(op.image.width, 1);
        Assert.equals(op.image.height, 1);
        Assert.equals(op.image.image.getRGB(0, 0), 0xFFFF0000);
    }
    
    @Test private static void testRawRgbaTransmit() {
        // 1x1 semi-transparent green.
        GraphicsOperation op = feed(new GraphicsProtocol(), "Ga=t,f=32,s=1,v=1,i=8;AP8AgA==");
        Assert.equals(op.error, null);
        Assert.equals(op.image.image.getRGB(0, 0), 0x8000FF00);
    }
    
    @Test private static void testPngTransmit() throws Exception {
        byte[] png = png(2, 2);
        GraphicsOperation op = feed(new GraphicsProtocol(), "Ga=t,f=100,i=9;" + b64(png));
        Assert.equals(op.error, null);
        Assert.equals(op.image.width, 2);
        Assert.equals(op.image.height, 2);
        Assert.equals(op.image.image.getRGB(0, 0), 0xFFFF0000);
    }
    
    @Test private static void testZlibTransmit() {
        byte[] raw = new byte[] {
            (byte) 0xFF, 0, 0,    0, (byte) 0xFF, 0,
            0, 0, (byte) 0xFF,    (byte) 0xFF, (byte) 0xFF, (byte) 0xFF
        };
        GraphicsOperation op = feed(new GraphicsProtocol(), "Ga=t,f=24,s=2,v=2,o=z,i=10;" + b64(zlib(raw)));
        Assert.equals(op.error, null);
        Assert.equals(op.image.width, 2);
        Assert.equals(op.image.image.getRGB(0, 1), 0xFF0000FF);
    }
    
    @Test private static void testChunkedContinuousBase64SplitAtArbitraryBoundary() {
        byte[] raw = new byte[] {
            (byte) 0xFF, 0, 0, (byte) 0xFF,
            0, (byte) 0xFF, 0, (byte) 0x80
        };
        String encoded = b64(raw);
        GraphicsProtocol protocol = new GraphicsProtocol();
        Assert.equals(feed(protocol, "Ga=t,f=32,s=2,v=1,i=42,m=1;" + encoded.substring(0, 5)), null);
        Assert.equals(feed(protocol, "Gm=1;" + encoded.substring(5, 9)), null);
        GraphicsOperation op = feed(protocol, "Gm=0;" + encoded.substring(9));
        Assert.equals(op.error, null);
        Assert.equals(op.image.width, 2);
        Assert.equals(op.image.image.getRGB(0, 0), 0xFFFF0000);
        Assert.equals(op.image.image.getRGB(1, 0), 0x8000FF00);
    }
    
    @Test private static void testChunkedIndependentlyPaddedBase64() {
        byte[] raw = new byte[] {
            (byte) 0xFF, 0, 0, (byte) 0xFF,
            0, (byte) 0xFF, 0, (byte) 0x80
        };
        byte[] first = new byte[] {raw[0], raw[1], raw[2], raw[3]};
        byte[] second = new byte[] {raw[4], raw[5], raw[6], raw[7]};
        GraphicsProtocol protocol = new GraphicsProtocol();
        // Base64 of 4 bytes is 8 chars with padding, so each chunk is independently padded.
        Assert.equals(feed(protocol, "Ga=t,f=32,s=2,v=1,i=43,m=1;" + b64(first)), null);
        GraphicsOperation op = feed(protocol, "Gm=0;" + b64(second));
        Assert.equals(op.error, null);
        Assert.equals(op.image.image.getRGB(0, 0), 0xFFFF0000);
        Assert.equals(op.image.image.getRGB(1, 0), 0x8000FF00);
    }
    
    @Test private static void testChunkedFinalEmptyMessage() {
        byte[] raw = new byte[] {(byte) 0xFF, 0, 0, (byte) 0xFF};
        GraphicsProtocol protocol = new GraphicsProtocol();
        Assert.equals(feed(protocol, "Ga=T,f=32,s=1,v=1,i=44,m=1,q=2;" + b64(raw)), null);
        GraphicsOperation op = feed(protocol, "Gm=0");
        Assert.equals(op.error, null);
        Assert.equals(op.command.action, 'T');
        Assert.equals(op.image.image.getRGB(0, 0), 0xFFFF0000);
    }
    
    @Test private static void testQueryAndUnsupportedFeatures() {
        GraphicsOperation query = feed(new GraphicsProtocol(), "Ga=q,f=24,s=1,v=1,i=31;/wAA");
        Assert.equals(query.error, null);
        Assert.equals(query.image, null);
        Assert.equals(query.command.action, 'q');
        
        GraphicsOperation unsupportedMedium = feed(new GraphicsProtocol(), "Ga=q,t=f,s=1,v=1,i=31;/wAA");
        Assert.contains(unsupportedMedium.error, "unsupported transmission medium");
        
        GraphicsOperation badFormat = feed(new GraphicsProtocol(), "Ga=t,f=8,s=1,v=1,i=32;AA==");
        Assert.contains(badFormat.error, "unsupported format");
        
        GraphicsOperation read = feed(new GraphicsProtocol(), "Ga=r,i=33");
        Assert.contains(read.error, "EPERM");
        
        GraphicsOperation animation = feed(new GraphicsProtocol(), "Ga=f,i=34");
        Assert.contains(animation.error, "animation is not supported");
    }
    
    @Test private static void testLimitsAndMalformedInput() {
        GraphicsOperation tooLarge = feed(new GraphicsProtocol(), "Ga=t,f=24,s=10001,v=1,i=5;AAAA");
        Assert.contains(tooLarge.error, "dimensions");
        
        GraphicsOperation badBase64 = feed(new GraphicsProtocol(), "Ga=t,f=24,s=1,v=1,i=6;!!!!");
        Assert.contains(badBase64.error, "base64");
        Assert.equals(badBase64.command.imageId, 6L);
        
        GraphicsOperation bothIds = feed(new GraphicsProtocol(), "Ga=t,f=24,s=1,v=1,i=7,I=8;AAAA");
        Assert.contains(bothIds.error, "mutually exclusive");
        
        GraphicsOperation featureQuery = feed(new GraphicsProtocol(), "Ga=q,i=9,e=T,U=1");
        Assert.contains(featureQuery.error, "feature queries");
    }
    
    @Test private static void testResetAbortsChunkedUpload() {
        byte[] raw = new byte[] {(byte) 0xFF, 0, 0, 0};
        GraphicsProtocol protocol = new GraphicsProtocol();
        Assert.equals(feed(protocol, "Ga=t,f=32,s=1,v=1,i=50,m=1;" + b64(raw).substring(0, 4)), null);
        protocol.reset();
        GraphicsOperation fresh = feed(protocol, "Ga=t,f=24,s=1,v=1,i=51;/wAA");
        Assert.equals(fresh.error, null);
        Assert.equals(fresh.command.imageId, 51L);
    }
    
    @Test private static void testPayloadTooLarge() {
        GraphicsProtocol protocol = new GraphicsProtocol(3);
        GraphicsOperation op = feed(protocol, "Ga=t,f=24,s=2,v=1,i=52;" + b64(new byte[6]));
        Assert.contains(op.error, "too large");
    }
}

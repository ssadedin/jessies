package terminator.graphics;

import org.jessies.test.*;
import static org.jessies.test.Assert.*;

public final class ApcLogFilterTest {
    private static String filter(ApcLogFilter filter, String input) {
        char[] chars = input.toCharArray();
        Assert.equals(filter.mightFilter(chars, chars.length), true);
        return filter.filter(chars, chars.length);
    }
    
    @Test private static void testRemovesGraphicsPayload() {
        ApcLogFilter filter = new ApcLogFilter();
        String result = filter(filter, "before\u001b_Ga=t,f=100;AAAA\u001b\\after");
        Assert.equals(result, "before[graphics omitted]after");
    }
    
    @Test private static void testPreservesOrdinaryEscapes() {
        ApcLogFilter filter = new ApcLogFilter();
        char[] chars = "\u001b[31mred\u001b[0m".toCharArray();
        Assert.equals(filter.mightFilter(chars, chars.length), false);
        Assert.equals(filter.filter(chars, chars.length), "\u001b[31mred\u001b[0m");
    }
    
    @Test private static void testHandlesSplitIntroducerAndTerminator() {
        ApcLogFilter filter = new ApcLogFilter();
        char[] first = "one\u001b".toCharArray();
        Assert.equals(filter.mightFilter(first, first.length), true);
        String part1 = filter.filter(first, first.length);
        char[] second = "_Gabc;AAAA\u001b".toCharArray();
        Assert.equals(filter.mightFilter(second, second.length), true);
        String part2 = filter.filter(second, second.length);
        char[] third = "\\two".toCharArray();
        Assert.equals(filter.mightFilter(third, third.length), true);
        String part3 = filter.filter(third, third.length);
        Assert.equals(part1 + part2 + part3, "one[graphics omitted]two");
    }
}

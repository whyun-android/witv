package com.whyun.witv.ui;

import org.junit.Test;
import static org.junit.Assert.*;

public class ChannelNumberInputTest {
    @Test public void validChannelNumberUsesOneBasedIndexAndClears() {
        ChannelNumberInput input = new ChannelNumberInput();
        input.append(1);
        input.append(2);
        assertEquals(11, input.consume(25));
        assertEquals("", input.text());
    }

    @Test public void overflowIsBoundedAndNeverTunesTruncatedPrefix() {
        ChannelNumberInput input = new ChannelNumberInput();
        for (int i = 0; i < 1000; i++) input.append(9);
        assertTrue(input.text().length() <= 11);
        assertEquals(-1, input.consume(Integer.MAX_VALUE));
        input.append(1);
        assertEquals(0, input.consume(25));
    }

    @Test public void leadingZerosStillWork() {
        ChannelNumberInput input = new ChannelNumberInput();
        input.append(0);
        input.append(0);
        input.append(2);
        assertEquals(1, input.consume(25));
    }

    @Test public void outOfRangeAndZeroAreInvalid() {
        ChannelNumberInput input = new ChannelNumberInput();
        input.append(9);
        input.append(9);
        assertEquals(-1, input.consume(12));
        input.append(0);
        assertEquals(-1, input.consume(12));
        input.append(1);
        assertEquals(-1, input.consume(0));
    }
}

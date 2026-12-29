package com.hw.videoprocessor.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

/** A 40-minute video cut in 25: stories 23 and 24 came out empty and 25 was the whole video. */
public class TimeUtilTest {

    @Test
    public void timesPast35MinutesDoNotOverflow() {
        assertEquals(2_112_000_000L, TimeUtil.msToUs(2_112_000));
        assertEquals(2_208_000_000L, TimeUtil.msToUs(2_208_000));
        assertEquals(Long.valueOf(86_400_000_000L), TimeUtil.msToUsOrNull(24 * 60 * 60 * 1000));
    }

    @Test
    public void noTimeStaysNoTime() {
        assertNull(TimeUtil.msToUsOrNull(null));
    }
}

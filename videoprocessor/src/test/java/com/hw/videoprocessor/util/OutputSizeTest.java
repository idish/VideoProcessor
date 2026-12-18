package com.hw.videoprocessor.util;

import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class OutputSizeTest {

    private static String fit(int w, int h, int maxLong, int maxShort) {
        return OutputSize.fit(w, h, maxLong, maxShort).toString();
    }

    private static String candidates(int w, int h, int maxLong, int maxShort, int encoderMaxSide) {
        List<OutputSize> sizes = OutputSize.candidates(w, h, maxLong, maxShort, encoderMaxSide);
        return sizes.toString();
    }

    @Test
    public void keepsTheSizeWithNoLimit() {
        assertEquals("1080x2400", fit(1080, 2400, 0, 0));
        assertEquals("3840x2160", fit(3840, 2160, 0, 0));
    }

    @Test
    public void oddSizesStillBecomeEven() {
        assertEquals("1082x1920", fit(1081, 1919, 0, 0));
    }

    @Test
    public void fitsInTheBoxInEitherOrientation() {
        assertEquals("1080x1920", fit(2160, 3840, 1920, 1080));
        assertEquals("1920x1080", fit(3840, 2160, 1920, 1080));
        assertEquals("864x1920", fit(1080, 2400, 1920, 1080));
        assertEquals("860x1920", fit(1280, 2856, 1920, 1080));
        // Squarer than 9:16: the short side is the limit
        assertEquals("1080x1350", fit(1440, 1800, 1920, 1080));
    }

    @Test
    public void keepsTheShape() {
        OutputSize size = OutputSize.fit(1280, 2856, 1920, 1080);
        double asked = 1280 / 2856.0;
        assertEquals(asked, size.width / (double) size.height, asked * 0.005);
    }

    @Test
    public void smallerVideosKeepTheirSizeInTheBox() {
        assertEquals("720x1280", fit(720, 1280, 1920, 1080));
        assertEquals("1080x1920", fit(1080, 1920, 1920, 1080));
    }

    @Test
    public void capsTheLongSideAtTheEncodersLongestSide() {
        // Galaxy A03s: the MediaTek encoder's widths go up to 1920 (heights to 1072, but it takes 1080x1920)
        assertEquals("[864x1920, 576x1280]", candidates(1080, 2400, 0, 0, 1920));
        assertEquals("[1080x1920, 720x1280]", candidates(1080, 1920, 0, 0, 1920));
        assertEquals("[1080x1920, 720x1280]", candidates(2160, 3840, 0, 0, 1920));
        // A big encoder: the video's own size first, then smaller ones in case configure() refuses it
        assertEquals("[2160x3840, 1080x1920, 720x1280]", candidates(2160, 3840, 0, 0, 8192));
        assertEquals("[1080x2400, 864x1920, 576x1280]", candidates(1080, 2400, 0, 0, 0));
    }

    @Test
    public void theBoxAndTheEncoderBothApply() {
        assertEquals("[1080x1920, 720x1280]", candidates(2160, 3840, 1920, 1080, 8192));
        assertEquals("[720x1280]", candidates(720, 1280, 1920, 1080, 4096));
    }

    @Test
    public void tellsWhenSmaller() {
        assertTrue(OutputSize.fit(1080, 2400, 1920, 1080).isSmallerThan(1080, 2400));
        assertFalse(OutputSize.fit(1080, 1920, 1920, 1080).isSmallerThan(1080, 1920));
    }
}

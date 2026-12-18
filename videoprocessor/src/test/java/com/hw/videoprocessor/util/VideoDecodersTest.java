package com.hw.videoprocessor.util;

import com.hw.videoprocessor.VideoNotSupportedException;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class VideoDecodersTest {

    private static VideoDecoders.Candidate c(String name, boolean hw, boolean size, boolean profile) {
        return new VideoDecoders.Candidate(name, hw, size, profile);
    }

    @Test
    public void keepsTheDefaultDecoderWhenItTakesTheVideo() throws Exception {
        assertNull(VideoDecoders.choose(Arrays.asList(
                c("c2.exynos.hevc.decoder", true, true, true),
                c("c2.android.hevc.decoder", false, true, true)), false));
    }

    @Test
    public void takesASoftwareDecoderForA10BitVideoTheHardwareOneCantRead() throws Exception {
        assertEquals("c2.android.hevc.decoder", VideoDecoders.choose(Arrays.asList(
                c("c2.exynos.hevc.decoder", true, true, false),
                c("c2.android.hevc.decoder", false, true, true)), true));
    }

    @Test
    public void prefersHardwareOverAnEarlierSoftwareDecoder() throws Exception {
        assertEquals("c2.vendor.hevc.decoder", VideoDecoders.choose(Arrays.asList(
                c("c2.exynos.hevc.decoder", true, false, true),
                c("c2.android.hevc.decoder", false, true, true),
                c("c2.vendor.hevc.decoder", true, true, true)), false));
    }

    @Test
    public void takesASoftwareDecoderForASizeTheHardwareOneCantRead() throws Exception {
        assertEquals("c2.android.avc.decoder", VideoDecoders.choose(Arrays.asList(
                c("c2.mtk.avc.decoder", true, false, true),
                c("c2.android.avc.decoder", false, true, true)), false));
    }

    @Test
    public void refusesA10BitVideoNoDecoderTakes() {
        try {
            VideoDecoders.choose(Arrays.asList(
                    c("c2.mtk.hevc.decoder", true, true, false),
                    c("c2.android.hevc.decoder", false, true, false)), true);
            fail();
        } catch (VideoNotSupportedException e) {
            assertEquals(VideoNotSupportedException.Reason.TEN_BIT, e.getReason());
        }
    }

    @Test
    public void leavesItToTheDefaultWhenNoDecoderSaysItTakesAn8BitVideo() throws Exception {
        assertNull(VideoDecoders.choose(Arrays.asList(
                c("c2.mtk.avc.decoder", true, false, true),
                c("c2.android.avc.decoder", false, false, true)), false));
        assertNull(VideoDecoders.choose(Collections.<VideoDecoders.Candidate>emptyList(), true));
    }

    @Test
    public void tellsTenBitProfiles() {
        assertTrue(VideoDecoders.isTenBit("video/hevc", 2));
        assertTrue(!VideoDecoders.isTenBit("video/hevc", 1));
        assertTrue(!VideoDecoders.isTenBit("video/hevc", -1));
        assertTrue(!VideoDecoders.isTenBit("video/avc", 8));
    }
}

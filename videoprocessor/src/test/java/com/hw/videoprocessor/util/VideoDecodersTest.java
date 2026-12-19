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
                c("c2.android.hevc.decoder", false, true, true)), false, "1080x1920"));
    }

    @Test
    public void takesASoftwareDecoderForA10BitVideoTheHardwareOneCantRead() throws Exception {
        assertEquals("c2.android.hevc.decoder", VideoDecoders.choose(Arrays.asList(
                c("c2.exynos.hevc.decoder", true, true, false),
                c("c2.android.hevc.decoder", false, true, true)), true, "1080x1920"));
    }

    @Test
    public void prefersHardwareOverAnEarlierSoftwareDecoder() throws Exception {
        assertEquals("c2.vendor.hevc.decoder", VideoDecoders.choose(Arrays.asList(
                c("c2.exynos.hevc.decoder", true, false, true),
                c("c2.android.hevc.decoder", false, true, true),
                c("c2.vendor.hevc.decoder", true, true, true)), false, "1080x1920"));
    }

    @Test
    public void takesASoftwareDecoderForASizeTheHardwareOneCantRead() throws Exception {
        assertEquals("c2.android.avc.decoder", VideoDecoders.choose(Arrays.asList(
                c("c2.mtk.avc.decoder", true, false, true),
                c("c2.android.avc.decoder", false, true, true)), false, "1080x1920"));
    }

    @Test
    public void refusesA10BitVideoNoDecoderTakes() {
        try {
            VideoDecoders.choose(Arrays.asList(
                    c("c2.mtk.hevc.decoder", true, true, false),
                    c("c2.android.hevc.decoder", false, true, false)), true, "1080x1920");
            fail();
        } catch (VideoNotSupportedException e) {
            assertEquals(VideoNotSupportedException.Reason.TEN_BIT, e.getReason());
        }
    }

    @Test
    public void refusesASizeNoDecoderTakes() {
        // Galaxy A03s: its decoders go up to 2048, and handing one a 4K video crashed the phone
        try {
            VideoDecoders.choose(Arrays.asList(
                    c("c2.mtk.avc.decoder", true, false, true),
                    c("c2.android.avc.decoder", false, false, true)), false, "2160x3840");
            fail();
        } catch (VideoNotSupportedException e) {
            assertEquals(VideoNotSupportedException.Reason.SIZE, e.getReason());
            assertTrue(e.getMessage().contains("2160x3840"));
        }
    }

    @Test
    public void leavesItToTheDefaultWithNoDecoderListed() throws Exception {
        assertNull(VideoDecoders.choose(Collections.<VideoDecoders.Candidate>emptyList(), true, "1080x1920"));
    }

    @Test
    public void tellsTenBitProfiles() {
        assertTrue(VideoDecoders.isTenBit("video/hevc", 2));
        assertTrue(!VideoDecoders.isTenBit("video/hevc", 1));
        assertTrue(!VideoDecoders.isTenBit("video/hevc", -1));
        assertTrue(!VideoDecoders.isTenBit("video/avc", 8));
    }
}

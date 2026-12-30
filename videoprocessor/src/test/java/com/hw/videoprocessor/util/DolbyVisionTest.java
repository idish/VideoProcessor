package com.hw.videoprocessor.util;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class DolbyVisionTest {

    @Test
    public void anIPhoneVideoIsReadAsHevcWithoutADolbyVisionDecoder() {
        assertEquals("video/hevc", DolbyVision.baseLayerToUse(0x100, true, false));
    }

    @Test
    public void profiles9And10UseTheirOwnBaseLayers() {
        assertEquals("video/avc", DolbyVision.baseLayerToUse(0x200, true, false));
        assertEquals("video/av01", DolbyVision.baseLayerToUse(0x400, true, false));
    }

    @Test
    public void aPhoneWithADolbyVisionDecoderKeepsUsingIt() {
        assertNull(DolbyVision.baseLayerToUse(0x100, true, true));
    }

    @Test
    public void profile5AndUnknownProfilesAreLeftAlone() {
        assertNull(DolbyVision.baseLayerToUse(0x20, true, false));
        assertNull(DolbyVision.baseLayerToUse(-1, true, false));
    }

    @Test
    public void leftAloneWithoutTheParameterSets() {
        assertNull(DolbyVision.baseLayerToUse(0x100, false, false));
    }

    /** So a phone with no 10-bit decoder says the video is HDR, instead of failing on every part. */
    @Test
    public void theHevcBaseLayerCountsAs10Bit() {
        assertTrue(VideoDecoders.isTenBit("video/hevc", DolbyVision.baseLayerProfile("video/hevc")));
    }
}

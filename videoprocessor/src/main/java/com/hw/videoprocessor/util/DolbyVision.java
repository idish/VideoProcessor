package com.hw.videoprocessor.util;

import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.media.MediaFormat;
import android.os.Build;

import org.jetbrains.annotations.Nullable;

/**
 * Lets a phone without a Dolby Vision decoder read a Dolby Vision video. iPhones record profile 8.4
 * by default, whose track type is {@code video/dolby-vision}; most Android phones have no decoder
 * for that type, so creating one failed (NAME_NOT_FOUND). Profiles 8, 9 and 10 carry a base layer
 * that a plain HEVC, AVC or AV1 decoder reads, so the video is decoded from that. Media3 does the
 * same, and so does Boomerit (idish/boomerang-video-maker#87).
 */
public final class DolbyVision {

    private DolbyVision() {
    }

    // MediaCodecInfo.CodecProfileLevel's values; some of its names need a newer minSdk
    private static final int PROFILE_8 = 0x100;
    private static final int PROFILE_9 = 0x200;
    private static final int PROFILE_10 = 0x400;

    /**
     * Points a Dolby Vision format at its base layer when the phone has no Dolby Vision decoder.
     * Every other format comes back unchanged. Changes and returns {@code format}.
     */
    public static MediaFormat toBaseLayerIfNeeded(MediaFormat format) {
        if (!MediaFormat.MIMETYPE_VIDEO_DOLBY_VISION.equalsIgnoreCase(format.getString(MediaFormat.KEY_MIME))) {
            return format;
        }
        int profile = format.containsKey(MediaFormat.KEY_PROFILE) ? format.getInteger(MediaFormat.KEY_PROFILE) : -1;
        String base = baseLayerToUse(profile, format.containsKey("csd-0"),
                hasDecoder(MediaFormat.MIMETYPE_VIDEO_DOLBY_VISION));
        if (base == null) return format;
        format.setString(MediaFormat.KEY_MIME, base);
        format.setInteger(MediaFormat.KEY_PROFILE, baseLayerProfile(base));
        // It's a Dolby Vision level, which means something else to the base layer's decoder
        if (Build.VERSION.SDK_INT >= 29) format.removeKey(MediaFormat.KEY_LEVEL);
        CL.w("Dolby Vision profile " + profile + ": decoding its " + base + " base layer");
        return format;
    }

    /**
     * The type to decode a Dolby Vision video of this profile as, or null to leave it alone: the
     * phone has a Dolby Vision decoder, the profile has no base layer others can read (5), or the
     * track came without the base layer's parameter sets, so a plain decoder couldn't start.
     */
    @Nullable
    static String baseLayerToUse(int profile, boolean hasParameterSets, boolean hasDolbyVisionDecoder) {
        if (hasDolbyVisionDecoder || !hasParameterSets) return null;
        switch (profile) {
            case PROFILE_8:
                return MediaFormat.MIMETYPE_VIDEO_HEVC;
            case PROFILE_9:
                return MediaFormat.MIMETYPE_VIDEO_AVC;
            case PROFILE_10:
                return MediaFormat.MIMETYPE_VIDEO_AV1;
            default:
                return null;
        }
    }

    /** Profiles 8 and 10 have a 10-bit base layer, profile 9 an 8-bit one. */
    static int baseLayerProfile(String base) {
        switch (base) {
            case MediaFormat.MIMETYPE_VIDEO_HEVC:
                return MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10;
            case MediaFormat.MIMETYPE_VIDEO_AV1:
                return MediaCodecInfo.CodecProfileLevel.AV1ProfileMain10;
            default:
                return MediaCodecInfo.CodecProfileLevel.AVCProfileHigh;
        }
    }

    private static boolean hasDecoder(String mime) {
        for (MediaCodecInfo info : new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos()) {
            if (info.isEncoder()) continue;
            for (String type : info.getSupportedTypes()) {
                if (type.equalsIgnoreCase(mime)) return true;
            }
        }
        return false;
    }
}

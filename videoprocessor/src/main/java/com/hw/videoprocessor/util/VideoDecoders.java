package com.hw.videoprocessor.util;

import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.media.MediaFormat;
import android.os.Build;

import com.hw.videoprocessor.VideoNotSupportedException;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Picks the decoder for a video. {@code MediaCodec.createDecoderByType()} takes the phone's first
 * decoder for the type even when it can't decode this video: a Galaxy A53's (Exynos 1280) and a
 * Galaxy A03s's (MT6765) HEVC decoders take no 10-bit video, so an HDR video from a phone camera
 * failed there. This takes the first decoder that says it takes the video's size and profile,
 * hardware ones first.
 */
public final class VideoDecoders {

    private VideoDecoders() {
    }

    /** A decoder of the video's type, as the phone describes it. */
    static final class Candidate {
        final String name;
        final boolean hardware;
        final boolean takesSize;
        /** True when it lists the video's profile, or the video or the decoder says no profile. */
        final boolean takesProfile;

        Candidate(String name, boolean hardware, boolean takesSize, boolean takesProfile) {
            this.name = name;
            this.hardware = hardware;
            this.takesSize = takesSize;
            this.takesProfile = takesProfile;
        }
    }

    /** Which decoder to use. */
    public static final class Choice {
        /** The decoder to create by name, or null for {@code createDecoderByType()}. */
        @Nullable
        public final String name;
        /**
         * No decoder says it takes the video's size: if the default one then fails to start, the
         * video is too big for this phone (rather than the decoder being busy).
         */
        public final boolean noneTakesSize;

        Choice(@Nullable String name, boolean noneTakesSize) {
            this.name = name;
            this.noneTakesSize = noneTakesSize;
        }
    }

    /**
     * The decoder for this video: by name when the phone's first one can't take it and another
     * says it can; else the default one (the lists aren't always right, so it still gets a try).
     *
     * @throws VideoNotSupportedException for a 10-bit video no decoder takes the profile of
     */
    public static Choice choose(MediaFormat format) throws VideoNotSupportedException {
        String mime = format.getString(MediaFormat.KEY_MIME);
        if (mime == null) return new Choice(null, false);
        int profile = format.containsKey(MediaFormat.KEY_PROFILE) ? format.getInteger(MediaFormat.KEY_PROFILE) : -1;
        int width = format.containsKey(MediaFormat.KEY_WIDTH) ? format.getInteger(MediaFormat.KEY_WIDTH) : 0;
        int height = format.containsKey(MediaFormat.KEY_HEIGHT) ? format.getInteger(MediaFormat.KEY_HEIGHT) : 0;

        List<Candidate> candidates = new ArrayList<>();
        for (MediaCodecInfo info : new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos()) {
            if (info.isEncoder() || !supportsType(info, mime)) continue;
            if (Build.VERSION.SDK_INT >= 29 && info.isAlias()) continue;
            try {
                MediaCodecInfo.CodecCapabilities caps = info.getCapabilitiesForType(mime);
                if (caps.isFeatureRequired(MediaCodecInfo.CodecCapabilities.FEATURE_SecurePlayback)
                        || caps.isFeatureRequired(MediaCodecInfo.CodecCapabilities.FEATURE_TunneledPlayback)) {
                    continue;
                }
                MediaCodecInfo.VideoCapabilities video = caps.getVideoCapabilities();
                boolean takesSize = video == null || width <= 0 || height <= 0 || video.isSizeSupported(width, height);
                candidates.add(new Candidate(info.getName(), isHardware(info), takesSize, takesProfile(caps, profile)));
            } catch (Exception e) {
                CL.e(e);
            }
        }
        String chosen = choose(candidates, isTenBit(mime, profile));
        if (chosen != null) {
            CL.w("decoding " + mime + " " + width + "x" + height + " profile " + profile + " with " + chosen);
        }
        boolean noneTakesSize = !candidates.isEmpty();
        for (Candidate c : candidates) noneTakesSize &= !c.takesSize;
        return new Choice(chosen, noneTakesSize);
    }

    /** {@link #choose(MediaFormat)}'s rule, on the phone's decoders in its own order. */
    @Nullable
    static String choose(List<Candidate> candidates, boolean tenBit) throws VideoNotSupportedException {
        Candidate firstTakesAll = null;
        boolean anyTakesProfile = false;
        for (Candidate c : candidates) {
            anyTakesProfile |= c.takesProfile;
            if (c.takesSize && c.takesProfile) {
                if (firstTakesAll == null) firstTakesAll = c;
                if (c.hardware) {
                    firstTakesAll = c;
                    break;
                }
            }
        }
        if (tenBit && !anyTakesProfile && !candidates.isEmpty()) {
            throw new VideoNotSupportedException(VideoNotSupportedException.Reason.TEN_BIT,
                    "No decoder on this phone takes this 10-bit (HDR) video");
        }
        if (firstTakesAll == null || (!candidates.isEmpty() && candidates.get(0) == firstTakesAll)) {
            return null;
        }
        return firstTakesAll.name;
    }

    private static boolean supportsType(MediaCodecInfo info, String mime) {
        for (String type : info.getSupportedTypes()) {
            if (type.equalsIgnoreCase(mime)) return true;
        }
        return false;
    }

    private static boolean isHardware(MediaCodecInfo info) {
        if (Build.VERSION.SDK_INT >= 29) return info.isHardwareAccelerated();
        String name = info.getName().toLowerCase();
        return !name.startsWith("omx.google.") && !name.startsWith("c2.android.");
    }

    private static boolean takesProfile(MediaCodecInfo.CodecCapabilities caps, int profile) {
        if (profile < 0 || caps.profileLevels == null || caps.profileLevels.length == 0) return true;
        for (MediaCodecInfo.CodecProfileLevel level : caps.profileLevels) {
            if (level.profile == profile) return true;
        }
        return false;
    }

    /** Whether the profile carries 10-bit pictures (HDR video from phone cameras is). */
    static boolean isTenBit(String mime, int profile) {
        if (profile < 0) return false;
        switch (mime.toLowerCase()) {
            case MediaFormat.MIMETYPE_VIDEO_HEVC:
                return profile == MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10
                        || profile == MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10HDR10
                        || profile == MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10HDR10Plus;
            case MediaFormat.MIMETYPE_VIDEO_VP9:
                return profile == MediaCodecInfo.CodecProfileLevel.VP9Profile2
                        || profile == MediaCodecInfo.CodecProfileLevel.VP9Profile3
                        || profile == MediaCodecInfo.CodecProfileLevel.VP9Profile2HDR
                        || profile == MediaCodecInfo.CodecProfileLevel.VP9Profile3HDR
                        || profile == MediaCodecInfo.CodecProfileLevel.VP9Profile2HDR10Plus
                        || profile == MediaCodecInfo.CodecProfileLevel.VP9Profile3HDR10Plus;
            case MediaFormat.MIMETYPE_VIDEO_AV1:
                return profile == MediaCodecInfo.CodecProfileLevel.AV1ProfileMain10
                        || profile == MediaCodecInfo.CodecProfileLevel.AV1ProfileMain10HDR10
                        || profile == MediaCodecInfo.CodecProfileLevel.AV1ProfileMain10HDR10Plus;
            case MediaFormat.MIMETYPE_VIDEO_AVC:
                return profile == MediaCodecInfo.CodecProfileLevel.AVCProfileHigh10;
            default:
                return false;
        }
    }
}

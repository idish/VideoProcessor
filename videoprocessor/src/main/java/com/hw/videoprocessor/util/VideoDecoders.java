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

    /**
     * The decoder to create by name for this video, or null for {@code createDecoderByType()}
     * (when the phone's first decoder takes it).
     *
     * @throws VideoNotSupportedException when no decoder on the phone says it takes the video:
     *                                    10-bit (HDR) with no 10-bit decoder, or a size none takes.
     *                                    Handing a decoder a size it doesn't take isn't safe: on a
     *                                    Galaxy A03s (decoders up to 2048) a 4K video crashed a
     *                                    system process and restarted the phone.
     */
    @Nullable
    public static String choose(MediaFormat format) throws VideoNotSupportedException {
        String mime = format.getString(MediaFormat.KEY_MIME);
        if (mime == null) return null;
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
                // Either way round: some decoders only list landscape sizes and read portrait ones too
                boolean takesSize = video == null || width <= 0 || height <= 0
                        || video.isSizeSupported(width, height) || video.isSizeSupported(height, width);
                candidates.add(new Candidate(info.getName(), isHardware(info), takesSize, takesProfile(caps, profile)));
            } catch (Exception e) {
                CL.e(e);
            }
        }
        String chosen = choose(candidates, isTenBit(mime, profile), width + "x" + height);
        if (chosen != null) {
            CL.w("decoding " + mime + " " + width + "x" + height + " profile " + profile + " with " + chosen);
        }
        return chosen;
    }

    /** {@link #choose(MediaFormat)}'s rule, on the phone's decoders in its own order. */
    @Nullable
    static String choose(List<Candidate> candidates, boolean tenBit, String size) throws VideoNotSupportedException {
        if (candidates.isEmpty()) return null;
        Candidate firstTakesAll = null;
        boolean anyTakesProfile = false;
        boolean anyTakesSize = false;
        for (Candidate c : candidates) {
            anyTakesProfile |= c.takesProfile;
            anyTakesSize |= c.takesSize;
            if (c.takesSize && c.takesProfile) {
                if (firstTakesAll == null) firstTakesAll = c;
                if (c.hardware) {
                    firstTakesAll = c;
                    break;
                }
            }
        }
        if (tenBit && !anyTakesProfile) {
            throw new VideoNotSupportedException(VideoNotSupportedException.Reason.TEN_BIT,
                    "No decoder on this phone takes this 10-bit (HDR) video");
        }
        if (!anyTakesSize) {
            throw new VideoNotSupportedException(VideoNotSupportedException.Reason.SIZE,
                    "No decoder on this phone takes a " + size + " video");
        }
        if (firstTakesAll == null || candidates.get(0) == firstTakesAll) {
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

package com.hw.videoprocessor;

/**
 * This phone has no codec that can process the video: trying again won't help.
 */
public class VideoNotSupportedException extends Exception {

    public enum Reason {
        /** 10-bit video (HDR, e.g. HLG or HDR10 from a phone camera) and no decoder takes 10 bits. */
        TEN_BIT,
        /** Bigger than any decoder on the phone takes (e.g. 4K on a phone whose decoders go up to 2048). */
        SIZE,
    }

    private final Reason reason;

    public VideoNotSupportedException(Reason reason, String message) {
        super(message);
        this.reason = reason;
    }

    public VideoNotSupportedException(Reason reason, String message, Throwable cause) {
        super(message, cause);
        this.reason = reason;
    }

    public Reason getReason() {
        return reason;
    }
}

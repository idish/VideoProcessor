package com.hw.videoprocessor.util;

import org.jetbrains.annotations.Nullable;

public final class TimeUtil {

    private TimeUtil() {
    }

    /**
     * Milliseconds as microseconds, in a long: an int overflows past 2,147,483 ms (35:47), and a
     * part of a longer video was then cut empty, or as the whole video.
     */
    public static long msToUs(int ms) {
        return ms * 1000L;
    }

    /** {@link #msToUs(int)}, keeping null (no start or end time). */
    @Nullable
    public static Long msToUsOrNull(@Nullable Integer ms) {
        return ms == null ? null : Long.valueOf(msToUs(ms));
    }
}

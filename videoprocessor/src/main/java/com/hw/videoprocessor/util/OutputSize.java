package com.hw.videoprocessor.util;

import java.util.ArrayList;
import java.util.List;

/**
 * The size to encode a video at. Low-end encoders refuse big sizes outright: a Galaxy A03s's
 * MediaTek encoder takes at most 1920 on either side, so a 1080x2400 screen recording made
 * {@code MediaCodec.configure()} throw.
 *
 * What an encoder says it takes ({@code MediaCodecInfo.VideoCapabilities}) can't be followed to
 * the letter: that same encoder says heights up to 1072 and widths up to 1920, so not even
 * 1080x1920, which it encodes fine. Only its longest side is used here, as a cap on either side;
 * past that, {@link #candidates} lists smaller common sizes to try when configure() refuses one.
 */
public final class OutputSize {

    public final int width;
    public final int height;

    OutputSize(int width, int height) {
        this.width = width;
        this.height = height;
    }

    /** Whether this is smaller than width x height (so the bitrate can come down with it). */
    public boolean isSmallerThan(int width, int height) {
        return (long) this.width * this.height < (long) width * height;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof OutputSize && ((OutputSize) o).width == width && ((OutputSize) o).height == height;
    }

    @Override
    public int hashCode() {
        return width * 31 + height;
    }

    @Override
    public String toString() {
        return width + "x" + height;
    }

    /**
     * The width x height video scaled down, keeping its shape, so its long side is at most maxLong
     * and its short side at most maxShort (0: no limit), in either orientation: 1920 and 1080 fit
     * a portrait video in 1080x1920 and a landscape one in 1920x1080. A video already inside keeps
     * its size. Both sides come out even.
     */
    public static OutputSize fit(int width, int height, int maxLong, int maxShort) {
        boolean portrait = height > width;
        int longSide = portrait ? height : width;
        int shortSide = portrait ? width : height;
        double scale = 1.0;
        if (maxLong > 0) scale = Math.min(scale, maxLong / (double) longSide);
        if (maxShort > 0) scale = Math.min(scale, maxShort / (double) shortSide);
        int newLong = longSide;
        int newShort = shortSide;
        if (scale < 1.0) {
            newLong = evenDown((int) Math.floor(longSide * scale));
            newShort = evenNearest(newLong * shortSide / (double) longSide);
            if (maxShort > 0 && newShort > maxShort) newShort = evenDown(maxShort);
        } else {
            // Unscaled: odd sizes round up to even, as they always have
            newLong = evenUp(newLong);
            newShort = evenUp(newShort);
        }
        return portrait ? new OutputSize(newShort, newLong) : new OutputSize(newLong, newShort);
    }

    /**
     * The sizes to try configuring the encoder at, largest first: the video inside the asked box
     * (maxLong, maxShort; 0 for none) and inside the encoder's longest side (encoderMaxSide, 0 if
     * unknown), then inside 1920x1080 and 1280x720 for an encoder that refuses it anyway.
     */
    public static List<OutputSize> candidates(int width, int height, int maxLong, int maxShort, int encoderMaxSide) {
        int firstLong = maxLong;
        if (encoderMaxSide > 0) firstLong = firstLong > 0 ? Math.min(firstLong, encoderMaxSide) : encoderMaxSide;
        List<OutputSize> sizes = new ArrayList<>();
        sizes.add(fit(width, height, firstLong, maxShort));
        addIfSmaller(sizes, fit(width, height, 1920, 1080));
        addIfSmaller(sizes, fit(width, height, 1280, 720));
        return sizes;
    }

    private static void addIfSmaller(List<OutputSize> sizes, OutputSize size) {
        OutputSize last = sizes.get(sizes.size() - 1);
        if (size.isSmallerThan(last.width, last.height)) sizes.add(size);
    }

    private static int evenDown(int value) {
        return value - value % 2;
    }

    private static int evenUp(int value) {
        return value % 2 == 0 ? value : value + 1;
    }

    private static int evenNearest(double value) {
        return (int) Math.round(value / 2) * 2;
    }
}

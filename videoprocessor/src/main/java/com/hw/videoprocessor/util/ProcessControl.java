package com.hw.videoprocessor.util;

import com.hw.videoprocessor.ProcessCancelledException;

import org.jetbrains.annotations.Nullable;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Shared by the threads of one process call: tells them to stop, and records when a codec last
 * did any work, so a caller can tell a slow process from a stuck one.
 *
 * Stop comes from the caller ({@code cancel}, set from any thread) or from the process itself
 * ({@link #abort()}, e.g. when the video side failed and the audio side is still waiting for it).
 * Activity is {@link System#nanoTime()} of the last decoded or encoded buffer, which doesn't
 * advance while the phone is asleep.
 */
public final class ProcessControl {
    @Nullable
    private final AtomicBoolean mCancel;
    @Nullable
    private final AtomicLong mActivityNs;
    private volatile boolean mAborted;

    public ProcessControl(@Nullable AtomicBoolean cancel, @Nullable AtomicLong activityNs) {
        mCancel = cancel;
        mActivityNs = activityNs;
    }

    public static ProcessControl none() {
        return new ProcessControl(null, null);
    }

    public boolean shouldStop() {
        return mAborted || (mCancel != null && mCancel.get());
    }

    public void abort() {
        mAborted = true;
    }

    public void throwIfStopped(String where) throws ProcessCancelledException {
        if (shouldStop()) {
            throw new ProcessCancelledException(where + (mAborted ? ": aborted" : ": cancelled"));
        }
    }

    /** A codec produced or accepted a buffer. */
    public void touch() {
        if (mActivityNs != null) {
            mActivityNs.set(System.nanoTime());
        }
    }
}

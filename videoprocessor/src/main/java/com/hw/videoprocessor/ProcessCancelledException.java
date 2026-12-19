package com.hw.videoprocessor;

/**
 * A process stopped because its caller cancelled it, or because another of its threads failed
 * first. Not a java.util.concurrent.CancellationException on purpose: Kotlin coroutines treat that
 * one as their own cancellation.
 */
public class ProcessCancelledException extends Exception {
    public ProcessCancelledException(String message) {
        super(message);
    }
}

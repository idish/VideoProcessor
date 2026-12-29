package com.hw.videoprocessor;

import android.content.Context;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import com.hw.videoprocessor.util.TimeUtil;
import com.hw.videoprocessor.util.AudioUtil;
import com.hw.videoprocessor.util.CL;
import com.hw.videoprocessor.util.ProcessControl;
import com.hw.videoprocessor.util.VideoProgressAve;
import com.hw.videoprocessor.util.VideoProgressListener;

import org.jetbrains.annotations.Nullable;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Created by huangwei on 2018/4/8 0008.
 */

public class AudioProcessThread extends Thread implements VideoProgressListener {

    private VideoProcessor.MediaSource mMediaSource;
    private Integer mStartTimeMs;
    private Integer mEndTimeMs;
    private Context mContext;
    private Exception mException;
    private MediaMuxer mMuxer;
    private int mMuxerAudioTrackIndex;
    private MediaExtractor mExtractor;
    private CountDownLatch mMuxerStartLatch;
    private VideoProgressAve mProgressAve;
    private ProcessControl mControl = ProcessControl.none();
    private volatile long mExceptionAtNs;

    public AudioProcessThread(Context context, VideoProcessor.MediaSource mediaSource, MediaMuxer muxer,
                              @Nullable Integer startTimeMs, @Nullable Integer endTimeMs,
                              int muxerAudioTrackIndex,
                              CountDownLatch muxerStartLatch

    ) {
        super("VideoProcessDecodeThread");
        mMediaSource = mediaSource;
        mStartTimeMs = startTimeMs;
        mEndTimeMs = endTimeMs;
        mMuxer = muxer;
        mContext = context;
        mMuxerAudioTrackIndex = muxerAudioTrackIndex;
        mExtractor = new MediaExtractor();
        mMuxerStartLatch = muxerStartLatch;
    }

    @Override
    public void run() {
        super.run();
        try {
            doProcessAudio();
        } catch (Exception e) {
            if (mException == null) {
                mException = e;
                mExceptionAtNs = System.nanoTime();
            }
            CL.e(e);
        } finally {
            mExtractor.release();
        }
    }

    private void doProcessAudio() throws Exception {
        mMediaSource.setDataSource(mExtractor);
        int audioTrackIndex = VideoUtil.selectTrack(mExtractor, true);
        if (audioTrackIndex >= 0) {
            //处理音频
            mExtractor.selectTrack(audioTrackIndex);
            MediaFormat mediaFormat = mExtractor.getTrackFormat(audioTrackIndex);
            String inputMimeType = mediaFormat.containsKey(MediaFormat.KEY_MIME)?mediaFormat.getString(MediaFormat.KEY_MIME):MediaFormat.MIMETYPE_AUDIO_AAC;
            String outputMimeType = MediaFormat.MIMETYPE_AUDIO_AAC;
            //音频暂不支持变速
            Long startTimeUs = TimeUtil.msToUsOrNull(mStartTimeMs);
            Long endTimeUs = TimeUtil.msToUsOrNull(mEndTimeMs);
            // The muxer starts with the video's first encoded frame. Wait in short steps, so a
            // process whose video side failed (or that was cancelled) doesn't hold this for 30 s
            long deadlineNs = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
            while (!mMuxerStartLatch.await(200, TimeUnit.MILLISECONDS)) {
                mControl.throwIfStopped("audio, waiting for the video to start");
                if (System.nanoTime() > deadlineNs) {
                    throw new TimeoutException("wait muxerStartLatch timeout!");
                }
            }
            if (!inputMimeType.equals(outputMimeType)) {
                AudioUtil.writeAudioTrackDecode(mContext, mExtractor, mMuxer, mMuxerAudioTrackIndex, startTimeUs, endTimeUs,
                        this);
            } else {
                AudioUtil.writeAudioTrack(mExtractor, mMuxer, mMuxerAudioTrackIndex, startTimeUs, endTimeUs, this);
            }
        }
        if (mProgressAve != null) {
            mProgressAve.setAudioProgress(1);
        }
        CL.i("Audio Process Done!");
    }

    public Exception getException() {
        return mException;
    }

    public void setControl(ProcessControl control) {
        mControl = control;
    }

    /** {@link System#nanoTime()} when the first error happened, for picking the root cause. */
    public long getExceptionTimeNs() {
        return mExceptionAtNs;
    }

    public void setProgressAve(VideoProgressAve progressAve) {
        mProgressAve = progressAve;
    }

    @Override
    public void onProgress(float progress) {
        mControl.touch();
        if (mProgressAve != null) {
            mProgressAve.setAudioProgress(progress);
        }
    }
}

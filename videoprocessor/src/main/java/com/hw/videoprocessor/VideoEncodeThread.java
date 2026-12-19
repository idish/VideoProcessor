package com.hw.videoprocessor;

import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.view.Surface;
import com.hw.videoprocessor.util.CL;
import com.hw.videoprocessor.util.OutputSize;
import com.hw.videoprocessor.util.ProcessControl;
import com.hw.videoprocessor.util.VideoProgressAve;

import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicBoolean;

import static com.hw.videoprocessor.VideoProcessor.DEFAULT_FRAME_RATE;
import static com.hw.videoprocessor.VideoProcessor.TIMEOUT_USEC;

/**
 * Created by huangwei on 2018/4/8 0008.
 */

public class VideoEncodeThread extends Thread implements IVideoEncodeThread {

    private MediaCodec mEncoder;
    private MediaMuxer mMuxer;
    private AtomicBoolean mDecodeDone;
    private CountDownLatch mMuxerStartLatch;
    private Exception mException;
    private int mBitrate;
    private int mResultWidth;
    private int mResultHeight;
    private int mIFrameInterval;
    private int mFrameRate;
    private MediaExtractor mExtractor;
    private int mVideoIndex;
    //    private volatile InputSurface mInputSurface;
    private volatile CountDownLatch mEglContextLatch;
    private volatile Surface mSurface;
    private VideoProgressAve mProgressAve;
    private ProcessControl mControl = ProcessControl.none();
    private volatile long mExceptionAtNs;
    private int mMaxLongSide;
    private int mMaxShortSide;
    @Nullable
    private OutputSize mOutputSize;

    public VideoEncodeThread(MediaExtractor extractor, MediaMuxer muxer,
                             int bitrate, int resultWidth, int resultHeight, int iFrameInterval,
                             int frameRate, int videoIndex,
                             AtomicBoolean decodeDone, CountDownLatch muxerStartLatch) {
        super("VideoProcessEncodeThread");
        mMuxer = muxer;
        mDecodeDone = decodeDone;
        mMuxerStartLatch = muxerStartLatch;
        mExtractor = extractor;
        mBitrate = bitrate;
        mResultHeight = resultHeight;
        mResultWidth = resultWidth;
        mIFrameInterval = iFrameInterval;
        mVideoIndex = videoIndex;
        mFrameRate = frameRate;
        mEglContextLatch = new CountDownLatch(1);
    }

    @Override
    public void run() {
        super.run();
        try {
            doEncode();
        } catch (Exception e) {
            CL.e(e);
            fail(e);
        } finally {
            if (mEncoder != null) {
                // Apart: stop() throws for a codec whose start() failed, and skipping release()
                // then left the refused codec counted against the phone's codec budget
                try {
                    mEncoder.stop();
                } catch (Exception e) {
                    fail(e);
                    CL.e(e);
                }
                try {
                    mEncoder.release();
                } catch (Exception e) {
                    fail(e);
                    CL.e(e);
                }
            }
        }
    }

    /**
     * Scale the video down, keeping its shape, so its long side is at most maxLongSide and its
     * short side at most maxShortSide (0: no limit). It's also scaled down, without this, when
     * the phone's encoder can't take its size.
     */
    public void setMaxSize(int maxLongSide, int maxShortSide) {
        mMaxLongSide = maxLongSide;
        mMaxShortSide = maxShortSide;
    }

    /** The size the video is encoded at, once the encoder is configured. */
    @Nullable
    public OutputSize getOutputSize() {
        return mOutputSize;
    }

    /**
     * Configures {@link #mEncoder} at the largest size it takes, up to the asked one: low-end
     * encoders refuse big sizes in configure() (IllegalArgumentException). See
     * {@link OutputSize#candidates} for the sizes tried.
     */
    private void configureEncoder(String mimeType, int frameRate) throws Exception {
        List<OutputSize> sizes = OutputSize.candidates(mResultWidth, mResultHeight, mMaxLongSide, mMaxShortSide,
                encoderMaxSide(mEncoder, mimeType));
        for (int i = 0; ; i++) {
            OutputSize size = sizes.get(i);
            try {
                mEncoder.configure(encoderFormat(mimeType, size, frameRate), null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
                mOutputSize = size;
                if (size.width != mResultWidth || size.height != mResultHeight) {
                    CL.w("encoding " + mResultWidth + "x" + mResultHeight + " at " + size);
                }
                return;
            } catch (IllegalArgumentException | MediaCodec.CodecException e) {
                if (i + 1 >= sizes.size()) throw e;
                CL.e("encoder refused " + size + ", trying " + sizes.get(i + 1) + ": " + e);
                // A codec whose configure() failed may be in an error state: start from a new one
                mEncoder.release();
                mEncoder = null;
                mEncoder = MediaCodec.createEncoderByType(mimeType);
            }
        }
    }

    private MediaFormat encoderFormat(String mimeType, OutputSize size, int frameRate) {
        MediaFormat outputFormat = MediaFormat.createVideoFormat(mimeType, size.width, size.height);
        outputFormat.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
        outputFormat.setInteger(MediaFormat.KEY_FRAME_RATE, frameRate);
        outputFormat.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, mIFrameInterval);
        boolean supportProfileHigh = VideoUtil.trySetProfileAndLevel(mEncoder, mimeType, outputFormat,
                MediaCodecInfo.CodecProfileLevel.AVCProfileHigh,
                MediaCodecInfo.CodecProfileLevel.AVCLevel31
        );
        if (supportProfileHigh) {
            CL.i("supportProfileHigh,enable ProfileHigh");
        }
        // Fewer pixels need fewer bits: keep the bits per pixel of the asked size
        long bitrate = mBitrate;
        if (size.isSmallerThan(mResultWidth, mResultHeight)) {
            bitrate = bitrate * size.width * size.height / ((long) mResultWidth * mResultHeight);
        }
        int maxBitrate = VideoUtil.getMaxSupportBitrate(mEncoder, mimeType);
        if (maxBitrate > 0 && bitrate > maxBitrate) {
            CL.e(bitrate + " bitrate too large,set to:" + maxBitrate);
            bitrate = (long) (maxBitrate * 0.8f);//直接设置最大值小米2报错
        }
        outputFormat.setInteger(MediaFormat.KEY_BIT_RATE, (int) bitrate);
        return outputFormat;
    }

    /** The longest side the encoder says it takes (its larger max width or height), 0 if unknown. */
    private static int encoderMaxSide(MediaCodec encoder, String mimeType) {
        try {
            MediaCodecInfo.VideoCapabilities caps =
                    encoder.getCodecInfo().getCapabilitiesForType(mimeType).getVideoCapabilities();
            if (caps == null) return 0;
            return Math.max(caps.getSupportedWidths().getUpper(), caps.getSupportedHeights().getUpper());
        } catch (Exception e) {
            CL.e(e);
            return 0;
        }
    }

    public void setControl(ProcessControl control) {
        mControl = control;
    }

    private void fail(Exception e) {
        if (mException == null) {
            mException = e;
            mExceptionAtNs = System.nanoTime();
        }
    }

    /** {@link System#nanoTime()} when the first error happened, for picking the root cause. */
    public long getExceptionTimeNs() {
        return mExceptionAtNs;
    }

    private void doEncode() throws Exception {
        MediaFormat inputFormat = mExtractor.getTrackFormat(mVideoIndex);
        //初始化编码器
        int frameRate;
        if (mFrameRate > 0) {
            frameRate = mFrameRate;
        } else {
            frameRate = inputFormat.containsKey(MediaFormat.KEY_FRAME_RATE) ? inputFormat.getInteger(inputFormat.KEY_FRAME_RATE) : DEFAULT_FRAME_RATE;
        }
        String mimeType = VideoProcessor.OUTPUT_MIME_TYPE;
        mEncoder = MediaCodec.createEncoderByType(mimeType);
        configureEncoder(mimeType, frameRate);
        mSurface = mEncoder.createInputSurface();

//        mInputSurface = new InputSurface(encodeSurface);
//        mInputSurface.makeCurrent();
        mEncoder.start();
        mEglContextLatch.countDown();

        boolean signalEncodeEnd = false;
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        int encodeTryAgainCount = 0;
        int videoTrackIndex = -5;
        boolean detectTimeError = false;
        final int VIDEO_FRAME_TIME_US = (int) (1000 * 1000f / frameRate);
        long lastVideoFrameTimeUs = -1;
        //开始编码
        //输出
        while (true) {
            mControl.throwIfStopped("encode");
            if (mDecodeDone.get() && !signalEncodeEnd) {
                signalEncodeEnd = true;
                mEncoder.signalEndOfInputStream();
            }
            int outputBufferIndex = mEncoder.dequeueOutputBuffer(info, TIMEOUT_USEC);
            CL.i("encode outputBufferIndex = " + outputBufferIndex);
            if (signalEncodeEnd && outputBufferIndex == MediaCodec.INFO_TRY_AGAIN_LATER) {
                encodeTryAgainCount++;
                if (encodeTryAgainCount > 20) {
                    //三星S8上出现signalEndOfInputStream之后一直tryAgain的问题
                    CL.e("INFO_TRY_AGAIN_LATER 20 times,force End!");
                    break;
                }
            } else {
                encodeTryAgainCount = 0;
            }
            if (outputBufferIndex == MediaCodec.INFO_TRY_AGAIN_LATER) {
                continue;
            } else if (outputBufferIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                MediaFormat newFormat = mEncoder.getOutputFormat();
                if (videoTrackIndex == -5) {
                    videoTrackIndex = mMuxer.addTrack(newFormat);
                    mMuxer.start();
                    mMuxerStartLatch.countDown();
                }
                CL.i("encode newFormat = " + newFormat);
            } else if (outputBufferIndex < 0) {
                //ignore
                CL.e("unexpected result from decoder.dequeueOutputBuffer: " + outputBufferIndex);
            } else {
                //编码数据可用
                mControl.touch();
                ByteBuffer outputBuffer = mEncoder.getOutputBuffer(outputBufferIndex);
                if (info.flags == MediaCodec.BUFFER_FLAG_END_OF_STREAM && info.presentationTimeUs < 0) {
                    info.presentationTimeUs = 0;
                }
                //写入视频
                if (!detectTimeError && lastVideoFrameTimeUs != -1 && info.presentationTimeUs < lastVideoFrameTimeUs + VIDEO_FRAME_TIME_US / 2) {
                    //某些视频帧时间会出错
                    CL.e("video 时间戳错误，lastVideoFrameTimeUs:" + lastVideoFrameTimeUs + " " +
                            "info.presentationTimeUs:" + info.presentationTimeUs + " VIDEO_FRAME_TIME_US:" + VIDEO_FRAME_TIME_US);
                    detectTimeError = true;
                }
                if (detectTimeError) {
                    info.presentationTimeUs = lastVideoFrameTimeUs + VIDEO_FRAME_TIME_US;
                    CL.e("video 时间戳错误，使用修正的时间戳:" + info.presentationTimeUs);
                    detectTimeError = false;
                }
                if (info.flags != MediaCodec.BUFFER_FLAG_CODEC_CONFIG) {
                    lastVideoFrameTimeUs = info.presentationTimeUs;
                }
                CL.i("writeSampleData,size:" + info.size + " time:" + info.presentationTimeUs / 1000);
                mMuxer.writeSampleData(videoTrackIndex, outputBuffer, info);
                notifyProgress(info);
                mEncoder.releaseOutputBuffer(outputBufferIndex, false);
                if (info.flags == MediaCodec.BUFFER_FLAG_END_OF_STREAM) {
                    CL.i("encoderDone");
                    break;
                }
            }
        }
        CL.i("Video Encode Done!");
    }

    private void notifyProgress(MediaCodec.BufferInfo info) {
        if (mProgressAve == null) {
            return;
        }
        mProgressAve.setEncodeTimeStamp((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) > 0 ? Long.MAX_VALUE : info.presentationTimeUs);
    }

    @Override
    public Surface getSurface() {
        return mSurface;
    }

    @Override
    public CountDownLatch getEglContextLatch() {
        return mEglContextLatch;
    }

    public Exception getException() {
        return mException;
    }

    public void setProgressAve(VideoProgressAve progressAve) {
        mProgressAve = progressAve;
    }
}

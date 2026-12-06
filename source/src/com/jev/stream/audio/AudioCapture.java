package com.jev.stream.audio;

import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;

import com.jev.stream.util.Clock;

/**
 * 常驻采集。
 *
 * 2.1 只有 MicProbe 用过 AudioRecord（而且是独占式自检，会和识别器抢麦），
 * 识别链路上没有任何自有采集，于是识别器重启窗口内的语音直接丢。
 *
 * 这里起一条常驻采集线程：PCM16/16k/单声道，20ms 一帧，
 *   - 写入 RingBuffer（识别器重启期间音频不丢）
 *   - 送 EnergyVad（给出真静音时长与电平）
 * 单实例共享，自检和识别都读同一份数据，不再抢麦。
 */
public final class AudioCapture {

    public interface Listener {
        void onLevel(double rmsDb, double peakDb, boolean speaking, int silenceMs);

        void onError(String msg);
    }

    private static AudioCapture INSTANCE;

    private final int sampleRate;
    private final int frameSamples;
    private final RingBuffer ring;
    private final EnergyVad vad;

    private volatile Thread thread;
    private volatile boolean running = false;
    private volatile Listener listener;
    private volatile long startedAtMs = 0L;
    private volatile long framesRead = 0L;
    private volatile String lastError = "";

    private AudioCapture(int sampleRate, int ringMs, double marginDb, double floorDb, int hangoverMs) {
        this.sampleRate = sampleRate;
        this.frameSamples = Math.max(160, sampleRate / 50); // 20ms
        this.ring = RingBuffer.ofMillis(sampleRate, ringMs);
        this.vad = new EnergyVad(sampleRate, marginDb, floorDb, 80, hangoverMs);
    }

    public static synchronized AudioCapture get(int sampleRate, int ringMs, double marginDb,
                                                double floorDb, int hangoverMs) {
        if (INSTANCE == null) {
            INSTANCE = new AudioCapture(sampleRate, ringMs, marginDb, floorDb, hangoverMs);
        }
        return INSTANCE;
    }

    public static synchronized AudioCapture peek() {
        return INSTANCE;
    }

    public RingBuffer ring() {
        return ring;
    }

    public EnergyVad vad() {
        return vad;
    }

    public boolean isRunning() {
        return running;
    }

    public String lastError() {
        return lastError;
    }

    public long framesRead() {
        return framesRead;
    }

    public long lostSamples() {
        return ring.overrunSamples();
    }

    public void setListener(Listener l) {
        this.listener = l;
    }

    /** 当前帧对应的采集时刻（单调）。用于端到端延迟。 */
    public long captureTimeOf(long absSampleIndex) {
        if (startedAtMs <= 0) {
            return Clock.nowMs();
        }
        return startedAtMs + (absSampleIndex * 1000L / sampleRate);
    }

    public long liveCaptureTimeMs() {
        return Clock.nowMs();
    }

    public synchronized boolean start() {
        if (running) {
            return true;
        }
        final int minBuf = Math.max(AudioRecord.getMinBufferSize(sampleRate,
                AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT), frameSamples * 8);
        AudioRecord rec;
        try {
            rec = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, sampleRate,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, minBuf);
            if (rec.getState() != AudioRecord.STATE_INITIALIZED) {
                rec.release();
                rec = new AudioRecord(MediaRecorder.AudioSource.MIC, sampleRate,
                        AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, minBuf);
            }
        } catch (SecurityException e) {
            lastError = "\u6ca1\u6709\u5f55\u97f3\u6743\u9650";
            notifyError(lastError);
            return false;
        } catch (Throwable e) {
            lastError = "AudioRecord \u521d\u59cb\u5316\u5f02\u5e38\uff1a" + e.getClass().getSimpleName();
            notifyError(lastError);
            return false;
        }
        if (rec.getState() != AudioRecord.STATE_INITIALIZED) {
            try {
                rec.release();
            } catch (Throwable ignored) {
            }
            lastError = "AudioRecord \u521d\u59cb\u5316\u5931\u8d25\uff08\u9ea6\u514b\u98ce\u88ab\u5360\u7528\uff1f\uff09";
            notifyError(lastError);
            return false;
        }

        final AudioRecord record = rec;
        running = true;
        vad.reset();
        startedAtMs = Clock.nowMs();
        thread = new Thread(new Runnable() {
            @Override
            public void run() {
                short[] frame = new short[frameSamples];
                try {
                    record.startRecording();
                    int tick = 0;
                    while (running) {
                        int n = record.read(frame, 0, frame.length);
                        if (n <= 0) {
                            if (n == AudioRecord.ERROR_INVALID_OPERATION || n == AudioRecord.ERROR_DEAD_OBJECT) {
                                lastError = "\u91c7\u96c6\u4e2d\u65ad (" + n + ")";
                                notifyError(lastError);
                                break;
                            }
                            continue;
                        }
                        ring.write(frame, 0, n);
                        vad.feed(frame, n);
                        framesRead++;
                        if ((++tick % 3) == 0) {
                            Listener l = listener;
                            if (l != null) {
                                l.onLevel(vad.rmsDb(), vad.peakDb(), vad.speaking(), vad.silenceMs());
                            }
                        }
                    }
                } catch (Throwable t) {
                    lastError = "\u91c7\u96c6\u5f02\u5e38\uff1a" + t.getClass().getSimpleName();
                    notifyError(lastError);
                } finally {
                    try {
                        record.stop();
                    } catch (Throwable ignored) {
                    }
                    try {
                        record.release();
                    } catch (Throwable ignored) {
                    }
                    running = false;
                }
            }
        }, "audio-capture");
        thread.setPriority(Thread.MAX_PRIORITY);
        thread.setDaemon(true);
        thread.start();
        return true;
    }

    public synchronized void stop() {
        running = false;
        Thread t = thread;
        if (t != null) {
            try {
                t.join(300);
            } catch (InterruptedException ignored) {
            }
            thread = null;
        }
    }

    private void notifyError(String m) {
        Listener l = listener;
        if (l != null) {
            l.onError(m);
        }
    }
}

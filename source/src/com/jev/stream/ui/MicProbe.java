package com.jev.stream.ui;

import com.jev.stream.audio.AudioCapture;
import com.jev.stream.model.SessionConfig;
import com.jev.stream.util.Clock;

import java.util.Locale;

/**
 * 麦克风自检 v2（静态 API 与 2.1 兼容）。
 *
 * 2.1 的自检自己 new 了一个 AudioSource.MIC 的 AudioRecord，和 SpeechRecognizer
 * 互斥，边录边自检会互相踢掉。现在复用常驻 AudioCapture 的同一份数据流，
 * 自检期间识别照常工作。
 */
public final class MicProbe {

    public interface Listener {
        void onLevel(float db);

        void onResult(boolean ok, float peakDb, String detail);
    }

    private static volatile boolean running = false;

    private MicProbe() {
    }

    public static boolean isRunning() {
        return running;
    }

    public static void start(final Listener l, final long durationMs) {
        start(l, durationMs, new SessionConfig());
    }

    public static void start(final Listener l, final long durationMs, final SessionConfig cfg) {
        if (running) {
            return;
        }
        running = true;
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                AudioCapture cap = AudioCapture.get(cfg.sampleRate, cfg.ringBufferMs,
                        cfg.vadMarginDb, cfg.vadFloorDb, cfg.vadHangoverMs);
                boolean startedHere = false;
                try {
                    if (!cap.isRunning()) {
                        startedHere = cap.start();
                        if (!startedHere) {
                            l.onResult(false, -99f, cap.lastError().isEmpty()
                                    ? "\u91c7\u96c6\u542f\u52a8\u5931\u8d25" : cap.lastError());
                            return;
                        }
                    }
                    double peak = -99.0;
                    double sum = 0.0;
                    int n = 0;
                    long end = Clock.nowMs() + Math.max(500L, durationMs);
                    while (Clock.nowMs() < end) {
                        double rms = cap.vad().rmsDb();
                        double pk = cap.vad().peakDb();
                        if (pk > peak) {
                            peak = pk;
                        }
                        sum += rms;
                        n++;
                        l.onLevel((float) Math.max(-60.0, Math.min(0.0, rms)));
                        Thread.sleep(60);
                    }
                    double avg = n == 0 ? -99.0 : sum / n;
                    double clip = cap.vad().clipRate();
                    boolean ok = peak > -45.0;
                    String detail;
                    if (!ok) {
                        detail = String.format(Locale.US,
                                "\u7535\u5e73\u8fc7\u4f4e\uff08\u5cf0\u503c %.0f dB\uff09\u00b7 \u68c0\u67e5\u662f\u5426\u9759\u97f3/\u6743\u9650\u88ab\u62d2/\u9ea6\u514b\u98ce\u88ab\u5360\u7528",
                                peak);
                    } else {
                        detail = String.format(Locale.US,
                                "\u91c7\u96c6\u6b63\u5e38 \u00b7 \u5cf0\u503c %.0f dB \u00b7 \u5747\u503c %.0f dB \u00b7 \u524a\u6ce2 %.1f%% \u00b7 \u4e22\u6837 %d",
                                peak, avg, clip * 100.0, cap.lostSamples());
                    }
                    l.onResult(ok, (float) peak, detail);
                } catch (Throwable e) {
                    l.onResult(false, -99f, "\u81ea\u68c0\u5f02\u5e38\uff1a" + e.getClass().getSimpleName());
                } finally {
                    if (startedHere) {
                        cap.stop();
                    }
                    running = false;
                }
            }
        }, "mic-probe");
        t.setDaemon(true);
        t.start();
    }
}

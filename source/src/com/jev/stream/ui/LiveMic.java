package com.jev.stream.ui;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;

import com.jev.stream.audio.AudioCapture;
import com.jev.stream.model.SessionConfig;
import com.jev.stream.mt.LangNames;
import com.jev.stream.util.Clock;

import java.util.ArrayList;

/**
 * 识别会话 v2（类名与 Listener 接口保持兼容）。
 *
 * 修掉 2.1 的三个硬伤：
 *  1) 重启丢音：2.1 在 onResults 后 postDelayed(250ms) 才 destroy+create+startListening，
 *     出错路径 400ms，窗口内语音直接丢。现在预创建待命实例、回调里立刻 startListening，
 *     并把真实重启间隙上报；配合常驻 AudioCapture 的环形缓冲，停顿期间音频不丢。
 *  2) 识别语种从不下发：2.1 全工程没有 EXTRA_LANGUAGE，识别跟随系统 locale。
 *     现在按配置显式下发 EXTRA_LANGUAGE / PREFERENCE / ONLY_RETURN_LANGUAGE_PREFERENCE。
 *  3) silenceMs 是回调时间差：现在改用 AudioCapture 的声学 VAD，并标注来源。
 */
public class LiveMic {

    public interface Listener {
        void onPartial(String text, boolean isFinal, int silenceMs);

        void onState(String state);

        void onError(String msg);

        void onLevel(float db);
    }

    /** 扩展回调，供检验层面板使用；老 Listener 不受影响。 */
    public interface Diagnostics {
        void onRestart(long gapMs, int errorCode);

        void onVad(boolean speaking, int silenceMs, double rmsDb, double peakDb);
    }

    private final Context ctx;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());

    private SessionConfig cfg = new SessionConfig();
    private Diagnostics diag;
    private AudioCapture capture;

    private SpeechRecognizer active;
    private SpeechRecognizer standby;
    private volatile boolean running = false;
    private volatile long lastStopAtMs = 0L;
    private volatile long restarts = 0L;
    private volatile long totalGapMs = 0L;
    private volatile long sessionStartedAt = 0L;
    private int consecutiveErrors = 0;
    private String committed = "";
    /** 本轮会话是否真的拿到过识别结果；用于区分"暂时没说话"和"识别服务根本不可用"。 */
    private boolean everGotResult = false;
    private boolean fatalReported = false;

    public LiveMic(Context ctx, Listener l) {
        this.ctx = ctx.getApplicationContext();
        this.listener = l;
    }

    public LiveMic(Context ctx, SessionConfig cfg, Listener l) {
        this(ctx, l);
        if (cfg != null) {
            this.cfg = cfg;
        }
    }

    public void setConfig(SessionConfig c) {
        if (c != null) {
            this.cfg = c;
        }
    }

    public void setDiagnostics(Diagnostics d) {
        this.diag = d;
    }

    public boolean available() {
        return SpeechRecognizer.isRecognitionAvailable(ctx);
    }

    public long restarts() {
        return restarts;
    }

    public long avgRestartGapMs() {
        return restarts == 0 ? 0 : totalGapMs / restarts;
    }

    public long audioLostSamples() {
        AudioCapture c = capture;
        return c == null ? 0L : c.lostSamples();
    }

    public boolean captureRunning() {
        AudioCapture c = capture;
        return c != null && c.isRunning();
    }

    public void start() {
        if (!available()) {
            if (listener != null) {
                listener.onError("\u672c\u673a\u6ca1\u6709\u53ef\u7528\u7684\u8bed\u97f3\u8bc6\u522b\u670d\u52a1");
            }
            return;
        }
        running = true;
        committed = "";
        consecutiveErrors = 0;
        everGotResult = false;
        fatalReported = false;
        sessionStartedAt = Clock.nowMs();

        // 常驻采集：给 VAD、电平和"重启不丢音"兜底
        capture = AudioCapture.get(cfg.sampleRate, cfg.ringBufferMs, cfg.vadMarginDb,
                cfg.vadFloorDb, cfg.vadHangoverMs);
        capture.setListener(new AudioCapture.Listener() {
            @Override
            public void onLevel(final double rmsDb, final double peakDb, final boolean speaking,
                                final int silenceMs) {
                final Listener l = listener;
                final Diagnostics d = diag;
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        if (l != null) {
                            l.onLevel((float) rmsDb);
                        }
                        if (d != null) {
                            d.onVad(speaking, silenceMs, rmsDb, peakDb);
                        }
                    }
                });
            }

            @Override
            public void onError(final String msg) {
                final Listener l = listener;
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        if (l != null) {
                            l.onError(msg);
                        }
                    }
                });
            }
        });
        capture.start();

        active = create();
        startListening(active);
        prepareStandby();
    }

    public void stop() {
        running = false;
        destroy(active);
        destroy(standby);
        active = null;
        standby = null;
        AudioCapture c = capture;
        if (c != null) {
            c.setListener(null);
            c.stop();
        }
        if (listener != null) {
            listener.onState("\u5df2\u505c\u6b62");
        }
    }

    // ---------------- 内部 ----------------

    private SpeechRecognizer create() {
        SpeechRecognizer r = SpeechRecognizer.createSpeechRecognizer(ctx);
        r.setRecognitionListener(new Cb());
        return r;
    }

    private void prepareStandby() {
        if (!running || standby != null) {
            return;
        }
        try {
            standby = create();
        } catch (Throwable ignored) {
        }
    }

    private Intent intent() {
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
        i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
        i.putExtra("calling_package", ctx.getPackageName());

        // 2.1 从未下发识别语种，识别跟随系统语言
        String tag = LangNames.asrTag(cfg.effectiveAsrLang());
        if (tag != null) {
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, tag);
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, tag);
            i.putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, true);
        }
        // 端点检测收紧：同传不靠它断句，断句交给 VAD + JEV
        i.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 900);
        i.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 700);
        i.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 600);
        return i;
    }

    private void startListening(SpeechRecognizer r) {
        if (r == null || !running) {
            return;
        }
        try {
            r.startListening(intent());
        } catch (Throwable t) {
            if (listener != null) {
                listener.onError("\u542f\u52a8\u8bc6\u522b\u5931\u8d25\uff1a" + t.getClass().getSimpleName());
            }
        }
    }

    /** 立刻切到待命实例，旧实例异步销毁，尽量把重启间隙压到 0。 */
    private void rotate(final int errorCode) {
        if (!running) {
            return;
        }
        long now = Clock.nowMs();
        long gap = lastStopAtMs > 0 ? (now - lastStopAtMs) : 0L;
        restarts++;
        totalGapMs += Math.max(0L, gap);
        Diagnostics d = diag;
        if (d != null) {
            d.onRestart(gap, errorCode);
        }

        final SpeechRecognizer old = active;
        SpeechRecognizer next = standby;
        standby = null;
        if (next == null) {
            next = create();
        }
        active = next;
        startListening(active);
        main.post(new Runnable() {
            @Override
            public void run() {
                destroy(old);
                prepareStandby();
            }
        });
    }

    private void destroy(SpeechRecognizer r) {
        if (r == null) {
            return;
        }
        try {
            r.cancel();
        } catch (Throwable ignored) {
        }
        try {
            r.destroy();
        } catch (Throwable ignored) {
        }
    }

    private int vadSilence() {
        AudioCapture c = capture;
        return c == null ? 0 : c.vad().silenceMs();
    }

    private final class Cb implements RecognitionListener {
        @Override
        public void onReadyForSpeech(Bundle b) {
            consecutiveErrors = 0;
            if (listener != null) {
                listener.onState("\u8046\u542c\u4e2d\u2026");
            }
        }

        @Override
        public void onBeginningOfSpeech() {
        }

        @Override
        public void onRmsChanged(float v) {
            // 电平统一由 AudioCapture 提供，这里不再二次上报
        }

        @Override
        public void onBufferReceived(byte[] b) {
        }

        @Override
        public void onEndOfSpeech() {
            lastStopAtMs = Clock.nowMs();
            if (listener != null) {
                listener.onState("\u5904\u7406\u4e2d\u2026");
            }
        }

        @Override
        public void onError(int code) {
            if (!running) {
                return;
            }
            consecutiveErrors++;
            lastStopAtMs = Clock.nowMs();
            if (code == SpeechRecognizer.ERROR_RECOGNIZER_BUSY && consecutiveErrors < 6) {
                main.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        rotate(SpeechRecognizer.ERROR_RECOGNIZER_BUSY);
                    }
                }, 60);
                return;
            }
            if (code == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                if (listener != null) {
                    listener.onError("\u5f55\u97f3\u6743\u9650\u88ab\u62d2");
                }
                return;
            }
            long delay = consecutiveErrors > 4 ? 400 : 0;
            // 连续失败且从未成功：大概率是设备没有可用的识别服务（国产 ROM 常见）或网络不通，
            // 无限重启只会让界面永远停在"聆听中"，必须给出可操作的降级提示。
            if (!everGotResult && consecutiveErrors >= 4 && !fatalReported) {
                fatalReported = true;
                running = false;
                if (listener != null) {
                    listener.onError("\u8fde\u7eed " + consecutiveErrors
                            + " \u6b21\u8bc6\u522b\u5931\u8d25\uff1a\u672c\u673a\u53ef\u80fd\u6ca1\u6709\u53ef\u7528\u7684\u8bed\u97f3\u8bc6\u522b\u670d\u52a1\u6216\u7f51\u7edc\u4e0d\u901a\uff0c\u5efa\u8bae\u6539\u7528\u300c\u952e\u76d8\u8f93\u5165\u300d\u6216\u300c\u6f14\u793a\u300d");
                    listener.onState("\u5df2\u505c\u6b62");
                }
                return;
            }
            if (delay == 0) {
                rotate(code);
            } else {
                main.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        rotate(-1);
                    }
                }, delay);
            }
        }

        @Override
        public void onPartialResults(Bundle b) {
            String t = first(b);
            if (t == null || t.isEmpty()) {
                return;
            }
            everGotResult = true;
            consecutiveErrors = 0;
            if (listener != null) {
                listener.onPartial(t, false, vadSilence());
            }
        }

        @Override
        public void onResults(Bundle b) {
            String t = first(b);
            lastStopAtMs = Clock.nowMs();
            everGotResult = true;
            consecutiveErrors = 0;
            if (t != null && !t.isEmpty() && listener != null) {
                listener.onPartial(t, true, vadSilence());
            }
            committed = "";
            rotate(0);
        }

        @Override
        public void onEvent(int i, Bundle b) {
        }

        private String first(Bundle b) {
            if (b == null) {
                return null;
            }
            ArrayList<String> l = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
            return (l == null || l.isEmpty()) ? null : l.get(0);
        }
    }

    /** 2.1 的改写标记，保留给 UI。 */
    public static final String REWRITE_MARK = "\u0001";

    public static String delta(String committed, String now) {
        if (now == null) {
            return "";
        }
        if (committed == null || committed.isEmpty()) {
            return now;
        }
        if (now.startsWith(committed)) {
            return now.substring(committed.length());
        }
        int m = Math.min(committed.length(), now.length());
        int i = 0;
        while (i < m && committed.charAt(i) == now.charAt(i)) {
            i++;
        }
        if (i < committed.length() * 0.6) {
            return REWRITE_MARK + now;
        }
        return now.substring(i);
    }
}

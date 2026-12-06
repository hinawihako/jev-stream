package com.jev.stream.output;

import android.content.Context;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;

import com.jev.stream.mt.LangNames;
import com.jev.stream.util.Clock;

/**
 * TTS 输出 v2。
 *
 * 2.1 的问题：
 *  - speak() 的语种来自 OutputRouter.detectLang(译文)，按字符数猜 zh/en/ta 三类，
 *    日文汉字会被判成 zh 用中文嗓音读，而且完全忽略配置里的 ttsLang；
 *  - QUEUE_ADD 无限排队，积压后译音越听越滞后；
 *  - 每条都 setLanguage 一次。
 *
 * 现在：语种以配置为准（仅在配置缺失时才回落检测），加背压，首帧时刻回调出去
 * 以便统计真正的端到端延迟。
 */
public class TtsSink {

    public interface Listener {
        void onSpeakStart(long seq, long startLatencyMs);

        void onSpeakDone(long seq);

        void onLanguageMissing(String lang);

        void onDropped(long seq, String why);
    }

    private TextToSpeech tts;
    private volatile boolean ready = false;
    private volatile boolean unavailable = false;
    private volatile Listener listener;
    private volatile String lang = "zh";
    private volatile String appliedLang = null;
    private TtsBackpressure bp = new TtsBackpressure(2, 6000);
    private volatile long lastStartMs = 0L;
    private volatile long lastRequestAt = 0L;
    /** 设置页的「流式 TTS 播报」开关：关闭时只出字幕，不朗读。 */
    private volatile boolean enabled = true;

    public void setEnabled(boolean b) {
        this.enabled = b;
        if (!b) {
            stop();
        }
    }

    public boolean isEnabled() {
        return this.enabled;
    }

    public void init(Context ctx, Listener l) {
        this.listener = l;
        this.tts = new TextToSpeech(ctx.getApplicationContext(), new TextToSpeech.OnInitListener() {
            @Override
            public void onInit(int status) {
                ready = (status == TextToSpeech.SUCCESS);
                unavailable = !ready;
            }
        });
        this.tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
            @Override
            public void onStart(String id) {
                long now = Clock.nowMs();
                lastStartMs = now - lastRequestAt;
                Listener x = listener;
                if (x != null) {
                    x.onSpeakStart(parse(id), lastStartMs);
                }
            }

            @Override
            public void onDone(String id) {
                bp.onSpoken();
                Listener x = listener;
                if (x != null) {
                    x.onSpeakDone(parse(id));
                }
            }

            @Override
            public void onError(String id) {
                bp.onSpoken();
            }
        });
    }

    public void configure(String lang, int queueMax, long maxAgeMs) {
        if (lang != null && !lang.isEmpty()) {
            this.lang = lang;
        }
        this.bp = new TtsBackpressure(queueMax, maxAgeMs);
    }

    public void setLang(String lang) {
        if (lang != null && !lang.isEmpty() && !lang.equals(this.lang)) {
            this.lang = lang;
            this.appliedLang = null; // 下次 speak 重新 setLanguage
        }
    }

    public String lang() {
        return lang;
    }

    public boolean isReady() {
        return ready && !unavailable;
    }

    public long lastStartLatencyMs() {
        return lastStartMs;
    }

    public TtsBackpressure backpressure() {
        return bp;
    }

    /**
     * @param createdAtMs 这条译文产生的时刻（单调时钟），用于判断是否太旧
     * @return 是否真的提交给了合成器
     */
    public boolean speak(long seq, String text, long createdAtMs) {
        if (!enabled || !isReady() || text == null || text.trim().isEmpty()) {
            return false;
        }
        long now = Clock.nowMs();
        TtsBackpressure.Decision d = bp.decide(createdAtMs, now);
        if (d == TtsBackpressure.Decision.DROP) {
            Listener l = listener;
            if (l != null) {
                l.onDropped(seq, "stale");
            }
            return false;
        }
        if (!lang.equals(appliedLang)) {
            int r = tts.setLanguage(LangNames.locale(lang));
            if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
                Listener l = listener;
                if (l != null) {
                    l.onLanguageMissing(lang);
                }
                tts.setLanguage(java.util.Locale.getDefault());
            }
            appliedLang = lang;
        }
        lastRequestAt = now;
        int mode = (d == TtsBackpressure.Decision.FLUSH)
                ? TextToSpeech.QUEUE_FLUSH : TextToSpeech.QUEUE_ADD;
        tts.speak(text, mode, null, "u" + seq);
        return true;
    }

    public void stop() {
        if (tts != null) {
            tts.stop();
        }
        bp.onStopped();
    }

    public void shutdown() {
        if (tts != null) {
            tts.stop();
            tts.shutdown();
            tts = null;
            ready = false;
        }
    }

    private static long parse(String id) {
        try {
            return Long.parseLong(id.replace("u", ""));
        } catch (Exception e) {
            return -1L;
        }
    }
}

package com.jev.stream.screen;

import android.content.Context;
import android.content.SharedPreferences;
import com.jev.stream.jev.JevEngine;
import com.jev.stream.metrics.Metrics;
import com.jev.stream.model.SessionConfig;
import com.jev.stream.pipeline.Pipeline;
import com.jev.stream.pipeline.PipelineEvent;
import java.util.Locale;

/* JADX INFO: loaded from: classes.dex */
public class ScreenBridge {
    private static final ScreenBridge I = new ScreenBridge();
    private static final String PREF = "jev_screen";
    private Context appCtx;
    private SessionConfig cfg;
    private volatile Listener listener;
    private ScreenOverlay overlay;
    private Pipeline pipeline;
    private volatile boolean serviceConnected = false;
    private volatile boolean active = false;
    private long seq = 0;
    private int translated = 0;

    public interface Listener {
        void onScreenEvent(String str);

        void onScreenResult(String str, String str2, String str3, double d, String str4);

        void onServiceState(boolean z);
    }

    public static ScreenBridge get() {
        return I;
    }

    private ScreenBridge() {
    }

    public synchronized Pipeline ensure(Context context, SessionConfig sessionConfig) {
        if (this.pipeline == null) {
            this.appCtx = context.getApplicationContext();
            this.active = prefs().getBoolean("active", false);
            // 用配置副本：读屏管线不需要 TTS，但不能把语音模式的 TTS 开关一起改掉。
            this.cfg = sessionConfig.copy();
            this.cfg.ttsEnabled = false;
            this.pipeline = new Pipeline(context.getApplicationContext(), this.cfg, new Pipeline.Listener() { // from class: com.jev.stream.screen.ScreenBridge$$ExternalSyntheticLambda0
                @Override // com.jev.stream.pipeline.Pipeline.Listener
                public final void onEvent(PipelineEvent pipelineEvent) {
                    onPipelineEvent(pipelineEvent);
                }
            });
            // 读屏管线必须一直处于 running 状态，否则 pushChunk 会被直接丢弃，
            // 悬浮窗会永远停在"翻译中…"（2.2 的实际表现）。
            this.pipeline.setRunning(true);
        }
        return this.pipeline;
    }

    public Pipeline pipeline() {
        return this.pipeline;
    }

    public Metrics metrics() {
        Pipeline pipeline = this.pipeline;
        if (pipeline == null) {
            return null;
        }
        return pipeline.metrics();
    }

    public JevEngine jev() {
        Pipeline pipeline = this.pipeline;
        if (pipeline == null) {
            return null;
        }
        return pipeline.jev();
    }

    public SessionConfig config() {
        return this.cfg;
    }

    public void setListener(Listener listener) {
        this.listener = listener;
        if (listener != null) {
            listener.onServiceState(this.serviceConnected);
        }
    }

    public boolean isServiceConnected() {
        return this.serviceConnected;
    }

    public boolean isActive() {
        return this.active;
    }

    private SharedPreferences prefs() {
        Context context = this.appCtx;
        if (context == null) {
            return null;
        }
        return context.getSharedPreferences(PREF, 0);
    }

    public void setActive(boolean z) {
        this.active = z;
        SharedPreferences sharedPreferencesPrefs = prefs();
        if (sharedPreferencesPrefs != null) {
            sharedPreferencesPrefs.edit().putBoolean("active", z).apply();
        }
        if (z) {
            showOverlay();
        } else {
            hideOverlay();
        }
    }

    public int translatedCount() {
        return this.translated;
    }

    public void bindOverlay(ScreenOverlay screenOverlay) {
        this.overlay = screenOverlay;
    }

    public void onServiceConnected() {
        this.serviceConnected = true;
        Listener listener = this.listener;
        if (listener != null) {
            listener.onServiceState(true);
        }
    }

    public void onServiceDestroyed() {
        this.serviceConnected = false;
        Listener listener = this.listener;
        if (listener != null) {
            listener.onServiceState(false);
        }
    }

    public void onScreenText(String str) {
        Pipeline pipeline = this.pipeline;
        if (pipeline == null || str == null) {
            return;
        }
        String strTrim = str.trim();
        // 一屏往往有几十个文本节点，拼起来会让离线统计翻译完全失准；
        // 这里截到一句/一段（<=160 字符），并尽量在句末切。
        if (strTrim.length() > 160) {
            int cut = -1;
            for (int i = 0; i < Math.min(strTrim.length(), 160); i++) {
                char c = strTrim.charAt(i);
                if (c == '.' || c == '!' || c == '?' || c == '。' || c == '！' || c == '？') {
                    cut = i + 1;
                }
            }
            if (cut >= 24) {
                strTrim = strTrim.substring(0, cut);
            } else {
                strTrim = strTrim.substring(0, 160);
            }
        }
        if (strTrim.isEmpty()) {
            return;
        }
        this.seq++;
        ScreenOverlay screenOverlay = this.overlay;
        if (screenOverlay != null) {
            screenOverlay.setPending(strTrim);
        }
        pipeline.pushChunk(strTrim, 200, true);
        this.translated++;
        Listener listener = this.listener;
        if (listener != null) {
            listener.onScreenEvent("[采集] " + strTrim);
        }
    }

    public boolean isShowingOverlay() {
        ScreenOverlay screenOverlay = this.overlay;
        return screenOverlay != null && screenOverlay.isShowing();
    }

    public void showOverlay() {
        ScreenOverlay screenOverlay = this.overlay;
        if (screenOverlay != null) {
            screenOverlay.show();
        }
    }

    public void hideOverlay() {
        ScreenOverlay screenOverlay = this.overlay;
        if (screenOverlay != null) {
            screenOverlay.hide();
        }
    }

    public void reset() {
        Pipeline pipeline = this.pipeline;
        if (pipeline != null) {
            pipeline.reset();
        }
        this.translated = 0;
    }

    static /* synthetic */ class SwitchMapHolder {
        static final /* synthetic */ int[] $SwitchMap$com$jev$stream$pipeline$PipelineEvent$Kind;

        static {
            int[] iArr = new int[PipelineEvent.Kind.values().length];
            $SwitchMap$com$jev$stream$pipeline$PipelineEvent$Kind = iArr;
            try {
                iArr[PipelineEvent.Kind.GATE.ordinal()] = 1;
            } catch (NoSuchFieldError unused) {
            }
            try {
                $SwitchMap$com$jev$stream$pipeline$PipelineEvent$Kind[PipelineEvent.Kind.SUBTITLE.ordinal()] = 2;
            } catch (NoSuchFieldError unused2) {
            }
            try {
                $SwitchMap$com$jev$stream$pipeline$PipelineEvent$Kind[PipelineEvent.Kind.REVIEW.ordinal()] = 3;
            } catch (NoSuchFieldError unused3) {
            }
            try {
                $SwitchMap$com$jev$stream$pipeline$PipelineEvent$Kind[PipelineEvent.Kind.DECISION.ordinal()] = 4;
            } catch (NoSuchFieldError unused4) {
            }
            try {
                $SwitchMap$com$jev$stream$pipeline$PipelineEvent$Kind[PipelineEvent.Kind.INFO.ordinal()] = 5;
            } catch (NoSuchFieldError unused5) {
            }
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void onPipelineEvent(PipelineEvent pipelineEvent) {
        Listener listener;
        int i = SwitchMapHolder.$SwitchMap$com$jev$stream$pipeline$PipelineEvent$Kind[pipelineEvent.kind.ordinal()];
        if (i == 1) {
            ScreenOverlay screenOverlay = this.overlay;
            if (screenOverlay != null) {
                screenOverlay.setGateState(pipelineEvent.action, pipelineEvent.score);
            }
            Listener listener2 = this.listener;
            if (listener2 != null) {
                listener2.onScreenEvent("[gate] " + pipelineEvent.action + " " + pipelineEvent.text);
                return;
            }
            return;
        }
        if (i == 2) {
            String action = pipelineEvent.action;
            if (action == null || action.isEmpty()) {
                Object payload = pipelineEvent.payload;
                if (payload instanceof com.jev.stream.model.GateResult) {
                    action = ((com.jev.stream.model.GateResult) payload).action.name();
                }
            }
            Listener listener3 = this.listener;
            if (listener3 != null) {
                listener3.onScreenResult(pipelineEvent.text2, pipelineEvent.text, action, pipelineEvent.score, "");
            }
            ScreenOverlay screenOverlay = this.overlay;
            if (screenOverlay != null) {
                screenOverlay.update(pipelineEvent.text2, pipelineEvent.text, action, pipelineEvent.score);
                return;
            }
            return;
        }
        if (i == 3) {
            double score = pipelineEvent.score;
            if (pipelineEvent.payload instanceof com.jev.stream.output.ReviewQueue.Item) {
                score = ((com.jev.stream.output.ReviewQueue.Item) pipelineEvent.payload).score;
            }
            Listener listener4 = this.listener;
            if (listener4 != null) {
                listener4.onScreenResult(pipelineEvent.text2, pipelineEvent.text, "BLOCK", score, "queued");
                listener4.onScreenEvent("[block] " + pipelineEvent.tag);
            }
            ScreenOverlay screenOverlay2 = this.overlay;
            if (screenOverlay2 != null) {
                screenOverlay2.update(pipelineEvent.text2, pipelineEvent.text, "BLOCK", score);
                return;
            }
            return;
        }
        if (i != 4) {
            if (i == 5 && (listener = this.listener) != null) {
                listener.onScreenEvent(pipelineEvent.text);
                return;
            }
            return;
        }
        Listener listener5 = this.listener;
        if (listener5 != null) {
            listener5.onScreenEvent("[jev] " + pipelineEvent.tag + "=" + pipelineEvent.text + " " + String.format(Locale.US, "%.2f", Double.valueOf(pipelineEvent.score)));
        }
    }
}

package com.jev.stream.pipeline;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import com.jev.stream.context.ContextStore;
import com.jev.stream.jev.JevEngine;
import com.jev.stream.jev.LanguageId;
import com.jev.stream.metrics.Metrics;
import com.jev.stream.model.AsrPartial;
import com.jev.stream.model.GateResult;
import com.jev.stream.model.JevDecision;
import com.jev.stream.model.MtCandidate;
import com.jev.stream.model.OutputItem;
import com.jev.stream.model.SessionConfig;
import com.jev.stream.mt.StreamingHttpEngine;
import com.jev.stream.mt.TrainedTranslationEngine;
import com.jev.stream.mt.TranslationConstraints;
import com.jev.stream.mt.TranslationEngine;
import com.jev.stream.orchestrator.Orchestrator;
import com.jev.stream.output.OutputRouter;
import com.jev.stream.output.ReviewQueue;
import com.jev.stream.output.TtsSink;
import com.jev.stream.util.Clock;
import com.jev.stream.verify.InputGate;

/**
 * 管线 v2。对外 API 与 2.1 保持一致，内部串入前端检验层与上下文层：
 *
 *   采集(AudioCapture+VAD) → 识别(LiveMic) → 【检验层 InputGate】
 *      → 【上下文层 ContextStore】 → JEV → 增量 MT → 门控 → 顺序闸门 → 字幕/TTS
 */
public class Pipeline {

    public interface Listener {
        void onEvent(PipelineEvent e);
    }

    private final Context ctx;
    private final SessionConfig cfg;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Metrics metrics = new Metrics();

    private JevEngine jev;
    private TranslationEngine mt;
    private Orchestrator orch;
    private TtsSink tts;
    private ReviewQueue review;
    private OutputRouter router;
    private ContextStore context;
    private InputGate gate;

    private Listener listener;
    private volatile boolean running = false;
    private long seq = 0L;
    private boolean newTurn = true;
    /** 分块入口（演示脚本 / 读屏文本）的累计缓冲，保证送进管线的是整段文本而不是碎片。 */
    private String chunkBuffer = "";

    public Pipeline(Context ctx, SessionConfig cfg, Listener l) {
        this.ctx = ctx.getApplicationContext();
        this.cfg = cfg;
        this.listener = l;
        build();
    }

    private void build() {
        context = new ContextStore(contextConfig());
        gate = new InputGate(gateConfig());

        jev = new JevEngine(cfg);
        jev.setEnabled(cfg.jevEnabled);
        mt = createEngine();
        orch = new Orchestrator(cfg, jev, mt, metrics, context);
        tts = new TtsSink();
        tts.configure(cfg.targetLang, cfg.ttsQueueMax, cfg.ttsMaxAgeMs);
        tts.setEnabled(cfg.ttsEnabled);
        review = new ReviewQueue();
        router = new OutputRouter(tts, review, metrics);

        router.setListener(new OutputRouter.Listener() {
            @Override
            public void onBuffered(long seq, String text) {
                post(PipelineEvent.buffer(seq, text));
            }

            @Override
            public void onReviewQueued(ReviewQueue.Item item) {
                post(PipelineEvent.review(item));
            }

            @Override
            public void onSpoken(long seq, String text) {
                post(PipelineEvent.spoken(seq, text));
            }

            @Override
            public void onSubtitle(long seq, String text, String source, GateResult g, boolean pending) {
                post(PipelineEvent.subtitle(seq, text, source, g, pending));
            }

            @Override
            public void onTtsMissing(String lang) {
                post(PipelineEvent.info("\u7f3a\u5c11 " + lang + " \u8bed\u97f3\u5305"));
            }
        });
        router.setReviewOutcome(new OutputRouter.ReviewOutcome() {
            @Override
            public void onReviewResolved(long seq, boolean approvedAsIs) {
                orch.observeReviewOutcome(seq, approvedAsIs);
            }
        });

        orch.setListener(new Orchestrator.Listener() {
            @Override
            public void onAsr(AsrPartial p) {
                post(PipelineEvent.asr(p));
            }

            @Override
            public void onDecision(JevDecision d) {
                post(PipelineEvent.decision(d));
            }

            @Override
            public void onDecisionExpired(JevDecision d) {
                post(PipelineEvent.expired(d));
            }

            @Override
            public void onCandidate(MtCandidate c) {
                post(PipelineEvent.candidate(c));
            }

            @Override
            public void onConstraints(long seq, TranslationConstraints c) {
                post(PipelineEvent.constraints(seq, c));
            }

            @Override
            public void onGate(GateResult g, MtCandidate c, AsrPartial p) {
                post(PipelineEvent.gate(g));
            }

            @Override
            public void onOutput(OutputItem item) {
                if (item.kind == OutputItem.Kind.AUDIO) {
                    metrics.recordEndToEnd(item.endToEndMs);
                }
                router.route(item);
            }

            @Override
            public void onStage(String stage, String detail, long ms) {
                post(PipelineEvent.stage(stage, detail, ms));
            }
        });
    }

    private ContextStore.Config contextConfig() {
        ContextStore.Config c = new ContextStore.Config();
        c.maxTurns = cfg.maxContextTurns;
        c.maxChars = cfg.maxContextChars;
        return c;
    }

    private InputGate.Config gateConfig() {
        InputGate.Config c = new InputGate.Config();
        c.debounceMs = cfg.debounceMs;
        c.commitStability = cfg.commitStability;
        c.minDb = cfg.minInputDb;
        c.maxClipRate = cfg.maxClipRate;
        return c;
    }

    private TranslationEngine createEngine() {
        if (cfg.usesNetworkEngine()) {
            return new StreamingHttpEngine(cfg.apiBase, cfg.apiKey, cfg.apiModel, cfg.streaming);
        }
        if ("demo".equals(cfg.engine)) {
            return new com.jev.stream.mt.DemoTranslationEngine();
        }
        return new TrainedTranslationEngine(ctx);
    }

    // ---------------- 输入入口 ----------------

    /**
     * 识别结果入口。text 是 ASR 给出的当前整段文本（不是增量）。
     * 检验层在这里决定接受 / 暂存 / 丢弃，并只把稳定增量交给下游。
     */
    public void pushTurnText(String text, int silenceMs, boolean isFinal) {
        pushTurnText(text, silenceMs, isFinal, true, -20.0, 0.0);
    }

    public void pushTurnText(String text, int silenceMs, boolean isFinal,
                             boolean vadSilence, double micDb, double clipRate) {
        if (!running || text == null) {
            return;
        }
        long now = Clock.nowMs();
        long nextSeq = seq + 1;
        InputGate.Input in = new InputGate.Input(text, isFinal, nextSeq, silenceMs, now)
                .audio(micDb, clipRate);
        InputGate.Verdict v = gate.check(in);
        metrics.recordInput(v.action == InputGate.Action.ACCEPT,
                v.action == InputGate.Action.HOLD, v.rewrite);
        post(PipelineEvent.verify(v));

        if (v.rewrite) {
            context.onRewrite(v.fullText);
        }
        if (v.action != InputGate.Action.ACCEPT) {
            return;
        }

        seq = nextSeq;
        String lang = LanguageId.topLang(v.fullText);
        context.onSourceDelta(seq, v.submitText, lang);

        AsrPartial p = new AsrPartial(seq, v.submitText, v.fullText, lang, now, silenceMs,
                isFinal, vadSilence, now - estimateCaptureLagMs(silenceMs), v.quality);
        if (isFinal) {
            newTurn = true;
        }
        orch.onAsr(p);
        if (isFinal) {
            // 话轮收尾：登记到上下文窗口，清掉当前话轮状态
            main.post(new Runnable() {
                @Override
                public void run() {
                    context.endTurn();
                    gate.beginTurn();
                }
            });
        }
    }

    /** 兼容 2.1 的分块入口（屏幕字幕源会用）。 */
    public void pushChunk(String chunk, int silenceMs, boolean isFinal) {
        if (!running || chunk == null) {
            return;
        }
        // 注意：pushTurnText 的约定是"当前整段文本"，不是增量。
        // 2.2 这里错误地用了 context.currentSource()（只在检验层 ACCEPT 后更新），
        // 演示脚本的中间片因此被当成整句送进翻译，出现"也不generator"这类碎译。
        // 这里自己维护累计缓冲，终态时送整句，然后把缓冲清空。
        this.chunkBuffer = this.chunkBuffer.isEmpty() ? chunk : (this.chunkBuffer + chunk);
        pushTurnText(this.chunkBuffer, silenceMs, isFinal);
        if (isFinal) {
            this.chunkBuffer = "";
        }
    }

    /**
     * 采集到文本的滞后估计：静音时长 + 一帧。用于端到端延迟，
     * 比 2.1 直接用 ASR 回调时刻更接近真实。
     */
    private long estimateCaptureLagMs(int silenceMs) {
        return Math.max(0, silenceMs) + 20;
    }

    // ---------------- 生命周期 ----------------

    public void setRunning(boolean r) {
        this.running = r;
        orch.setPaused(!r);
        if (!r && tts != null) {
            tts.stop();
        }
    }

    public boolean isRunning() {
        return running;
    }

    public void applyConfig() {
        jev.setEnabled(cfg.jevEnabled);
        router.setTtsLang(cfg.targetLang);
        if (tts != null) {
            tts.configure(cfg.targetLang, cfg.ttsQueueMax, cfg.ttsMaxAgeMs);
            tts.setEnabled(cfg.ttsEnabled);
        }
    }

    public void startTts() {
        if (tts != null && !tts.isReady()) {
            tts.init(ctx, new TtsSink.Listener() {
                @Override
                public void onSpeakStart(long seq, long startLatencyMs) {
                    metrics.recordTtsStart(startLatencyMs);
                }

                @Override
                public void onSpeakDone(long seq) {
                }

                @Override
                public void onLanguageMissing(String lang) {
                    post(PipelineEvent.info("\u7f3a\u5c11 " + lang + " \u8bed\u97f3\u5305\uff0c\u5df2\u56de\u9000\u7cfb\u7edf\u8bed\u97f3"));
                }

                @Override
                public void onDropped(long seq, String why) {
                    metrics.recordTtsDropped();
                    post(PipelineEvent.stage("TTS", "drop seq=" + seq + " " + why, 0));
                }
            });
        }
    }

    /** TTS 是否已就绪（自检页用来如实显示，而不是写死 true）。 */
    public boolean ttsReady() {
        return tts != null && tts.isReady();
    }

    public boolean ttsEnabled() {
        return tts != null && tts.isEnabled();
    }

    public void beginNewTurn() {
        newTurn = true;
        chunkBuffer = "";
        context.endTurn();
        gate.beginTurn();
    }

    public void flush() {
        orch.flushWaiting();
    }

    public void reset() {
        orch.reset();
        metrics.reset();
        review.clear();
        gate.reset();
        context.reset();
        seq = 0;
        newTurn = true;
        chunkBuffer = "";
        if (tts != null) {
            tts.stop();
        }
        post(PipelineEvent.info("\u4f1a\u8bdd\u5df2\u91cd\u7f6e"));
    }

    public void rebuildEngine() {
        try {
            orch.shutdown();
            jev.shutdown();
        } catch (Throwable ignored) {
        }
        build();
    }

    public void shutdown() {
        try {
            if (tts != null) {
                tts.shutdown();
            }
            orch.shutdown();
            jev.shutdown();
        } catch (Throwable ignored) {
        }
    }

    private void post(final PipelineEvent e) {
        main.post(new Runnable() {
            @Override
            public void run() {
                Listener l = listener;
                if (l != null) {
                    l.onEvent(e);
                }
            }
        });
    }

    // ---------------- 访问器 ----------------

    public SessionConfig config() {
        return cfg;
    }

    public Metrics metrics() {
        return metrics;
    }

    public JevEngine jev() {
        return jev;
    }

    public ReviewQueue review() {
        return review;
    }

    public OutputRouter router() {
        return router;
    }

    public ContextStore context() {
        return context;
    }

    public InputGate inputGate() {
        return gate;
    }

    public Orchestrator orchestrator() {
        return orch;
    }

    public String engineName() {
        return mt == null ? "-" : mt.name();
    }
}

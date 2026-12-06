package com.jev.stream.orchestrator;

import com.jev.stream.context.ContextStore;
import com.jev.stream.jev.JevEngine;
import com.jev.stream.metrics.Metrics;
import com.jev.stream.model.AsrPartial;
import com.jev.stream.model.GateResult;
import com.jev.stream.model.JevDecision;
import com.jev.stream.model.MtCandidate;
import com.jev.stream.model.OutputItem;
import com.jev.stream.model.SessionConfig;
import com.jev.stream.mt.TermLexicon;
import com.jev.stream.mt.TranslationConstraints;
import com.jev.stream.mt.TranslationEngine;
import com.jev.stream.util.Clock;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 编排层 v2。
 *
 * 2.1 的问题与对应修法：
 *  1) 每个 partial 全量重译 fullText → 现在只译上下文层给出的增量，并带上文；
 *  2) 没有取消：被新 partial 取代的旧请求照样跑完并输出 → 现在用 generation 机制
 *     丢弃过期候选（latestSeq 之外的结果不再进入门控）；
 *  3) 3 线程 HTTP 池 + 零顺序约束会乱序播出 → 现在所有输出过 OrderedEmitter 按 seq 放行；
 *  4) jevLatches 在 evaluate 抛异常时既不 countDown 也不 remove，泄漏并让后续多等 20ms
 *     → 现在 latch 一定会被清理，等待时长可配置；
 *  5) bySeq/srcBySeq/lastCand 只增不减 → 现在按窗口裁剪；
 *  6) anyExpired 一次置位永不复位 → 改为 jev.expiredRecently(时间窗)；
 *  7) 复核结果回灌 JEV 校准器（2.1 的 observeOutcome 无人调用）。
 */
public class Orchestrator {

    public interface Listener {
        void onAsr(AsrPartial p);

        void onDecision(JevDecision d);

        void onDecisionExpired(JevDecision d);

        void onCandidate(MtCandidate c);

        void onConstraints(long seq, TranslationConstraints c);

        void onGate(GateResult g, MtCandidate c, AsrPartial p);

        void onOutput(OutputItem item);

        void onStage(String stage, String detail, long ms);
    }

    private static final int KEEP_WINDOW = 64;

    private final SessionConfig cfg;
    private final JevEngine jev;
    private final TranslationEngine mt;
    private final Metrics metrics;
    private final ContextStore context;

    private final Map<Long, CopyOnWriteArrayList<JevDecision>> bySeq =
            new ConcurrentHashMap<Long, CopyOnWriteArrayList<JevDecision>>();
    private final Map<Long, WaitItem> waiting = new ConcurrentHashMap<Long, WaitItem>();
    private final Map<Long, MtCandidate> lastCand = new ConcurrentHashMap<Long, MtCandidate>();
    private final Map<Long, String> srcBySeq = new ConcurrentHashMap<Long, String>();
    private final Map<Long, AsrPartial> partialBySeq = new ConcurrentHashMap<Long, AsrPartial>();

    private final ExecutorService dispatch;
    private final ScheduledExecutorService ticker;
    private final OrderedEmitter<OutputItem> emitter;

    private final AtomicLong latestSeq = new AtomicLong(0);
    private volatile Listener listener;
    private volatile boolean paused = false;

    private static final class WaitItem {
        MtCandidate cand;
        AsrPartial partial;
        double score;
        double risk;
        long createdAt;
        long deadline;
    }

    public Orchestrator(SessionConfig cfg, JevEngine jev, TranslationEngine mt, Metrics metrics,
                        ContextStore context) {
        this.cfg = cfg;
        this.jev = jev;
        this.mt = mt;
        this.metrics = metrics;
        this.context = context == null ? new ContextStore() : context;

        this.dispatch = Executors.newSingleThreadExecutor(new ThreadFactory() {
            @Override
            public Thread newThread(Runnable r) {
                Thread t = new Thread(r, "orch-dispatch");
                t.setDaemon(true);
                return t;
            }
        });
        this.emitter = new OrderedEmitter<OutputItem>(new OrderedEmitter.Sink<OutputItem>() {
            @Override
            public void emit(long seq, OutputItem item) {
                Listener l = listener;
                if (l != null) {
                    l.onOutput(item);
                }
            }
        }, Math.max(200L, cfg.waitTimeoutMs));

        jev.setListener(new JevEngine.Listener() {
            @Override
            public void onDecision(JevDecision d) {
                decisionsOf(d.seq).add(d);
                Listener l = listener;
                if (l != null) {
                    l.onDecision(d);
                }
                retryWaiting(d.seq);
            }

            @Override
            public void onEvaluated(AsrPartial p, List<JevDecision> ds, long us) {
                metrics.recordJev(us);
                Listener l = listener;
                if (l != null) {
                    l.onStage("JEV", ds.size() + " \u4e2a\u5224\u65ad / " + us + "us", us / 1000);
                }
            }

            @Override
            public void onExpired(JevDecision d) {
                Listener l = listener;
                if (l != null) {
                    l.onDecisionExpired(d);
                }
            }
        });

        this.ticker = Executors.newSingleThreadScheduledExecutor(new ThreadFactory() {
            @Override
            public Thread newThread(Runnable r) {
                Thread t = new Thread(r, "orch-tick");
                t.setDaemon(true);
                return t;
            }
        });
        this.ticker.scheduleAtFixedRate(new Runnable() {
            @Override
            public void run() {
                try {
                    checkTimeouts();
                    emitter.tick(Clock.nowMs());
                } catch (Throwable ignored) {
                }
            }
        }, 60, 60, TimeUnit.MILLISECONDS);
    }

    // ---------------- 输入 ----------------

    /**
     * 输入闸门已经放行的片段进来。p.text 是增量，p.fullText 是当前稳定全文。
     */
    public void onAsr(final AsrPartial p) {
        if (paused) {
            return;
        }
        latestSeq.set(p.seq);
        srcBySeq.put(p.seq, p.fullText);
        partialBySeq.put(p.seq, p);
        trimMaps(p.seq);

        Listener l = listener;
        if (l != null) {
            l.onAsr(p);
            l.onStage("INPUT", "seq=" + p.seq + " lang=" + p.langHint
                    + " sil=" + p.silenceMs + (p.vadSilence ? "(vad)" : "(proxy)"), 0);
        }

        jev.submit(p);

        dispatch.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    // 让 JEV 先落一批判断，但不无限等（2.1 固定 20ms 且 latch 会泄漏）
                    long deadline = Clock.nowMs() + 25;
                    while (decisionsOf(p.seq).isEmpty() && Clock.nowMs() < deadline) {
                        Thread.sleep(3);
                    }
                } catch (InterruptedException ignored) {
                }
                if (p.seq < latestSeq.get() && !p.finalChunk) {
                    // 已被更新的 partial 取代：直接取消，不再浪费一次翻译
                    Listener l2 = listener;
                    if (l2 != null) {
                        l2.onStage("MT", "cancel stale seq=" + p.seq, 0);
                    }
                    return;
                }
                TranslationConstraints c = buildConstraints(p.seq);
                final long t0 = Clock.nowMs();
                mt.translate(p, c, new TranslationEngine.Callback() {
                    @Override
                    public void onResult(MtCandidate cand) {
                        metrics.recordAsr(Math.max(0L, p.tsMs - p.captureTsMs));
                        metrics.recordMt(Clock.nowMs() - t0);
                        handleCandidate(p, cand);
                    }
                });
            }
        });
    }

    private void handleCandidate(AsrPartial p, MtCandidate cand) {
        if (cand == null) {
            return;
        }
        // 过期候选：有更新的片段已经在跑，且本片段不是终态
        if (p.seq < latestSeq.get() && !p.finalChunk) {
            metrics.recordOutOfOrder();
            return;
        }
        metrics.recordBackTranslation(cand.backScore >= 0.35);
        lastCand.put(cand.seq, cand);
        Listener l = listener;
        if (l != null) {
            l.onCandidate(cand);
        }
        judge(cand, p);
    }

    private void judge(MtCandidate cand, AsrPartial p) {
        CopyOnWriteArrayList<JevDecision> ds = decisionsOf(cand.seq);
        jev.markConsumed(cand.seq);

        GatePolicy.Ask ask = new GatePolicy.Ask();
        ask.seq = cand.seq;
        ask.decisions = new ArrayList<JevDecision>(ds);
        ask.cand = cand;
        ask.cfg = cfg;
        ask.decisionExpired = jev.expiredRecently(Math.max(500L, cfg.ttlAmbiguity));
        ask.finalChunk = p.finalChunk;
        ask.newTokens = GatePolicy.countTokens(context.incrementalTarget(cand.text));

        GateResult g = GatePolicy.decide(ask);
        Listener l = listener;
        if (l != null) {
            l.onGate(g, cand, p);
        }
        if (g.action != GateResult.Action.WAIT) {
            waiting.remove(cand.seq);
            metrics.recordGate(g, p.tsMs);
            emit(g, cand, p, "final");
            return;
        }
        WaitItem w = new WaitItem();
        w.cand = cand;
        w.partial = p;
        w.score = g.score;
        w.risk = g.risk;
        w.createdAt = Clock.nowMs();
        w.deadline = w.createdAt + cfg.waitTimeoutMs;
        waiting.put(cand.seq, w);
        metrics.recordGate(g, p.tsMs);
        emit(g, cand, p, "wait");
    }

    private void checkTimeouts() {
        long now = Clock.nowMs();
        for (Long seq : new ArrayList<Long>(waiting.keySet())) {
            WaitItem w = waiting.get(seq);
            if (w == null || now < w.deadline) {
                continue;
            }
            waiting.remove(seq);
            // 非终态且已被更新片段取代的，不再放行，避免播出碎句
            if (w.partial != null && !w.partial.finalChunk && seq < latestSeq.get()) {
                Listener l = listener;
                if (l != null) {
                    l.onStage("GATE", "drop stale wait seq=" + seq, 0);
                }
                continue;
            }
            GateResult g = GatePolicy.onWaitTimeout(seq, w.cand, cfg, w.score, w.risk,
                    jev.expiredRecently(Math.max(500L, cfg.ttlAmbiguity)));
            metrics.recordGate(g, w.partial == null ? 0 : w.partial.tsMs);
            emit(g, w.cand, w.partial, "timeout");
        }
    }

    private void retryWaiting(long seq) {
        WaitItem w = waiting.get(seq);
        if (w == null) {
            return;
        }
        GatePolicy.Ask ask = new GatePolicy.Ask();
        ask.seq = seq;
        ask.decisions = new ArrayList<JevDecision>(decisionsOf(seq));
        ask.cand = w.cand;
        ask.cfg = cfg;
        ask.decisionExpired = jev.expiredRecently(Math.max(500L, cfg.ttlAmbiguity));
        ask.finalChunk = w.partial != null && w.partial.finalChunk;
        ask.newTokens = GatePolicy.countTokens(context.incrementalTarget(w.cand.text));
        GateResult g = GatePolicy.decide(ask);
        if (g.action != GateResult.Action.WAIT) {
            waiting.remove(seq);
            metrics.recordGate(g, w.partial == null ? 0 : w.partial.tsMs);
            emit(g, w.cand, w.partial, "revised-by-jev");
        }
    }

    // ---------------- 输出 ----------------

    private void emit(GateResult g, MtCandidate cand, AsrPartial p, String tag) {
        long wall = Clock.wallMs();
        long e2e = p == null ? 0 : Math.max(0L, Clock.nowMs() - p.captureTsMs);

        // 演示模式：只在终态片段上屏，避免把半句碎译当字幕。
        // 门控/JEV/翻译轨迹照常更新，评委能在管线上看到实时判断，只是字幕卡按句交付。
        if (cfg.emitOnlyFinal && p != null && !p.finalChunk) {
            return;
        }

        OutputItem.Kind kind;
        boolean lowConf = false;
        if (g.action == GateResult.Action.PASS) {
            // 2.1 只有终态才产 AUDIO，非终态一律只上字幕，于是必须等端点检测
            // 1.6 秒静音才能听到译文。streamAudio 打开后非终态也可以播。
            boolean canAudio = p == null || p.finalChunk || cfg.streamAudio;
            kind = canAudio ? OutputItem.Kind.AUDIO : OutputItem.Kind.SUBTITLE;
            lowConf = g.reason.contains("low_confidence_pass");
        } else if (g.action == GateResult.Action.WAIT) {
            kind = OutputItem.Kind.BUFFER;
        } else {
            kind = OutputItem.Kind.REVIEW;
            metrics.recordReview();
        }

        String text = cand == null ? "" : cand.text;
        if (kind == OutputItem.Kind.AUDIO || kind == OutputItem.Kind.SUBTITLE) {
            // 只播增量，已提交部分不重复、不改写。
            // 注意：终态片段同样要走这条去重，否则句末会把整句再播一遍。
            String inc = context.incrementalTarget(text);
            if (inc.trim().isEmpty()) {
                Listener l0 = listener;
                if (l0 != null) {
                    l0.onStage("OUT", "no new content seq=" + g.seq, 0);
                }
                return;
            }
            text = inc;
            context.onCommittedTarget(inc);
        }

        OutputItem item = new OutputItem(g.seq, kind, text,
                p == null ? "" : p.fullText, g, wall, e2e, lowConf);
        if (e2e > 0L && (kind == OutputItem.Kind.AUDIO || kind == OutputItem.Kind.SUBTITLE)) {
            metrics.recordEndToEnd(e2e);
        }
        emitter.offer(g.seq, item, Clock.nowMs());

        Listener l = listener;
        if (l != null) {
            l.onStage("GATE", tag + " " + g.action + " " + String.format("%.2f", g.score), 0);
        }
    }

    // ---------------- 约束 ----------------

    public TranslationConstraints buildConstraints(long seq) {
        TranslationConstraints c = new TranslationConstraints();
        c.targetLang = cfg.targetLang;
        String locked = jev.lockedLang() != null ? jev.lockedLang() : context.lockedLang();
        c.sourceLang = locked != null ? locked : cfg.sourceLang;
        if (c.targetLang != null && c.targetLang.equals(c.sourceLang)) {
            c.identity = true;
        }
        long now = Clock.nowMs();
        for (JevDecision d : decisionsOf(seq)) {
            if (d.isExpired(now)) {
                continue;
            }
            switch (d.type) {
                case LANG_SWITCH:
                    if (!"hold".equals(d.value)) {
                        c.sourceLang = d.value;
                        context.setLockedLang(d.value);
                        if (d.value.equals(cfg.targetLang)) {
                            c.targetLang = "zh".equals(cfg.targetLang) ? "en" : "zh";
                        }
                    }
                    break;
                case AMBIGUITY:
                    if ("term_keep".equals(d.value)) {
                        c.termPolicy = "keep";
                        for (TermLexicon.Term t : TermLexicon.hitsKeep(lastSourceOf(seq))) {
                            c.lockedTerms.add(t.surface);
                            context.putTerm(t.surface, t.surface);
                        }
                    } else if ("term_glossary".equals(d.value)) {
                        c.termPolicy = "glossary";
                        for (TermLexicon.Term t : TermLexicon.hits(lastSourceOf(seq))) {
                            if ("translate".equals(t.policy)) {
                                c.lockedTerms.add(t.surface);
                            }
                            context.putTerm(t.surface, t.zh);
                        }
                    } else if ("clarify".equals(d.value)) {
                        c.clarify = true;
                    }
                    break;
                case TURN_END:
                    c.flush = "true".equals(d.value) && d.confidence > 0.55;
                    break;
                case RISK:
                    try {
                        c.lowRiskOnly = Double.parseDouble(d.value) > 0.5;
                    } catch (NumberFormatException ignored) {
                    }
                    break;
                default:
                    break;
            }
        }
        // 上下文层：前文 + 术语表
        if (cfg.sendContextToEngine) {
            c.contextBlock = context.contextBlock(cfg.maxContextChars);
            c.glossaryBlock = context.glossaryBlock(cfg.maxContextTermsInPrompt);
            c.referents = context.referents();
        }
        Listener l = listener;
        if (l != null) {
            l.onConstraints(seq, c);
        }
        return c;
    }

    // ---------------- 校准闭环 ----------------

    /** 复核被人工通过/修改/拒绝时回灌，让 Calibrator 真正学习。 */
    public void observeReviewOutcome(long seq, boolean approvedAsIs) {
        List<JevDecision> ds = new ArrayList<JevDecision>(decisionsOf(seq));
        if (ds.isEmpty()) {
            return;
        }
        jev.observeOutcome(ds, approvedAsIs);
    }

    // ---------------- 杂项 ----------------

    private CopyOnWriteArrayList<JevDecision> decisionsOf(long seq) {
        CopyOnWriteArrayList<JevDecision> l = bySeq.get(seq);
        if (l == null) {
            l = new CopyOnWriteArrayList<JevDecision>();
            CopyOnWriteArrayList<JevDecision> prev = ((ConcurrentHashMap<Long, CopyOnWriteArrayList<JevDecision>>) bySeq)
                    .putIfAbsent(seq, l);
            if (prev != null) {
                l = prev;
            }
        }
        return l;
    }

    private String lastSourceOf(long seq) {
        String s = srcBySeq.get(seq);
        return s == null ? "" : s;
    }

    /** 2.1 这些 Map 只在 reset 时清理，长会话持续增长。 */
    private void trimMaps(long seq) {
        long cut = seq - KEEP_WINDOW;
        if (cut <= 0) {
            return;
        }
        for (Long k : new ArrayList<Long>(bySeq.keySet())) {
            if (k < cut) {
                bySeq.remove(k);
            }
        }
        for (Long k : new ArrayList<Long>(srcBySeq.keySet())) {
            if (k < cut) {
                srcBySeq.remove(k);
            }
        }
        for (Long k : new ArrayList<Long>(lastCand.keySet())) {
            if (k < cut) {
                lastCand.remove(k);
            }
        }
        for (Long k : new ArrayList<Long>(partialBySeq.keySet())) {
            if (k < cut) {
                partialBySeq.remove(k);
            }
        }
    }

    public void flushWaiting() {
        for (Long seq : new ArrayList<Long>(waiting.keySet())) {
            WaitItem w = waiting.remove(seq);
            if (w != null) {
                GateResult g = GatePolicy.onWaitTimeout(seq, w.cand, cfg, w.score, w.risk, false);
                emit(g, w.cand, w.partial, "flush");
            }
        }
        emitter.flush();
    }

    public ContextStore context() {
        return context;
    }

    public JevEngine jev() {
        return jev;
    }

    public Metrics metrics() {
        return metrics;
    }

    public OrderedEmitter<OutputItem> emitter() {
        return emitter;
    }

    public void setListener(Listener l) {
        this.listener = l;
    }

    public void setPaused(boolean p) {
        this.paused = p;
    }

    public List<JevDecision> snapshot(long seq) {
        return new ArrayList<JevDecision>(decisionsOf(seq));
    }

    public void reset() {
        bySeq.clear();
        waiting.clear();
        lastCand.clear();
        srcBySeq.clear();
        partialBySeq.clear();
        latestSeq.set(0);
        emitter.reset(0);
        context.reset();
    }

    public void shutdown() {
        ticker.shutdownNow();
        dispatch.shutdownNow();
    }
}

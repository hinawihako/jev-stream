package com.jev.stream.test;

import com.jev.stream.context.ContextStore;
import com.jev.stream.jev.JevEngine;
import com.jev.stream.metrics.Metrics;
import com.jev.stream.model.AsrPartial;
import com.jev.stream.model.GateResult;
import com.jev.stream.model.JevDecision;
import com.jev.stream.model.MtCandidate;
import com.jev.stream.model.OutputItem;
import com.jev.stream.model.SessionConfig;
import com.jev.stream.mt.TranslationConstraints;
import com.jev.stream.mt.TranslationEngine;
import com.jev.stream.orchestrator.Orchestrator;
import com.jev.stream.util.Clock;
import com.jev.stream.verify.InputGate;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * 编排层端到端：用假翻译引擎制造真实世界的抖动（后到先返回），
 * 验证输出顺序、过期取消、增量不重复。
 */
public final class PipelineTests {

    private PipelineTests() {
    }

    /** 可控延迟的假引擎。 */
    static final class FakeEngine implements TranslationEngine {
        private final ScheduledExecutorService ex = Executors.newScheduledThreadPool(4);
        private final long[] delays;
        final List<Long> calls = new CopyOnWriteArrayList<Long>();

        FakeEngine(long... delays) {
            this.delays = delays;
        }

        @Override
        public String name() {
            return "fake";
        }

        @Override
        public void translate(final AsrPartial p, TranslationConstraints c, final Callback cb) {
            calls.add(p.seq);
            long d = delays.length == 0 ? 0 : delays[(int) ((p.seq - 1) % delays.length)];
            ex.schedule(new Runnable() {
                @Override
                public void run() {
                    MtCandidate m = new MtCandidate(p.seq, "T" + p.seq, 0.93, Clock.nowMs(), d);
                    m.backScore = 0.9;
                    m.termScore = 1.0;
                    cb.onResult(m);
                }
            }, d, TimeUnit.MILLISECONDS);
        }

        void shutdown() {
            ex.shutdownNow();
        }
    }

    static List<OutputItem> collect(Orchestrator o) {
        final List<OutputItem> out = new CopyOnWriteArrayList<OutputItem>();
        o.setListener(new Orchestrator.Listener() {
            public void onAsr(AsrPartial p) {
            }

            public void onDecision(JevDecision d) {
            }

            public void onDecisionExpired(JevDecision d) {
            }

            public void onCandidate(MtCandidate c) {
            }

            public void onConstraints(long seq, TranslationConstraints c) {
            }

            public void onGate(GateResult g, MtCandidate c, AsrPartial p) {
            }

            public void onOutput(OutputItem item) {
                out.add(item);
            }

            public void onStage(String s, String d, long ms) {
            }
        });
        return out;
    }

    static AsrPartial part(long seq, String delta, String full, boolean fin) {
        long now = Clock.wallMs();
        return new AsrPartial(seq, delta, full, "en", now, fin ? 800 : 100, fin, true, now, 1.0);
    }

    public static void run() throws Exception {
        T.group("T41 编排层：乱序返回仍按 seq 顺序输出");
        SessionConfig cfg = new SessionConfig();
        cfg.waitK = 0;            // 本例只验顺序
        cfg.streamAudio = true;
        cfg.jevEnabled = false;   // 隔离 JEV，只看调度
        JevEngine jev = new JevEngine(cfg);
        jev.setEnabled(false);
        // 第 1 条慢 300ms，第 2 条快 10ms，第 3 条 20ms：2.1 会以 2,3,1 播出
        FakeEngine fe = new FakeEngine(300, 10, 20);
        Metrics m = new Metrics();
        ContextStore cs = new ContextStore();
        Orchestrator o = new Orchestrator(cfg, jev, fe, m, cs);
        List<OutputItem> out = collect(o);

        o.onAsr(part(1, "one", "one", true));
        Thread.sleep(5);
        o.onAsr(part(2, "two", "one two", true));
        Thread.sleep(5);
        o.onAsr(part(3, "three", "one two three", true));
        Thread.sleep(900);

        List<Long> seqs = new ArrayList<Long>();
        for (OutputItem it : out) {
            seqs.add(it.seq);
        }
        T.ok("输出非空", !seqs.isEmpty(), "seqs=" + seqs);
        List<Long> sorted = new ArrayList<Long>(seqs);
        Collections.sort(sorted);
        T.eq("输出严格按 seq 递增", sorted.toString(), seqs.toString());
        o.shutdown();
        jev.shutdown();
        fe.shutdown();

        T.group("T42 编排层：被取代的 partial 不再浪费翻译请求");
        SessionConfig cfg2 = new SessionConfig();
        cfg2.waitK = 0;
        JevEngine jev2 = new JevEngine(cfg2);
        jev2.setEnabled(false);
        FakeEngine fe2 = new FakeEngine(5);
        Orchestrator o2 = new Orchestrator(cfg2, jev2, fe2, new Metrics(), new ContextStore());
        collect(o2);
        // 连续 5 个非终态 partial 快速到达，只有最后一个还有效
        for (int i = 1; i <= 5; i++) {
            o2.onAsr(part(i, "w" + i, "w1..w" + i, false));
        }
        Thread.sleep(400);
        T.lt("翻译调用次数少于片段数（旧请求被取消）", fe2.calls.size(), 5);
        T.ok("最后一个片段一定被翻译", fe2.calls.contains(5L), "calls=" + fe2.calls);
        o2.shutdown();
        jev2.shutdown();
        fe2.shutdown();

        T.group("T43 编排层：上下文层保证译文不重复播出");
        SessionConfig cfg3 = new SessionConfig();
        cfg3.waitK = 0;
        JevEngine jev3 = new JevEngine(cfg3);
        jev3.setEnabled(false);
        // 两次都返回同一句完整译文，第二次应当没有新增内容
        TranslationEngine same = new TranslationEngine() {
            public String name() {
                return "same";
            }

            public void translate(AsrPartial p, TranslationConstraints c, Callback cb) {
                MtCandidate mc = new MtCandidate(p.seq, "会议九点开始", 0.95, Clock.nowMs(), 1);
                mc.backScore = 0.9;
                cb.onResult(mc);
            }
        };
        Orchestrator o3 = new Orchestrator(cfg3, jev3, same, new Metrics(), new ContextStore());
        List<OutputItem> out3 = collect(o3);
        o3.onAsr(part(1, "the meeting", "the meeting", true));
        Thread.sleep(200);
        o3.onAsr(part(2, "starts at nine", "the meeting starts at nine", true));
        Thread.sleep(1200);
        int audio = 0;
        for (OutputItem it : out3) {
            if (it.kind == OutputItem.Kind.AUDIO || it.kind == OutputItem.Kind.SUBTITLE) {
                audio++;
            }
        }
        T.eqLong("相同译文只播一次", 1, audio);
        o3.shutdown();
        jev3.shutdown();

        T.group("T44 检验层 + 上下文层联动：整段改写后重新全量翻译");
        InputGate.Config gc = new InputGate.Config();
        gc.debounceMs = 0;
        gc.commitStability = 2;
        InputGate gate = new InputGate(gc);
        ContextStore ctx = new ContextStore();
        // 第一句
        InputGate.Verdict v1 = gate.check(new InputGate.Input(
                "the charge for the bridge project", true, 1, 800, 1000));
        ctx.onSourceDelta(1, v1.submitText, "en");
        ctx.onCommittedTarget("桥梁项目的费用");
        // ASR 推翻
        InputGate.Verdict v2 = gate.check(new InputGate.Input(
                "actually I mean the bank transfer fee", true, 2, 800, 2000));
        T.ok("检验层标记 rewrite", v2.rewrite, "");
        ctx.onRewrite(v2.fullText);
        T.eq("上下文丢弃旧译文", "", ctx.committedTarget());
        T.eq("重新全量翻译", "actually I mean the bank transfer fee", ctx.peekPendingSource());

        T.group("T45 端到端延迟指标口径");
        Metrics mm = new Metrics();
        mm.recordEndToEnd(1200);
        mm.recordEndToEnd(800);
        mm.recordEndToEnd(1600);
        T.eqLong("p50 端到端", 1200, mm.p50EndToEnd());
        mm.recordGate(new GateResult(1, GateResult.Action.PASS, 0.9, 0.9, 0.9, 0.0,
                "ok", false, Clock.wallMs()), Clock.wallMs() - 300);
        T.ok("旧口径仍可比对", mm.p50FirstAudio() >= 0, "p50FirstAudio=" + mm.p50FirstAudio());
        mm.recordAudioLost(160);
        mm.recordAsrRestart(40);
        mm.recordInput(true, false, false);
        mm.recordInput(false, true, true);
        T.eqLong("丢样统计", 160, mm.audioLostSamples());
        T.eqLong("重启统计", 1, mm.asrRestarts());
        T.eqLong("平均重启间隙", 40, mm.avgAsrRestartGapMs());
        T.eqLong("改写统计", 1, mm.rewriteCount());
        T.near("检验层通过率", 0.5, mm.inputAcceptRate(), 0.001);
    }
}

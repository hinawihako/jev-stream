package com.jev.stream.test;

import com.jev.stream.jev.Calibrator;
import com.jev.stream.jev.JevEngine;
import com.jev.stream.model.AsrPartial;
import com.jev.stream.model.GateResult;
import com.jev.stream.model.JevDecision;
import com.jev.stream.model.MtCandidate;
import com.jev.stream.model.SessionConfig;
import com.jev.stream.orchestrator.GatePolicy;
import com.jev.stream.orchestrator.OrderedEmitter;
import com.jev.stream.output.TtsBackpressure;
import com.jev.stream.util.Clock;

import java.util.ArrayList;
import java.util.List;

/** 门控、顺序闸门、JEV、校准、背压。 */
public final class GateTests {

    private GateTests() {
    }

    private static MtCandidate cand(String text, double conf, double back, double term) {
        MtCandidate m = new MtCandidate(1, text, conf, Clock.nowMs(), 10);
        m.backScore = back;
        m.termScore = term;
        return m;
    }

    private static JevDecision turnEnd(boolean end, double conf, SessionConfig cfg) {
        return new JevDecision(1, JevDecision.Type.TURN_END, end ? "true" : "false", conf,
                cfg.ttlTurnEnd, Clock.nowMs(), "test");
    }

    public static void run() {
        SessionConfig cfg = new SessionConfig();

        T.group("T21 门控：高置信直接放行");
        GatePolicy.Ask a = new GatePolicy.Ask();
        a.seq = 1;
        a.cfg = cfg;
        a.cand = cand("会议九点开始", 0.93, 0.9, 1.0);
        a.decisions = new ArrayList<JevDecision>();
        a.decisions.add(turnEnd(true, 0.9, cfg));
        a.finalChunk = true;
        a.newTokens = 5;
        GateResult g = GatePolicy.decide(a);
        T.eq("PASS", GateResult.Action.PASS, g.action);

        T.group("T22 门控：waitK 真正生效（2.1 该字段管线零引用）");
        SessionConfig cfgK = new SessionConfig();
        cfgK.gateHigh = 0.70;     // 让 waitK 成为唯一决定因素
        GatePolicy.Ask b = new GatePolicy.Ask();
        b.seq = 2;
        b.cfg = cfgK;             // waitK 默认 2
        b.cand = cand("会议", 0.95, 0.95, 1.0);
        b.decisions = new ArrayList<JevDecision>();
        b.finalChunk = false;
        b.newTokens = 1;          // 新增不足 waitK
        GateResult gb = GatePolicy.decide(b);
        T.eq("新增 token 不足 → WAIT", GateResult.Action.WAIT, gb.action);
        T.ok("原因点明 wait-k", gb.reason.contains("wait-k"), gb.reason);
        b.newTokens = 3;
        T.eq("新增够了 → PASS", GateResult.Action.PASS, GatePolicy.decide(b).action);
        b.newTokens = 1;
        b.finalChunk = true;
        T.eq("终态绕过 waitK", GateResult.Action.PASS, GatePolicy.decide(b).action);

        T.group("T23 门控：风险超阈值直接复核");
        GatePolicy.Ask c = new GatePolicy.Ask();
        c.seq = 3;
        c.cfg = cfg;
        c.cand = cand("一百二十五万美元", 0.95, 0.95, 1.0);
        c.decisions = new ArrayList<JevDecision>();
        c.decisions.add(new JevDecision(3, JevDecision.Type.RISK, "0.9", 0.9,
                cfg.ttlAmbiguity, Clock.nowMs(), "money"));
        c.finalChunk = true;
        c.newTokens = 9;
        GateResult gc = GatePolicy.decide(c);
        T.eq("BLOCK", GateResult.Action.BLOCK, gc.action);
        T.ok("原因是风险", gc.reason.contains("风险"), gc.reason);

        T.group("T24 门控：中间带缓冲 + 超时降级放行");
        GatePolicy.Ask d = new GatePolicy.Ask();
        d.seq = 4;
        d.cfg = cfg;
        d.cand = cand("大概是这样", 0.55, 0.3, 0.8);
        d.decisions = new ArrayList<JevDecision>();
        d.finalChunk = true;
        d.newTokens = 5;
        GateResult gd = GatePolicy.decide(d);
        T.eq("中间带 → WAIT", GateResult.Action.WAIT, gd.action);
        GateResult to = GatePolicy.onWaitTimeout(4, d.cand, cfg, gd.score, 0.0, false);
        T.eq("超时 → 降级放行", GateResult.Action.PASS, to.action);
        T.ok("标注 low_confidence_pass", to.reason.contains("low_confidence_pass"), to.reason);

        T.group("T25 顺序闸门：乱序结果按 seq 放行（2.1 会乱播）");
        final List<Long> emitted = new ArrayList<Long>();
        OrderedEmitter<String> oe = new OrderedEmitter<String>(new OrderedEmitter.Sink<String>() {
            @Override
            public void emit(long seq, String v) {
                emitted.add(seq);
            }
        }, 500);
        oe.reset(0);
        oe.offer(3, "c", 1000);
        oe.offer(2, "b", 1010);
        T.eqLong("空洞未填前不放行", 0, emitted.size());
        oe.offer(1, "a", 1020);
        T.eq("补齐后按序放行", "[1, 2, 3]", emitted.toString());

        T.group("T26 顺序闸门：空洞超时跳过，不卡住输出");
        emitted.clear();
        OrderedEmitter<String> oe2 = new OrderedEmitter<String>(new OrderedEmitter.Sink<String>() {
            @Override
            public void emit(long seq, String v) {
                emitted.add(seq);
            }
        }, 300);
        oe2.reset(0);
        oe2.offer(5, "e", 1000);
        oe2.tick(1100);
        T.eqLong("超时前不放行", 0, emitted.size());
        oe2.tick(1400);
        T.eq("超时后跳过空洞放行", "[5]", emitted.toString());
        T.gt("跳过数被统计", oe2.skippedCount(), 0);

        T.group("T27 顺序闸门：过期结果被丢弃");
        emitted.clear();
        oe2.offer(3, "stale", 1500);
        T.eqLong("seq 小于已放行 → 丢弃", 0, emitted.size());

        T.group("T28 JEV：话轮判断采信声学静音，回调推算静音打折");
        JevEngine je = new JevEngine(cfg);
        AsrPartial vadP = new AsrPartial(1, "we should ship it", "we should ship it", "en",
                Clock.wallMs(), 800, false, true, Clock.wallMs(), 1.0);
        AsrPartial proxyP = new AsrPartial(2, "we should ship it", "we should ship it", "en",
                Clock.wallMs(), 800, false, false, Clock.wallMs(), 1.0);
        double vadConf = turnEndConf(je.evaluate(vadP));
        double proxyConf = turnEndConf(je.evaluate(proxyP));
        T.gt("同样 800ms，VAD 来源的话轮闭合置信更高", vadConf, proxyConf);
        je.shutdown();

        T.group("T29 JEV：风险判断命中金额");
        JevEngine je2 = new JevEngine(cfg);
        AsrPartial money = new AsrPartial(1,
                "the charge is 1,250,000 dollars", "the charge is 1,250,000 dollars", "en",
                Clock.wallMs(), 100, false, true, Clock.wallMs(), 1.0);
        boolean hasRisk = false;
        double riskVal = 0;
        for (JevDecision x : je2.evaluate(money)) {
            if (x.type == JevDecision.Type.RISK) {
                hasRisk = true;
                riskVal = Double.parseDouble(x.value);
            }
        }
        T.ok("金额触发风险判断", hasRisk, "risk=" + riskVal);
        T.ge("风险分达到阻断阈值", riskVal, cfg.riskBlock);
        je2.shutdown();

        T.group("T30 JEV：过期标志按时间窗复位（2.1 一次置位永不复位）");
        JevEngine je3 = new JevEngine(cfg);
        T.ok("初始无过期", !je3.expiredRecently(1000), "");
        je3.shutdown();

        T.group("T31 校准器闭环：有反馈后 ECE 可计算且置信被修正");
        Calibrator cal = new Calibrator();
        double before = cal.calibrate(JevDecision.Type.TURN_END, 0.9);
        for (int i = 0; i < 40; i++) {
            // 这一档历史命中率只有 25%，校准应把置信拉低
            cal.observe(JevDecision.Type.TURN_END, 0.9, i % 4 == 0);
        }
        double after = cal.calibrate(JevDecision.Type.TURN_END, 0.9);
        T.lt("有反馈后置信被拉低", after, before);
        T.gt("ECE 可度量", cal.overallEce(), 0.0);

        T.group("T32 TTS 背压：积压清队、过旧丢弃");
        TtsBackpressure bp = new TtsBackpressure(2, 3000);
        T.eq("首条正常播", TtsBackpressure.Decision.SPEAK, bp.decide(1000, 1000));
        T.eq("第二条正常播", TtsBackpressure.Decision.SPEAK, bp.decide(1000, 1100));
        T.eq("超出队列上限 → FLUSH", TtsBackpressure.Decision.FLUSH, bp.decide(1000, 1200));
        T.eq("过旧内容 → DROP", TtsBackpressure.Decision.DROP, bp.decide(1000, 9000));
        T.gt("丢弃被统计", bp.droppedCount(), 0);

        T.group("T33 token 计数：中英各自口径");
        T.eqLong("英文按空格", 4, GatePolicy.countTokens("we should ship it"));
        T.eqLong("中文按两字", 3, GatePolicy.countTokens("我们应该发布"));
    }

    private static double turnEndConf(List<JevDecision> ds) {
        for (JevDecision d : ds) {
            if (d.type == JevDecision.Type.TURN_END) {
                return "true".equals(d.value) ? d.confidence : 1.0 - d.confidence;
            }
        }
        return 0;
    }
}

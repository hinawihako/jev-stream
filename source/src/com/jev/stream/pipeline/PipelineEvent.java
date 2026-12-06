package com.jev.stream.pipeline;

import com.jev.stream.model.AsrPartial;
import com.jev.stream.model.GateResult;
import com.jev.stream.model.JevDecision;
import com.jev.stream.model.MtCandidate;
import com.jev.stream.mt.TranslationConstraints;
import com.jev.stream.output.ReviewQueue;
import com.jev.stream.verify.InputGate;

/** 管线事件。v2 新增 VERIFY（检验层）与 CONTEXT（上下文层）两类。 */
public class PipelineEvent {

    public enum Kind {
        ASR,
        DECISION,
        EXPIRED,
        CONSTRAINTS,
        CANDIDATE,
        GATE,
        SUBTITLE,
        BUFFER,
        REVIEW,
        STAGE,
        SPOKEN,
        TTS_MISSING,
        METRICS,
        INFO,
        VERIFY,
        CONTEXT
    }

    public final Kind kind;
    public Object payload;
    public double score;
    public long seq;
    public String tag = "";
    public String text = "";
    public String text2 = "";
    public String action = "";
    public boolean pending = false;
    public long ts = System.currentTimeMillis();

    public PipelineEvent(Kind kind) {
        this.kind = kind;
    }

    public static PipelineEvent info(String s) {
        PipelineEvent e = new PipelineEvent(Kind.INFO);
        e.text = s;
        return e;
    }

    public static PipelineEvent asr(AsrPartial p) {
        PipelineEvent e = new PipelineEvent(Kind.ASR);
        e.payload = p;
        e.seq = p.seq;
        e.text = p.text;
        e.text2 = p.fullText;
        return e;
    }

    public static PipelineEvent decision(JevDecision d) {
        PipelineEvent e = new PipelineEvent(Kind.DECISION);
        e.payload = d;
        e.seq = d.seq;
        e.tag = String.valueOf(d.type);
        e.text = d.value;
        e.text2 = d.detail;
        e.score = d.confidence;
        return e;
    }

    public static PipelineEvent expired(JevDecision d) {
        PipelineEvent e = new PipelineEvent(Kind.EXPIRED);
        e.payload = d;
        e.seq = d.seq;
        e.tag = String.valueOf(d.type);
        e.text = d.value;
        return e;
    }

    public static PipelineEvent candidate(MtCandidate c) {
        PipelineEvent e = new PipelineEvent(Kind.CANDIDATE);
        e.payload = c;
        e.seq = c.seq;
        e.text = c.text;
        e.tag = c.variant;
        e.score = c.quality();
        return e;
    }

    public static PipelineEvent constraints(long seq, TranslationConstraints c) {
        PipelineEvent e = new PipelineEvent(Kind.CONSTRAINTS);
        e.payload = c;
        e.seq = seq;
        e.text = c.sourceLang + "\u2192" + c.targetLang;
        e.text2 = c.termPolicy;
        return e;
    }

    public static PipelineEvent gate(GateResult g) {
        PipelineEvent e = new PipelineEvent(Kind.GATE);
        e.payload = g;
        e.seq = g.seq;
        e.action = String.valueOf(g.action);
        e.text = g.reason;
        e.score = g.score;
        return e;
    }

    public static PipelineEvent subtitle(long seq, String text, String source, GateResult g, boolean pending) {
        PipelineEvent e = new PipelineEvent(Kind.SUBTITLE);
        e.seq = seq;
        e.text = text;
        e.text2 = source;
        e.payload = g;
        e.pending = pending;
        if (g != null) {
            e.score = g.score;
        }
        return e;
    }

    public static PipelineEvent buffer(long seq, String text) {
        PipelineEvent e = new PipelineEvent(Kind.BUFFER);
        e.seq = seq;
        e.text = text;
        return e;
    }

    public static PipelineEvent spoken(long seq, String text) {
        PipelineEvent e = new PipelineEvent(Kind.SPOKEN);
        e.seq = seq;
        e.text = text;
        return e;
    }

    public static PipelineEvent review(ReviewQueue.Item item) {
        PipelineEvent e = new PipelineEvent(Kind.REVIEW);
        e.payload = item;
        if (item != null) {
            e.seq = item.seq;
            e.text = item.candidate;
            e.text2 = item.source;
        }
        return e;
    }

    public static PipelineEvent stage(String stage, String detail, long ms) {
        PipelineEvent e = new PipelineEvent(Kind.STAGE);
        e.tag = stage;
        e.text = detail;
        e.score = ms;
        return e;
    }

    public static PipelineEvent ttsMissing(String lang) {
        PipelineEvent e = new PipelineEvent(Kind.TTS_MISSING);
        e.text = lang;
        return e;
    }

    /** 检验层判定。 */
    public static PipelineEvent verify(InputGate.Verdict v) {
        PipelineEvent e = new PipelineEvent(Kind.VERIFY);
        e.payload = v;
        e.tag = v.rule;
        e.action = String.valueOf(v.action);
        e.text = v.reason;
        e.text2 = v.submitText;
        e.score = v.quality;
        return e;
    }

    /** 上下文层状态变化。 */
    public static PipelineEvent context(String summary, String detail) {
        PipelineEvent e = new PipelineEvent(Kind.CONTEXT);
        e.text = summary;
        e.text2 = detail;
        return e;
    }
}

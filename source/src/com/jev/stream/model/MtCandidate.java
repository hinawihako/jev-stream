package com.jev.stream.model;

/* JADX INFO: loaded from: classes.dex */
public class MtCandidate {
    public double confidence;
    public long emittedAtMs;
    public long latencyMs;
    public final long seq;
    public String text;
    public String backTranslation = "";
    public double backScore = 0.0d;
    public double termScore = 1.0d;
    public boolean prefixConsistent = true;
    public String variant = "greedy";
    public boolean flushed = false;

    public MtCandidate(long j, String str, double d, long j2, long j3) {
        this.seq = j;
        this.text = str == null ? "" : str;
        this.confidence = d;
        this.emittedAtMs = j2;
        this.latencyMs = j3;
    }

    public double quality() {
        return JevDecision.clamp((this.confidence * 0.55d) + (this.backScore * 0.25d) + (this.termScore * 0.12d) + (this.prefixConsistent ? 0.08d : 0.0d));
    }

    public String toString() {
        return "mt_candidate(seq=" + this.seq + ", q=" + String.format("%.2f", Double.valueOf(quality())) + ", " + this.text + ")";
    }
}

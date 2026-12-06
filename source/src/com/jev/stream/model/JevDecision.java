package com.jev.stream.model;

/* JADX INFO: loaded from: classes.dex */
public class JevDecision {
    public double confidence;
    public final long createdAtMs;
    public final String detail;
    public final double rawConfidence;
    public final long seq;
    public final long ttlMs;
    public final Type type;
    public final String value;

    public enum Type {
        LANG_SWITCH,
        TURN_END,
        AMBIGUITY,
        RISK,
        CONSISTENCY
    }

    public JevDecision(long j, Type type, String str, double d, long j2, long j3, String str2) {
        this.seq = j;
        this.type = type;
        this.value = str;
        double dClamp = clamp(d);
        this.rawConfidence = dClamp;
        this.confidence = dClamp;
        this.ttlMs = j2;
        this.createdAtMs = j3;
        this.detail = str2;
    }

    public boolean isExpired(long j) {
        return j - this.createdAtMs > this.ttlMs;
    }

    public double freshness(long j) {
        return Math.max(0.0d, Math.min(1.0d, 1.0d - ((j - this.createdAtMs) / Math.max(1L, this.ttlMs))));
    }

    public static double clamp(double d) {
        if (Double.isNaN(d)) {
            return 0.0d;
        }
        return Math.max(0.001d, Math.min(0.999d, d));
    }

    public String toString() {
        return "jev(" + String.valueOf(this.type) + "=" + this.value + ", conf=" + String.format("%.2f", Double.valueOf(this.confidence)) + ", ttl=" + this.ttlMs + "ms)";
    }
}

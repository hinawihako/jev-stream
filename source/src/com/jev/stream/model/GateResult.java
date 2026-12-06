package com.jev.stream.model;

/* JADX INFO: loaded from: classes.dex */
public class GateResult {
    public final Action action;
    public final long decidedAtMs;
    public final boolean decisionExpired;
    public final double jevConf;
    public final double mtConf;
    public final String reason;
    public final double risk;
    public final double score;
    public final long seq;

    public enum Action {
        PASS,
        WAIT,
        BLOCK
    }

    public GateResult(long j, Action action, double d, double d2, double d3, double d4, String str, boolean z, long j2) {
        this.seq = j;
        this.action = action;
        this.score = d;
        this.jevConf = d2;
        this.mtConf = d3;
        this.risk = d4;
        this.reason = str;
        this.decisionExpired = z;
        this.decidedAtMs = j2;
    }

    public String toString() {
        return "gate(" + String.valueOf(this.action) + " score=" + String.format("%.2f", Double.valueOf(this.score)) + " " + this.reason + ")";
    }
}

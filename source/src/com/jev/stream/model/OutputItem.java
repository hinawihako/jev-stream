package com.jev.stream.model;

/* JADX INFO: loaded from: classes.dex */
public class OutputItem {
    public final long endToEndMs;
    public final GateResult gate;
    public final Kind kind;
    public final boolean lowConfidencePass;
    public final long seq;
    public final String sourceText;
    public final String text;
    public final long tsMs;

    public enum Kind {
        AUDIO,
        SUBTITLE,
        BUFFER,
        REVIEW
    }

    public OutputItem(long j, Kind kind, String str, String str2, GateResult gateResult, long j2, long j3, boolean z) {
        this.seq = j;
        this.kind = kind;
        this.text = str;
        this.sourceText = str2;
        this.gate = gateResult;
        this.tsMs = j2;
        this.endToEndMs = j3;
        this.lowConfidencePass = z;
    }
}

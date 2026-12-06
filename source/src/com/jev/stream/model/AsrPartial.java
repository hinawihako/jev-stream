package com.jev.stream.model;

/**
 * 一个 ASR 片段。
 *
 * 新增字段：
 *  - vadSilence：silenceMs 是否来自声学 VAD。2.1 的 silenceMs 是两次识别回调的时间差，
 *    话轮判断却完全信任它；现在把来源标出来，JEV 对 proxy 来源打折。
 *  - captureTsMs：这段语音进入采集缓冲的时刻，用于计算真正的端到端延迟
 *    （2.1 的"首音延迟"只统计 gate 决策时刻 - ASR 回调时刻，不含端点检测和 TTS 起播）。
 *  - inputQuality：前端检验层给出的输入质量分。
 */
public class AsrPartial {
    public final long seq;
    public final String text;
    public final String fullText;
    public final String langHint;
    public final long tsMs;
    public final int silenceMs;
    public final boolean finalChunk;

    public final boolean vadSilence;
    public final long captureTsMs;
    public final double inputQuality;

    public AsrPartial(long seq, String text, String fullText, String langHint, long tsMs,
                      int silenceMs, boolean finalChunk) {
        this(seq, text, fullText, langHint, tsMs, silenceMs, finalChunk, false, tsMs, 1.0);
    }

    public AsrPartial(long seq, String text, String fullText, String langHint, long tsMs,
                      int silenceMs, boolean finalChunk, boolean vadSilence, long captureTsMs,
                      double inputQuality) {
        this.seq = seq;
        String t = text == null ? "" : text;
        this.text = t;
        this.fullText = fullText == null ? t : fullText;
        this.langHint = langHint == null ? "unknown" : langHint;
        this.tsMs = tsMs;
        this.silenceMs = silenceMs;
        this.finalChunk = finalChunk;
        this.vadSilence = vadSilence;
        this.captureTsMs = captureTsMs <= 0 ? tsMs : captureTsMs;
        this.inputQuality = inputQuality;
    }

    @Override
    public String toString() {
        return "asr_partial(seq=" + seq + ", lang=" + langHint + ", " + text + ")";
    }
}

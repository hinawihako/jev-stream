package com.jev.stream.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.View;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/* JADX INFO: loaded from: classes.dex */
public class PipelineView extends View {
    private static final int N_INPUT = 0;
    private static final int N_JEV = 1;
    private static final int N_MT = 2;
    private static final int N_ORCH = 3;
    private static final int N_OUT = 4;
    private final RectF[] boxes;
    private String engineInfo;
    private String gate;
    private double gateScore;
    private String modelInfo;
    private final Paint p;
    private final List<Particle> particles;
    private final long[] pulseAt;
    private final RectF r;
    private boolean running;
    private long seq;
    private final String[] sub;
    private final String[] title;

    private static class Particle {
        int color;
        int from;
        long start;
        int to;

        private Particle() {
        }
    }

    public PipelineView(Context context) {
        super(context);
        this.p = new Paint(N_JEV);
        this.r = new RectF();
        this.title = new String[]{"输入层", "JEV 决策轨道", "翻译轨道", "协调 · 门控", "输出层"};
        this.sub = new String[]{"", "", "", "", ""};
        this.pulseAt = new long[5];
        this.boxes = new RectF[5];
        this.particles = new ArrayList();
        this.gate = "";
        this.gateScore = 0.0d;
        this.seq = 0L;
        this.running = false;
        this.modelInfo = "";
        this.engineInfo = "";
        init();
    }

    public PipelineView(Context context, AttributeSet attributeSet) {
        super(context, attributeSet);
        this.p = new Paint(N_JEV);
        this.r = new RectF();
        this.title = new String[]{"输入层", "JEV 决策轨道", "翻译轨道", "协调 · 门控", "输出层"};
        this.sub = new String[]{"", "", "", "", ""};
        this.pulseAt = new long[5];
        this.boxes = new RectF[5];
        this.particles = new ArrayList();
        this.gate = "";
        this.gateScore = 0.0d;
        this.seq = 0L;
        this.running = false;
        this.modelInfo = "";
        this.engineInfo = "";
        init();
    }

    private void init() {
        for (int i = N_INPUT; i < 5; i += N_JEV) {
            this.boxes[i] = new RectF();
            this.sub[i] = "等待数据";
        }
        String[] strArr = this.sub;
        strArr[N_INPUT] = "VAD / 分片 / 流式 ASR";
        strArr[N_JEV] = "语言 · 话轮 · 歧义 · 风险";
        strArr[N_MT] = "记忆检索 / 短语解码";
        strArr[N_ORCH] = "融合约束 → PASS|WAIT|BLOCK";
        strArr[N_OUT] = "流式 TTS / 字幕 / 复核";
    }

    public void setEngineInfo(String str, String str2) {
        if (str == null) {
            str = "";
        }
        this.engineInfo = str;
        if (str2 == null) {
            str2 = "";
        }
        this.modelInfo = str2;
        postInvalidateOnAnimation();
    }

    private void fire(int i, String str, int i2, int i3) {
        this.sub[i] = str;
        this.pulseAt[i] = SystemClock.uptimeMillis();
        Particle particle = new Particle();
        particle.from = i2;
        particle.to = i;
        particle.start = SystemClock.uptimeMillis();
        particle.color = i3;
        this.particles.add(particle);
        if (this.particles.size() > 24) {
            this.particles.remove(N_INPUT);
        }
        postInvalidateOnAnimation();
    }

    /* JADX WARN: Failed to restore switch over string. Please report as a decompilation issue */
    public void onStage(String str, String str2) {
        if (str == null) {
        }
        str.hashCode();
        byte b = -1;
        switch (str.hashCode()) {
            case 2471:
                if (str.equals("MT")) {
                    b = N_INPUT;
                }
                break;
            case 73339:
                if (str.equals("JEV")) {
                    b = N_JEV;
                }
                break;
            case 78638:
                if (str.equals("OUT")) {
                    b = N_MT;
                }
                break;
            case 2180299:
                if (str.equals("GATE")) {
                    b = N_ORCH;
                }
                break;
            case 69820330:
                if (str.equals("INPUT")) {
                    b = N_OUT;
                }
                break;
        }
        switch (b) {
            case N_INPUT /* 0 */:
                fire(N_MT, str2, N_INPUT, Theme.PURPLE);
                break;
            case N_JEV /* 1 */:
                fire(N_JEV, str2, N_INPUT, Theme.BLUE);
                break;
            case N_MT /* 2 */:
                fire(N_OUT, str2, N_ORCH, Theme.GREEN);
                break;
            case N_ORCH /* 3 */:
                fire(N_ORCH, str2, N_JEV, Theme.AMBER);
                break;
            case N_OUT /* 4 */:
                fire(N_INPUT, str2, N_INPUT, Theme.GREEN);
                break;
            default:
                fire(N_MT, str2, N_INPUT, Theme.PURPLE);
                break;
        }
    }

    public void setGate(String str, double d) {
        this.gate = str == null ? "" : str;
        this.gateScore = d;
        this.pulseAt[N_ORCH] = SystemClock.uptimeMillis();
        if ("PASS".equals(str)) {
            this.sub[N_OUT] = "直接播出 + 字幕";
            fire(N_OUT, "直接播出 + 字幕", N_ORCH, Theme.GREEN);
        } else if ("WAIT".equals(str)) {
            this.sub[N_OUT] = "缓冲，等待上下文";
        } else if ("BLOCK".equals(str)) {
            this.sub[N_OUT] = "进复核队列，不发声";
            fire(N_OUT, "进复核队列", N_ORCH, Theme.RED);
        }
        postInvalidateOnAnimation();
    }

    public void setSeq(long j) {
        this.seq = j;
        postInvalidateOnAnimation();
    }

    public void setRunning(boolean z) {
        this.running = z;
        postInvalidateOnAnimation();
    }

    @Override // android.view.View
    protected void onDraw(Canvas canvas) {
        String str;
        super.onDraw(canvas);
        float width = getWidth();
        float height = getHeight();
        if (width <= 0.0f || height <= 0.0f) {
            return;
        }
        long jUptimeMillis = SystemClock.uptimeMillis();
        float fDp = Theme.dp(getContext(), 12.0f);
        float fDp2 = Theme.dp(getContext(), 9.0f);
        float f = fDp * 2.0f;
        float f2 = (height - f) - (3.0f * fDp2);
        float f3 = f2 * 0.16f;
        float f4 = f2 * 0.4f;
        float f5 = f2 * 0.2f;
        float f6 = width - fDp;
        this.boxes[N_INPUT].set(fDp, fDp, f6, fDp + f3);
        drawNode(canvas, N_INPUT, Theme.GREEN, jUptimeMillis, "VAD · 分片 · 流式 ASR");
        float f7 = this.boxes[N_INPUT].bottom;
        float f8 = f7 + fDp2;
        float f9 = ((width - f) - fDp2) / 2.0f;
        float f10 = fDp + f9;
        float f11 = f4 + f8;
        this.boxes[N_JEV].set(fDp, f8, f10, f11);
        this.boxes[N_MT].set(f10 + fDp2, f8, f6, f11);
        this.p.setStyle(Paint.Style.STROKE);
        this.p.setStrokeWidth(Theme.dp(getContext(), 1.2f));
        this.p.setColor(Theme.STROKE);
        float f12 = width / 2.0f;
        float f13 = f9 / 2.0f;
        canvas.drawLine(f12, f7, this.boxes[N_JEV].left + f13, this.boxes[N_JEV].top, this.p);
        canvas.drawLine(f12, f7, this.boxes[N_MT].left + f13, this.boxes[N_MT].top, this.p);
        drawNode(canvas, N_JEV, Theme.BLUE, jUptimeMillis, "语言 · 话轮 · 歧义 · 风险");
        drawNode(canvas, N_MT, Theme.PURPLE, jUptimeMillis, "记忆检索 / 短语解码");
        float f14 = this.boxes[N_JEV].bottom + fDp2;
        this.boxes[N_ORCH].set(fDp, f14, f6, f5 + f14);
        canvas.drawLine(this.boxes[N_JEV].left + f13, this.boxes[N_JEV].bottom, f12, this.boxes[N_ORCH].top, this.p);
        canvas.drawLine(this.boxes[N_MT].left + f13, this.boxes[N_MT].bottom, f12, this.boxes[N_ORCH].top, this.p);
        drawNode(canvas, N_ORCH, Theme.AMBER, jUptimeMillis, "决策融合 → 三态门控");
        drawGate(canvas, this.boxes[N_ORCH]);
        float f15 = this.boxes[N_ORCH].bottom + fDp2;
        this.boxes[N_OUT].set(fDp, f15, f6, f3 + f15);
        canvas.drawLine(f12, this.boxes[N_ORCH].bottom, f12, this.boxes[N_OUT].top, this.p);
        drawNode(canvas, N_OUT, Theme.GREEN, jUptimeMillis, "流式 TTS / 字幕 / 复核");
        this.p.setStyle(Paint.Style.FILL);
        Iterator<Particle> it = this.particles.iterator();
        while (it.hasNext()) {
            Particle next = it.next();
            float f16 = (jUptimeMillis - next.start) / 420.0f;
            if (f16 >= 1.0f) {
                it.remove();
            } else {
                RectF rectF = this.boxes[next.from];
                RectF rectF2 = this.boxes[next.to];
                float fCenterX = rectF.centerX();
                float fCenterY = rectF.bottom;
                float fCenterX2 = rectF2.centerX();
                float f17 = rectF2.top;
                if (next.from == next.to) {
                    float fDp3 = rectF.left + Theme.dp(getContext(), 8.0f);
                    fCenterX2 = rectF.right - Theme.dp(getContext(), 8.0f);
                    fCenterY = rectF.centerY();
                    fCenterX = fDp3;
                    f17 = fCenterY;
                }
                float f18 = fCenterX + ((fCenterX2 - fCenterX) * f16);
                float f19 = fCenterY + ((f17 - fCenterY) * f16);
                float f20 = 1.0f - f16;
                int i = (int) (255.0f * f20 * f20);
                this.p.setColor(next.color);
                this.p.setAlpha(i);
                canvas.drawCircle(f18, f19, Theme.dp(getContext(), 3.2f), this.p);
                this.p.setAlpha(i / N_ORCH);
                canvas.drawCircle(f18, f19, Theme.dp(getContext(), 7.0f), this.p);
                this.p.setAlpha(255);
            }
        }
        this.p.setColor(Theme.FAINT);
        this.p.setTextSize(Theme.sp(getContext(), 8.5f));
        this.p.setTextAlign(Paint.Align.RIGHT);
        this.p.setTypeface(Typeface.create("sans-serif", N_INPUT));
        String str2 = this.engineInfo;
        if (this.modelInfo.isEmpty()) {
            str = "";
        } else {
            str = " · " + this.modelInfo;
        }
        canvas.drawText(str2 + str, f6 - Theme.dp(getContext(), 4.0f), fDp + Theme.dp(getContext(), 10.0f), this.p);
        this.p.setTextAlign(Paint.Align.LEFT);
        if (anyAnimating(jUptimeMillis)) {
            postInvalidateOnAnimation();
        }
    }

    private boolean anyAnimating(long j) {
        if (!this.particles.isEmpty()) {
            return true;
        }
        long[] jArr = this.pulseAt;
        int length = jArr.length;
        for (int i = N_INPUT; i < length; i += N_JEV) {
            long j2 = jArr[i];
            if (j2 > 0 && j - j2 < 700) {
                return true;
            }
        }
        return false;
    }

    private void drawNode(Canvas canvas, int i, int i2, long j, String str) {
        int i3 = i2;
        RectF rectF = this.boxes[i];
        long j2 = this.pulseAt[i];
        long j3 = j2 == 0 ? 9999L : j - j2;
        float f = j3 < 650 ? 1.0f - (j3 / 650.0f) : N_INPUT;
        this.p.setStyle(Paint.Style.FILL);
        this.p.setColor(Theme.blend(Theme.SURFACE, i3, 0.16f * f));
        canvas.drawRoundRect(rectF, Theme.dp(getContext(), 12.0f), Theme.dp(getContext(), 12.0f), this.p);
        this.p.setColor(i3);
        this.p.setAlpha((int) ((145.0f * f) + 110.0f));
        canvas.drawRoundRect(new RectF(rectF.left + Theme.dp(getContext(), 1.0f), rectF.top + Theme.dp(getContext(), 8.0f), rectF.left + Theme.dp(getContext(), 4.0f), rectF.bottom - Theme.dp(getContext(), 8.0f)), Theme.dp(getContext(), 2.0f), Theme.dp(getContext(), 2.0f), this.p);
        this.p.setAlpha(255);
        this.p.setStyle(Paint.Style.STROKE);
        this.p.setStrokeWidth(Theme.dp(getContext(), f > 0.0f ? 1.6f : 1.0f));
        Paint paint = this.p;
        int iBlend = Theme.STROKE;
        if (f > 0.0f) {
            iBlend = Theme.blend(Theme.STROKE, i3, f);
        }
        paint.setColor(iBlend);
        canvas.drawRoundRect(rectF, Theme.dp(getContext(), 12.0f), Theme.dp(getContext(), 12.0f), this.p);
        this.p.setStyle(Paint.Style.FILL);
        float fDp = rectF.left + Theme.dp(getContext(), 12.0f);
        float fDp2 = rectF.top + Theme.dp(getContext(), 17.0f);
        this.p.setColor(Theme.TEXT);
        this.p.setTypeface(Typeface.create("sans-serif-medium", N_INPUT));
        this.p.setTextSize(Theme.sp(getContext(), 11.0f));
        canvas.drawText(this.title[i], fDp, fDp2, this.p);
        this.p.setColor(f > 0.0f ? i3 : Theme.FAINT);
        canvas.drawCircle(rectF.right - Theme.dp(getContext(), 12.0f), fDp2 - Theme.dp(getContext(), 4.0f), Theme.dp(getContext(), f > 0.0f ? 3.0f : 2.0f), this.p);
        String str2 = this.sub[i];
        if (str2 == null || str2.isEmpty()) {
            str2 = str;
        }
        this.p.setTypeface(Typeface.create("sans-serif", N_INPUT));
        this.p.setTextSize(Theme.sp(getContext(), 8.8f));
        Paint paint2 = this.p;
        if (f <= 0.0f) {
            i3 = Theme.DIM;
        }
        paint2.setColor(i3);
        this.p.setTextAlign(Paint.Align.LEFT);
        canvas.drawText(Theme.trim(str2, 30), fDp, fDp2 + Theme.dp(getContext(), 14.0f), this.p);
    }

    private void drawGate(Canvas canvas, RectF rectF) {
        String str = this.gate;
        if (str == null || str.isEmpty()) {
            return;
        }
        int iActionColor = Theme.actionColor(this.gate);
        float fDp = rectF.right - Theme.dp(getContext(), 30.0f);
        float fCenterY = rectF.centerY();
        this.p.setColor(iActionColor);
        this.p.setAlpha(55);
        canvas.drawCircle(fDp, fCenterY, Theme.dp(getContext(), 12.0f), this.p);
        this.p.setAlpha(255);
        this.p.setStyle(Paint.Style.STROKE);
        this.p.setStrokeWidth(Theme.dp(getContext(), 1.6f));
        canvas.drawCircle(fDp, fCenterY, Theme.dp(getContext(), 12.0f), this.p);
        this.p.setStyle(Paint.Style.FILL);
        canvas.drawCircle(fDp, fCenterY, Theme.dp(getContext(), 5.0f), this.p);
        this.p.setTextAlign(Paint.Align.RIGHT);
        this.p.setTextSize(Theme.sp(getContext(), 10.0f));
        this.p.setTypeface(Typeface.create("sans-serif-medium", N_INPUT));
        canvas.drawText(this.gate, fDp - Theme.dp(getContext(), 17.0f), fCenterY - Theme.dp(getContext(), 1.0f), this.p);
        this.p.setTextSize(Theme.sp(getContext(), 8.0f));
        this.p.setColor(Theme.DIM);
        this.p.setTypeface(Typeface.create("sans-serif", N_INPUT));
        canvas.drawText(Theme.f2(this.gateScore), fDp - Theme.dp(getContext(), 17.0f), fCenterY + Theme.dp(getContext(), 10.0f), this.p);
        this.p.setTextAlign(Paint.Align.LEFT);
    }

    public void tick() {
        postInvalidateOnAnimation();
    }
}

package com.jev.stream.metrics;

import com.jev.stream.model.GateResult;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 指标 v2。
 *
 * 2.1 的"首音延迟"记的是 gate 决策时刻 - ASR 回调时刻，既不含端点检测等待的
 * 1.6 秒，也不含 TTS 起播，界面上看到几百毫秒会误判已经够快。
 *
 * 这里把延迟拆成四段并新增真正的端到端：
 *   capture → ASR 文本 (asrMs)
 *   ASR → MT 候选 (mtMs)
 *   MT → 门控放行 (gateMs)
 *   capture → TTS 首帧 (e2eMs)
 * 同时新增采集/识别稳定性指标：丢样、识别重启间隙、输入闸门拦截。
 */
public class Metrics {

    private static final int CAP = 200;

    private final List<Long> firstAudioLatency = new ArrayList<Long>(); // 兼容 2.1 口径
    private final List<Long> e2eLatency = new ArrayList<Long>();
    private final List<Long> asrLatency = new ArrayList<Long>();
    private final List<Long> mtLatencyMs = new ArrayList<Long>();
    private final List<Long> ttsStartLatency = new ArrayList<Long>();
    private final List<Long> jevLatencyUs = new ArrayList<Long>();
    private final List<Double> lowConf = new ArrayList<Double>();

    private final AtomicInteger pass = new AtomicInteger();
    private final AtomicInteger wait = new AtomicInteger();
    private final AtomicInteger block = new AtomicInteger();
    private final AtomicInteger takeover = new AtomicInteger();
    private final AtomicInteger reviewTotal = new AtomicInteger();
    private final AtomicInteger terminated = new AtomicInteger();
    private final AtomicInteger expired = new AtomicInteger();
    private final AtomicInteger backChecked = new AtomicInteger();
    private final AtomicInteger backOk = new AtomicInteger();
    private final AtomicLong chunks = new AtomicLong();

    private final AtomicLong audioLostSamples = new AtomicLong();
    private final AtomicLong asrRestarts = new AtomicLong();
    private final AtomicLong asrRestartGapMs = new AtomicLong();
    private final AtomicInteger inputRejected = new AtomicInteger();
    private final AtomicInteger inputHeld = new AtomicInteger();
    private final AtomicInteger inputAccepted = new AtomicInteger();
    private final AtomicInteger rewrites = new AtomicInteger();
    private final AtomicInteger ttsDropped = new AtomicInteger();
    private final AtomicInteger outOfOrder = new AtomicInteger();

    // ---------------- 记录 ----------------

    public synchronized void recordGate(GateResult g, long asrTsMs) {
        chunks.incrementAndGet();
        if (g.action == GateResult.Action.PASS) {
            pass.incrementAndGet();
        } else if (g.action == GateResult.Action.WAIT) {
            wait.incrementAndGet();
        } else {
            block.incrementAndGet();
        }
        if (asrTsMs > 0) {
            // 2.2 之前 GatePolicy 用 wallMs（epoch）写 decidedAtMs，而 ASR 时间戳是
            // 单调毫秒，两者相减会出现 ~1.79e12 的"延迟"。这里同时修掉口径并加防御，
            // 只接受 0..60s 的合理值。
            long d = g.decidedAtMs - asrTsMs;
            if (d >= 0L && d <= 60000L) {
                push(firstAudioLatency, d);
            }
        }
        if (g.score < 0.6) {
            pushD(lowConf, g.score);
        }
        if (g.decisionExpired) {
            expired.incrementAndGet();
        }
    }

    public synchronized void recordJev(long us) {
        push(jevLatencyUs, us);
    }

    public synchronized void recordMt(long ms) {
        push(mtLatencyMs, ms);
    }

    /** capture → ASR 文本。 */
    public synchronized void recordAsr(long ms) {
        push(asrLatency, ms);
    }

    /** 门控放行 → TTS 首帧。 */
    public synchronized void recordTtsStart(long ms) {
        push(ttsStartLatency, ms);
    }

    /** capture → TTS 首帧，真正的端到端。 */
    public synchronized void recordEndToEnd(long ms) {
        push(e2eLatency, ms);
    }

    public void recordBackTranslation(boolean ok) {
        backChecked.incrementAndGet();
        if (ok) {
            backOk.incrementAndGet();
        }
    }

    public void recordReview() {
        reviewTotal.incrementAndGet();
    }

    public void recordTakeover() {
        takeover.incrementAndGet();
    }

    public void recordTermination() {
        terminated.incrementAndGet();
    }

    public void recordAudioLost(long samples) {
        if (samples > 0) {
            audioLostSamples.addAndGet(samples);
        }
    }

    public void recordAsrRestart(long gapMs) {
        asrRestarts.incrementAndGet();
        if (gapMs > 0) {
            asrRestartGapMs.addAndGet(gapMs);
        }
    }

    public void recordInput(boolean accepted, boolean held, boolean rewrite) {
        if (accepted) {
            inputAccepted.incrementAndGet();
        } else if (held) {
            inputHeld.incrementAndGet();
        } else {
            inputRejected.incrementAndGet();
        }
        if (rewrite) {
            rewrites.incrementAndGet();
        }
    }

    public void recordTtsDropped() {
        ttsDropped.incrementAndGet();
    }

    public void recordOutOfOrder() {
        outOfOrder.incrementAndGet();
    }

    // ---------------- 读取 ----------------

    public long chunks() {
        return chunks.get();
    }

    public int passCount() {
        return pass.get();
    }

    public int waitCount() {
        return wait.get();
    }

    public int blockCount() {
        return block.get();
    }

    public double gatePassRate() {
        long c = chunks.get();
        return c == 0 ? 0 : (double) pass.get() / c;
    }

    public double gateBlockRate() {
        long c = chunks.get();
        return c == 0 ? 0 : (double) block.get() / c;
    }

    public double takeoverRate() {
        int r = reviewTotal.get();
        return r == 0 ? 0 : (double) takeover.get() / r;
    }

    public double expiredRate() {
        long c = chunks.get();
        return c == 0 ? 0 : (double) expired.get() / c;
    }

    public double backTranslationAgreement() {
        int c = backChecked.get();
        return c == 0 ? 0 : (double) backOk.get() / c;
    }

    public int lowConfCount() {
        return lowConf.size();
    }

    public synchronized double lowConfMean() {
        if (lowConf.isEmpty()) {
            return 0;
        }
        double s = 0;
        for (Double d : lowConf) {
            s += d;
        }
        return s / lowConf.size();
    }

    public synchronized long p50FirstAudio() {
        return pct(firstAudioLatency, 0.5);
    }

    public synchronized long p95FirstAudio() {
        return pct(firstAudioLatency, 0.95);
    }

    public synchronized long p50EndToEnd() {
        return pct(e2eLatency, 0.5);
    }

    public synchronized long p95EndToEnd() {
        return pct(e2eLatency, 0.95);
    }

    public synchronized long p50Asr() {
        return pct(asrLatency, 0.5);
    }

    public synchronized long p50TtsStart() {
        return pct(ttsStartLatency, 0.5);
    }

    public synchronized long p50JevUs() {
        return pct(jevLatencyUs, 0.5);
    }

    public synchronized long p95JevUs() {
        return pct(jevLatencyUs, 0.95);
    }

    public synchronized long p95Mt() {
        return pct(mtLatencyMs, 0.95);
    }

    public synchronized long p50Mt() {
        return pct(mtLatencyMs, 0.5);
    }

    public int reviewTotal() {
        return reviewTotal.get();
    }

    public int takeoverCount() {
        return takeover.get();
    }

    public int terminatedCount() {
        return terminated.get();
    }

    public long audioLostSamples() {
        return audioLostSamples.get();
    }

    public long asrRestarts() {
        return asrRestarts.get();
    }

    public long avgAsrRestartGapMs() {
        long n = asrRestarts.get();
        return n == 0 ? 0 : asrRestartGapMs.get() / n;
    }

    public int inputAccepted() {
        return inputAccepted.get();
    }

    public int inputHeld() {
        return inputHeld.get();
    }

    public int inputRejected() {
        return inputRejected.get();
    }

    public int rewriteCount() {
        return rewrites.get();
    }

    public int ttsDroppedCount() {
        return ttsDropped.get();
    }

    public int outOfOrderCount() {
        return outOfOrder.get();
    }

    public double inputAcceptRate() {
        int t = inputAccepted.get() + inputHeld.get() + inputRejected.get();
        return t == 0 ? 0 : (double) inputAccepted.get() / t;
    }

    public synchronized void reset() {
        firstAudioLatency.clear();
        e2eLatency.clear();
        asrLatency.clear();
        mtLatencyMs.clear();
        ttsStartLatency.clear();
        jevLatencyUs.clear();
        lowConf.clear();
        pass.set(0);
        wait.set(0);
        block.set(0);
        takeover.set(0);
        reviewTotal.set(0);
        terminated.set(0);
        expired.set(0);
        backChecked.set(0);
        backOk.set(0);
        chunks.set(0);
        audioLostSamples.set(0);
        asrRestarts.set(0);
        asrRestartGapMs.set(0);
        inputRejected.set(0);
        inputHeld.set(0);
        inputAccepted.set(0);
        rewrites.set(0);
        ttsDropped.set(0);
        outOfOrder.set(0);
    }

    private static void push(List<Long> l, long v) {
        l.add(v);
        if (l.size() > CAP) {
            l.remove(0);
        }
    }

    private static void pushD(List<Double> l, double v) {
        l.add(v);
        if (l.size() > CAP) {
            l.remove(0);
        }
    }

    private static long pct(List<Long> src, double p) {
        if (src.isEmpty()) {
            return 0;
        }
        List<Long> c = new ArrayList<Long>(src);
        Collections.sort(c);
        int i = (int) Math.round((c.size() - 1) * p);
        return c.get(Math.max(0, Math.min(c.size() - 1, i)));
    }
}

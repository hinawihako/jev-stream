package com.jev.stream.output;

/**
 * TTS 背压策略（纯逻辑，可单测）。
 *
 * 2.1 用 QUEUE_ADD 无限排队，说话人比合成快时译音只会越听越滞后，
 * 而且没有任何丢弃或限速策略。这里按"队列深度 + 条目年龄"决定：
 *   SPEAK  正常播
 *   FLUSH  清掉正在播的，立刻播新内容（积压已超上限）
 *   DROP   直接丢弃（内容太旧，播出来只会更乱）
 */
public final class TtsBackpressure {

    public enum Decision {
        SPEAK, FLUSH, DROP
    }

    private final int queueMax;
    private final long maxAgeMs;
    private int pending = 0;
    private long dropped = 0;
    private long flushes = 0;

    public TtsBackpressure(int queueMax, long maxAgeMs) {
        this.queueMax = Math.max(1, queueMax);
        this.maxAgeMs = Math.max(500L, maxAgeMs);
    }

    public synchronized Decision decide(long createdAtMs, long nowMs) {
        long age = nowMs - createdAtMs;
        if (age > maxAgeMs) {
            dropped++;
            return Decision.DROP;
        }
        if (pending >= queueMax) {
            flushes++;
            pending = 1;
            return Decision.FLUSH;
        }
        pending++;
        return Decision.SPEAK;
    }

    public synchronized void onSpoken() {
        if (pending > 0) {
            pending--;
        }
    }

    public synchronized void onStopped() {
        pending = 0;
    }

    public synchronized int pending() {
        return pending;
    }

    public synchronized long droppedCount() {
        return dropped;
    }

    public synchronized long flushCount() {
        return flushes;
    }

    public synchronized void reset() {
        pending = 0;
        dropped = 0;
        flushes = 0;
    }
}

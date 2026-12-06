package com.jev.stream.orchestrator;

import java.util.Map;
import java.util.TreeMap;

/**
 * 输出顺序闸门。
 *
 * 2.1 的 HTTP 引擎是 3 线程池，handleCandidate/judge/emit 全程没有任何 seq 单调性约束，
 * 三条请求返回快慢不同时，seq N+1 会先于 N 播出，字幕和语音顺序一起错乱。
 *
 * 这里按 seq 严格递增放行：连续就立即放行；出现空洞就等，等待超过 gapTimeoutMs
 * 则跳过空洞继续放行（同传场景宁可丢一段也不能卡住）。
 */
public final class OrderedEmitter<T> {

    public interface Sink<T> {
        void emit(long seq, T value);
    }

    private final Sink<T> sink;
    private final long gapTimeoutMs;
    private final TreeMap<Long, Entry<T>> pending = new TreeMap<Long, Entry<T>>();
    private long lastEmitted = 0L;
    private long skipped = 0L;
    private long reordered = 0L;

    private static final class Entry<T> {
        final T value;
        final long atMs;

        Entry(T value, long atMs) {
            this.value = value;
            this.atMs = atMs;
        }
    }

    public OrderedEmitter(Sink<T> sink, long gapTimeoutMs) {
        this.sink = sink;
        this.gapTimeoutMs = gapTimeoutMs;
    }

    /** 设置起点，之后只放行 > fromSeq 的条目。 */
    public synchronized void reset(long fromSeq) {
        pending.clear();
        lastEmitted = fromSeq;
    }

    public synchronized void offer(long seq, T value, long nowMs) {
        if (seq <= lastEmitted) {
            skipped++;
            return; // 过期结果，丢弃
        }
        if (seq > lastEmitted + 1 && !pending.isEmpty()) {
            reordered++;
        } else if (seq > lastEmitted + 1) {
            reordered++;
        }
        pending.put(seq, new Entry<T>(value, nowMs));
        drain(nowMs);
    }

    /** 周期调用，处理空洞超时。 */
    public synchronized void tick(long nowMs) {
        drain(nowMs);
    }

    private void drain(long nowMs) {
        while (!pending.isEmpty()) {
            Map.Entry<Long, Entry<T>> first = pending.firstEntry();
            long seq = first.getKey();
            if (seq == lastEmitted + 1) {
                pending.pollFirstEntry();
                lastEmitted = seq;
                sink.emit(seq, first.getValue().value);
                continue;
            }
            // 有空洞
            if (nowMs - first.getValue().atMs >= gapTimeoutMs) {
                pending.pollFirstEntry();
                skipped += (seq - lastEmitted - 1);
                lastEmitted = seq;
                sink.emit(seq, first.getValue().value);
                continue;
            }
            break;
        }
    }

    /** 会话结束时把缓冲里剩下的按序全放出去。 */
    public synchronized void flush() {
        while (!pending.isEmpty()) {
            Map.Entry<Long, Entry<T>> e = pending.pollFirstEntry();
            lastEmitted = e.getKey();
            sink.emit(e.getKey(), e.getValue().value);
        }
    }

    public synchronized int pendingCount() {
        return pending.size();
    }

    public synchronized long lastEmitted() {
        return lastEmitted;
    }

    public synchronized long skippedCount() {
        return skipped;
    }

    public synchronized long reorderedCount() {
        return reordered;
    }
}

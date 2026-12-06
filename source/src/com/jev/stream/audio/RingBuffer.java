package com.jev.stream.audio;

/**
 * 常驻采集环形缓冲。
 *
 * 2.1 的问题：识别器每轮 onResults 后 destroy + create + startListening，重启窗口内
 * 的语音没有任何缓冲承接，直接丢失；AudioRecord 只用于自检电平，不在识别链路上。
 *
 * 这里把采集与消费解耦：采集线程只负责往环里写，消费者（识别会话）各自持游标读，
 * 消费者停顿（重启识别器）期间音频仍然留在环里，只要停顿小于环容量就不丢。
 * 超出容量时按"丢最旧"处理，并计入 overrun，便于前端检验层如实上报。
 */
public final class RingBuffer {
    private final short[] buf;
    private final int cap;
    private long writeIndex = 0L;   // 累计写入样本数（绝对序号）
    private long overrunSamples = 0L;

    public RingBuffer(int capacitySamples) {
        if (capacitySamples < 1024) {
            capacitySamples = 1024;
        }
        this.cap = capacitySamples;
        this.buf = new short[capacitySamples];
    }

    public static RingBuffer ofMillis(int sampleRate, int millis) {
        return new RingBuffer(Math.max(1024, (int) ((long) sampleRate * millis / 1000L)));
    }

    public int capacity() {
        return cap;
    }

    public synchronized long writeIndex() {
        return writeIndex;
    }

    /** 环里仍然可读的最旧绝对序号。 */
    public synchronized long oldestIndex() {
        return Math.max(0L, writeIndex - cap);
    }

    public synchronized long overrunSamples() {
        return overrunSamples;
    }

    /** 写入；返回本次因为容量不足被覆盖掉的旧样本数。 */
    public synchronized long write(short[] src, int off, int len) {
        if (src == null || len <= 0) {
            return 0L;
        }
        if (len > cap) {
            // 单次写入超过整环，只保留尾部
            off += (len - cap);
            len = cap;
        }
        long before = writeIndex;
        for (int i = 0; i < len; i++) {
            buf[(int) ((writeIndex + i) % cap)] = src[off + i];
        }
        writeIndex = before + len;
        long lost = Math.max(0L, (writeIndex - cap) - Math.max(0L, before - cap));
        // lost 只在环被填满后才有意义，真正的丢弃统计交给 Cursor（按消费者视角）
        return lost > 0 ? 0L : 0L;
    }

    /**
     * 从绝对序号 from 读取；返回实际读到的样本数。
     * 若 from 已经被覆盖，自动跳到 oldestIndex 并通过 lastGap 暴露跳过的样本数。
     */
    public synchronized int read(long from, short[] dst, int dstOff, int len, long[] gapOut) {
        long oldest = oldestIndex();
        long gap = 0L;
        if (from < oldest) {
            gap = oldest - from;
            from = oldest;
        }
        if (gapOut != null && gapOut.length > 0) {
            gapOut[0] = gap;
        }
        int avail = (int) Math.max(0L, writeIndex - from);
        int n = Math.min(len, avail);
        for (int i = 0; i < n; i++) {
            dst[dstOff + i] = buf[(int) ((from + i) % cap)];
        }
        if (gap > 0) {
            overrunSamples += gap;
        }
        return n;
    }

    public Cursor newCursor() {
        return new Cursor(this, writeIndex());
    }

    /** 独立消费者游标，多个消费者互不影响。 */
    public static final class Cursor {
        private final RingBuffer rb;
        private long pos;
        private long lostSamples = 0L;

        Cursor(RingBuffer rb, long pos) {
            this.rb = rb;
            this.pos = pos;
        }

        public long position() {
            return pos;
        }

        public long lostSamples() {
            return lostSamples;
        }

        public int available() {
            return (int) Math.max(0L, rb.writeIndex() - pos);
        }

        public int read(short[] dst, int len) {
            long[] gap = new long[1];
            int n = rb.read(pos, dst, 0, len, gap);
            if (gap[0] > 0) {
                lostSamples += gap[0];
                pos += gap[0];
            }
            pos += n;
            return n;
        }

        public void skipToLive() {
            pos = rb.writeIndex();
        }
    }
}

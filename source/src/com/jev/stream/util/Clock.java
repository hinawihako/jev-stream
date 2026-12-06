package com.jev.stream.util;

/**
 * 单调时钟。2.1 直接用 android.os.SystemClock.elapsedRealtime()，导致 JEV/门控逻辑
 * 无法在 JVM 上做单元测试。这里统一走 System.nanoTime()，语义一致（单调、不受系统
 * 时间调整影响），并提供测试钩子以便把时间冻结/推进。
 */
public final class Clock {
    private static final long BASE = System.nanoTime();
    private static volatile boolean frozen = false;
    private static volatile long frozenAt = 0L;

    private Clock() {
    }

    /** 单调毫秒。 */
    public static long nowMs() {
        if (frozen) {
            return frozenAt;
        }
        return (System.nanoTime() - BASE) / 1000000L;
    }

    /** 墙上时间，仅用于展示与日志。 */
    public static long wallMs() {
        return System.currentTimeMillis();
    }

    // ---- 仅测试使用 ----
    public static void freezeAt(long ms) {
        frozenAt = ms;
        frozen = true;
    }

    public static void advance(long ms) {
        if (!frozen) {
            freezeAt(nowMs());
        }
        frozenAt += ms;
    }

    public static void unfreeze() {
        frozen = false;
    }

    public static boolean isFrozen() {
        return frozen;
    }
}

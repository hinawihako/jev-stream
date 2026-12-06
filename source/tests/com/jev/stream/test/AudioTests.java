package com.jev.stream.test;

import com.jev.stream.audio.EnergyVad;
import com.jev.stream.audio.RingBuffer;

/** 采集层：环形缓冲不丢音、VAD 真静音。 */
public final class AudioTests {

    private AudioTests() {
    }

    static short[] tone(int n, double amp) {
        short[] s = new short[n];
        for (int i = 0; i < n; i++) {
            s[i] = (short) (amp * 32767.0 * Math.sin(2 * Math.PI * 220.0 * i / 16000.0));
        }
        return s;
    }

    static short[] silence(int n) {
        short[] s = new short[n];
        for (int i = 0; i < n; i++) {
            s[i] = (short) ((i % 7) - 3); // 极低底噪
        }
        return s;
    }

    public static void run() {
        T.group("T01 RingBuffer 识别器重启期间不丢音");
        // 12s 环，模拟消费者停顿 2s（2.1 的重启窗口是 250~400ms，但没有缓冲，直接丢）
        RingBuffer rb = RingBuffer.ofMillis(16000, 12000);
        RingBuffer.Cursor cur = rb.newCursor();
        short[] frame = tone(320, 0.5);   // 20ms
        for (int i = 0; i < 100; i++) {   // 2s 音频，消费者完全不读
            rb.write(frame, 0, frame.length);
        }
        T.eqLong("停顿 2s 后可读样本数", 32000, cur.available());
        short[] dst = new short[32000];
        int n = cur.read(dst, dst.length);
        T.eqLong("全部读回", 32000, n);
        T.eqLong("无丢样", 0L, cur.lostSamples());

        T.group("T02 RingBuffer 超出容量时按丢最旧并计数");
        RingBuffer small = RingBuffer.ofMillis(16000, 200); // 3200 样本
        RingBuffer.Cursor c2 = small.newCursor();
        for (int i = 0; i < 20; i++) {
            small.write(frame, 0, frame.length); // 写 6400 样本
        }
        int got = c2.read(new short[8000], 8000);
        T.ok("只保留最近一环", got <= 3200 && got > 0, "got=" + got);
        T.gt("丢样被计数", c2.lostSamples(), 0);

        T.group("T03 EnergyVad 给出真静音时长");
        EnergyVad vad = new EnergyVad(16000, 9.0, -48.0, 80, 200);
        for (int i = 0; i < 25; i++) {       // 500ms 底噪，先学噪声底
            vad.feed(silence(320), 320);
        }
        T.ok("底噪不算语音", !vad.speaking(), "rms=" + fmt(vad.rmsDb()));
        for (int i = 0; i < 25; i++) {       // 500ms 语音
            vad.feed(tone(320, 0.4), 320);
        }
        T.ok("语音被检出", vad.speaking(), "rms=" + fmt(vad.rmsDb()));
        T.eqLong("说话中静音为 0", 0L, vad.silenceMs());
        for (int i = 0; i < 50; i++) {       // 1000ms 静音
            vad.feed(silence(320), 320);
        }
        T.ok("静音时长接近 800ms（扣掉 200ms hangover）",
                vad.silenceMs() >= 700 && vad.silenceMs() <= 900, "silence=" + vad.silenceMs());

        T.group("T04 EnergyVad 削波检测");
        EnergyVad v2 = new EnergyVad(16000);
        short[] clipped = new short[320];
        for (int i = 0; i < 320; i++) {
            clipped[i] = (short) (i % 2 == 0 ? 32760 : -32760);
        }
        v2.feed(clipped, 320);
        T.gt("削波率 > 0.9", v2.clipRate(), 0.9);
    }

    private static String fmt(double d) {
        return String.format("%.1f", d);
    }
}

package com.jev.stream.audio;

/**
 * 能量 VAD，给出"真静音时长"。
 *
 * 2.1 的 silenceMs 是两次识别回调的时间差（上限 900/1200ms），网络抖动会被当成说话人
 * 停顿，而 JevEngine.judgeTurnEnd 的主要权重正好压在这个值上。这里改成基于声学帧能量
 * 的静音计时：自适应噪声底 + 迟滞 + hangover，输出 speaking / silenceMs / 电平 / 削波率。
 */
public final class EnergyVad {
    private final int sampleRate;
    private final double marginDb;      // 高于噪声底多少算语音
    private final double absFloorDb;    // 绝对电平下限，低于此一律算静音
    private final int minSpeechMs;      // 连续语音达到该时长才确认起始
    private final int hangoverMs;       // 语音结束后的保护期

    private double noiseDb = -60.0;
    private double rmsDb = -90.0;
    private double peakDb = -90.0;
    private boolean speaking = false;
    private int speechRunMs = 0;
    private int silenceRunMs = 0;
    private int hangoverLeftMs = 0;
    private long clipped = 0L;
    private long totalSamples = 0L;
    private long speechMs = 0L;

    public EnergyVad(int sampleRate) {
        this(sampleRate, 9.0, -48.0, 80, 200);
    }

    public EnergyVad(int sampleRate, double marginDb, double absFloorDb, int minSpeechMs, int hangoverMs) {
        this.sampleRate = sampleRate <= 0 ? 16000 : sampleRate;
        this.marginDb = marginDb;
        this.absFloorDb = absFloorDb;
        this.minSpeechMs = minSpeechMs;
        this.hangoverMs = hangoverMs;
    }

    /** 送入一帧 PCM16；返回该帧是否判为语音。 */
    public boolean feed(short[] frame, int len) {
        if (frame == null || len <= 0) {
            return speaking;
        }
        double sum = 0.0;
        int peak = 0;
        int clip = 0;
        for (int i = 0; i < len; i++) {
            int v = frame[i];
            sum += (double) v * (double) v;
            int a = v < 0 ? -v : v;
            if (a > peak) {
                peak = a;
            }
            if (a >= 32000) {
                clip++;
            }
        }
        clipped += clip;
        totalSamples += len;
        double rms = Math.sqrt(sum / len);
        rmsDb = db(rms);
        peakDb = db(peak);
        int frameMs = (int) Math.max(1L, (long) len * 1000L / sampleRate);

        boolean loudEnough = rmsDb > absFloorDb && rmsDb > noiseDb + marginDb;

        if (loudEnough) {
            speechRunMs += frameMs;
            silenceRunMs = 0;
            hangoverLeftMs = hangoverMs;
            if (!speaking && speechRunMs >= minSpeechMs) {
                speaking = true;
            }
        } else {
            speechRunMs = 0;
            if (hangoverLeftMs > 0) {
                hangoverLeftMs -= frameMs;
            } else {
                speaking = false;
            }
            if (!speaking) {
                silenceRunMs += frameMs;
            }
            // 只在确认静音时抬/压噪声底，避免把语音学进噪声底
            noiseDb = noiseDb + (rmsDb > noiseDb ? 0.02 : 0.25) * (rmsDb - noiseDb);
            if (noiseDb < -75.0) {
                noiseDb = -75.0;
            }
        }
        if (speaking) {
            speechMs += frameMs;
        }
        return speaking;
    }

    private static double db(double amp) {
        if (amp < 1.0) {
            amp = 1.0;
        }
        return 20.0 * Math.log10(amp / 32768.0);
    }

    public boolean speaking() {
        return speaking;
    }

    /** 真静音时长（毫秒）。说话中返回 0。 */
    public int silenceMs() {
        return speaking ? 0 : silenceRunMs;
    }

    public double rmsDb() {
        return rmsDb;
    }

    public double peakDb() {
        return peakDb;
    }

    public double noiseFloorDb() {
        return noiseDb;
    }

    public double clipRate() {
        return totalSamples == 0 ? 0.0 : (double) clipped / (double) totalSamples;
    }

    public long speechMs() {
        return speechMs;
    }

    public void reset() {
        speaking = false;
        speechRunMs = 0;
        silenceRunMs = 0;
        hangoverLeftMs = 0;
        clipped = 0L;
        totalSamples = 0L;
        speechMs = 0L;
        noiseDb = -60.0;
    }
}

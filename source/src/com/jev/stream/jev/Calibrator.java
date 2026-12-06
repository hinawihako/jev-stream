package com.jev.stream.jev;

import com.jev.stream.model.JevDecision;
import java.util.EnumMap;
import java.util.Map;

/* JADX INFO: loaded from: classes.dex */
public class Calibrator {
    private static final int BINS = 10;
    private static final double TEMPERATURE = 1.35d;
    private final Map<JevDecision.Type, Bin[]> table = new EnumMap(JevDecision.Type.class);

    private static int binIndex(double d) {
        int i = (int) (d * 10.0d);
        if (i < 0) {
            i = 0;
        }
        if (i >= BINS) {
            return 9;
        }
        return i;
    }

    private static class Bin {
        double confSum;
        int hits;
        int n;

        private Bin() {
            this.n = 0;
            this.hits = 0;
            this.confSum = 0.0d;
        }
    }

    public Calibrator() {
        for (JevDecision.Type type : JevDecision.Type.values()) {
            Bin[] binArr = new Bin[BINS];
            for (int i = 0; i < BINS; i++) {
                binArr[i] = new Bin();
            }
            this.table.put(type, binArr);
        }
    }

    public static double temperatureScale(double d) {
        double dMax = Math.max(1.0E-6d, Math.min(0.999999d, d));
        return 1.0d / (Math.exp(-(Math.log(dMax / (1.0d - dMax)) / TEMPERATURE)) + 1.0d);
    }

    public double calibrate(JevDecision.Type type, double d) {
        double dTemperatureScale = temperatureScale(d);
        Bin[] binArr = this.table.get(type);
        if (binArr == null) {
            return dTemperatureScale;
        }
        Bin bin = binArr[binIndex(dTemperatureScale)];
        return JevDecision.clamp(((((double) bin.n) * ((((double) bin.hits) + 1.0d) / (((double) bin.n) + 2.0d))) + (dTemperatureScale * 8.0d)) / (((double) bin.n) + 8.0d));
    }

    public void observe(JevDecision.Type type, double d, boolean z) {
        Bin[] binArr = this.table.get(type);
        if (binArr == null) {
            return;
        }
        // 必须与 calibrate() 用同一个键空间：calibrate 先做温度缩放再分桶，
        // 原实现在这里用原始置信分桶，于是观测永远落不进被读取的那个桶，闭环形同虚设。
        double scaled = temperatureScale(d);
        Bin bin = binArr[binIndex(scaled)];
        bin.n++;
        bin.confSum += scaled;
        if (z) {
            bin.hits++;
        }
    }

    public double ece(JevDecision.Type type) {
        Bin[] binArr = this.table.get(type);
        double dAbs = 0.0d;
        if (binArr == null) {
            return 0.0d;
        }
        int i = 0;
        for (Bin bin : binArr) {
            i += bin.n;
        }
        if (i == 0) {
            return 0.0d;
        }
        for (Bin bin2 : binArr) {
            if (bin2.n != 0) {
                dAbs += Math.abs((((double) bin2.hits) / ((double) bin2.n)) - (bin2.confSum / ((double) bin2.n))) * (((double) bin2.n) / ((double) i));
            }
        }
        return dAbs;
    }

    public double overallEce() {
        double d = 0.0d;
        int i = 0;
        for (JevDecision.Type type : JevDecision.Type.values()) {
            double dEce = ece(type);
            if (dEce > 0.0d) {
                d += dEce;
                i++;
            }
        }
        if (i == 0) {
            return 0.0d;
        }
        return d / ((double) i);
    }

    public int sampleCount() {
        int i = 0;
        for (JevDecision.Type type : JevDecision.Type.values()) {
            for (Bin bin : this.table.get(type)) {
                i += bin.n;
            }
        }
        return i;
    }
}

package com.jev.stream.verify;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 前端检验层（输入闸门）。
 *
 * 2.1 的输入侧几乎没有校验：ASR 回调原样进管线，空串、重复、整段改写、乱码、
 * 低电平、过期 seq 都会触发一次完整的 JEV + MT + 门控开销，并且把错误文本带到输出。
 *
 * 这里在 JEV 之前做一道可观测的闸门：
 *   R1 空内容 / 纯标点
 *   R2 与上次提交重复
 *   R3 整段改写检测（ASR 推翻前文）
 *   R4 乱码比例过高
 *   R5 音频质量（电平过低 / 削波）降级
 *   R6 过期 seq
 *   R7 稳定前缀增量提交
 *   R8 防抖节流
 * 每条规则的命中次数都会计数，供界面如实展示。
 */
public final class InputGate {

    public enum Action {
        ACCEPT,   // 通过，提交 submitText
        HOLD,     // 暂不提交（等更稳定/防抖）
        REJECT    // 丢弃
    }

    public static final class Config {
        public int debounceMs = 180;
        public int commitStability = 2;
        public double minDb = -46.0;
        public double maxClipRate = 0.02;
        public double minAsrConf = 0.0;      // 多数端侧 ASR 不给置信，默认不启用
        public double maxGarbageRatio = 0.4;
        public double rewriteKeepRatio = 0.6; // 公共前缀低于该比例视为整段改写
        public int minCommitChars = 2;
    }

    public static final class Input {
        public String text = "";
        public boolean isFinal = false;
        public long seq = 0L;
        public int silenceMs = 0;
        public double micDb = -20.0;
        public double clipRate = 0.0;
        public double asrConf = 1.0;
        public long nowMs = 0L;

        public Input(String text, boolean isFinal, long seq, int silenceMs, long nowMs) {
            this.text = text == null ? "" : text;
            this.isFinal = isFinal;
            this.seq = seq;
            this.silenceMs = silenceMs;
            this.nowMs = nowMs;
        }

        public Input audio(double micDb, double clipRate) {
            this.micDb = micDb;
            this.clipRate = clipRate;
            return this;
        }

        public Input conf(double c) {
            this.asrConf = c;
            return this;
        }
    }

    public static final class Verdict {
        public final Action action;
        public final String rule;
        public final String reason;
        public final String submitText;   // 需要送下游的增量
        public final String fullText;     // 当前稳定全文
        public final boolean rewrite;     // 是否发生整段改写
        public final double quality;      // 输入质量分 0~1

        Verdict(Action a, String rule, String reason, String submit, String full, boolean rewrite, double q) {
            this.action = a;
            this.rule = rule;
            this.reason = reason;
            this.submitText = submit == null ? "" : submit;
            this.fullText = full == null ? "" : full;
            this.rewrite = rewrite;
            this.quality = q;
        }

        public boolean accepted() {
            return action == Action.ACCEPT;
        }
    }

    private final Config cfg;
    private final PrefixStability stability;
    private final Map<String, Integer> counters = new LinkedHashMap<String, Integer>();

    private String lastRaw = "";
    private String committed = "";
    private long lastSubmitMs = -100000L;
    private long lastSeq = -1L;
    private int rewrites = 0;
    private int accepted = 0;
    private int total = 0;

    public InputGate(Config cfg) {
        this.cfg = cfg == null ? new Config() : cfg;
        this.stability = new PrefixStability(this.cfg.commitStability);
    }

    public Verdict check(Input in) {
        total++;
        // R6 过期 seq
        if (in.seq < lastSeq) {
            return hit(Action.REJECT, "R6", "过期 seq " + in.seq + " < " + lastSeq, "", committed, false, 0.0);
        }
        String raw = in.text == null ? "" : in.text.trim();

        // R1 空内容
        if (raw.isEmpty()) {
            return hit(Action.REJECT, "R1", "空内容", "", committed, false, 0.0);
        }
        if (onlyPunct(raw)) {
            return hit(Action.REJECT, "R1", "纯标点", "", committed, false, 0.0);
        }

        // R4 乱码
        double garbage = garbageRatio(raw);
        if (garbage > cfg.maxGarbageRatio) {
            return hit(Action.REJECT, "R4", "非语言字符占比 " + pct(garbage), "", committed, false, 0.0);
        }

        // R2 与上次完全重复（非终态）
        if (!in.isFinal && raw.equals(lastRaw)) {
            return hit(Action.HOLD, "R2", "与上次 partial 完全相同", "", committed, false, quality(in, garbage));
        }

        // R5 音频质量
        double q = quality(in, garbage);
        String degrade = null;
        if (in.micDb < cfg.minDb) {
            degrade = "电平过低 " + String.format("%.0f", in.micDb) + "dB";
        } else if (in.clipRate > cfg.maxClipRate) {
            degrade = "削波 " + pct(in.clipRate);
        }
        if (cfg.minAsrConf > 0 && in.asrConf < cfg.minAsrConf) {
            degrade = (degrade == null ? "" : degrade + " / ") + "ASR 置信过低";
        }

        // R3 整段改写检测
        boolean rewrite = false;
        if (!committed.isEmpty() && !raw.startsWith(committed)) {
            String cp = PrefixStability.commonPrefix(committed, raw);
            if (cp.length() < committed.length() * cfg.rewriteKeepRatio) {
                rewrite = true;
                rewrites++;
                bump("R3");
                stability.reset();
                committed = "";
            }
        }

        lastRaw = raw;
        lastSeq = in.seq;

        // 终态：整句提交，不受防抖和稳定度限制
        if (in.isFinal) {
            String delta = deltaOf(committed, raw);
            committed = raw;
            lastSubmitMs = in.nowMs;
            accepted++;
            bump("ACCEPT_FINAL");
            return new Verdict(Action.ACCEPT, "R0", degrade == null ? "终态提交" : "终态提交（" + degrade + "）",
                    delta, raw, rewrite, q);
        }

        // R8 防抖
        if (in.nowMs - lastSubmitMs < cfg.debounceMs) {
            return hit(Action.HOLD, "R8", "防抖窗口内（" + (in.nowMs - lastSubmitMs) + "ms）", "", committed, rewrite, q);
        }

        // R7 稳定前缀
        String stable = stability.feed(raw);
        if (stable.length() <= committed.length()) {
            return hit(Action.HOLD, "R7", "无新增稳定前缀", "", committed, rewrite, q);
        }
        String delta = deltaOf(committed, stable);
        if (delta.trim().length() < cfg.minCommitChars) {
            return hit(Action.HOLD, "R7", "增量过短", "", committed, rewrite, q);
        }
        committed = stable;
        lastSubmitMs = in.nowMs;
        accepted++;
        bump("ACCEPT_PARTIAL");
        return new Verdict(Action.ACCEPT, "R7", degrade == null ? "稳定增量提交" : "稳定增量提交（" + degrade + "）",
                delta, stable, rewrite, q);
    }

    private static String deltaOf(String committed, String now) {
        if (committed != null && !committed.isEmpty() && now.startsWith(committed)) {
            return now.substring(committed.length());
        }
        return now;
    }

    private double quality(Input in, double garbage) {
        double q = 1.0;
        if (in.micDb < cfg.minDb) {
            q -= 0.35;
        } else if (in.micDb < cfg.minDb + 8) {
            q -= 0.12;
        }
        if (in.clipRate > cfg.maxClipRate) {
            q -= 0.2;
        }
        q -= garbage * 0.5;
        if (cfg.minAsrConf > 0 && in.asrConf < cfg.minAsrConf) {
            q -= 0.2;
        }
        return Math.max(0.0, Math.min(1.0, q));
    }

    private Verdict hit(Action a, String rule, String reason, String submit, String full, boolean rw, double q) {
        bump(rule);
        return new Verdict(a, rule, reason, submit, full, rw, q);
    }

    private void bump(String k) {
        Integer v = counters.get(k);
        counters.put(k, v == null ? 1 : v + 1);
    }

    private static String pct(double d) {
        return String.format("%.1f%%", d * 100.0);
    }

    static boolean onlyPunct(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (!PrefixStability.isPunct(c) && !Character.isWhitespace(c)) {
                return false;
            }
        }
        return true;
    }

    /** 非字母/数字/CJK/常见标点的比例。 */
    static double garbageRatio(String s) {
        int bad = 0;
        int n = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.isWhitespace(c)) {
                continue;
            }
            n++;
            boolean ok = Character.isLetterOrDigit(c) || PrefixStability.isPunct(c)
                    || c == '\'' || c == '-' || c == '%' || c == '$' || c == '\u00A5'
                    || c == '(' || c == ')' || c == '\uFF08' || c == '\uFF09' || c == '/';
            if (!ok) {
                bad++;
            }
        }
        return n == 0 ? 1.0 : (double) bad / (double) n;
    }

    // ---- 供界面展示 ----
    public Map<String, Integer> counters() {
        return new LinkedHashMap<String, Integer>(counters);
    }

    public int total() {
        return total;
    }

    public int acceptedCount() {
        return accepted;
    }

    public int rewriteCount() {
        return rewrites;
    }

    public double acceptRate() {
        return total == 0 ? 0.0 : (double) accepted / (double) total;
    }

    public String committed() {
        return committed;
    }

    public void beginTurn() {
        lastRaw = "";
        committed = "";
        stability.reset();
    }

    public void reset() {
        beginTurn();
        counters.clear();
        total = 0;
        accepted = 0;
        rewrites = 0;
        lastSeq = -1L;
        lastSubmitMs = -100000L;
    }
}

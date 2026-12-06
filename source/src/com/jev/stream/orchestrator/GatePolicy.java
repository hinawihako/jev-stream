package com.jev.stream.orchestrator;

import com.jev.stream.model.GateResult;
import com.jev.stream.model.JevDecision;
import com.jev.stream.model.MtCandidate;
import com.jev.stream.model.SessionConfig;
import com.jev.stream.util.Clock;

import java.util.List;
import java.util.Locale;

/**
 * 门控策略 v2。
 *
 * 相对 2.1 的改动：
 *  1) waitK 真正接上。2.1 里 waitK 只有 SharedPreferences 的读写，管线零引用，
 *     设置页那个旋钮不接任何逻辑。现在它决定"新增内容不足 k 个 token 时不许播音频"。
 *  2) 时钟改为 Clock.nowMs()，整个策略可在 JVM 上单测。
 *  3) decisionExpired 由调用方按时间窗传入，不再是 2.1 那种一次置位永不复位。
 */
public final class GatePolicy {

    private static final double JEV_NEUTRAL = 0.55;

    private GatePolicy() {
    }

    public static final class Ask {
        public long seq;
        public List<JevDecision> decisions;
        public MtCandidate cand;
        public SessionConfig cfg;
        public boolean decisionExpired;
        /** 本次候选相对已播出内容的新增 token 数，供 waitK 判定。 */
        public int newTokens = 99;
        /** 是否终态（句子说完）。终态绕过 waitK。 */
        public boolean finalChunk = false;
    }

    public static GateResult decide(Ask ask) {
        long now = Clock.nowMs();
        SessionConfig cfg = ask.cfg;

        double jev = JEV_NEUTRAL;
        double risk = 0.0;
        boolean turnEnd = false;
        boolean clarify = false;
        boolean contributed = false;
        StringBuilder note = new StringBuilder();

        if (ask.decisions != null) {
            for (JevDecision d : ask.decisions) {
                if (d.isExpired(now)) {
                    continue;
                }
                contributed = true;
                double fresh = 1.0 - (cfg.ttlDecay * (1.0 - d.freshness(now)));
                switch (d.type) {
                    case LANG_SWITCH:
                        if ("hold".equals(d.value)) {
                            jev -= fresh * 0.08;
                        } else {
                            jev = Math.max(jev, d.confidence * 0.72 * fresh + 0.18);
                        }
                        break;
                    case AMBIGUITY:
                        if ("term_keep".equals(d.value)) {
                            jev = Math.max(jev, d.confidence * 0.66 * fresh + 0.2);
                        } else if ("term_glossary".equals(d.value)) {
                            jev = Math.max(jev, d.confidence * 0.6 * fresh + 0.2);
                        } else if ("clarify".equals(d.value)) {
                            jev = Math.min(jev, d.confidence * 0.42 * fresh + 0.3);
                            clarify = true;
                        } else {
                            jev = Math.max(jev, d.confidence * 0.38 * fresh + 0.18);
                        }
                        break;
                    case TURN_END:
                        if ("true".equals(d.value)) {
                            turnEnd = d.confidence > 0.55;
                            note.append(String.format(Locale.US, "turn_end(%.2f) ", d.confidence));
                        } else {
                            note.append(String.format(Locale.US, "turn_open(%.2f) ", d.confidence));
                        }
                        break;
                    case RISK:
                        try {
                            risk = Math.max(risk, Double.parseDouble(d.value) * (fresh * 0.3 + 0.7));
                        } catch (NumberFormatException ignored) {
                        }
                        break;
                    default:
                        break;
                }
            }
        }
        if (turnEnd && !clarify) {
            jev += 0.04;
        }

        double jevClamped = clamp(jev);
        double mtQ = ask.cand == null ? 0.0 : ask.cand.quality();
        // JEV 关闭或本片段没有任何未过期判断时，不要拿 0.55 的中性先验去拖低分数：
        // 否则 jevWeight=0.45 会让分数最高只能到 0.797，几乎所有内容都卡在中间带。
        double w = contributed ? cfg.jevWeight : 0.0;
        double score = clamp(w * jevClamped + (1.0 - w) * mtQ - 0.42 * risk);

        GateResult.Action action;
        String reason;

        if (risk >= cfg.riskBlock) {
            action = GateResult.Action.BLOCK;
            reason = "风险分 " + f2(risk) + " 超阈值 → 复核";
        } else if (clarify && score < cfg.gateHigh) {
            action = score >= cfg.gateMid ? GateResult.Action.WAIT : GateResult.Action.BLOCK;
            reason = "指代不清 → " + (action == GateResult.Action.BLOCK ? "复核" : "等待上下文");
        } else if (score < cfg.gateMid) {
            action = GateResult.Action.BLOCK;
            reason = "综合置信 " + f2(score) + " 过低 → 进复核队列";
        } else if (score < cfg.gateHigh) {
            action = GateResult.Action.WAIT;
            reason = "综合置信 " + f2(score) + " 处于中间带 → 缓冲观察";
        } else if (!ask.finalChunk && !turnEnd && ask.newTokens < Math.max(0, cfg.waitK)) {
            // waitK：新增内容太少，先攒一点再播，避免碎句乱播
            action = GateResult.Action.WAIT;
            reason = "wait-k 未满（新增 " + ask.newTokens + "/" + cfg.waitK + " token）→ 缓冲";
        } else {
            action = GateResult.Action.PASS;
            reason = "综合置信 " + f2(score) + (turnEnd ? " 且话轮闭合" : "") + " → 直接播出";
        }

        return new GateResult(ask.seq, action, score, jevClamped, mtQ, risk,
                reason + (note.length() > 0 ? " [" + note.toString().trim() + "]" : ""),
                ask.decisionExpired, now);
    }

    /** 等待超时后的降级决策。 */
    public static GateResult onWaitTimeout(long seq, MtCandidate cand, SessionConfig cfg,
                                           double score, double risk, boolean expired) {
        long now = Clock.nowMs();
        double mtQ = cand == null ? 0.0 : cand.quality();
        if (risk >= cfg.riskBlock) {
            return new GateResult(seq, GateResult.Action.BLOCK, score, 0.5, mtQ, risk,
                    "等待超时但风险过高 → 复核", expired, now);
        }
        if (score < cfg.gateMid * 0.8) {
            return new GateResult(seq, GateResult.Action.BLOCK, score, 0.5, mtQ, risk,
                    "等待超时且置信不足 → 复核", expired, now);
        }
        return new GateResult(seq, GateResult.Action.PASS, score, 0.5, mtQ, risk,
                "等待超时 → 降级放行(low_confidence_pass)", expired, now);
    }

    /** 粗粒度 token 计数：拉丁按空格，CJK 按两字一 token。 */
    public static int countTokens(String s) {
        if (s == null) {
            return 0;
        }
        String t = s.trim();
        if (t.isEmpty()) {
            return 0;
        }
        int cjk = 0;
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if ((c >= 0x4E00 && c <= 0x9FFF) || (c >= 0x3040 && c <= 0x30FF) || (c >= 0xAC00 && c <= 0xD7AF)) {
                cjk++;
            }
        }
        if (cjk > 0) {
            int latin = 0;
            for (String p : t.split("\\s+")) {
                if (!p.isEmpty() && p.charAt(0) < 0x2E80) {
                    latin++;
                }
            }
            return Math.max(1, cjk / 2 + latin);
        }
        int n = 0;
        for (String p : t.split("\\s+")) {
            if (!p.isEmpty()) {
                n++;
            }
        }
        return n;
    }

    private static double clamp(double d) {
        if (Double.isNaN(d)) {
            return 0.0;
        }
        return Math.max(0.01, Math.min(0.99, d));
    }

    private static String f2(double d) {
        return String.format(Locale.US, "%.2f", d);
    }
}

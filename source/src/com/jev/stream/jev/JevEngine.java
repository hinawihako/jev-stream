package com.jev.stream.jev;

import com.jev.stream.model.AsrPartial;
import com.jev.stream.model.JevDecision;
import com.jev.stream.model.SessionConfig;
import com.jev.stream.mt.TermLexicon;
import com.jev.stream.util.Clock;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * JEV 判断引擎 v2。
 *
 * 四类判断与阈值沿用 2.1，修掉的是它赖以工作的前提和反馈：
 *  1) silenceMs 现在来自声学 VAD（AsrPartial.vadSilence=true 时标注），
 *     2.1 用的是"两次识别回调时间差"，网络抖动会被当成说话人停顿，
 *     而话轮判断的主要权重恰好压在这个值上。
 *  2) 时钟改为 Clock.nowMs()，去掉 android.os.SystemClock 依赖，整类可 JVM 单测。
 *  3) 过期标志改成时间窗 expiredRecently(ms)，2.1 的 anyExpired 一旦置位永不复位，
 *     之后每条 GateResult 都带 decisionExpired。
 *  4) 校准闭环：observeOutcome 现在真的有人调用（复核结果回灌），
 *     2.1 全工程无人调用，Calibrator 永远停在固定温度缩放。
 */
public class JevEngine {

    public interface Listener {
        void onDecision(JevDecision d);

        void onEvaluated(AsrPartial p, List<JevDecision> decisions, long us);

        void onExpired(JevDecision d);
    }

    private static final String[] TAIL_CONJ = {"and", "but", "or", "because", "so", "the", "of", "to",
            "with", "that", "\u5982\u679c", "\u56e0\u4e3a", "\u4f46\u662f", "\u800c\u4e14", "\u7136\u540e",
            "\u6240\u4ee5", "\u548c", "\u7684"};
    private static final String[] NEGATION = {"not", "no ", "never", "don't", "doesn't", "isn't", "won't",
            "cannot", "can't", "\u4e0d", "\u6ca1", "\u522b", "\u672a"};
    private static final String[] MODAL = {"must", "shall", "guarantee", "will ", "require", "comply",
            "\u5fc5\u987b", "\u4fdd\u8bc1", "\u7981\u6b62", "\u52a1\u5fc5"};

    private final SessionConfig cfg;
    private final Calibrator calibrator = new Calibrator();
    private final CopyOnWriteArrayList<JevDecision> active = new CopyOnWriteArrayList<JevDecision>();
    private final List<JevDecision> recent = new ArrayList<JevDecision>();
    private final AtomicLong totalDecisions = new AtomicLong();
    private final AtomicLong totalUs = new AtomicLong();
    private final AtomicLong expiredCount = new AtomicLong();
    private volatile long lastExpiredAtMs = -1L;
    private volatile boolean enabled = true;
    private volatile Listener listener;
    private String lockedLang;
    private String pendingLang;
    private int pendingCount;

    private final ExecutorService track;
    private final ScheduledExecutorService sweeper;

    public JevEngine(SessionConfig cfg) {
        this.cfg = cfg;
        this.track = Executors.newSingleThreadExecutor(new ThreadFactory() {
            @Override
            public Thread newThread(Runnable r) {
                Thread t = new Thread(r, "jev-track");
                t.setPriority(Thread.MAX_PRIORITY);
                t.setDaemon(true);
                return t;
            }
        });
        this.sweeper = Executors.newSingleThreadScheduledExecutor(new ThreadFactory() {
            @Override
            public Thread newThread(Runnable r) {
                Thread t = new Thread(r, "jev-ttl");
                t.setDaemon(true);
                return t;
            }
        });
        this.sweeper.scheduleAtFixedRate(new Runnable() {
            @Override
            public void run() {
                sweep();
            }
        }, 100, 100, TimeUnit.MILLISECONDS);
    }

    public static long now() {
        return Clock.nowMs();
    }

    public void setListener(Listener l) {
        this.listener = l;
    }

    public void setEnabled(boolean b) {
        this.enabled = b;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public Calibrator calibrator() {
        return calibrator;
    }

    public String lockedLang() {
        return lockedLang;
    }

    public void submit(final AsrPartial p) {
        if (!enabled) {
            return;
        }
        track.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    List<JevDecision> ds = evaluate(p);
                    Listener l = listener;
                    if (l != null) {
                        for (JevDecision d : ds) {
                            l.onDecision(d);
                        }
                    }
                } catch (Throwable ignored) {
                }
            }
        });
    }

    public List<JevDecision> evaluate(AsrPartial p) {
        long t0 = System.nanoTime();
        List<JevDecision> out = new ArrayList<JevDecision>(4);
        JevDecision d;
        if ((d = judgeLangSwitch(p)) != null) {
            out.add(d);
        }
        if ((d = judgeTurnEnd(p)) != null) {
            out.add(d);
        }
        if ((d = judgeAmbiguity(p)) != null) {
            out.add(d);
        }
        if ((d = judgeRisk(p)) != null) {
            out.add(d);
        }
        long us = (System.nanoTime() - t0) / 1000L;
        totalUs.addAndGet(us);
        totalDecisions.addAndGet(out.size());
        for (JevDecision x : out) {
            x.confidence = calibrator.calibrate(x.type, x.rawConfidence);
            active.add(x);
            synchronized (recent) {
                recent.add(x);
                if (recent.size() > 200) {
                    recent.remove(0);
                }
            }
        }
        Listener l = listener;
        if (l != null) {
            l.onEvaluated(p, out, us);
        }
        return out;
    }

    public void markConsumed(long seq) {
        for (JevDecision d : active) {
            if (d.seq == seq) {
                active.remove(d);
            }
        }
    }

    private void sweep() {
        long now = Clock.nowMs();
        for (JevDecision d : active) {
            if (d.isExpired(now) && active.remove(d)) {
                expiredCount.incrementAndGet();
                lastExpiredAtMs = now;
                Listener l = listener;
                if (l != null) {
                    l.onExpired(d);
                }
            }
        }
    }

    /** 最近 windowMs 内是否有判断过期（替代 2.1 永不复位的 anyExpired）。 */
    public boolean expiredRecently(long windowMs) {
        long at = lastExpiredAtMs;
        return at >= 0 && (Clock.nowMs() - at) <= windowMs;
    }

    // ---------------- 四类判断 ----------------

    private JevDecision judgeLangSwitch(AsrPartial p) {
        String text = p.fullText.isEmpty() ? p.text : p.fullText;
        String lang = "unknown";
        double prob = 0.0;
        Map<String, Double> dist = LanguageId.detect(text);
        for (Map.Entry<String, Double> e : dist.entrySet()) {
            lang = e.getKey();
            prob = e.getValue().doubleValue();
            break;
        }
        if ("unknown".equals(lang)) {
            return null;
        }
        if (lockedLang == null) {
            lockedLang = lang;
            double share = LanguageId.scriptShareOf(text, lang);
            double conf = 0.28 * share + 0.52 + 0.2 * prob;
            return new JevDecision(p.seq, JevDecision.Type.LANG_SWITCH, lang, conf,
                    cfg.ttlLangSwitch, now(), "initial_lock p=" + fmt(prob) + " script=" + fmt(share));
        }
        if (lang.equals(lockedLang)) {
            pendingLang = null;
            pendingCount = 0;
            return null;
        }
        if (lang.equals(pendingLang)) {
            pendingCount++;
        } else {
            pendingLang = lang;
            pendingCount = 1;
        }
        boolean sameScript = LanguageId.scriptOfLang(lockedLang).equals(LanguageId.scriptOfLang(lang));
        double share = LanguageId.scriptShareOf(text, lang);
        double conf;
        if (sameScript) {
            conf = (pendingCount >= 2 ? 1.0 : 0.78) * sigmoid((prob - 0.5) * 6.0 + 0.8);
        } else {
            conf = (share * 0.45 + 0.5) * (pendingCount >= 2 ? 1.0 : 0.88);
        }
        if (conf < 0.45) {
            return new JevDecision(p.seq, JevDecision.Type.LANG_SWITCH, "hold", 1.0 - conf,
                    cfg.ttlLangSwitch, now(), "suspect=" + lang + " p=" + fmt(prob)
                    + " script_share=" + fmt(share) + " streak=" + pendingCount);
        }
        boolean commit = sameScript ? (prob > 0.6 && pendingCount >= 2)
                : (pendingCount >= 2 || share > 0.85);
        if (commit) {
            lockedLang = lang;
            pendingLang = null;
            pendingCount = 0;
        }
        return new JevDecision(p.seq, JevDecision.Type.LANG_SWITCH, lang, conf,
                cfg.ttlLangSwitch, now(), "switch->" + lang + " p=" + fmt(prob)
                + " script_share=" + fmt(share) + " streak=" + pendingCount);
    }

    private JevDecision judgeTurnEnd(AsrPartial p) {
        String t = p.fullText.trim();
        String low = t.toLowerCase(Locale.ROOT);
        double s;
        if (t.matches(".*[.!?\u3002\uFF01\uFF1F\u2026]$")) {
            s = 1.5;
        } else if (t.matches(".*[,\uFF0C;\uFF1B\u3001]$")) {
            s = -0.3;
        } else {
            s = -0.85;
        }
        if (p.finalChunk) {
            s += 1.55;
        }
        // 静音分档。2.1 的档位保留，但只有当静音来自声学 VAD 时才完全采信；
        // 回调间隔推算出来的静音会打折，避免把网络抖动当成停顿。
        double trust = p.vadSilence ? 1.0 : 0.45;
        int sil = p.silenceMs;
        if (sil >= 700) {
            s += 2.1 * trust;
        } else if (sil >= 400) {
            s += 1.25 * trust;
        } else if (sil >= 200) {
            s += 0.45 * trust;
        }
        for (String c : TAIL_CONJ) {
            if (low.endsWith(" " + c) || t.endsWith(c)) {
                s -= 2.1;
                break;
            }
        }
        int tokens = countTokens(t);
        if (tokens <= 2) {
            s -= 1.15;
        } else if (tokens >= 8) {
            s += 0.35;
        }
        if (unbalanced(t)) {
            s -= 1.5;
        }
        if (low.endsWith("uh") || low.endsWith("um") || t.endsWith("\u5443") || low.endsWith("you know")) {
            s -= 0.9;
        }
        double sig = sigmoid(s);
        boolean end = sig >= 0.5;
        double conf = end ? sig : 1.0 - sig;
        return new JevDecision(p.seq, JevDecision.Type.TURN_END, end ? "true" : "false", conf,
                cfg.ttlTurnEnd, now(), "tokens=" + tokens + " sil=" + sil + "ms"
                + (p.vadSilence ? "(vad)" : "(proxy)") + (p.finalChunk ? " final" : ""));
    }

    private JevDecision judgeAmbiguity(AsrPartial p) {
        String text = p.fullText.isEmpty() ? p.text : p.fullText;
        List<TermLexicon.Term> keep = TermLexicon.hitsKeep(text);
        if (!keep.isEmpty()) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < Math.min(4, keep.size()); i++) {
                if (i > 0) {
                    sb.append(", ");
                }
                sb.append(keep.get(i).surface);
            }
            double conf = Math.min(0.96, keep.size() * 0.035 + 0.86);
            return new JevDecision(p.seq, JevDecision.Type.AMBIGUITY, "term_keep", conf,
                    cfg.ttlAmbiguity, now(), "keep terms: " + sb);
        }
        List<TermLexicon.Term> hits = TermLexicon.hits(text);
        if (!hits.isEmpty()) {
            return new JevDecision(p.seq, JevDecision.Type.AMBIGUITY, "term_glossary", 0.72,
                    cfg.ttlAmbiguity, now(), "glossary: " + hits.get(0).surface + " -> " + hits.get(0).zh);
        }
        if (TermLexicon.hasPronoun(text)) {
            int n = TermLexicon.referentCount(text);
            if (n >= 2) {
                double conf = Math.min(0.82, (n - 1) * 0.06 + 0.56);
                return new JevDecision(p.seq, JevDecision.Type.AMBIGUITY, "clarify", conf,
                        cfg.ttlAmbiguity, now(), "pronoun with " + n + " referents");
            }
        }
        if (TermLexicon.hasAmbiguousWord(text)) {
            return new JevDecision(p.seq, JevDecision.Type.AMBIGUITY, "paraphrase", 0.62,
                    cfg.ttlAmbiguity, now(), "ambiguous lexeme detected");
        }
        return null;
    }

    private JevDecision judgeRisk(AsrPartial p) {
        String text = p.fullText.isEmpty() ? p.text : p.fullText;
        String padded = " " + text.toLowerCase(Locale.ROOT) + " ";
        double risk = 0.0;
        int features = 0;

        for (String n : NEGATION) {
            if (padded.contains(n)) {
                risk += 0.22;
                features++;
                break;
            }
        }
        int digits = 0;
        for (int i = 0; i < text.length(); i++) {
            if (Character.isDigit(text.charAt(i))) {
                digits++;
            }
        }
        if (digits > 0) {
            risk += 0.26;
            features++;
        }
        if (text.matches("(?s).*(\\$\\s?\\d+|\u00A5\\s?\\d+|\\d+\\s?(ms|kg|km|GB|MB|USD|CNY)).*")) {
            risk += 0.2;
            features++;
        }
        if (digits > 0 && text.matches("(?s).*(dollars|dollar|USD|CNY|RMB|euro|\u6b27\u5143|\u7f8e\u5143|\u4eba\u6c11\u5e01|\u4e07\u5143|\\$|\uFFE5).*")) {
            risk += 0.5;
            features++;
        }
        if (padded.contains("%") || padded.contains("percent")) {
            risk += 0.1;
            features++;
        }
        String[] words = text.split("\\s+");
        int caps = 0;
        for (int i = 1; i < words.length; i++) {
            if (words[i].length() > 1 && Character.isUpperCase(words[i].charAt(0))) {
                caps++;
            }
        }
        if (caps >= 1) {
            risk += Math.min(0.24, caps * 0.12);
            features++;
        }
        for (String m : MODAL) {
            if (padded.contains(m)) {
                risk += 0.26;
                features++;
                break;
            }
        }
        if (features == 0) {
            return null;
        }
        double v = Math.min(1.0, risk);
        double conf = Math.min(0.95, features * 0.08 + 0.55);
        return new JevDecision(p.seq, JevDecision.Type.RISK, fmt(v), conf,
                cfg.ttlAmbiguity, now(), "risk features=" + features);
    }

    // ---------------- 校准闭环 ----------------

    /**
     * 复核结果回灌。hit=true 表示该判断事后被证明是对的
     * （放行后人工未改动，或复核被通过）。
     */
    public void observeOutcome(JevDecision.Type type, double conf, boolean hit) {
        calibrator.observe(type, conf, hit);
    }

    public void observeOutcome(List<JevDecision> decisions, boolean hit) {
        if (decisions == null) {
            return;
        }
        for (JevDecision d : decisions) {
            calibrator.observe(d.type, d.confidence, hit);
        }
    }

    // ---------------- 工具 ----------------

    public static int countTokens(String s) {
        if (s == null || s.isEmpty()) {
            return 0;
        }
        int spaces = 0;
        int cjk = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == ' ') {
                spaces++;
            }
            if (c >= 0x4E00 && c <= 0x9FFF) {
                cjk++;
            }
        }
        return cjk > 0 ? Math.max(1, cjk / 2) : spaces + 1;
    }

    static boolean unbalanced(String s) {
        int quote = 0;
        int paren = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '"') {
                quote++;
            }
            if (c == '(' || c == '\uFF08') {
                paren++;
            }
            if (c == ')' || c == '\uFF09') {
                paren--;
            }
        }
        return (quote % 2 == 1) || paren != 0;
    }

    private static double sigmoid(double x) {
        return 1.0 / (1.0 + Math.exp(-x));
    }

    private static String fmt(double d) {
        return String.format(Locale.US, "%.2f", d);
    }

    public static Map<String, Double> langDistribution(String s) {
        return LanguageId.detect(s);
    }

    // ---------------- 指标 ----------------

    public long decisions() {
        return totalDecisions.get();
    }

    public long avgDecisionUs() {
        long n = totalDecisions.get();
        return n == 0 ? 0 : totalUs.get() / n;
    }

    public long expired() {
        return expiredCount.get();
    }

    public List<JevDecision> recent(int n) {
        synchronized (recent) {
            return new ArrayList<JevDecision>(recent.subList(Math.max(0, recent.size() - n), recent.size()));
        }
    }

    public void shutdown() {
        track.shutdownNow();
        sweeper.shutdownNow();
    }
}

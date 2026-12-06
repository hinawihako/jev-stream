package com.jev.stream.context;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 上下文层。
 *
 * 2.1 的"上下文"只有两样东西：Pipeline.turnBuffer（当前话轮的拼接字符串）和
 * Orchestrator.srcBySeq（一个只增不减的 Map）。翻译请求每次只带当前整段原文，
 * 既没有前文话轮，也没有术语表，也不知道自己已经播出过什么，于是：
 *   - 代词、省略成分无法跨句消解
 *   - 同一术语在前后句被译成不同说法
 *   - 增量输出会把已播出的内容重新译一遍甚至改写
 *
 * 这一层负责四件事：
 *   1) 滚动话轮窗口（按条数和字符数双限），供翻译引擎做上文
 *   2) 术语/专名记忆，保证前后一致
 *   3) 指代候选（最近出现的专名与数字），供消解提示
 *   4) 已提交译文前缀记忆，保证增量输出"只追加不改写"
 */
public final class ContextStore {

    public static final class Turn {
        public final String source;
        public final String target;
        public final String lang;
        public final long tsMs;

        public Turn(String source, String target, String lang, long tsMs) {
            this.source = source == null ? "" : source;
            this.target = target == null ? "" : target;
            this.lang = lang == null ? "unknown" : lang;
            this.tsMs = tsMs;
        }
    }

    public static final class Config {
        public int maxTurns = 6;
        public int maxChars = 700;
        public int maxTerms = 64;
        public int maxReferents = 12;
    }

    private final Config cfg;
    private final Deque<Turn> turns = new ArrayDeque<Turn>();
    private final Map<String, String> glossary = new LinkedHashMap<String, String>();
    private final Deque<String> referents = new ArrayDeque<String>();
    private final Set<String> activeTerms = new LinkedHashSet<String>();

    private String lockedLang = null;
    private String curSource = "";       // 当前话轮已确认的源文
    private String curTarget = "";       // 当前话轮已提交的译文
    private String pendingSource = "";   // 已确认但还没翻译的增量
    private long curSeq = 0L;

    public ContextStore() {
        this(new Config());
    }

    public ContextStore(Config cfg) {
        this.cfg = cfg == null ? new Config() : cfg;
    }

    // ---------- 源文侧 ----------

    /** 输入闸门通过的增量进来。delta 是相对已确认源文的新增部分。 */
    public void onSourceDelta(long seq, String delta, String lang) {
        if (delta == null || delta.isEmpty()) {
            return;
        }
        curSeq = seq;
        curSource = join(curSource, delta);
        pendingSource = join(pendingSource, delta);
        if (lang != null && !"unknown".equals(lang)) {
            if (lockedLang == null) {
                lockedLang = lang;
            }
        }
        harvestReferents(delta);
    }

    /** ASR 整段改写时丢弃当前话轮的未提交状态。 */
    public void onRewrite(String newFullSource) {
        curSource = newFullSource == null ? "" : newFullSource;
        pendingSource = curSource;
        curTarget = "";
    }

    /** 取出待翻译的增量，并标记为"已取走"。 */
    public String takePendingSource() {
        String s = pendingSource;
        pendingSource = "";
        return s;
    }

    public String peekPendingSource() {
        return pendingSource;
    }

    public String currentSource() {
        return curSource;
    }

    public long currentSeq() {
        return curSeq;
    }

    // ---------- 译文侧 ----------

    /**
     * 收到新的整句译文候选时，剥掉与已提交译文重复的前缀，
     * 只返回真正需要新播出的部分。保证"只追加不改写"。
     */
    public String incrementalTarget(String fullTarget) {
        if (fullTarget == null || fullTarget.isEmpty()) {
            return "";
        }
        if (curTarget.isEmpty()) {
            return fullTarget;
        }
        if (fullTarget.startsWith(curTarget)) {
            return fullTarget.substring(curTarget.length());
        }
        // 模型换了说法：取最长公共前缀，只播新增，避免推翻已播出内容
        int i = 0;
        int m = Math.min(curTarget.length(), fullTarget.length());
        while (i < m && curTarget.charAt(i) == fullTarget.charAt(i)) {
            i++;
        }
        if (i >= curTarget.length()) {
            return fullTarget.substring(i);
        }
        // 已提交部分被改写：保留已播出内容，只追加剩余
        return fullTarget.length() > i ? fullTarget.substring(i) : "";
    }

    /** 真正播出/上屏后登记。 */
    public void onCommittedTarget(String appended) {
        if (appended == null || appended.isEmpty()) {
            return;
        }
        curTarget = join(curTarget, appended);
    }

    public String committedTarget() {
        return curTarget;
    }

    // ---------- 话轮 ----------

    public void endTurn() {
        if (!curSource.trim().isEmpty()) {
            turns.addLast(new Turn(curSource, curTarget, lockedLang, com.jev.stream.util.Clock.nowMs()));
            trim();
        }
        curSource = "";
        curTarget = "";
        pendingSource = "";
        activeTerms.clear();
    }

    private void trim() {
        while (turns.size() > cfg.maxTurns) {
            turns.removeFirst();
        }
        int chars = 0;
        for (Turn t : turns) {
            chars += t.source.length() + t.target.length();
        }
        while (chars > cfg.maxChars && turns.size() > 1) {
            Turn t = turns.removeFirst();
            chars -= (t.source.length() + t.target.length());
        }
    }

    public List<Turn> turns() {
        return new ArrayList<Turn>(turns);
    }

    public int turnCount() {
        return turns.size();
    }

    /** 给翻译引擎的上文串，形如 "原文 => 译文" 多行。 */
    public String contextBlock(int maxChars) {
        StringBuilder sb = new StringBuilder();
        List<Turn> list = new ArrayList<Turn>(turns);
        for (int i = list.size() - 1; i >= 0; i--) {
            Turn t = list.get(i);
            String line = t.source.trim();
            if (!t.target.trim().isEmpty()) {
                line = line + " => " + t.target.trim();
            }
            if (sb.length() + line.length() + 1 > maxChars) {
                break;
            }
            sb.insert(0, line + "\n");
        }
        if (!curSource.trim().isEmpty()) {
            String cur = curSource.trim();
            if (!curTarget.trim().isEmpty()) {
                cur = cur + " => " + curTarget.trim();
            }
            if (sb.length() + cur.length() <= maxChars) {
                sb.append(cur).append("\n");
            }
        }
        return sb.toString().trim();
    }

    // ---------- 语种 ----------

    public String lockedLang() {
        return lockedLang;
    }

    public void setLockedLang(String lang) {
        if (lang != null && !"unknown".equals(lang)) {
            this.lockedLang = lang;
        }
    }

    // ---------- 术语 ----------

    public void putTerm(String surface, String translation) {
        if (surface == null || surface.trim().isEmpty()) {
            return;
        }
        if (glossary.size() >= cfg.maxTerms && !glossary.containsKey(surface)) {
            // 淘汰最早的
            String first = glossary.keySet().iterator().next();
            glossary.remove(first);
        }
        glossary.put(surface, translation == null ? "" : translation);
        activeTerms.add(surface);
    }

    public Map<String, String> glossary() {
        return new LinkedHashMap<String, String>(glossary);
    }

    public Set<String> activeTerms() {
        return new LinkedHashSet<String>(activeTerms);
    }

    public String glossaryBlock(int maxTerms) {
        StringBuilder sb = new StringBuilder();
        int n = 0;
        for (Map.Entry<String, String> e : glossary.entrySet()) {
            if (n++ >= maxTerms) {
                break;
            }
            if (sb.length() > 0) {
                sb.append("; ");
            }
            sb.append(e.getKey());
            if (e.getValue() != null && !e.getValue().isEmpty()) {
                sb.append("=").append(e.getValue());
            }
        }
        return sb.toString();
    }

    // ---------- 指代候选 ----------

    private void harvestReferents(String s) {
        String[] parts = s.split("[\\s,.;:!?\u3002\uFF0C\uFF01\uFF1F\uFF1B\u3001]+");
        for (String p : parts) {
            if (p.length() < 2) {
                continue;
            }
            boolean cap = Character.isUpperCase(p.charAt(0));
            boolean num = false;
            for (int i = 0; i < p.length(); i++) {
                if (Character.isDigit(p.charAt(i))) {
                    num = true;
                    break;
                }
            }
            if (cap || num) {
                referents.remove(p);
                referents.addLast(p);
                while (referents.size() > cfg.maxReferents) {
                    referents.removeFirst();
                }
            }
        }
    }

    public List<String> referents() {
        return new ArrayList<String>(referents);
    }

    public void reset() {
        turns.clear();
        glossary.clear();
        referents.clear();
        activeTerms.clear();
        lockedLang = null;
        curSource = "";
        curTarget = "";
        pendingSource = "";
        curSeq = 0L;
    }

    private static String join(String a, String b) {
        if (a == null || a.isEmpty()) {
            return b;
        }
        if (b == null || b.isEmpty()) {
            return a;
        }
        char l = a.charAt(a.length() - 1);
        char r = b.charAt(0);
        boolean needSpace = isLatin(l) && isLatin(r);
        return needSpace ? (a + " " + b) : (a + b);
    }

    private static boolean isLatin(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || Character.isDigit(c);
    }
}

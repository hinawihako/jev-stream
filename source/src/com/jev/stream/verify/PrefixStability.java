package com.jev.stream.verify;

/**
 * 稳定前缀判定（前端检验层的核心之一）。
 *
 * 流式 ASR 的 partial 会反复改写尾部。2.1 把每个 partial 的 fullText 整段送翻译，
 * 既浪费又会让已经播出的译文被推翻。这里只认"连续 k 次观测都没变过的前缀"，
 * 下游据此做增量提交，保证已提交内容不会被改写。
 */
public final class PrefixStability {
    private final int k;
    private final String[] hist;
    private int n = 0;
    private String lastStable = "";

    public PrefixStability(int k) {
        this.k = Math.max(2, k);
        this.hist = new String[this.k];
    }

    /** 送入最新 partial，返回当前稳定前缀（单调不回退）。 */
    public String feed(String text) {
        if (text == null) {
            text = "";
        }
        hist[n % k] = text;
        n++;
        if (n < k) {
            return lastStable;
        }
        String common = hist[0];
        for (int i = 1; i < k; i++) {
            common = commonPrefix(common, hist[i]);
        }
        // 若所有观测在公共前缀之后都是边界字符，说明这个词已经说完，不必再回退
        boolean atBoundary = common.length() > 0;
        for (int i = 0; i < k && atBoundary; i++) {
            String h = hist[i];
            if (h.length() > common.length()) {
                char nx = h.charAt(common.length());
                if (!Character.isWhitespace(nx) && !isPunct(nx) && !isCjk(nx)) {
                    atBoundary = false;
                }
            }
        }
        String safe = atBoundary ? common : trimToBoundary(common);
        // 单调：稳定前缀不回退
        if (safe.length() > lastStable.length() && safe.startsWith(safeStartOf(lastStable, safe))) {
            lastStable = safe;
        } else if (safe.length() > lastStable.length()) {
            lastStable = safe;
        }
        return lastStable;
    }

    private static String safeStartOf(String prev, String cur) {
        return prev.length() <= cur.length() ? prev : cur;
    }

    /** 整段改写（ASR 推翻前文）时重置。 */
    public void reset() {
        n = 0;
        lastStable = "";
        for (int i = 0; i < k; i++) {
            hist[i] = null;
        }
    }

    public String stable() {
        return lastStable;
    }

    public static String commonPrefix(String a, String b) {
        if (a == null || b == null) {
            return "";
        }
        int m = Math.min(a.length(), b.length());
        int i = 0;
        while (i < m && a.charAt(i) == b.charAt(i)) {
            i++;
        }
        return a.substring(0, i);
    }

    /**
     * 回退到安全边界：拉丁文字不能切在单词中间；CJK 可以按字切。
     */
    public static String trimToBoundary(String s) {
        if (s == null || s.isEmpty()) {
            return "";
        }
        int end = s.length();
        char last = s.charAt(end - 1);
        if (isCjk(last) || isPunct(last) || Character.isWhitespace(last)) {
            return s;
        }
        int cut = -1;
        for (int i = end - 1; i >= 0; i--) {
            char c = s.charAt(i);
            if (Character.isWhitespace(c) || isPunct(c) || isCjk(c)) {
                cut = i + 1;
                break;
            }
        }
        if (cut <= 0) {
            return "";
        }
        return s.substring(0, cut);
    }

    public static boolean isCjk(char c) {
        return (c >= 0x4E00 && c <= 0x9FFF) || (c >= 0x3040 && c <= 0x30FF)
                || (c >= 0xAC00 && c <= 0xD7AF);
    }

    public static boolean isPunct(char c) {
        return ".,!?;:\u3002\uFF0C\uFF01\uFF1F\uFF1B\uFF1A\u3001\u2026".indexOf(c) >= 0;
    }
}

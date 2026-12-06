package com.jev.stream.mt;

/**
 * OpenAI 兼容的 SSE 增量解析（纯逻辑，可单测）。
 *
 * 2.1 的 HTTP 引擎是非流式：一次 POST 等整句返回，connect 2.5s + read 6s，
 * 最坏单条 8.5 秒，拿不到首 token。流式之后首字可以在几百毫秒内出来。
 */
public final class SseParser {

    public interface Sink {
        void onDelta(String text);

        void onDone();
    }

    private final Sink sink;
    private final StringBuilder acc = new StringBuilder();
    private boolean done = false;

    public SseParser(Sink sink) {
        this.sink = sink;
    }

    /** 逐行喂入 HTTP 响应。 */
    public void feedLine(String line) {
        if (done || line == null) {
            return;
        }
        String s = line.trim();
        if (s.isEmpty()) {
            return;
        }
        if (!s.startsWith("data:")) {
            return;
        }
        String payload = s.substring(5).trim();
        if ("[DONE]".equals(payload)) {
            done = true;
            sink.onDone();
            return;
        }
        String delta = extractDelta(payload);
        if (delta != null && !delta.isEmpty()) {
            acc.append(delta);
            sink.onDelta(delta);
        }
    }

    public String text() {
        return acc.toString();
    }

    public boolean finished() {
        return done;
    }

    /**
     * 从一条 chunk JSON 里取 choices[0].delta.content。
     * 手写而非 org.json，一是避免 Android/JVM 实现差异，二是为了能在纯 JVM 上单测。
     */
    public static String extractDelta(String json) {
        if (json == null) {
            return null;
        }
        int d = json.indexOf("\"delta\"");
        int from = d >= 0 ? d : 0;
        int c = json.indexOf("\"content\"", from);
        if (c < 0) {
            return null;
        }
        int colon = json.indexOf(':', c + 9);
        if (colon < 0) {
            return null;
        }
        int i = colon + 1;
        while (i < json.length() && Character.isWhitespace(json.charAt(i))) {
            i++;
        }
        if (i >= json.length()) {
            return null;
        }
        if (json.startsWith("null", i)) {
            return null;
        }
        if (json.charAt(i) != '"') {
            return null;
        }
        i++;
        StringBuilder sb = new StringBuilder();
        while (i < json.length()) {
            char ch = json.charAt(i);
            if (ch == '\\') {
                if (i + 1 >= json.length()) {
                    break;
                }
                char n = json.charAt(i + 1);
                switch (n) {
                    case 'n':
                        sb.append('\n');
                        i += 2;
                        break;
                    case 'r':
                        i += 2;
                        break;
                    case 't':
                        sb.append('\t');
                        i += 2;
                        break;
                    case '"':
                        sb.append('"');
                        i += 2;
                        break;
                    case '\\':
                        sb.append('\\');
                        i += 2;
                        break;
                    case '/':
                        sb.append('/');
                        i += 2;
                        break;
                    case 'u':
                        if (i + 5 < json.length()) {
                            try {
                                sb.append((char) Integer.parseInt(json.substring(i + 2, i + 6), 16));
                            } catch (NumberFormatException ignored) {
                            }
                            i += 6;
                        } else {
                            i = json.length();
                        }
                        break;
                    default:
                        sb.append(n);
                        i += 2;
                        break;
                }
            } else if (ch == '"') {
                break;
            } else {
                sb.append(ch);
                i++;
            }
        }
        return sb.toString();
    }

    /** 非流式响应里取 choices[0].message.content。 */
    public static String extractMessage(String json) {
        if (json == null) {
            return "";
        }
        int m = json.indexOf("\"message\"");
        if (m < 0) {
            return "";
        }
        String s = extractDelta(json.substring(m));
        return s == null ? "" : s;
    }
}

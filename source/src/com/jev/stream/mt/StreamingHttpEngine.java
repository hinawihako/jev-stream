package com.jev.stream.mt;

import com.jev.stream.model.AsrPartial;
import com.jev.stream.model.MtCandidate;
import com.jev.stream.util.Clock;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * OpenAI 兼容的流式翻译引擎，替代 2.1 的 HttpTranslationEngine。
 *
 * 相对 2.1 的改动：
 *  1) stream=true，首字可用（2.1 非流式，connect 2.5s + read 6s，最坏 8.5 秒才出一条）；
 *  2) 目标语言不再写死 Simplified Chinese；
 *  3) 带上下文层的前文与术语表；
 *  4) 失败不再把"[翻译服务不可用] 原文"当成译文返回，改为空文本 + error 标记，
 *     由门控按低置信处理，绝不会被念出来；
 *  5) backScore 不再硬编码 0.72——没做回译就如实给 0，并把 prefixConsistent 置真，
 *     让 MtCandidate.quality() 不再被假指标抬高。
 */
public class StreamingHttpEngine implements TranslationEngine {

    public interface DeltaSink {
        void onDelta(long seq, String delta);
    }

    private final String base;
    private final String key;
    private final String model;
    private final boolean streaming;
    private final ExecutorService pool;
    private final AtomicInteger inflight = new AtomicInteger();
    private volatile DeltaSink deltaSink;
    private volatile String lastError = "";

    public StreamingHttpEngine(String base, String key, String model, boolean streaming) {
        this.base = trimSlash(base);
        this.key = key;
        this.model = model;
        this.streaming = streaming;
        this.pool = Executors.newFixedThreadPool(2, new ThreadFactory() {
            @Override
            public Thread newThread(Runnable r) {
                Thread t = new Thread(r, "mt-stream");
                t.setDaemon(true);
                return t;
            }
        });
    }

    public void setDeltaSink(DeltaSink s) {
        this.deltaSink = s;
    }

    public String lastError() {
        return lastError;
    }

    public int inflight() {
        return inflight.get();
    }

    @Override
    public String name() {
        return "HTTP " + (streaming ? "stream" : "block") + " ("
                + (model == null || model.isEmpty() ? "default" : model) + ")";
    }

    @Override
    public void translate(final AsrPartial p, final TranslationConstraints c, final Callback cb) {
        pool.execute(new Runnable() {
            @Override
            public void run() {
                inflight.incrementAndGet();
                long t0 = Clock.nowMs();
                try {
                    MtCandidate r = call(p, c, t0);
                    cb.onResult(r);
                } catch (Throwable e) {
                    lastError = e.getClass().getSimpleName()
                            + (e.getMessage() == null ? "" : (": " + e.getMessage()));
                    MtCandidate bad = new MtCandidate(p.seq, "", 0.05,
                            Clock.nowMs(), Clock.nowMs() - t0);
                    bad.backScore = 0.0;
                    bad.termScore = 0.0;
                    bad.prefixConsistent = false;
                    bad.variant = "error";
                    cb.onResult(bad);
                } finally {
                    inflight.decrementAndGet();
                }
            }
        });
    }

    private MtCandidate call(AsrPartial p, TranslationConstraints c, long t0) throws Exception {
        String fragment = p.text == null || p.text.trim().isEmpty() ? p.fullText : p.text;
        String body = buildBody(c, fragment);

        HttpURLConnection conn = (HttpURLConnection) new URL(base + "/chat/completions").openConnection();
        conn.setConnectTimeout(2000);
        conn.setReadTimeout(streaming ? 15000 : 8000);
        conn.setRequestMethod("POST");
        conn.setRequestProperty("Content-Type", "application/json");
        if (streaming) {
            conn.setRequestProperty("Accept", "text/event-stream");
        }
        if (key != null && !key.isEmpty()) {
            conn.setRequestProperty("Authorization", "Bearer " + key);
        }
        conn.setDoOutput(true);
        OutputStream os = conn.getOutputStream();
        os.write(body.getBytes("UTF-8"));
        os.flush();
        os.close();

        int code = conn.getResponseCode();
        BufferedReader br = new BufferedReader(new InputStreamReader(
                code >= 400 ? conn.getErrorStream() : conn.getInputStream(), "UTF-8"));
        try {
            if (code >= 400) {
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = br.readLine()) != null) {
                    sb.append(line);
                }
                throw new IllegalStateException("HTTP " + code + ": " + sb);
            }
            final StringBuilder full = new StringBuilder();
            final long[] firstDeltaAt = {-1L};
            if (streaming) {
                final long seq = p.seq;
                SseParser parser = new SseParser(new SseParser.Sink() {
                    @Override
                    public void onDelta(String text) {
                        if (firstDeltaAt[0] < 0) {
                            firstDeltaAt[0] = Clock.nowMs();
                        }
                        full.append(text);
                        DeltaSink s = deltaSink;
                        if (s != null) {
                            s.onDelta(seq, text);
                        }
                    }

                    @Override
                    public void onDone() {
                    }
                });
                String line;
                while ((line = br.readLine()) != null) {
                    parser.feedLine(line);
                    if (parser.finished()) {
                        break;
                    }
                }
            } else {
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = br.readLine()) != null) {
                    sb.append(line);
                }
                full.append(SseParser.extractMessage(sb.toString()));
            }

            String text = full.toString().trim();
            double termScore = termScore(text, c);
            double conf = text.isEmpty() ? 0.1 : Math.min(0.95, 0.72 + 0.2 * termScore);
            MtCandidate m = new MtCandidate(p.seq, text, conf, Clock.nowMs(), Clock.nowMs() - t0);
            m.variant = streaming ? "http-stream" : "http-block";
            m.termScore = termScore;
            // 没做回译就不要伪造 backScore（2.1 硬编码 0.72，占 quality() 的 0.25 权重）
            m.backScore = 0.0;
            m.flushed = c.flush;
            return m;
        } finally {
            try {
                br.close();
            } catch (Throwable ignored) {
            }
        }
    }

    private double termScore(String text, TranslationConstraints c) {
        if (c.lockedTerms.isEmpty()) {
            return 1.0;
        }
        String low = text.toLowerCase();
        int hit = 0;
        for (String t : c.lockedTerms) {
            if (low.contains(t.toLowerCase())) {
                hit++;
            }
        }
        return 0.5 + 0.5 * ((double) hit / (double) c.lockedTerms.size());
    }

    String buildBody(TranslationConstraints c, String fragment) {
        StringBuilder sb = new StringBuilder();
        sb.append('{');
        sb.append("\"model\":\"").append(esc(model == null || model.isEmpty() ? "gpt-4o-mini" : model)).append("\",");
        sb.append("\"temperature\":0.2,");
        if (streaming) {
            sb.append("\"stream\":true,");
        }
        sb.append("\"messages\":[");
        sb.append("{\"role\":\"system\",\"content\":\"").append(esc(PromptBuilder.system(c))).append("\"},");
        sb.append("{\"role\":\"user\",\"content\":\"").append(esc(PromptBuilder.user(fragment))).append("\"}");
        sb.append("]}");
        return sb.toString();
    }

    static String esc(String s) {
        if (s == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"':
                    sb.append("\\\"");
                    break;
                case '\\':
                    sb.append("\\\\");
                    break;
                case '\n':
                    sb.append("\\n");
                    break;
                case '\r':
                    break;
                case '\t':
                    sb.append("\\t");
                    break;
                default:
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                    break;
            }
        }
        return sb.toString();
    }

    private static String trimSlash(String s) {
        if (s == null) {
            return "";
        }
        return s.endsWith("/") ? s.substring(0, s.length() - 1) : s;
    }
}

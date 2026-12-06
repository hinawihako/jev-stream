package com.jev.stream.output;

import com.jev.stream.metrics.Metrics;
import com.jev.stream.model.GateResult;
import com.jev.stream.model.OutputItem;
import com.jev.stream.util.Clock;

/**
 * 输出路由 v2。
 *
 * 2.1 的 route() 在 AUDIO 分支用 detectLang(译文) 猜语种，忽略配置里的 ttsLang；
 * 复核结果也没有回灌给 JEV 校准器。这里两处都修掉，并把复核结论通过
 * ReviewOutcome 回调交给编排层。
 */
public class OutputRouter {

    public interface Listener {
        void onBuffered(long seq, String text);

        void onReviewQueued(ReviewQueue.Item item);

        void onSpoken(long seq, String text);

        void onSubtitle(long seq, String text, String source, GateResult gate, boolean pending);

        void onTtsMissing(String lang);
    }

    public interface ReviewOutcome {
        /** approvedAsIs=true 表示译文未被人工改动。 */
        void onReviewResolved(long seq, boolean approvedAsIs);
    }

    private final TtsSink tts;
    private final ReviewQueue review;
    private final Metrics metrics;
    private volatile Listener listener;
    private volatile ReviewOutcome outcome;
    private volatile String ttsLang = "zh";

    public OutputRouter(TtsSink tts, ReviewQueue review, Metrics metrics) {
        this.tts = tts;
        this.review = review;
        this.metrics = metrics;
    }

    public void setListener(Listener l) {
        this.listener = l;
    }

    public void setReviewOutcome(ReviewOutcome o) {
        this.outcome = o;
    }

    public void setTtsLang(String lang) {
        this.ttsLang = lang;
        if (tts != null) {
            tts.setLang(lang);
        }
    }

    public ReviewQueue reviewQueue() {
        return review;
    }

    public void route(OutputItem item) {
        switch (item.kind) {
            case AUDIO: {
                boolean spoken = false;
                if (tts != null) {
                    // 语种以配置为准，不再按字符数猜
                    tts.setLang(ttsLang);
                    spoken = tts.speak(item.seq, item.text, Clock.nowMs() - item.endToEndMs);
                    if (!spoken) {
                        metrics.recordTtsDropped();
                    }
                }
                Listener l = listener;
                if (l != null) {
                    l.onSubtitle(item.seq, item.text, item.sourceText, item.gate, false);
                    if (spoken) {
                        l.onSpoken(item.seq, item.text);
                    }
                }
                break;
            }
            case SUBTITLE: {
                Listener l = listener;
                if (l != null) {
                    l.onSubtitle(item.seq, item.text, item.sourceText, item.gate, false);
                }
                break;
            }
            case BUFFER: {
                Listener l = listener;
                if (l != null) {
                    l.onBuffered(item.seq, item.text);
                    l.onSubtitle(item.seq, item.text, item.sourceText, item.gate, true);
                }
                break;
            }
            default: {
                ReviewQueue.Item it = review.add(item.seq, item.sourceText, item.text,
                        item.gate.score, item.gate.reason);
                metrics.recordReview();
                Listener l = listener;
                if (l != null) {
                    l.onReviewQueued(it);
                }
                break;
            }
        }
    }

    public void approve(long id) {
        ReviewQueue.Item it = review.resolve(id, "approve", null);
        if (it == null) {
            return;
        }
        metrics.recordTakeover();
        if (tts != null) {
            tts.setLang(ttsLang);
            tts.speak(it.seq, it.candidate, Clock.nowMs());
        }
        Listener l = listener;
        if (l != null) {
            l.onSubtitle(it.seq, it.candidate, it.source, null, false);
        }
        ReviewOutcome o = outcome;
        if (o != null) {
            o.onReviewResolved(it.seq, true);   // 原样通过 → JEV 当初判低置信其实判错了
        }
    }

    public void edit(long id, String newText) {
        ReviewQueue.Item it = review.resolve(id, "edit", newText);
        if (it == null) {
            return;
        }
        metrics.recordTakeover();
        if (tts != null) {
            tts.setLang(ttsLang);
            tts.speak(it.seq, it.candidate, Clock.nowMs());
        }
        Listener l = listener;
        if (l != null) {
            l.onSubtitle(it.seq, it.candidate, it.source, null, false);
        }
        ReviewOutcome o = outcome;
        if (o != null) {
            o.onReviewResolved(it.seq, false);  // 被改动 → 低置信判断是对的
        }
    }

    public void reject(long id) {
        ReviewQueue.Item it = review.resolve(id, "rejected", null);
        if (it == null) {
            return;
        }
        metrics.recordTakeover();
        ReviewOutcome o = outcome;
        if (o != null) {
            o.onReviewResolved(it.seq, false);
        }
    }
}

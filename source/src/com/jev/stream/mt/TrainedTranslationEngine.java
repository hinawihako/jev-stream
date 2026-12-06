package com.jev.stream.mt;

import android.content.Context;
import android.os.SystemClock;
import com.jev.stream.model.AsrPartial;
import com.jev.stream.model.MtCandidate;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;

/* JADX INFO: loaded from: classes.dex */
public class TrainedTranslationEngine implements TranslationEngine {
    private final TrainedModel model;
    private final ExecutorService pool = Executors.newFixedThreadPool(2, new ThreadFactory() { // from class: com.jev.stream.mt.TrainedTranslationEngine$$ExternalSyntheticLambda0
        @Override // java.util.concurrent.ThreadFactory
        public final Thread newThread(Runnable runnable) {
            return TrainedTranslationEngine.lambda$new$0(runnable);
        }
    });
    private final Random rnd = new Random(11);
    private final Map<String, String[]> tech;

    static /* synthetic */ Thread lambda$new$0(Runnable runnable) {
        return new Thread(runnable, "mt-trained");
    }

    public TrainedTranslationEngine(Context context) {
        TrainedModel trainedModel = TrainedModel.get();
        this.model = trainedModel;
        this.tech = new LinkedHashMap();
        seedTech();
        trainedModel.loadAsync(context.getApplicationContext());
    }

    private void seedTech() {
        pair("okay let's start with the latency review", "好，我们从延迟复盘开始。", "சரி, தாமதம் மீளாய்வில் தொடங்குவோம்.");
        pair("the pipeline is stable now", "管线现在稳定了，", "குழாய் இப்போது நிலையானது,");
        pair("but the p95 latency spikes at peak hours", "但 P95 延迟在高峰时段会飙升。", "ஆனால் உச்ச நேரங்களில் P95 தாமதம் அதிகரிக்கிறது.");
        pair("we should keep JEV as a decision copilot, not a generator", "我们应该把 JEV 保留为决策副驾，而不是生成器。", "JEV-ஐ முடிவு துணை என வைத்திருக்க வேண்டும்.");
        pair("it needs to stay under 800 milliseconds", "它必须保持在 800 毫秒以内。", "இது 800 மில்லி வினாடிக்குள் இருக்க வேண்டும்.");
        pair("can we ship the rollout next week", "我们下周能上线吗？", "அடுத்த வாரம் வெளியிட முடியுமா?");
        pair("let me switch to tamil for the next part", "接下来这段我换成泰米尔语。", "அடுத்த பகுதிக்கு தமிழுக்கு மாறுகிறேன்.");
        pair("இந்த மொழி மாற்றம் சரியாக வேலை செய்கிறதா", "这个语言切换工作正常吗？", "இந்த மொழி மாற்றம் சரியாக வேலை செய்கிறதா?");
        pair("yes the gate is passing it now", "是的，门控现在已经放行了。", "ஆம், நுழைவாயில் இப்போது அனுமதிக்கிறது.");
        pair("please keep the term wait-k exactly as it is", "请把 Wait-k 这个术语原样保留。", "Wait-k என்ற சொல்லை அப்படியே வைத்திருங்கள்.");
        pair("the api must not drop below 99.9 percent availability", "API 的可用性不得低于 99.9%。", "API கிடைப்புத்திறன் 99.9 சதவீதத்திற்கு கீழ் வரக்கூடாது.");
        pair("it should be fine but check the sla with the bank", "应该没问题，但要跟银行确认 SLA。", "பிரச்சனை இருக்காது, ஆனால் வங்கியுடன் SLA-ஐ சரிபார்க்கவும்.");
        pair("the charge for the bridge project is 1,250,000 dollars", "桥梁项目的费用是 1,250,000 美元。", "பாலம் திட்டத்தின் கட்டணம் 1,250,000 டாலர்.");
        pair("actually i mean the bank transfer fee not the project", "其实我指的是银行转账手续费，不是项目款。", "உண்மையில் வங்கி பணப்பரிமாற்ற கட்டணம்.");
        pair("let's confirm the numbers before we sign the contract", "签合同之前我们先核对数字。", "ஒப்பந்தத்தில் கையெழுத்திடும் முன் எண்களை உறுதிப்படுத்துவோம்.");
    }

    private void pair(String str, String str2, String str3) {
        this.tech.put(normalize(str), new String[]{str2, str3});
    }

    @Override // com.jev.stream.mt.TranslationEngine
    public String name() {
        return this.model.isReady() ? "Trained NMT-lite" : "Training model…";
    }

    @Override // com.jev.stream.mt.TranslationEngine
    public void translate(final AsrPartial asrPartial, TranslationConstraints translationConstraints, final TranslationEngine.Callback callback) {
        final TranslationConstraints translationConstraintsCopy = translationConstraints.copy();
        final String strTrim = asrPartial.fullText.trim();
        this.pool.execute(new Runnable() { // from class: com.jev.stream.mt.TrainedTranslationEngine$$ExternalSyntheticLambda1
            @Override // java.lang.Runnable
            public final void run() {
                lambda$translate$0$com_jev_stream_mt_TrainedTranslationEngine(strTrim, asrPartial, translationConstraintsCopy, callback);
            }
        });
    }

    /* synthetic */ void lambda$translate$0$com_jev_stream_mt_TrainedTranslationEngine(String str, AsrPartial asrPartial, TranslationConstraints translationConstraints, TranslationEngine.Callback callback) {
        MtCandidate mtCandidateBuild;
        long jElapsedRealtime = SystemClock.elapsedRealtime();
        sleep(this.rnd.nextInt(90) + 45 + Math.min(80, str.length() * 2));
        try {
            mtCandidateBuild = build(asrPartial, str, translationConstraints);
        } catch (Throwable unused) {
            MtCandidate mtCandidate = new MtCandidate(asrPartial.seq, str, 0.2d, SystemClock.elapsedRealtime(), 0L);
            mtCandidate.backScore = 0.1d;
            mtCandidateBuild = mtCandidate;
        }
        mtCandidateBuild.latencyMs = SystemClock.elapsedRealtime() - jElapsedRealtime;
        mtCandidateBuild.emittedAtMs = SystemClock.elapsedRealtime();
        callback.onResult(mtCandidateBuild);
    }

    private MtCandidate build(AsrPartial asrPartial, String str, TranslationConstraints translationConstraints) {
        double dMax;
        String str2;
        String string;
        Object obj = "ta".equals(translationConstraints.targetLang) ? "ta" : "zh";
        boolean z = translationConstraints.flush;
        if (translationConstraints.identity) {
            MtCandidate mtCandidate = new MtCandidate(asrPartial.seq, str, 0.93d, SystemClock.elapsedRealtime(), 0L);
            mtCandidate.variant = "identity";
            mtCandidate.flushed = translationConstraints.flush;
            mtCandidate.backScore = 0.9d;
            mtCandidate.termScore = 1.0d;
            return mtCandidate;
        }
        TechMatch techMatch = techMatch(str);
        if (techMatch == null) {
            dMax = 0.2d;
            str2 = "none";
            string = null;
        } else {
            string = "ta".equals(obj) ? techMatch.ta : techMatch.zh;
            if (!techMatch.complete && !z) {
                string = trimToClause(string, techMatch.ratio);
            }
            dMax = techMatch.complete ? 0.93d : 0.84d + (techMatch.ratio * 0.07d);
            str2 = "tech-memory";
        }
        if (string == null && this.model.isReady()) {
            TrainedModelCore.Match matchSearch = this.model.search(str);
            TrainedModelCore.Match match = (matchSearch == null || z || matchSearch.exact) ? matchSearch : null;
            if (match != null) {
                string = match.tgt;
                if (!z && !match.exact) {
                    string = trimToClause(string, 0.92d);
                }
                dMax = Math.min(0.94d, (match.score * 0.42d) + 0.52d + (match.exact ? 0.05d : 0.0d));
                str2 = match.exact ? "tm-exact" : "tm-fuzzy";
            }
        }
        if (string == null && this.model.isReady() && "zh".equals(obj)) {
            TrainedModelCore.Decoded decodedDecode = this.model.decode(str);
            string = decodedDecode.text;
            dMax = decodedDecode.confidence;
            str2 = "phrase";
        }
        if (string == null) {
            dMax = this.model.isReady() ? 0.22d : 0.18d;
            str2 = "passthrough";
            string = str;
        }
        if ("keep".equals(translationConstraints.termPolicy) && translationConstraints.lockedTerms != null && !translationConstraints.lockedTerms.isEmpty()) {
            Iterator<String> it = translationConstraints.lockedTerms.iterator();
            boolean z2 = true;
            while (it.hasNext()) {
                if (!string.toLowerCase(Locale.ROOT).contains(it.next().toLowerCase(Locale.ROOT))) {
                    z2 = false;
                }
            }
            if (!z2) {
                StringBuilder sb = new StringBuilder(string);
                for (String str3 : translationConstraints.lockedTerms) {
                    sb.append("（");
                    sb.append(str3);
                    sb.append("）");
                }
                string = sb.toString();
            }
            dMax = Math.min(0.97d, dMax + 0.02d);
        }
        if (translationConstraints.clarify) {
            string = string + "（指代待确认）";
            dMax = Math.max(0.24d, dMax - 0.16d);
        }
        String str4 = string;
        double d = dMax;
        MtCandidate mtCandidate2 = new MtCandidate(asrPartial.seq, str4, d, SystemClock.elapsedRealtime(), 0L);
        mtCandidate2.variant = str2;
        mtCandidate2.flushed = translationConstraints.flush;
        mtCandidate2.backTranslation = this.model.isReady() ? this.model.backTranslate(str4) : "";
        mtCandidate2.backScore = Math.max(jaccard(normalize(str), normalize(mtCandidate2.backTranslation)), memoryBackProxy(str2, d));
        mtCandidate2.termScore = termConsistency(str, str4, translationConstraints);
        return mtCandidate2;
    }

    private static double memoryBackProxy(String str, double d) {
        if ("tech-memory".equals(str) || "tm-exact".equals(str)) {
            return 0.82d;
        }
        if ("tm-fuzzy".equals(str)) {
            return Math.max(0.35d, d * 0.8d);
        }
        return 0.2d;
    }

    private double termConsistency(String str, String str2, TranslationConstraints translationConstraints) {
        List<TermLexicon.Term> listHits = TermLexicon.hits(str);
        if (listHits.isEmpty()) {
            return 1.0d;
        }
        int i = 0;
        for (TermLexicon.Term term : listHits) {
            String str3 = "ta".equals(translationConstraints.targetLang) ? term.ta : term.zh;
            if ("keep".equals(translationConstraints.termPolicy)) {
                str3 = term.surface;
            }
            String lowerCase = str2.toLowerCase(Locale.ROOT);
            if (lowerCase.contains(str3.toLowerCase(Locale.ROOT)) || lowerCase.contains(term.surface.toLowerCase(Locale.ROOT))) {
                i++;
            }
        }
        return ((double) i) / ((double) listHits.size());
    }

    private static class TechMatch {
        boolean complete;
        double ratio;
        String ta;
        String zh;

        private TechMatch() {
        }
    }

    private TechMatch techMatch(String str) {
        String strNormalize = normalize(str);
        if (strNormalize.isEmpty()) {
            return null;
        }
        int length = -1;
        TechMatch techMatch = null;
        for (Map.Entry<String, String[]> entry : this.tech.entrySet()) {
            String key = entry.getKey();
            if (key.equals(strNormalize)) {
                TechMatch techMatch2 = new TechMatch();
                techMatch2.zh = entry.getValue()[0];
                techMatch2.ta = entry.getValue()[1];
                techMatch2.ratio = 1.0d;
                techMatch2.complete = true;
                return techMatch2;
            }
            if (key.startsWith(strNormalize) && strNormalize.length() > length) {
                length = strNormalize.length();
                techMatch = new TechMatch();
                techMatch.zh = entry.getValue()[0];
                techMatch.ta = entry.getValue()[1];
                techMatch.ratio = Math.min(0.95d, (((double) Math.max(1, strNormalize.split(" ").length)) / ((double) key.split(" ").length)) * 1.15d);
                techMatch.complete = false;
            }
        }
        return techMatch;
    }

    private String trimToClause(String str, double d) {
        if (str == null) {
            return "";
        }
        int iFloor = (int) Math.floor(((double) str.length()) * d);
        for (int iMin = Math.min(iFloor, str.length() - 1); iMin > 0; iMin--) {
            if ("，,。；;、".indexOf(str.charAt(iMin)) >= 0) {
                return str.substring(0, iMin + 1);
            }
        }
        return str.substring(0, Math.min(iFloor, str.length()));
    }

    private static String normalize(String str) {
        if (str == null) {
            return "";
        }
        return str.toLowerCase(Locale.ROOT).replaceAll("[\\p{Punct}]+", " ").replaceAll("\\s+", " ").trim();
    }

    private static double jaccard(String str, String str2) {
        if (!str.isEmpty() && !str2.isEmpty()) {
            HashSet hashSet = new HashSet(Arrays.asList(str.split(" ")));
            HashSet hashSet2 = new HashSet(Arrays.asList(str2.split(" ")));
            hashSet.remove("");
            hashSet2.remove("");
            if (!hashSet.isEmpty() && !hashSet2.isEmpty()) {
                Iterator it = hashSet.iterator();
                int i = 0;
                while (it.hasNext()) {
                    if (hashSet2.contains((String) it.next())) {
                        i++;
                    }
                }
                return ((double) i) / ((double) ((hashSet.size() + hashSet2.size()) - i));
            }
        }
        return 0.0d;
    }

    private static void sleep(long j) {
        try {
            Thread.sleep(j);
        } catch (InterruptedException unused) {
        }
    }
}

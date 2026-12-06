package com.jev.stream.mt;

import android.os.SystemClock;
import com.jev.stream.model.AsrPartial;
import com.jev.stream.model.MtCandidate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;

/* JADX INFO: loaded from: classes.dex */
public class DemoTranslationEngine implements TranslationEngine {
    private final ExecutorService pool = Executors.newFixedThreadPool(2, new ThreadFactory() { // from class: com.jev.stream.mt.DemoTranslationEngine$$ExternalSyntheticLambda0
        @Override // java.util.concurrent.ThreadFactory
        public final Thread newThread(Runnable runnable) {
            return DemoTranslationEngine.lambda$new$0(runnable);
        }
    });
    private final Random rnd = new Random(7);
    private final Map<String, String[]> memory = new LinkedHashMap();
    private final Map<String, String> enZh = new HashMap();
    private final Map<String, String> enTa = new HashMap();
    private final Map<String, String> taZh = new HashMap();

    static /* synthetic */ Thread lambda$new$0(Runnable runnable) {
        Thread thread = new Thread(runnable, "mt-track");
        thread.setPriority(5);
        return thread;
    }

    public DemoTranslationEngine() {
        seedMemory();
        seedLexicon();
    }

    @Override // com.jev.stream.mt.TranslationEngine
    public String name() {
        return "Demo NMT (offline)";
    }

    private void seedMemory() {
        pair("okay let's start with the latency review", "好，我们从延迟复盘开始。", "சரி, தாமதம் மீளாய்வில் தொடங்குவோம்.");
        pair("the pipeline is stable now", "管线现在稳定了，", "குழாய் இப்போது நிலையானது,");
        pair("but the p95 latency spikes at peak hours", "但 P95 延迟在高峰时段会飙升。", "ஆனால் உச்ச நேரங்களில் P95 தாமதம் அதிகரிக்கிறது.");
        pair("we should keep JEV as a decision copilot, not a generator", "我们应该把 JEV 保留为决策副驾，而不是生成器。", "JEV-ஐ முடிவு துணை என வைத்திருக்க வேண்டும், உருவாக்கி அல்ல.");
        pair("it needs to stay under 800 milliseconds", "它必须保持在 800 毫秒以内。", "இது 800 மில்லி வினாடிக்குள் இருக்க வேண்டும்.");
        pair("can we ship the rollout next week", "我们下周能上线吗？", "அடுத்த வாரம் வெளியிட முடியுமா?");
        pair("let me switch to tamil for the next part", "接下来这段我换成泰米尔语。", "அடுத்த பகுதிக்கு தமிழுக்கு மாறுகிறேன்.");
        pair("இந்த மொழி மாற்றம் சரியாக வேலை செய்கிறதா", "这个语言切换工作正常吗？", "இந்த மொழி மாற்றம் சரியாக வேலை செய்கிறதா?");
        pair("yes the gate is passing it now", "是的，门控现在已经放行了。", "ஆம், நுழைவாயில் இப்போது அனுமதிக்கிறது.");
        pair("please keep the term wait-k exactly as it is", "请把 Wait-k 这个术语原样保留。", "Wait-k என்ற சொல்லை அப்படியே வைத்திருங்கள்.");
        pair("the api must not drop below 99.9 percent availability", "API 的可用性不得低于 99.9%。", "API கிடைப்புத்திறன் 99.9 சதவீதத்திற்கு கீழ் வரக்கூடாது.");
        pair("it should be fine but check the sla with the bank", "应该没问题，但要跟银行确认 SLA。", "பிரச்சனை இருக்காது, ஆனால் வங்கியுடன் SLA-ஐ சரிபார்க்கவும்.");
        pair("the charge for the bridge project is 1,250,000 dollars", "桥梁项目的费用是 1,250,000 美元。", "பாலம் திட்டத்தின் கட்டணம் 1,250,000 டாலர்.");
        pair("actually i mean the bank transfer fee not the project", "其实我指的是银行转账手续费，不是项目款。", "உண்மையில் வங்கி பணப்பரிமாற்ற கட்டணம், திட்டம் அல்ல.");
        pair("let's confirm the numbers before we sign the contract", "签合同之前我们先核对数字。", "ஒப்பந்தத்தில் கையெழுத்திடும் முன் எண்களை உறுதிப்படுத்துவோம்.");
    }

    private void pair(String str, String str2, String str3) {
        this.memory.put(normalize(str), new String[]{str2, str3});
    }

    private void seedLexicon() {
        addEnZh("the", "");
        addEnZh("a", "");
        addEnZh("is", "是");
        addEnZh("are", "是");
        addEnZh("now", "现在");
        addEnZh("but", "但是");
        addEnZh("and", "并且");
        addEnZh("we", "我们");
        addEnZh("should", "应该");
        addEnZh("keep", "保留");
        addEnZh("decision", "决策");
        addEnZh("pipeline", "管线");
        addEnZh("latency", "延迟");
        addEnZh("stable", "稳定");
        addEnZh("peak", "高峰");
        addEnZh("hours", "时段");
        addEnZh("user", "用户");
        addEnZh("report", "报告");
        addEnZh("issue", "问题");
        addEnZh("fix", "修复");
        addEnZh("tomorrow", "明天");
        addEnZh("meeting", "会议");
        addEnZh("room", "会议室");
        addEnZh("contract", "合同");
        addEnZh("sign", "签署");
        addEnZh("team", "团队");
        addEnZh("need", "需要");
        addEnZh("more", "更多");
        addEnZh("time", "时间");
        addEnZh("budget", "预算");
        addEnZh("approve", "批准");
        addEnZh("check", "检查");
        addEnZh("quality", "质量");
        addEnZh("good", "好");
        addEnZh("bad", "差");
        addEnZh("very", "很");
        addEnTa("the", "");
        addEnTa("is", "ஆகும்");
        addEnTa("we", "நாங்கள்");
        addEnTa("latency", "தாமதம்");
        addEnTa("pipeline", "குழாய்");
        addEnTa("now", "இப்போது");
        addEnTa("but", "ஆனால்");
        addEnTa("and", "மற்றும்");
        addEnTa("stable", "நிலையானது");
        addEnTa("gate", "நுழைவாயில்");
        addEnTa("language", "மொழி");
        addEnTa("tamil", "தமிழ்");
        addEnTa("next", "அடுத்த");
        addEnTa("part", "பகுதி");
        addEnTa("please", "தயவுசெய்து");
        addEnTa("time", "நேரம்");
        addEnTa("team", "குழு");
        addEnTa("problem", "பிரச்சனை");
        addEnTa("solution", "தீர்வு");
        addEnTa("good", "நல்ல");
        addEnTa("very", "மிக");
        addEnTa("fast", "வேகமாக");
        addEnTa("slow", "மெதுவாக");
        addEnTa("i", "நான்");
        addEnTa("you", "நீங்கள்");
        this.taZh.put("இந்த", "这个");
        this.taZh.put("மொழி", "语言");
        this.taZh.put("மாற்றம்", "切换");
        this.taZh.put("சரியாக", "正常地");
        this.taZh.put("வேலை", "工作");
        this.taZh.put("செய்கிறதா", "在做吗");
        this.taZh.put("ஆம்", "是的");
        this.taZh.put("நுழைவாயில்", "门控");
        this.taZh.put("இப்போது", "现在");
        this.taZh.put("அனுமதிக்கிறது", "放行");
    }

    private void addEnZh(String str, String str2) {
        this.enZh.put(str, str2);
    }

    private void addEnTa(String str, String str2) {
        this.enTa.put(str, str2);
    }

    @Override // com.jev.stream.mt.TranslationEngine
    public void translate(final AsrPartial asrPartial, TranslationConstraints translationConstraints, final TranslationEngine.Callback callback) {
        final TranslationConstraints translationConstraintsCopy = translationConstraints.copy();
        final String strTrim = asrPartial.fullText.trim();
        this.pool.execute(new Runnable() { // from class: com.jev.stream.mt.DemoTranslationEngine$$ExternalSyntheticLambda1
            @Override // java.lang.Runnable
            public final void run() {
                lambda$translate$0$com_jev_stream_mt_DemoTranslationEngine(strTrim, asrPartial, translationConstraintsCopy, callback);
            }
        });
    }

    /* JADX WARN: Unreachable blocks removed: 1, instructions: 1 */
    /* synthetic */ void lambda$translate$0$com_jev_stream_mt_DemoTranslationEngine(String str, AsrPartial asrPartial, TranslationConstraints translationConstraints, TranslationEngine.Callback callback) {
        long jElapsedRealtime = SystemClock.elapsedRealtime();
        sleep(Math.min(120, str.length() * 3) + 55 + this.rnd.nextInt(70));
        try {
            MtCandidate mtCandidateBuildCandidate = buildCandidate(asrPartial, str, translationConstraints, "greedy", false);
            MtCandidate mtCandidateBuildCandidate2 = buildCandidate(asrPartial, str, translationConstraints, "restrained", true);
            if (needsRestraint(translationConstraints) && mtCandidateBuildCandidate2.quality() >= mtCandidateBuildCandidate.quality() - 0.06d) {
                mtCandidateBuildCandidate = mtCandidateBuildCandidate2;
            }
            if (translationConstraints.lockedTerms == null || translationConstraints.lockedTerms.isEmpty() || containsAll(mtCandidateBuildCandidate.text, translationConstraints.lockedTerms) || !containsAll(mtCandidateBuildCandidate2.text, translationConstraints.lockedTerms)) {
                mtCandidateBuildCandidate2 = mtCandidateBuildCandidate;
            }
            mtCandidateBuildCandidate2.latencyMs = SystemClock.elapsedRealtime() - jElapsedRealtime;
            mtCandidateBuildCandidate2.emittedAtMs = SystemClock.elapsedRealtime();
            callback.onResult(mtCandidateBuildCandidate2);
        } catch (Throwable unused) {
            MtCandidate mtCandidate = new MtCandidate(asrPartial.seq, str, 0.25d, SystemClock.elapsedRealtime(), SystemClock.elapsedRealtime() - jElapsedRealtime);
            mtCandidate.backScore = 0.2d;
            callback.onResult(mtCandidate);
        }
    }

    private boolean needsRestraint(TranslationConstraints translationConstraints) {
        return "keep".equals(translationConstraints.termPolicy) || translationConstraints.clarify || translationConstraints.lowRiskOnly;
    }

    private boolean containsAll(String str, Set<String> set) {
        if (str == null) {
            return false;
        }
        String lowerCase = str.toLowerCase(Locale.ROOT);
        Iterator<String> it = set.iterator();
        while (it.hasNext()) {
            if (!lowerCase.contains(it.next().toLowerCase(Locale.ROOT))) {
                return false;
            }
        }
        return true;
    }

    /* JADX WARN: Code duplicated, block: B:45:0x0101  */
    /* JADX WARN: Code duplicated, block: B:47:0x0108  */
    /* JADX WARN: Code duplicated, block: B:50:0x011a  */
    /* JADX WARN: Instruction removed from duplicated block: B:50:0x011a, please report this as an issue */
    private MtCandidate buildCandidate(AsrPartial asrPartial, String str, TranslationConstraints translationConstraints, String str2, boolean z) {
        String strTighten;
        double dMax;
        double d;
        double d2;
        double d3;
        double d4;
        long jElapsedRealtime = SystemClock.elapsedRealtime();
        String str3 = "ta".equals(translationConstraints.targetLang) ? "ta" : "zh";
        PrefixMatch prefixMatchStreamMatch = streamMatch(str);
        if (prefixMatchStreamMatch != null) {
            strTighten = "ta".equals(str3) ? prefixMatchStreamMatch.ta : prefixMatchStreamMatch.zh;
            if (!prefixMatchStreamMatch.complete) {
                strTighten = trimToClause(strTighten, prefixMatchStreamMatch.ratio);
            }
            dMax = prefixMatchStreamMatch.complete ? 0.91d : 0.82d + (prefixMatchStreamMatch.ratio * 0.08d);
            if (prefixMatchStreamMatch.complete) {
                d3 = 0.8d;
            } else {
                d3 = 0.6d + (prefixMatchStreamMatch.ratio * 0.15d);
            }
            double d5 = d3;
            if ("keep".equals(translationConstraints.termPolicy) || translationConstraints.lockedTerms == null || translationConstraints.lockedTerms.isEmpty()) {
                d4 = 0.97d;
            } else {
                Iterator<String> it = translationConstraints.lockedTerms.iterator();
                boolean z2 = true;
                while (it.hasNext()) {
                    if (!strTighten.toLowerCase(Locale.ROOT).contains(it.next().toLowerCase(Locale.ROOT))) {
                        z2 = false;
                    }
                }
                if (!z2) {
                    StringBuilder sb = new StringBuilder(strTighten);
                    for (String str4 : translationConstraints.lockedTerms) {
                        sb.append(" [");
                        sb.append(str4);
                        sb.append("]");
                    }
                    strTighten = sb.toString().trim();
                }
                d4 = 0.97d;
                dMax = Math.min(0.97d, dMax + 0.03d);
            }
            if (z) {
                strTighten = tighten(strTighten);
                dMax = Math.min(d4, dMax - 0.02d);
            }
            if (translationConstraints.clarify) {
                strTighten = strTighten + "（指代待确认）";
                dMax = Math.max(0.28d, dMax - 0.18d);
            }
            String str5 = strTighten;
            MtCandidate mtCandidate = new MtCandidate(asrPartial.seq, str5, dMax, jElapsedRealtime, 0L);
            mtCandidate.variant = str2;
            mtCandidate.flushed = translationConstraints.flush;
            mtCandidate.backTranslation = backTranslate(str5, str3);
            mtCandidate.backScore = Math.max(d5, jaccard(normalize(str), normalize(mtCandidate.backTranslation)));
            mtCandidate.termScore = termConsistency(str, str5, translationConstraints);
            return mtCandidate;
        }
        LexResult lexResultLexTranslate = lexTranslate(str, str3);
        strTighten = lexResultLexTranslate.text;
        dMax = (lexResultLexTranslate.coverage * 0.42d) + 0.42d;
        d = lexResultLexTranslate.coverage * 0.45d;
        d2 = 0.2d;
        d3 = d2 + d;
        double d6 = d3;
        if ("keep".equals(translationConstraints.termPolicy)) {
            d4 = 0.97d;
        } else {
            d4 = 0.97d;
        }
        if (z) {
            strTighten = tighten(strTighten);
            dMax = Math.min(d4, dMax - 0.02d);
        }
        if (translationConstraints.clarify) {
            strTighten = strTighten + "（指代待确认）";
            dMax = Math.max(0.28d, dMax - 0.18d);
        }
        String str6 = strTighten;
        MtCandidate mtCandidate2 = new MtCandidate(asrPartial.seq, str6, dMax, jElapsedRealtime, 0L);
        mtCandidate2.variant = str2;
        mtCandidate2.flushed = translationConstraints.flush;
        mtCandidate2.backTranslation = backTranslate(str6, str3);
        mtCandidate2.backScore = Math.max(d6, jaccard(normalize(str), normalize(mtCandidate2.backTranslation)));
        mtCandidate2.termScore = termConsistency(str, str6, translationConstraints);
        return mtCandidate2;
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
            if (str2.toLowerCase(Locale.ROOT).contains(str3.toLowerCase(Locale.ROOT)) || str2.toLowerCase(Locale.ROOT).contains(term.surface.toLowerCase(Locale.ROOT))) {
                i++;
            }
        }
        return ((double) i) / ((double) listHits.size());
    }

    private static class PrefixMatch {
        boolean complete;
        double ratio;
        String ta;
        String zh;

        private PrefixMatch() {
        }
    }

    private PrefixMatch streamMatch(String str) {
        String strNormalize = normalize(str);
        if (strNormalize.isEmpty()) {
            return null;
        }
        int length = -1;
        PrefixMatch prefixMatch = null;
        for (Map.Entry<String, String[]> entry : this.memory.entrySet()) {
            String key = entry.getKey();
            if (key.equals(strNormalize)) {
                PrefixMatch prefixMatch2 = new PrefixMatch();
                prefixMatch2.zh = entry.getValue()[0];
                prefixMatch2.ta = entry.getValue()[1];
                prefixMatch2.ratio = 1.0d;
                prefixMatch2.complete = true;
                return prefixMatch2;
            }
            if (key.startsWith(strNormalize) && strNormalize.length() > length) {
                length = strNormalize.length();
                prefixMatch = new PrefixMatch();
                prefixMatch.zh = entry.getValue()[0];
                prefixMatch.ta = entry.getValue()[1];
                prefixMatch.ratio = Math.min(0.95d, (((double) Math.max(1, strNormalize.split(" ").length)) / ((double) key.split(" ").length)) * 1.15d);
                prefixMatch.complete = false;
            }
        }
        return prefixMatch;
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

    private static class LexResult {
        double coverage;
        String text;

        private LexResult() {
        }
    }

    private LexResult lexTranslate(String str, String str2) {
        LexResult lexResult = new LexResult();
        String[] strArrSplit = str.split("\\s+");
        StringBuilder sb = new StringBuilder();
        int i = 0;
        for (String str3 : strArrSplit) {
            String strReplaceAll = str3.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9'\\u4e00-\\u9fff]", "");
            if (!strReplaceAll.isEmpty()) {
                String str4 = ("ta".equals(str2) ? this.enTa : this.enZh).get(strReplaceAll);
                if (str4 == null && "zh".equals(str2)) {
                    str4 = this.taZh.get(strReplaceAll);
                }
                if (str4 != null) {
                    if (!str4.isEmpty()) {
                        sb.append(str4);
                    }
                    i++;
                } else if ("zh".equals(str2)) {
                    sb.append("「");
                    sb.append(str3);
                    sb.append("」");
                } else {
                    sb.append(str3);
                    sb.append(" ");
                }
            }
        }
        lexResult.text = sb.toString().trim();
        lexResult.coverage = strArrSplit.length == 0 ? 0.0d : ((double) i) / ((double) strArrSplit.length);
        if (lexResult.text.isEmpty()) {
            lexResult.text = str;
        }
        return lexResult;
    }

    private String backTranslate(String str, String str2) {
        if (!"zh".equals(str2)) {
            StringBuilder sb = new StringBuilder();
            for (Map.Entry<String, String> entry : this.enTa.entrySet()) {
                if (!entry.getValue().isEmpty() && str.contains(entry.getValue())) {
                    sb.append(entry.getKey());
                    sb.append(" ");
                }
            }
            return sb.toString().trim();
        }
        StringBuilder sb2 = new StringBuilder();
        for (Map.Entry<String, String> entry2 : this.enZh.entrySet()) {
            String value = entry2.getValue();
            if (value.length() >= 1 && str.contains(value)) {
                sb2.append(entry2.getKey());
                sb2.append(" ");
            }
        }
        for (Map.Entry<String, String> entry3 : this.taZh.entrySet()) {
            if (str.contains(entry3.getValue())) {
                sb2.append(entry3.getKey());
                sb2.append(" ");
            }
        }
        return sb2.toString().trim();
    }

    private String tighten(String str) {
        return str.replace("其实", "").replace("这个", "该").replace("咱们", "我们").replaceAll("\\s+", " ").trim();
    }

    private static String normalize(String str) {
        if (str == null) {
            return "";
        }
        return str.toLowerCase(Locale.ROOT).replaceAll("[\\p{Punct}]+", " ").replaceAll("\\s+", " ").trim();
    }

    private static double jaccard(String str, String str2) {
        if (str.isEmpty() || str2.isEmpty()) {
            return 0.0d;
        }
        String[] strArrSplit = str.split(" ");
        String[] strArrSplit2 = str2.split(" ");
        HashSet hashSet = new HashSet();
        int i = 0;
        for (String str3 : strArrSplit) {
            if (!str3.isEmpty()) {
                hashSet.add(str3);
            }
        }
        HashSet hashSet2 = new HashSet();
        for (String str4 : strArrSplit2) {
            if (!str4.isEmpty()) {
                hashSet2.add(str4);
            }
        }
        if (hashSet.isEmpty() || hashSet2.isEmpty()) {
            return 0.0d;
        }
        Iterator it = hashSet.iterator();
        while (it.hasNext()) {
            if (hashSet2.contains((String) it.next())) {
                i++;
            }
        }
        return ((double) i) / ((double) ((hashSet.size() + hashSet2.size()) - i));
    }

    private static void sleep(long j) {
        try {
            Thread.sleep(j);
        } catch (InterruptedException unused) {
        }
    }

    public int lexiconSize() {
        return this.enZh.size() + this.enTa.size() + this.taZh.size();
    }

    public int memorySize() {
        return this.memory.size();
    }

    public List<String> sampleMemoryKeys() {
        return new ArrayList(this.memory.keySet());
    }
}

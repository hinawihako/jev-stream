package com.jev.stream.mt;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/* JADX INFO: loaded from: classes.dex */
public final class TermLexicon {
    public static final String[] AMBIGUOUS;
    public static final String[] PRONOUNS;
    private static final Map<String, Term> TERMS = new LinkedHashMap();

    public static class Term {
        public final String policy;
        public final String surface;
        public final String ta;
        public final String zh;

        Term(String str, String str2, String str3, String str4) {
            this.surface = str;
            this.zh = str2;
            this.ta = str3;
            this.policy = str4;
        }
    }

    static {
        put("JEV", "JEV", "JEV", "keep");
        put("Wait-k", "Wait-k", "Wait-k", "keep");
        put("latency", "延迟", "தாமதம்", "translate");
        put("pipeline", "管线", "குழாய்", "translate");
        put("throughput", "吞吐", "வெளியீட்டு விகிதம்", "translate");
        put("gate", "门控", "நுழைவாயில்", "translate");
        put("confidence", "置信度", "நம்பிக்கை", "translate");
        put("API", "API", "API", "keep");
        put("SLA", "SLA", "SLA", "keep");
        put("GPU", "GPU", "GPU", "keep");
        put("ASR", "ASR", "ASR", "keep");
        put("TTS", "TTS", "TTS", "keep");
        put("NMT", "NMT", "NMT", "keep");
        put("rollout", "上线", "வெளியீடு", "translate");
        put("handoff", "交接", "ஒப்படைப்பு", "translate");
        put("p95", "P95", "P95", "keep");
        put("p50", "P50", "P50", "keep");
        put("review", "复核", "மீளாய்வு", "translate");
        AMBIGUOUS = new String[]{"scale", "bank", "charge", "run", "order", "part", "case", "support", "issue", "hold", "turn", "fine", "check", "secure", "bridge", "frame"};
        PRONOUNS = new String[]{"it", "this", "that", "they", "them", "he", "she", "those", "these", "它", "这个", "那个", "他们", "他", "她"};
    }

    private static void put(String str, String str2, String str3, String str4) {
        TERMS.put(str.toLowerCase(Locale.ROOT), new Term(str, str2, str3, str4));
    }

    private TermLexicon() {
    }

    public static List<Term> hits(String str) {
        ArrayList arrayList = new ArrayList();
        if (str != null && !str.isEmpty()) {
            String lowerCase = str.toLowerCase(Locale.ROOT);
            for (Term term : TERMS.values()) {
                if (lowerCase.contains(term.surface.toLowerCase(Locale.ROOT))) {
                    arrayList.add(term);
                }
            }
        }
        return arrayList;
    }

    public static List<Term> hitsKeep(String str) {
        ArrayList arrayList = new ArrayList();
        for (Term term : hits(str)) {
            if ("keep".equals(term.policy)) {
                arrayList.add(term);
            }
        }
        return arrayList;
    }

    public static Term get(String str) {
        if (str == null) {
            return null;
        }
        return TERMS.get(str.toLowerCase(Locale.ROOT));
    }

    public static boolean hasAmbiguousWord(String str) {
        String str2 = " " + str.toLowerCase(Locale.ROOT).replaceAll("[\\p{Punct}]+", " ") + " ";
        for (String str3 : AMBIGUOUS) {
            if (str2.contains(" " + str3 + " ")) {
                return true;
            }
        }
        return false;
    }

    public static boolean hasPronoun(String str) {
        String lowerCase = str.toLowerCase(Locale.ROOT);
        for (String str2 : PRONOUNS) {
            if (isLatin(str2)) {
                if (lowerCase.matches(".*\\b" + Pattern.quote(str2) + "\\b.*")) {
                    return true;
                }
            } else {
                if (str.contains(str2)) {
                    return true;
                }
            }
        }
        return false;
    }

    public static int referentCount(String str) {
        String[] strArrSplit = str.split("\\s+");
        int i = 0;
        for (int i2 = 1; i2 < strArrSplit.length; i2++) {
            String strReplaceAll = strArrSplit[i2].replaceAll("[^A-Za-z\\u4e00-\\u9fff]", "");
            if (!strReplaceAll.isEmpty() && Character.isUpperCase(strReplaceAll.charAt(0))) {
                i++;
            }
        }
        for (int i3 = 0; i3 < str.length(); i3++) {
            if (str.charAt(i3) == 30340) {
                i++;
            }
        }
        return i;
    }

    private static boolean isLatin(String str) {
        return str.length() > 0 && str.charAt(0) < 128;
    }
}

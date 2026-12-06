package com.jev.stream.jev;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/* JADX INFO: loaded from: classes.dex */
public final class LanguageId {
    private static final Map<String, String[]> SCRIPT_LANGS;
    private static final String SIMPLIFIED_HINTS = "这个们说时会语换吗什么为后来对过还让给里种样开关门见问题点线时间经济电话网络学习开发设计实现测试运营数据模块系统处理用户需求功能支持服务";
    private static final Map<String, String[]> STOPWORDS;

    private static boolean isCjk(char c) {
        if (c < 19968 || c > 40959) {
            return c >= 12352 && c <= 12543;
        }
        return true;
    }

    static {
        HashMap map = new HashMap();
        SCRIPT_LANGS = map;
        HashMap map2 = new HashMap();
        STOPWORDS = map2;
        map.put("LATIN", new String[]{"en", "es", "fr", "de", "id", "vi"});
        map.put("CJK", new String[]{"zh", "ja"});
        map.put("KANA", new String[]{"ja"});
        map.put("HANGUL", new String[]{"ko"});
        map.put("TAMIL", new String[]{"ta"});
        map.put("DEVANAGARI", new String[]{"hi"});
        map.put("ARABIC", new String[]{"ar"});
        map.put("CYRILLIC", new String[]{"ru"});
        map.put("THAI", new String[]{"th"});
        map.put("BENGALI", new String[]{"bn"});
        map.put("TELUGU", new String[]{"te"});
        map.put("KANNADA", new String[]{"kn"});
        map.put("MALAYALAM", new String[]{"ml"});
        map2.put("en", new String[]{"the", "of", "and", "to", "is", "are", "was", "you", "we", "it", "that", "for", "with", "on", "as", "this", "have", "not", "but", "would"});
        map2.put("es", new String[]{"el", "la", "de", "que", "y", "en", "los", "por", "con", "para", "una", "es", "no", "se", "su"});
        map2.put("fr", new String[]{"le", "la", "les", "de", "des", "et", "est", "que", "une", "pour", "dans", "pas", "nous", "vous", "sur"});
        map2.put("de", new String[]{"der", "die", "das", "und", "ist", "nicht", "mit", "für", "ein", "eine", "auf", "den", "dem", "wir", "sie"});
        map2.put("zh", new String[]{"的", "了", "是", "在", "我", "你", "他", "她", "我们", "这个", "那个", "不", "吗", "呢", "就", "很"});
        map2.put("ja", new String[]{"は", "が", "を", "です", "ます", "に", "の", "これ", "それ", "ている", "ない", "から", "けど"});
        map2.put("ko", new String[]{"은", "는", "이", "가", "을", "를", "에", "합니다", "습니다", "그", "저", "그리고"});
        map2.put("ta", new String[]{"ஒரு", "இது", "அது", "என்று", "இல்லை", "ஆகும்", "நான்", "நீங்கள்", "என", "உள்ளது", "மற்றும்"});
        map2.put("hi", new String[]{"है", "और", "का", "के", "में", "यह", "वह", "नहीं", "को", "से", "हैं"});
        map2.put("ar", new String[]{"في", "من", "على", "هذا", "أن", "لا", "التي", "هو", "مع", "كان"});
        map2.put("ru", new String[]{"и", "в", "не", "что", "на", "это", "как", "мы", "они", "для"});
        map2.put("th", new String[]{"ที่", "และ", "เป็น", "ไม่", "การ", "ของ", "ใน", "ได้", "จะ", "มี"});
    }

    private LanguageId() {
    }

    public static LinkedHashMap<String, Double> detect(String str) {
        int i;
        String strScriptOf;
        LinkedHashMap<String, Double> linkedHashMap = new LinkedHashMap<>();
        Double dValueOf = Double.valueOf(1.0d);
        if (str == null || str.trim().isEmpty()) {
            linkedHashMap.put("unknown", dValueOf);
            return linkedHashMap;
        }
        HashMap map = new HashMap();
        int i2 = 0;
        int i3 = 0;
        while (true) {
            if (i2 >= str.length()) {
                break;
            }
            char cCharAt = str.charAt(i2);
            if (!Character.isWhitespace(cCharAt) && !Character.isDigit(cCharAt) && (strScriptOf = scriptOf(cCharAt)) != null) {
                Integer num = (Integer) map.get(strScriptOf);
                map.put(strScriptOf, Integer.valueOf(num != null ? 1 + num.intValue() : 1));
                i3++;
            }
            i2++;
        }
        if (i3 == 0) {
            linkedHashMap.put("unknown", dValueOf);
            return linkedHashMap;
        }
        HashMap map2 = new HashMap();
        for (Map.Entry entry : ((java.util.Map<?, ?>) map).entrySet()) {
            String[] strArr = SCRIPT_LANGS.get(entry.getKey());
            if (strArr != null) {
                double dIntValue = ((double) ((Integer) entry.getValue()).intValue()) / ((double) i3);
                int i4 = 0;
                for (int length = strArr.length; i4 < length; length = length) {
                    String str2 = strArr[i4];
                    add(map2, str2, dIntValue * (("LATIN".equals(entry.getKey()) && "en".equals(str2)) ? 2.0d : 1.0d));
                    i4++;
                }
            }
        }
        String[] strArrSplit = (" " + str.toLowerCase(Locale.ROOT).replaceAll("[\\p{Punct}]+", " ") + " ").trim().split("\\s+");
        for (Map.Entry<String, String[]> entry2 : STOPWORDS.entrySet()) {
            int i5 = 0;
            for (String str3 : entry2.getValue()) {
                if (!str3.isEmpty()) {
                    if (str3.length() == 1) {
                        i = 0;
                        if (isCjk(str3.charAt(0))) {
                            int iIndexOf = str.indexOf(str3);
                            while (iIndexOf >= 0) {
                                i5++;
                                iIndexOf = str.indexOf(str3, iIndexOf + str3.length());
                            }
                        }
                    } else {
                        i = 0;
                    }
                    int length2 = strArrSplit.length;
                    while (i < length2) {
                        if (strArrSplit[i].equals(str3)) {
                            i5++;
                        }
                        i++;
                    }
                }
            }
            if (i5 > 0) {
                add(map2, entry2.getKey(), ((double) i5) * 0.55d);
            } else if (map2.containsKey(entry2.getKey())) {
                add(map2, entry2.getKey(), 0.02d);
            }
        }
        adjustCjk(map2, str);
        Iterator it = map2.values().iterator();
        double dDoubleValue = 0.0d;
        while (it.hasNext()) {
            dDoubleValue += ((Double) it.next()).doubleValue();
        }
        if (dDoubleValue <= 0.0d) {
            linkedHashMap.put("unknown", dValueOf);
            return linkedHashMap;
        }
        ArrayList<Map.Entry> arrayList = new ArrayList(map2.entrySet());
        for (Map.Entry entry3 : arrayList) {
            entry3.setValue(Double.valueOf(((Double) entry3.getValue()).doubleValue() / dDoubleValue));
        }
        arrayList.sort(new Comparator() { // from class: com.jev.stream.jev.LanguageId$$ExternalSyntheticLambda0
            @Override // java.util.Comparator
            public final int compare(Object obj, Object obj2) {
                return Double.compare(((Double) ((Map.Entry) obj2).getValue()).doubleValue(), ((Double) ((Map.Entry) obj).getValue()).doubleValue());
            }
        });
        for (Map.Entry entry4 : arrayList) {
            linkedHashMap.put((String) entry4.getKey(), (Double) entry4.getValue());
        }
        return linkedHashMap;
    }

    public static String topLang(String str) {
        Iterator<String> it = detect(str).keySet().iterator();
        return it.hasNext() ? it.next() : "unknown";
    }

    public static double probOf(Map<String, Double> map, String str) {
        Double d = map.get(str);
        if (d == null) {
            return 0.0d;
        }
        return d.doubleValue();
    }

    public static String scriptOfLang(String str) {
        if (str == null) {
            return "NONE";
        }
        str.hashCode();
        switch (str) {
            case "ar":
                return "ARABIC";
            case "bn":
                return "BENGALI";
            case "hi":
                return "DEVANAGARI";
            case "ja":
                return "KANA";
            case "kn":
                return "KANNADA";
            case "ko":
                return "HANGUL";
            case "ml":
                return "MALAYALAM";
            case "ru":
                return "CYRILLIC";
            case "ta":
                return "TAMIL";
            case "te":
                return "TELUGU";
            case "th":
                return "THAI";
            case "zh":
                return "CJK";
            default:
                return "LATIN";
        }
    }

    public static double scriptShareOf(String str, String str2) {
        String strScriptOf;
        if (str == null || str.isEmpty()) {
            return 0.0d;
        }
        String strScriptOfLang = scriptOfLang(str2);
        int i = 0;
        int i2 = 0;
        for (int i3 = 0; i3 < str.length(); i3++) {
            char cCharAt = str.charAt(i3);
            if (!Character.isWhitespace(cCharAt) && !Character.isDigit(cCharAt) && (strScriptOf = scriptOf(cCharAt)) != null) {
                i++;
                if (strScriptOf.equals(strScriptOfLang) || (("CJK".equals(strScriptOfLang) && "KANA".equals(strScriptOf)) || ("KANA".equals(strScriptOfLang) && "CJK".equals(strScriptOf)))) {
                    i2++;
                }
            }
        }
        if (i == 0) {
            return 0.0d;
        }
        return ((double) i2) / ((double) i);
    }

    private static void adjustCjk(Map<String, Double> map, String str) {
        if (map.containsKey("zh") || map.containsKey("ja")) {
            int i = 0;
            int i2 = 0;
            int i3 = 0;
            for (int i4 = 0; i4 < str.length(); i4++) {
                char cCharAt = str.charAt(i4);
                if (cCharAt >= 12352 && cCharAt <= 12543) {
                    i2++;
                } else if (cCharAt >= 19968 && cCharAt <= 40959) {
                    i++;
                    if (SIMPLIFIED_HINTS.indexOf(cCharAt) >= 0) {
                        i3++;
                    }
                }
            }
            if (i == 0) {
                return;
            }
            if (i2 > 0) {
                Double d = map.get("ja");
                if (d != null) {
                    map.put("ja", Double.valueOf(d.doubleValue() * 3.0d));
                }
                Double d2 = map.get("zh");
                if (d2 != null) {
                    map.put("zh", Double.valueOf(d2.doubleValue() * 0.45d));
                    return;
                }
                return;
            }
            Double d3 = map.get("ja");
            if (d3 != null) {
                map.put("ja", Double.valueOf(d3.doubleValue() * 0.3d));
            }
            Double d4 = map.get("zh");
            if (d4 != null) {
                map.put("zh", Double.valueOf(d4.doubleValue() + (((double) Math.min(3, i3)) * 0.35d)));
            }
        }
    }

    private static void add(Map<String, Double> map, String str, double d) {
        Double d2 = map.get(str);
        map.put(str, Double.valueOf((d2 == null ? 0.0d : d2.doubleValue()) + d));
    }

    private static String scriptOf(char c) {
        if (c >= 'a' && c <= 'z') {
            return "LATIN";
        }
        if (c >= 'A' && c <= 'Z') {
            return "LATIN";
        }
        if (c >= 192 && c <= 591) {
            return "LATIN";
        }
        if (c >= 19968 && c <= 40959) {
            return "CJK";
        }
        if (c >= 12352 && c <= 12447) {
            return "KANA";
        }
        if (c >= 12448 && c <= 12543) {
            return "KANA";
        }
        if (c >= 44032 && c <= 55215) {
            return "HANGUL";
        }
        if (c >= 2944 && c <= 3071) {
            return "TAMIL";
        }
        if (c >= 2304 && c <= 2431) {
            return "DEVANAGARI";
        }
        if (c >= 1536 && c <= 1791) {
            return "ARABIC";
        }
        if (c >= 1024 && c <= 1279) {
            return "CYRILLIC";
        }
        if (c >= 3584 && c <= 3711) {
            return "THAI";
        }
        if (c >= 2432 && c <= 2559) {
            return "BENGALI";
        }
        if (c >= 3072 && c <= 3199) {
            return "TELUGU";
        }
        if (c >= 3200 && c <= 3327) {
            return "KANNADA";
        }
        if (c < 3328 || c > 3455) {
            return null;
        }
        return "MALAYALAM";
    }
}

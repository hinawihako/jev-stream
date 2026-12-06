package com.jev.stream.mt;

import com.jev.stream.ui.LiveMic;
import java.io.BufferedReader;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;

/* JADX INFO: loaded from: classes.dex */
public class TrainedModelCore {
    private static final Pattern EN_TOK = Pattern.compile("[a-z]+(?:'[a-z]+)?|[0-9]+(?:\\.[0-9]+)?");
    public int bigramCount;
    public int lexCount;
    public int pairCount;
    public int phraseCount;
    public int tmCount;
    private final Map<String, List<String[]>> phrase = new HashMap();
    private final Map<String, List<String[]>> lex = new HashMap();
    private final Map<String, List<String[]>> lexRev = new HashMap();
    private String[] tmEn = new String[0];
    private String[] tmZh = new String[0];
    private final Map<String, Integer> tmExact = new HashMap();
    private final Map<String, int[]> inverted = new HashMap();
    private final Map<String, Double> idf = new HashMap();
    private final Map<String, Integer> bigram = new HashMap();
    private volatile boolean ready = false;
    private volatile boolean loading = false;
    private volatile String error = null;
    private final CountDownLatch loaded = new CountDownLatch(1);
    public long loadMs = 0;
    protected String openDir = null;

    public static class Decoded {
        public String text = "";
        public double confidence = 0.2d;
        public double coverage = 0.0d;
        public String path = "none";
    }

    public static class Match {
        public boolean exact;
        public double score;
        public String src;
        public String tgt;
    }

    public boolean isReady() {
        return this.ready;
    }

    public boolean isLoading() {
        return this.loading;
    }

    protected void setLoading(boolean z) {
        this.loading = z;
    }

    protected void setError(String str) {
        this.error = str;
    }

    protected void markLoaded() {
        this.loaded.countDown();
    }

    public String error() {
        return this.error;
    }

    public boolean awaitReady(long j) {
        try {
            return this.loaded.await(j, TimeUnit.MILLISECONDS);
        } catch (InterruptedException unused) {
            return false;
        }
    }

    public void loadFromDir(String str) throws IOException {
        this.openDir = str;
        loadAll();
    }

    protected InputStream openStream(String str) throws IOException {
        if (this.openDir == null) {
            throw new IOException("no source");
        }
        return new FileInputStream(this.openDir + "/" + str);
    }

    public void loadAll() throws IOException {
        loadPhrase();
        loadLex("lex_en_zh.tsv.gz", this.lex);
        loadLex("lex_zh_en.tsv.gz", this.lexRev);
        loadTm();
        loadBigram();
        buildIndex();
        this.ready = true;
    }

    private BufferedReader open(String str) throws IOException {
        return new BufferedReader(new InputStreamReader(new GZIPInputStream(openStream(str), 65536), "UTF-8"), 65536);
    }

    private void loadPhrase() throws IOException {
        BufferedReader bufferedReaderOpen = open("phrase_en_zh.tsv.gz");
        while (true) {
            String line = bufferedReaderOpen.readLine();
            if (line != null) {
                String[] strArrSplit = line.split("\t");
                if (strArrSplit.length >= 3) {
                    List<String[]> arrayList = this.phrase.get(strArrSplit[0]);
                    if (arrayList == null) {
                        arrayList = new ArrayList<>(2);
                        this.phrase.put(strArrSplit[0], arrayList);
                    }
                    arrayList.add(new String[]{strArrSplit[1], strArrSplit[2]});
                    this.phraseCount++;
                }
            } else {
                bufferedReaderOpen.close();
                return;
            }
        }
    }

    private void loadLex(String str, Map<String, List<String[]>> map) throws IOException {
        BufferedReader bufferedReaderOpen = open(str);
        while (true) {
            String line = bufferedReaderOpen.readLine();
            if (line != null) {
                String[] strArrSplit = line.split("\t");
                if (strArrSplit.length >= 3) {
                    List<String[]> arrayList = map.get(strArrSplit[0]);
                    if (arrayList == null) {
                        arrayList = new ArrayList<>(2);
                        map.put(strArrSplit[0], arrayList);
                    }
                    arrayList.add(new String[]{strArrSplit[1], strArrSplit[2]});
                    this.lexCount++;
                }
            } else {
                bufferedReaderOpen.close();
                return;
            }
        }
    }

    private void loadTm() throws IOException {
        ArrayList arrayList = new ArrayList(80000);
        ArrayList arrayList2 = new ArrayList(80000);
        BufferedReader bufferedReaderOpen = open("tm.tsv.gz");
        while (true) {
            String line = bufferedReaderOpen.readLine();
            if (line != null) {
                int iIndexOf = line.indexOf(9);
                if (iIndexOf > 0) {
                    String strSubstring = line.substring(0, iIndexOf);
                    String strSubstring2 = line.substring(iIndexOf + 1);
                    this.tmExact.put(strSubstring.toLowerCase(Locale.ROOT), Integer.valueOf(arrayList2.size()));
                    arrayList.add(strSubstring);
                    arrayList2.add(strSubstring2);
                }
            } else {
                bufferedReaderOpen.close();
                this.tmEn = (String[]) arrayList.toArray(new String[0]);
                this.tmZh = (String[]) arrayList2.toArray(new String[0]);
                this.tmCount = this.tmEn.length;
                return;
            }
        }
    }

    private void loadBigram() throws IOException {
        BufferedReader bufferedReaderOpen = open("lm_zh.tsv.gz");
        while (true) {
            String line = bufferedReaderOpen.readLine();
            if (line != null) {
                String[] strArrSplit = line.split("\t");
                if (strArrSplit.length >= 3) {
                    try {
                        this.bigram.put(strArrSplit[0] + LiveMic.REWRITE_MARK + strArrSplit[1], Integer.valueOf(Integer.parseInt(strArrSplit[2])));
                        this.bigramCount = this.bigramCount + 1;
                    } catch (NumberFormatException unused) {
                    }
                }
            } else {
                bufferedReaderOpen.close();
                return;
            }
        }
    }

    private void buildIndex() {
        int i;
        HashMap map = new HashMap();
        new ArrayList();
        String[][] strArr = new String[this.tmCount][];
        int i2 = 0;
        while (true) {
            i = this.tmCount;
            if (i2 >= i) {
                break;
            }
            String[] strArr2 = tokenize(this.tmEn[i2]);
            strArr[i2] = strArr2;
            for (String str : unique(strArr2)) {
                Integer num = (Integer) map.get(str);
                map.put(str, Integer.valueOf(num == null ? 1 : num.intValue() + 1));
            }
            i2++;
        }
        double dMax = Math.max(1, i);
        for (Map.Entry entry : ((java.util.Map<?, ?>) map).entrySet()) {
            this.idf.put((String) entry.getKey(), Double.valueOf(Math.log((dMax + 1.0d) / ((double) (((Integer) entry.getValue()).intValue() + 1))) + 1.0d));
        }
        HashMap map2 = new HashMap();
        for (int i3 = 0; i3 < this.tmCount; i3++) {
            for (String str2 : unique(strArr[i3])) {
                List arrayList = (List) map2.get(str2);
                if (arrayList == null) {
                    arrayList = new ArrayList(8);
                    map2.put(str2, arrayList);
                }
                arrayList.add(Integer.valueOf(i3));
            }
        }
        for (Map.Entry entry2 : ((java.util.Map<?, ?>) map2).entrySet()) {
            List list = (List) entry2.getValue();
            int size = list.size();
            int[] iArr = new int[size];
            for (int i4 = 0; i4 < size; i4++) {
                iArr[i4] = ((Integer) list.get(i4)).intValue();
            }
            this.inverted.put((String) entry2.getKey(), iArr);
        }
        this.pairCount = this.tmCount;
    }

    public Match search(String str) {
        double d;
        String[] strArr;
        Match match = null;
        if (!this.ready || str == null) {
            return null;
        }
        Integer num = this.tmExact.get(str.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " "));
        if (num != null) {
            Match match2 = new Match();
            match2.score = 0.97d;
            match2.src = this.tmEn[num.intValue()];
            match2.tgt = this.tmZh[num.intValue()];
            match2.exact = true;
            return match2;
        }
        String[] strArr2 = tokenize(str);
        if (strArr2.length == 0) {
            return null;
        }
        HashMap map = new HashMap();
        Iterator<String> it = unique(strArr2).iterator();
        while (it.hasNext()) {
            int[] iArr = this.inverted.get(it.next());
            if (iArr != null) {
                int iMin = Math.min(iArr.length, 300);
                for (int i = 0; i < iMin; i++) {
                    Integer num2 = (Integer) map.get(Integer.valueOf(iArr[i]));
                    map.put(Integer.valueOf(iArr[i]), Integer.valueOf(num2 == null ? 1 : num2.intValue() + 1));
                }
            }
        }
        if (map.isEmpty()) {
            return null;
        }
        Iterator<String> it2 = unique(strArr2).iterator();
        double dDoubleValue = 0.0d;
        while (true) {
            d = 3.0d;
            if (!it2.hasNext()) {
                break;
            }
            dDoubleValue += this.idf.getOrDefault(it2.next(), Double.valueOf(3.0d)).doubleValue();
        }
        Iterator it3 = map.entrySet().iterator();
        int i2 = -1;
        double d2 = 0.0d;
        while (it3.hasNext()) {
            int iIntValue = ((Integer) ((Map.Entry) it3.next()).getKey()).intValue();
            String[] strArr3 = tokenize(this.tmEn[iIntValue]);
            Match match3 = match;
            HashSet hashSet = new HashSet();
            Collections.addAll(hashSet, strArr3);
            double dDoubleValue2 = 0.0d;
            for (String str2 : unique(strArr2)) {
                if (hashSet.contains(str2)) {
                    dDoubleValue2 += this.idf.getOrDefault(str2, Double.valueOf(d)).doubleValue();
                }
            }
            Iterator it4 = hashSet.iterator();
            double d3 = d;
            double d4 = 0.0d;
            double d5 = 0.0d;
            while (it4.hasNext()) {
                String str3 = (String) it4.next();
                Iterator it5 = it4;
                double dDoubleValue3 = this.idf.getOrDefault(str3, Double.valueOf(d3)).doubleValue();
                d5 += dDoubleValue3;
                int length = strArr2.length;
                int i3 = 0;
                while (true) {
                    if (i3 >= length) {
                        strArr = strArr2;
                        d4 += dDoubleValue3;
                        break;
                    }
                    strArr = strArr2;
                    if (strArr[i3].equals(str3)) {
                        break;
                    }
                    i3++;
                    strArr2 = strArr;
                }
                it4 = it5;
                strArr2 = strArr;
            }
            String[] strArr4 = strArr2;
            double dMax = (dDoubleValue2 / Math.max(1.0E-6d, dDoubleValue)) * (1.0d - ((d4 / Math.max(1.0E-6d, d5)) * 0.55d));
            if (dMax > d2) {
                i2 = iIntValue;
                d2 = dMax;
            }
            match = match3;
            d = d3;
            strArr2 = strArr4;
        }
        Match match4 = match;
        if (i2 < 0 || d2 < 0.62d) {
            return match4;
        }
        Match match5 = new Match();
        match5.score = d2;
        match5.src = this.tmEn[i2];
        match5.tgt = this.tmZh[i2];
        return match5;
    }

    public Decoded decode(String str) {
        double d;
        String str2;
        double d2;
        Decoded decoded = new Decoded();
        if (this.ready && str != null) {
            String[] strArr = tokenize(str);
            if (strArr.length != 0) {
                StringBuilder sb = new StringBuilder();
                String str3 = "<s>";
                int i = 0;
                int i2 = 0;
                double d3 = 0.0d;
                while (i < strArr.length) {
                    int iMin = Math.min(4, strArr.length - i);
                    while (true) {
                        if (iMin < 1) {
                            d = 0.0d;
                            str2 = null;
                            iMin = 0;
                            d2 = 0.0d;
                            break;
                        }
                        StringBuilder sb2 = new StringBuilder();
                        for (int i3 = 0; i3 < iMin; i3++) {
                            if (i3 > 0) {
                                sb2.append(' ');
                            }
                            sb2.append(strArr[i + i3]);
                        }
                        d = 0.0d;
                        List<String[]> list = this.phrase.get(sb2.toString());
                        if (list != null) {
                            String[] strArrPick = pick(list, str3);
                            String str4 = strArrPick[0];
                            d2 = parse(strArrPick[1]);
                            str2 = str4;
                            break;
                        }
                        iMin--;
                    }
                    if (str2 != null) {
                        sb.append(str2);
                        d3 += d2;
                        i2 += iMin;
                        i += iMin;
                        str3 = str2;
                    } else {
                        String str5 = strArr[i];
                        List<String[]> list2 = this.lex.get(str5);
                        if (list2 != null) {
                            String[] strArrPick2 = pick(list2, str3);
                            sb.append(strArrPick2[0]);
                            d3 += parse(strArrPick2[1]);
                            str5 = strArrPick2[0];
                        } else {
                            sb.append(str5);
                            d3 += d;
                        }
                        str3 = str5;
                        i2++;
                        i++;
                    }
                }
                double dMax = i2 == 0 ? 0.0d : d3 / ((double) Math.max(1, countUnits(strArr)));
                decoded.text = sb.toString();
                decoded.coverage = ((double) i2) / ((double) strArr.length);
                decoded.confidence = Math.min(0.72d, (dMax * 0.55d * ((decoded.coverage * 0.5d) + 0.5d)) + 0.22d);
                decoded.path = "phrase";
            }
        }
        return decoded;
    }

    private String[] pick(List<String[]> list, String str) {
        if (list.size() == 1) {
            return list.get(0);
        }
        String[] strArr = list.get(0);
        double d = -1.0d;
        for (String[] strArr2 : list) {
            double d2 = parse(strArr2[1]);
            Integer num = this.bigram.get(str + LiveMic.REWRITE_MARK + strArr2[0]);
            double dLog = d2 * (((num == null ? 0.0d : Math.log(num.intValue() + 1)) * 0.12d) + 1.0d);
            if (dLog > d) {
                strArr = strArr2;
                d = dLog;
            }
        }
        return strArr;
    }

    public String backTranslate(String str) {
        boolean z;
        if (!this.ready || str == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        int length = str.length();
        int i = 0;
        while (i < length) {
            char cCharAt = str.charAt(i);
            if (cCharAt >= 19968 && cCharAt <= 40959) {
                int iMin = Math.min(4, length - i);
                while (true) {
                    z = true;
                    if (iMin < 1) {
                        z = false;
                        break;
                    }
                    int i2 = i + iMin;
                    List<String[]> list = this.lexRev.get(str.substring(i, i2));
                    if (list != null) {
                        sb.append(list.get(0)[0]);
                        sb.append(' ');
                        i = i2;
                        break;
                    }
                    iMin--;
                }
                if (!z) {
                }
            }
            i++;
        }
        return sb.toString().trim();
    }

    public double lmHit(String str, String str2) {
        Integer num = this.bigram.get(str + LiveMic.REWRITE_MARK + str2);
        if (num == null) {
            return 0.0d;
        }
        return num.intValue();
    }

    public static String[] tokenize(String str) {
        if (str == null) {
            return new String[0];
        }
        Matcher matcher = EN_TOK.matcher(str.toLowerCase(Locale.ROOT));
        ArrayList arrayList = new ArrayList(12);
        while (matcher.find()) {
            arrayList.add(matcher.group());
        }
        return (String[]) arrayList.toArray(new String[0]);
    }

    private static HashSet<String> unique(String[] strArr) {
        HashSet<String> hashSet = new HashSet<>(strArr.length * 2);
        Collections.addAll(hashSet, strArr);
        return hashSet;
    }

    private static int countUnits(String[] strArr) {
        return Math.max(1, strArr.length);
    }

    private static double parse(String str) {
        try {
            return Double.parseDouble(str);
        } catch (Exception unused) {
            return 0.0d;
        }
    }

    public String stats() {
        return "记忆 " + this.tmCount + " 句 · 短语 " + this.phraseCount + " · 词 " + this.lexCount + " · LM " + this.bigramCount;
    }
}

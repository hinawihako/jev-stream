package com.jev.stream.pipeline;

import java.util.ArrayList;
import java.util.List;

/* JADX INFO: loaded from: classes.dex */
public class DemoScenario {
    public final List<Chunk> chunks = new ArrayList();
    public final String desc;
    public final String key;
    public final String name;
    public final String targetLang;

    public static class Chunk {
        public final int delayMs;
        public final boolean finalChunk;
        public final int silenceMs;
        public final String text;

        public Chunk(String str, int i, int i2, boolean z) {
            this.text = str;
            this.delayMs = i;
            this.silenceMs = i2;
            this.finalChunk = z;
        }
    }

    public DemoScenario(String str, String str2, String str3, String str4) {
        this.key = str;
        this.name = str2;
        this.desc = str3;
        this.targetLang = str4;
    }

    private DemoScenario add(String str, int i, int i2, boolean z) {
        this.chunks.add(new Chunk(str, i, i2, z));
        return this;
    }

    private DemoScenario sentence(String[] strArr, int i, int i2) {
        int i3 = 0;
        while (i3 < strArr.length) {
            boolean z = i3 == strArr.length - 1;
            add(strArr[i3], i, z ? i2 : 60, z);
            i3++;
        }
        return this;
    }

    public static List<DemoScenario> all() {
        ArrayList arrayList = new ArrayList();
        DemoScenario demoScenario = new DemoScenario("A", "A · 产品评审（英→中）", "常规流：语言稳定、话轮清晰，门控大部分 PASS", "zh");
        demoScenario.sentence(new String[]{"Okay, let's start with", " the latency review."}, 420, 520).sentence(new String[]{"The pipeline is", " stable now,"}, 380, 380).sentence(new String[]{"but the p95 latency", " spikes at peak hours."}, 380, 560).sentence(new String[]{"We should keep JEV", " as a decision copilot,", " not a generator."}, 360, 480).sentence(new String[]{"It needs to stay", " under 800 milliseconds."}, 360, 560).sentence(new String[]{"Can we ship", " the rollout next week?"}, 360, 720);
        arrayList.add(demoScenario);
        DemoScenario demoScenario2 = new DemoScenario("B", "B · 中途语言切换（英↔泰米尔）", "说话人切到泰米尔语，JEV 判定 lang_switch 并改写翻译方向", "ta");
        demoScenario2.sentence(new String[]{"Let me switch to Tamil", " for the next part."}, 420, 520).sentence(new String[]{"இந்த மொழி மாற்றம்", " சரியாக வேலை செய்கிறதா?"}, 460, 620).sentence(new String[]{"Yes, the gate", " is passing it now."}, 420, 700);
        arrayList.add(demoScenario2);
        DemoScenario demoScenario3 = new DemoScenario("C", "C · 术语保留与风险（英→中）", "术语命中 → term_keep 约束；否定+数字+百分比 → 风险分上升", "zh");
        demoScenario3.sentence(new String[]{"Please keep the term Wait-k", " exactly as it is."}, 420, 520).sentence(new String[]{"The API must not", " drop below 99.9 percent", " availability."}, 400, 520).sentence(new String[]{"It should be fine,", " but check the SLA with the bank."}, 420, 680);
        arrayList.add(demoScenario3);
        DemoScenario demoScenario4 = new DemoScenario("D", "D · 高风险数字（触发 BLOCK）", "金额+转账+合同 → 风险超阈值，强制进人工复核", "zh");
        demoScenario4.sentence(new String[]{"The charge for the bridge project", " is 1,250,000 dollars."}, 420, 560).sentence(new String[]{"Actually I mean the bank transfer fee,", " not the project."}, 440, 620).sentence(new String[]{"Let's confirm the numbers", " before we sign the contract."}, 420, 700);
        arrayList.add(demoScenario4);
        DemoScenario demoScenario5 = new DemoScenario("E", "E · 日常对话（训练库检索）", "句对来自 7.7 万中英语料：记忆检索命中 → 高置信；改写句 → 短语直译低置信被拦", "zh");
        demoScenario5.sentence(new String[]{"Where is the", " train station?"}, 420, 520).sentence(new String[]{"I don't know", " what to do."}, 420, 540).sentence(new String[]{"This is", " my book."}, 380, 460).sentence(new String[]{"What time", " is it now?"}, 380, 520).sentence(new String[]{"The meeting starts", " at nine."}, 400, 700);
        arrayList.add(demoScenario5);
        return arrayList;
    }

    public int totalChunks() {
        return this.chunks.size();
    }
}
